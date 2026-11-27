package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.entity.AccountActionToken;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenPurpose;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.time.Instant;
import java.util.UUID;

public interface AccountActionTokenService {
    IssuedActionToken issue(UUID userId, ActionTokenPurpose purpose, ClientRequestMetadata metadata);
    AccountActionToken validate(String rawToken, ActionTokenPurpose purpose, ClientRequestMetadata metadata);
    AccountActionToken consume(String rawToken, ActionTokenPurpose purpose, ClientRequestMetadata metadata);

    record IssuedActionToken(UUID tokenId, String rawToken, Instant expiresAt) { }
}
