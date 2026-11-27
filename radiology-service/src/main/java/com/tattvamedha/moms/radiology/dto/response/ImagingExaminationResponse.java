package com.tattvamedha.moms.radiology.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;

/** API representation of Imaging examination. */
public record ImagingExaminationResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        UUID serviceId,
        Modality modality,
        String bodyPart,
        boolean contrastRequired,
        String preparationInstructions,
        Integer durationMinutes,
        MasterStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
