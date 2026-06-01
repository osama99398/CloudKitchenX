package org.dev.cloudkitchenx.notification.application;

import org.dev.cloudkitchenx.notification.domain.NotificationTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class NotificationTemplateRenderer {

    public RenderedTemplate render(NotificationTemplate template, Map<String, String> variables) {
        return new RenderedTemplate(
                renderValue(template.subjectTemplate(), variables),
                renderValue(template.bodyTemplate(), variables)
        );
    }

    private String renderValue(String template, Map<String, String> variables) {
        if (template == null || template.isBlank()) {
            return null;
        }

        String rendered = template;
        for (Map.Entry<String, String> entry : variables.entrySet()) {
            rendered = rendered.replace("{{" + entry.getKey() + "}}", entry.getValue() == null ? "n/a" : entry.getValue());
        }
        return rendered;
    }

    public record RenderedTemplate(String subject, String body) {
    }
}

