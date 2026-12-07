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
    /** Optional sections name the patient and the doctor when the sender provides them (local QA 5 Dec 2026). */
    @Test void optionalSectionsAppearOnlyWithAllTheirVariables() {
        String t = "Reminder[[ for {{patientName}}]]: appointment[[ with {{doctorName}}]] on {{appointmentDate}}.";
        assertEquals("Reminder for QA Aarav Childtest: appointment with QA Doctor One on 12 Dec 2026.",
                renderer.render(t, Map.of("patientName", "QA Aarav Childtest", "doctorName", "QA Doctor One", "appointmentDate", "12 Dec 2026"), TemplateContentType.TEXT));
        assertEquals("Reminder: appointment on 12 Dec 2026.",
                renderer.render(t, Map.of("appointmentDate", "12 Dec 2026", "doctorName", " "), TemplateContentType.TEXT));
        // Outside a section a missing variable is still an error.
        assertThrows(com.tattvamedha.moms.notification.exception.NotificationValidationException.class,
                () -> renderer.render(t, Map.of("patientName", "A"), TemplateContentType.TEXT));
    }
    @Test void rejectsMissingVariables() {
        assertThrows(NotificationValidationException.class,
                () -> renderer.render("OTP {{otp}}", Map.of(), TemplateContentType.TEXT));
    }
}
