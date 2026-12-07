package com.tattvamedha.moms.radiology.service;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.IdempotencyGuard;
import com.tattvamedha.moms.common.outbox.OutboxService;
import com.tattvamedha.moms.common.outbox.OutboxService.OutboxMessage;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.radiology.dto.response.ImagingOrderResponse;
import com.tattvamedha.moms.radiology.entity.ImagingOrder;
import com.tattvamedha.moms.radiology.entity.enums.ImagingStatus;
import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;
import com.tattvamedha.moms.radiology.entity.enums.Priority;
import com.tattvamedha.moms.radiology.mapper.ImagingOrderMapper;
import com.tattvamedha.moms.radiology.repository.ImagingExaminationRepository;
import com.tattvamedha.moms.radiology.repository.ImagingOrderRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Imaging order lifecycle: ordered -> scheduled -> performed -> reported -> verified. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ImagingWorkflowService {

    /** Phase 24: tells billing the service was performed (optional so unit tests can build this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.ChargePublisher chargeConfirmations;

    /** Queues push / in-app alerts through the outbox (optional so unit tests can construct this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    /** Used only for the capped total of very large lists (CappedPaging). */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cappedEntityManager;

    private final ImagingOrderRepository orders;
    private final ImagingExaminationRepository examinations;
    private final ImagingOrderMapper mapper;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final OutboxService outbox;
    private final IdempotencyGuard idempotency;
    /** This hospital's choice of one- or two-person verification of reports. */
    private final com.tattvamedha.moms.common.verification.ReportVerificationSettings verificationSettings;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    /** Central file store (records-service): report attachments. */
    private final com.tattvamedha.moms.common.files.FileReferenceClient files;

    static final String ATTACHMENT = "IMAGING_ATTACHMENT";

    public record IncomingOrder(@NotNull UUID clinicalOrderId, @NotBlank String orderNumber, @NotNull UUID encounterId,
                                @NotNull UUID patientId, @NotBlank String patientName, String patientUhid, String patientGender,
                                LocalDate patientDateOfBirth, @NotNull UUID serviceId, String serviceCode, @NotBlank String serviceName,
                                @NotBlank String priority, String clinicalNotes, UUID orderingDoctorId, String orderingDoctorName,
                                @NotNull Instant orderedAt) {
    }

    public record IncomingCancellation(@NotNull UUID clinicalOrderId, String reason) {
    }

    public record ScheduleRequest(@NotNull(message = "Schedule time is required") Instant scheduledAt,
                                  @NotBlank(message = "Room is required") @Size(max = 100) String roomName) {
    }

    public record PerformRequest(
            @Size(max = 128) @Pattern(regexp = "^[0-9]+(\\.[0-9]+)*$", message = "Study instance UID must be a DICOM UID") String studyInstanceUid,
            @Size(max = 500) @Pattern(regexp = "^https://[^\\s<>\"]+$", message = "PACS viewer link must be an https:// address") String pacsUrl,
            @Size(max = 4000, message = "Technical notes must be 4000 characters or fewer") String technicianNotes) {
    }

    public record AmendRequest(@NotBlank(message = "Corrected findings are required") @Size(max = 20000) String findings,
                               @NotBlank(message = "Corrected impression is required") @Size(max = 4000) String impression,
                               @NotBlank(message = "Please give the reason for the amendment") @Size(max = 1000) String reason) {
    }

    public record AttachmentRequest(@NotNull(message = "Choose the file to attach") UUID fileId) {
    }

    public record Amendment(UUID id, String previousFindings, String previousImpression, String findings, String impression,
                            String reason, String amendedByName, Instant amendedAt) {
    }

    public record ReportRequest(@NotBlank(message = "Findings are required") @Size(max = 20000) String findings,
                                @NotBlank(message = "Impression is required") @Size(max = 4000) String impression) {
    }

    @Transactional
    public void receive(IncomingOrder in, String key) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(key, "radiology.order-received")
                || orders.findByTenantIdAndHospitalIdAndClinicalOrderId(scope.tenantId(), scope.hospitalId(), in.clinicalOrderId()).isPresent()) {
            return;
        }
        ImagingOrder o = new ImagingOrder();
        o.setTenantId(scope.tenantId());
        o.setHospitalId(scope.hospitalId());
        o.setClinicalOrderId(in.clinicalOrderId());
        o.setClinicalOrderNumber(in.orderNumber());
        o.setEncounterId(in.encounterId());
        o.setPatientId(in.patientId());
        o.setPatientName(in.patientName());
        o.setPatientUhid(in.patientUhid());
        o.setServiceId(in.serviceId());
        o.setServiceName(in.serviceName());
        o.setPriority(Priority.valueOf(in.priority()));
        o.setStatus(ImagingStatus.ORDERED);
        o.setClinicalNotes(in.clinicalNotes());
        o.setOrderingDoctorName(in.orderingDoctorName());
        o.setOrderedAt(in.orderedAt());
        examinations.findFirstByTenantIdAndHospitalIdAndServiceIdAndStatus(scope.tenantId(), scope.hospitalId(), in.serviceId(), MasterStatus.ACTIVE)
                .ifPresent(o::setExamination);
        orders.save(o);
        log.info("Imaging order received id={} clinicalOrder={}", o.getId(), in.orderNumber());
        if (alerts != null) {
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_WORKLIST_ITEM", "imaging-order-received:" + o.getId(), null,
                    "radiology.study.perform", "momsstaff://radiology", "ImagingOrder", o.getId());
        }
    }

    @Transactional
    public void cancelFromClinic(IncomingCancellation c, String key) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(key, "radiology.order-cancelled")) {
            return;
        }
        orders.findByTenantIdAndHospitalIdAndClinicalOrderId(scope.tenantId(), scope.hospitalId(), c.clinicalOrderId())
                .filter(o -> o.getStatus() == ImagingStatus.ORDERED || o.getStatus() == ImagingStatus.SCHEDULED)
                .ifPresent(o -> {
                    o.setStatus(ImagingStatus.CANCELLED);
                    o.setCancellationReason(c.reason());
                });
    }

    @Transactional(readOnly = true)
    public PageResponse<ImagingOrderResponse> worklist(ImagingStatus status, Priority priority, Modality modality, UUID patientId,
                                                       String q, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<ImagingOrder>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status),
                Specs.eq("priority", priority), Specs.eq("examination.modality", modality), Specs.eq("patientId", patientId),
                Specs.search(q, "clinicalOrderNumber", "accessionNumber", "patientName", "patientUhid", "serviceName"));
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(orders, cappedEntityManager, ImagingOrder.class, spec, PageRequests.of(page, size, "orderedAt,asc",
                Set.of("orderedAt", "scheduledAt", "priority"), "orderedAt,asc"), o -> visible(scope, mapper.toResponse(o)));
    }

    /**
     * A patient's imaging history for the patient record (newest first). Doctors see released reports; draft report
     * text stays hidden from anyone outside radiology ({@link #visible}). Viewing is audited.
     */
    @Transactional
    public PageResponse<ImagingOrderResponse> patientHistory(UUID patientId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<ImagingOrder>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId));
        var result = com.tattvamedha.moms.common.persistence.CappedPaging.page(orders, cappedEntityManager, ImagingOrder.class, spec,
                PageRequests.of(page, size, "orderedAt,desc", Set.of("orderedAt"), "orderedAt,desc"), o -> visible(scope, mapper.toResponse(o)));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "IMAGING_HISTORY_VIEWED", "Patient", patientId,
                patientId, null);
        return result;
    }

    @Transactional
    public ImagingOrderResponse schedule(UUID id, ScheduleRequest r) {
        Scope scope = scopes.hospitalScope();
        ImagingOrder o = lock(scope, id);
        require(o, "schedule", ImagingStatus.ORDERED, ImagingStatus.SCHEDULED);
        bindExamination(scope, o);
        if (r.scheduledAt().isBefore(Instant.now().minusSeconds(900))) {
            throw new BusinessRuleException("SCHEDULE_IN_PAST", "The examination cannot be scheduled in the past.");
        }
        o.setScheduledAt(r.scheduledAt());
        o.setRoomName(r.roomName());
        o.setStatus(ImagingStatus.SCHEDULED);
        notifyClinic(scope, o, "ORDERED", null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "IMAGING_SCHEDULED", "ImagingOrder", o.getId(),
                o.getPatientId(), r.roomName());
        return mapper.toResponse(o);
    }

    /** Links an order that arrived before its examination was configured (modality, preparation) if one exists now. */
    private void bindExamination(Scope scope, ImagingOrder o) {
        if (o.getExamination() == null && o.getServiceId() != null) {
            examinations.findFirstByTenantIdAndHospitalIdAndServiceIdAndStatus(scope.tenantId(), scope.hospitalId(), o.getServiceId(), MasterStatus.ACTIVE)
                    .ifPresent(o::setExamination);
        }
    }

    /** The patient is in the room: the examination has started (Procedure in progress). */
    @Transactional
    public ImagingOrderResponse start(UUID id) {
        Scope scope = scopes.hospitalScope();
        ImagingOrder o = lock(scope, id);
        require(o, "start", ImagingStatus.ORDERED, ImagingStatus.SCHEDULED);
        bindExamination(scope, o);
        o.setStartedAt(Instant.now());
        o.setStartedBy(actorId(scope.actor()));
        o.setStarterName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        o.setStatus(ImagingStatus.IN_PROGRESS);
        notifyClinic(scope, o, "IN_PROGRESS", null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "IMAGING_STARTED", "ImagingOrder", o.getId(),
                o.getPatientId(), o.getRoomName());
        return visible(scope, mapper.toResponse(o));
    }

    @Transactional
    public ImagingOrderResponse perform(UUID id, PerformRequest r) {
        Scope scope = scopes.hospitalScope();
        ImagingOrder o = lock(scope, id);
        require(o, "perform", ImagingStatus.ORDERED, ImagingStatus.SCHEDULED, ImagingStatus.IN_PROGRESS);
        if (o.getStartedAt() == null) {
            o.setStartedAt(Instant.now());
            o.setStartedBy(actorId(scope.actor()));
            o.setStarterName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        }
        o.setPerformedAt(Instant.now());
        o.setPerformedBy(actorId(scope.actor()));
        o.setAccessionNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "ACC"));
        o.setStudyInstanceUid(r.studyInstanceUid());
        o.setPacsUrl(r.pacsUrl());
        o.setTechnicianNotes(blankToNull(r.technicianNotes()));
        o.setPerformerName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        o.setStatus(ImagingStatus.PERFORMED);
        notifyClinic(scope, o, "IN_PROGRESS", null);
        if (chargeConfirmations != null && o.getClinicalOrderId() != null) {
            // Phase 24: hospitals that bill diagnostics on performance release the held charge now (idempotent).
            chargeConfirmations.confirmPerformed(scope.tenantId(), scope.hospitalId(), "CLINICAL_ORDER", o.getClinicalOrderId(), o.getPerformedAt());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "IMAGING_PERFORMED", "ImagingOrder", o.getId(),
                o.getPatientId(), o.getAccessionNumber());
        return mapper.toResponse(o);
    }

    @Transactional
    public ImagingOrderResponse report(UUID id, ReportRequest r) {
        Scope scope = scopes.hospitalScope();
        ImagingOrder o = lock(scope, id);
        require(o, "report", ImagingStatus.PERFORMED, ImagingStatus.REPORTED);
        o.setFindings(r.findings());
        o.setImpression(r.impression());
        o.setReportedAt(Instant.now());
        o.setReportedBy(actorId(scope.actor()));
        o.setReporterName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        o.setStatus(ImagingStatus.REPORTED);
        notifyClinic(scope, o, "IN_PROGRESS", null, "AWAITING_VERIFICATION");
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "IMAGING_REPORTED", "ImagingOrder", o.getId(),
                o.getPatientId(), null);
        return mapper.toResponse(o);
    }

    @Transactional
    public ImagingOrderResponse verify(UUID id) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        ImagingOrder o = lock(scope, id);
        require(o, "verify", ImagingStatus.REPORTED);
        // By default another radiologist signs the report off; the hospital may allow single-person verification,
        // and a radiologist may hold permission to verify their own reports.
        boolean samePerson = Objects.equals(o.getReportedBy(), actorId(actor));
        if (samePerson && !actor.has("radiology.report.self-verify")
                && verificationSettings.secondPersonRequired(scope.tenantId(), scope.hospitalId())) {
            throw new ScopeViolationException("SELF_VERIFICATION_NOT_ALLOWED", "The report must be verified by a different radiologist.");
        }
        o.setVerifiedAt(Instant.now());
        o.setVerifiedBy(actorId(actor));
        o.setVerifierName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        o.setStatus(ImagingStatus.VERIFIED);
        notifyClinic(scope, o, "COMPLETED", o.getImpression().length() > 900 ? o.getImpression().substring(0, 900) + "..." : o.getImpression());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "IMAGING_VERIFIED", "ImagingOrder", o.getId(),
                o.getPatientId(), o.getAccessionNumber() + (samePerson ? " (reported and verified by the same person)" : ""));
        if (alerts != null) {
            alerts.toPatient(scope.tenantId(), scope.hospitalId(), "LAB_REPORT_READY", "imaging-report-ready:" + o.getId(),
                    o.getPatientId(), "moms://imaging-reports/" + o.getId(), java.util.Map.of(), "ImagingOrder", o.getId());
        }
        files.releaseToPatient(scope, ATTACHMENT, o.getId(), o.getPatientId());
        log.info("Imaging report verified orderId={}", o.getId());
        return mapper.toResponse(o);
    }

    /**
     * Corrects a released report. The previous text, the reason and who made the change are kept; the ordering
     * clinic and the patient are told the report changed. Only report verifiers may amend.
     */
    @Transactional
    public ImagingOrderResponse amend(UUID id, AmendRequest r) {
        Scope scope = scopes.hospitalScope();
        ImagingOrder o = lock(scope, id);
        if (o.getStatus() != ImagingStatus.VERIFIED) {
            throw new InvalidStateTransitionException("Only a released report can be amended. Edit the report instead while it awaits verification.");
        }
        jdbc.update("""
                INSERT INTO imaging_report_amendments (id, tenant_id, hospital_id, imaging_order_id, previous_findings, previous_impression,
                    findings, impression, reason, amended_by, amended_by_name, amended_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), o.getId(), o.getFindings(), o.getImpression(),
                r.findings(), r.impression(), r.reason().trim(), actorId(scope.actor()),
                com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName(), java.sql.Timestamp.from(Instant.now()));
        o.setFindings(r.findings());
        o.setImpression(r.impression());
        o.setAmendedAt(Instant.now());
        notifyClinic(scope, o, "COMPLETED", "Amended: " + (r.impression().length() > 880 ? r.impression().substring(0, 880) + "..." : r.impression()), "AMENDED");
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "IMAGING_REPORT_AMENDED", "ImagingOrder", o.getId(),
                o.getPatientId(), r.reason().trim());
        if (alerts != null) {
            alerts.toPatient(scope.tenantId(), scope.hospitalId(), "LAB_REPORT_READY", "imaging-report-amended:" + o.getId() + ":" + o.getAmendedAt().toEpochMilli(),
                    o.getPatientId(), "moms://imaging-reports/" + o.getId(), java.util.Map.of(), "ImagingOrder", o.getId());
        }
        log.info("Imaging report amended orderId={}", o.getId());
        return mapper.toResponse(o);
    }

    /** Earlier versions of a released report, newest first. Radiology reporting staff and clinicians. */
    @Transactional(readOnly = true)
    public java.util.List<Amendment> amendments(UUID id) {
        Scope scope = scopes.hospitalScope();
        orders.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Imaging order"));
        return jdbc.query("""
                SELECT id, previous_findings, previous_impression, findings, impression, reason, amended_by_name, amended_at
                FROM imaging_report_amendments WHERE imaging_order_id = ? AND tenant_id = ? AND hospital_id = ? ORDER BY amended_at DESC""",
                (rs, i) -> new Amendment((UUID) rs.getObject("id"), rs.getString("previous_findings"), rs.getString("previous_impression"),
                        rs.getString("findings"), rs.getString("impression"), rs.getString("reason"), rs.getString("amended_by_name"),
                        rs.getTimestamp("amended_at").toInstant()),
                id, scope.tenantId(), scope.hospitalId());
    }

    /**
     * Attaches a supporting document or report PDF (uploaded to the central file store for this order). Diagnostic
     * images themselves stay in PACS. After release only report verifiers may add files, and the patient sees them.
     */
    @Transactional
    public void addAttachment(UUID id, AttachmentRequest r) {
        Scope scope = scopes.hospitalScope();
        ImagingOrder o = lock(scope, id);
        if (o.getStatus() == ImagingStatus.CANCELLED) {
            throw new InvalidStateTransitionException("Files cannot be added to a cancelled imaging order.");
        }
        boolean released = o.getStatus() == ImagingStatus.VERIFIED;
        if (released && !scope.actor().has("radiology.report.verify")) {
            throw new ScopeViolationException("ATTACHMENT_AFTER_RELEASE", "Only a radiologist who verifies reports can add files to a released report.");
        }
        files.attach(scope, r.fileId(), ATTACHMENT, o.getId(), o.getPatientId());
        if (released) {
            files.releaseToPatient(scope, ATTACHMENT, o.getId(), o.getPatientId());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "IMAGING_ATTACHMENT_ADDED", "ImagingOrder", o.getId(),
                o.getPatientId(), r.fileId().toString());
    }

    /** Removes an attachment before the report is released. Released attachments are part of the record and stay. */
    @Transactional
    public void removeAttachment(UUID id, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        ImagingOrder o = lock(scope, id);
        if (o.getStatus() == ImagingStatus.VERIFIED) {
            throw new InvalidStateTransitionException("Files of a released report cannot be removed. Add a corrected file and amend the report instead.");
        }
        files.retire(scope, fileId, o.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "IMAGING_ATTACHMENT_REMOVED", "ImagingOrder", o.getId(),
                o.getPatientId(), fileId.toString());
    }

    private ImagingOrderResponse visible(Scope scope, ImagingOrderResponse r) {
        boolean released = r.status() == ImagingStatus.VERIFIED;
        return released || scope.actor().hasAny("radiology.report.write", "radiology.report.verify") ? r : r.withoutReport();
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    @Transactional // audited access
    public ImagingOrderResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        ImagingOrder o = orders.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Imaging order"));
        boolean released = o.getStatus() == ImagingStatus.VERIFIED;
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "IMAGING_VIEWED", "ImagingOrder", o.getId(),
                o.getPatientId(), null);
        ImagingOrderResponse r = mapper.toResponse(o);
        if (!released && !scope.actor().hasAny("radiology.report.write", "radiology.report.verify")) {
            // Unverified findings are never shown outside the radiology reporting team.
            return r.withoutReport();
        }
        return r;
    }

    private void notifyClinic(Scope scope, ImagingOrder o, String status, String summary) {
        notifyClinic(scope, o, status, summary, o.getStatus().name());
    }

    /**
     * Tells the ordering doctor's clinical order how the study is progressing: the order status and radiology's own
     * step ({@code departmentStatus}: SCHEDULED, IN_PROGRESS, PERFORMED, AWAITING_VERIFICATION, VERIFIED, AMENDED).
     */
    private void notifyClinic(Scope scope, ImagingOrder o, String status, String summary, String departmentStatus) {
        if (o.getClinicalOrderId() == null) {
            return;
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("clinicalOrderId", o.getClinicalOrderId());
        event.put("status", status);
        event.put("resultSummary", summary);
        event.put("departmentStatus", departmentStatus);
        event.put("at", Instant.now());
        outbox.enqueue(new OutboxMessage("IMAGING_ORDER_" + status, "ImagingOrder", o.getId(), "treatment-service",
                "/api/v1/treatments/internal/order-status", scope.tenantId(), scope.hospitalId(),
                "imaging-status:" + o.getId() + ":" + departmentStatus + ":" + System.currentTimeMillis() / 1000, event));
    }

    private ImagingOrder lock(Scope scope, UUID id) {
        return orders.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Imaging order"));
    }

    private static void require(ImagingOrder o, String action, ImagingStatus... allowed) {
        for (ImagingStatus s : allowed) {
            if (o.getStatus() == s) {
                return;
            }
        }
        throw new InvalidStateTransitionException("Cannot " + action + " an imaging order that is " + o.getStatus().name().toLowerCase() + ".");
    }

    private static UUID actorId(CurrentActor a) {
        return a.staffId() != null ? a.staffId() : a.userId();
    }
}
