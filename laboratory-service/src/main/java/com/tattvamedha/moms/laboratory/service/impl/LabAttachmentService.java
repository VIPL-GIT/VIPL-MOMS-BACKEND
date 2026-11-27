package com.tattvamedha.moms.laboratory.service.impl;

import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.laboratory.entity.LabOrder;
import com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus;
import com.tattvamedha.moms.laboratory.repository.LabOrderRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Supporting files and report PDFs of a laboratory order, kept in the central file store. Files are never altered;
 * once the results are released they are part of the record (no removal) and visible to the patient.
 */
@Service
@RequiredArgsConstructor
public class LabAttachmentService {

    public static final String CATEGORY = "LAB_ATTACHMENT";

    private final LabOrderRepository orders;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final FileReferenceClient files;

    @Transactional
    public void add(UUID orderId, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        LabOrder o = lock(scope, orderId);
        if (o.getStatus() == LabOrderStatus.CANCELLED) {
            throw new InvalidStateTransitionException("Files cannot be added to a cancelled laboratory order.");
        }
        boolean released = o.getStatus() == LabOrderStatus.VERIFIED;
        if (released && !scope.actor().has("laboratory.result.verify")) {
            throw new ScopeViolationException("ATTACHMENT_AFTER_RELEASE", "Only a person who verifies results can add files to released results.");
        }
        files.attach(scope, fileId, CATEGORY, o.getId(), o.getPatientId());
        if (released) {
            files.releaseToPatient(scope, CATEGORY, o.getId(), o.getPatientId());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "LAB_ATTACHMENT_ADDED", "LabOrder", o.getId(),
                o.getPatientId(), fileId.toString());
    }

    @Transactional
    public void remove(UUID orderId, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        LabOrder o = lock(scope, orderId);
        if (o.getStatus() == LabOrderStatus.VERIFIED) {
            throw new InvalidStateTransitionException("Files of released results cannot be removed.");
        }
        files.retire(scope, fileId, o.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "LAB_ATTACHMENT_REMOVED", "LabOrder", o.getId(),
                o.getPatientId(), fileId.toString());
    }

    private LabOrder lock(Scope scope, UUID id) {
        return orders.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Lab order"));
    }
}
