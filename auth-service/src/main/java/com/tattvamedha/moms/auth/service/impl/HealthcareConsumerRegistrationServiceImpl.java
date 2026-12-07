package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.request.CompleteConsumerRegistrationRequest;
import com.tattvamedha.moms.auth.dto.request.ConsumerRegistrationOtpRequest;
import com.tattvamedha.moms.auth.dto.request.VerifyConsumerRegistrationOtpRequest;
import com.tattvamedha.moms.auth.dto.response.ConsumerRegistrationResponse;
import com.tattvamedha.moms.auth.dto.response.OtpChallengeResponse;
import com.tattvamedha.moms.auth.dto.response.RegistrationOtpVerifiedResponse;
import com.tattvamedha.moms.auth.entity.HealthcareConsumerRegistration;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.UserConsent;
import com.tattvamedha.moms.auth.entity.UserRoleAssignment;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import com.tattvamedha.moms.auth.entity.enums.ConsentStatus;
import com.tattvamedha.moms.auth.entity.enums.ConsentType;
import com.tattvamedha.moms.auth.entity.enums.ConsumerRegistrationStatus;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.ConflictException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.InvalidTokenException;
import com.tattvamedha.moms.auth.exception.OtpValidationException;
import com.tattvamedha.moms.auth.exception.RateLimitExceededException;
import com.tattvamedha.moms.auth.exception.SecurityConfigurationException;
import com.tattvamedha.moms.auth.repository.HealthcareConsumerRegistrationRepository;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.repository.UserConsentRepository;
import com.tattvamedha.moms.auth.repository.UserRoleAssignmentRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.security.SecureHashService;
import com.tattvamedha.moms.auth.service.HealthcareConsumerRegistrationService;
import com.tattvamedha.moms.auth.service.PasswordService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.gateway.OtpDeliveryGateway;
import com.tattvamedha.moms.auth.service.gateway.command.OtpDeliveryCommand;
import com.tattvamedha.moms.auth.util.IdentityNormalizer;
import com.tattvamedha.moms.auth.util.MaskingUtils;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HealthcareConsumerRegistrationServiceImpl
        implements HealthcareConsumerRegistrationService {
    private static final Logger log = LoggerFactory.getLogger(
            HealthcareConsumerRegistrationServiceImpl.class);
    private static final String CONSUMER_ROLE_CODE = "HEALTHCARE_USER_CONSUMER";

    private final HealthcareConsumerRegistrationRepository registrations;
    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final UserRoleAssignmentRepository assignments;
    private final UserConsentRepository consents;
    private final SecureHashService hashService;
    private final OtpDeliveryGateway otpGateway;
    private final SecurityEventService events;
    private final PasswordService passwords;
    private final AuthSecurityProperties properties;
    private final SecureRandom random = new SecureRandom();

    public HealthcareConsumerRegistrationServiceImpl(
            HealthcareConsumerRegistrationRepository registrations,
            UserAccountRepository users,
            RoleRepository roles,
            UserRoleAssignmentRepository assignments,
            UserConsentRepository consents,
            SecureHashService hashService,
            OtpDeliveryGateway otpGateway,
            SecurityEventService events,
            PasswordService passwords,
            AuthSecurityProperties properties) {
        this.registrations = registrations;
        this.users = users;
        this.roles = roles;
        this.assignments = assignments;
        this.consents = consents;
        this.hashService = hashService;
        this.otpGateway = otpGateway;
        this.events = events;
        this.passwords = passwords;
        this.properties = properties;
    }

    @Override
    @Transactional
    public OtpChallengeResponse requestOtp(
            ConsumerRegistrationOtpRequest request, ClientRequestMetadata metadata) {
        String normalized = normalize(request.identifier(), request.channel());
        ensureIdentifierAvailable(normalized, request.channel());
        Instant windowStart = Instant.now().minusSeconds(properties.getOtpRequestWindowSeconds());
        long requests = registrations.countByNormalizedIdentifierAndIssuedAtAfter(normalized, windowStart);
        if (requests >= properties.getOtpMaximumRequestsPerWindow()) {
            log.warn("Consumer registration OTP rate limit reached identifier={} ip={}",
                    MaskingUtils.mask(request.identifier()), metadata.ipAddress());
            throw new RateLimitExceededException("Too many registration OTP requests. Try again later");
        }
        registrations.findAllByNormalizedIdentifierAndStatus(
                        normalized, ConsumerRegistrationStatus.OTP_PENDING)
                .forEach(existing -> existing.setStatus(ConsumerRegistrationStatus.CANCELLED));

        String otp = generateOtp();
        Instant now = Instant.now();
        HealthcareConsumerRegistration entity = new HealthcareConsumerRegistration();
        entity.setChannel(request.channel());
        entity.setIdentifier(request.identifier().trim());
        entity.setNormalizedIdentifier(normalized);
        entity.setDestinationMasked(MaskingUtils.mask(request.identifier()));
        entity.setOtpHash(hashService.hash(otp));
        entity.setIssuedAt(now);
        entity.setExpiresAt(now.plusSeconds(properties.getOtpTtlSeconds()));
        entity.setMaximumAttempts(properties.getOtpMaximumAttempts());
        entity.setStatus(ConsumerRegistrationStatus.OTP_PENDING);
        entity.setRequestIp(metadata.ipAddress());
        entity.setDeviceHash(metadata.deviceHash());
        entity = registrations.save(entity);

        otpGateway.send(new OtpDeliveryCommand(
                entity.getId(),
                null,
                null,
                null,
                OtpPurpose.HEALTHCARE_CONSUMER_REGISTRATION,
                request.channel(),
                request.identifier().trim(),
                null,
                otp,
                properties.getOtpTtlSeconds(),
                "en-IN"));
        events.record(null, SecurityEventType.CONSUMER_REGISTRATION_OTP_REQUESTED,
                SecurityEventSeverity.INFO, "Healthcare consumer registration OTP requested", metadata);
        log.info("Consumer registration OTP challenge created challengeId={} channel={} ip={}",
                entity.getId(), request.channel(), metadata.ipAddress());
        return new OtpChallengeResponse(entity.getId(), entity.getExpiresAt(), entity.getDestinationMasked());
    }

    @Override
    @Transactional(noRollbackFor = OtpValidationException.class)
    public RegistrationOtpVerifiedResponse verifyOtp(
            VerifyConsumerRegistrationOtpRequest request, ClientRequestMetadata metadata) {
        HealthcareConsumerRegistration entity = registrations.findById(request.challengeId())
                .orElseThrow(() -> new OtpValidationException("Registration OTP challenge is invalid"));
        Instant now = Instant.now();
        if (entity.getStatus() != ConsumerRegistrationStatus.OTP_PENDING) {
            throw new OtpValidationException("Registration OTP challenge is not active");
        }
        if (!entity.getExpiresAt().isAfter(now)) {
            entity.setStatus(ConsumerRegistrationStatus.EXPIRED);
            throw new OtpValidationException("Registration OTP has expired");
        }
        entity.setAttemptCount(entity.getAttemptCount() + 1);
        if (entity.getAttemptCount() > entity.getMaximumAttempts()) {
            entity.setStatus(ConsumerRegistrationStatus.FAILED);
            throw new OtpValidationException("Registration OTP attempt limit exceeded");
        }
        if (!hashService.matches(request.otp(), entity.getOtpHash())) {
            if (entity.getAttemptCount() >= entity.getMaximumAttempts()) {
                entity.setStatus(ConsumerRegistrationStatus.FAILED);
            }
            throw new OtpValidationException("Registration OTP is invalid");
        }
        String token = randomToken();
        entity.setVerifiedAt(now);
        entity.setRegistrationTokenHash(hashService.hash(token));
        entity.setRegistrationTokenExpiresAt(
                now.plus(properties.getRegistrationTokenMinutes(), ChronoUnit.MINUTES));
        entity.setStatus(ConsumerRegistrationStatus.OTP_VERIFIED);
        events.record(null, SecurityEventType.CONSUMER_REGISTRATION_OTP_VERIFIED,
                SecurityEventSeverity.INFO, "Healthcare consumer registration OTP verified", metadata);
        log.info("Consumer registration OTP verified challengeId={}", entity.getId());
        return new RegistrationOtpVerifiedResponse(
                entity.getId(), token, entity.getRegistrationTokenExpiresAt(),
                "COMPLETE_HEALTHCARE_USER_CONSUMER_REGISTRATION");
    }

    @Override
    @Transactional
    public ConsumerRegistrationResponse complete(
            CompleteConsumerRegistrationRequest request, ClientRequestMetadata metadata) {
        if (!request.acceptedTerms() || !request.acceptedPrivacyPolicy()) {
            throw new InvalidRequestException("Terms of use and privacy policy must be accepted");
        }
        if (!request.password().equals(request.confirmPassword())) {
            throw new InvalidRequestException("Password and confirmation do not match");
        }
        HealthcareConsumerRegistration registration = registrations
                .findByRegistrationTokenHash(hashService.hash(request.registrationToken()))
                .orElseThrow(() -> new InvalidTokenException("Registration token is invalid"));
        Instant now = Instant.now();
        if (registration.getStatus() != ConsumerRegistrationStatus.OTP_VERIFIED
                || registration.getRegistrationTokenExpiresAt() == null
                || !registration.getRegistrationTokenExpiresAt().isAfter(now)) {
            throw new InvalidTokenException("Registration token is expired or already used");
        }

        RegistrationContacts contacts = resolveContacts(registration, request);
        String username = IdentityNormalizer.username(request.username());
        if (users.existsByNormalizedUsername(username)) {
            throw new ConflictException("Username already exists");
        }
        // Only other patient accounts count: a doctor or nurse may also have a patient account with the same contacts.
        if (users.emailTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.PATIENT, contacts.normalizedEmail())) {
            throw new ConflictException("A Swastya account already uses this email. Please sign in instead.");
        }
        if (users.mobileTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.PATIENT, contacts.normalizedMobile())) {
            throw new ConflictException("A Swastya account already uses this mobile number. Please sign in instead.");
        }

        UserAccount user = new UserAccount();
        user.setUsername(request.username().trim());
        user.setNormalizedUsername(username);
        user.setDisplayName(displayName(request));
        user.setEmail(contacts.email());
        user.setNormalizedEmail(contacts.normalizedEmail());
        user.setMobileNumber(contacts.mobile());
        user.setNormalizedMobile(contacts.normalizedMobile());
        user.setUserType(UserType.HEALTHCARE_USER_CONSUMER);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setOtpLoginEnabled(true);
        user.setPasswordLoginEnabled(true);
        user.setFirstLoginSetupRequired(false);
        user.setEmailVerified(contacts.emailVerified());
        user.setMobileVerified(contacts.mobileVerified());
        user.setEmailVerifiedAt(contacts.emailVerified() ? now : null);
        user.setMobileVerifiedAt(contacts.mobileVerified() ? now : null);
        user.setRegisteredAt(now);
        user = users.save(user);
        passwords.setInitialPassword(user, request.password(), user.getId());

        Role role = roles.findByCodeIgnoreCase(CONSUMER_ROLE_CODE)
                .orElseThrow(() -> new SecurityConfigurationException(
                        "System role HEALTHCARE_USER_CONSUMER is missing"));
        UserRoleAssignment assignment = new UserRoleAssignment();
        assignment.setUserAccountId(user.getId());
        assignment.setRoleId(role.getId());
        assignment.setEffectiveFrom(now);
        assignment.setStatus(AssignmentStatus.ACTIVE);
        assignment.setAssignedBy(user.getId());
        assignment.setCreatedBy(user.getId());
        assignments.save(assignment);

        recordConsent(user, ConsentType.TERMS_OF_USE, request.termsVersion(), metadata);
        recordConsent(user, ConsentType.PRIVACY_POLICY, request.privacyPolicyVersion(), metadata);

        registration.setFirstName(request.firstName().trim());
        registration.setMiddleName(trimToNull(request.middleName()));
        registration.setLastName(request.lastName().trim());
        registration.setDateOfBirth(request.dateOfBirth());
        registration.setGender(request.gender());
        registration.setPreferredLanguage(request.preferredLanguage());
        registration.setTimezone(request.timezone());
        registration.setResultingUserAccountId(user.getId());
        registration.setCompletedAt(now);
        registration.setStatus(ConsumerRegistrationStatus.COMPLETED);

        events.record(user.getId(), SecurityEventType.CONSUMER_REGISTRATION_COMPLETED,
                SecurityEventSeverity.INFO,
                "Healthcare consumer self-registration completed with one verified and one pending contact",
                metadata);
        log.info("Healthcare consumer registered userId={} challengeId={} emailVerified={} mobileVerified={}",
                user.getId(), registration.getId(), user.isEmailVerified(), user.isMobileVerified());
        return new ConsumerRegistrationResponse(
                user.getId(), user.getUsername(), user.getDisplayName(), user.getUserType(),
                user.getAccountStatus(),
                "LOGIN_WITH_PASSWORD_OR_OTP");
    }

    private void ensureIdentifierAvailable(String normalized, DeliveryChannel channel) {
        boolean exists = channel == DeliveryChannel.EMAIL
                ? users.emailTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.PATIENT, normalized)
                : users.mobileTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.PATIENT, normalized);
        if (exists) {
            throw new ConflictException("A Swastya account already exists for this contact. Please sign in, or use Forgot password.");
        }
    }

    private String normalize(String identifier, DeliveryChannel channel) {
        String normalized = channel == DeliveryChannel.EMAIL
                ? IdentityNormalizer.email(identifier)
                : IdentityNormalizer.mobile(identifier);
        if (normalized == null) {
            throw new InvalidRequestException("A valid registration identifier is required");
        }
        if (channel == DeliveryChannel.EMAIL && !normalized.contains("@")) {
            throw new InvalidRequestException("A valid email address is required for EMAIL registration");
        }
        if (channel == DeliveryChannel.SMS && !normalized.matches("^[+]?[0-9]{8,15}$")) {
            throw new InvalidRequestException("A valid mobile number is required for SMS registration");
        }
        return normalized;
    }

    private RegistrationContacts resolveContacts(
            HealthcareConsumerRegistration registration,
            CompleteConsumerRegistrationRequest request) {
        if (registration.getChannel() == DeliveryChannel.SMS) {
            validateOptionalPrimaryMobile(registration, request.mobileNumber());
            String email = IdentityNormalizer.email(request.email());
            if (email == null || !email.contains("@")) {
                throw new InvalidRequestException(
                        "Email address is required when registration was verified using mobile OTP");
            }
            return new RegistrationContacts(
                    request.email().trim(),
                    email,
                    registration.getIdentifier(),
                    registration.getNormalizedIdentifier(),
                    false,
                    true);
        }

        validateOptionalPrimaryEmail(registration, request.email());
        String mobile = IdentityNormalizer.mobile(request.mobileNumber());
        if (mobile == null || !mobile.matches("^[+]?[0-9]{8,15}$")) {
            throw new InvalidRequestException(
                    "Mobile number is required when registration was verified using email OTP");
        }
        return new RegistrationContacts(
                registration.getIdentifier(),
                registration.getNormalizedIdentifier(),
                request.mobileNumber().trim(),
                mobile,
                true,
                false);
    }

    private void validateOptionalPrimaryMobile(
            HealthcareConsumerRegistration registration, String suppliedMobile) {
        if (suppliedMobile == null || suppliedMobile.isBlank()) {
            return;
        }
        String normalized = IdentityNormalizer.mobile(suppliedMobile);
        if (!registration.getNormalizedIdentifier().equals(normalized)) {
            throw new InvalidRequestException(
                    "The verified mobile number cannot be replaced during registration completion");
        }
    }

    private void validateOptionalPrimaryEmail(
            HealthcareConsumerRegistration registration, String suppliedEmail) {
        if (suppliedEmail == null || suppliedEmail.isBlank()) {
            return;
        }
        String normalized = IdentityNormalizer.email(suppliedEmail);
        if (!registration.getNormalizedIdentifier().equals(normalized)) {
            throw new InvalidRequestException(
                    "The verified email address cannot be replaced during registration completion");
        }
    }

    private record RegistrationContacts(
            String email,
            String normalizedEmail,
            String mobile,
            String normalizedMobile,
            boolean emailVerified,
            boolean mobileVerified) { }

    private void recordConsent(
            UserAccount user, ConsentType type, String version, ClientRequestMetadata metadata) {
        UserConsent consent = new UserConsent();
        consent.setUserAccountId(user.getId());
        consent.setConsentType(type);
        consent.setConsentVersion(version);
        consent.setConsentTextHash(hashService.hash(type.name() + ":" + version));
        consent.setGrantedAt(Instant.now());
        consent.setStatus(ConsentStatus.GRANTED);
        consent.setIpAddress(metadata.ipAddress());
        consent.setDeviceHash(metadata.deviceHash());
        consent.setCreatedBy(user.getId());
        consents.save(consent);
        events.record(user.getId(), SecurityEventType.CONSENT_RECORDED,
                SecurityEventSeverity.INFO, type + " consent recorded", metadata);
    }

    private String displayName(CompleteConsumerRegistrationRequest request) {
        String middle = trimToNull(request.middleName());
        return middle == null
                ? request.firstName().trim() + " " + request.lastName().trim()
                : request.firstName().trim() + " " + middle + " " + request.lastName().trim();
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String generateOtp() {
        int bound = (int) Math.pow(10, properties.getOtpLength());
        return String.format("%0" + properties.getOtpLength() + "d", random.nextInt(bound));
    }

    private String randomToken() {
        byte[] bytes = new byte[48];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
