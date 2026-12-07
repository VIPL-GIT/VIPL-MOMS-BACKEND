package com.tattvamedha.moms.notification.util;

import com.tattvamedha.moms.notification.entity.enums.TemplateContentType;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Fills {{variable}} placeholders; a missing variable is an error. An optional section, written [[ ... ]], is kept only
 * when every variable inside it is present, so a template can name the patient or the doctor when the sender provides
 * them and still work for senders that do not (for example "Reminder[[ for {{patientName}}]]: ...").
 */
@Component
public class TemplateRenderer {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*}}" );
    private static final Pattern OPTIONAL = Pattern.compile("\\[\\[(.*?)]]", Pattern.DOTALL);

    public String render(String template, Map<String, Object> variables, TemplateContentType contentType) {
        if (template == null) return null;
        Map<String, Object> safeVariables = variables == null ? Map.of() : variables;
        Matcher sections = OPTIONAL.matcher(template);
        StringBuffer kept = new StringBuffer();
        while (sections.find()) {
            String inner = sections.group(1);
            Matcher vars = PLACEHOLDER.matcher(inner);
            boolean complete = true;
            while (vars.find()) {
                Object v = lookup(safeVariables, vars.group(1));
                if (v == null || String.valueOf(v).isBlank()) { complete = false; break; }
            }
            sections.appendReplacement(kept, Matcher.quoteReplacement(complete ? inner : ""));
        }
        sections.appendTail(kept);
        Matcher matcher = PLACEHOLDER.matcher(kept.toString());
        StringBuffer output = new StringBuffer();
        List<String> missing = new ArrayList<>();
        while (matcher.find()) {
            String key = matcher.group(1);
            Object value = lookup(safeVariables, key);
            if (value == null) {
                missing.add(key);
                matcher.appendReplacement(output, Matcher.quoteReplacement(matcher.group()));
            } else {
                String rendered = String.valueOf(value);
                if (contentType == TemplateContentType.HTML) rendered = HtmlUtils.htmlEscape(rendered);
                matcher.appendReplacement(output, Matcher.quoteReplacement(rendered));
            }
        }
        matcher.appendTail(output);
        if (!missing.isEmpty()) {
            throw new NotificationValidationException("MISSING_TEMPLATE_VARIABLES", "Missing template variables: " + String.join(", ", missing));
        }
        return output.toString();
    }

    @SuppressWarnings("unchecked")
    private Object lookup(Map<String, Object> variables, String path) {
        Object current = variables;
        for (String part : path.split("\\.")) {
            if (!(current instanceof Map<?, ?> map)) return null;
            current = ((Map<String, Object>) map).get(part);
            if (current == null) return null;
        }
        return current;
    }
}
