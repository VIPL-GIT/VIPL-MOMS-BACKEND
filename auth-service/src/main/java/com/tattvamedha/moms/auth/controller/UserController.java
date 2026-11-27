package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.dto.request.AdminSetPasswordRequest;
import com.tattvamedha.moms.auth.dto.request.AdminUpdateUserRequest;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.request.*;
import com.tattvamedha.moms.auth.dto.response.*;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.security.*;
import com.tattvamedha.moms.auth.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class UserController {
    private final UserService users; private final AdminUserOperationsService operations;
    private final ContactChangeService contactChanges; private final ClientRequestMetadataResolver metadata; private final AuthSecurityProperties properties;
    public UserController(UserService users,AdminUserOperationsService operations,ContactChangeService contactChanges,ClientRequestMetadataResolver metadata,AuthSecurityProperties properties){this.users=users;this.operations=operations;this.contactChanges=contactChanges;this.metadata=metadata;this.properties=properties;}
    @PostMapping("/staff-users") @PreAuthorize("hasAuthority('auth.staff-user.create') or hasAuthority('hospital.user.create') or hasAuthority('platform.user.manage')")
    public ResponseEntity<UserResponse> createStaff(@Valid @RequestBody CreateStaffUserRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(users.createStaff(r,ControllerSecurity.actorId(a)));}
    /** Prime Super Admin only (checked in the service): creates a Tenant or Hospital Super Admin. */
    @PostMapping("/super-admins") @PreAuthorize("hasAuthority('platform.user.manage')")
    public ResponseEntity<UserResponse> createSuperAdmin(@Valid @RequestBody com.tattvamedha.moms.auth.dto.request.CreateSuperAdminRequest r,Authentication a){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return ResponseEntity.status(HttpStatus.CREATED).body(users.createSuperAdmin(r,ControllerSecurity.actorId(a)));}
    @GetMapping("/users") @PreAuthorize("hasAuthority('hospital.user.read') or hasAuthority('platform.user.read') or hasAuthority('auth.user.view')")
    public com.tattvamedha.moms.common.api.PageResponse<com.tattvamedha.moms.auth.service.impl.UserDirectorySearch.UserListItem> list(
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String sort,
            @RequestParam(required=false) String search,@RequestParam(required=false) String status,
            @RequestParam(required=false) String roles,@RequestParam(required=false) UUID tenantId,@RequestParam(required=false) UUID hospitalId,
            @RequestParam(required=false) UUID departmentId,@RequestParam(required=false) Boolean locked,@RequestParam(required=false) Boolean webAccess,
            @RequestParam(required=false) Boolean mobileAccess,@RequestParam(required=false) Boolean emailVerified,
            @RequestParam(required=false) String activation,@RequestParam(required=false) String userType,Authentication a){
        // Search (name, username, email, phone) and filters run in PostgreSQL inside the administrator's own scope.
        return operations.directory(ControllerSecurity.actorId(a),new com.tattvamedha.moms.auth.service.impl.UserDirectorySearch.Criteria(
                search,status,roles,tenantId,hospitalId,departmentId,locked,webAccess,mobileAccess,emailVerified,activation,userType,page,size,sort));}
    @GetMapping("/users/{id}") @PreAuthorize("hasAuthority('hospital.user.read') or hasAuthority('platform.user.read') or #id.toString()==authentication.name")
    public UserResponse get(@PathVariable UUID id,Authentication a){return operations.getUser(ControllerSecurity.actorId(a),id);}
    @PostMapping("/users/{id}/block") @PreAuthorize("hasAuthority('hospital.user.block') or hasAuthority('platform.user.manage')") public UserResponse block(@PathVariable UUID id,@Valid @RequestBody AdminUserActionRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return operations.block(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}
    @PostMapping("/users/{id}/suspend") @PreAuthorize("hasAuthority('hospital.user.suspend') or hasAuthority('platform.user.manage')") public UserResponse suspend(@PathVariable UUID id,@Valid @RequestBody AdminUserActionRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return operations.suspend(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}
    @PostMapping("/users/{id}/unblock") @PreAuthorize("hasAuthority('hospital.user.unblock') or hasAuthority('platform.user.manage')") public UserResponse unblock(@PathVariable UUID id,@Valid @RequestBody AdminUserActionRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return operations.unblock(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}
    @PostMapping("/users/{id}/reactivate") @PreAuthorize("hasAuthority('hospital.user.unblock') or hasAuthority('platform.user.manage')") public UserResponse reactivate(@PathVariable UUID id,@Valid @RequestBody AdminUserActionRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return operations.reactivate(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}
    @GetMapping("/users/{id}/sessions") @PreAuthorize("hasAuthority('hospital.user.session.revoke') or hasAuthority('platform.user.session.revoke')") public SessionListResponse sessions(@PathVariable UUID id,Authentication a){return operations.sessions(ControllerSecurity.actorId(a),id);}
    @DeleteMapping("/users/{id}/sessions/{sessionId}") @PreAuthorize("hasAuthority('hospital.user.session.revoke') or hasAuthority('platform.user.session.revoke')") public SessionOperationResponse revokeSession(@PathVariable UUID id,@PathVariable UUID sessionId,@RequestParam @jakarta.validation.constraints.NotBlank String reason,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());int c=operations.revokeSession(ControllerSecurity.actorId(a),id,sessionId,reason,metadata.resolve(h));return new SessionOperationResponse("ADMIN_REVOKE_SESSION",c,"Selected session revoked",Instant.now());}
    @PostMapping("/users/{id}/sessions/revoke-all") @PreAuthorize("hasAuthority('hospital.user.session.revoke') or hasAuthority('platform.user.session.revoke')") public SessionOperationResponse revokeAll(@PathVariable UUID id,@RequestParam @jakarta.validation.constraints.NotBlank String reason,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());int c=operations.revokeAllSessions(ControllerSecurity.actorId(a),id,reason,metadata.resolve(h));return new SessionOperationResponse("ADMIN_REVOKE_ALL",c,"All user sessions revoked",Instant.now());}
    @GetMapping("/users/{id}/login-history") @PreAuthorize("hasAuthority('hospital.audit.read') or hasAuthority('platform.audit.read')") public com.tattvamedha.moms.common.api.PageResponse<LoginAttemptResponse> logins(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,Authentication a){return operations.loginHistory(ControllerSecurity.actorId(a),id,page,size);}
    @GetMapping("/users/{id}/security-events") @PreAuthorize("hasAuthority('hospital.audit.read') or hasAuthority('platform.audit.read')") public com.tattvamedha.moms.common.api.PageResponse<SecurityEventResponse> events(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,Authentication a){return operations.securityEvents(ControllerSecurity.actorId(a),id,page,size);}
    @PostMapping("/users/{id}/contact-changes") @PreAuthorize("hasAuthority('hospital.user.contact.change') or hasAuthority('platform.user.contact.override')") public ContactChangeResponse adminContact(@PathVariable UUID id,@Valid @RequestBody AdminContactChangeRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return contactChanges.requestAdmin(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}
    @PostMapping("/users/{id}/contact-changes/verify") @PreAuthorize("hasAuthority('hospital.user.contact.change') or hasAuthority('platform.user.contact.override')") public ContactChangeResponse verifyAdminContact(@PathVariable UUID id,@Valid @RequestBody VerifyContactChangeOtpRequest r,Authentication a,HttpServletRequest h){return contactChanges.verifyAdmin(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}
    @PostMapping("/users/{id}/contact-changes/emergency-override") @PreAuthorize("hasAuthority('platform.user.contact.override') and hasAuthority('platform.security.manage')") public ContactChangeResponse emergency(@PathVariable UUID id,@Valid @RequestBody EmergencyContactOverrideRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return contactChanges.emergencyOverride(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}

    @PutMapping("/users/{id}") @PreAuthorize("hasAuthority('hospital.user.update') or hasAuthority('platform.user.manage')")
    public UserResponse update(@PathVariable UUID id,@Valid @RequestBody AdminUpdateUserRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return operations.updateUser(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}
    /** Soft delete (archive). The account keeps its history and can be restored with reactivate. */
    @DeleteMapping("/users/{id}") @PreAuthorize("hasAuthority('hospital.user.delete') or hasAuthority('platform.user.manage')")
    public UserResponse delete(@PathVariable UUID id,@RequestParam @jakarta.validation.constraints.NotBlank String reason,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return operations.archiveUser(ControllerSecurity.actorId(a),id,reason,metadata.resolve(h));}
    @PostMapping("/users/{id}/password/set") @PreAuthorize("hasAuthority('hospital.user.password.reset') or hasAuthority('platform.user.manage')")
    public UserResponse setPassword(@PathVariable UUID id,@Valid @RequestBody AdminSetPasswordRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return operations.setPassword(ControllerSecurity.actorId(a),id,r,metadata.resolve(h));}
    @PostMapping("/users/{id}/password/reset") @PreAuthorize("hasAuthority('hospital.user.password.reset') or hasAuthority('platform.user.manage')")
    public UserResponse resetPassword(@PathVariable UUID id,@Valid @RequestBody com.tattvamedha.moms.auth.dto.request.AdminReasonRequest r,Authentication a,HttpServletRequest h){ControllerSecurity.requireRecentAuthentication(a,properties.getRecentAuthenticationMinutes());return operations.resetPassword(ControllerSecurity.actorId(a),id,r.reason(),metadata.resolve(h));}
}
