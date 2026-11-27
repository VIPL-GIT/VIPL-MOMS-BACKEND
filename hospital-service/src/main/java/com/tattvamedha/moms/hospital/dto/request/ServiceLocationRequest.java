package com.tattvamedha.moms.hospital.dto.request;
import com.tattvamedha.moms.hospital.entity.enums.ServiceLocationType;import jakarta.validation.constraints.*;import java.util.UUID;
public record ServiceLocationRequest(UUID roomId,UUID departmentId,@NotBlank @Size(max=60)String code,
 @NotBlank @Size(max=150)String name,@NotNull ServiceLocationType type,@Size(max=500)String description){}