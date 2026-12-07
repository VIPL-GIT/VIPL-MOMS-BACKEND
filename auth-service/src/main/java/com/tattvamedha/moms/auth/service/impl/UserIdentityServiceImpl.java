package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountKind;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.LoginIdentifierType;
import com.tattvamedha.moms.auth.exception.AuthenticationFailedException;
import com.tattvamedha.moms.auth.exception.ContactNotVerifiedException;
import com.tattvamedha.moms.auth.exception.FirstLoginSetupRequiredException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.SignInChannelPolicy;
import com.tattvamedha.moms.auth.service.ResolvedUserIdentity;
import com.tattvamedha.moms.auth.service.UserIdentityService;
import com.tattvamedha.moms.auth.util.IdentityNormalizer;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class UserIdentityServiceImpl implements UserIdentityService {
    private static final Logger log = LoggerFactory.getLogger(UserIdentityServiceImpl.class);
    private final UserAccountRepository users;
    private final SignInChannelPolicy channels;

    public UserIdentityServiceImpl(UserAccountRepository users, SignInChannelPolicy channels) {
        this.users = users;
        this.channels = channels;
    }

    /**
     * Which kinds of account a mobile number or email may sign in to from the calling application. One person may
     * have a patient account and a staff account with the same contacts (V48): the Swastya app finds the patient
     * account, the web portal and the MOMS Staff app find the staff account. A caller that does not name its
     * application (scripts, older app builds) gets the staff account first, then the patient account.
     */
    private java.util.List<AccountKind> kindsForCaller() {
        return switch (channels.currentChannel()) {
            case PATIENT_APP, PATIENT_WEB -> java.util.List.of(AccountKind.PATIENT);
            case WEB_PORTAL, STAFF_APP -> java.util.List.of(AccountKind.WORKFORCE);
            case UNSPECIFIED -> java.util.List.of(AccountKind.WORKFORCE, AccountKind.PATIENT);
        };
    }

    private java.util.Optional<UserAccount> byContact(boolean email, String normalized) {
        for (AccountKind kind : kindsForCaller()) {
            java.util.Optional<UserAccount> found = email ? users.findByEmail(kind, normalized) : users.findByMobile(kind, normalized);
            if (found.isPresent()) return found;
        }
        return java.util.Optional.empty();
    }

    @Override
    public ResolvedUserIdentity resolve(String identifier) {
        String raw = identifier == null ? null : identifier.trim();
        if (raw == null || raw.isBlank()) {
            throw authenticationFailed();
        }

        if (raw.contains("@")) {
            String normalized = IdentityNormalizer.email(raw);
            UserAccount user = byContact(true, normalized)
                    .orElseThrow(this::authenticationFailed);
            return new ResolvedUserIdentity(user, LoginIdentifierType.EMAIL);
        }

        if (looksLikeMobile(raw)) {
            String normalized = IdentityNormalizer.mobile(raw);
            UserAccount user = byContact(false, normalized)
                    .orElseThrow(this::authenticationFailed);
            return new ResolvedUserIdentity(user, LoginIdentifierType.MOBILE);
        }

        UserAccount user = users.findByNormalizedUsername(IdentityNormalizer.username(raw))
                .orElseThrow(this::authenticationFailed);
        return new ResolvedUserIdentity(user, LoginIdentifierType.USERNAME);
    }

    @Override
    public UserAccount findByIdentifier(String identifier) {
        return resolve(identifier).user();
    }

    @Override
    public void ensureIdentifierVerified(ResolvedUserIdentity identity) {
        if (identity.identifierType() == LoginIdentifierType.EMAIL
                && !identity.user().isEmailVerified()) {
            throw new ContactNotVerifiedException(
                    "This email address has not been verified yet. Choose \"OTP\" and enter this email once to verify it, or sign in with your username.");
        }
        if (identity.identifierType() == LoginIdentifierType.MOBILE
                && !identity.user().isMobileVerified()) {
            throw new ContactNotVerifiedException(
                    "This mobile number has not been verified yet. Choose \"OTP\" and enter this number once to verify it, or sign in with your username.");
        }
    }

    @Override
    public DeliveryChannel resolveOtpChannel(
            ResolvedUserIdentity identity,
            DeliveryChannel requestedChannel,
            boolean allowUnverifiedStaffActivation) {
        UserAccount user = identity.user();

        if (identity.identifierType() == LoginIdentifierType.EMAIL) {
            if (requestedChannel != null && requestedChannel != DeliveryChannel.EMAIL) {
                throw new InvalidRequestException("EMAIL identifier must use EMAIL OTP delivery");
            }
            if (!user.isEmailVerified() && !allowUnverifiedStaffActivation) {
                ensureIdentifierVerified(identity);
            }
            destination(user, DeliveryChannel.EMAIL);
            return DeliveryChannel.EMAIL;
        }

        if (identity.identifierType() == LoginIdentifierType.MOBILE) {
            if (requestedChannel != null && requestedChannel != DeliveryChannel.SMS) {
                throw new InvalidRequestException("Mobile identifier must use SMS OTP delivery");
            }
            if (!user.isMobileVerified() && !allowUnverifiedStaffActivation) {
                ensureIdentifierVerified(identity);
            }
            destination(user, DeliveryChannel.SMS);
            return DeliveryChannel.SMS;
        }

        if (requestedChannel != null) {
            if (isVerified(user, requestedChannel)) {
                destination(user, requestedChannel);
                return requestedChannel;
            }
            if (allowUnverifiedStaffActivation && hasDestination(user, requestedChannel)) {
                return requestedChannel;
            }
            throw unverifiedChannel(requestedChannel);
        }

        if (user.isMobileVerified() && hasDestination(user, DeliveryChannel.SMS)) {
            return DeliveryChannel.SMS;
        }
        if (user.isEmailVerified() && hasDestination(user, DeliveryChannel.EMAIL)) {
            return DeliveryChannel.EMAIL;
        }

        if (allowUnverifiedStaffActivation) {
            if (hasDestination(user, DeliveryChannel.SMS)) {
                return DeliveryChannel.SMS;
            }
            if (hasDestination(user, DeliveryChannel.EMAIL)) {
                return DeliveryChannel.EMAIL;
            }
        }

        throw new ContactNotVerifiedException(
                "No verified email or mobile number is available. Verify a contact before requesting an OTP");
    }

    @Override
    public String destination(UserAccount user, DeliveryChannel channel) {
        String value = channel == DeliveryChannel.EMAIL
                ? user.getEmail()
                : user.getMobileNumber();
        if (value == null || value.isBlank()) {
            throw new InvalidRequestException(
                    channel == DeliveryChannel.EMAIL
                            ? "Email address is not available for this account"
                            : "Mobile number is not available for this account");
        }
        return value;
    }

    @Override
    public void ensureActiveLoginAllowed(UserAccount user) {
        unlockExpiredLock(user);
        if (user.isFirstLoginSetupRequired()
                || user.getAccountStatus() == AccountStatus.FIRST_LOGIN_SETUP_REQUIRED
                || user.getAccountStatus() == AccountStatus.PENDING_ACTIVATION) {
            throw new FirstLoginSetupRequiredException();
        }
        if (!user.isActive()) {
            throw new AuthenticationFailedException("Account is not available for this login method");
        }
    }

    @Override
    public void ensurePasswordRecoveryAllowed(UserAccount user) {
        unlockExpiredLock(user);
        if (user.isFirstLoginSetupRequired()
                || user.getAccountStatus() == AccountStatus.FIRST_LOGIN_SETUP_REQUIRED
                || user.getAccountStatus() == AccountStatus.PENDING_ACTIVATION) {
            throw new FirstLoginSetupRequiredException();
        }
        if (user.getAccountStatus() != AccountStatus.ACTIVE
                && user.getAccountStatus() != AccountStatus.LOCKED) {
            throw new AuthenticationFailedException("Account is not available for password recovery");
        }
    }

    @Override
    public void ensureOtpLoginAllowed(UserAccount user) {
        unlockExpiredLock(user);
        AccountStatus status = user.getAccountStatus();
        boolean permitted = status == AccountStatus.ACTIVE
                || status == AccountStatus.FIRST_LOGIN_SETUP_REQUIRED
                || status == AccountStatus.PENDING_ACTIVATION;
        if (!permitted) {
            throw new AuthenticationFailedException("Account is not available for OTP login");
        }
    }

    private boolean isVerified(UserAccount user, DeliveryChannel channel) {
        return channel == DeliveryChannel.EMAIL
                ? user.isEmailVerified()
                : user.isMobileVerified();
    }

    private boolean hasDestination(UserAccount user, DeliveryChannel channel) {
        String value = channel == DeliveryChannel.EMAIL
                ? user.getEmail()
                : user.getMobileNumber();
        return value != null && !value.isBlank();
    }

    private ContactNotVerifiedException unverifiedChannel(DeliveryChannel channel) {
        return new ContactNotVerifiedException(
                channel == DeliveryChannel.EMAIL
                        ? "Email address is not verified. Use a verified mobile number or verify the email first"
                        : "Mobile number is not verified. Use a verified email or verify the mobile number first");
    }

    private boolean looksLikeMobile(String value) {
        return value.matches("^[+]?[-() 0-9]{8,20}$")
                && IdentityNormalizer.mobile(value).matches("^[+]?[0-9]{8,15}$");
    }

    private AuthenticationFailedException authenticationFailed() {
        log.warn("Authentication attempted for unknown identity");
        return new AuthenticationFailedException("Authentication could not be completed");
    }

    private void unlockExpiredLock(UserAccount user) {
        if (user.getAccountStatus() == AccountStatus.LOCKED
                && user.getLockedUntil() != null
                && user.getLockedUntil().isBefore(Instant.now())) {
            user.setAccountStatus(user.isFirstLoginSetupRequired()
                    ? AccountStatus.FIRST_LOGIN_SETUP_REQUIRED
                    : AccountStatus.ACTIVE);
            user.setLockedUntil(null);
            user.setFailedLoginCount(0);
            log.info("Expired account lock released userId={}", user.getId());
        }
    }
}
