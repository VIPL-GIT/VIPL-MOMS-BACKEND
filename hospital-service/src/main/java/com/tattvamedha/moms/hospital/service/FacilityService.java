package com.tattvamedha.moms.hospital.service;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.hospital.dto.request.*;import com.tattvamedha.moms.hospital.dto.response.*;import com.tattvamedha.moms.hospital.security.CurrentActor;import java.util.*;
public interface FacilityService {
 CampusResponse addCampus(UUID hospitalId,CampusRequest r,CurrentActor a);PageResponse<CampusResponse> campuses(UUID hospitalId,FacilityFilter f,CurrentActor a);
 BuildingResponse addBuilding(UUID hospitalId,UUID campusId,BuildingRequest r,CurrentActor a);PageResponse<BuildingResponse> buildings(UUID hospitalId,UUID campusId,FacilityFilter f,CurrentActor a);
 FloorResponse addFloor(UUID hospitalId,UUID buildingId,FloorRequest r,CurrentActor a);PageResponse<FloorResponse> floors(UUID hospitalId,UUID buildingId,FacilityFilter f,CurrentActor a);
 WingResponse addWing(UUID hospitalId,UUID floorId,WingRequest r,CurrentActor a);PageResponse<WingResponse> wings(UUID hospitalId,UUID floorId,FacilityFilter f,CurrentActor a);
 RoomResponse addRoom(UUID hospitalId,UUID floorId,RoomRequest r,CurrentActor a);PageResponse<RoomResponse> rooms(UUID hospitalId,UUID floorId,FacilityFilter f,CurrentActor a);
 BedResponse addBed(UUID hospitalId,UUID roomId,BedRequest r,CurrentActor a);PageResponse<BedResponse> beds(UUID hospitalId,UUID roomId,FacilityFilter f,CurrentActor a);
 ServiceLocationResponse addLocation(UUID hospitalId,ServiceLocationRequest r,CurrentActor a);PageResponse<ServiceLocationResponse> locations(UUID hospitalId,FacilityFilter f,CurrentActor a);
 CampusResponse updateCampus(UUID hospitalId,UUID id,CampusRequest r,CurrentActor a);CampusResponse setCampusActive(UUID hospitalId,UUID id,boolean active,CurrentActor a,String reason);
 BuildingResponse updateBuilding(UUID hospitalId,UUID id,BuildingRequest r,CurrentActor a);BuildingResponse setBuildingActive(UUID hospitalId,UUID id,boolean active,CurrentActor a,String reason);
 FloorResponse updateFloor(UUID hospitalId,UUID id,FloorRequest r,CurrentActor a);FloorResponse setFloorActive(UUID hospitalId,UUID id,boolean active,CurrentActor a,String reason);
 WingResponse updateWing(UUID hospitalId,UUID id,WingRequest r,CurrentActor a);WingResponse setWingActive(UUID hospitalId,UUID id,boolean active,CurrentActor a,String reason);
 RoomResponse updateRoom(UUID hospitalId,UUID id,RoomRequest r,CurrentActor a);RoomResponse setRoomActive(UUID hospitalId,UUID id,boolean active,CurrentActor a,String reason);
 BedResponse updateBed(UUID hospitalId,UUID id,BedRequest r,CurrentActor a);BedResponse setBedActive(UUID hospitalId,UUID id,boolean active,CurrentActor a,String reason);
 ServiceLocationResponse updateLocation(UUID hospitalId,UUID id,ServiceLocationRequest r,CurrentActor a);ServiceLocationResponse setLocationActive(UUID hospitalId,UUID id,boolean active,CurrentActor a,String reason);
}
