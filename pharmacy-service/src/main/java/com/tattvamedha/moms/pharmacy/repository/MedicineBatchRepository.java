package com.tattvamedha.moms.pharmacy.repository;

import com.tattvamedha.moms.pharmacy.entity.MedicineBatch;
import com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus;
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

/** Persistence for Medicine batch. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface MedicineBatchRepository extends JpaRepository<MedicineBatch, UUID>, JpaSpecificationExecutor<MedicineBatch> {

    Optional<MedicineBatch> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from MedicineBatch b where b.store.id = :storeId and b.medicineId = :medicineId and b.status = com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus.ACTIVE and b.quantityOnHand > 0 order by b.expiryDate asc, b.receivedAt asc")
    List<MedicineBatch> lockAvailableFefo(@Param("storeId") UUID storeId, @Param("medicineId") UUID medicineId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from MedicineBatch b where b.id = :id and b.tenantId = :t and b.hospitalId = :h")
    Optional<MedicineBatch> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);
    Optional<MedicineBatch> findByStore_IdAndMedicineIdAndBatchNumber(UUID storeId, UUID medicineId, String batchNumber);
    @Query("select coalesce(sum(b.quantityOnHand), 0) from MedicineBatch b where b.store.id = :storeId and b.medicineId = :medicineId and b.status = com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus.ACTIVE and b.expiryDate >= :today")
    long usableStock(@Param("storeId") UUID storeId, @Param("medicineId") UUID medicineId, @Param("today") LocalDate today);
    @org.springframework.data.jpa.repository.Modifying
    @Query("update MedicineBatch b set b.status = com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus.EXPIRED where b.status = com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus.ACTIVE and b.expiryDate < :today")
    int markExpired(@Param("today") LocalDate today);

    /** Usable batches expiring on or before {@code until}, soonest first, within one hospital. */
    @Query("""
            select b from MedicineBatch b
            where b.tenantId = :tenantId and b.hospitalId = :hospitalId
              and b.status = com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus.ACTIVE
              and b.quantityOnHand > 0 and b.expiryDate <= :until
              and (:storeId is null or b.store.id = :storeId)
            """)
    org.springframework.data.domain.Page<MedicineBatch> expiring(@Param("tenantId") UUID tenantId, @Param("hospitalId") UUID hospitalId,
            @Param("storeId") UUID storeId, @Param("until") LocalDate until, org.springframework.data.domain.Pageable pageable);

    /**
     * Low-stock alerts in one aggregate query (no per-medicine round trips): each stock policy with its usable
     * quantity (active, unexpired batches), kept only when at or below the reorder level. Most urgent first.
     */
    @Query(value = """
            select p.store_id as storeId, s.name as storeName, p.medicine_id as medicineId, p.medicine_name as medicineName,
                   coalesce(sum(b.quantity_on_hand), 0) as usableQuantity, p.reorder_level as reorderLevel
            from stock_policies p
            join pharmacy_stores s on s.id = p.store_id
            left join medicine_batches b on b.store_id = p.store_id and b.medicine_id = p.medicine_id
                 and b.status = 'ACTIVE' and b.expiry_date >= :today
            where p.tenant_id = :tenantId and p.hospital_id = :hospitalId
              and (cast(:storeId as uuid) is null or p.store_id = cast(:storeId as uuid))
            group by p.store_id, s.name, p.medicine_id, p.medicine_name, p.reorder_level
            having coalesce(sum(b.quantity_on_hand), 0) <= p.reorder_level
            order by coalesce(sum(b.quantity_on_hand), 0) asc, p.medicine_name asc, p.medicine_id asc
            """,
            countQuery = """
            select count(*) from (
              select 1 from stock_policies p
              left join medicine_batches b on b.store_id = p.store_id and b.medicine_id = p.medicine_id
                   and b.status = 'ACTIVE' and b.expiry_date >= :today
              where p.tenant_id = :tenantId and p.hospital_id = :hospitalId
                and (cast(:storeId as uuid) is null or p.store_id = cast(:storeId as uuid))
              group by p.id, p.reorder_level
              having coalesce(sum(b.quantity_on_hand), 0) <= p.reorder_level) x
            """,
            nativeQuery = true)
    org.springframework.data.domain.Page<LowStockRow> lowStock(@Param("tenantId") UUID tenantId, @Param("hospitalId") UUID hospitalId,
            @Param("storeId") UUID storeId, @Param("today") LocalDate today, org.springframework.data.domain.Pageable pageable);

    /** Projection for {@link #lowStock}. */
    interface LowStockRow {
        UUID getStoreId();
        String getStoreName();
        UUID getMedicineId();
        String getMedicineName();
        Number getUsableQuantity();
        Number getReorderLevel();
    }
}
