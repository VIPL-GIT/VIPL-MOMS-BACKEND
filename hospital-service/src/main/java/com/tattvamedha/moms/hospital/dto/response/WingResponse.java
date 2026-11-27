package com.tattvamedha.moms.hospital.dto.response;import java.util.UUID;
public record WingResponse(UUID id,UUID floorId,String code,String name,boolean active){}