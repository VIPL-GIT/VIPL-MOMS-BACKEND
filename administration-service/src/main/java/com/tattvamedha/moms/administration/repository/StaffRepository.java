package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.Staff;
import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
public interface StaffRepository extends JpaRepository<Staff,UUID>, JpaSpecificationExecutor<Staff> {
    Optional<Staff> findByIdAndDeletedFalse(UUID id);
    Optional<Staff> findByPersonIdAndDeletedFalse(UUID personId);
    boolean existsByTenantIdAndEmployeeCodeIgnoreCaseAndDeletedFalse(UUID tenantId,String employeeCode);
    boolean existsByTenantIdAndEmployeeCodeIgnoreCaseAndIdNotAndDeletedFalse(UUID tenantId,String employeeCode,UUID id);
}
