package com.tattvamedha.moms.inventory.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.inventory.entity.enums.ItemCategory;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;

/** Item record. */
@Getter
@Setter
@Entity
@Table(name = "inventory_items")
public class InventoryItem extends HospitalScopedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false)
    private ItemCategory category;

    @Column(name = "unit_of_measure", nullable = false, length = 20)
    private String unitOfMeasure;

    @Column(name = "batch_tracked", nullable = false)
    private boolean batchTracked = true;

    @Column(name = "reorder_level", nullable = false)
    private Integer reorderLevel = 0;

    @Column(name = "reorder_quantity")
    private Integer reorderQuantity;

    @Column(name = "last_purchase_price", precision = 12, scale = 2)
    private BigDecimal lastPurchasePrice;

    @Column(name = "gst_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal gstPercent = new BigDecimal("18");

    @Column(name = "hsn_code", length = 8)
    private String hsnCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MasterStatus status = MasterStatus.ACTIVE;

    /** Picture of the item or equipment in the central file store; null when none. */
    @Column(name = "image_file_id")
    private java.util.UUID imageFileId;
}
