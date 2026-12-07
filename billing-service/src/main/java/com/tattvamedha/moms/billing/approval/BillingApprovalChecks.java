package com.tattvamedha.moms.billing.approval;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.verification.SecondPersonChecks;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** This hospital's choice, per kind, of whether billing approvals need a second person (DISCOUNT, REFUND). */
@Component
public class BillingApprovalChecks extends SecondPersonChecks {

    public static final String DISCOUNT = "DISCOUNT";
    public static final String REFUND = "REFUND";

    public BillingApprovalChecks(JdbcTemplate jdbc, AuditPublisher audit) {
        super(jdbc, audit, DISCOUNT, REFUND);
    }
}
