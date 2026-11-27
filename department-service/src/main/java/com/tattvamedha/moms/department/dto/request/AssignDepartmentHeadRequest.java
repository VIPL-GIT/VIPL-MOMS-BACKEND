package com.tattvamedha.moms.department.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record AssignDepartmentHeadRequest(
        @NotNull UUID staffId,
        @NotBlank @Size(max = 180) String staffDisplayName,
        LocalDate startedOn,
        @Size(max = 500) String notes
) {}
