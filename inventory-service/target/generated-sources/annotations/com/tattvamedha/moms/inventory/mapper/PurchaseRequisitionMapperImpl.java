package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.PurchaseRequisitionResponse;
import com.tattvamedha.moms.inventory.entity.InventoryStore;
import com.tattvamedha.moms.inventory.entity.PurchaseRequisition;
import com.tattvamedha.moms.inventory.entity.enums.RequisitionStatus;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:07+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PurchaseRequisitionMapperImpl implements PurchaseRequisitionMapper {

    @Override
    public PurchaseRequisitionResponse toResponse(PurchaseRequisition entity) {
        if ( entity == null ) {
            return null;
        }

        UUID storeId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String requisitionNumber = null;
        UUID requestedBy = null;
        String justification = null;
        RequisitionStatus status = null;
        UUID approvedBy = null;
        Instant decidedAt = null;
        String decisionRemarks = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        storeId = entityStoreId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        requisitionNumber = entity.getRequisitionNumber();
        requestedBy = entity.getRequestedBy();
        justification = entity.getJustification();
        status = entity.getStatus();
        approvedBy = entity.getApprovedBy();
        decidedAt = entity.getDecidedAt();
        decisionRemarks = entity.getDecisionRemarks();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PurchaseRequisitionResponse purchaseRequisitionResponse = new PurchaseRequisitionResponse( id, tenantId, hospitalId, requisitionNumber, storeId, requestedBy, justification, status, approvedBy, decidedAt, decisionRemarks, createdAt, updatedAt, version );

        return purchaseRequisitionResponse;
    }

    private UUID entityStoreId(PurchaseRequisition purchaseRequisition) {
        InventoryStore store = purchaseRequisition.getStore();
        if ( store == null ) {
            return null;
        }
        return store.getId();
    }
}
