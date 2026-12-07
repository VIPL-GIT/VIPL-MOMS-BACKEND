package com.tattvamedha.moms.laboratory.verification;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.verification.ReportVerificationSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** This hospital's choice of one- or two-person verification for lab results. */
@Configuration
public class ReportVerificationConfig {

    @Bean
    public ReportVerificationSettings reportVerificationSettings(JdbcTemplate jdbc, AuditPublisher audit) {
        return new ReportVerificationSettings(jdbc, audit, "LABORATORY");
    }
}
