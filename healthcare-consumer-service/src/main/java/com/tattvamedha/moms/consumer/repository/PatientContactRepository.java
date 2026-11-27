package com.tattvamedha.moms.consumer.repository;

import com.tattvamedha.moms.consumer.entity.PatientContact;
import com.tattvamedha.moms.consumer.entity.enums.ContactType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;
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

/** Persistence for Patient contact. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PatientContactRepository extends JpaRepository<PatientContact, UUID>, JpaSpecificationExecutor<PatientContact> {

    Optional<PatientContact> findByIdAndTenantId(UUID id, UUID tenantId);
    List<PatientContact> findByTenantIdAndPatient_IdAndActiveTrueOrderByPrimaryContactDescCreatedAtAsc(UUID tenantId, UUID patientId);
}
