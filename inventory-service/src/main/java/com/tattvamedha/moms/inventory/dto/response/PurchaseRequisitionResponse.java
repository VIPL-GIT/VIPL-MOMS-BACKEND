package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.RequisitionStatus;

/** API representation of Purchase requisition. */
public record PurchaseRequisitionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String requisitionNumber,
        UUID storeId,
        UUID requestedBy,
        String justification,
        RequisitionStatus status,
        UUID approvedBy,
        Instant decidedAt,
        String decisionRemarks,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
