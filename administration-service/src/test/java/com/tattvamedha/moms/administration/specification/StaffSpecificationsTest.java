package com.tattvamedha.moms.administration.specification;
import com.tattvamedha.moms.administration.entity.Staff;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;
import static org.assertj.core.api.Assertions.assertThat;
class StaffSpecificationsTest {
 @Test void optionalSpecificationsRemainNonNull(){
  Specification<Staff> spec=Specification.<Staff>unrestricted().and(StaffSpecifications.tenant(null)).and(StaffSpecifications.hospital(null)).and(StaffSpecifications.department(null)).and(StaffSpecifications.type(null)).and(StaffSpecifications.status(null)).and(StaffSpecifications.employmentType(null)).and(StaffSpecifications.search(null));
  assertThat(spec).isNotNull();
 }
}
