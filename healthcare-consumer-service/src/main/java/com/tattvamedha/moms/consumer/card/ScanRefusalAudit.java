package com.tattvamedha.moms.consumer.card;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records a refused patient scan in its own transaction. The scan itself fails with an error and rolls back, so a
 * record written in the same transaction would be lost with it.
 */
@Component
public class ScanRefusalAudit {

    private final AuditPublisher audit;

    public ScanRefusalAudit(AuditPublisher audit) {
        this.audit = audit;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void refused(UUID tenantId, UUID hospitalId, String why) {
        audit.record(tenantId, hospitalId, AuditCategory.CLINICAL_ACCESS, "PATIENT_SCAN_REFUSED", "Patient", null, null, why);
    }
}
