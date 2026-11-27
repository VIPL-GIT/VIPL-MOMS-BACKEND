package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.BedOccupancyResponse;
import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.BedOccupancy;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.WardBed;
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
public class BedOccupancyMapperImpl implements BedOccupancyMapper {

    @Override
    public BedOccupancyResponse toResponse(BedOccupancy entity) {
        if ( entity == null ) {
            return null;
        }

        UUID admissionId = null;
        UUID wardBedId = null;
        String bedNumber = null;
        String roomNumber = null;
        String wardName = null;
        String fromBedNumber = null;
        String fromWardName = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        Instant occupiedAt = null;
        Instant releasedAt = null;
        String transferReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;
        String movedByName = null;

        admissionId = entityAdmissionId( entity );
        wardBedId = entityWardBedId( entity );
        bedNumber = entityWardBedBedNumber( entity );
        roomNumber = entityWardBedRoomNumber( entity );
        wardName = entityWardBedWardName( entity );
        fromBedNumber = entityFromWardBedBedNumber( entity );
        fromWardName = entityFromWardBedWardName( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        occupiedAt = entity.getOccupiedAt();
        releasedAt = entity.getReleasedAt();
        transferReason = entity.getTransferReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();
        movedByName = entity.getMovedByName();

        String location = com.tattvamedha.moms.admission.dto.AdmissionDtos.location(entity.getWardBed());
        String fromLocation = com.tattvamedha.moms.admission.dto.AdmissionDtos.location(entity.getFromWardBed());

        BedOccupancyResponse bedOccupancyResponse = new BedOccupancyResponse( id, tenantId, hospitalId, admissionId, wardBedId, occupiedAt, releasedAt, transferReason, createdAt, updatedAt, version, bedNumber, roomNumber, wardName, location, fromBedNumber, fromWardName, fromLocation, movedByName );

        return bedOccupancyResponse;
    }

    private UUID entityAdmissionId(BedOccupancy bedOccupancy) {
        Admission admission = bedOccupancy.getAdmission();
        if ( admission == null ) {
            return null;
        }
        return admission.getId();
    }

    private UUID entityWardBedId(BedOccupancy bedOccupancy) {
        WardBed wardBed = bedOccupancy.getWardBed();
        if ( wardBed == null ) {
            return null;
        }
        return wardBed.getId();
    }

    private String entityWardBedBedNumber(BedOccupancy bedOccupancy) {
        WardBed wardBed = bedOccupancy.getWardBed();
        if ( wardBed == null ) {
            return null;
        }
        return wardBed.getBedNumber();
    }

    private String entityWardBedRoomNumber(BedOccupancy bedOccupancy) {
        WardBed wardBed = bedOccupancy.getWardBed();
        if ( wardBed == null ) {
            return null;
        }
        return wardBed.getRoomNumber();
    }

    private String entityWardBedWardName(BedOccupancy bedOccupancy) {
        WardBed wardBed = bedOccupancy.getWardBed();
        if ( wardBed == null ) {
            return null;
        }
        Ward ward = wardBed.getWard();
        if ( ward == null ) {
            return null;
        }
        return ward.getName();
    }

    private String entityFromWardBedBedNumber(BedOccupancy bedOccupancy) {
        WardBed fromWardBed = bedOccupancy.getFromWardBed();
        if ( fromWardBed == null ) {
            return null;
        }
        return fromWardBed.getBedNumber();
    }

    private String entityFromWardBedWardName(BedOccupancy bedOccupancy) {
        WardBed fromWardBed = bedOccupancy.getFromWardBed();
        if ( fromWardBed == null ) {
            return null;
        }
        Ward ward = fromWardBed.getWard();
        if ( ward == null ) {
            return null;
        }
        return ward.getName();
    }
}
