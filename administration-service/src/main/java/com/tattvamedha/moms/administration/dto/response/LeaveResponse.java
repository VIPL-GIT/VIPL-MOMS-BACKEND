package com.tattvamedha.moms.administration.dto.response;
import com.tattvamedha.moms.administration.entity.enums.*; import java.time.*; import java.util.UUID;
public record LeaveResponse(UUID id,LeaveType leaveType,LocalDate fromDate,LocalDate toDate,String reason,LeaveStatus status,UUID approverStaffId,String approverDisplayName,Instant decisionAt,String decisionNotes,Instant createdAt) {}
