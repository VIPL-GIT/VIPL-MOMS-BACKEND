package com.tattvamedha.moms.tenant.specification;

import com.tattvamedha.moms.tenant.entity.Tenant;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/**
 * Reusable query specifications for the tenant aggregate.
 *
 * <p>Optional filters must never return {@code null}. Spring Data JPA 4.x
 * rejects {@code specification.and(null)} with
 * {@code IllegalArgumentException: Other specification must not be null}.
 * {@link Specification#unrestricted()} is therefore used as the neutral
 * specification whenever an optional filter is absent.</p>
 */
public final class TenantSpecifications {

    private TenantSpecifications() {
    }

    /**
     * Excludes soft-deleted/archived tenant records.
     */
    public static Specification<Tenant> notDeleted() {
        return (root, query, builder) -> builder.isFalse(root.get("deleted"));
    }

    /**
     * Filters by status when provided; otherwise leaves the query unrestricted.
     */
    public static Specification<Tenant> status(TenantStatus status) {
        if (status == null) {
            return Specification.unrestricted();
        }
        return (root, query, builder) -> builder.equal(root.get("status"), status);
    }

    /**
     * Case-insensitive tenant search across name, code and legal name.
     */
    public static Specification<Tenant> search(String search) {
        if (search == null || search.isBlank()) {
            return Specification.unrestricted();
        }

        String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        return (root, query, builder) -> builder.or(
                builder.like(builder.lower(root.get("tenantName")), pattern),
                builder.like(builder.lower(root.get("tenantCode")), pattern),
                builder.like(builder.lower(root.get("legalName")), pattern));
    }
}
