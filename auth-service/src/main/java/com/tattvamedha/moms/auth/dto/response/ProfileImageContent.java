package com.tattvamedha.moms.auth.dto.response;

import java.time.Instant;
import org.springframework.core.io.Resource;

/** Binary profile-image payload plus safe HTTP metadata. */
public record ProfileImageContent(
        Resource resource,
        String contentType,
        long contentLength,
        Instant updatedAt) { }
