package com.tattvamedha.moms.treatment.verification;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.verification.ReportVerificationSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** This hospital's choice of one- or two-person verification for procedure and ECG reports. */
@Configuration
public class ReportVerificationConfig {

    @Bean
    public ReportVerificationSettings reportVerificationSettings(JdbcTemplate jdbc, AuditPublisher audit) {
        return new ReportVerificationSettings(jdbc, audit, "PROCEDURE");
    }
}
