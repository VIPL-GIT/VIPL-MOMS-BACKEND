package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.response.ProfileImageContent;
import com.tattvamedha.moms.auth.dto.response.UserResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

/** Stores, replaces, reads and removes authenticated user profile images. */
public interface ProfileImageService {
    UserResponse update(UUID userId, MultipartFile image, ClientRequestMetadata metadata);
    UserResponse remove(UUID userId, ClientRequestMetadata metadata);
    ProfileImageContent load(UUID requesterId, UUID profileUserId);
}
