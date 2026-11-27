package com.tattvamedha.moms.department.specification;

import com.tattvamedha.moms.department.entity.Department;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;

class DepartmentSpecificationsTest {
    @Test
    void optionalFiltersRemainNonNullForSpringDataJpa4() {
        Specification<Department> specification = Specification.<Department>unrestricted()
                .and(DepartmentSpecifications.notDeleted())
                .and(DepartmentSpecifications.tenant(null))
                .and(DepartmentSpecifications.hospital(null))
                .and(DepartmentSpecifications.parent(null))
                .and(DepartmentSpecifications.type(null))
                .and(DepartmentSpecifications.status(null))
                .and(DepartmentSpecifications.search(null));

        assertThat(specification).isNotNull();
    }
}
