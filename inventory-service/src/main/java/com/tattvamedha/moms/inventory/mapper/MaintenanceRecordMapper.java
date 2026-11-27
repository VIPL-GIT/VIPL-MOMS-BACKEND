package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.MaintenanceRecordResponse;
import com.tattvamedha.moms.inventory.dto.request.MaintenanceRecordRequest;
import com.tattvamedha.moms.inventory.entity.MaintenanceRecord;
import org.mapstruct.*;

/** MapStruct mapper for Maintenance record. */
@Mapper(config = PlatformMapperConfig.class)
public interface MaintenanceRecordMapper {

    @Mapping(target = "assetId", source = "asset.id")
    MaintenanceRecordResponse toResponse(MaintenanceRecord entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "maintenanceType", source = "maintenanceType")
    @Mapping(target = "performedOn", source = "performedOn")
    @Mapping(target = "performedBy", source = "performedBy")
    @Mapping(target = "findings", source = "findings")
    @Mapping(target = "cost", source = "cost")
    @Mapping(target = "nextDueDate", source = "nextDueDate")
    MaintenanceRecord toEntity(MaintenanceRecordRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "maintenanceType", source = "maintenanceType")
    @Mapping(target = "performedOn", source = "performedOn")
    @Mapping(target = "performedBy", source = "performedBy")
    @Mapping(target = "findings", source = "findings")
    @Mapping(target = "cost", source = "cost")
    @Mapping(target = "nextDueDate", source = "nextDueDate")
    void update(MaintenanceRecordRequest request, @MappingTarget MaintenanceRecord entity);
}
