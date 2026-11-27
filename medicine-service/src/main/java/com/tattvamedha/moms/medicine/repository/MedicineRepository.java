package com.tattvamedha.moms.medicine.repository;

import com.tattvamedha.moms.medicine.entity.Medicine;
import com.tattvamedha.moms.medicine.entity.enums.DosageForm;
import com.tattvamedha.moms.medicine.entity.enums.MedicineStatus;
import com.tattvamedha.moms.medicine.entity.enums.ScheduleCategory;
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

/** Persistence for Medicine. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface MedicineRepository extends JpaRepository<Medicine, UUID>, JpaSpecificationExecutor<Medicine> {

    Optional<Medicine> findByIdAndTenantId(UUID id, UUID tenantId);
    boolean existsByTenantIdAndMedicineCodeIgnoreCase(UUID tenantId, String medicineCode);
    boolean existsByTenantIdAndMedicineCodeIgnoreCaseAndIdNot(UUID tenantId, String medicineCode, UUID id);

    /** Locks the row for permanent deletion so concurrent deletes and edits are serialized. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from Medicine e where e.id = :id and e.tenantId = :t")
    java.util.Optional<Medicine> lockForDelete(@org.springframework.data.repository.query.Param("id") java.util.UUID id, @org.springframework.data.repository.query.Param("t") java.util.UUID t);
}
