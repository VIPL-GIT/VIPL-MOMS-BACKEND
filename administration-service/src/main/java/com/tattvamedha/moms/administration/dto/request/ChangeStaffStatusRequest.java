package com.tattvamedha.moms.administration.dto.request;
import com.tattvamedha.moms.administration.entity.enums.StaffStatus;
import jakarta.validation.constraints.*;
public record ChangeStaffStatusRequest(@NotNull StaffStatus status,@NotBlank @Size(max=500) String reason) {}
