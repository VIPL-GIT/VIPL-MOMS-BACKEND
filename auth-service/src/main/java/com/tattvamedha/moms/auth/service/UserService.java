package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.CreateStaffUserRequest;
import com.tattvamedha.moms.auth.dto.request.UpdateAccountStatusRequest;
import com.tattvamedha.moms.auth.dto.response.UserResponse;
import java.util.List;
import java.util.UUID;

public interface UserService {
    UserResponse createStaff(CreateStaffUserRequest request, UUID actorId);
    UserResponse get(UUID id);

    /** Only the Prime Super Admin may create tenant / hospital super administrators. */
    UserResponse createSuperAdmin(com.tattvamedha.moms.auth.dto.request.CreateSuperAdminRequest request, UUID actorId);
    List<UserResponse> list();
    /** Self-service: change own display name (not for administration-managed staff). */
    UserResponse updateOwnProfile(UUID userId, com.tattvamedha.moms.auth.dto.request.UpdateProfileRequest request);

    UserResponse updateStatus(UUID id, UpdateAccountStatusRequest request, UUID actorId);
}
