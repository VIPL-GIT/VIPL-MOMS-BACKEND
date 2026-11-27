package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.entity.AccountActionToken;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenPurpose;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenStatus;
import com.tattvamedha.moms.auth.exception.InvalidTokenException;
import com.tattvamedha.moms.auth.repository.AccountActionTokenRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.security.SecureHashService;
import com.tattvamedha.moms.auth.service.AccountActionTokenService;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountActionTokenServiceImpl implements AccountActionTokenService {
    private static final Logger log = LoggerFactory.getLogger(AccountActionTokenServiceImpl.class);

    private final AccountActionTokenRepository tokens;
    private final SecureHashService hashService;
    private final AuthSecurityProperties properties;
    private final SecureRandom random = new SecureRandom();

    public AccountActionTokenServiceImpl(
            AccountActionTokenRepository tokens,
            SecureHashService hashService,
            AuthSecurityProperties properties) {
        this.tokens = tokens;
        this.hashService = hashService;
        this.properties = properties;
    }

    @Override
    @Transactional
    public IssuedActionToken issue(
            UUID userId, ActionTokenPurpose purpose, ClientRequestMetadata metadata) {
        List<AccountActionToken> previous =
                tokens.findAllByUserAccountIdAndPurposeAndStatus(
                        userId, purpose, ActionTokenStatus.ACTIVE);
        previous.forEach(existing -> existing.setStatus(ActionTokenStatus.REVOKED));

        if (!previous.isEmpty()) {
            log.info(
                    "Superseding active account action token(s) userId={} purpose={} count={} correlationId={}",
                    userId, purpose, previous.size(), metadata.correlationId());
        }

        String raw = randomToken();
        Instant now = Instant.now();
        long minutes = purpose == ActionTokenPurpose.FIRST_LOGIN_SETUP
                ? properties.getFirstLoginSetupTokenMinutes()
                : properties.getPasswordResetTokenMinutes();

        AccountActionToken entity = new AccountActionToken();
        entity.setUserAccountId(userId);
        entity.setPurpose(purpose);
        entity.setTokenHash(hashService.hash(raw));
        entity.setIssuedAt(now);
        entity.setExpiresAt(now.plus(minutes, ChronoUnit.MINUTES));
        entity.setStatus(ActionTokenStatus.ACTIVE);
        entity.setRequestIp(metadata.ipAddress());
        // Recorded for audit only; action tokens are not bound to a device.
        entity.setDeviceHash(metadata.deviceHash());
        entity = tokens.save(entity);

        log.info(
                "Account action token issued tokenId={} userId={} purpose={} expiresAt={} correlationId={}",
                entity.getId(), userId, purpose, entity.getExpiresAt(), metadata.correlationId());
        return new IssuedActionToken(entity.getId(), raw, entity.getExpiresAt());
    }

    @Override
    @Transactional(readOnly = true)
    public AccountActionToken validate(
            String rawToken, ActionTokenPurpose purpose, ClientRequestMetadata metadata) {
        if (rawToken == null || rawToken.isBlank()) {
            log.warn(
                    "Account action token validation rejected: missing token purpose={} correlationId={}",
                    purpose, metadata.correlationId());
            throw new InvalidTokenException("Account action token is missing");
        }

        AccountActionToken entity = tokens.findByTokenHash(hashService.hash(rawToken))
                .orElseThrow(() -> {
                    log.warn(
                            "Account action token validation rejected: token not found purpose={} devicePresent={} correlationId={}",
                            purpose, metadata.deviceHash() != null, metadata.correlationId());
                    return new InvalidTokenException("Account action token is invalid");
                });

        Instant now = Instant.now();
        if (entity.getPurpose() != purpose) {
            log.warn(
                    "Account action token purpose mismatch tokenId={} expected={} actual={} userId={} correlationId={}",
                    entity.getId(), purpose, entity.getPurpose(), entity.getUserAccountId(),
                    metadata.correlationId());
            throw new InvalidTokenException("Account action token is invalid for this operation");
        }
        if (entity.getStatus() != ActionTokenStatus.ACTIVE) {
            log.warn(
                    "Account action token inactive tokenId={} userId={} purpose={} status={} correlationId={}",
                    entity.getId(), entity.getUserAccountId(), purpose, entity.getStatus(),
                    metadata.correlationId());
            throw new InvalidTokenException("Account action token is invalid or already used");
        }
        if (!entity.getExpiresAt().isAfter(now)) {
            log.warn(
                    "Account action token expired tokenId={} userId={} purpose={} expiresAt={} now={} correlationId={}",
                    entity.getId(), entity.getUserAccountId(), purpose, entity.getExpiresAt(), now,
                    metadata.correlationId());
            throw new InvalidTokenException("Account action token has expired");
        }

        log.info(
                "Account action token validated tokenId={} userId={} purpose={} expiresAt={} correlationId={}",
                entity.getId(), entity.getUserAccountId(), purpose, entity.getExpiresAt(),
                metadata.correlationId());
        return entity;
    }

    @Override
    @Transactional
    public AccountActionToken consume(
            String rawToken, ActionTokenPurpose purpose, ClientRequestMetadata metadata) {
        AccountActionToken entity = validate(rawToken, purpose, metadata);
        Instant now = Instant.now();
        entity.setStatus(ActionTokenStatus.CONSUMED);
        entity.setConsumedAt(now);
        log.info(
                "Account action token consumed tokenId={} userId={} purpose={} consumedAt={} correlationId={}",
                entity.getId(), entity.getUserAccountId(), purpose, now, metadata.correlationId());
        return entity;
    }

    private String randomToken() {
        byte[] bytes = new byte[48];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
