package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.admission.dto.AdmissionDtos.AdmissionDetail;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.AdmitRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BillingBalance;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.InitiateDischargeRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.ObservationRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.TransferRequest;
import com.tattvamedha.moms.admission.dto.response.AdmissionResponse;
import com.tattvamedha.moms.admission.dto.response.DoctorRoundResponse;
import com.tattvamedha.moms.admission.dto.response.NursingObservationResponse;
import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.DoctorRound;
import com.tattvamedha.moms.admission.entity.NursingObservation;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.WardBed;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.entity.enums.DischargeType;
import com.tattvamedha.moms.admission.entity.enums.HousekeepingStatus;
import com.tattvamedha.moms.admission.mapper.AdmissionMapper;
import com.tattvamedha.moms.admission.mapper.BedOccupancyMapper;
import com.tattvamedha.moms.admission.mapper.DoctorRoundMapper;
import com.tattvamedha.moms.admission.mapper.NursingObservationMapper;
import com.tattvamedha.moms.admission.repository.AdmissionRepository;
import com.tattvamedha.moms.admission.repository.BedOccupancyRepository;
import com.tattvamedha.moms.admission.repository.DoctorRoundRepository;
import com.tattvamedha.moms.admission.repository.NursingObservationRepository;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.ChargePublisher;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** IPD lifecycle (Flows H and L). */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdmissionService {
    /** Queues push / in-app alerts through the outbox (optional so unit tests can construct this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    /** Used only for the capped total of very large lists (CappedPaging). */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cappedEntityManager;

    /** Phase 21: closes wristbands when an admission closes; observations need ward coverage. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WristbandService wristbandService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private NursingService nursingService;

    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final List<String> DOCTORS = List.of("DOCTOR");
    private static final Set<AdmissionStatus> ACTIVE = EnumSet.of(AdmissionStatus.ADMITTED, AdmissionStatus.DISCHARGE_INITIATED);

    private final AdmissionRepository admissions;
    private final BedOccupancyRepository occupancies;
    private final NursingObservationRepository observations;
    private final DoctorRoundRepository rounds;
    private final AdmissionMapper mapper;
    private final BedOccupancyMapper occupancyMapper;
    private final NursingObservationMapper observationMapper;
    private final DoctorRoundMapper roundMapper;
    private final BedManagementService beds;
    private final EmergencyService emergency;
    private final ReferenceDataClient references;
    private final InternalServiceClient client;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final ChargePublisher charges;

    @Transactional
    public AdmissionDetail admit(AdmitRequest r) {
        Scope scope = scopes.hospitalScope();
        if (admissions.existsByTenantIdAndHospitalIdAndPatientIdAndStatusIn(scope.tenantId(), scope.hospitalId(), r.patientId(), ACTIVE)) {
            throw new DuplicateResourceException("PATIENT_ALREADY_ADMITTED", "This patient already has an active admission.");
        }
        var patient = references.activePatient(scope, r.patientId());
        references.activeDepartment(scope, r.departmentId());
        var admitting = references.clinician(scope, r.admittingDoctorId(), r.departmentId(), DOCTORS);
        var attending = r.attendingDoctorId() == null || r.attendingDoctorId().equals(r.admittingDoctorId())
                ? admitting : references.clinician(scope, r.attendingDoctorId(), r.departmentId(), DOCTORS);
        WardBed bed = beds.lockAllocatable(scope, r.wardBedId());
        if (!bed.getWard().getId().equals(r.wardId())) {
            throw new BusinessRuleException("BED_NOT_IN_WARD", "The selected bed does not belong to the selected ward.");
        }
        Admission a = new Admission();
        a.setTenantId(scope.tenantId());
        a.setHospitalId(scope.hospitalId());
        a.setAdmissionNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "IPD"));
        a.setPatientId(patient.patientId());
        a.setPatientName(patient.fullName());
        a.setPatientUhid(patient.uhid());
        a.setPatientMrn(patient.mrn());
        a.setAdmissionType(r.admissionType());
        a.setAdmissionSource(r.admissionSource());
        a.setEncounterId(r.encounterId());
        a.setEmergencyVisitId(r.emergencyVisitId());
        a.setAdmittingDoctorId(admitting.staffId());
        a.setAdmittingDoctorName(admitting.displayName());
        a.setAttendingDoctorId(attending.staffId());
        a.setAttendingDoctorName(attending.displayName());
        a.setDepartmentId(r.departmentId());
        a.setWard(bed.getWard());
        a.setAdmittedAt(Instant.now());
        a.setExpectedDischargeDate(r.expectedDischargeDate());
        a.setProvisionalDiagnosis(r.provisionalDiagnosis());
        a.setStatus(AdmissionStatus.ADMITTED);
        a.setNursingClearance(false);
        a.setPharmacyClearance(false);
        a.setBillingClearance(false);
        admissions.saveAndFlush(a);
        beds.occupy(scope, a, bed, "Admission");
        if (r.emergencyVisitId() != null) {
            emergency.markAdmitted(scope, r.emergencyVisitId(), a.getId());
        }
        postBedChargeFor(scope, a, LocalDate.now(ZONE));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PATIENT_ADMITTED", "Admission",
                a.getId(), a.getPatientId(), bed.getWard().getCode() + "/" + bed.getBedNumber());
        log.info("Patient admitted admissionId={} number={} bed={}", a.getId(), a.getAdmissionNumber(), bed.getBedNumber());
        if (alerts != null) {
            // Ward nurses of this hospital: a new patient to receive and assess.
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "admission-new:" + a.getId(), null,
                    "admission.nursing.manage", "momsstaff://ward", "Admission", a.getId());
        }
        return detail(a);
    }

    @Transactional
    public AdmissionDetail transfer(UUID admissionId, TransferRequest r) {
        Scope scope = scopes.hospitalScope();
        Admission a = lock(scope, admissionId);
        if (a.getStatus() != AdmissionStatus.ADMITTED) {
            throw new InvalidStateTransitionException("Only an admitted patient can be transferred.");
        }
        if (a.getCurrentBed() != null && a.getCurrentBed().getId().equals(r.wardBedId())) {
            throw new BusinessRuleException("SAME_BED", "The patient is already in this bed.");
        }
        WardBed target = beds.lockAllocatable(scope, r.wardBedId());
        WardBed previous = a.getCurrentBed();
        String from = previous == null ? "-" : previous.getBedNumber();
        beds.release(a, HousekeepingStatus.CLEANING);
        beds.occupy(scope, a, target, r.reason(), previous);
        if (previous != null && !previous.getWard().getId().equals(target.getWard().getId()) && alerts != null && nursingService != null) {
            // Receiving ward: the nurses on duty there now see the patient and the outstanding tasks in their worklist.
            List<UUID> receiving = nursingService.onDutyStaff(scope.tenantId(), scope.hospitalId(), target.getWard().getId());
            if (!receiving.isEmpty()) {
                alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "ward-transfer:" + a.getId() + ":" + target.getId(),
                        receiving, null, "momsstaff://nursing", "Admission", a.getId());
            }
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PATIENT_TRANSFERRED", "Admission",
                a.getId(), a.getPatientId(), from + " -> " + target.getBedNumber() + ": " + r.reason());
        log.info("Patient transferred admissionId={} from={} to={}", a.getId(), from, target.getBedNumber());
        return detail(a);
    }

    @Transactional
    public NursingObservationResponse observe(UUID admissionId, ObservationRequest r) {
        Scope scope = scopes.hospitalScope();
        Admission a = active(scope, admissionId);
        if (nursingService != null) {
            nursingService.requireCareAccess(scope, a); // on duty for the patient's current ward, or exempt (physicians)
        }
        NursingObservation o = new NursingObservation();
        o.setTenantId(scope.tenantId());
        o.setHospitalId(scope.hospitalId());
        o.setAdmission(a);
        o.setObservationType(r.observationType());
        o.setObservedAt(Instant.now());
        o.setSummary(r.summary());
        o.setDetails(r.details());
        o.setRecordedBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
        o.setRecordedByName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        observations.save(o);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "NURSING_OBSERVATION", "Admission",
                a.getId(), a.getPatientId(), r.observationType().name());
        return observationMapper.toResponse(o);
    }

    @Transactional
    public DoctorRoundResponse round(UUID admissionId, RoundRequest r) {
        Scope scope = scopes.hospitalScope();
        Admission a = active(scope, admissionId);
        if (scope.actor().staffId() == null) {
            throw new BusinessRuleException("DOCTOR_REQUIRED", "Doctor rounds must be recorded by a doctor.");
        }
        var doctor = references.clinician(scope, scope.actor().staffId(), null, DOCTORS);
        DoctorRound d = new DoctorRound();
        d.setTenantId(scope.tenantId());
        d.setHospitalId(scope.hospitalId());
        d.setAdmission(a);
        d.setDoctorId(doctor.staffId());
        d.setDoctorName(doctor.displayName());
        d.setRoundAt(Instant.now());
        d.setFindings(r.findings());
        d.setPlan(r.plan());
        rounds.save(d);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DOCTOR_ROUND", "Admission",
                a.getId(), a.getPatientId(), null);
        return roundMapper.toResponse(d);
    }

    // ------------------------------------------------------------------ discharge (Flow L)

    @Transactional
    public AdmissionDetail initiateDischarge(UUID admissionId, InitiateDischargeRequest r) {
        Scope scope = scopes.hospitalScope();
        Admission a = lock(scope, admissionId);
        if (a.getStatus() != AdmissionStatus.ADMITTED) {
            throw new InvalidStateTransitionException("Discharge can be initiated only for an admitted patient.");
        }
        if (r.followUpDate() != null && r.followUpDate().isBefore(LocalDate.now(ZONE))) {
            throw new BusinessRuleException("INVALID_FOLLOW_UP_DATE", "Follow-up date cannot be in the past.");
        }
        a.setStatus(AdmissionStatus.DISCHARGE_INITIATED);
        a.setDischargeInitiatedAt(Instant.now());
        a.setDischargeType(r.dischargeType());
        a.setFinalDiagnosis(r.finalDiagnosis());
        a.setDischargeSummary(r.dischargeSummary());
        a.setFollowUpInstructions(r.followUpInstructions());
        a.setFollowUpDate(r.followUpDate());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DISCHARGE_INITIATED", "Admission",
                a.getId(), a.getPatientId(), r.dischargeType().name());
        return detail(a);
    }

    @Transactional
    public AdmissionDetail clearance(UUID admissionId, String clearance) {
        Scope scope = scopes.hospitalScope();
        Admission a = lock(scope, admissionId);
        if (a.getStatus() != AdmissionStatus.DISCHARGE_INITIATED) {
            throw new InvalidStateTransitionException("Clearances are recorded after discharge is initiated.");
        }
        switch (clearance) {
            case "NURSING" -> {
                requireAny(scope, "admission.nursing.manage");
                a.setNursingClearance(true);
            }
            case "PHARMACY" -> {
                requireAny(scope, "pharmacy.dispense");
                a.setPharmacyClearance(true);
            }
            default -> throw new BusinessRuleException("UNKNOWN_CLEARANCE", "Clearance must be NURSING or PHARMACY.");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DISCHARGE_CLEARANCE_" + clearance,
                "Admission", a.getId(), a.getPatientId(), null);
        return detail(a);
    }

    @Transactional
    public AdmissionDetail completeDischarge(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        Admission a = lock(scope, admissionId);
        if (a.getStatus() != AdmissionStatus.DISCHARGE_INITIATED) {
            throw new InvalidStateTransitionException("Initiate the discharge before completing it.");
        }
        boolean death = a.getDischargeType() == DischargeType.DEATH;
        boolean againstAdvice = a.getDischargeType() == DischargeType.LAMA || a.getDischargeType() == DischargeType.DAMA
                || a.getDischargeType() == DischargeType.ABSCONDED;
        if (!a.isNursingClearance() && !againstAdvice) {
            throw new BusinessRuleException("NURSING_CLEARANCE_PENDING", "Nursing clearance is pending.");
        }
        if (!a.isPharmacyClearance() && !death && !againstAdvice) {
            throw new BusinessRuleException("PHARMACY_CLEARANCE_PENDING", "Pharmacy clearance is pending.");
        }
        BillingBalance balance = client.getOptional("billing-service", "/api/v1/billing/internal/admissions/" + a.getId() + "/balance",
                        scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<BillingBalance>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new BusinessRuleException("BILLING_CLEARANCE_UNAVAILABLE", "Billing status could not be confirmed."));
        if (!balance.cleared() && !death && !scope.actor().has("admission.discharge.override-billing")) {
            throw new BusinessRuleException("BILLING_CLEARANCE_PENDING",
                    "Outstanding amount " + balance.balanceDue().add(balance.unbilledAmount()).toPlainString()
                            + " must be settled (or approved as credit) before discharge.");
        }
        // Phase 21: a running infusion must be stopped or completed (and charted) before the patient leaves.
        OpenCare open;
        try {
            open = client.getOptional("treatment-service", "/api/v1/treatments/internal/nursing/admissions/" + a.getId() + "/open-care",
                            scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<OpenCare>>() { })
                    .map(ApiResponse::data).orElse(null);
        } catch (RuntimeException e) {
            throw new BusinessRuleException("NURSING_STATUS_UNAVAILABLE", "Running infusions could not be checked. Try again in a moment.");
        }
        if (open != null && open.runningInfusions() > 0) {
            throw new BusinessRuleException("INFUSION_RUNNING", open.runningInfusions()
                    + " infusion(s) are still running. The nurse must complete or stop them before discharge.");
        }
        a.setBillingClearance(true);
        a.setStatus(AdmissionStatus.DISCHARGED);
        a.setDischargedAt(Instant.now());
        beds.release(a, HousekeepingStatus.CLEANING); // bed returns to service only after housekeeping marks it READY
        if (wristbandService != null) {
            wristbandService.revokeForClosedAdmission(a.getId(), scope.actor().auditId(), "Patient discharged");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PATIENT_DISCHARGED", "Admission",
                a.getId(), a.getPatientId(), a.getDischargeType().name() + (balance.cleared() ? "" : " (billing override)"));
        log.info("Patient discharged admissionId={} type={}", a.getId(), a.getDischargeType());
        closeNursingQueue(scope, a.getId());
        return detail(a);
    }

    @Transactional
    public AdmissionDetail cancel(UUID admissionId, String reason) {
        Scope scope = scopes.hospitalScope();
        Admission a = lock(scope, admissionId);
        if (a.getStatus() != AdmissionStatus.ADMITTED) {
            throw new InvalidStateTransitionException("Only an active admission can be cancelled.");
        }
        if (a.getAdmittedAt().isBefore(Instant.now().minusSeconds(24 * 3600))) {
            throw new BusinessRuleException("ADMISSION_CANCEL_WINDOW", "Admissions older than 24 hours must be discharged, not cancelled.");
        }
        a.setStatus(AdmissionStatus.CANCELLED);
        a.setCancellationReason(reason);
        beds.release(a, HousekeepingStatus.CLEANING);
        if (wristbandService != null) {
            wristbandService.revokeForClosedAdmission(a.getId(), scope.actor().auditId(), "Admission cancelled");
        }
        closeNursingQueue(scope, a.getId());
        charges.cancel(scope.tenantId(), scope.hospitalId(), "BED_DAY", bedDaySource(a, a.getAdmittedAt().atZone(ZONE).toLocalDate()), reason);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ADMISSION_CANCELLED", "Admission",
                a.getId(), a.getPatientId(), reason);
        return detail(a);
    }

    // ------------------------------------------------------------------ queries

    @Transactional // writes a clinical-access audit record
    public AdmissionDetail get(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        Admission a = admissions.findByIdAndTenantIdAndHospitalId(admissionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "ADMISSION_VIEWED", "Admission",
                a.getId(), a.getPatientId(), null);
        return detail(a);
    }

    @Transactional(readOnly = true)
    public PageResponse<AdmissionResponse> list(AdmissionStatus status, UUID wardId, UUID patientId, String q, int page, int size) {
        return list(status, wardId, patientId, q, false, page, size);
    }

    /** {@code mine}: only admissions where the signed-in doctor is the attending doctor (Phase 21 "My inpatients"). */
    @Transactional(readOnly = true)
    public PageResponse<AdmissionResponse> list(AdmissionStatus status, UUID wardId, UUID patientId, String q, boolean mine, int page, int size) {
        Scope scope = scopes.hospitalScope();
        UUID attending = null;
        if (mine) {
            attending = scope.actor().staffId();
            if (attending == null) {
                return PageResponse.capped(List.of(), page, size, 0);
            }
        }
        var spec = Specs.<Admission>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status),
                Specs.eq("ward.id", wardId), Specs.eq("patientId", patientId), Specs.eq("attendingDoctorId", attending),
                Specs.search(q, "admissionNumber", "patientName", "patientUhid", "patientMrn"));
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(admissions, cappedEntityManager, Admission.class, spec, PageRequests.of(page, size, "admittedAt,desc",
                Set.of("admittedAt", "admissionNumber"), "admittedAt,desc"), mapper::toResponse);
    }

    // ------------------------------------------------------------------ bed-day charges

    /** Midnight census: one bed-day charge per active admission per day (idempotent per admission+date). */
    @Scheduled(cron = "${moms.admission.bed-charge-cron:0 10 0 * * *}", zone = "Asia/Kolkata")
    @Transactional
    public void midnightCensus() {
        LocalDate today = LocalDate.now(ZONE);
        for (Admission a : admissions.findByStatusIn(ACTIVE)) {
            try {
                postBedChargeFor(new Scope(a.getTenantId(), a.getHospitalId(), null), a, today);
            } catch (RuntimeException ex) {
                log.warn("Bed charge deferred admissionId={} reason={}", a.getId(), ex.getMessage());
            }
        }
    }

    private void postBedChargeFor(Scope scope, Admission a, LocalDate day) {
        Ward ward = a.getWard();
        if (ward.getBedChargeServiceId() == null) {
            return; // ward configured without a bed tariff (e.g. daycare): nothing to post
        }
        if (a.getLastBedChargeDate() != null && !day.isAfter(a.getLastBedChargeDate())) {
            return;
        }
        var price = references.price(scope, ward.getBedChargeServiceId(), ward.getTariffClass(), day);
        charges.post(new ChargeRequest("charge:BED_DAY:" + a.getId() + ":" + day, scope.tenantId(), scope.hospitalId(),
                a.getPatientId(), a.getPatientName(), a.getPatientUhid(), null, a.getId(), "admission-service", "BED_DAY",
                bedDaySource(a, day), price.serviceId(), price.serviceCode(),
                "Bed charges - " + ward.getName() + " (" + day + ")", "BED_CHARGE", BigDecimal.ONE, price.unitPrice(),
                price.taxPercent(), price.hsnSacCode(), price.discountAllowed(), a.getDepartmentId(), a.getAttendingDoctorId(), Instant.now()));
        a.setLastBedChargeDate(day);
    }

    /** Stable source id per admission-day so the charge can be cancelled individually. */
    static UUID bedDaySource(Admission a, LocalDate day) {
        return UUID.nameUUIDFromBytes((a.getId() + ":" + day).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ helpers

    /** Scheduled doses still open are cancelled in treatment-service (charted doses and infusions stay on record). */
    private void closeNursingQueue(Scope scope, UUID admissionId) {
        try {
            client.post("treatment-service", "/api/v1/treatments/internal/nursing/admissions/" + admissionId + "/close",
                    scope.tenantId(), scope.hospitalId(), "nursing-close:" + admissionId, java.util.Map.of(),
                    new ParameterizedTypeReference<ApiResponse<Integer>>() { });
        } catch (RuntimeException e) {
            // The worklist only shows active admissions and charting checks the admission is open, so nothing can be
            // given against a closed admission even if this call is retried later.
            log.warn("Could not close nursing queue for admissionId={}: {}", admissionId, e.getMessage());
        }
    }

    public record OpenCare(long runningInfusions, long openDoses) {
    }

    private Admission lock(Scope scope, UUID id) {
        return admissions.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Admission"));
    }

    private Admission active(Scope scope, UUID id) {
        Admission a = admissions.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
        if (!ACTIVE.contains(a.getStatus())) {
            throw new InvalidStateTransitionException("ADMISSION_CLOSED", "This admission is closed.");
        }
        return a;
    }

    private static void requireAny(Scope scope, String authority) {
        if (!scope.actor().has(authority)) {
            throw new com.tattvamedha.moms.common.exception.ScopeViolationException("ACCESS_DENIED",
                    "You do not have permission to record this clearance.");
        }
    }

    private AdmissionDetail detail(Admission a) {
        return new AdmissionDetail(mapper.toResponse(a), a.getCurrentBed() == null ? null : a.getCurrentBed().getBedNumber(),
                occupancies.findByAdmission_IdOrderByOccupiedAtAsc(a.getId()).stream().map(occupancyMapper::toResponse).toList(),
                observations.findByAdmission_IdOrderByObservedAtDesc(a.getId()).stream().map(observationMapper::toResponse).toList(),
                rounds.findByAdmission_IdOrderByRoundAtDesc(a.getId()).stream().map(roundMapper::toResponse).toList(),
                ACTIVE.contains(a.getStatus()) ? com.tattvamedha.moms.admission.dto.AdmissionDtos.location(a.getCurrentBed()) : null);
    }
}
