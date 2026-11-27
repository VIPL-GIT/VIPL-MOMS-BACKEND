package com.tattvamedha.moms.hospital.mapper;
import com.tattvamedha.moms.hospital.dto.response.*;import com.tattvamedha.moms.hospital.entity.*;import org.springframework.stereotype.Component;
@Component
public class HospitalMapper {
 public HospitalResponse hospital(Hospital e){return new HospitalResponse(e.getId(),e.getTenantId(),e.getHospitalCode(),e.getHospitalName(),e.getLegalName(),e.getHospitalType(),e.getRegistrationNumber(),e.getTaxNumber(),e.getEmail(),e.getMobile(),e.getWebsite(),e.getTimezone(),e.getStatus(),e.getOpenedOn(),e.getActivatedAt(),e.getSuspendedAt(),e.getCreatedAt(),e.getUpdatedAt(),e.getLogoFileId());}
 public HospitalAddressResponse address(HospitalAddress e){return new HospitalAddressResponse(e.getId(),e.getAddressLine1(),e.getAddressLine2(),e.getCity(),e.getDistrict(),e.getState(),e.getCountry(),e.getPostalCode(),e.getLatitude(),e.getLongitude(),e.isPrimaryAddress(),e.isActive());}
 public HospitalContactResponse contact(HospitalContact e){return new HospitalContactResponse(e.getId(),e.getContactType(),e.getContactName(),e.getDesignation(),e.getEmail(),e.getMobile(),e.getAlternateMobile(),e.isPrimaryContact(),e.isActive());}
 public HospitalLicenseResponse license(HospitalLicense e){return new HospitalLicenseResponse(e.getId(),e.getLicenseType(),e.getLicenseNumber(),e.getIssuingAuthority(),e.getIssuedOn(),e.getValidUntil(),e.getDocumentUrl(),e.isVerified(),e.isActive());}
 public HospitalAccreditationResponse accreditation(HospitalAccreditation e){return new HospitalAccreditationResponse(e.getId(),e.getAccreditationBody(),e.getCertificateNumber(),e.getValidFrom(),e.getValidUntil(),e.getDocumentUrl(),e.isActive());}
 public OperatingHourResponse hour(HospitalOperatingHour e){return new OperatingHourResponse(e.getId(),e.getDayOfWeek(),e.getOpensAt(),e.getClosesAt(),e.isOpen24Hours(),e.isClosed());}
 public CampusResponse campus(Campus e){return new CampusResponse(e.getId(),e.getCampusCode(),e.getCampusName(),e.getDescription(),e.isMainCampus(),e.isActive());}
 public BuildingResponse building(Building e){return new BuildingResponse(e.getId(),e.getCampus().getId(),e.getBuildingCode(),e.getBuildingName(),e.getNumberOfFloors(),e.getDescription(),e.isActive());}
 public FloorResponse floor(Floor e){return new FloorResponse(e.getId(),e.getBuilding().getId(),e.getFloorCode(),e.getFloorName(),e.getFloorNumber(),e.isActive());}
 public WingResponse wing(Wing e){return new WingResponse(e.getId(),e.getFloor().getId(),e.getWingCode(),e.getWingName(),e.isActive());}
 public RoomResponse room(Room e){return new RoomResponse(e.getId(),e.getFloor().getId(),e.getWing()==null?null:e.getWing().getId(),e.getDepartmentId(),e.getRoomNumber(),e.getRoomName(),e.getRoomType(),e.getStatus(),e.getMaximumOccupancy(),e.isActive());}
 public BedResponse bed(Bed e){return new BedResponse(e.getId(),e.getRoom().getId(),e.getBedNumber(),e.getBedType(),e.getStatus(),e.getChargeCategory(),e.isActive());}
 public ServiceLocationResponse location(ServiceLocation e){return new ServiceLocationResponse(e.getId(),e.getRoom()==null?null:e.getRoom().getId(),e.getDepartmentId(),e.getLocationCode(),e.getLocationName(),e.getLocationType(),e.getDescription(),e.isActive());}
}
