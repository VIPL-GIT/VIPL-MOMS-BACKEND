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


/** Goods receipt record. */
@Getter
@Setter
@Entity
@Table(name = "goods_receipts")
public class GoodsReceipt extends HospitalScopedEntity {

    @Column(name = "grn_number", nullable = false, updatable = false, length = 30)
    private String grnNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "supplier_invoice_number", nullable = false, length = 60)
    private String supplierInvoiceNumber;

    @Column(name = "supplier_invoice_date", nullable = false)
    private LocalDate supplierInvoiceDate;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "received_by", nullable = false)
    private UUID receivedBy;

    @Column(name = "remarks", length = 500)
    private String remarks;
}
