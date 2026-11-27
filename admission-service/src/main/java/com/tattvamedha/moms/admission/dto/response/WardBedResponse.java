package com.tattvamedha.moms.admission.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.admission.entity.enums.HousekeepingStatus;

/** API representation of Ward bed. */
public record WardBedResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID wardId,
        UUID bedId,
        String bedNumber,
        String roomNumber,
        HousekeepingStatus housekeepingStatus,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID roomId,
        String roomName,
        String bedType,
        String locationPath) {
}
