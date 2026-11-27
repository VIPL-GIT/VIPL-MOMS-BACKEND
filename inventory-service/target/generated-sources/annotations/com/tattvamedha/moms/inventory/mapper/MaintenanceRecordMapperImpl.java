package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.request.MaintenanceRecordRequest;
import com.tattvamedha.moms.inventory.dto.response.MaintenanceRecordResponse;
import com.tattvamedha.moms.inventory.entity.Asset;
import com.tattvamedha.moms.inventory.entity.MaintenanceRecord;
import com.tattvamedha.moms.inventory.entity.enums.MaintenanceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:07+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class MaintenanceRecordMapperImpl implements MaintenanceRecordMapper {

    @Override
    public MaintenanceRecordResponse toResponse(MaintenanceRecord entity) {
        if ( entity == null ) {
            return null;
        }

        UUID assetId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        MaintenanceType maintenanceType = null;
        LocalDate performedOn = null;
        String performedBy = null;
        String findings = null;
        BigDecimal cost = null;
        LocalDate nextDueDate = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        assetId = entityAssetId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        maintenanceType = entity.getMaintenanceType();
        performedOn = entity.getPerformedOn();
        performedBy = entity.getPerformedBy();
        findings = entity.getFindings();
        cost = entity.getCost();
        nextDueDate = entity.getNextDueDate();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        MaintenanceRecordResponse maintenanceRecordResponse = new MaintenanceRecordResponse( id, tenantId, hospitalId, assetId, maintenanceType, performedOn, performedBy, findings, cost, nextDueDate, createdAt, updatedAt, version );

        return maintenanceRecordResponse;
    }

    @Override
    public MaintenanceRecord toEntity(MaintenanceRecordRequest request) {
        if ( request == null ) {
            return null;
        }

        MaintenanceRecord maintenanceRecord = new MaintenanceRecord();

        maintenanceRecord.setMaintenanceType( request.maintenanceType() );
        maintenanceRecord.setPerformedOn( request.performedOn() );
        maintenanceRecord.setPerformedBy( request.performedBy() );
        maintenanceRecord.setFindings( request.findings() );
        maintenanceRecord.setCost( request.cost() );
        maintenanceRecord.setNextDueDate( request.nextDueDate() );

        return maintenanceRecord;
    }

    @Override
    public void update(MaintenanceRecordRequest request, MaintenanceRecord entity) {
        if ( request == null ) {
            return;
        }

        entity.setMaintenanceType( request.maintenanceType() );
        entity.setPerformedOn( request.performedOn() );
        entity.setPerformedBy( request.performedBy() );
        entity.setFindings( request.findings() );
        entity.setCost( request.cost() );
        entity.setNextDueDate( request.nextDueDate() );
    }

    private UUID entityAssetId(MaintenanceRecord maintenanceRecord) {
        Asset asset = maintenanceRecord.getAsset();
        if ( asset == null ) {
            return null;
        }
        return asset.getId();
    }
}
