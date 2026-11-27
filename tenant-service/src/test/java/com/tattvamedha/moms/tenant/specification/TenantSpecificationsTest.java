package com.tattvamedha.moms.tenant.specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import com.tattvamedha.moms.tenant.entity.Tenant;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

class TenantSpecificationsTest {

    @Test
    void optionalFiltersNeverReturnNull() {
        assertThat(TenantSpecifications.status(null)).isNotNull();
        assertThat(TenantSpecifications.search(null)).isNotNull();
        assertThat(TenantSpecifications.search("   ")).isNotNull();
    }

    @Test
    void noFilterCompositionIsSafeWithSpringDataJpa4() {
        assertDoesNotThrow(() -> {
            Specification<Tenant> specification = Specification.allOf(
                    TenantSpecifications.notDeleted(),
                    TenantSpecifications.status(null),
                    TenantSpecifications.search(null));
            assertThat(specification).isNotNull();
        });
    }

    @Test
    void suppliedFiltersAlsoProduceSpecifications() {
        assertThat(TenantSpecifications.status(TenantStatus.ACTIVE)).isNotNull();
        assertThat(TenantSpecifications.search("hospital")).isNotNull();
    }
}
