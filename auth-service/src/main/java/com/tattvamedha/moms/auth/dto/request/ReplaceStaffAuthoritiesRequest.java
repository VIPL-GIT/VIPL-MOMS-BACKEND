package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Full replacement of Administration-managed staff authorities. Empty is allowed to remove all module access. */
public record ReplaceStaffAuthoritiesRequest(
        @NotNull List<@NotBlank @Size(max = 160) String> authorities
) {}
