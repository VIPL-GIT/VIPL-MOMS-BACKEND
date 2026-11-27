package com.tattvamedha.moms.administration.dto.request;
import com.tattvamedha.moms.administration.entity.enums.LeaveStatus;
import jakarta.validation.constraints.*; import java.util.UUID;
public record LeaveDecisionRequest(@NotNull LeaveStatus status,UUID approverStaffId,@Size(max=220) String approverDisplayName,@Size(max=500) String notes) {}
