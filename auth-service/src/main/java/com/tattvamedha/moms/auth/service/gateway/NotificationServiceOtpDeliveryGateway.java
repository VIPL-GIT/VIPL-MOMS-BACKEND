package com.tattvamedha.moms.auth.service.gateway;

import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import com.tattvamedha.moms.auth.exception.OtpDeliveryException;
import com.tattvamedha.moms.auth.integration.notification.InternalServiceTokenService;
import com.tattvamedha.moms.auth.integration.notification.dto.CreateNotificationRequest;
import com.tattvamedha.moms.auth.integration.notification.dto.NotificationRecipientRequest;
import com.tattvamedha.moms.auth.integration.notification.dto.NotificationResponse;
import com.tattvamedha.moms.auth.service.gateway.command.OtpDeliveryCommand;
import com.tattvamedha.moms.auth.util.MaskingUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Production OTP adapter that calls the MOMS Notification Service. */
@Component
@ConditionalOnProperty(
        prefix = "moms.services.notification",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class NotificationServiceOtpDeliveryGateway implements OtpDeliveryGateway {
    private static final Logger log = LoggerFactory.getLogger(NotificationServiceOtpDeliveryGateway.class);

    private final RestClient client;
    private final InternalServiceTokenService tokenService;

    public NotificationServiceOtpDeliveryGateway(
            RestClient.Builder builder,
            InternalServiceTokenService tokenService,
            @Value("${moms.services.notification.base-url:http://localhost:8098}") String baseUrl) {
        this.client = builder.baseUrl(baseUrl).build();
        this.tokenService = tokenService;
    }

    @Override
    public void send(OtpDeliveryCommand command) {
        validate(command);
        String locale = command.locale() == null || command.locale().isBlank() ? "en-IN" : command.locale();
        long expiryMinutes = Math.max(1, (command.validitySeconds() + 59) / 60);

        Map<String, Object> templateVariables = new HashMap<>();
        templateVariables.put("otp", command.otp());
        templateVariables.put("expiresInMinutes", expiryMinutes);
        templateVariables.put("validitySeconds", command.validitySeconds());

        String firstName = firstName(command.recipientName());
        if (firstName != null) {
            templateVariables.put("firstName", firstName);
        }

        NotificationRecipientRequest recipient = new NotificationRecipientRequest(
                command.userId(),
                command.channel().name(),
                command.destination(),
                locale,
                Map.of(),
                Map.of("challengeId", command.challengeId().toString()));

        CreateNotificationRequest request = new CreateNotificationRequest(
                "auth-otp-" + command.challengeId(),
                command.tenantId(),
                command.hospitalId(),
                command.challengeId().toString(),
                notificationType(command.purpose()),
                "HIGH",
                templateCode(command.purpose()),
                locale,
                null,
                templateVariables,
                Map.of(
                        "sourceService", "auth-service",
                        "otpPurpose", command.purpose().name(),
                        "challengeId", command.challengeId().toString()),
                true,
                List.of(recipient));

        try {
            NotificationResponse response = client.post()
                    .uri("/api/notifications/v1/notifications")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenService.notificationSendToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(NotificationResponse.class);
            if (response == null || response.id() == null) {
                throw new OtpDeliveryException("Notification Service returned an empty response");
            }
            log.info("OTP notification accepted challengeId={} notificationId={} purpose={} channel={} destination={}",
                    command.challengeId(), response.id(), command.purpose(), command.channel(),
                    MaskingUtils.mask(command.destination()));
        } catch (RestClientException exception) {
            log.error("OTP delivery failed challengeId={} purpose={} channel={} destination={} reason={}",
                    command.challengeId(), command.purpose(), command.channel(),
                    MaskingUtils.mask(command.destination()), exception.getMessage());
            throw new OtpDeliveryException("Notification Service could not accept the OTP delivery request");
        }
    }

    private void validate(OtpDeliveryCommand command) {
        if (command == null || command.challengeId() == null || command.purpose() == null
                || command.channel() == null || command.destination() == null
                || command.destination().isBlank() || command.otp() == null
                || command.otp().isBlank() || command.validitySeconds() <= 0) {
            throw new OtpDeliveryException("OTP delivery request is incomplete");
        }
        if ((command.purpose() == OtpPurpose.FIRST_LOGIN_SETUP
                || command.purpose() == OtpPurpose.STAFF_ACTIVATION)
                && command.channel().name().equals("EMAIL")
                && (command.recipientName() == null || command.recipientName().isBlank())) {
            throw new OtpDeliveryException(
                    "Recipient name is required for the first-login email OTP template");
        }
    }

    private String firstName(String recipientName) {
        if (recipientName == null || recipientName.isBlank()) {
            return null;
        }
        String normalized = recipientName.trim().replaceAll("\\s+", " ");
        int firstSpace = normalized.indexOf(' ');
        return firstSpace < 0 ? normalized : normalized.substring(0, firstSpace);
    }

    private String notificationType(OtpPurpose purpose) {
        return switch (purpose) {
            case HEALTHCARE_CONSUMER_REGISTRATION -> "REGISTRATION_OTP";
            case LOGIN -> "LOGIN_OTP";
            case FIRST_LOGIN_SETUP, STAFF_ACTIVATION -> "FIRST_LOGIN_OTP";
            case PASSWORD_RESET -> "PASSWORD_RESET_OTP";
            case EMAIL_VERIFICATION, MOBILE_VERIFICATION -> "CONTACT_VERIFICATION_OTP";
            case CONTACT_CHANGE_OLD -> "CONTACT_CHANGE_OLD_OTP";
            case CONTACT_CHANGE_NEW -> "CONTACT_CHANGE_NEW_OTP";
        };
    }

    private String templateCode(OtpPurpose purpose) {
        return switch (purpose) {
            case HEALTHCARE_CONSUMER_REGISTRATION -> "AUTH_REGISTRATION_OTP";
            case LOGIN -> "AUTH_LOGIN_OTP";
            case FIRST_LOGIN_SETUP, STAFF_ACTIVATION -> "AUTH_FIRST_LOGIN_OTP";
            case PASSWORD_RESET -> "AUTH_PASSWORD_RESET_OTP";
            case EMAIL_VERIFICATION, MOBILE_VERIFICATION -> "AUTH_CONTACT_VERIFICATION_OTP";
            case CONTACT_CHANGE_OLD -> "AUTH_CONTACT_CHANGE_OLD_OTP";
            case CONTACT_CHANGE_NEW -> "AUTH_CONTACT_CHANGE_NEW_OTP";
        };
    }
}
