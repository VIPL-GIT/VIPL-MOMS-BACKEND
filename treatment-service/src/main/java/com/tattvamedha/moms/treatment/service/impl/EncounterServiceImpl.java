package com.tattvamedha.moms.treatment.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.ChargePublisher;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.outbox.IdempotencyGuard;
import com.tattvamedha.moms.common.outbox.OutboxService;
import com.tattvamedha.moms.common.outbox.OutboxService.OutboxMessage;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.AllergyCheckResult;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.MedicineRef;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.AmendmentRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ClinicalNotesRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.DiagnosisRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.DispenseEvent;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.EncounterDetail;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.OpenEncounterRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.OrderStatusEvent;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PlaceOrderRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PrescribeRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PrescriptionItemInput;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PrescriptionView;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.VitalSignsRequest;
import com.tattvamedha.moms.treatment.dto.request.ReferralRequest;
import com.tattvamedha.moms.treatment.dto.request.TreatmentPlanRequest;
import com.tattvamedha.moms.treatment.dto.response.ClinicalOrderResponse;
import com.tattvamedha.moms.treatment.dto.response.DiagnosisResponse;
import com.tattvamedha.moms.treatment.dto.response.EncounterNoteRevisionResponse;
import com.tattvamedha.moms.treatment.dto.response.EncounterResponse;
import com.tattvamedha.moms.treatment.dto.response.ReferralResponse;
import com.tattvamedha.moms.treatment.dto.response.TreatmentPlanResponse;
import com.tattvamedha.moms.treatment.dto.response.VitalSignResponse;
import com.tattvamedha.moms.treatment.entity.ClinicalOrder;
import com.tattvamedha.moms.treatment.entity.Diagnosis;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.EncounterNoteRevision;
import com.tattvamedha.moms.treatment.entity.Prescription;
import com.tattvamedha.moms.treatment.entity.PrescriptionItem;
import com.tattvamedha.moms.treatment.entity.Referral;
import com.tattvamedha.moms.treatment.entity.TreatmentPlan;
import com.tattvamedha.moms.treatment.entity.VitalSign;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.OrderStatus;
import com.tattvamedha.moms.treatment.entity.enums.OrderType;
import com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import com.tattvamedha.moms.treatment.mapper.ClinicalOrderMapper;
import com.tattvamedha.moms.treatment.mapper.DiagnosisMapper;
import com.tattvamedha.moms.treatment.mapper.EncounterMapper;
import com.tattvamedha.moms.treatment.mapper.EncounterNoteRevisionMapper;
import com.tattvamedha.moms.treatment.mapper.PrescriptionItemMapper;
import com.tattvamedha.moms.treatment.mapper.PrescriptionMapper;
import com.tattvamedha.moms.treatment.mapper.ReferralMapper;
import com.tattvamedha.moms.treatment.mapper.TreatmentPlanMapper;
import com.tattvamedha.moms.treatment.mapper.VitalSignMapper;
import com.tattvamedha.moms.treatment.repository.ClinicalOrderRepository;
import com.tattvamedha.moms.treatment.repository.DiagnosisRepository;
import com.tattvamedha.moms.treatment.repository.EncounterNoteRevisionRepository;
import com.tattvamedha.moms.treatment.repository.EncounterRepository;
import com.tattvamedha.moms.treatment.repository.PrescriptionItemRepository;
import com.tattvamedha.moms.treatment.repository.PrescriptionRepository;
import com.tattvamedha.moms.treatment.repository.ReferralRepository;
import com.tattvamedha.moms.treatment.repository.TreatmentPlanRepository;
import com.tattvamedha.moms.treatment.repository.VitalSignRepository;
import com.tattvamedha.moms.treatment.service.EncounterService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class EncounterServiceImpl implements EncounterService {
    /** Queues push / in-app alerts through the outbox (optional so unit tests can construct this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    /** Used only for the capped total of very large lists (CappedPaging). */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cappedEntityManager;

    private static final Set<String> SORTABLE = Set.of("startedAt", "completedAt", "encounterNumber");
    private static final List<String> PRESCRIBERS = List.of("DOCTOR");
    private static final List<String> CLINICIANS = List.of("DOCTOR", "THERAPIST", "PHYSIOTHERAPIST", "DIETITIAN", "COUNSELLOR");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final EncounterRepository encounters;
    private final EncounterNoteRevisionRepository revisions;
    private final VitalSignRepository vitals;
    private final DiagnosisRepository diagnoses;
    private final ClinicalOrderRepository orders;
    private final PrescriptionRepository prescriptions;
    private final PrescriptionItemRepository prescriptionItems;
    private final TreatmentPlanRepository plans;
    private final ReferralRepository referrals;
    private final EncounterMapper encounterMapper;
    private final EncounterNoteRevisionMapper revisionMapper;
    private final VitalSignMapper vitalMapper;
    private final DiagnosisMapper diagnosisMapper;
    private final ClinicalOrderMapper orderMapper;
    private final PrescriptionMapper prescriptionMapper;
    private final PrescriptionItemMapper itemMapper;
    private final TreatmentPlanMapper planMapper;
    private final ReferralMapper referralMapper;
    private final ReferenceDataClient references;
    private final ClinicalSafetyClient safety;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final OutboxService outbox;
    private final ChargePublisher charges;
    private final IdempotencyGuard idempotency;

    /** Phase 25: care-team rules for inpatients, hospital consultation policy, admission problems. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.treatment.careteam.InpatientAccess inpatientAccess;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.treatment.careteam.ConsultationPolicyService consultationPolicies;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.treatment.repository.AdmissionProblemRepository admissionProblems;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    /** Phase 21: reads diagnostic packages from the service catalogue (optional for unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.client.InternalServiceClient catalogue;

    /** Phase 21: procedure orders (ECG first) go to the procedure worklist (optional for unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ProcedureStudyService procedureStudies;

    /** Phase 21: doses of a cancelled prescription are no longer due (optional for unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private NursingCareService nursingCare;

    /**
     * Inpatient schedule from the prescriber's own entries: administration times, start, as-needed, infusion rate and
     * volume. Nothing is inferred from the frequency text. Stop = start + duration days when a duration is given.
     */
    static void applySchedule(Encounter e, Prescription p, PrescriptionItem item, PrescriptionItemInput in) {
        boolean prn = Boolean.TRUE.equals(in.prn());
        boolean infusion = Boolean.TRUE.equals(in.infusion());
        List<java.time.LocalTime> times = NursingCareService.parseTimes(in.administrationTimes());
        if ((prn || infusion) && !times.isEmpty()) {
            throw new BusinessRuleException("SCHEDULE_CONFLICT", item.getMedicineName() + ": as-needed and infusion orders have no administration times.");
        }
        if (prn && infusion) {
            throw new BusinessRuleException("SCHEDULE_CONFLICT", item.getMedicineName() + " cannot be both as-needed and an infusion.");
        }
        if (infusion && in.route() != com.tattvamedha.moms.treatment.entity.enums.Route.IV) {
            throw new BusinessRuleException("INFUSION_ROUTE", item.getMedicineName() + ": an infusion must be ordered by the IV route.");
        }
        if ((!times.isEmpty() || prn || infusion) && e.getAdmissionId() == null) {
            throw new BusinessRuleException("INPATIENT_SCHEDULE_ONLY", "Administration times, as-needed and infusion orders are for inpatient encounters.");
        }
        if (prn && (in.prnInstructions() == null || in.prnInstructions().isBlank())) {
            throw new BusinessRuleException("PRN_INSTRUCTIONS_REQUIRED", item.getMedicineName() + ": say when the as-needed dose may be given.");
        }
        Instant start = in.startAt() != null ? in.startAt() : p.getIssuedAt();
        if (in.startAt() != null && in.startAt().isBefore(p.getIssuedAt().minus(java.time.Duration.ofMinutes(5)))) {
            throw new BusinessRuleException("START_IN_PAST", item.getMedicineName() + ": the start cannot be before the order is signed.");
        }
        item.setAdministrationTimes(times.isEmpty() ? null : NursingCareService.formatTimes(times));
        item.setPrn(prn);
        item.setPrnInstructions(prn ? in.prnInstructions().trim() : null);
        item.setInfusion(infusion);
        item.setInfusionRate(infusion ? blankToNull(in.infusionRate()) : null);
        item.setInfusionVolume(infusion ? blankToNull(in.infusionVolume()) : null);
        if (e.getAdmissionId() != null) {
            item.setStartAt(start);
            item.setStopAt(in.durationDays() == null ? null : start.plus(java.time.Duration.ofDays(in.durationDays())));
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    // ================================================================== encounter lifecycle

    @Override
    @Transactional
    public EncounterResponse open(OpenEncounterRequest request) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        UUID doctorId = request.doctorId() != null ? request.doctorId() : actor.staffId();
        if (doctorId == null) {
            throw new BusinessRuleException("DOCTOR_REQUIRED", "Select the treating doctor for this encounter.");
        }
        if (request.encounterType() == EncounterType.IPD && request.admissionId() == null) {
            throw new BusinessRuleException("ADMISSION_REQUIRED", "An inpatient encounter must reference an admission.");
        }
        if (request.appointmentId() != null && encounters.findFirstByTenantIdAndHospitalIdAndAppointmentIdAndStatusNot(
                scope.tenantId(), scope.hospitalId(), request.appointmentId(), EncounterStatus.CANCELLED).isPresent()) {
            throw new DuplicateResourceException("ENCOUNTER_EXISTS_FOR_APPOINTMENT",
                    "An encounter is already open for this appointment.");
        }
        PatientRef patient = references.activePatient(scope, request.patientId());
        ClinicianRef doctor = references.clinician(scope, doctorId, request.departmentId(), CLINICIANS);
        var department = references.activeDepartment(scope, request.departmentId());
        // The visit an encounter comes from must be the same patient's, at this hospital, and still open.
        if (request.appointmentId() != null) {
            references.appointmentForPatient(scope, request.appointmentId(), patient.patientId());
        }
        if (request.admissionId() != null) {
            references.admissionForPatient(scope, request.admissionId(), patient.patientId());
            if (inpatientAccess != null && request.encounterType() == EncounterType.IPD) {
                // Phase 25: the doctor of an inpatient encounter must be on the admission's care team.
                inpatientAccess.requireDoctor(scope, request.admissionId(), doctorId);
            }
        }

        Encounter e = new Encounter();
        e.setTenantId(scope.tenantId());
        e.setHospitalId(scope.hospitalId());
        e.setEncounterNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "ENC"));
        e.setPatientId(patient.patientId());
        e.setPatientName(patient.fullName());
        e.setPatientUhid(patient.uhid());
        e.setPatientMrn(patient.mrn());
        e.setPatientGender(patient.gender());
        e.setPatientDateOfBirth(patient.dateOfBirth());
        e.setEncounterType(request.encounterType());
        e.setStatus(EncounterStatus.IN_PROGRESS);
        e.setAppointmentId(request.appointmentId());
        e.setAdmissionId(request.admissionId());
        e.setDepartmentId(request.departmentId());
        e.setDepartmentName(department == null ? null : department.name());
        e.setDoctorId(doctor.staffId());
        e.setDoctorName(doctor.displayName());
        e.setStartedAt(Instant.now());
        e.setChiefComplaint(request.chiefComplaint());
        encounters.save(e);

        if (e.getAppointmentId() != null) {
            outbox.enqueue(new OutboxMessage("ENCOUNTER_STARTED", "Encounter", e.getId(), "appointment-service",
                    "/api/v1/appointments/internal/encounter-started", scope.tenantId(), scope.hospitalId(),
                    "encounter-started:" + e.getId(), Map.of("appointmentId", e.getAppointmentId(), "encounterId", e.getId())));
            // The consultation fee was charged at booking; attach it to this encounter so the visit's invoice includes it.
            charges.linkEncounter(scope.tenantId(), scope.hospitalId(), "APPOINTMENT", e.getAppointmentId(), e.getId());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ENCOUNTER_OPENED",
                "Encounter", e.getId(), e.getPatientId(), e.getEncounterType().name());
        log.info("Encounter opened id={} number={} type={}", e.getId(), e.getEncounterNumber(), e.getEncounterType());
        return encounterMapper.toResponse(e);
    }

    @Override
    @Transactional // writes a clinical-access audit record
    public EncounterDetail detail(UUID encounterId) {
        Scope scope = scopes.hospitalScope();
        Encounter e = find(scope, encounterId);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "ENCOUNTER_VIEWED",
                "Encounter", e.getId(), e.getPatientId(), null);
        List<PrescriptionView> rx = prescriptions.findByEncounter_IdOrderByIssuedAtAsc(e.getId()).stream()
                .map(this::view).toList();
        return new EncounterDetail(encounterMapper.toResponse(e),
                vitals.findByEncounter_IdOrderByRecordedAtDesc(e.getId()).stream().map(vitalMapper::toResponse).toList(),
                diagnoses.findByEncounter_IdOrderByCreatedAtAsc(e.getId()).stream().map(diagnosisMapper::toResponse).toList(),
                orders.findByEncounter_IdOrderByOrderedAtAsc(e.getId()).stream().map(orderMapper::toResponse).toList(),
                rx,
                plans.findByEncounter_IdOrderByCreatedAtAsc(e.getId()).stream().map(planMapper::toResponse).toList(),
                referrals.findByEncounter_IdOrderByCreatedAtAsc(e.getId()).stream().map(referralMapper::toResponse).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<EncounterResponse> list(UUID patientId, UUID doctorId, EncounterStatus status, EncounterType type,
                                                LocalDate date, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Encounter>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                Specs.eq("patientId", patientId), Specs.eq("doctorId", doctorId), Specs.eq("status", status),
                Specs.eq("encounterType", type),
                date == null ? null : Specs.instantFrom("startedAt", date.atStartOfDay(ZONE).toInstant()),
                date == null ? null : Specs.instantTo("startedAt", date.plusDays(1).atStartOfDay(ZONE).toInstant()),
                Specs.search(q, "encounterNumber", "patientName", "patientUhid", "patientMrn"));
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(encounters, cappedEntityManager, Encounter.class, spec, PageRequests.of(page, size, sort, SORTABLE, "startedAt,desc"), encounterMapper::toResponse);
    }

    @Override
    @Transactional
    public EncounterResponse updateNotes(UUID encounterId, ClinicalNotesRequest r) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        revise(e, "chiefComplaint", e.getChiefComplaint(), r.chiefComplaint(), e::setChiefComplaint, false, null);
        revise(e, "historyOfPresentIllness", e.getHistoryOfPresentIllness(), r.historyOfPresentIllness(), e::setHistoryOfPresentIllness, false, null);
        revise(e, "examinationNotes", e.getExaminationNotes(), r.examinationNotes(), e::setExaminationNotes, false, null);
        revise(e, "clinicalNotes", e.getClinicalNotes(), r.clinicalNotes(), e::setClinicalNotes, false, null);
        revise(e, "followUpInstructions", e.getFollowUpInstructions(), r.followUpInstructions(), e::setFollowUpInstructions, false, null);
        if (r.followUpDate() != null && r.followUpDate().isBefore(LocalDate.now(ZONE))) {
            throw new BusinessRuleException("INVALID_FOLLOW_UP_DATE", "Follow-up date cannot be in the past.");
        }
        e.setFollowUpDate(r.followUpDate());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ENCOUNTER_NOTES_UPDATED",
                "Encounter", e.getId(), e.getPatientId(), null);
        return encounterMapper.toResponse(e);
    }

    @Override
    @Transactional
    public EncounterResponse amend(UUID encounterId, AmendmentRequest r) {
        Scope scope = scopes.hospitalScope();
        Encounter e = find(scope, encounterId);
        if (e.getStatus() != EncounterStatus.COMPLETED) {
            throw new InvalidStateTransitionException("Amendments apply to completed encounters; edit the notes directly instead.");
        }
        assertTreatingClinician(scope.actor(), e);
        Map<String, Function<Encounter, String>> getters = Map.of(
                "chiefComplaint", Encounter::getChiefComplaint,
                "historyOfPresentIllness", Encounter::getHistoryOfPresentIllness,
                "examinationNotes", Encounter::getExaminationNotes,
                "clinicalNotes", Encounter::getClinicalNotes,
                "followUpInstructions", Encounter::getFollowUpInstructions);
        Map<String, Consumer<String>> setters = Map.of(
                "chiefComplaint", e::setChiefComplaint,
                "historyOfPresentIllness", e::setHistoryOfPresentIllness,
                "examinationNotes", e::setExaminationNotes,
                "clinicalNotes", e::setClinicalNotes,
                "followUpInstructions", e::setFollowUpInstructions);
        revise(e, r.fieldName(), getters.get(r.fieldName()).apply(e), r.newText(), setters.get(r.fieldName()), true, r.reason());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ENCOUNTER_AMENDED",
                "Encounter", e.getId(), e.getPatientId(), "Field " + r.fieldName());
        log.info("Encounter amended id={} field={}", e.getId(), r.fieldName());
        return encounterMapper.toResponse(e);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EncounterNoteRevisionResponse> revisions(UUID encounterId) {
        Scope scope = scopes.hospitalScope();
        find(scope, encounterId);
        return revisions.findByEncounter_IdOrderByCreatedAtAsc(encounterId).stream().map(revisionMapper::toResponse).toList();
    }

    private void revise(Encounter e, String field, String previous, String next, Consumer<String> setter,
                        boolean amendment, String reason) {
        if (Objects.equals(previous, next) || (next == null && !amendment)) {
            return;
        }
        if (previous != null) { // first entry is not a revision
            EncounterNoteRevision rev = new EncounterNoteRevision();
            rev.setTenantId(e.getTenantId());
            rev.setHospitalId(e.getHospitalId());
            rev.setEncounter(e);
            rev.setFieldName(field);
            rev.setPreviousText(previous);
            rev.setNewText(next);
            rev.setAmendment(amendment);
            rev.setReason(reason);
            rev.setRevisedBy(com.tattvamedha.moms.common.security.ActorResolver.currentUserIdOrNull());
            revisions.save(rev);
        }
        setter.accept(next);
    }

    @Override
    @Transactional
    public EncounterResponse complete(UUID encounterId) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        boolean hasDiagnosis = diagnoses.findByEncounter_IdOrderByCreatedAtAsc(e.getId()).stream()
                .anyMatch(d -> d.getStatus() == DiagnosisStatus.ACTIVE);
        if (!hasDiagnosis && e.getEncounterType() != EncounterType.TELECONSULTATION) {
            throw new BusinessRuleException("DIAGNOSIS_REQUIRED", "Record at least one diagnosis before completing the encounter.");
        }
        e.setStatus(EncounterStatus.COMPLETED);
        e.setCompletedAt(Instant.now());
        if (e.getAppointmentId() != null) {
            outbox.enqueue(new OutboxMessage("ENCOUNTER_COMPLETED", "Encounter", e.getId(), "appointment-service",
                    "/api/v1/appointments/internal/encounter-completed", scope.tenantId(), scope.hospitalId(),
                    "encounter-completed:" + e.getId(), Map.of("appointmentId", e.getAppointmentId(), "encounterId", e.getId())));
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ENCOUNTER_COMPLETED",
                "Encounter", e.getId(), e.getPatientId(), null);
        log.info("Encounter completed id={}", e.getId());
        return encounterMapper.toResponse(e);
    }

    @Override
    @Transactional
    public EncounterResponse cancel(UUID encounterId, String reason) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        boolean activeWork = orders.findByEncounter_IdOrderByOrderedAtAsc(e.getId()).stream()
                .anyMatch(o -> o.getStatus() == OrderStatus.ORDERED || o.getStatus() == OrderStatus.IN_PROGRESS)
                || prescriptions.findByEncounter_IdOrderByIssuedAtAsc(e.getId()).stream()
                .anyMatch(p -> p.getStatus() != PrescriptionStatus.CANCELLED);
        if (activeWork) {
            throw new BusinessRuleException("ENCOUNTER_HAS_ACTIVE_ORDERS",
                    "Cancel the open orders and prescriptions before cancelling this encounter.");
        }
        e.setStatus(EncounterStatus.CANCELLED);
        e.setCancellationReason(reason);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ENCOUNTER_CANCELLED",
                "Encounter", e.getId(), e.getPatientId(), null);
        return encounterMapper.toResponse(e);
    }

    // ================================================================== vitals / diagnoses / plans / referrals

    @Override
    @Transactional
    public VitalSignResponse recordVitals(UUID encounterId, VitalSignsRequest r) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        if (r.systolicBp() != null && r.diastolicBp() != null && r.systolicBp() <= r.diastolicBp()) {
            throw new BusinessRuleException("INVALID_BLOOD_PRESSURE", "Systolic pressure must be higher than diastolic pressure.");
        }
        VitalSign v = new VitalSign();
        v.setTenantId(scope.tenantId());
        v.setHospitalId(scope.hospitalId());
        v.setEncounter(e);
        v.setPatientId(e.getPatientId());
        v.setRecordedAt(Instant.now());
        v.setTemperatureCelsius(r.temperatureCelsius());
        v.setPulseRate(r.pulseRate());
        v.setRespiratoryRate(r.respiratoryRate());
        v.setSystolicBp(r.systolicBp());
        v.setDiastolicBp(r.diastolicBp());
        v.setSpo2Percent(r.spo2Percent());
        v.setHeightCm(r.heightCm());
        v.setWeightKg(r.weightKg());
        v.setPainScore(r.painScore());
        v.setBloodGlucoseMgDl(r.bloodGlucoseMgDl());
        v.setNotes(r.notes());
        v.setRecordedBy(scope.actor().staffId());
        if (r.heightCm() != null && r.weightKg() != null) {
            BigDecimal m = r.heightCm().divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
            v.setBmi(r.weightKg().divide(m.multiply(m), 2, RoundingMode.HALF_UP));
        }
        vitals.save(v);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "VITALS_RECORDED",
                "VitalSign", v.getId(), e.getPatientId(), null);
        return vitalMapper.toResponse(v);
    }

    @Override
    @Transactional
    public DiagnosisResponse addDiagnosis(UUID encounterId, DiagnosisRequest r) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        boolean primary = Boolean.TRUE.equals(r.primaryDiagnosis());
        if (primary) {
            diagnoses.findByEncounter_IdOrderByCreatedAtAsc(e.getId()).forEach(d -> d.setPrimaryDiagnosis(false));
            diagnoses.flush();
        }
        Diagnosis d = new Diagnosis();
        d.setTenantId(scope.tenantId());
        d.setHospitalId(scope.hospitalId());
        d.setEncounter(e);
        d.setPatientId(e.getPatientId());
        d.setIcd10Code(r.icd10Code());
        d.setDescription(r.description());
        d.setDiagnosisType(r.diagnosisType());
        d.setPrimaryDiagnosis(primary);
        d.setStatus(DiagnosisStatus.ACTIVE);
        d.setNotes(r.notes());
        diagnoses.save(d);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DIAGNOSIS_RECORDED",
                "Diagnosis", d.getId(), e.getPatientId(), d.getIcd10Code());
        return diagnosisMapper.toResponse(d);
    }

    @Override
    @Transactional
    public DiagnosisResponse markDiagnosisInError(UUID encounterId, UUID diagnosisId) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        Diagnosis d = diagnoses.findByIdAndTenantIdAndHospitalId(diagnosisId, scope.tenantId(), scope.hospitalId())
                .filter(x -> x.getEncounter().getId().equals(encounterId))
                .orElseThrow(() -> new ResourceNotFoundException("Diagnosis"));
        d.setStatus(DiagnosisStatus.ENTERED_IN_ERROR); // never deleted: clinical history is retained
        d.setPrimaryDiagnosis(false);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DIAGNOSIS_ENTERED_IN_ERROR",
                "Diagnosis", d.getId(), e.getPatientId(), null);
        return diagnosisMapper.toResponse(d);
    }

    @Override
    @Transactional
    public DiagnosisResponse amendDiagnosis(UUID encounterId, UUID diagnosisId,
                                            com.tattvamedha.moms.treatment.dto.ClinicalDtos.DiagnosisAmendmentRequest r) {
        Scope scope = scopes.hospitalScope();
        Encounter e = find(scope, encounterId);
        if (e.getStatus() != EncounterStatus.COMPLETED) {
            throw new InvalidStateTransitionException("The encounter is still open; correct the diagnosis directly instead of amending it.");
        }
        assertTreatingClinician(scope.actor(), e);
        Diagnosis original = diagnoses.findByIdAndTenantIdAndHospitalId(diagnosisId, scope.tenantId(), scope.hospitalId())
                .filter(x -> x.getEncounter().getId().equals(encounterId))
                .orElseThrow(() -> new ResourceNotFoundException("DIAGNOSIS_NOT_FOUND", "This diagnosis does not belong to the selected encounter."));
        if (original.getStatus() != DiagnosisStatus.ACTIVE && original.getStatus() != DiagnosisStatus.RESOLVED) {
            throw new InvalidStateTransitionException("This diagnosis was already " + original.getStatus().name().toLowerCase().replace('_', ' ')
                    + "; amend its current version instead.");
        }
        boolean primary = original.isPrimaryDiagnosis();
        original.setStatus(DiagnosisStatus.SUPERSEDED); // kept unchanged otherwise: the record of what was documented
        original.setPrimaryDiagnosis(false);
        diagnoses.saveAndFlush(original);
        Diagnosis d = new Diagnosis();
        d.setTenantId(scope.tenantId());
        d.setHospitalId(scope.hospitalId());
        d.setEncounter(e);
        d.setPatientId(e.getPatientId());
        d.setIcd10Code(r.icd10Code());
        d.setDescription(r.description());
        d.setDiagnosisType(r.diagnosisType());
        d.setPrimaryDiagnosis(primary);
        d.setStatus(DiagnosisStatus.ACTIVE);
        d.setNotes(original.getNotes());
        d.setSupersedesId(original.getId());
        d.setAmendmentReason(r.reason());
        d.setAmendedBy(scope.actor().staffId());
        diagnoses.save(d);
        // Also in the encounter's revision trail (who, when, what was replaced and why).
        EncounterNoteRevision rev = new EncounterNoteRevision();
        rev.setTenantId(e.getTenantId());
        rev.setHospitalId(e.getHospitalId());
        rev.setEncounter(e);
        rev.setFieldName("diagnosis");
        rev.setPreviousText(label(original.getDescription(), original.getIcd10Code()));
        rev.setNewText(label(d.getDescription(), d.getIcd10Code()));
        rev.setAmendment(true);
        rev.setReason(r.reason());
        rev.setRevisedBy(com.tattvamedha.moms.common.security.ActorResolver.currentUserIdOrNull());
        revisions.save(rev);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DIAGNOSIS_AMENDED",
                "Diagnosis", d.getId(), e.getPatientId(), "Supersedes " + original.getId());
        log.info("Diagnosis amended encounterId={} original={} amended={}", e.getId(), original.getId(), d.getId());
        return diagnosisMapper.toResponse(d);
    }

    private static String label(String description, String icd10) {
        return icd10 == null ? description : description + " (" + icd10 + ")";
    }

    @Override
    @Transactional
    public TreatmentPlanResponse addPlan(UUID encounterId, TreatmentPlanRequest request) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        if (request.endDate() != null && request.endDate().isBefore(request.startDate())) {
            throw new BusinessRuleException("INVALID_PLAN_DATES", "Plan end date must be on or after the start date.");
        }
        TreatmentPlan p = planMapper.toEntity(request);
        p.setTenantId(scope.tenantId());
        p.setHospitalId(scope.hospitalId());
        p.setEncounter(e);
        p.setPatientId(e.getPatientId());
        p.setActive(true);
        plans.save(p);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TREATMENT_PLAN_ADDED",
                "TreatmentPlan", p.getId(), e.getPatientId(), null);
        return planMapper.toResponse(p);
    }

    @Override
    @Transactional
    public ReferralResponse refer(UUID encounterId, ReferralRequest request) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        ClinicianRef toDoctor = null;
        switch (request.referralType()) {
            case INTERNAL -> {
                if (request.toDepartmentId() == null && request.toDoctorId() == null) {
                    throw new BusinessRuleException("REFERRAL_TARGET_REQUIRED", "Select the department or doctor to refer to.");
                }
                if (request.toDoctorId() != null) {
                    toDoctor = references.clinician(scope, request.toDoctorId(), request.toDepartmentId(), CLINICIANS);
                }
            }
            case EXTERNAL -> {
                if (request.externalFacility() == null || request.externalFacility().isBlank()) {
                    throw new BusinessRuleException("REFERRAL_TARGET_REQUIRED", "Enter the external facility name.");
                }
            }
        }
        var toDepartment = references.activeDepartment(scope, request.toDepartmentId());
        Referral ref = referralMapper.toEntity(request);
        // Names copied now so the receiving doctor's list needs no further lookups.
        ref.setReferringDoctorId(e.getDoctorId());
        ref.setReferringDoctorName(e.getDoctorName());
        ref.setPatientName(e.getPatientName());
        ref.setPatientUhid(e.getPatientUhid());
        ref.setToDepartmentName(toDepartment == null ? null : toDepartment.name());
        ref.setToDoctorName(toDoctor == null ? null : toDoctor.displayName());
        ref.setTenantId(scope.tenantId());
        ref.setHospitalId(scope.hospitalId());
        ref.setEncounter(e);
        ref.setPatientId(e.getPatientId());
        ref.setStatus(ReferralStatus.OPEN);
        referrals.save(ref);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "REFERRAL_CREATED",
                "Referral", ref.getId(), e.getPatientId(), ref.getReferralType().name());
        if (alerts != null && ref.getToDoctorId() != null) {
            // The receiving doctor sees it in Referrals; no patient details in the alert itself.
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "referral:" + ref.getId(),
                    List.of(ref.getToDoctorId()), null, "momsstaff://opd", "Referral", ref.getId());
        }
        return referralMapper.toResponse(ref);
    }

    // ================================================================== orders

    @Override
    @Transactional
    public ClinicalOrderResponse placeOrder(UUID encounterId, PlaceOrderRequest r) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        PriceRef service = references.price(scope, r.serviceId(), "GENERAL", null);
        String expected = switch (r.orderType()) {
            case LAB -> "LAB_TEST";
            case RADIOLOGY -> "IMAGING";
            case PROCEDURE -> "PROCEDURE";
            default -> null;
        };
        if (expected != null && !expected.equals(service.serviceType())) {
            throw new BusinessRuleException("ORDER_SERVICE_MISMATCH",
                    "'" + service.serviceName() + "' cannot be ordered as a " + r.orderType().name().toLowerCase() + " order.");
        }
        assertMayOrder(scope, e);
        UUID problemId = problemFor(scope, e, r.problemId());
        String duplicateReason = duplicateCheck(scope, e, service, r);
        ClinicalOrder placed = placeOne(scope, e, r.orderType(), service, r.priority(), r.clinicalNotes(), true, null);
        placed.setProblemId(problemId);
        placed.setDuplicateReason(duplicateReason);
        placed.setRoundSessionId(r.roundSessionId());
        return orderMapper.toResponse(placed);
    }

    /**
     * Creates one clinical order and sends it to its department. {@code charge} is false for the components of a
     * package (the package price is charged once instead).
     */
    private ClinicalOrder placeOne(Scope scope, Encounter e, OrderType orderType, PriceRef service, OrderPriority priority,
                                   String clinicalNotes, boolean charge, UUID packageOrderId) {
        ClinicalOrder o = new ClinicalOrder();
        o.setTenantId(scope.tenantId());
        o.setHospitalId(scope.hospitalId());
        o.setOrderNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "ORD"));
        o.setEncounter(e);
        o.setPatientId(e.getPatientId());
        o.setOrderType(orderType);
        o.setServiceId(service.serviceId());
        o.setServiceCode(service.serviceCode());
        o.setServiceName(service.serviceName());
        o.setPriority(priority);
        o.setPackageOrderId(packageOrderId);
        o.setStatus(OrderStatus.ORDERED);
        o.setClinicalNotes(clinicalNotes);
        o.setOrderedBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
        o.setOrderedAt(Instant.now());
        o.setOrderedByName(scope.actor().serviceAccount() ? e.getDoctorName() : com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        orders.save(o);

        // Route to the fulfilling department.
        String destination = switch (orderType) {
            case LAB -> "laboratory-service";
            case RADIOLOGY -> "radiology-service";
            default -> null;
        };
        if (destination != null) {
            String base = orderType == OrderType.LAB ? "/api/v1/laboratory" : "/api/v1/radiology";
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("clinicalOrderId", o.getId());
            payload.put("orderNumber", o.getOrderNumber());
            payload.put("encounterId", e.getId());
            payload.put("patientId", e.getPatientId());
            payload.put("patientName", e.getPatientName());
            payload.put("patientUhid", e.getPatientUhid());
            payload.put("patientGender", e.getPatientGender());
            payload.put("patientDateOfBirth", e.getPatientDateOfBirth());
            payload.put("serviceId", o.getServiceId());
            payload.put("serviceCode", o.getServiceCode());
            payload.put("serviceName", o.getServiceName());
            payload.put("priority", o.getPriority().name());
            payload.put("clinicalNotes", o.getClinicalNotes());
            // The clinician who actually placed the order (each treating doctor orders under their own name).
            payload.put("orderingDoctorId", scope.actor().staffId() != null ? scope.actor().staffId() : e.getDoctorId());
            payload.put("orderingDoctorName", o.getOrderedByName() != null ? o.getOrderedByName() : e.getDoctorName());
            payload.put("admissionId", e.getAdmissionId());
            payload.put("orderingDepartmentName", e.getDepartmentName());
            payload.put("orderedAt", o.getOrderedAt());
            outbox.enqueue(new OutboxMessage("CLINICAL_ORDER_PLACED", "ClinicalOrder", o.getId(), destination,
                    base + "/internal/orders", scope.tenantId(), scope.hospitalId(), "order:" + o.getId(), payload));
        }
        if (orderType == OrderType.PROCEDURE && procedureStudies != null) {
            procedureStudies.onOrderPlaced(scope, o, e); // performed, interpreted and verified on the procedure worklist
        }
        // Diagnostic and procedural services are billed when ordered (pay-before-service), reversed on cancel.
        if (charge) {
        charges.post(new ChargeRequest(ChargePublisher.key("CLINICAL_ORDER", o.getId()), scope.tenantId(), scope.hospitalId(),
                e.getPatientId(), e.getPatientName(), e.getPatientUhid(), e.getId(), e.getAdmissionId(), "treatment-service",
                "CLINICAL_ORDER", o.getId(), service.serviceId(), service.serviceCode(), service.serviceName(),
                orderType.name(), BigDecimal.ONE, service.unitPrice(), service.taxPercent(), service.hsnSacCode(),
                service.discountAllowed(), e.getDepartmentId(), scope.actor().staffId() != null ? scope.actor().staffId() : e.getDoctorId(), Instant.now()));
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CLINICAL_ORDER_PLACED",
                "ClinicalOrder", o.getId(), e.getPatientId(), o.getOrderType() + " " + o.getServiceCode());
        log.info("Clinical order placed id={} type={} encounterId={}", o.getId(), o.getOrderType(), e.getId());
        return o;
    }

    @Override
    @Transactional
    public com.tattvamedha.moms.treatment.dto.ClinicalDtos.PackageOrderResult orderPackage(UUID encounterId,
            com.tattvamedha.moms.treatment.dto.ClinicalDtos.PackageOrderRequest r) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        if (catalogue == null) {
            throw new BusinessRuleException("CATALOGUE_UNAVAILABLE", "The service catalogue cannot be reached right now. Try again shortly.");
        }
        var mapType = new org.springframework.core.ParameterizedTypeReference<com.tattvamedha.moms.common.api.ApiResponse<Map<String, Object>>>() { };
        Map<String, Object> pkg = catalogue.getOptional("healthcare-service-catalog-service",
                        "/api/v1/healthcare-services/packages/" + r.packageId(), scope.tenantId(), scope.hospitalId(), mapType)
                .map(com.tattvamedha.moms.common.api.ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("Package"));
        if (!"ACTIVE".equals(String.valueOf(pkg.get("status")))) {
            throw new BusinessRuleException("PACKAGE_INACTIVE", "This package is not active and cannot be ordered.");
        }
        String packageName = String.valueOf(pkg.get("name"));
        Map<String, Object> page = catalogue.getOptional("healthcare-service-catalog-service",
                        "/api/v1/healthcare-services/package-items?servicePackageId=" + r.packageId() + "&size=100", scope.tenantId(),
                        scope.hospitalId(), mapType)
                .map(com.tattvamedha.moms.common.api.ApiResponse::data).orElse(Map.of());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = page.get("content") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
        UUID group = UUID.randomUUID();
        String notes = "Package: " + packageName + (r.clinicalNotes() == null || r.clinicalNotes().isBlank() ? "" : " — " + r.clinicalNotes().trim());
        if (notes.length() > 1000) {
            notes = notes.substring(0, 1000);
        }
        List<ClinicalOrder> placed = new java.util.ArrayList<>();
        List<String> notOrderable = new java.util.ArrayList<>();
        for (Map<String, Object> item : items) {
            UUID serviceId = UUID.fromString(String.valueOf(item.get("serviceId")));
            PriceRef service = references.price(scope, serviceId, "GENERAL", null);
            OrderType type = switch (String.valueOf(service.serviceType())) {
                case "LAB_TEST" -> OrderType.LAB;
                case "IMAGING" -> OrderType.RADIOLOGY;
                case "PROCEDURE" -> OrderType.PROCEDURE;
                default -> null;
            };
            if (type == null) {
                notOrderable.add(service.serviceName()); // consultations, beds etc. are not diagnostic orders
                continue;
            }
            ClinicalOrder component = placeOne(scope, e, type, service, r.priority(), notes, false, group);
            component.setRoundSessionId(r.roundSessionId());
            placed.add(component);
        }
        if (placed.isEmpty()) {
            throw new BusinessRuleException("PACKAGE_HAS_NO_DIAGNOSTICS",
                    "This package has no laboratory, imaging or procedure services to order. Configure its components first.");
        }
        java.math.BigDecimal price = pkg.get("packagePrice") == null ? java.math.BigDecimal.ZERO : new java.math.BigDecimal(String.valueOf(pkg.get("packagePrice")));
        java.math.BigDecimal tax = pkg.get("taxPercent") == null ? java.math.BigDecimal.ZERO : new java.math.BigDecimal(String.valueOf(pkg.get("taxPercent")));
        charges.post(new ChargeRequest(ChargePublisher.key("CLINICAL_PACKAGE", group), scope.tenantId(), scope.hospitalId(),
                e.getPatientId(), e.getPatientName(), e.getPatientUhid(), e.getId(), e.getAdmissionId(), "treatment-service",
                "CLINICAL_PACKAGE", group, r.packageId(), pkg.get("code") == null ? null : String.valueOf(pkg.get("code")), packageName,
                "PACKAGE", BigDecimal.ONE, price, tax, null, false, e.getDepartmentId(), e.getDoctorId(), Instant.now()));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DIAGNOSTIC_PACKAGE_ORDERED",
                "ClinicalOrder", group, e.getPatientId(), packageName + " · " + placed.size() + " order(s)");
        return new com.tattvamedha.moms.treatment.dto.ClinicalDtos.PackageOrderResult(group, packageName, price,
                placed.stream().map(orderMapper::toResponse).toList(), notOrderable);
    }

    @Override
    @Transactional
    public ClinicalOrderResponse cancelOrder(UUID encounterId, UUID orderId, String reason) {
        Scope scope = scopes.hospitalScope();
        Encounter e = find(scope, encounterId);
        assertTreatingClinician(scope.actor(), e);
        ClinicalOrder o = order(scope, encounterId, orderId);
        if (o.getStatus() != OrderStatus.ORDERED) {
            throw new InvalidStateTransitionException("ORDER_ALREADY_IN_PROGRESS",
                    "This order is " + o.getStatus().name().toLowerCase().replace('_', ' ') + " and can no longer be cancelled here.");
        }
        o.setStatus(OrderStatus.CANCELLED);
        o.setCancellationReason(reason);
        if (o.getOrderType() == OrderType.LAB || o.getOrderType() == OrderType.RADIOLOGY) {
            String destination = o.getOrderType() == OrderType.LAB ? "laboratory-service" : "radiology-service";
            String base = o.getOrderType() == OrderType.LAB ? "/api/v1/laboratory" : "/api/v1/radiology";
            outbox.enqueue(new OutboxMessage("CLINICAL_ORDER_CANCELLED", "ClinicalOrder", o.getId(), destination,
                    base + "/internal/orders/cancel", scope.tenantId(), scope.hospitalId(), "order-cancel:" + o.getId(),
                    Map.of("clinicalOrderId", o.getId(), "reason", reason)));
        }
        if (o.getOrderType() == OrderType.PROCEDURE && procedureStudies != null) {
            procedureStudies.onOrderCancelled(o.getId(), reason);
        }
        charges.cancel(scope.tenantId(), scope.hospitalId(), "CLINICAL_ORDER", o.getId(), "Order cancelled");
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CLINICAL_ORDER_CANCELLED",
                "ClinicalOrder", o.getId(), e.getPatientId(), null);
        return orderMapper.toResponse(o);
    }

    @Override
    @Transactional
    public ClinicalOrderResponse completeProcedureOrder(UUID encounterId, UUID orderId, String resultSummary) {
        Scope scope = scopes.hospitalScope();
        Encounter e = find(scope, encounterId);
        ClinicalOrder o = order(scope, encounterId, orderId);
        if (o.getOrderType() == OrderType.LAB || o.getOrderType() == OrderType.RADIOLOGY) {
            throw new BusinessRuleException("ORDER_COMPLETED_BY_DEPARTMENT",
                    "Laboratory and radiology orders are completed by the respective department after verification.");
        }
        if (o.getStatus() != OrderStatus.ORDERED && o.getStatus() != OrderStatus.IN_PROGRESS) {
            throw new InvalidStateTransitionException("This order cannot be completed from its current state.");
        }
        if (procedureStudies != null && procedureStudies.managedByWorklist(o.getId())) {
            throw new BusinessRuleException("USE_PROCEDURE_WORKLIST",
                    "This procedure is completed from the procedure worklist after its report is verified by another clinician.");
        }
        o.setStatus(OrderStatus.COMPLETED);
        o.setCompletedAt(Instant.now());
        o.setResultSummary(resultSummary);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CLINICAL_ORDER_COMPLETED",
                "ClinicalOrder", o.getId(), e.getPatientId(), null);
        return orderMapper.toResponse(o);
    }

    @Override
    @Transactional
    public void onOrderStatus(OrderStatusEvent event, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "treatment.order-status")) {
            return;
        }
        ClinicalOrder o = orders.findByIdAndTenantIdAndHospitalId(event.clinicalOrderId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Clinical order"));
        OrderStatus next = OrderStatus.valueOf(event.status());
        // The department's own step, newest first (outbox deliveries may arrive late; an older step never replaces a newer one).
        if (event.departmentStatus() != null && !event.departmentStatus().isBlank()) {
            Instant at = event.at() != null ? event.at() : Instant.now();
            if (o.getDepartmentStatusAt() == null || !at.isBefore(o.getDepartmentStatusAt())) {
                o.setDepartmentStatus(event.departmentStatus().trim());
                o.setDepartmentStatusAt(at);
            }
        }
        if (o.getStatus() == OrderStatus.CANCELLED || o.getStatus() == OrderStatus.COMPLETED) {
            log.warn("Ignoring status {} for order {} already {}", next, o.getId(), o.getStatus());
            return;
        }
        o.setStatus(next);
        if (next == OrderStatus.COMPLETED) {
            o.setCompletedAt(Instant.now());
            o.setResultSummary(event.resultSummary());
        }
        log.info("Clinical order status updated id={} status={}", o.getId(), next);
    }

    // ================================================================== prescriptions

    @Override
    @Transactional
    public PrescriptionView prescribe(UUID encounterId, PrescribeRequest r) {
        Scope scope = scopes.hospitalScope();
        Encounter e = openEncounter(scope, encounterId);
        CurrentActor actor = scope.actor();
        if (actor.staffId() == null) {
            throw new ScopeViolationException("PRESCRIBER_REQUIRED", "Only a registered doctor can issue prescriptions.");
        }
        ClinicianRef prescriber = references.clinician(scope, actor.staffId(), null, PRESCRIBERS);
        assertTreatingClinician(actor, e);
        assertMayOrder(scope, e);
        UUID problemId = problemFor(scope, e, r.problemId());

        // Resolve every medicine from the formulary; reject duplicates.
        Map<UUID, MedicineRef> medicines = new LinkedHashMap<>();
        for (PrescriptionItemInput item : r.items()) {
            if (medicines.containsKey(item.medicineId())) {
                throw new BusinessRuleException("DUPLICATE_MEDICINE", "A medicine appears more than once on the prescription.");
            }
            medicines.put(item.medicineId(), safety.medicine(scope, item.medicineId()));
        }
        if (e.getAdmissionId() != null && !Boolean.TRUE.equals(r.confirmDuplicate())) {
            // Phase 25: another active order for the same medicine on this admission (any prescriber) is flagged.
            Instant now = Instant.now();
            List<String> same = prescriptionItems.allForAdmissions(scope.tenantId(), scope.hospitalId(), List.of(e.getAdmissionId()), List.of(e.getId()))
                    .stream()
                    .filter(i -> medicines.containsKey(i.getMedicineId()) && i.getDiscontinuedAt() == null
                            && !actor.staffId().equals(i.getPrescription().getPrescriberId())
                            && i.getPrescription().getStatus() != PrescriptionStatus.CANCELLED
                            && (i.getStopAt() == null || i.getStopAt().isAfter(now)))
                    .map(i -> i.getMedicineName() + " (" + i.getPrescription().getPrescriberName() + ")").distinct().toList();
            if (!same.isEmpty()) {
                throw new DuplicateResourceException("POSSIBLE_DUPLICATE_MEDICINE", "Already active on this admission: "
                        + String.join(", ", same) + ". Review the shared medication list; to prescribe anyway, confirm.");
            }
        }

        // Allergy safety check (records-service). Fail closed unless the prescriber records an override reason.
        boolean override = r.allergyOverrideReason() != null && !r.allergyOverrideReason().isBlank();
        try {
            AllergyCheckResult check = safety.allergyCheck(scope, e.getPatientId(), List.copyOf(medicines.values()));
            if (!check.conflicts().isEmpty() && !override) {
                String detail = check.conflicts().stream()
                        .map(c -> c.medicineName() + " (allergy: " + c.allergen() + ")").distinct().collect(Collectors.joining(", "));
                throw new BusinessRuleException("ALLERGY_CONFLICT",
                        "Possible allergy conflict: " + detail + ". Review the allergy, or record an override reason.");
            }
            if (!check.conflicts().isEmpty()) {
                audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ALLERGY_CONFLICT_OVERRIDDEN",
                        "Encounter", e.getId(), e.getPatientId(), check.conflicts().size() + " conflict(s) overridden");
            }
        } catch (ExternalServiceException ex) {
            if (!override) {
                throw new ExternalServiceException("ALLERGY_CHECK_UNAVAILABLE",
                        "The allergy check is temporarily unavailable. Retry, or record an override reason to proceed.");
            }
            audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ALLERGY_CHECK_BYPASSED",
                    "Encounter", e.getId(), e.getPatientId(), "Allergy service unavailable; prescriber override");
        }

        Prescription p = new Prescription();
        p.setTenantId(scope.tenantId());
        p.setHospitalId(scope.hospitalId());
        p.setPrescriptionNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "RX"));
        p.setEncounter(e);
        p.setPatientId(e.getPatientId());
        p.setPatientName(e.getPatientName());
        p.setPatientUhid(e.getPatientUhid());
        p.setPrescriberId(prescriber.staffId());
        p.setPrescriberName(prescriber.displayName());
        p.setStatus(PrescriptionStatus.ISSUED);
        p.setIssuedAt(Instant.now());
        p.setNotes(r.notes());
        p.setAllergyOverrideReason(override ? r.allergyOverrideReason() : null);
        p.setProblemId(problemId);
        p.setRoundSessionId(r.roundSessionId());
        prescriptions.save(p);
        if (alerts != null) {
            alerts.toPatient(scope.tenantId(), scope.hospitalId(), "PRESCRIPTION_READY", "prescription-ready:" + p.getId(),
                    e.getPatientId(), "moms://prescriptions", Map.of(), "Prescription", p.getId());
        }

        List<Map<String, Object>> lines = new ArrayList<>();
        for (PrescriptionItemInput in : r.items()) {
            MedicineRef m = medicines.get(in.medicineId());
            PrescriptionItem item = new PrescriptionItem();
            item.setTenantId(scope.tenantId());
            item.setHospitalId(scope.hospitalId());
            item.setPrescription(p);
            item.setMedicineId(m.id());
            item.setMedicineName(m.name());
            item.setGenericName(m.genericName());
            item.setStrength(m.strength());
            item.setDosageForm(m.dosageForm());
            item.setDose(in.dose());
            item.setRoute(in.route());
            item.setFrequency(in.frequency());
            item.setDurationDays(in.durationDays());
            item.setQuantity(in.quantity());
            item.setDispensedQuantity(0);
            item.setInstructions(in.instructions());
            applySchedule(e, p, item, in);
            prescriptionItems.save(item);
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("prescriptionItemId", item.getId());
            line.put("medicineId", m.id());
            line.put("medicineName", m.name());
            line.put("dose", in.dose());
            line.put("route", in.route().name());
            line.put("frequency", in.frequency());
            line.put("durationDays", in.durationDays());
            line.put("quantity", in.quantity());
            line.put("instructions", in.instructions());
            lines.add(line);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("prescriptionId", p.getId());
        payload.put("prescriptionNumber", p.getPrescriptionNumber());
        payload.put("encounterId", e.getId());
        payload.put("admissionId", e.getAdmissionId());
        payload.put("patientId", e.getPatientId());
        payload.put("patientName", e.getPatientName());
        payload.put("patientUhid", e.getPatientUhid());
        payload.put("prescriberId", prescriber.staffId());
        payload.put("prescriberName", prescriber.displayName());
        payload.put("issuedAt", p.getIssuedAt());
        payload.put("items", lines);
        outbox.enqueue(new OutboxMessage("PRESCRIPTION_ISSUED", "Prescription", p.getId(), "pharmacy-service",
                "/api/v1/pharmacy/internal/prescriptions", scope.tenantId(), scope.hospitalId(), "prescription:" + p.getId(), payload));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PRESCRIPTION_ISSUED",
                "Prescription", p.getId(), e.getPatientId(), lines.size() + " item(s)");
        log.info("Prescription issued id={} number={} items={}", p.getId(), p.getPrescriptionNumber(), lines.size());
        return view(p);
    }

    @Override
    @Transactional
    public PrescriptionView cancelPrescription(UUID prescriptionId, String reason) {
        Scope scope = scopes.hospitalScope();
        Prescription p = prescriptions.findByIdAndTenantIdAndHospitalId(prescriptionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Prescription"));
        assertTreatingClinician(scope.actor(), p.getEncounter());
        if (p.getStatus() != PrescriptionStatus.ISSUED) {
            throw new InvalidStateTransitionException("PRESCRIPTION_ALREADY_DISPENSED",
                    "This prescription has already been (partly) dispensed and cannot be cancelled. Ask the pharmacy to process a return.");
        }
        p.setStatus(PrescriptionStatus.CANCELLED);
        p.setCancellationReason(reason);
        outbox.enqueue(new OutboxMessage("PRESCRIPTION_CANCELLED", "Prescription", p.getId(), "pharmacy-service",
                "/api/v1/pharmacy/internal/prescriptions/cancel", scope.tenantId(), scope.hospitalId(),
                "prescription-cancel:" + p.getId(), Map.of("prescriptionId", p.getId(), "reason", reason)));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PRESCRIPTION_CANCELLED",
                "Prescription", p.getId(), p.getPatientId(), null);
        PrescriptionView view = view(p);
        if (nursingCare != null) {
            prescriptionItems.findByPrescription_IdOrderByCreatedAtAsc(p.getId()).forEach(i -> nursingCare.onDiscontinued(i.getId(), "Prescription cancelled: " + reason));
        }
        return view;
    }

    @Override
    @Transactional(readOnly = true)
    public PrescriptionView prescription(UUID prescriptionId) {
        Scope scope = scopes.hospitalScope();
        return view(prescriptions.findByIdAndTenantIdAndHospitalId(prescriptionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Prescription")));
    }

    @Override
    @Transactional
    public void onDispensed(DispenseEvent event, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "treatment.dispensed")) {
            return;
        }
        Prescription p = prescriptions.findByIdAndTenantIdAndHospitalId(event.prescriptionId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Prescription"));
        Map<UUID, PrescriptionItem> items = prescriptionItems.findByPrescription_IdOrderByCreatedAtAsc(p.getId()).stream()
                .collect(Collectors.toMap(PrescriptionItem::getId, i -> i));
        event.lines().forEach(l -> {
            PrescriptionItem item = items.get(l.prescriptionItemId());
            if (item != null) {
                item.setDispensedQuantity(Math.min(item.getQuantity(), l.totalDispensedQuantity()));
            }
        });
        boolean all = items.values().stream().allMatch(i -> i.getDispensedQuantity() >= i.getQuantity());
        boolean any = items.values().stream().anyMatch(i -> i.getDispensedQuantity() > 0);
        if (p.getStatus() != PrescriptionStatus.CANCELLED) {
            p.setStatus(all ? PrescriptionStatus.DISPENSED : any ? PrescriptionStatus.PARTIALLY_DISPENSED : PrescriptionStatus.ISSUED);
        }
        log.info("Prescription dispense status updated id={} status={}", p.getId(), p.getStatus());
    }

    // ================================================================== helpers

    private PrescriptionView view(Prescription p) {
        return new PrescriptionView(prescriptionMapper.toResponse(p),
                prescriptionItems.findByPrescription_IdOrderByCreatedAtAsc(p.getId()).stream().map(itemMapper::toResponse).toList());
    }

    private Encounter find(Scope scope, UUID id) {
        return encounters.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Encounter"));
    }

    private Encounter openEncounter(Scope scope, UUID id) {
        Encounter e = find(scope, id);
        if (e.getStatus() != EncounterStatus.IN_PROGRESS) {
            throw new InvalidStateTransitionException("ENCOUNTER_CLOSED",
                    "This encounter is " + e.getStatus().name().toLowerCase().replace('_', ' ') + "; no further entries can be added.");
        }
        return e;
    }

    private ClinicalOrder order(Scope scope, UUID encounterId, UUID orderId) {
        return orders.findByIdAndTenantIdAndHospitalId(orderId, scope.tenantId(), scope.hospitalId())
                .filter(o -> o.getEncounter().getId().equals(encounterId))
                .orElseThrow(() -> new ResourceNotFoundException("Clinical order"));
    }

    /** Clinical documentation is restricted to the treating clinician unless the user holds an override privilege. */
    private void assertTreatingClinician(CurrentActor actor, Encounter e) {
        if (actor.has("treatment.encounter.override") || actor.serviceAccount()) {
            return;
        }
        if (actor.staffId() != null && actor.staffId().equals(e.getDoctorId())) {
            // Phase 25: on an open admission the doctor must still be on the care team (expired access ends here).
            if (e.getAdmissionId() != null && inpatientAccess != null) {
                var access = inpatientAccess.access(scopes.hospitalScope(), e.getAdmissionId());
                if (access.admissionActive() && !access.member()) {
                    throw new ScopeViolationException("NOT_ON_CARE_TEAM",
                            "Your access to this inpatient has ended. Ask the attending doctor to add you to the care team again.");
                }
            }
            return;
        }
        throw new ScopeViolationException("NOT_TREATING_CLINICIAN",
                "Only the treating doctor can document this encounter.");
    }

    /** Phase 25: in hospitals where consultants only recommend, a consultant-only member cannot order or prescribe. */
    private void assertMayOrder(Scope scope, Encounter e) {
        if (e.getAdmissionId() == null || inpatientAccess == null || consultationPolicies == null
                || scope.actor().serviceAccount() || scope.actor().has("treatment.encounter.override")) {
            return;
        }
        if (!consultationPolicies.effective(scope.tenantId(), scope.hospitalId()).recommendOnly()) {
            return;
        }
        var access = inpatientAccess.access(scope, e.getAdmissionId());
        if (access.consultantOnly()) {
            throw new ScopeViolationException("CONSULTANT_MAY_ONLY_RECOMMEND",
                    "In this hospital consultants recommend; the attending doctor places the orders. Add it to your recommendations.");
        }
    }

    /** Phase 25: the problem an order / prescription is for must be an active problem of the same admission. */
    private UUID problemFor(Scope scope, Encounter e, UUID problemId) {
        if (problemId == null) {
            return null;
        }
        if (admissionProblems == null || e.getAdmissionId() == null) {
            throw new BusinessRuleException("PROBLEM_NOT_ON_ADMISSION", "Problems can be linked only to inpatient orders.");
        }
        var problem = admissionProblems.findByIdAndTenantIdAndHospitalId(problemId, scope.tenantId(), scope.hospitalId())
                .filter(x -> x.getAdmissionId().equals(e.getAdmissionId()))
                .orElseThrow(() -> new BusinessRuleException("PROBLEM_NOT_ON_ADMISSION", "That problem is not on this admission."));
        if (!"ACTIVE".equals(problem.getStatus())) {
            throw new BusinessRuleException("PROBLEM_NOT_ACTIVE", "That problem is no longer active.");
        }
        return problem.getId();
    }

    /**
     * Phase 25: the same test ordered again on the admission while one is open, or resulted within the hospital's
     * window, needs confirmation with a reason (never a hard block). Serialised per admission and service so two doctors
     * ordering the same test at the same moment both see each other's order.
     */
    private String duplicateCheck(Scope scope, Encounter e, PriceRef service, PlaceOrderRequest r) {
        if (e.getAdmissionId() == null) {
            return null;
        }
        entityManager.createNativeQuery("SELECT CAST(pg_advisory_xact_lock(hashtext(?1)) AS text)")
                .setParameter(1, "order:" + e.getAdmissionId() + ":" + service.serviceId()).getSingleResult();
        int windowHours = consultationPolicies == null ? 24 : consultationPolicies.effective(scope.tenantId(), scope.hospitalId()).duplicateWindowHours();
        Instant since = Instant.now().minus(java.time.Duration.ofHours(windowHours));
        @SuppressWarnings("unchecked")
        List<Object[]> found = entityManager.createNativeQuery("""
                SELECT o.order_number, coalesce(o.ordered_by_name, e.doctor_name), o.status, o.ordered_at
                FROM clinical_orders o JOIN encounters e ON e.id = o.encounter_id
                WHERE o.tenant_id = ?1 AND o.hospital_id = ?2 AND e.admission_id = ?3 AND o.service_id = ?4
                  AND (o.status IN ('ORDERED', 'IN_PROGRESS') OR (o.status = 'COMPLETED' AND o.ordered_at >= ?5))
                ORDER BY o.ordered_at DESC""")
                .setParameter(1, scope.tenantId()).setParameter(2, scope.hospitalId()).setParameter(3, e.getAdmissionId())
                .setParameter(4, service.serviceId()).setParameter(5, java.sql.Timestamp.from(since)).getResultList();
        if (found.isEmpty()) {
            return null;
        }
        boolean confirmed = Boolean.TRUE.equals(r.confirmDuplicate());
        String reason = r.duplicateReason() == null ? null : r.duplicateReason().trim();
        if (!confirmed || reason == null || reason.isEmpty()) {
            Object[] f = found.get(0);
            throw new DuplicateResourceException("POSSIBLE_DUPLICATE_ORDER", service.serviceName() + " is already " + (
                    "COMPLETED".equals(String.valueOf(f[2])) ? "resulted" : "ordered") + " on this admission (" + f[0] + " by " + f[1]
                    + "). To order it again, confirm and give a reason.");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "DUPLICATE_ORDER_CONFIRMED", "Encounter",
                e.getId(), e.getPatientId(), service.serviceCode());
        return reason;
    }

    @SuppressWarnings("unused")
    private static final Set<OrderStatus> OPEN_ORDER = EnumSet.of(OrderStatus.ORDERED, OrderStatus.IN_PROGRESS);
}
