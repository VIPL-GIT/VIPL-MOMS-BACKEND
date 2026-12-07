package com.tattvamedha.moms.treatment.service.impl;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.verification.ReportVerificationSettings;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.outbox.NotificationPublisher;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.Counts;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.PerformRequest;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.ProcedureStudyView;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.ReportRequest;
import com.tattvamedha.moms.treatment.entity.ClinicalOrder;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.ProcedureStudy;
import com.tattvamedha.moms.treatment.entity.enums.OrderStatus;
import com.tattvamedha.moms.treatment.entity.enums.ProcedureStudyStatus;
import com.tattvamedha.moms.treatment.repository.ClinicalOrderRepository;
import com.tattvamedha.moms.treatment.repository.ProcedureStudyRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Procedure fulfilment (ECG first). A procedure order placed by the doctor becomes a study on the procedure worklist:
 * an authorised person performs it ({@code procedure.perform}), a clinician writes findings and interpretation
 * ({@code procedure.report}), and a <em>different</em> clinician verifies and releases it ({@code procedure.verify}).
 * Only then do the ordering doctor and the patient see the report and the order shows as completed. Procedures are not
 * sent to radiology or the laboratory.
 */
@Slf4j
@Service
public class ProcedureStudyService {

    public static final String ATTACHMENT = "PROCEDURE_ATTACHMENT";
    private static final Set<ProcedureStudyStatus> OPEN = EnumSet.of(ProcedureStudyStatus.ORDERED, ProcedureStudyStatus.PERFORMED,
            ProcedureStudyStatus.REPORTED);

    private final ProcedureStudyRepository studies;
    private final ClinicalOrderRepository orders;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final ReportVerificationSettings verificationSettings;
    private Clock clock = Clock.systemUTC();

    @Autowired(required = false)
    private NotificationPublisher alerts;
    @Autowired(required = false)
    private FileReferenceClient files;

    public ProcedureStudyService(ProcedureStudyRepository studies, ClinicalOrderRepository orders, ScopeResolver scopes,
                                 AuditPublisher audit, ReportVerificationSettings verificationSettings) {
        this.studies = studies;
        this.orders = orders;
        this.scopes = scopes;
        this.audit = audit;
        this.verificationSettings = verificationSettings;
    }

    public void useClock(Clock c) {
        this.clock = c;
    }

    // ================================================================== order lifecycle (called by the encounter service)

