package com.tattvamedha.moms.hospital.dto.response;import java.util.UUID;
public record FloorResponse(UUID id,UUID buildingId,String code,String name,Integer floorNumber,boolean active){}