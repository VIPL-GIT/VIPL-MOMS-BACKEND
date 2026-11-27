package com.tattvamedha.moms.administration.dto.response;
import java.time.Instant; import java.util.UUID;
public record QualificationResponse(UUID id,String qualificationType,String degreeName,String fieldOfStudy,String institutionName,String universityName,String country,Integer completedYear,String certificateNumber,boolean verified,Instant createdAt) {}