    /** A procedure order was placed: it joins the procedure worklist. */
    public void onOrderPlaced(Scope scope, ClinicalOrder o, Encounter e) {
        ProcedureStudy s = new ProcedureStudy();
        s.setTenantId(scope.tenantId());
        s.setHospitalId(scope.hospitalId());
        s.setClinicalOrderId(o.getId());
        s.setEncounterId(e.getId());
        s.setAdmissionId(e.getAdmissionId());
        s.setPatientId(e.getPatientId());
        s.setPatientName(e.getPatientName());
        s.setPatientUhid(e.getPatientUhid());
        s.setOrderNumber(o.getOrderNumber());
        s.setServiceId(o.getServiceId());
        s.setServiceCode(o.getServiceCode());
        s.setServiceName(o.getServiceName());
        s.setPriority(o.getPriority().name());
        s.setClinicalNotes(o.getClinicalNotes());
        s.setOrderingDoctorId(e.getDoctorId());
        s.setOrderingDoctorName(e.getDoctorName());
        s.setOrderedAt(o.getOrderedAt());
        studies.save(s);
        if (alerts != null) {
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_WORKLIST_ITEM", "procedure-ordered:" + s.getId(), null,
                    "procedure.perform", "momsstaff://procedures", "ProcedureStudy", s.getId());
        }
    }

    /** The doctor cancelled the order before it was performed. */
    public void onOrderCancelled(UUID clinicalOrderId, String reason) {
        studies.findByClinicalOrderId(clinicalOrderId).ifPresent(s -> {
            if (s.getStatus() == ProcedureStudyStatus.ORDERED) {
                s.setStatus(ProcedureStudyStatus.CANCELLED);
                s.setCancelledAt(now());
                s.setCancelReason(reason);
            }
        });
    }

    /** The legacy "complete" shortcut must not bypass interpretation and verification of a procedure on the worklist. */
    public boolean managedByWorklist(UUID clinicalOrderId) {
        return studies.findByClinicalOrderId(clinicalOrderId).isPresent();
    }

    // ================================================================== worklist

    @Transactional(readOnly = true)
    public PageResponse<ProcedureStudyView> worklist(ProcedureStudyStatus status, String q, int page, int size) {
        Scope scope = scopes.hospitalScope();
        Set<ProcedureStudyStatus> statuses = status == null ? OPEN : EnumSet.of(status);
        String term = q == null ? "" : q.trim().toLowerCase();
        return PageResponse.of(studies.worklist(scope.tenantId(), scope.hospitalId(), statuses, term,
                PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100))), s -> visible(scope, s));
    }

    @Transactional(readOnly = true)
    public Counts counts() {
        Scope scope = scopes.hospitalScope();
        return new Counts(studies.countByTenantIdAndHospitalIdAndStatus(scope.tenantId(), scope.hospitalId(), ProcedureStudyStatus.ORDERED),
                studies.countByTenantIdAndHospitalIdAndStatus(scope.tenantId(), scope.hospitalId(), ProcedureStudyStatus.PERFORMED),
                studies.countByTenantIdAndHospitalIdAndStatus(scope.tenantId(), scope.hospitalId(), ProcedureStudyStatus.REPORTED));
    }

    @Transactional
    public ProcedureStudyView get(UUID id) {
        Scope scope = scopes.hospitalScope();
        ProcedureStudy s = studies.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Procedure"));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "PROCEDURE_VIEWED", "ProcedureStudy", s.getId(),
                s.getPatientId(), null);
        return visible(scope, s);
    }

    /** A patient's procedures at this hospital (doctor view and the patient record). Unreleased reports stay hidden. */
    @Transactional(readOnly = true)
    public List<ProcedureStudyView> forPatient(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        return studies.findByTenantIdAndHospitalIdAndPatientIdOrderByOrderedAtDesc(scope.tenantId(), scope.hospitalId(), patientId)
                .stream().map(s -> visible(scope, s)).toList();
    }

    // ================================================================== work

    @Transactional
    public ProcedureStudyView perform(UUID id, PerformRequest r) {
        Scope scope = scopes.hospitalScope();
        ProcedureStudy s = lock(scope, id);
        if (s.getStatus() != ProcedureStudyStatus.ORDERED) {
            throw new InvalidStateTransitionException("PROCEDURE_ALREADY_PERFORMED", s.getStatus() == ProcedureStudyStatus.CANCELLED
                    ? "This order was cancelled by the doctor." : "This procedure was already performed by " + s.getPerformedByName() + ".");
        }
        s.setStatus(ProcedureStudyStatus.PERFORMED);
        s.setPerformedAt(now());
        s.setPerformedBy(scope.actor().auditId());
        s.setPerformedByName(ActorResolver.currentDisplayName());
        s.setPerformedNotes(blank(r == null ? null : r.notes()));
        order(scope, s).ifPresent(o -> {
            if (o.getStatus() == OrderStatus.ORDERED) {
                o.setStatus(OrderStatus.IN_PROGRESS); // the doctor can no longer cancel it from the encounter
            }
        });
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PROCEDURE_PERFORMED", "ProcedureStudy",
                s.getId(), s.getPatientId(), s.getServiceName());
        if (alerts != null) {
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_WORKLIST_ITEM", "procedure-performed:" + s.getId(), null,
                    "procedure.report", "momsstaff://procedures", "ProcedureStudy", s.getId());
        }
        return visible(scope, s);
    }

    @Transactional
    public ProcedureStudyView report(UUID id, ReportRequest r) {
        Scope scope = scopes.hospitalScope();
        ProcedureStudy s = lock(scope, id);
        if (s.getStatus() == ProcedureStudyStatus.REPORTED && !scope.actor().auditId().equals(s.getReportedBy())) {
            throw new BusinessRuleException("REPORT_WRITTEN_BY_OTHER", "This report was written by " + s.getReportedByName()
                    + ". Verify it, or ask them to correct it.");
        }
        if (s.getStatus() != ProcedureStudyStatus.PERFORMED && s.getStatus() != ProcedureStudyStatus.REPORTED) {
            throw new InvalidStateTransitionException("PROCEDURE_NOT_PERFORMED", s.getStatus() == ProcedureStudyStatus.ORDERED
                    ? "Record that the procedure was performed before writing the report."
                    : "This report can no longer be changed (" + s.getStatus().name().toLowerCase() + ").");
        }
        s.setFindings(r.findings().trim());
        s.setInterpretation(r.interpretation().trim());
        s.setStatus(ProcedureStudyStatus.REPORTED);
        s.setReportedAt(now());
        s.setReportedBy(scope.actor().auditId());
        s.setReportedByName(ActorResolver.currentDisplayName());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PROCEDURE_REPORTED", "ProcedureStudy",
                s.getId(), s.getPatientId(), s.getServiceName());
        if (alerts != null) {
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_WORKLIST_ITEM", "procedure-reported:" + s.getId(), null,
                    "procedure.verify", "momsstaff://procedures", "ProcedureStudy", s.getId());
        }
        return visible(scope, s);
    }

    @Transactional
    public ProcedureStudyView verify(UUID id) {
        Scope scope = scopes.hospitalScope();
        ProcedureStudy s = lock(scope, id);
        if (s.getStatus() != ProcedureStudyStatus.REPORTED) {
            throw new InvalidStateTransitionException("PROCEDURE_NOT_REPORTED", s.getStatus() == ProcedureStudyStatus.VERIFIED
                    ? "This report was already verified by " + s.getVerifiedByName() + "." : "Only a written report can be verified.");
        }
        boolean samePerson = scope.actor().auditId().equals(s.getReportedBy());
        if (samePerson && verificationSettings.secondPersonRequired(scope.tenantId(), scope.hospitalId())) {
            throw new ScopeViolationException("SELF_VERIFICATION_NOT_ALLOWED", "The report must be verified by a different clinician.");
        }
        Instant now = now();
        s.setStatus(ProcedureStudyStatus.VERIFIED);
        s.setVerifiedAt(now);
        s.setVerifiedBy(scope.actor().auditId());
        s.setVerifiedByName(ActorResolver.currentDisplayName());
        order(scope, s).ifPresent(o -> {
            o.setStatus(OrderStatus.COMPLETED);
            o.setCompletedAt(now);
            String summary = s.getInterpretation();
            o.setResultSummary(summary.length() > 1000 ? summary.substring(0, 999) + "…" : summary);
        });
        if (files != null) {
            files.releaseToPatient(scope, ATTACHMENT, s.getId(), s.getPatientId());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PROCEDURE_VERIFIED", "ProcedureStudy",
                s.getId(), s.getPatientId(), s.getServiceName() + (samePerson ? " (interpreted and verified by the same person)" : ""));
        if (alerts != null) {
            if (s.getOrderingDoctorId() != null) {
                alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "procedure-released:" + s.getId(),
                        List.of(s.getOrderingDoctorId()), null, "momsstaff://procedures", "ProcedureStudy", s.getId());
            }
            alerts.toPatient(scope.tenantId(), scope.hospitalId(), "LAB_REPORT_READY", "procedure-report:" + s.getId(), s.getPatientId(),
                    "momspatient://reports", Map.of("reportName", s.getServiceName()), "ProcedureStudy", s.getId());
        }
        return visible(scope, s);
    }

    @Transactional
    public void addAttachment(UUID id, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        ProcedureStudy s = lock(scope, id);
        if (s.getStatus() == ProcedureStudyStatus.CANCELLED || s.getStatus() == ProcedureStudyStatus.ORDERED) {
            throw new InvalidStateTransitionException("PROCEDURE_NOT_PERFORMED", "Attach the tracing or document after the procedure is performed.");
        }
        boolean released = s.getStatus() == ProcedureStudyStatus.VERIFIED;
        if (released && !scope.actor().has("procedure.verify")) {
            throw new ScopeViolationException("ATTACHMENT_AFTER_RELEASE", "Only a clinician who verifies reports can add files to a released report.");
        }
        requireFiles().attach(scope, fileId, ATTACHMENT, s.getId(), s.getPatientId());
        if (released) {
            files.releaseToPatient(scope, ATTACHMENT, s.getId(), s.getPatientId());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PROCEDURE_ATTACHMENT_ADDED", "ProcedureStudy",
                s.getId(), s.getPatientId(), fileId.toString());
    }

    @Transactional
    public void removeAttachment(UUID id, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        ProcedureStudy s = lock(scope, id);
        if (s.getStatus() == ProcedureStudyStatus.VERIFIED) {
            throw new InvalidStateTransitionException("PROCEDURE_RELEASED", "Files of a released report cannot be removed.");
        }
        requireFiles().retire(scope, fileId, s.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PROCEDURE_ATTACHMENT_REMOVED", "ProcedureStudy",
                s.getId(), s.getPatientId(), fileId.toString());
    }

    // ================================================================== helpers

    private FileReferenceClient requireFiles() {
        if (files == null) {
            throw new BusinessRuleException("FILES_UNAVAILABLE", "File storage is not available right now. Try again later.");
        }
        return files;
    }

    private ProcedureStudy lock(Scope scope, UUID id) {
        return studies.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Procedure"));
    }

    private java.util.Optional<ClinicalOrder> order(Scope scope, ProcedureStudy s) {
        return orders.findByIdAndTenantIdAndHospitalId(s.getClinicalOrderId(), scope.tenantId(), scope.hospitalId());
    }

    private ProcedureStudyView visible(Scope scope, ProcedureStudy s) {
        ProcedureStudyView v = view(s);
        boolean released = s.getStatus() == ProcedureStudyStatus.VERIFIED;
        return released || scope.actor().hasAny("procedure.report", "procedure.verify") ? v : v.withoutReport();
    }

    static ProcedureStudyView view(ProcedureStudy s) {
        return new ProcedureStudyView(s.getId(), s.getClinicalOrderId(), s.getOrderNumber(), s.getEncounterId(), s.getAdmissionId(),
                s.getPatientId(), s.getPatientName(), s.getPatientUhid(), s.getServiceId(), s.getServiceCode(), s.getServiceName(),
                s.getPriority(), s.getClinicalNotes(), s.getOrderingDoctorName(), s.getOrderedAt(), s.getStatus(), s.getPerformedAt(),
                s.getPerformedByName(), s.getPerformedNotes(), s.getFindings(), s.getInterpretation(), s.getReportedAt(),
                s.getReportedByName(), s.getReportedBy(), s.getVerifiedAt(), s.getVerifiedByName(), s.getCancelledAt(), s.getCancelReason(),
                s.getVersion());
    }

    private Instant now() {
        return clock.instant();
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
