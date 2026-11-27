package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.InvoiceLineResponse;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.InvoiceLine;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:38:30+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class InvoiceLineMapperImpl implements InvoiceLineMapper {

    @Override
    public InvoiceLineResponse toResponse(InvoiceLine entity) {
        if ( entity == null ) {
            return null;
        }

        UUID invoiceId = null;
        UUID chargeId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String description = null;
        String chargeCategory = null;
        String hsnSacCode = null;
        BigDecimal quantity = null;
        BigDecimal unitPrice = null;
        BigDecimal taxPercent = null;
        BigDecimal grossAmount = null;
        BigDecimal taxAmount = null;
        BigDecimal netAmount = null;
        boolean active = false;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        invoiceId = entityInvoiceId( entity );
        chargeId = entityChargeId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        description = entity.getDescription();
        chargeCategory = entity.getChargeCategory();
        hsnSacCode = entity.getHsnSacCode();
        quantity = entity.getQuantity();
        unitPrice = entity.getUnitPrice();
        taxPercent = entity.getTaxPercent();
        grossAmount = entity.getGrossAmount();
        taxAmount = entity.getTaxAmount();
        netAmount = entity.getNetAmount();
        active = entity.isActive();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        InvoiceLineResponse invoiceLineResponse = new InvoiceLineResponse( id, tenantId, hospitalId, invoiceId, chargeId, description, chargeCategory, hsnSacCode, quantity, unitPrice, taxPercent, grossAmount, taxAmount, netAmount, active, createdAt, updatedAt, version );

        return invoiceLineResponse;
    }

    private UUID entityInvoiceId(InvoiceLine invoiceLine) {
        Invoice invoice = invoiceLine.getInvoice();
        if ( invoice == null ) {
            return null;
        }
        return invoice.getId();
    }

    private UUID entityChargeId(InvoiceLine invoiceLine) {
        Charge charge = invoiceLine.getCharge();
        if ( charge == null ) {
            return null;
        }
        return charge.getId();
    }
}
