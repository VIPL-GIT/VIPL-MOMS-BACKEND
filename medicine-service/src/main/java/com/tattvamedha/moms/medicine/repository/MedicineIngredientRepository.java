package com.tattvamedha.moms.medicine.repository;

import com.tattvamedha.moms.medicine.entity.MedicineIngredient;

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

/** Persistence for Medicine ingredient. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface MedicineIngredientRepository extends JpaRepository<MedicineIngredient, UUID>, JpaSpecificationExecutor<MedicineIngredient> {

    Optional<MedicineIngredient> findByIdAndTenantId(UUID id, UUID tenantId);

    /** Locks the row for permanent deletion so concurrent deletes and edits are serialized. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from MedicineIngredient e where e.id = :id and e.tenantId = :t")
    java.util.Optional<MedicineIngredient> lockForDelete(@org.springframework.data.repository.query.Param("id") java.util.UUID id, @org.springframework.data.repository.query.Param("t") java.util.UUID t);
}
