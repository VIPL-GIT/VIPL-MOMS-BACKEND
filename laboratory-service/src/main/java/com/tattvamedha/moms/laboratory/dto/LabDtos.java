package com.tattvamedha.moms.laboratory.dto;

import com.tattvamedha.moms.laboratory.dto.response.LabOrderResponse;
import com.tattvamedha.moms.laboratory.dto.response.LabResultResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class LabDtos {

    private LabDtos() {
    }

    /** Delivered by treatment-service through the outbox. */
    public record IncomingOrder(
            @NotNull UUID clinicalOrderId, @NotBlank String orderNumber, @NotNull UUID encounterId, @NotNull UUID patientId,
            @NotBlank String patientName, String patientUhid, String patientGender, LocalDate patientDateOfBirth,
            @NotNull UUID serviceId, String serviceCode, @NotBlank String serviceName, @NotBlank String priority,
            String clinicalNotes, UUID orderingDoctorId, String orderingDoctorName, @NotNull Instant orderedAt) {
    }

    public record IncomingCancellation(@NotNull UUID clinicalOrderId, String reason) {
    }

    public record ReasonRequest(@NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    public record ResultValue(
            @NotNull(message = "Parameter is required") UUID parameterId,
            BigDecimal numericValue,
            @Size(max = 1000) String textValue,
            @Size(max = 500) String comment) {
    }

    public record EnterResultsRequest(@NotEmpty(message = "Enter at least one result") List<@Valid ResultValue> results) {
    }

    public record LabReport(LabOrderResponse order, List<LabResultResponse> results, boolean released) {
    }
}
