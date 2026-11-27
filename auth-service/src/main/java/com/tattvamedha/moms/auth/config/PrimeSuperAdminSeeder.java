package com.tattvamedha.moms.auth.config;

import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.service.PrimeSuperAdminProvisioningResult;
import com.tattvamedha.moms.auth.service.PrimeSuperAdminProvisioningService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Runs after Flyway/JPA initialization and guarantees the global prime administrator invariant. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PrimeSuperAdminSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(PrimeSuperAdminSeeder.class);

    private final PrimeSuperAdminProvisioningService provisioning;
    private final SecurityEventService events;

    public PrimeSuperAdminSeeder(
            PrimeSuperAdminProvisioningService provisioning,
            SecurityEventService events) {
        this.provisioning = provisioning;
        this.events = events;
    }

    @Override
    public void run(ApplicationArguments args) {
        PrimeSuperAdminProvisioningResult result = provisioning.ensurePrimeSuperAdmin();
        if (result.created()) {
            events.record(
                    result.userId(),
                    SecurityEventType.PRIME_SUPER_ADMIN_BOOTSTRAPPED,
                    SecurityEventSeverity.CRITICAL,
                    "Global prime super administrator bootstrapped from environment configuration",
                    null);
        } else if (result.userId() != null) {
            log.info("Prime super administrator already exists userId={} username={}",
                    result.userId(), result.username());
        }
    }
}
