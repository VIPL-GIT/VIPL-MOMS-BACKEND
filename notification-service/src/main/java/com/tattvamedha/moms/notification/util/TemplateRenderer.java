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

@Component
public class TemplateRenderer {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*}}" );

    public String render(String template, Map<String, Object> variables, TemplateContentType contentType) {
        if (template == null) return null;
        Map<String, Object> safeVariables = variables == null ? Map.of() : variables;
        Matcher matcher = PLACEHOLDER.matcher(template);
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
