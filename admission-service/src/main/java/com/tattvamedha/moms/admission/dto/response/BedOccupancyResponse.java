package com.tattvamedha.moms.admission.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Bed occupancy. */
public record BedOccupancyResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID admissionId,
        UUID wardBedId,
        Instant occupiedAt,
        Instant releasedAt,
        String transferReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        String bedNumber,
        String roomNumber,
        String wardName,
        String location,
        String fromBedNumber,
        String fromWardName,
        String fromLocation,
        String movedByName) {
}
