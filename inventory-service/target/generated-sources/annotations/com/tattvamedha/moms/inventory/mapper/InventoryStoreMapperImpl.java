package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.request.InventoryStoreRequest;
import com.tattvamedha.moms.inventory.dto.response.InventoryStoreResponse;
import com.tattvamedha.moms.inventory.entity.InventoryStore;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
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
public class InventoryStoreMapperImpl implements InventoryStoreMapper {

    @Override
    public InventoryStoreResponse toResponse(InventoryStore entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        UUID departmentId = null;
        boolean centralStore = false;
        MasterStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        departmentId = entity.getDepartmentId();
        centralStore = entity.isCentralStore();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        InventoryStoreResponse inventoryStoreResponse = new InventoryStoreResponse( id, tenantId, hospitalId, code, name, departmentId, centralStore, status, createdAt, updatedAt, version );

        return inventoryStoreResponse;
    }

    @Override
    public InventoryStore toEntity(InventoryStoreRequest request) {
        if ( request == null ) {
            return null;
        }

        InventoryStore inventoryStore = new InventoryStore();

        inventoryStore.setCode( request.code() );
        inventoryStore.setName( request.name() );
        inventoryStore.setDepartmentId( request.departmentId() );
        if ( request.centralStore() != null ) {
            inventoryStore.setCentralStore( request.centralStore() );
        }

        return inventoryStore;
    }

    @Override
    public void update(InventoryStoreRequest request, InventoryStore entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setDepartmentId( request.departmentId() );
        if ( request.centralStore() != null ) {
            entity.setCentralStore( request.centralStore() );
        }
    }
}
