package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.WardBedResponse;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.WardBed;
import com.tattvamedha.moms.admission.entity.enums.HousekeepingStatus;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:03:13+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class WardBedMapperImpl implements WardBedMapper {

    @Override
    public WardBedResponse toResponse(WardBed entity) {
        if ( entity == null ) {
            return null;
        }

        UUID wardId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID bedId = null;
        String bedNumber = null;
        String roomNumber = null;
        HousekeepingStatus housekeepingStatus = null;
        boolean active = false;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;
        UUID roomId = null;
        String roomName = null;
        String bedType = null;
        String locationPath = null;

        wardId = entityWardId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        bedId = entity.getBedId();
        bedNumber = entity.getBedNumber();
        roomNumber = entity.getRoomNumber();
        housekeepingStatus = entity.getHousekeepingStatus();
        active = entity.isActive();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();
        roomId = entity.getRoomId();
        roomName = entity.getRoomName();
        bedType = entity.getBedType();
        locationPath = entity.getLocationPath();

        WardBedResponse wardBedResponse = new WardBedResponse( id, tenantId, hospitalId, wardId, bedId, bedNumber, roomNumber, housekeepingStatus, active, createdAt, updatedAt, version, roomId, roomName, bedType, locationPath );

        return wardBedResponse;
    }

    private UUID entityWardId(WardBed wardBed) {
        Ward ward = wardBed.getWard();
        if ( ward == null ) {
            return null;
        }
        return ward.getId();
    }
}
