package com.tattvamedha.moms.consumer.repository;

import com.tattvamedha.moms.consumer.entity.Patient;
import com.tattvamedha.moms.consumer.entity.enums.BloodGroup;
import com.tattvamedha.moms.consumer.entity.enums.Gender;
import com.tattvamedha.moms.consumer.entity.enums.IdentityDocumentType;
import com.tattvamedha.moms.consumer.entity.enums.MaritalStatus;
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence for Patient. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PatientRepository extends JpaRepository<Patient, UUID>, JpaSpecificationExecutor<Patient> {

    Optional<Patient> findByIdAndTenantId(UUID id, UUID tenantId);
    Optional<Patient> findByTenantIdAndUhid(UUID tenantId, String uhid);
    Optional<Patient> findByTenantIdAndAbhaNumber(UUID tenantId, String abhaNumber);
    @Query("select p from Patient p where p.tenantId = :tenantId and p.status <> com.tattvamedha.moms.consumer.entity.enums.PatientStatus.MERGED and ((:abha is not null and p.abhaNumber = :abha) or (p.mobile = :mobile and p.dateOfBirth = :dob and lower(p.firstName) = lower(:firstName)))")
    List<Patient> findPossibleDuplicates(@Param("tenantId") UUID tenantId, @Param("abha") String abha, @Param("mobile") String mobile, @Param("dob") LocalDate dob, @Param("firstName") String firstName);
}
