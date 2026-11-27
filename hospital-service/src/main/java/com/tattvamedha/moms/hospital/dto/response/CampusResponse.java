package com.tattvamedha.moms.hospital.dto.response;import java.util.UUID;
public record CampusResponse(UUID id,String code,String name,String description,boolean mainCampus,boolean active){}