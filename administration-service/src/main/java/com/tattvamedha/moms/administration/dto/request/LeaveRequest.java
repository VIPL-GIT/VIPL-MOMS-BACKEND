package com.tattvamedha.moms.administration.dto.request;
import com.tattvamedha.moms.administration.entity.enums.LeaveType;
import jakarta.validation.constraints.*; import java.time.LocalDate;
public record LeaveRequest(@NotNull LeaveType leaveType,@NotNull LocalDate fromDate,@NotNull LocalDate toDate,@NotBlank @Size(max=1000) String reason) {}
