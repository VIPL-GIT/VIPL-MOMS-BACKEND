package com.tattvamedha.moms.hospital.specification;

import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.entity.enums.HospitalStatus;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * Reusable, null-safe Hospital specifications.
 *
 * <p>Spring Data JPA 4.x no longer accepts {@code null} as the right-hand side
 * of {@link Specification#and(Specification)}. Optional filters therefore
 * return {@link Specification#unrestricted()} instead of {@code null}.
 */
public final class HospitalSpecifications {

    private HospitalSpecifications() {
    }

    public static Specification<Hospital> notDeleted() {
        return (root, query, builder) -> builder.isFalse(root.get("deleted"));
    }

    public static Specification<Hospital> tenant(UUID tenantId) {
        if (tenantId == null) {
            return Specification.<Hospital>unrestricted();
        }
        return (root, query, builder) -> builder.equal(root.get("tenantId"), tenantId);
    }

    public static Specification<Hospital> hospital(UUID hospitalId) {
        if (hospitalId == null) {
            return Specification.<Hospital>unrestricted();
        }
        return (root, query, builder) -> builder.equal(root.get("id"), hospitalId);
    }

    public static Specification<Hospital> status(HospitalStatus status) {
        if (status == null) {
            return Specification.<Hospital>unrestricted();
        }
        return (root, query, builder) -> builder.equal(root.get("status"), status);
    }

    public static Specification<Hospital> search(String search) {
        if (search == null || search.isBlank()) {
            return Specification.<Hospital>unrestricted();
        }

        String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        return (root, query, builder) -> builder.or(
                builder.like(builder.lower(root.get("hospitalName")), pattern),
                builder.like(builder.lower(root.get("hospitalCode")), pattern),
                builder.like(builder.lower(root.get("legalName")), pattern)
        );
    }
}
