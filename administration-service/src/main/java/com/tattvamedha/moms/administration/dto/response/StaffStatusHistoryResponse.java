package com.tattvamedha.moms.administration.dto.response;
import com.tattvamedha.moms.administration.entity.enums.StaffStatus; import java.time.Instant; import java.util.UUID;
public record StaffStatusHistoryResponse(UUID id,StaffStatus fromStatus,StaffStatus toStatus,String reason,UUID changedBy,Instant createdAt) {}
