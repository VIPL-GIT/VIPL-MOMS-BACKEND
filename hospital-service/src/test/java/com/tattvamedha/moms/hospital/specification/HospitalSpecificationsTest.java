package com.tattvamedha.moms.hospital.specification;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.tattvamedha.moms.hospital.entity.Hospital;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

class HospitalSpecificationsTest {

    @Test
    void optionalSpecificationsNeverReturnNull() {
        assertNotNull(HospitalSpecifications.tenant(null));
        assertNotNull(HospitalSpecifications.hospital(null));
        assertNotNull(HospitalSpecifications.status(null));
        assertNotNull(HospitalSpecifications.search(null));
        assertNotNull(HospitalSpecifications.search("   "));
    }

    @Test
    void noFilterCompositionIsSafeOnSpringDataJpa4() {
        assertDoesNotThrow(() -> {
            Specification<Hospital> specification = Specification.<Hospital>unrestricted()
                    .and(HospitalSpecifications.notDeleted())
                    .and(HospitalSpecifications.tenant(null))
                    .and(HospitalSpecifications.hospital(null))
                    .and(HospitalSpecifications.status(null))
                    .and(HospitalSpecifications.search(null));
            assertNotNull(specification);
        });
    }
}
