package com.tattvamedha.moms.treatment.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.ChargePublisher;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.CompleteSurgeryRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PreOpChecklistRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ScheduleSurgeryRequest;
import com.tattvamedha.moms.treatment.dto.response.SurgeryBookingResponse;
import com.tattvamedha.moms.treatment.entity.SurgeryBooking;
import com.tattvamedha.moms.treatment.entity.enums.SurgeryStatus;
import com.tattvamedha.moms.treatment.mapper.SurgeryBookingMapper;
import com.tattvamedha.moms.treatment.repository.SurgeryBookingRepository;
import com.tattvamedha.moms.treatment.service.SurgeryService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SurgeryServiceImpl implements SurgeryService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final SurgeryBookingRepository bookings;
    private final SurgeryBookingMapper mapper;
    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final ChargePublisher charges;
    private final com.tattvamedha.moms.treatment.repository.EncounterRepository encounters;

    @Override
    @Transactional
    public SurgeryBookingResponse schedule(ScheduleSurgeryRequest r) {
        Scope scope = scopes.hospitalScope();
        if (!r.scheduledEnd().isAfter(r.scheduledStart())) {
            throw new BusinessRuleException("INVALID_SURGERY_WINDOW", "Surgery end time must be after the start time.");
        }
        if (Duration.between(r.scheduledStart(), r.scheduledEnd()).toHours() > 24) {
            throw new BusinessRuleException("INVALID_SURGERY_WINDOW", "A single theatre booking cannot exceed 24 hours.");
        }
        if (r.scheduledStart().isBefore(Instant.now().minus(Duration.ofMinutes(15)))) {
            throw new BusinessRuleException("SURGERY_IN_PAST", "Surgery cannot be scheduled in the past.");
        }
        var patient = references.activePatient(scope, r.patientId());
        var surgeon = references.clinician(scope, r.surgeonId(), null, List.of("DOCTOR"));
        if (r.anaesthetistId() != null) {
            references.clinician(scope, r.anaesthetistId(), null, List.of("DOCTOR"));
        }
        var procedure = references.price(scope, r.procedureServiceId(), "GENERAL", null);
        if (!"SURGERY".equals(procedure.serviceType()) && !"PROCEDURE".equals(procedure.serviceType())) {
            throw new BusinessRuleException("NOT_A_SURGICAL_SERVICE", "'" + procedure.serviceName() + "' is not a surgical procedure.");
        }
        if (r.encounterId() != null) {
            // The encounter must be this hospital's and this patient's: an ID from elsewhere is never stored.
            var encounter = encounters.findByIdAndTenantIdAndHospitalId(r.encounterId(), scope.tenantId(), scope.hospitalId())
                    .orElseThrow(() -> new com.tattvamedha.moms.common.exception.ResourceNotFoundException("ENCOUNTER_NOT_FOUND",
                            "The selected encounter was not found at this hospital."));
            if (!encounter.getPatientId().equals(patient.patientId())) {
                throw new BusinessRuleException("ENCOUNTER_PATIENT_MISMATCH", "The selected encounter belongs to a different patient.");
            }
        }
        if (r.admissionId() != null) {
            references.admissionForPatient(scope, r.admissionId(), patient.patientId());
        }
        SurgeryBooking b = new SurgeryBooking();
        b.setTenantId(scope.tenantId());
        b.setHospitalId(scope.hospitalId());
        b.setSurgeryNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "OT"));
        b.setPatientId(patient.patientId());
        b.setPatientName(patient.fullName());
        b.setPatientUhid(patient.uhid());
        b.setEncounterId(r.encounterId());
        b.setAdmissionId(r.admissionId());
        b.setProcedureServiceId(procedure.serviceId());
        b.setProcedureName(procedure.serviceName());
        b.setSurgeonId(surgeon.staffId());
        b.setSurgeonName(surgeon.displayName());
        b.setAnaesthetistId(r.anaesthetistId());
        b.setAnaesthesiaType(r.anaesthesiaType());
        b.setTheatreName(r.theatreName().trim());
        b.setScheduledStart(r.scheduledStart());
        b.setScheduledEnd(r.scheduledEnd());
        b.setStatus(SurgeryStatus.SCHEDULED);
        bookings.saveAndFlush(b); // flush so the theatre exclusion constraint is evaluated here
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "SURGERY_SCHEDULED",
                "SurgeryBooking", b.getId(), b.getPatientId(), b.getTheatreName());
        log.info("Surgery scheduled id={} theatre={} start={}", b.getId(), b.getTheatreName(), b.getScheduledStart());
        return mapper.toResponse(b);
    }

    @Override
    @Transactional(readOnly = true)
    public SurgeryBookingResponse get(UUID id) {
        return mapper.toResponse(find(scopes.hospitalScope(), id));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<SurgeryBookingResponse> list(LocalDate date, String theatreName, SurgeryStatus status, UUID patientId,
                                                     int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<SurgeryBooking>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                Specs.eq("theatreName", theatreName), Specs.eq("status", status), Specs.eq("patientId", patientId),
                date == null ? null : Specs.instantFrom("scheduledStart", date.atStartOfDay(ZONE).toInstant()),
                date == null ? null : Specs.instantTo("scheduledStart", date.plusDays(1).atStartOfDay(ZONE).toInstant()));
        return PageResponse.of(bookings.findAll(spec, PageRequests.of(page, size, "scheduledStart,asc",
                Set.of("scheduledStart"), "scheduledStart,asc")), mapper::toResponse);
    }

    @Override
    @Transactional
    public SurgeryBookingResponse preOpClearance(UUID id, PreOpChecklistRequest r) {
        Scope scope = scopes.hospitalScope();
        SurgeryBooking b = find(scope, id);
        if (b.getStatus() != SurgeryStatus.SCHEDULED && b.getStatus() != SurgeryStatus.PRE_OP_CLEARED) {
            throw new InvalidStateTransitionException("Pre-operative clearance is not possible for a surgery that is " + b.getStatus().name().toLowerCase().replace('_', ' ') + ".");
        }
        b.setConsentVerified(r.consentVerified());
        b.setSiteMarked(r.siteMarked());
        b.setPreOpChecklistComplete(r.preOpChecklistComplete());
        // Clearance follows the recorded checks: withdrawing consent or the checklist returns the booking to SCHEDULED.
        b.setStatus(r.consentVerified() && r.preOpChecklistComplete() ? SurgeryStatus.PRE_OP_CLEARED : SurgeryStatus.SCHEDULED);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "SURGERY_PRE_OP_CHECK",
                "SurgeryBooking", id, b.getPatientId(), "consent=" + r.consentVerified() + " checklist=" + r.preOpChecklistComplete());
        return mapper.toResponse(b);
    }

    @Override
    @Transactional
    public SurgeryBookingResponse start(UUID id) {
        Scope scope = scopes.hospitalScope();
        SurgeryBooking b = find(scope, id);
        if (b.getStatus() != SurgeryStatus.PRE_OP_CLEARED || !b.isConsentVerified() || !b.isPreOpChecklistComplete()) {
            throw new InvalidStateTransitionException("SURGERY_NOT_CLEARED",
                    "Surgery cannot start until consent is verified and the pre-operative checklist is complete.");
        }
        b.setStatus(SurgeryStatus.IN_PROGRESS);
        b.setActualStart(Instant.now());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "SURGERY_STARTED",
                "SurgeryBooking", id, b.getPatientId(), null);
        return mapper.toResponse(b);
    }

    @Override
    @Transactional
    public SurgeryBookingResponse complete(UUID id, CompleteSurgeryRequest r) {
        Scope scope = scopes.hospitalScope();
        SurgeryBooking b = find(scope, id);
        if (b.getStatus() != SurgeryStatus.IN_PROGRESS) {
            throw new InvalidStateTransitionException("Only a surgery in progress can be completed.");
        }
        b.setStatus(SurgeryStatus.COMPLETED);
        b.setActualEnd(Instant.now());
        b.setOperativeNotes(r.operativeNotes());
        b.setPostOpInstructions(r.postOpInstructions());
        if (!b.isChargePosted()) {
            var price = references.price(scope, b.getProcedureServiceId(), "GENERAL", null);
            charges.post(new ChargeRequest(ChargePublisher.key("SURGERY", b.getId()), scope.tenantId(), scope.hospitalId(),
                    b.getPatientId(), b.getPatientName(), b.getPatientUhid(), b.getEncounterId(), b.getAdmissionId(),
                    "treatment-service", "SURGERY", b.getId(), price.serviceId(), price.serviceCode(),
                    "Surgery - " + b.getProcedureName(), "SURGERY", BigDecimal.ONE, price.unitPrice(), price.taxPercent(),
                    price.hsnSacCode(), price.discountAllowed(), null, b.getSurgeonId(), Instant.now()));
            b.setChargePosted(true);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "SURGERY_COMPLETED",
                "SurgeryBooking", id, b.getPatientId(), null);
        log.info("Surgery completed id={}", id);
        return mapper.toResponse(b);
    }

    @Override
    @Transactional
    public SurgeryBookingResponse cancel(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        SurgeryBooking b = find(scope, id);
        if (b.getStatus() == SurgeryStatus.IN_PROGRESS || b.getStatus() == SurgeryStatus.COMPLETED || b.getStatus() == SurgeryStatus.CANCELLED) {
            throw new InvalidStateTransitionException("A surgery that is " + b.getStatus().name().toLowerCase().replace('_', ' ') + " cannot be cancelled.");
        }
        b.setStatus(SurgeryStatus.CANCELLED);
        b.setCancellationReason(reason);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "SURGERY_CANCELLED",
                "SurgeryBooking", id, b.getPatientId(), null);
        return mapper.toResponse(b);
    }

    private SurgeryBooking find(Scope scope, UUID id) {
        return bookings.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Surgery booking"));
    }
}
