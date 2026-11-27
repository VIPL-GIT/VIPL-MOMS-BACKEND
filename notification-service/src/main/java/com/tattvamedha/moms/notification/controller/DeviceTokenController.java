package com.tattvamedha.moms.notification.controller;

import com.tattvamedha.moms.notification.dto.DeviceRegistrationRequest;
import com.tattvamedha.moms.notification.dto.DeviceResponse;
import com.tattvamedha.moms.notification.dto.DeviceUnregisterRequest;
import com.tattvamedha.moms.notification.service.DeviceTokenService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Push devices of the signed-in user (MOMS Patient, MOMS Staff, web portal). */
@RestController
public class DeviceTokenController {

    private static final String SIGNED_IN = "hasAuthority('notification.inbox.read') or hasAuthority('platform.admin')";

    private final DeviceTokenService devices;

    public DeviceTokenController(DeviceTokenService devices) {
        this.devices = devices;
    }

    @PostMapping("/api/notifications/v1/devices")
    @PreAuthorize(SIGNED_IN)
    public DeviceResponse register(@Valid @RequestBody DeviceRegistrationRequest request) {
        return devices.register(request);
    }

    @GetMapping("/api/notifications/v1/devices")
    @PreAuthorize(SIGNED_IN)
    public List<DeviceResponse> mine() {
        return devices.mine();
    }

    @DeleteMapping("/api/notifications/v1/devices/{id}")
    @PreAuthorize(SIGNED_IN)
    public DeviceResponse remove(@PathVariable UUID id) {
        return devices.revoke(id);
    }

    /** Called by the app at sign-out with its own token. Always 200: never reveals whether the token was known. */
    @PostMapping("/api/notifications/v1/devices/unregister")
    @PreAuthorize(SIGNED_IN)
    public Map<String, String> unregister(@Valid @RequestBody DeviceUnregisterRequest request) {
        devices.unregister(request.token());
        return Map.of("status", "UNREGISTERED");
    }

    /** auth-service: "log out all devices", account disabled. Service tokens only. */
    @PostMapping("/internal/notifications/users/{userId}/devices/revoke")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> revokeAll(@PathVariable UUID userId, @RequestParam(required = false) String reason,
                                         @RequestParam(required = false) UUID session,
                                         @RequestParam(required = false) UUID exceptSession) {
        return Map.of("userId", userId, "revoked", devices.revokeForUser(userId, session, exceptSession, reason));
    }
}
