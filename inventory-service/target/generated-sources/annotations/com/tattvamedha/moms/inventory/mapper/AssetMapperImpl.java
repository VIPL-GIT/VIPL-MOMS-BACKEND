package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.request.AssetRequest;
import com.tattvamedha.moms.inventory.dto.response.AssetResponse;
import com.tattvamedha.moms.inventory.entity.Asset;
import com.tattvamedha.moms.inventory.entity.enums.AssetStatus;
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
public class AssetMapperImpl implements AssetMapper {

    @Override
    public AssetResponse toResponse(Asset entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String assetTag = null;
        String name = null;
        String category = null;
        String manufacturer = null;
        String model = null;
        String serialNumber = null;
        UUID departmentId = null;
        String location = null;
        LocalDate purchaseDate = null;
        BigDecimal purchaseCost = null;
        LocalDate warrantyUntil = null;
        String amcVendor = null;
        LocalDate amcUntil = null;
        LocalDate nextMaintenanceDate = null;
        LocalDate calibrationDueDate = null;
        AssetStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        assetTag = entity.getAssetTag();
        name = entity.getName();
        category = entity.getCategory();
        manufacturer = entity.getManufacturer();
        model = entity.getModel();
        serialNumber = entity.getSerialNumber();
        departmentId = entity.getDepartmentId();
        location = entity.getLocation();
        purchaseDate = entity.getPurchaseDate();
        purchaseCost = entity.getPurchaseCost();
        warrantyUntil = entity.getWarrantyUntil();
        amcVendor = entity.getAmcVendor();
        amcUntil = entity.getAmcUntil();
        nextMaintenanceDate = entity.getNextMaintenanceDate();
        calibrationDueDate = entity.getCalibrationDueDate();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        AssetResponse assetResponse = new AssetResponse( id, tenantId, hospitalId, assetTag, name, category, manufacturer, model, serialNumber, departmentId, location, purchaseDate, purchaseCost, warrantyUntil, amcVendor, amcUntil, nextMaintenanceDate, calibrationDueDate, status, createdAt, updatedAt, version );

        return assetResponse;
    }

    @Override
    public Asset toEntity(AssetRequest request) {
        if ( request == null ) {
            return null;
        }

        Asset asset = new Asset();

        asset.setAssetTag( request.assetTag() );
        asset.setName( request.name() );
        asset.setCategory( request.category() );
        asset.setManufacturer( request.manufacturer() );
        asset.setModel( request.model() );
        asset.setSerialNumber( request.serialNumber() );
        asset.setDepartmentId( request.departmentId() );
        asset.setLocation( request.location() );
        asset.setPurchaseDate( request.purchaseDate() );
        asset.setPurchaseCost( request.purchaseCost() );
        asset.setWarrantyUntil( request.warrantyUntil() );
        asset.setAmcVendor( request.amcVendor() );
        asset.setAmcUntil( request.amcUntil() );
        asset.setNextMaintenanceDate( request.nextMaintenanceDate() );
        asset.setCalibrationDueDate( request.calibrationDueDate() );

        return asset;
    }

    @Override
    public void update(AssetRequest request, Asset entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setCategory( request.category() );
        entity.setManufacturer( request.manufacturer() );
        entity.setModel( request.model() );
        entity.setSerialNumber( request.serialNumber() );
        entity.setDepartmentId( request.departmentId() );
        entity.setLocation( request.location() );
        entity.setPurchaseDate( request.purchaseDate() );
        entity.setPurchaseCost( request.purchaseCost() );
        entity.setWarrantyUntil( request.warrantyUntil() );
        entity.setAmcVendor( request.amcVendor() );
        entity.setAmcUntil( request.amcUntil() );
        entity.setNextMaintenanceDate( request.nextMaintenanceDate() );
        entity.setCalibrationDueDate( request.calibrationDueDate() );
    }
}
