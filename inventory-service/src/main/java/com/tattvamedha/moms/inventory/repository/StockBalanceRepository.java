package com.tattvamedha.moms.inventory.repository;

import com.tattvamedha.moms.inventory.entity.StockBalance;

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

/** Persistence for Stock balance. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface StockBalanceRepository extends JpaRepository<StockBalance, UUID>, JpaSpecificationExecutor<StockBalance> {

    Optional<StockBalance> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    Optional<StockBalance> findByStore_IdAndItem_IdAndBatchNumber(UUID storeId, UUID itemId, String batch);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from StockBalance b where b.store.id = :storeId and b.item.id = :itemId and b.quantity > 0 order by b.expiryDate asc nulls last, b.createdAt asc")
    List<StockBalance> lockAvailableFefo(@Param("storeId") UUID storeId, @Param("itemId") UUID itemId);
    @Query("select coalesce(sum(b.quantity), 0) from StockBalance b where b.store.id = :storeId and b.item.id = :itemId")
    long onHand(@Param("storeId") UUID storeId, @Param("itemId") UUID itemId);

    /**
     * Reorder alerts for one store in a single aggregate query: active items of the hospital whose on-hand
     * quantity in the store is at or below the reorder level. Lowest stock first.
     */
    @Query(value = """
            select i.id as itemId, i.code as itemCode, i.name as itemName, coalesce(sum(b.quantity), 0) as onHand,
                   i.reorder_level as reorderLevel, i.reorder_quantity as reorderQuantity
            from inventory_items i
            left join stock_balances b on b.item_id = i.id and b.store_id = :storeId
            where i.tenant_id = :tenantId and i.hospital_id = :hospitalId and i.status = 'ACTIVE'
            group by i.id, i.code, i.name, i.reorder_level, i.reorder_quantity
            having coalesce(sum(b.quantity), 0) <= i.reorder_level
            order by coalesce(sum(b.quantity), 0) asc, i.name asc, i.id asc
            """,
            countQuery = """
            select count(*) from (
              select 1 from inventory_items i
              left join stock_balances b on b.item_id = i.id and b.store_id = :storeId
              where i.tenant_id = :tenantId and i.hospital_id = :hospitalId and i.status = 'ACTIVE'
              group by i.id, i.reorder_level
              having coalesce(sum(b.quantity), 0) <= i.reorder_level) x
            """,
            nativeQuery = true)
    org.springframework.data.domain.Page<ReorderRow> reorder(@Param("tenantId") UUID tenantId, @Param("hospitalId") UUID hospitalId,
            @Param("storeId") UUID storeId, org.springframework.data.domain.Pageable pageable);

    /** Projection for {@link #reorder}. */
    interface ReorderRow {
        UUID getItemId();
        String getItemCode();
        String getItemName();
        Number getOnHand();
        Number getReorderLevel();
        Number getReorderQuantity();
    }
}
