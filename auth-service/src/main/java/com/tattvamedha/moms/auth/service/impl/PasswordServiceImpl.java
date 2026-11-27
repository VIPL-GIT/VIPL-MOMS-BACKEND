package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.entity.PasswordCredential;
import com.tattvamedha.moms.auth.entity.PasswordHistory;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.CredentialStatus;
import com.tattvamedha.moms.auth.exception.AuthenticationFailedException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.repository.PasswordCredentialRepository;
import com.tattvamedha.moms.auth.repository.PasswordHistoryRepository;
import com.tattvamedha.moms.auth.service.PasswordService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordServiceImpl implements PasswordService {
    private static final Logger log = LoggerFactory.getLogger(PasswordServiceImpl.class);
    private final PasswordCredentialRepository credentials;
    private final PasswordHistoryRepository history;
    private final PasswordEncoder encoder;
    private final AuthSecurityProperties properties;

    public PasswordServiceImpl(
            PasswordCredentialRepository credentials,
            PasswordHistoryRepository history,
            PasswordEncoder encoder,
            AuthSecurityProperties properties) {
        this.credentials = credentials;
        this.history = history;
        this.encoder = encoder;
        this.properties = properties;
    }

    @Override
    public void validateCandidate(UserAccount user, String password) {
        validatePolicy(user, password);
    }

    @Override
    @Transactional
    public void setInitialPassword(UserAccount user, String password, UUID actorId) {
        if (credentials.findByUserAccountId(user.getId()).isPresent()) {
            throw new InvalidRequestException("Password has already been configured");
        }
        validatePolicy(user, password);
        saveCredential(user, password, actorId);
        log.info("Initial password configured userId={} actorId={} expiryDays={}",
                user.getId(), actorId, properties.getPasswordExpiryDays());
    }

    @Override
    @Transactional
    public void resetPassword(UserAccount user, String password, UUID actorId) {
        validatePolicy(user, password);
        PasswordCredential current = credentials.findByUserAccountId(user.getId())
                .orElseThrow(() -> new InvalidRequestException("Password login is not configured"));
        ensureNotReused(user.getId(), password, current);
        String oldHash = current.getPasswordHash();
        Instant changedAt = Instant.now();
        current.setPasswordHash(encoder.encode(password));
        current.setPasswordChangedAt(changedAt);
        current.setExpiresAt(expiryFrom(changedAt));
        current.setStatus(CredentialStatus.ACTIVE);
        current.setChangeRequired(false);
        current.setUpdatedBy(actorId);
        addHistory(user.getId(), oldHash, actorId);
        addHistory(user.getId(), current.getPasswordHash(), actorId);
        trimHistory(user.getId());
        log.info("Password reset completed userId={} actorId={} expiresAt={}",
                user.getId(), actorId, current.getExpiresAt());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isConfigured(UserAccount user) {
        return credentials.findByUserAccountId(user.getId()).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean matches(UserAccount user, String rawPassword) {
        PasswordCredential credential = credentials.findByUserAccountId(user.getId())
                .orElseThrow(() -> new AuthenticationFailedException("Authentication failed"));
        // Expired passwords are still verified so the user can authenticate and
        // immediately change the password. The maintenance status marks the
        // password as due and the mobile application opens the change flow.
        return credential.getStatus() == CredentialStatus.ACTIVE
                && encoder.matches(rawPassword, credential.getPasswordHash());
    }

    @Override
    @Transactional(readOnly = true)
    public Instant passwordExpiresAt(UserAccount user) {
        PasswordCredential credential = credentials.findByUserAccountId(user.getId())
                .orElse(null);
        if (credential == null || properties.getPasswordExpiryDays() <= 0) {
            return null;
        }
        // Calculate from the current YML value so an administrator can change
        // password-expiry-days without waiting for every password to be reset.
        Instant changedAt = credential.getPasswordChangedAt();
        return changedAt == null ? null : expiryFrom(changedAt);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isPasswordChangeRequired(UserAccount user) {
        Instant expiresAt = passwordExpiresAt(user);
        return expiresAt != null && !expiresAt.isAfter(Instant.now());
    }

    @Override
    @Transactional
    public void adminSetPassword(UserAccount user, String password, UUID actorId, boolean requireChange) {
        validatePolicy(user, password);
        PasswordCredential credential = credentials.findByUserAccountId(user.getId()).orElse(null);
        if (credential == null) {
            saveCredential(user, password, actorId);
            credential = credentials.findByUserAccountId(user.getId())
                    .orElseThrow(() -> new IllegalStateException("Password credential was not stored"));
        } else {
            String oldHash = credential.getPasswordHash();
            Instant changedAt = Instant.now();
            credential.setPasswordHash(encoder.encode(password));
            credential.setPasswordChangedAt(changedAt);
            credential.setExpiresAt(expiryFrom(changedAt));
            credential.setStatus(CredentialStatus.ACTIVE);
            credential.setUpdatedBy(actorId);
            addHistory(user.getId(), oldHash, actorId);
            trimHistory(user.getId());
        }
        credential.setChangeRequired(requireChange);
        credentials.save(credential);
        log.warn("Administrator set password userId={} actorId={} changeRequired={}",
                user.getId(), actorId, requireChange);
    }

    @Override
    @Transactional
    public void revokeCredential(UserAccount user, UUID actorId) {
        credentials.findByUserAccountId(user.getId()).ifPresent(credential -> {
            credential.setStatus(CredentialStatus.REVOKED);
            credential.setChangeRequired(false);
            credential.setUpdatedBy(actorId);
            credentials.save(credential);
            log.warn("Password credential revoked userId={} actorId={}", user.getId(), actorId);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isChangeForced(UserAccount user) {
        return credentials.findByUserAccountId(user.getId())
                .map(credential -> credential.getStatus() == CredentialStatus.ACTIVE && credential.isChangeRequired())
                .orElse(false);
    }

    private void saveCredential(UserAccount user, String password, UUID actorId) {
        Instant changedAt = Instant.now();
        PasswordCredential credential = new PasswordCredential();
        credential.setUserAccountId(user.getId());
        credential.setPasswordHash(encoder.encode(password));
        credential.setPasswordChangedAt(changedAt);
        credential.setExpiresAt(expiryFrom(changedAt));
        credential.setStatus(CredentialStatus.ACTIVE);
        credential.setCreatedBy(actorId);
        credential = credentials.save(credential);
        addHistory(user.getId(), credential.getPasswordHash(), actorId);
    }

    private Instant expiryFrom(Instant changedAt) {
        long expiryDays = properties.getPasswordExpiryDays();
        return expiryDays <= 0 ? null : changedAt.plus(expiryDays, ChronoUnit.DAYS);
    }

    private void validatePolicy(UserAccount user, String password) {
        if (password == null || password.length() < properties.getPasswordMinimumLength()
                || password.length() > 128) {
            throw new InvalidRequestException(
                    "Password must contain between " + properties.getPasswordMinimumLength() + " and 128 characters");
        }
        if (!password.matches(".*[A-Z].*")) {
            throw new InvalidRequestException("Password must contain an uppercase letter");
        }
        if (!password.matches(".*[a-z].*")) {
            throw new InvalidRequestException("Password must contain a lowercase letter");
        }
        if (!password.matches(".*[0-9].*")) {
            throw new InvalidRequestException("Password must contain a number");
        }
        if (!password.matches(".*[^A-Za-z0-9].*")) {
            throw new InvalidRequestException("Password must contain a special character");
        }
        if (password.chars().anyMatch(Character::isWhitespace)) {
            throw new InvalidRequestException("Password must not contain whitespace");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (user.getUsername() != null && lower.contains(user.getUsername().toLowerCase(Locale.ROOT))) {
            throw new InvalidRequestException("Password must not contain the username");
        }
        if (user.getNormalizedMobile() != null && lower.contains(user.getNormalizedMobile())) {
            throw new InvalidRequestException("Password must not contain the mobile number");
        }
    }

    private void ensureNotReused(UUID userId, String rawPassword, PasswordCredential current) {
        if (encoder.matches(rawPassword, current.getPasswordHash())) {
            throw new InvalidRequestException("New password must be different from the current password");
        }
        List<PasswordHistory> recent = history.findByUserAccountIdOrderByChangedAtDesc(userId);
        int checkCount = Math.min(recent.size(), properties.getPasswordHistoryCount());
        for (int index = 0; index < checkCount; index++) {
            if (encoder.matches(rawPassword, recent.get(index).getPasswordHash())) {
                throw new InvalidRequestException("A recently used password cannot be reused");
            }
        }
    }

    private void addHistory(UUID userId, String hash, UUID actorId) {
        PasswordHistory record = new PasswordHistory();
        record.setUserAccountId(userId);
        record.setPasswordHash(hash);
        record.setChangedAt(Instant.now());
        record.setCreatedBy(actorId);
        history.save(record);
    }

    private void trimHistory(UUID userId) {
        List<PasswordHistory> records = history.findByUserAccountIdOrderByChangedAtDesc(userId);
        int keep = Math.max(properties.getPasswordHistoryCount(), 1);
        if (records.size() > keep) {
            records.subList(keep, records.size()).forEach(history::delete);
        }
    }
}
