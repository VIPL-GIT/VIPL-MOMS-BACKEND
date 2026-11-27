package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.AdminSetPasswordRequest;
import com.tattvamedha.moms.auth.dto.request.AdminUpdateUserRequest;

import com.tattvamedha.moms.auth.dto.request.AdminUserActionRequest;
import com.tattvamedha.moms.auth.dto.response.*;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.List;
import java.util.UUID;

public interface AdminUserOperationsService {
    com.tattvamedha.moms.common.api.PageResponse<UserResponse> listUsers(UUID actorId, com.tattvamedha.moms.auth.dto.request.UserListFilter filter);

    /** Administrator user directory: search and filters inside the administrator's own scope. */
    com.tattvamedha.moms.common.api.PageResponse<com.tattvamedha.moms.auth.service.impl.UserDirectorySearch.UserListItem> directory(
            UUID actorId, com.tattvamedha.moms.auth.service.impl.UserDirectorySearch.Criteria criteria);
    UserResponse getUser(UUID actorId, UUID targetUserId);
    UserResponse block(UUID actorId, UUID targetUserId, AdminUserActionRequest request, ClientRequestMetadata metadata);
    UserResponse suspend(UUID actorId, UUID targetUserId, AdminUserActionRequest request, ClientRequestMetadata metadata);
    UserResponse unblock(UUID actorId, UUID targetUserId, AdminUserActionRequest request, ClientRequestMetadata metadata);
    UserResponse reactivate(UUID actorId, UUID targetUserId, AdminUserActionRequest request, ClientRequestMetadata metadata);
    SessionListResponse sessions(UUID actorId, UUID targetUserId);
    int revokeSession(UUID actorId, UUID targetUserId, UUID sessionId, String reason, ClientRequestMetadata metadata);
    int revokeAllSessions(UUID actorId, UUID targetUserId, String reason, ClientRequestMetadata metadata);
    com.tattvamedha.moms.common.api.PageResponse<LoginAttemptResponse> loginHistory(UUID actorId, UUID targetUserId, int page, int size);
    com.tattvamedha.moms.common.api.PageResponse<SecurityEventResponse> securityEvents(UUID actorId, UUID targetUserId, int page, int size);

    /** Edits username, display name, department and sign-in options. */
    UserResponse updateUser(UUID actorId, UUID targetUserId, AdminUpdateUserRequest request, ClientRequestMetadata metadata);

    /** Soft delete: the account is archived, signed out and can no longer sign in. History is kept. */
    UserResponse archiveUser(UUID actorId, UUID targetUserId, String reason, ClientRequestMetadata metadata);

    /** Administrator assigns a (temporary) password. */
    UserResponse setPassword(UUID actorId, UUID targetUserId, AdminSetPasswordRequest request, ClientRequestMetadata metadata);

    /**
     * Clears the password and signs the user out. Staff and administrators verify an OTP at
     * next sign-in and choose a new password; healthcare consumers use "forgot password".
     */
    UserResponse resetPassword(UUID actorId, UUID targetUserId, String reason, ClientRequestMetadata metadata);
}
