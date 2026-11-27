package com.tattvamedha.moms.gateway.security;

import java.util.List;

import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import com.tattvamedha.moms.gateway.config.GatewaySecurityProperties;

/**
 * Matches configured public API paths using Spring's PathPattern syntax.
 *
 * <p>This component is also used by gateway request logging so logs can show
 * whether the gateway considered a request public without logging credentials.</p>
 */
@Component
public class GatewayPublicPathMatcher {

    private final List<PathPattern> publicPatterns;

    public GatewayPublicPathMatcher(GatewaySecurityProperties properties) {
        PathPatternParser parser = new PathPatternParser();
        this.publicPatterns = properties.publicPaths().stream()
                .map(parser::parse)
                .toList();
    }

    public boolean isPublic(String requestPath) {
        if (requestPath == null || requestPath.isBlank()) {
            return false;
        }

        PathContainer path = PathContainer.parsePath(requestPath);
        return publicPatterns.stream().anyMatch(pattern -> pattern.matches(path));
    }
}
