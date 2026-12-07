package com.tattvamedha.moms.laboratory.service.impl;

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
import com.tattvamedha.moms.laboratory.dto.LabDtos.EnterResultsRequest;
import com.tattvamedha.moms.laboratory.dto.LabDtos.IncomingCancellation;
import com.tattvamedha.moms.laboratory.dto.LabDtos.IncomingOrder;
import com.tattvamedha.moms.laboratory.dto.LabDtos.LabReport;
import com.tattvamedha.moms.laboratory.dto.LabDtos.ResultValue;
import com.tattvamedha.moms.laboratory.dto.response.LabOrderResponse;
import com.tattvamedha.moms.laboratory.entity.LabOrder;
import com.tattvamedha.moms.laboratory.entity.LabResult;
import com.tattvamedha.moms.laboratory.entity.LabTestParameter;
import com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.Priority;
import com.tattvamedha.moms.laboratory.entity.enums.ResultFlag;
import com.tattvamedha.moms.laboratory.entity.enums.ResultType;
import com.tattvamedha.moms.laboratory.mapper.LabOrderMapper;
import com.tattvamedha.moms.laboratory.mapper.LabResultMapper;
import com.tattvamedha.moms.laboratory.repository.LabOrderRepository;
import com.tattvamedha.moms.laboratory.repository.LabResultRepository;
import com.tattvamedha.moms.laboratory.repository.LabTestDefinitionRepository;
import com.tattvamedha.moms.laboratory.repository.LabTestParameterRepository;
import com.tattvamedha.moms.laboratory.service.LabWorkflowService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class LabWorkflowServiceImpl implements LabWorkflowService {
    /** Queues push / in-app alerts through the outbox (optional so unit tests can construct this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    /** Used only for the capped total of very large lists (CappedPaging). */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cappedEntityManager;

    private final LabOrderRepository orders;
    private final LabResultRepository results;
    private final LabTestDefinitionRepository tests;
    private final LabTestParameterRepository parameters;
    private final LabOrderMapper orderMapper;
    private final LabResultMapper resultMapper;
    private final com.tattvamedha.moms.laboratory.mapper.LabTestParameterMapper parameterMapper;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final OutboxService outbox;
    private final IdempotencyGuard idempotency;
    /** This hospital's choice of one- or two-person verification of results. */
    private final com.tattvamedha.moms.common.verification.ReportVerificationSettings verificationSettings;

    /** Phase 24: tells billing the service was performed (optional so unit tests can build this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.ChargePublisher chargeConfirmations;

    /** Central file store: result attachments become visible to the patient when the results are released. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.files.FileReferenceClient files;

    // ------------------------------------------------------------------ intake from clinics

    @Override
    @Transactional
    public void receiveOrder(IncomingOrder in, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "laboratory.order-received")
                || orders.findByTenantIdAndHospitalIdAndClinicalOrderId(scope.tenantId(), scope.hospitalId(), in.clinicalOrderId()).isPresent()) {
            return;
        }
        LabOrder o = new LabOrder();
        o.setTenantId(scope.tenantId());
        o.setHospitalId(scope.hospitalId());
        o.setClinicalOrderId(in.clinicalOrderId());
        o.setClinicalOrderNumber(in.orderNumber());
        o.setEncounterId(in.encounterId());
        o.setPatientId(in.patientId());
        o.setPatientName(in.patientName());
        o.setPatientUhid(in.patientUhid());
        o.setPatientGender(in.patientGender());
        o.setPatientDateOfBirth(in.patientDateOfBirth());
        o.setServiceId(in.serviceId());
        o.setServiceCode(in.serviceCode());
        o.setServiceName(in.serviceName());
        o.setPriority(Priority.valueOf(in.priority()));
        o.setStatus(LabOrderStatus.ORDERED);
        o.setClinicalNotes(in.clinicalNotes());
        o.setOrderingDoctorId(in.orderingDoctorId());
        o.setOrderingDoctorName(in.orderingDoctorName());
        o.setOrderedAt(in.orderedAt());
        o.setRejectionCount(0);
        tests.findFirstByTenantIdAndHospitalIdAndServiceIdAndStatus(scope.tenantId(), scope.hospitalId(), in.serviceId(), MasterStatus.ACTIVE)
                .ifPresentOrElse(o::setTestDefinition,
                        () -> log.warn("No active lab test definition for serviceId={}; order {} needs configuration before results",
                                in.serviceId(), in.orderNumber()));
        orders.save(o);
        log.info("Lab order received id={} clinicalOrder={} priority={}", o.getId(), in.orderNumber(), o.getPriority());
        if (alerts != null) {
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_WORKLIST_ITEM", "lab-order-received:" + o.getId(), null,
                    "laboratory.sample.collect", "momsstaff://lab", "LabOrder", o.getId());
        }
    }

    @Override
    @Transactional
    public void cancelFromClinic(IncomingCancellation c, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "laboratory.order-cancelled")) {
            return;
        }
        orders.findByTenantIdAndHospitalIdAndClinicalOrderId(scope.tenantId(), scope.hospitalId(), c.clinicalOrderId())
                .ifPresent(o -> {
                    if (o.getStatus() == LabOrderStatus.VERIFIED) {
                        log.warn("Clinic cancellation ignored for verified lab order {}", o.getId());
                        return;
                    }
                    o.setStatus(LabOrderStatus.CANCELLED);
                    o.setCancellationReason(c.reason());
                });
    }

    // ------------------------------------------------------------------ worklist

    @Override
    @Transactional(readOnly = true)
    public PageResponse<LabOrderResponse> worklist(LabOrderStatus status, Priority priority, LabSection section, UUID patientId,
                                                   String q, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<LabOrder>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status),
                Specs.eq("priority", priority), Specs.eq("testDefinition.section", section), Specs.eq("patientId", patientId),
                Specs.search(q, "clinicalOrderNumber", "specimenNumber", "patientName", "patientUhid", "serviceName"));
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(orders, cappedEntityManager, LabOrder.class, spec, PageRequests.of(page, size, "orderedAt,asc",
                Set.of("orderedAt", "priority", "collectedAt"), "orderedAt,asc"), orderMapper::toResponse);
    }

    @Override
    @Transactional
    public PageResponse<LabOrderResponse> patientHistory(UUID patientId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<LabOrder>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId));
        var result = com.tattvamedha.moms.common.persistence.CappedPaging.page(orders, cappedEntityManager, LabOrder.class, spec,
                PageRequests.of(page, size, "orderedAt,desc", Set.of("orderedAt"), "orderedAt,desc"), orderMapper::toResponse);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "LAB_HISTORY_VIEWED", "Patient", patientId,
                patientId, null);
        return result;
    }

    // ------------------------------------------------------------------ specimen

    @Override
    @Transactional
    public LabOrderResponse collectSample(UUID orderId) {
        Scope scope = scopes.hospitalScope();
        LabOrder o = lock(scope, orderId);
        require(o, "collect a sample for", LabOrderStatus.ORDERED);
        bindDefinition(scope, o);
        o.setSpecimenNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "SPM"));
        o.setCollectedAt(Instant.now());
        o.setCollectedBy(actorId(scope.actor()));
        o.setStatus(LabOrderStatus.SAMPLE_COLLECTED);
        notifyClinic(scope, o, "IN_PROGRESS", null);
        if (chargeConfirmations != null && o.getClinicalOrderId() != null) {
            // Phase 24: hospitals that bill diagnostics on performance release the held charge now (idempotent).
            chargeConfirmations.confirmPerformed(scope.tenantId(), scope.hospitalId(), "CLINICAL_ORDER", o.getClinicalOrderId(), o.getCollectedAt());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "LAB_SAMPLE_COLLECTED",
                "LabOrder", o.getId(), o.getPatientId(), o.getSpecimenNumber());
        log.info("Specimen collected orderId={} specimen={}", o.getId(), o.getSpecimenNumber());
        return orderMapper.toResponse(o);
    }

    @Override
    @Transactional
    public LabOrderResponse receiveSample(UUID orderId) {
        Scope scope = scopes.hospitalScope();
        LabOrder o = lock(scope, orderId);
        require(o, "receive the sample for", LabOrderStatus.SAMPLE_COLLECTED);
        bindDefinition(scope, o);
        o.setReceivedAt(Instant.now());
        o.setStatus(LabOrderStatus.RECEIVED);
        notifyClinic(scope, o, "IN_PROGRESS", null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "LAB_SAMPLE_RECEIVED",
                "LabOrder", o.getId(), o.getPatientId(), o.getSpecimenNumber());
        return orderMapper.toResponse(o);
    }

    @Override
    @Transactional
    public LabOrderResponse rejectSample(UUID orderId, String reason) {
        Scope scope = scopes.hospitalScope();
        LabOrder o = lock(scope, orderId);
        require(o, "reject the sample for", LabOrderStatus.SAMPLE_COLLECTED, LabOrderStatus.RECEIVED);
        String rejectedSpecimen = o.getSpecimenNumber();
        // Back to ORDERED for recollection; the rejected specimen stays in the audit trail.
        o.setStatus(LabOrderStatus.ORDERED);
        o.setSpecimenNumber(null);
        o.setCollectedAt(null);
        o.setCollectedBy(null);
        o.setReceivedAt(null);
        o.setRejectionCount(o.getRejectionCount() + 1);
        o.setLastRejectionReason(reason);
        notifyClinic(scope, o, "IN_PROGRESS", null, "RECOLLECTION_NEEDED");
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "LAB_SAMPLE_REJECTED",
                "LabOrder", o.getId(), o.getPatientId(), rejectedSpecimen + ": " + reason);
        log.warn("Specimen rejected orderId={} specimen={}", o.getId(), rejectedSpecimen);
        return orderMapper.toResponse(o);
    }

    // ------------------------------------------------------------------ results

    @Override
    @Transactional
    public LabReport enterResults(UUID orderId, EnterResultsRequest request) {
        Scope scope = scopes.hospitalScope();
        LabOrder o = lock(scope, orderId);
        require(o, "enter results for", LabOrderStatus.RECEIVED, LabOrderStatus.RESULT_ENTERED);
        bindDefinition(scope, o);
        if (o.getTestDefinition() == null) {
            throw new BusinessRuleException("TEST_NOT_CONFIGURED",
                    "This test has no laboratory definition. Configure the test and its parameters first.");
        }
        Map<UUID, LabTestParameter> params = parameters
                .findByTestDefinition_IdAndStatusOrderBySortOrderAsc(o.getTestDefinition().getId(), MasterStatus.ACTIVE)
                .stream().collect(Collectors.toMap(LabTestParameter::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        if (params.isEmpty()) {
            throw new BusinessRuleException("NO_ACTIVE_PARAMETERS", "No active parameters are configured for this test.");
        }
        Map<UUID, ResultValue> submitted = new HashMap<>();
        for (ResultValue v : request.results()) {
            if (!params.containsKey(v.parameterId())) {
                throw new BusinessRuleException("UNKNOWN_PARAMETER", "A submitted result does not belong to this test.");
            }
            if (submitted.put(v.parameterId(), v) != null) {
                throw new BusinessRuleException("DUPLICATE_PARAMETER", "A parameter was submitted more than once.");
            }
        }
        List<String> missing = params.values().stream().filter(p -> !submitted.containsKey(p.getId())).map(LabTestParameter::getName).toList();
        if (!missing.isEmpty()) {
            throw new BusinessRuleException("RESULTS_INCOMPLETE", "Enter results for all parameters: " + String.join(", ", missing) + ".");
        }
        results.deleteByLabOrder_Id(o.getId()); // re-entry before verification replaces the draft set
        results.flush();
        boolean critical = false;
        for (LabTestParameter p : params.values()) {
            ResultValue v = submitted.get(p.getId());
            LabResult r = new LabResult();
            r.setTenantId(scope.tenantId());
            r.setHospitalId(scope.hospitalId());
            r.setLabOrder(o);
            r.setParameter(p);
            r.setParameterName(p.getName());
            r.setUnit(p.getUnit());
            r.setSortOrder(p.getSortOrder());
            r.setComment(v.comment());
            r.setReferenceRange(referenceRange(p));
            if (p.getResultType() == ResultType.NUMERIC) {
                if (v.numericValue() == null) {
                    throw new BusinessRuleException("NUMERIC_RESULT_REQUIRED", p.getName() + " requires a numeric value.");
                }
                r.setNumericValue(v.numericValue());
                r.setFlag(flag(p, v.numericValue()));
            } else {
                if (v.textValue() == null || v.textValue().isBlank()) {
                    throw new BusinessRuleException("TEXT_RESULT_REQUIRED", p.getName() + " requires a result.");
                }
                r.setTextValue(v.textValue().trim());
                r.setFlag(ResultFlag.NORMAL);
            }
            critical |= r.getFlag() == ResultFlag.CRITICAL_HIGH || r.getFlag() == ResultFlag.CRITICAL_LOW;
            results.save(r);
        }
        o.setCriticalResult(critical);
        o.setStatus(LabOrderStatus.RESULT_ENTERED);
        o.setResultEnteredAt(Instant.now());
        notifyClinic(scope, o, "IN_PROGRESS", null, "AWAITING_VERIFICATION");
        o.setResultEnteredBy(actorId(scope.actor()));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "LAB_RESULTS_ENTERED",
                "LabOrder", o.getId(), o.getPatientId(), params.size() + " parameter(s)" + (critical ? ", CRITICAL" : ""));
        log.info("Lab results entered orderId={} parameters={} critical={}", o.getId(), params.size(), critical);
        return report(o, false);
    }

    @Override
    @Transactional
    public LabReport verify(UUID orderId) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        LabOrder o = lock(scope, orderId);
        require(o, "verify", LabOrderStatus.RESULT_ENTERED);
        // Four-eyes principle by default: the person who entered results may not verify them, unless the hospital
        // chose single-person verification or this person may verify their own results.
        boolean samePerson = Objects.equals(o.getResultEnteredBy(), actorId(actor));
        if (samePerson && !actor.has("laboratory.result.self-verify")
                && verificationSettings.secondPersonRequired(scope.tenantId(), scope.hospitalId())) {
            throw new ScopeViolationException("SELF_VERIFICATION_NOT_ALLOWED",
                    "Results must be verified by a different authorised person than the one who entered them.");
        }
        o.setStatus(LabOrderStatus.VERIFIED);
        o.setVerifiedAt(Instant.now());
        o.setVerifiedBy(actorId(actor));
        o.setVerifierName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        List<LabResult> rs = results.findByLabOrder_IdOrderBySortOrderAsc(o.getId());
        long abnormal = rs.stream().filter(r -> r.getFlag() != ResultFlag.NORMAL).count();
        notifyClinic(scope, o, "COMPLETED", rs.size() + " parameter(s), " + abnormal + " outside reference range"
                + (o.isCriticalResult() ? " - CRITICAL VALUE" : ""));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION,
                o.isCriticalResult() ? "LAB_CRITICAL_RESULT_RELEASED" : "LAB_RESULTS_VERIFIED",
                "LabOrder", o.getId(), o.getPatientId(), o.getSpecimenNumber()
                        + (samePerson ? " (entered and verified by the same person)" : ""));
        if (o.isCriticalResult()) {
            log.warn("Critical lab result released orderId={} - ordering clinician must be informed per hospital protocol", o.getId());
            if (alerts != null && o.getOrderingDoctorId() != null) {
                alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "lab-critical:" + o.getId(),
                        List.of(o.getOrderingDoctorId()), null, "momsstaff://opd", "LabOrder", o.getId());
            }
        }
        // Released to the patient only now that it is verified.
        if (alerts != null) {
            alerts.toPatient(scope.tenantId(), scope.hospitalId(), "LAB_REPORT_READY", "lab-report-ready:" + o.getId(),
                    o.getPatientId(), "moms://lab-reports/" + o.getId(), Map.of(), "LabOrder", o.getId());
        }
        if (files != null) {
            files.releaseToPatient(scope, LabAttachmentService.CATEGORY, o.getId(), o.getPatientId());
        }
        log.info("Lab results verified orderId={}", o.getId());
        return report(o, true);
    }

    @Override
    @Transactional // writes a clinical-access audit record
    public LabReport report(UUID orderId) {
        Scope scope = scopes.hospitalScope();
        LabOrder o = orders.findByIdAndTenantIdAndHospitalId(orderId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Lab order"));
        boolean released = o.getStatus() == LabOrderStatus.VERIFIED;
        // Unverified results are visible only to laboratory staff - never to clinicians or patients.
        if (!released && !scope.actor().hasAny("laboratory.result.enter", "laboratory.result.verify")) {
            throw new BusinessRuleException("REPORT_NOT_RELEASED", "This report has not been verified yet.");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "LAB_REPORT_VIEWED",
                "LabOrder", o.getId(), o.getPatientId(), released ? "released" : "pre-release (lab staff)");
        return report(o, released);
    }

    /**
     * The result-entry form: the order with the active parameters of its test (a panel such as LFT lists every
     * component). An order that arrived before its test was configured is linked here first.
     */
    @Override
    @Transactional
    public ResultForm resultForm(UUID orderId) {
        Scope scope = scopes.hospitalScope();
        LabOrder o = lock(scope, orderId);
        bindDefinition(scope, o);
        if (o.getTestDefinition() == null) {
            return new ResultForm(orderMapper.toResponse(o), List.of(), "TEST_NOT_CONFIGURED",
                    "This test has no laboratory definition. Configure it in Laboratory → Test master and add its parameters.");
        }
        List<com.tattvamedha.moms.laboratory.dto.response.LabTestParameterResponse> list = parameters
                .findByTestDefinition_IdAndStatusOrderBySortOrderAsc(o.getTestDefinition().getId(), MasterStatus.ACTIVE)
                .stream().map(parameterMapper::toResponse).toList();
        return new ResultForm(orderMapper.toResponse(o), list, list.isEmpty() ? "NO_ACTIVE_PARAMETERS" : null,
                list.isEmpty() ? "No active parameters are configured for this test. Add them in Laboratory → Parameters & ranges." : null);
    }

    // ------------------------------------------------------------------ helpers

    /** Links an order that arrived before its test was configured to the test's active definition (if any now). */
    private void bindDefinition(Scope scope, LabOrder o) {
        if (o.getTestDefinition() != null || o.getServiceId() == null) {
            return;
        }
        tests.findFirstByTenantIdAndHospitalIdAndServiceIdAndStatus(scope.tenantId(), scope.hospitalId(), o.getServiceId(), MasterStatus.ACTIVE)
                .ifPresent(d -> {
                    o.setTestDefinition(d);
                    log.info("Lab order {} linked to test definition {} (configured after the order)", o.getId(), d.getId());
                });
    }

    private LabReport report(LabOrder o, boolean released) {
        return new LabReport(orderMapper.toResponse(o),
                results.findByLabOrder_IdOrderBySortOrderAsc(o.getId()).stream().map(resultMapper::toResponse).toList(), released);
    }

    private void notifyClinic(Scope scope, LabOrder o, String status, String summary) {
        notifyClinic(scope, o, status, summary, o.getStatus().name());
    }

    /**
     * Tells the ordering doctor's clinical order how the test is progressing: the order status (IN_PROGRESS /
     * COMPLETED) and the laboratory's own step ({@code departmentStatus}, e.g. SAMPLE_COLLECTED, RECEIVED,
     * AWAITING_VERIFICATION, VERIFIED). Orders not placed by a doctor (walk-in requests) have nothing to tell.
     */
    private void notifyClinic(Scope scope, LabOrder o, String status, String summary, String departmentStatus) {
        if (o.getClinicalOrderId() == null) {
            return;
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("clinicalOrderId", o.getClinicalOrderId());
        event.put("status", status);
        event.put("resultSummary", summary);
        event.put("departmentStatus", departmentStatus);
        event.put("at", Instant.now());
        outbox.enqueue(new OutboxMessage("LAB_ORDER_" + status, "LabOrder", o.getId(), "treatment-service",
                "/api/v1/treatments/internal/order-status", scope.tenantId(), scope.hospitalId(),
                "lab-status:" + o.getId() + ":" + departmentStatus + ":" + o.getRejectionCount(), event));
    }

    static ResultFlag flag(LabTestParameter p, BigDecimal v) {
        if (p.getCriticalLow() != null && v.compareTo(p.getCriticalLow()) < 0) {
            return ResultFlag.CRITICAL_LOW;
        }
        if (p.getCriticalHigh() != null && v.compareTo(p.getCriticalHigh()) > 0) {
            return ResultFlag.CRITICAL_HIGH;
        }
        if (p.getReferenceLow() != null && v.compareTo(p.getReferenceLow()) < 0) {
            return ResultFlag.LOW;
        }
        if (p.getReferenceHigh() != null && v.compareTo(p.getReferenceHigh()) > 0) {
            return ResultFlag.HIGH;
        }
        return ResultFlag.NORMAL;
    }

    /**
     * The range printed on the report: "12 - 16", "≥ 40" or "≤ 200" (one-sided limits such as HDL or LDL), followed by
     * the reference text when both are configured. Phase 20: one-sided ranges used to print nothing, and a note
     * hid the numeric range.
     */
    static String referenceRange(LabTestParameter p) {
        String low = p.getReferenceLow() == null ? null : p.getReferenceLow().stripTrailingZeros().toPlainString();
        String high = p.getReferenceHigh() == null ? null : p.getReferenceHigh().stripTrailingZeros().toPlainString();
        String numeric = low != null && high != null ? low + " - " + high
                : low != null ? "≥ " + low
                : high != null ? "≤ " + high
                : null;
        String text = p.getReferenceText() == null || p.getReferenceText().isBlank() ? null : p.getReferenceText().strip();
        if (numeric == null) {
            return text;
        }
        String both = text == null ? numeric : numeric + " (" + text + ")";
        return both.length() > 200 ? both.substring(0, 199) + "…" : both; // reference_range is VARCHAR(200)
    }

    private LabOrder lock(Scope scope, UUID id) {
        return orders.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Lab order"));
    }

    private static void require(LabOrder o, String action, LabOrderStatus... allowed) {
        for (LabOrderStatus s : allowed) {
            if (o.getStatus() == s) {
                return;
            }
        }
        throw new InvalidStateTransitionException("Cannot " + action + " an order that is "
                + o.getStatus().name().toLowerCase().replace('_', ' ') + ".");
    }

    private static UUID actorId(CurrentActor a) {
        return a.staffId() != null ? a.staffId() : a.userId();
    }
}
