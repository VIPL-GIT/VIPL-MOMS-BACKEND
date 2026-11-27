package com.tattvamedha.moms.notification.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import com.tattvamedha.moms.notification.entity.enums.TemplateContentType;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TemplateRendererTest {
    private final TemplateRenderer renderer = new TemplateRenderer();

    @Test void rendersVariables() {
        assertEquals("OTP 123456 expires in 5 minutes",
                renderer.render("OTP {{otp}} expires in {{minutes}} minutes",
                        Map.of("otp", "123456", "minutes", 5), TemplateContentType.TEXT));
    }
    @Test void escapesHtmlVariables() {
        assertEquals("<p>&lt;script&gt;</p>",
                renderer.render("<p>{{name}}</p>", Map.of("name", "<script>"), TemplateContentType.HTML));
    }
    @Test void rejectsMissingVariables() {
        assertThrows(NotificationValidationException.class,
                () -> renderer.render("OTP {{otp}}", Map.of(), TemplateContentType.TEXT));
    }
}
