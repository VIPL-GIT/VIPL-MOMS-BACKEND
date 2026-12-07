package com.tattvamedha.moms.common.entitlement;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.util.AntPathMatcher;

/**
 * Which product feature (and which kind of work) a request path belongs to.
 * Written as {@code /path/pattern/**=FEATURE:CATEGORY}; FEATURE may be {@code -} (no feature), CATEGORY is CARE (never
 * stopped by expiry), ADMIN (paused after expiry) or GATED (closed entirely without the feature, paused after expiry). The first matching rule wins; otherwise the service's default applies.
 */
public record EntitlementRule(String pattern, String feature, String category) {

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    public boolean matches(String path) {
        return MATCHER.match(pattern, path);
    }

    public static List<EntitlementRule> parse(String[] specs) {
        List<EntitlementRule> out = new ArrayList<>();
        if (specs == null) return out;
        for (String raw : specs) {
            String spec = raw == null ? "" : raw.trim();
            if (spec.isEmpty()) continue;
            int eq = spec.lastIndexOf('=');
            if (eq <= 0) throw new IllegalArgumentException("Entitlement rule needs pattern=FEATURE[:CATEGORY]: " + spec);
            String[] right = spec.substring(eq + 1).split(":");
            String feature = right[0].trim();
            String category = right.length > 1 ? right[1].trim().toUpperCase(Locale.ROOT) : null;
            out.add(new EntitlementRule(spec.substring(0, eq).trim(), "-".equals(feature) || feature.isEmpty() ? null : feature, category));
        }
        return out;
    }

    /** The rule for a path, or a rule built from the defaults. */
    public static EntitlementRule resolve(List<EntitlementRule> rules, String path, String defaultFeature, String defaultCategory) {
        for (EntitlementRule r : rules) {
            if (r.matches(path)) {
                return new EntitlementRule(r.pattern(), r.feature(), r.category() == null ? defaultCategory : r.category());
            }
        }
        return new EntitlementRule("**", defaultFeature, defaultCategory);
    }
}
