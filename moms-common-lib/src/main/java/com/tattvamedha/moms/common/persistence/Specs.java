package com.tattvamedha.moms.common.persistence;

import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * Composable JPA specifications used by list/search endpoints. Every query starts from {@link #hospital} or
 * {@link #tenant}, so scope filtering can never be forgotten.
 */
public final class Specs {

    private Specs() {
    }

    public static <T> Specification<T> hospital(UUID tenantId, UUID hospitalId) {
        return (root, q, cb) -> cb.and(cb.equal(root.get("tenantId"), tenantId), cb.equal(root.get("hospitalId"), hospitalId));
    }

    public static <T> Specification<T> tenant(UUID tenantId) {
        return (root, q, cb) -> cb.equal(root.get("tenantId"), tenantId);
    }

    /** Equality on an attribute; a dotted path ("patient.id") navigates a relation. Null value = no filter. */
    public static <T> Specification<T> eq(String attribute, Object value) {
        if (value == null) {
            return null;
        }
        return (root, q, cb) -> cb.equal(path(root, attribute), value);
    }

    /** Case-insensitive "contains" across several string attributes. Wildcards in user input are escaped. */
    public static <T> Specification<T> search(String term, String... attributes) {
        if (term == null || term.isBlank()) {
            return null;
        }
        String pattern = "%" + term.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return (root, q, cb) -> {
            List<Predicate> any = new ArrayList<>();
            for (String a : attributes) {
                any.add(cb.like(cb.lower(path(root, a).as(String.class)), pattern, '\\'));
            }
            return cb.or(any.toArray(Predicate[]::new));
        };
    }

    public static <T> Specification<T> onOrAfter(String attribute, LocalDate from) {
        return from == null ? null : (root, q, cb) -> cb.greaterThanOrEqualTo(root.get(attribute), from);
    }

    public static <T> Specification<T> onOrBefore(String attribute, LocalDate to) {
        return to == null ? null : (root, q, cb) -> cb.lessThanOrEqualTo(root.get(attribute), to);
    }

    public static <T> Specification<T> instantFrom(String attribute, Instant from) {
        return from == null ? null : (root, q, cb) -> cb.greaterThanOrEqualTo(root.get(attribute), from);
    }

    public static <T> Specification<T> instantTo(String attribute, Instant to) {
        return to == null ? null : (root, q, cb) -> cb.lessThan(root.get(attribute), to);
    }

    @SafeVarargs
    public static <T> Specification<T> all(Specification<T>... parts) {
        Specification<T> result = (root, q, cb) -> cb.conjunction();
        for (Specification<T> p : parts) {
            if (p != null) {
                result = result.and(p);
            }
        }
        return result;
    }

    private static Path<Object> path(jakarta.persistence.criteria.Root<?> root, String attribute) {
        Path<Object> p = null;
        for (String part : attribute.split("\\.")) {
            p = p == null ? root.get(part) : p.get(part);
        }
        return p;
    }
}
