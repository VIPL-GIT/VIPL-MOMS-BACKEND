package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Records refused access in its own transaction, so the record survives the rollback of the refused request. */
@Component
@RequiredArgsConstructor
public class AccessRefusalAudit {

    private final AuditPublisher audit;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void refused(UUID tenantId, UUID hospitalId, String action, String entityType, UUID entityId, UUID patientId, String why) {
        audit.record(tenantId, hospitalId, AuditCategory.CLINICAL_ACCESS, action, entityType, entityId, patientId, why);
    }
}
