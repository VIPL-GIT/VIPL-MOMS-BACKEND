package com.tattvamedha.moms.auth.service.gateway;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.exception.SecurityConfigurationException;
import com.tattvamedha.moms.auth.service.gateway.command.OtpDeliveryCommand;
import com.tattvamedha.moms.auth.util.MaskingUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Local fallback used only when Notification Service integration is explicitly disabled. */
@Component
@ConditionalOnProperty(
        prefix = "moms.services.notification",
        name = "enabled",
        havingValue = "false")
public class LoggingOtpDeliveryGateway implements OtpDeliveryGateway {
    private static final Logger log = LoggerFactory.getLogger(LoggingOtpDeliveryGateway.class);
    private final AuthSecurityProperties properties;

    public LoggingOtpDeliveryGateway(AuthSecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public void send(OtpDeliveryCommand command) {
        if (properties.isOtpDevLogCode()) {
            log.warn("DEVELOPMENT OTP challengeId={} purpose={} channel={} destination={} otp={} validitySeconds={}",
                    command.challengeId(), command.purpose(), command.channel(),
                    MaskingUtils.mask(command.destination()), command.otp(), command.validitySeconds());
            return;
        }
        throw new SecurityConfigurationException(
                "Notification Service integration is disabled and development OTP logging is not enabled");
    }
}
