package com.tattvamedha.moms.inventory.approval;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.verification.SecondPersonChecks;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** This hospital's choice, per kind, of whether stores approvals need a second person (REQUISITION, PURCHASE_ORDER). */
@Component
public class ProcurementApprovalChecks extends SecondPersonChecks {

    public static final String REQUISITION = "REQUISITION";
    public static final String PURCHASE_ORDER = "PURCHASE_ORDER";

    public ProcurementApprovalChecks(JdbcTemplate jdbc, AuditPublisher audit) {
        super(jdbc, audit, REQUISITION, PURCHASE_ORDER);
    }
}
