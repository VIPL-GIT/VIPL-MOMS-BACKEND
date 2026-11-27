package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.admission.dto.AdmissionDtos.AssignDoctorRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.DispositionRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.RegisterEmergencyRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.TriageRequest;
import com.tattvamedha.moms.admission.dto.response.EmergencyVisitResponse;
import com.tattvamedha.moms.admission.entity.EmergencyVisit;
import com.tattvamedha.moms.admission.entity.enums.EmergencyStatus;
import com.tattvamedha.moms.admission.entity.enums.TriageLevel;
import com.tattvamedha.moms.admission.mapper.EmergencyVisitMapper;
import com.tattvamedha.moms.admission.repository.EmergencyVisitRepository;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Emergency department: registration, triage, doctor assignment and disposition (Flow K). */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmergencyService {

    private static final Set<EmergencyStatus> OPEN = EnumSet.of(EmergencyStatus.WAITING_TRIAGE, EmergencyStatus.TRIAGED,
            EmergencyStatus.UNDER_TREATMENT, EmergencyStatus.OBSERVATION);
    private static final Set<EmergencyStatus> DISPOSITIONS = EnumSet.of(EmergencyStatus.DISCHARGED, EmergencyStatus.REFERRED,
            EmergencyStatus.LAMA, EmergencyStatus.DECEASED, EmergencyStatus.OBSERVATION);

    private final EmergencyVisitRepository visits;
    private final EmergencyVisitMapper mapper;
    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;

    @Transactional
    public EmergencyVisitResponse register(RegisterEmergencyRequest r) {
        Scope scope = scopes.hospitalScope();
        boolean mlc = Boolean.TRUE.equals(r.medicoLegalCase());
        if (mlc && (r.mlcNumber() == null || r.mlcNumber().isBlank())) {
            throw new BusinessRuleException("MLC_NUMBER_REQUIRED", "A medico-legal case requires the MLC number.");
        }
        var patient = references.activePatient(scope, r.patientId());
        EmergencyVisit v = new EmergencyVisit();
        v.setTenantId(scope.tenantId());
        v.setHospitalId(scope.hospitalId());
        v.setErNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "ER"));
        v.setPatientId(patient.patientId());
        v.setPatientName(patient.fullName());
        v.setPatientUhid(patient.uhid());
        v.setArrivalAt(Instant.now());
        v.setArrivalMode(r.arrivalMode());
        v.setChiefComplaint(r.chiefComplaint());
        v.setStatus(EmergencyStatus.WAITING_TRIAGE);
        v.setMedicoLegalCase(mlc);
        v.setMlcNumber(r.mlcNumber());
        v.setPoliceStation(r.policeStation());
        visits.save(v);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, mlc ? "EMERGENCY_MLC_REGISTERED" : "EMERGENCY_REGISTERED",
                "EmergencyVisit", v.getId(), v.getPatientId(), r.arrivalMode().name());
        log.info("Emergency visit registered id={} er={} mlc={}", v.getId(), v.getErNumber(), mlc);
        return mapper.toResponse(v);
    }

    @Transactional
    public EmergencyVisitResponse triage(UUID id, TriageRequest r) {
        Scope scope = scopes.hospitalScope();
        EmergencyVisit v = find(scope, id);
        if (!OPEN.contains(v.getStatus())) {
            throw new InvalidStateTransitionException("This emergency visit is closed.");
        }
        v.setTriageLevel(r.triageLevel());
        v.setTriageNotes(r.triageNotes());
        v.setBayNumber(r.bayNumber());
        v.setTriagedAt(Instant.now());
        v.setTriagedBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
        if (v.getStatus() == EmergencyStatus.WAITING_TRIAGE) {
            v.setStatus(EmergencyStatus.TRIAGED);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "EMERGENCY_TRIAGED", "EmergencyVisit",
                v.getId(), v.getPatientId(), r.triageLevel().name());
        return mapper.toResponse(v);
    }

    @Transactional
    public EmergencyVisitResponse assignDoctor(UUID id, AssignDoctorRequest r) {
        Scope scope = scopes.hospitalScope();
        EmergencyVisit v = find(scope, id);
        if (v.getStatus() == EmergencyStatus.WAITING_TRIAGE && v.getTriageLevel() == null) {
            throw new BusinessRuleException("TRIAGE_REQUIRED", "Triage the patient before assigning a doctor.");
        }
        if (!OPEN.contains(v.getStatus())) {
            throw new InvalidStateTransitionException("This emergency visit is closed.");
        }
        var doctor = references.clinician(scope, r.doctorId(), null, List.of("DOCTOR"));
        v.setAssignedDoctorId(doctor.staffId());
        v.setAssignedDoctorName(doctor.displayName());
        v.setStatus(EmergencyStatus.UNDER_TREATMENT);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "EMERGENCY_DOCTOR_ASSIGNED", "EmergencyVisit",
                v.getId(), v.getPatientId(), doctor.displayName());
        return mapper.toResponse(v);
    }

    @Transactional
    public EmergencyVisitResponse disposition(UUID id, DispositionRequest r) {
        Scope scope = scopes.hospitalScope();
        EmergencyVisit v = find(scope, id);
        if (!OPEN.contains(v.getStatus())) {
            throw new InvalidStateTransitionException("This emergency visit is already closed.");
        }
        if (!DISPOSITIONS.contains(r.disposition())) {
            throw new BusinessRuleException("INVALID_DISPOSITION",
                    "Use the admission workflow to admit; otherwise choose discharged, referred, LAMA, deceased or observation.");
        }
        if (v.getAssignedDoctorId() == null && r.disposition() != EmergencyStatus.LAMA) {
            throw new BusinessRuleException("DOCTOR_REQUIRED", "A doctor must be assigned before disposition.");
        }
        v.setStatus(r.disposition());
        v.setDispositionNotes(r.notes());
        if (r.disposition() != EmergencyStatus.OBSERVATION) {
            v.setDispositionAt(Instant.now());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "EMERGENCY_DISPOSITION_" + r.disposition(),
                "EmergencyVisit", v.getId(), v.getPatientId(), null);
        return mapper.toResponse(v);
    }

    /** Called by the admission workflow when an ER patient is admitted. */
    @Transactional
    public void markAdmitted(Scope scope, UUID visitId, UUID admissionId) {
        EmergencyVisit v = find(scope, visitId);
        if (!OPEN.contains(v.getStatus())) {
            throw new InvalidStateTransitionException("This emergency visit is already closed.");
        }
        v.setStatus(EmergencyStatus.ADMITTED);
        v.setAdmissionId(admissionId);
        v.setDispositionAt(Instant.now());
    }

    /** Live ER board, most urgent first. */
    @Transactional(readOnly = true)
    public List<EmergencyVisitResponse> board() {
        Scope scope = scopes.hospitalScope();
        return visits.findAll(Specs.<EmergencyVisit>all(Specs.hospital(scope.tenantId(), scope.hospitalId()))).stream()
                .filter(v -> OPEN.contains(v.getStatus()))
                .sorted(Comparator.comparing((EmergencyVisit v) -> v.getTriageLevel() == null ? -1 : v.getTriageLevel().ordinal())
                        .thenComparing(EmergencyVisit::getArrivalAt))
                .map(mapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public EmergencyVisitResponse get(UUID id) {
        return mapper.toResponse(find(scopes.hospitalScope(), id));
    }

    private EmergencyVisit find(Scope scope, UUID id) {
        return visits.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Emergency visit"));
    }

    @SuppressWarnings("unused")
    private static final TriageLevel MOST_URGENT = TriageLevel.RESUSCITATION;
}
