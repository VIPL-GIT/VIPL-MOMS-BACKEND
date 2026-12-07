package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.admission.dto.AdmissionDtos.AdmissionDetail;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.AdmitRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BillingBalance;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.InitiateDischargeRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.ObservationRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.TransferRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.UpdateAdmissionRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.AdmissionChangeResponse;
import com.tattvamedha.moms.admission.entity.AdmissionChange;
import com.tattvamedha.moms.admission.repository.AdmissionChangeRepository;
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
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundAddendumResponse;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundAwaitingConfirmation;
import com.tattvamedha.moms.admission.entity.DoctorRoundAddendum;
import com.tattvamedha.moms.admission.repository.DoctorRoundAddendumRepository;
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

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;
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
    /** Phase 25: who is responsible for the patient; clinical writes need membership. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CareTeamService careTeam;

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
    private final AdmissionChangeRepository changes;
    private final DoctorRoundAddendumRepository addenda;

    /**
     * Phase 24: room charges are computed by billing from bed occupancy. The old per-day posting from this service is
     * kept only behind this switch for hospitals that have not moved yet (default off).
     */
    @org.springframework.beans.factory.annotation.Value("${moms.admission.legacy-bed-charges:false}")
    private boolean legacyBedCharges;

    @Transactional
    public AdmissionDetail admit(AdmitRequest r) {
        Scope scope = scopes.hospitalScope();
        if (admissions.existsByTenantIdAndHospitalIdAndPatientIdAndStatusIn(scope.tenantId(), scope.hospitalId(), r.patientId(), ACTIVE)) {
            throw new DuplicateResourceException("PATIENT_ALREADY_ADMITTED", "This patient already has an active admission.");
        }
        var patient = references.activePatient(scope, r.patientId());
        var admitDepartment = references.activeDepartment(scope, r.departmentId());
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
        if (careTeam != null) {
            careTeam.seed(scope, a, admitDepartment == null ? null : admitDepartment.name());
        }
        if (r.emergencyVisitId() != null) {
            emergency.markAdmitted(scope, r.emergencyVisitId(), a.getId());
        }
        if (legacyBedCharges) {
            postBedChargeFor(scope, a, LocalDate.now(ZONE));
        } else {
            charges.openAdmissionAccount(scope.tenantId(), scope.hospitalId(), a.getId(), a.getPatientId(), a.getPatientName(),
                    a.getPatientUhid(), a.getAdmittedAt());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PATIENT_ADMITTED", "Admission",
                a.getId(), a.getPatientId(), bed.getWard().getCode() + "/" + bed.getBedNumber());
        log.info("Patient admitted admissionId={} number={} bed={}", a.getId(), a.getAdmissionNumber(), bed.getBedNumber());
        if (alerts != null) {
            // Ward nurses of this hospital: a new patient to receive and assess.
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "admission-new:" + a.getId(), null,
                    "admission.nursing.manage", "momsstaff://ward", "Admission", a.getId());
        }
        tellPatient(scope, a, "Admitted to hospital", "admitted");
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

    /** Readable names of the editable fields (the change history and the patient timeline use them). */
    static final java.util.Map<String, String> FIELD_LABELS = java.util.Map.of(
            "ATTENDING_DOCTOR", "Attending doctor", "DEPARTMENT", "Department", "ADMISSION_TYPE", "Admission type",
            "ADMISSION_SOURCE", "Admission source", "PROVISIONAL_DIAGNOSIS", "Provisional diagnosis",
            "EXPECTED_DISCHARGE_DATE", "Expected discharge date");

    /**
     * Phase 22c: correct the details of an admitted patient. Only fields whose value differs are changed; each one is
     * kept in the change history with its old and new value, the reason and who changed it.
     */
    @Transactional
    public AdmissionDetail update(UUID admissionId, UpdateAdmissionRequest r) {
        Scope scope = scopes.hospitalScope();
        Admission a = lock(scope, admissionId);
        if (a.getStatus() != AdmissionStatus.ADMITTED) {
            throw new InvalidStateTransitionException("ADMISSION_NOT_EDITABLE",
                    "Admission details can be changed only while the patient is admitted (not after discharge has started).");
        }
        String diagnosis = r.provisionalDiagnosis().trim();
        boolean departmentChanged = !r.departmentId().equals(a.getDepartmentId());
        boolean doctorChanged = !r.attendingDoctorId().equals(a.getAttendingDoctorId());
        boolean dateChanged = !java.util.Objects.equals(r.expectedDischargeDate(), a.getExpectedDischargeDate());
        if (!departmentChanged && !doctorChanged && r.admissionType() == a.getAdmissionType()
                && r.admissionSource() == a.getAdmissionSource() && diagnosis.equals(a.getProvisionalDiagnosis()) && !dateChanged) {
            throw new BusinessRuleException("NO_CHANGES", "Nothing was changed.");
        }
        if (dateChanged && r.expectedDischargeDate() != null && r.expectedDischargeDate().isBefore(LocalDate.now(ZONE))) {
            throw new BusinessRuleException("EXPECTED_DISCHARGE_IN_PAST", "Expected discharge date cannot be in the past.");
        }
        UUID group = UUID.randomUUID();
        Instant now = Instant.now();
        List<AdmissionChange> rows = new java.util.ArrayList<>();
        java.util.function.BiConsumer<String, String[]> record = (field, values) -> {
            AdmissionChange c = new AdmissionChange();
            c.setTenantId(scope.tenantId());
            c.setHospitalId(scope.hospitalId());
            c.setAdmissionId(a.getId());
            c.setChangeGroup(group);
            c.setField(field);
            c.setOldValue(values[0]);
            c.setNewValue(values[1]);
            c.setReason(r.reason().trim());
            c.setChangedBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
            c.setChangedByName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
            c.setChangedAt(now);
            rows.add(c);
        };
        if (departmentChanged) {
            var department = references.activeDepartment(scope, r.departmentId());
            record.accept("DEPARTMENT", new String[]{departmentName(a.getTenantId(), a.getHospitalId(), a.getDepartmentId()), department.name()});
        }
        if (departmentChanged || doctorChanged) {
            // The attending doctor (new, or the current one when only the department changes) must work in the department.
            var attending = references.clinician(scope, r.attendingDoctorId(), r.departmentId(), DOCTORS);
            if (doctorChanged) {
                record.accept("ATTENDING_DOCTOR", new String[]{a.getAttendingDoctorName(), attending.displayName()});
            }
            a.setAttendingDoctorId(attending.staffId());
            a.setAttendingDoctorName(attending.displayName());
            a.setDepartmentId(r.departmentId());
        }
        if (r.admissionType() != a.getAdmissionType()) {
            record.accept("ADMISSION_TYPE", new String[]{a.getAdmissionType().name(), r.admissionType().name()});
            a.setAdmissionType(r.admissionType());
        }
        if (r.admissionSource() != a.getAdmissionSource()) {
            record.accept("ADMISSION_SOURCE", new String[]{a.getAdmissionSource().name(), r.admissionSource().name()});
            a.setAdmissionSource(r.admissionSource());
        }
        if (!diagnosis.equals(a.getProvisionalDiagnosis())) {
            record.accept("PROVISIONAL_DIAGNOSIS", new String[]{a.getProvisionalDiagnosis(), diagnosis});
            a.setProvisionalDiagnosis(diagnosis);
        }
        if (dateChanged) {
            record.accept("EXPECTED_DISCHARGE_DATE", new String[]{
                    a.getExpectedDischargeDate() == null ? null : a.getExpectedDischargeDate().toString(),
                    r.expectedDischargeDate() == null ? null : r.expectedDischargeDate().toString()});
            a.setExpectedDischargeDate(r.expectedDischargeDate());
        }
        admissions.saveAndFlush(a);
        changes.saveAll(rows);
        if (doctorChanged && careTeam != null) {
            careTeam.attendingChanged(scope, a, departmentName(a.getTenantId(), a.getHospitalId(), a.getDepartmentId()), r.reason().trim());
        }
        // Field names only: the audit trail carries no clinical text.
        String fields = String.join(", ", rows.stream().map(AdmissionChange::getField).toList());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "ADMISSION_UPDATED", "Admission",
                a.getId(), a.getPatientId(), fields);
        log.info("Admission updated admissionId={} fields={}", a.getId(), fields);
        return detail(a);
    }

    /** Name of a department for display; the department may since have been deactivated. */
    private String departmentName(UUID tenantId, UUID hospitalId, UUID departmentId) {
        if (departmentId == null) {
            return null;
        }
        try {
            var found = client.getOptional("department-service", "/internal/departments/" + departmentId, tenantId,
                    hospitalId, new ParameterizedTypeReference<ReferenceDataClient.DepartmentRef>() { });
            return found == null ? null : found.map(ReferenceDataClient.DepartmentRef::name).orElse(null);
        } catch (RuntimeException e) {
            log.debug("Department name unavailable departmentId={}", departmentId);
            return null;
        }
    }

    private static AdmissionChangeResponse toChange(AdmissionChange c) {
        return new AdmissionChangeResponse(c.getId(), c.getChangeGroup(), c.getField(), FIELD_LABELS.getOrDefault(c.getField(), c.getField()),
                c.getOldValue(), c.getNewValue(), c.getReason(), c.getChangedBy(), c.getChangedByName(), c.getChangedAt());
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

    /** Lets ward staff write a round down for the doctor who saw the patient (the doctor then confirms it). */
    public static final String RECORD_FOR_DOCTOR = "admission.round.record_for_doctor";
    private static final String DOCTOR_NOTES = "treatment.encounter.manage";
    private static final java.time.Duration LATE_ENTRY_LIMIT = java.time.Duration.ofHours(48);

    /**
     * Phase 22d: a ward round by any doctor of the hospital. The record keeps which doctor saw the patient and in what
     * capacity (attending, admitting or another doctor), when, their findings and instructions, and who wrote the
     * entry. A round written down for a doctor by someone else awaits that doctor's confirmation.
     */
    @Transactional
    public DoctorRoundResponse round(UUID admissionId, RoundRequest r) {
        Scope scope = scopes.hospitalScope();
        Admission a = active(scope, admissionId);
        UUID me = scope.actor().staffId();
        boolean self = r.doctorId() == null || r.doctorId().equals(me);
        ReferenceDataClient.ClinicianRef doctor;
        if (self) {
            if (me == null || !scope.actor().has(DOCTOR_NOTES)) {
                throw new BusinessRuleException("DOCTOR_REQUIRED",
                        "Choose the doctor who saw the patient. Only a doctor can record a round under their own name.");
            }
            doctor = references.clinician(scope, me, null, DOCTORS);
            if (careTeam != null) {
                careTeam.requireMember(scope, a, me, true);
            }
        } else {
            if (!scope.actor().has(RECORD_FOR_DOCTOR)) {
                throw new ScopeViolationException("ROUND_FOR_DOCTOR_NOT_ALLOWED",
                        "You can record rounds only under your own name.");
            }
            if (nursingService != null) {
                nursingService.requireCareAccess(scope, a); // ward staff write rounds down only for wards they are on duty for
            }
            doctor = references.clinician(scope, r.doctorId(), null, DOCTORS);
            if (careTeam != null) {
                careTeam.requireMember(scope, a, r.doctorId(), false);
            }
        }
        Instant now = Instant.now();
        Instant seenAt = r.seenAt() == null ? now : r.seenAt();
        if (seenAt.isAfter(now.plusSeconds(120))) {
            throw new BusinessRuleException("ROUND_IN_FUTURE", "The time the doctor saw the patient cannot be in the future.");
        }
        if (seenAt.isBefore(a.getAdmittedAt())) {
            throw new BusinessRuleException("ROUND_BEFORE_ADMISSION", "The round cannot be before the admission.");
        }
        if (seenAt.isBefore(now.minus(LATE_ENTRY_LIMIT))) {
            throw new BusinessRuleException("ROUND_TOO_OLD",
                    "Rounds can be entered up to 48 hours late. For an older round, add an addendum to a recorded round.");
        }
        if (r.nextReviewAt() != null && (!r.nextReviewAt().isAfter(seenAt) || r.nextReviewAt().isAfter(seenAt.plus(java.time.Duration.ofDays(30))))) {
            throw new BusinessRuleException("NEXT_REVIEW_INVALID", "Next review must be after the round and within 30 days.");
        }
        if (r.startedAt() != null && (r.startedAt().isAfter(now.plusSeconds(120)) || r.startedAt().isBefore(a.getAdmittedAt())
                || r.startedAt().isBefore(now.minus(LATE_ENTRY_LIMIT)))) {
            throw new BusinessRuleException("ROUND_START_INVALID", "The round start time is not valid.");
        }
        DoctorRound d = new DoctorRound();
        d.setStartedAt(r.startedAt());
        d.setRoundSessionId(r.roundSessionId());
        d.setTenantId(scope.tenantId());
        d.setHospitalId(scope.hospitalId());
        d.setAdmission(a);
        d.setDoctorId(doctor.staffId());
        d.setDoctorName(doctor.displayName());
        List<String> teamRoles = careTeam == null ? List.of() : careTeam.rolesOf(scope, a.getId(), doctor.staffId());
        d.setDoctorRelation(doctor.staffId().equals(a.getAttendingDoctorId()) ? "ATTENDING"
                : !teamRoles.isEmpty() ? teamRoles.get(0)
                : doctor.staffId().equals(a.getAdmittingDoctorId()) ? "ADMITTING" : "OTHER");
        d.setRoundType(r.roundType() == null ? com.tattvamedha.moms.admission.entity.enums.RoundType.ROUTINE : r.roundType());
        d.setRoundAt(seenAt);
        d.setPatientCondition(r.patientCondition());
        d.setComplaints(blankToNull(r.complaints()));
        d.setFindings(r.findings().trim());
        d.setAssessment(blankToNull(r.assessment()));
        d.setPlan(blankToNull(r.plan()));
        d.setNursingInstructions(blankToNull(r.nursingInstructions()));
        d.setNextReviewAt(r.nextReviewAt());
        d.setRecordedBy(me != null ? me : scope.actor().userId());
        d.setRecordedByName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        d.setRecordedOnBehalf(!self);
        d.setConfirmedAt(self ? now : null);
        rounds.save(d);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DOCTOR_ROUND", "Admission",
                a.getId(), a.getPatientId(), d.getRoundType() + (self ? "" : " recorded for " + doctor.staffId()));
        if (alerts != null) {
            if (d.getNursingInstructions() != null && nursingService != null && a.getWard() != null) {
                // The nurses on duty for the patient's ward see the doctor's new instructions.
                List<UUID> onDuty = nursingService.onDutyStaff(scope.tenantId(), scope.hospitalId(), a.getWard().getId());
                if (!onDuty.isEmpty()) {
                    alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "round-instructions:" + d.getId(),
                            onDuty, null, "momsstaff://nursing", "Admission", a.getId());
                }
            }
            if (!self) {
                alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "round-confirm:" + d.getId(),
                        List.of(doctor.staffId()), null, "momsstaff://ward", "Admission", a.getId());
            }
        }
        return roundMapper.toResponse(d);
    }

    /** The doctor confirms a round that was written down for them. */
    @Transactional
    public AdmissionDetail confirmRound(UUID admissionId, UUID roundId) {
        Scope scope = scopes.hospitalScope();
        DoctorRound d = roundOf(scope, admissionId, roundId);
        if (!d.isRecordedOnBehalf() || d.getConfirmedAt() != null) {
            throw new BusinessRuleException("ROUND_ALREADY_CONFIRMED", "This round does not need confirmation.");
        }
        if (!d.getDoctorId().equals(scope.actor().staffId())) {
            throw new ScopeViolationException("ROUND_CONFIRM_NOT_ALLOWED", "Only " + d.getDoctorName() + " can confirm this round.");
        }
        d.setConfirmedAt(Instant.now());
        rounds.save(d);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DOCTOR_ROUND_CONFIRMED", "Admission",
                d.getAdmission().getId(), d.getAdmission().getPatientId(), null);
        return detail(d.getAdmission());
    }

    /** A later correction or addition to a round, by its doctor or by the person who wrote it. The round is not changed. */
    @Transactional
    public AdmissionDetail addRoundAddendum(UUID admissionId, UUID roundId, String note) {
        Scope scope = scopes.hospitalScope();
        DoctorRound d = roundOf(scope, admissionId, roundId);
        if (d.getAdmission().getStatus() == AdmissionStatus.CANCELLED) {
            throw new InvalidStateTransitionException("ADMISSION_CANCELLED", "This admission was cancelled.");
        }
        UUID me = scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId();
        if (!d.getDoctorId().equals(me) && !me.equals(d.getRecordedBy())) {
            throw new ScopeViolationException("ROUND_ADDENDUM_NOT_ALLOWED",
                    "Only " + d.getDoctorName() + " or the person who wrote the round can add to it.");
        }
        DoctorRoundAddendum n = new DoctorRoundAddendum();
        n.setTenantId(scope.tenantId());
        n.setHospitalId(scope.hospitalId());
        n.setRoundId(d.getId());
        n.setNote(note.trim());
        n.setAddedBy(me);
        n.setAddedByName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        n.setAddedAt(Instant.now());
        addenda.save(n);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DOCTOR_ROUND_ADDENDUM", "Admission",
                d.getAdmission().getId(), d.getAdmission().getPatientId(), null);
        return detail(d.getAdmission());
    }

    /** Phase 23: the last round and latest observations of each admission, for the doctor's ward-round list. */
    @Transactional(readOnly = true)
    public List<com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundOverview> roundOverview(List<UUID> admissionIds) {
        Scope scope = scopes.hospitalScope();
        if (admissionIds.isEmpty()) {
            return List.of();
        }
        // Only admissions of the caller's hospital are answered.
        java.util.Set<UUID> allowed = admissions.findAllById(admissionIds).stream()
                .filter(a -> a.getTenantId().equals(scope.tenantId()) && a.getHospitalId().equals(scope.hospitalId()))
                .map(Admission::getId).collect(java.util.stream.Collectors.toSet());
        if (allowed.isEmpty()) {
            return List.of();
        }
        java.util.Map<UUID, DoctorRound> last = new java.util.HashMap<>();
        rounds.latestFor(allowed).forEach(r -> last.putIfAbsent(r.getAdmission().getId(), r));
        java.util.Map<UUID, Long> awaiting = new java.util.HashMap<>();
        for (Object[] row : rounds.awaitingConfirmationCounts(allowed)) {
            awaiting.put((UUID) row[0], (Long) row[1]);
        }
        java.util.Map<UUID, com.tattvamedha.moms.admission.entity.NursingObservation> vitals = new java.util.HashMap<>();
        java.util.Map<UUID, com.tattvamedha.moms.admission.entity.NursingObservation> notes = new java.util.HashMap<>();
        for (var o : observations.latestFor(allowed, List.of(com.tattvamedha.moms.admission.entity.enums.ObservationType.VITALS,
                com.tattvamedha.moms.admission.entity.enums.ObservationType.NURSING_NOTE))) {
            (o.getObservationType() == com.tattvamedha.moms.admission.entity.enums.ObservationType.VITALS ? vitals : notes)
                    .putIfAbsent(o.getAdmission().getId(), o);
        }
        return admissionIds.stream().filter(allowed::contains).distinct().map(id -> {
            DoctorRound r = last.get(id);
            return new com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundOverview(id, r == null ? null : r.getRoundAt(),
                    r == null ? null : r.getDoctorName(), r == null ? null : r.getPatientCondition(), r == null ? null : r.getNextReviewAt(),
                    awaiting.getOrDefault(id, 0L), latest(vitals.get(id)), latest(notes.get(id)));
        }).toList();
    }

    private static com.tattvamedha.moms.admission.dto.AdmissionDtos.LatestObservation latest(com.tattvamedha.moms.admission.entity.NursingObservation o) {
        return o == null ? null : new com.tattvamedha.moms.admission.dto.AdmissionDtos.LatestObservation(o.getObservationType().name(),
                o.getSummary(), o.getObservedAt(), o.getRecordedByName());
    }

    /** Rounds written down for the signed-in doctor that still need their confirmation. */
    @Transactional(readOnly = true)
    public List<RoundAwaitingConfirmation> roundsAwaitingMyConfirmation() {
        Scope scope = scopes.hospitalScope();
        if (scope.actor().staffId() == null) {
            return List.of();
        }
        return rounds.findByTenantIdAndHospitalIdAndDoctorIdAndRecordedOnBehalfTrueAndConfirmedAtIsNullOrderByRoundAtAsc(
                        scope.tenantId(), scope.hospitalId(), scope.actor().staffId()).stream()
                .map(d -> new RoundAwaitingConfirmation(d.getId(), d.getAdmission().getId(), d.getAdmission().getAdmissionNumber(),
                        d.getAdmission().getPatientName(), d.getAdmission().getWard() == null ? null : d.getAdmission().getWard().getName(),
                        d.getRoundAt(), d.getRecordedByName()))
                .toList();
    }

    private DoctorRound roundOf(Scope scope, UUID admissionId, UUID roundId) {
        DoctorRound d = rounds.findByIdAndTenantIdAndHospitalId(roundId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor round"));
        if (!d.getAdmission().getId().equals(admissionId)) {
            throw new ResourceNotFoundException("Doctor round");
        }
        return d;
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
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
        if (careTeam != null) {
            careTeam.endAll(scope, a, "Patient discharged");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PATIENT_DISCHARGED", "Admission",
                a.getId(), a.getPatientId(), a.getDischargeType().name() + (balance.cleared() ? "" : " (billing override)"));
        log.info("Patient discharged admissionId={} type={}", a.getId(), a.getDischargeType());
        closeNursingQueue(scope, a.getId());
        tellPatient(scope, a, "Discharged from hospital", "discharged");
        return detail(a);
    }

    /**
     * In-app and push message to the Swastya accounts linked to the patient, so the patient and the family looking after
     * them know about the stay (local QA 5 Dec 2026). Names the patient; never the ward, diagnosis or any clinical detail.
     */
    private void tellPatient(Scope scope, Admission a, String update, String key) {
        if (alerts == null) return;
        java.util.Map<String, Object> vars = new java.util.LinkedHashMap<>();
        vars.put("update", update);
        if (a.getPatientName() != null) vars.put("patientName", a.getPatientName());
        alerts.toPatient(scope.tenantId(), scope.hospitalId(), "ADMISSION_UPDATE", "admission-" + key + ":" + a.getId(),
                a.getPatientId(), "moms://records/admissions/" + a.getId(), vars, "Admission", a.getId());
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
        if (careTeam != null) {
            careTeam.endAll(scope, a, "Admission cancelled");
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

    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(cron = "${moms.admission.bed-charge-cron:0 10 0 * * *}", zone = "Asia/Kolkata")
    public void midnightCensusOnSchedule() {
        if (jobLock == null) {
            midnightCensus();
            return;
        }
        jobLock.runExclusiveInTransaction("admission.midnight-census", java.time.Duration.ofHours(2), java.time.Duration.ofMinutes(10), () -> midnightCensus());
    }

    @Transactional
    public void midnightCensus() {
        if (!legacyBedCharges) {
            return; // billing-service computes room charges from occupancy (Phase 24)
        }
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

    /** Phase 24: the admission's bed stays for billing's room-charge calculation (billing never reads this database). */
    public record OccupancyInterval(UUID occupancyId, UUID wardId, String wardName, String wardType, String tariffClass,
                                    UUID bedChargeServiceId, String roomNumber, String roomName, String bedNumber,
                                    Instant occupiedAt, Instant releasedAt) {
    }

    public record Occupancy(UUID admissionId, UUID patientId, String admissionNumber, String status, Instant admittedAt,
                            Instant dischargeInitiatedAt, Instant dischargedAt, List<OccupancyInterval> intervals) {
    }

    @Transactional(readOnly = true)
    public Occupancy occupancy(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        Admission a = admissions.findByIdAndTenantIdAndHospitalId(admissionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
        List<OccupancyInterval> out = occupancies.findByAdmission_IdOrderByOccupiedAtAsc(a.getId()).stream().map(o -> {
            var bed = o.getWardBed();
            Ward w = bed.getWard();
            return new OccupancyInterval(o.getId(), w.getId(), w.getName(), w.getWardType() == null ? null : w.getWardType().name(),
                    w.getTariffClass(), w.getBedChargeServiceId(), bed.getRoomNumber(), bed.getRoomName(), bed.getBedNumber(),
                    o.getOccupiedAt(), o.getReleasedAt());
        }).toList();
        return new Occupancy(a.getId(), a.getPatientId(), a.getAdmissionNumber(), a.getStatus().name(), a.getAdmittedAt(),
                a.getDischargeInitiatedAt(), a.getDischargedAt(), out);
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
                ACTIVE.contains(a.getStatus()) ? com.tattvamedha.moms.admission.dto.AdmissionDtos.location(a.getCurrentBed()) : null,
                changes.findByAdmissionIdOrderByChangedAtDescFieldAsc(a.getId()).stream().map(AdmissionService::toChange).toList(),
                departmentName(a.getTenantId(), a.getHospitalId(), a.getDepartmentId()),
                roundAddenda(a), viewerStaffId());
    }

    private List<RoundAddendumResponse> roundAddenda(Admission a) {
        List<UUID> ids = rounds.findByAdmission_IdOrderByRoundAtDesc(a.getId()).stream().map(DoctorRound::getId).toList();
        return ids.isEmpty() ? List.of() : addenda.findByRoundIdInOrderByAddedAtAsc(ids).stream()
                .map(n -> new RoundAddendumResponse(n.getId(), n.getRoundId(), n.getNote(), n.getAddedBy(), n.getAddedByName(), n.getAddedAt()))
                .toList();
    }

    /** Lets the screen tell the signed-in doctor which rounds they can confirm or add to. */
    private UUID viewerStaffId() {
        try {
            var actor = scopes.hospitalScope().actor();
            return actor.staffId() != null ? actor.staffId() : actor.userId();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
