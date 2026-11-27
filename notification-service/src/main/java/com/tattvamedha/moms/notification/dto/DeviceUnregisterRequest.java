package com.tattvamedha.moms.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Sent by the app at sign-out, before the session ends, so the device stops receiving pushes. */
public record DeviceUnregisterRequest(@NotBlank @Size(max = 4096) String token) {
}
