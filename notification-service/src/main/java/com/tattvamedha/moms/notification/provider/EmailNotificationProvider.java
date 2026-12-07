package com.tattvamedha.moms.notification.provider;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.TemplateContentType;
import com.tattvamedha.moms.notification.exception.ProviderUnavailableException;
import jakarta.mail.internet.InternetAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

@Component
public class EmailNotificationProvider implements NotificationProvider {
    private static final Logger log = LoggerFactory.getLogger(EmailNotificationProvider.class);
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final NotificationProperties properties;

    public EmailNotificationProvider(ObjectProvider<JavaMailSender> mailSenderProvider,
                                     NotificationProperties properties) {
        this.mailSenderProvider = mailSenderProvider;
        this.properties = properties;
    }

    @Override
    public NotificationChannel channel() { return NotificationChannel.EMAIL; }

    @Override
    public String providerName() { return properties.getProviders().getEmail().isEnabled() ? "smtp" : "mock-email"; }

    @Override
    public ProviderSendResult send(ProviderSendRequest request) {
        var config = properties.getProviders().getEmail();
        if (!config.isEnabled()) {
            if (!properties.isMockEnabled()) {
                throw new ProviderUnavailableException("EMAIL_PROVIDER_DISABLED", "Email provider is disabled");
            }
            String messageId = "mock-email-" + UUID.randomUUID();
            log.info("Mock EMAIL sent deliveryId={} messageId={}", request.deliveryId(), messageId);
            return new ProviderSendResult(providerName(), messageId, "MOCK_ACCEPTED");
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            throw new ProviderUnavailableException("EMAIL_SENDER_UNAVAILABLE", "spring.mail configuration did not create a JavaMailSender");
        }
        try {
            var message = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(config.getFrom(), config.getFromName()));
            helper.setTo(request.destination());
            helper.setSubject(request.subject() == null || request.subject().isBlank() ? "MOMS Notification" : request.subject());
            helper.setText(request.body(), request.contentType() == TemplateContentType.HTML);
            mailSender.send(message);
            String messageId = message.getMessageID() == null ? "smtp-" + UUID.randomUUID() : message.getMessageID();
            return new ProviderSendResult(providerName(), messageId, "ACCEPTED");
        } catch (Exception ex) {
            String reason = rootCauseMessage(ex);
            log.warn("SMTP send failed deliveryId={} host={} from={} reason={}{}",
                    request.deliveryId(), smtpHost(mailSender), config.getFrom(), reason, hint(reason), ex);
            throw new ProviderUnavailableException("EMAIL_SEND_FAILED", "Email provider rejected the notification: " + reason, ex);
        }
    }

    private static String rootCauseMessage(Throwable ex) {
        Throwable root = ex;
        StringBuilder chain = new StringBuilder();
        while (root != null) {
            if (!chain.isEmpty()) chain.append(" <- ");
            chain.append(root.getClass().getSimpleName());
            if (root.getMessage() != null) chain.append(": ").append(root.getMessage().strip());
            if (root.getCause() == root) break;
            root = root.getCause();
        }
        String text = chain.toString();
        return text.length() > 900 ? text.substring(0, 900) : text;
    }

    /** What to do about the commonest local failures; empty when there is nothing specific to say. */
    static String hint(String reason) {
        if (reason == null) return "";
        if (reason.contains("PKIX path building failed") || reason.contains("unable to find valid certification path")) {
            return " | HINT: Java does not trust the certificate this machine receives from the mail server. Antivirus or a"
                    + " network filter that scans secure mail usually causes this. On Windows keep"
                    + " moms.notification.providers.email.trust-store at auto or windows (MAIL_TRUST_STORE) so the Windows"
                    + " certificate store is trusted too, or import that product's root certificate into the JDK cacerts.";
        }
        if (reason.contains("AuthenticationFailedException") || reason.contains("535")) {
            return " | HINT: the mail server refused the user name or password. For Gmail use a 16-character App Password"
                    + " (2-step verification on), set as MAIL_PASSWORD.";
        }
        return "";
    }

    private static String smtpHost(JavaMailSender sender) {
        if (sender instanceof org.springframework.mail.javamail.JavaMailSenderImpl impl) {
            return impl.getHost() + ":" + impl.getPort();
        }
        return "unknown";
    }
}
