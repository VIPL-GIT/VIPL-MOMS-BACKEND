package com.tattvamedha.moms.department.specification;

import com.tattvamedha.moms.department.entity.Department;
import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import com.tattvamedha.moms.department.entity.enums.DepartmentType;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

public final class DepartmentSpecifications {
    private DepartmentSpecifications() {}

    public static Specification<Department> notDeleted() {
        return (root, query, cb) -> cb.isFalse(root.get("deleted"));
    }

    public static Specification<Department> tenant(UUID tenantId) {
        if (tenantId == null) return Specification.<Department>unrestricted();
        return (root, query, cb) -> cb.equal(root.get("tenantId"), tenantId);
    }

    public static Specification<Department> hospital(UUID hospitalId) {
        if (hospitalId == null) return Specification.<Department>unrestricted();
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }

    public static Specification<Department> parent(UUID parentDepartmentId) {
        if (parentDepartmentId == null) return Specification.<Department>unrestricted();
        return (root, query, cb) -> cb.equal(root.get("parentDepartmentId"), parentDepartmentId);
    }

    public static Specification<Department> type(DepartmentType type) {
        if (type == null) return Specification.<Department>unrestricted();
        return (root, query, cb) -> cb.equal(root.get("departmentType"), type);
    }

    public static Specification<Department> status(DepartmentStatus status) {
        if (status == null) return Specification.<Department>unrestricted();
        return (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    public static Specification<Department> search(String search) {
        if (search == null || search.isBlank()) return Specification.<Department>unrestricted();
        String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("departmentName")), pattern),
                cb.like(cb.lower(root.get("departmentCode")), pattern),
                cb.like(cb.lower(root.get("shortName")), pattern),
                cb.like(cb.lower(root.get("headStaffDisplayName")), pattern)
        );
    }
}
