package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.request.ChangePasswordRequest;
import com.tattvamedha.moms.auth.dto.request.RequestContactVerificationOtpRequest;
import com.tattvamedha.moms.auth.dto.request.RequestSelfContactChangeRequest;
import com.tattvamedha.moms.auth.dto.request.VerifyContactChangeOtpRequest;
import com.tattvamedha.moms.auth.dto.request.VerifyContactVerificationOtpRequest;
import com.tattvamedha.moms.auth.dto.response.ContactChangeResponse;
import com.tattvamedha.moms.auth.dto.response.ContactVerificationResponse;
import com.tattvamedha.moms.auth.dto.response.OtpChallengeResponse;
import com.tattvamedha.moms.auth.dto.response.ProfileImageContent;
import com.tattvamedha.moms.auth.dto.response.SecurityMaintenanceResponse;
import com.tattvamedha.moms.auth.dto.response.SessionOperationResponse;
import com.tattvamedha.moms.auth.dto.response.UserResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadataResolver;
import com.tattvamedha.moms.auth.security.ControllerSecurity;
import com.tattvamedha.moms.auth.service.ContactChangeService;
import com.tattvamedha.moms.auth.service.ContactVerificationService;
import com.tattvamedha.moms.auth.service.ProfileImageService;
import com.tattvamedha.moms.auth.service.ProfileSecurityService;
import com.tattvamedha.moms.auth.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {
    private final UserService users;
    private final ContactVerificationService contactVerification;
    private final ContactChangeService contactChanges;
    private final ProfileSecurityService profileSecurity;
    private final ProfileImageService profileImages;
    private final ClientRequestMetadataResolver metadata;
    private final AuthSecurityProperties properties;
    private final com.tattvamedha.moms.auth.repository.SecurityEventRepository securityEvents;
    private final com.tattvamedha.moms.auth.service.MyRolesService myRoles;

    public ProfileController(
            UserService users,
            ContactVerificationService contactVerification,
            ContactChangeService contactChanges,
            ProfileSecurityService profileSecurity,
            ProfileImageService profileImages,
            ClientRequestMetadataResolver metadata,
            AuthSecurityProperties properties,
            com.tattvamedha.moms.auth.repository.SecurityEventRepository securityEvents,
            com.tattvamedha.moms.auth.service.MyRolesService myRoles) {
        this.securityEvents = securityEvents;
        this.myRoles = myRoles;
        this.users = users;
        this.contactVerification = contactVerification;
        this.contactChanges = contactChanges;
        this.profileSecurity = profileSecurity;
        this.profileImages = profileImages;
        this.metadata = metadata;
        this.properties = properties;
    }

    @GetMapping("/me")
    public UserResponse me(Authentication authentication) {
        return users.get(ControllerSecurity.actorId(authentication));
    }

    /** The roles the signed-in user holds right now, highest first. */
    @GetMapping("/me/roles")
    public com.tattvamedha.moms.auth.dto.response.MyRolesResponse myRoles(Authentication authentication) {
        return myRoles.rolesOf(ControllerSecurity.actorId(authentication));
    }

    /**
     * Adds or replaces the current user's profile image.
     * Registration intentionally does not accept an image; this endpoint is used
     * only after the account is authenticated.
     */
    /** The signed-in user's own security history (sign-ins, password changes, session revocations ...), latest 100. */
    @GetMapping("/security-events")
    public java.util.List<com.tattvamedha.moms.auth.dto.response.SecurityEventResponse> mySecurityEvents(Authentication authentication) {
        return securityEvents.findTop100ByUserAccountIdOrderByOccurredAtDesc(ControllerSecurity.actorId(authentication)).stream()
                .map(item -> new com.tattvamedha.moms.auth.dto.response.SecurityEventResponse(
                        item.getId(), item.getEventType(), item.getSeverity(), item.getDescription(),
                        item.getIpAddress(), item.getOccurredAt(), item.getCorrelationId()))
                .toList();
    }

    @PutMapping(value = "/me", consumes = MediaType.APPLICATION_JSON_VALUE)
    public UserResponse updateMe(
            @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody
            com.tattvamedha.moms.auth.dto.request.UpdateProfileRequest request,
            Authentication authentication) {
        return users.updateOwnProfile(ControllerSecurity.actorId(authentication), request);
    }

    @PutMapping(value = "/me/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserResponse updateProfileImage(
            @RequestPart("image") MultipartFile image,
            Authentication authentication,
            HttpServletRequest request) {
        UUID actorId = ControllerSecurity.actorId(authentication);
        return profileImages.update(actorId, image, metadata.resolve(request));
    }

    @DeleteMapping("/me/image")
    public UserResponse removeProfileImage(
            Authentication authentication,
            HttpServletRequest request) {
        UUID actorId = ControllerSecurity.actorId(authentication);
        return profileImages.remove(actorId, metadata.resolve(request));
    }

    @GetMapping("/images/{userId}")
    public ResponseEntity<org.springframework.core.io.Resource> profileImage(
            @PathVariable UUID userId,
            Authentication authentication) {
        UUID actorId = ControllerSecurity.actorId(authentication);
        ProfileImageContent content = profileImages.load(actorId, userId);
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .contentLength(content.contentLength())
                .cacheControl(CacheControl.noCache().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"profile-image\"");
        if (content.updatedAt() != null) {
            response.lastModified(content.updatedAt().toEpochMilli());
        }
        return response.body(content.resource());
    }

    @PostMapping("/contact-verifications/request")
    public ResponseEntity<OtpChallengeResponse> requestVerification(
            @Valid @RequestBody RequestContactVerificationOtpRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        return ResponseEntity.accepted().body(contactVerification.request(
                ControllerSecurity.actorId(authentication),
                request,
                metadata.resolve(servletRequest)));
    }

    @PostMapping("/contact-verifications/verify")
    public ContactVerificationResponse verifyContact(
            @Valid @RequestBody VerifyContactVerificationOtpRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        return contactVerification.verify(
                ControllerSecurity.actorId(authentication),
                request,
                metadata.resolve(servletRequest));
    }

    @PostMapping("/contact-changes/request")
    public ContactChangeResponse requestChange(
            @Valid @RequestBody RequestSelfContactChangeRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        ControllerSecurity.requireRecentAuthentication(
                authentication,
                properties.getRecentAuthenticationMinutes());
        return contactChanges.requestSelf(
                ControllerSecurity.actorId(authentication),
                request,
                metadata.resolve(servletRequest));
    }

    @PostMapping("/contact-changes/verify-old")
    public ContactChangeResponse verifyOld(
            @Valid @RequestBody VerifyContactChangeOtpRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        return contactChanges.verifyOld(
                ControllerSecurity.actorId(authentication),
                request,
                metadata.resolve(servletRequest));
    }

    @PostMapping("/contact-changes/verify-new")
    public ContactChangeResponse verifyNew(
            @Valid @RequestBody VerifyContactChangeOtpRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        return contactChanges.verifyNew(
                ControllerSecurity.actorId(authentication),
                request,
                ControllerSecurity.sessionId(authentication),
                metadata.resolve(servletRequest));
    }

    @GetMapping("/security/maintenance")
    public SecurityMaintenanceResponse securityMaintenance(Authentication authentication) {
        return profileSecurity.maintenanceStatus(
                ControllerSecurity.actorId(authentication));
    }


    @PostMapping("/password/change")
    public SessionOperationResponse changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        ControllerSecurity.requireRecentAuthentication(
                authentication,
                properties.getRecentAuthenticationMinutes());
        int revoked = profileSecurity.changePassword(
                ControllerSecurity.actorId(authentication),
                ControllerSecurity.sessionId(authentication),
                request,
                metadata.resolve(servletRequest));
        return new SessionOperationResponse(
                "CHANGE_PASSWORD",
                revoked,
                "Password changed successfully",
                Instant.now());
    }
}
