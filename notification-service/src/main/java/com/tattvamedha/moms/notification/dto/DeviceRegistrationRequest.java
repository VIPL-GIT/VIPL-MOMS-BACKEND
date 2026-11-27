package com.tattvamedha.moms.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Register or refresh this device's FCM token. Who the device belongs to comes from the sign-in, never the body. */
public record DeviceRegistrationRequest(
        @NotBlank(message = "Device token is required") @Size(max = 4096) String token,
        @NotBlank @Pattern(regexp = "PATIENT|STAFF|WEB", message = "App must be PATIENT, STAFF or WEB") String app,
        @NotBlank @Pattern(regexp = "ANDROID|IOS|WEB", message = "Platform must be ANDROID, IOS or WEB") String platform,
        @Size(max = 200) String deviceId,
        @Size(max = 200) String deviceName,
        @Size(max = 50) String appVersion,
        @Size(max = 20) String locale) {
}
