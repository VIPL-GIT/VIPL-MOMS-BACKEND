package com.tattvamedha.moms.auth.dto.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes of the Access & Permissions API (/api/v1/access). */
public final class AccessDtos {

    private AccessDtos() {
    }

    public record MyAccess(UUID userId, UUID tenantId, UUID hospitalId, UUID requestedHospitalId,
                           boolean hospitalAuthorized, String stamp, List<String> permissions, List<String> roles,
                           List<UUID> authorizedHospitals, boolean primeSuperAdmin) {
    }

    public record CheckRequest(@NotBlank @Size(max = 160) String permission, UUID hospitalId) {
    }

    public record CheckResponse(String permission, UUID hospitalId, boolean allowed) {
    }

    public record ModuleView(String code, String displayName, String description, int displayOrder) {
    }

    public record PermissionView(String code, String displayName, String description, String moduleCode,
                                 String moduleName, String submoduleCode, String submoduleName, String actionCode,
                                 String category, String scopeType, boolean protectedPermission, boolean active,
                                 int displayOrder, boolean tenantMayAllow, boolean tenantMayDeny,
                                 boolean hospitalMayAllow, boolean hospitalMayDeny) {
    }

    public record RoleView(UUID id, String code, String name, String description, boolean systemDefined,
                           String status, String assignableScope, boolean policyLocked, UUID ownerTenantId,
                           UUID ownerHospitalId, int adminLevel, String levelName, String copiedFrom, Integer copiedPermissions,
                           Integer skippedPermissions) {
    }

    /**
     * One permission of one role at one scope.
     *
     * @param value          decision stored at the selected scope: INHERIT, ALLOW or DENY
     * @param inheritedValue what the role would get from the parent scopes (ALLOW or NOT_ALLOWED)
     * @param effective      whether the role holds the permission at the selected scope
     * @param origin         where the effective decision comes from (PLATFORM, TENANT, HOSPITAL, NONE)
     * @param lockedReason   why the entry cannot be changed here (null when editable)
     */
    public record PolicyEntry(String code, String displayName, String description, String moduleCode,
                              String moduleName, String submoduleCode, String submoduleName, String category,
                              boolean protectedPermission, String platformDefault, String tenantOverride,
                              String hospitalOverride, String allRolesDenial, String value, String inheritedValue,
                              boolean effective, String origin, boolean canAllow, boolean canDeny, boolean canInherit,
                              String lockedReason) {
    }

    public record RolePolicy(RoleView role, String scope, UUID tenantId, UUID hospitalId, boolean editable,
                             String readOnlyReason, String stamp, List<PolicyEntry> entries) {
    }

    public record PolicyChange(@NotBlank @Size(max = 160) String permissionCode,
                               @NotBlank @Pattern(regexp = "INHERIT|ALLOW|DENY") String decision) {
    }

    /** roleId null applies to every role (DENY / INHERIT only, organisation or hospital scope). */
    public record PolicyUpdateRequest(UUID roleId,
                                      @NotBlank @Pattern(regexp = "PLATFORM|TENANT|HOSPITAL") String scope,
                                      UUID tenantId, UUID hospitalId,
                                      @Size(max = 500) String reason,
                                      @NotNull @Size(min = 1, max = 500) List<@Valid PolicyChange> changes) {
    }

    public record ResetRequest(UUID roleId, @NotBlank @Pattern(regexp = "TENANT|HOSPITAL") String scope,
                               @NotNull UUID tenantId, UUID hospitalId, @Size(max = 500) String reason) {
    }

    public record PolicyPreview(RolePolicy policy, List<String> gained, List<String> lost, long affectedUsers,
                                List<String> sensitive) {
    }

    public record PolicyUpdateResult(String message, int changed, RolePolicy policy) {
    }

    public record DelegationRuleView(String permissionCode, String displayName, String moduleCode, String moduleName,
                                     String submoduleName, boolean protectedPermission, String scopeType,
                                     boolean tenantAllowGrant, boolean tenantAllowDeny,
                                     boolean hospitalAllowGrant, boolean hospitalAllowDeny,
                                     Boolean tenantLimitAllowGrant, Boolean tenantLimitAllowDeny) {
    }

    public record DelegationRuleChange(@NotBlank @Size(max = 160) String permissionCode,
                                       @NotBlank @Pattern(regexp = "TENANT|HOSPITAL") String targetScope,
                                       boolean allowGrant, boolean allowDeny) {
    }

    /** scope PLATFORM edits platform rules; scope TENANT edits an organisation's limits for its hospitals. */
    public record DelegationUpdateRequest(@NotBlank @Pattern(regexp = "PLATFORM|TENANT") String scope, UUID tenantId,
                                          @Size(max = 500) String reason,
                                          @NotNull @Size(min = 1, max = 500) List<@Valid DelegationRuleChange> rules) {
    }

    public record AuditEntry(UUID id, Instant createdAt, UUID actorUserId, String action, String permissionCode,
                             String permissionName, UUID roleId, String roleCode, String scopeType, UUID tenantId,
                             UUID hospitalId, String previousValue, String newValue, String reason,
                             String correlationId) {
    }

    public record AuditPage(List<AuditEntry> content, int page, int size, long totalElements, int totalPages,
                            boolean hasNext) {
    }

    public record UserEffective(UUID userId, UUID tenantId, UUID hospitalId, boolean hospitalAuthorized, String stamp,
                                List<String> roles, List<EffectivePermissionView> permissions) {
    }

    public record EffectivePermissionView(String code, String displayName, String moduleName, String submoduleName,
                                          String origin) {
    }

    public record CreateTenantRoleRequest(@NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{2,59}") String code,
                                          @NotBlank @Size(max = 150) String name,
                                          @Size(max = 1000) String description,
                                          UUID tenantId, UUID hospitalId,
                                          /** Administration level of the new role; must be below the creator's (default: operational). */
                                          Integer adminLevel,
                                          /** Optional existing role whose delegable permissions the new role starts with. */
                                          UUID templateRoleId) {
    }
}
