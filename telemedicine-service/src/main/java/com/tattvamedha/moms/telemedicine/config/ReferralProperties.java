package com.tattvamedha.moms.telemedicine.config;

import com.tattvamedha.moms.telemedicine.entity.enums.ReferralPriority;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code moms.telemedicine.referral.*}: response targets per priority and automatic escalation. A referral still
 * waiting for a specialist when its target passes is moved to the next hub up the network (when there is one).
 */
@ConfigurationProperties(prefix = "moms.telemedicine.referral")
public record ReferralProperties(Duration emergencyTarget, Duration urgentTarget, Duration routineTarget,
                                 Boolean autoEscalate, Integer maxEscalations) {

    public ReferralProperties {
        emergencyTarget = emergencyTarget == null ? Duration.ofMinutes(30) : emergencyTarget;
        urgentTarget = urgentTarget == null ? Duration.ofHours(4) : urgentTarget;
        routineTarget = routineTarget == null ? Duration.ofHours(24) : routineTarget;
        autoEscalate = autoEscalate == null || autoEscalate;
        maxEscalations = maxEscalations == null ? 2 : Math.max(0, Math.min(5, maxEscalations));
    }

    public Duration target(ReferralPriority priority) {
        return switch (priority) {
            case EMERGENCY -> emergencyTarget;
            case URGENT -> urgentTarget;
            case ROUTINE -> routineTarget;
        };
    }
}
