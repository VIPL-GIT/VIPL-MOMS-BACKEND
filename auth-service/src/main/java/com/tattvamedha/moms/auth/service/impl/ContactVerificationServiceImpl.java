package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.request.RequestContactVerificationOtpRequest;
import com.tattvamedha.moms.auth.dto.request.VerifyContactVerificationOtpRequest;
import com.tattvamedha.moms.auth.dto.response.ContactVerificationResponse;
import com.tattvamedha.moms.auth.dto.response.OtpChallengeResponse;
import com.tattvamedha.moms.auth.entity.OtpChallenge;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.ChallengeStatus;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.exception.ConflictException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.OtpValidationException;
import com.tattvamedha.moms.auth.exception.RateLimitExceededException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.repository.OtpChallengeRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.security.SecureHashService;
import com.tattvamedha.moms.auth.service.ContactVerificationService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.UserIdentityService;
import com.tattvamedha.moms.auth.service.gateway.OtpDeliveryGateway;
import com.tattvamedha.moms.auth.service.gateway.command.OtpDeliveryCommand;
import com.tattvamedha.moms.auth.util.MaskingUtils;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContactVerificationServiceImpl implements ContactVerificationService {
    private static final Logger log = LoggerFactory.getLogger(ContactVerificationServiceImpl.class);

    private final UserAccountRepository users;
    private final OtpChallengeRepository challenges;
    private final UserIdentityService identities;
    private final SecureHashService hashService;
    private final OtpDeliveryGateway otpGateway;
    private final SecurityEventService events;
    private final AuthSecurityProperties properties;
    private final SecureRandom random = new SecureRandom();

    public ContactVerificationServiceImpl(
            UserAccountRepository users,
            OtpChallengeRepository challenges,
            UserIdentityService identities,
            SecureHashService hashService,
            OtpDeliveryGateway otpGateway,
            SecurityEventService events,
            AuthSecurityProperties properties) {
        this.users = users;
        this.challenges = challenges;
        this.identities = identities;
        this.hashService = hashService;
        this.otpGateway = otpGateway;
        this.events = events;
        this.properties = properties;
    }

    @Override
    @Transactional
    public OtpChallengeResponse request(
            UUID userId,
            RequestContactVerificationOtpRequest request,
            ClientRequestMetadata metadata) {
        UserAccount user = user(userId);
        identities.ensureActiveLoginAllowed(user);
        DeliveryChannel channel = request.channel();
        ensureSupported(channel);
        ensureNotVerified(user, channel);
        String destination = identities.destination(user, channel);

        Instant windowStart = Instant.now().minusSeconds(properties.getOtpRequestWindowSeconds());
        long recent = challenges.countByUserAccountIdAndIssuedAtAfter(userId, windowStart);
        if (recent >= properties.getOtpMaximumRequestsPerWindow()) {
            throw new RateLimitExceededException("Too many contact verification OTP requests. Try again later");
        }

        OtpPurpose purpose = purpose(channel);
        challenges.findAllByUserAccountIdAndPurposeAndStatus(userId, purpose, ChallengeStatus.PENDING)
                .forEach(existing -> existing.setStatus(ChallengeStatus.CANCELLED));

        String otp = generateOtp();
        Instant now = Instant.now();
        OtpChallenge challenge = new OtpChallenge();
        challenge.setUserAccountId(userId);
        challenge.setChannel(channel);
        challenge.setPurpose(purpose);
        challenge.setDestinationMasked(MaskingUtils.mask(destination));
        challenge.setDestinationHash(hashService.hash(destination));
        challenge.setCodeHash(hashService.hash(otp));
        challenge.setIssuedAt(now);
        challenge.setExpiresAt(now.plusSeconds(properties.getOtpTtlSeconds()));
        challenge.setMaximumAttempts(properties.getOtpMaximumAttempts());
        challenge.setStatus(ChallengeStatus.PENDING);
        challenge.setRequestIp(metadata.ipAddress());
        challenge.setDeviceHash(metadata.deviceHash());
        challenge = challenges.save(challenge);

        otpGateway.send(new OtpDeliveryCommand(
                challenge.getId(),
                user.getId(),
                user.getOrganizationId(),
                user.getPrimaryHospitalId(),
                purpose,
                channel,
                destination,
                user.getDisplayName(),
                otp,
                properties.getOtpTtlSeconds(),
                "en-IN"));

        events.record(userId, SecurityEventType.CONTACT_VERIFICATION_OTP_REQUESTED,
                SecurityEventSeverity.INFO, channel + " verification OTP requested", metadata);
        log.info("Contact verification OTP issued userId={} challengeId={} channel={}",
                userId, challenge.getId(), channel);
        return new OtpChallengeResponse(
                challenge.getId(), challenge.getExpiresAt(), challenge.getDestinationMasked());
    }

    @Override
    @Transactional(noRollbackFor = OtpValidationException.class)
    public ContactVerificationResponse verify(
            UUID userId,
            VerifyContactVerificationOtpRequest request,
            ClientRequestMetadata metadata) {
        OtpChallenge challenge = challenges.findById(request.challengeId())
                .orElseThrow(() -> new OtpValidationException("Contact verification challenge is invalid"));
        if (!userId.equals(challenge.getUserAccountId())) {
            throw new OtpValidationException("Contact verification challenge does not belong to this account");
        }
        if (challenge.getPurpose() != OtpPurpose.EMAIL_VERIFICATION
                && challenge.getPurpose() != OtpPurpose.MOBILE_VERIFICATION) {
            throw new OtpValidationException("OTP challenge is not valid for contact verification");
        }
        if ((challenge.getPurpose() == OtpPurpose.EMAIL_VERIFICATION
                && challenge.getChannel() != DeliveryChannel.EMAIL)
                || (challenge.getPurpose() == OtpPurpose.MOBILE_VERIFICATION
                && challenge.getChannel() != DeliveryChannel.SMS)) {
            throw new OtpValidationException(
                    "Contact verification challenge channel does not match its purpose");
        }

        UserAccount user = user(userId);
        identities.ensureActiveLoginAllowed(user);
        String currentDestination = identities.destination(user, challenge.getChannel());
        if (challenge.getDestinationHash() == null
                || !hashService.matches(currentDestination, challenge.getDestinationHash())) {
            challenge.setStatus(ChallengeStatus.FAILED);
            throw new OtpValidationException(
                    "Contact value changed after OTP request. Request a new verification OTP");
        }

        Instant now = Instant.now();
        if (challenge.getDeviceHash() != null
                && !challenge.getDeviceHash().equals(metadata.deviceHash())) {
            throw new OtpValidationException(
                    "Contact verification OTP must be verified from the requesting device");
        }
        if (challenge.getStatus() != ChallengeStatus.PENDING || challenge.isExpired(now)) {
            challenge.setStatus(ChallengeStatus.EXPIRED);
            throw new OtpValidationException("Contact verification OTP has expired");
        }
        challenge.incrementAttempt();
        if (challenge.getAttemptCount() > challenge.getMaximumAttempts()) {
            challenge.setStatus(ChallengeStatus.FAILED);
            throw new OtpValidationException("Contact verification OTP attempt limit exceeded");
        }
        if (!hashService.matches(request.otp(), challenge.getCodeHash())) {
            if (challenge.getAttemptCount() >= challenge.getMaximumAttempts()) {
                challenge.setStatus(ChallengeStatus.FAILED);
            }
            throw new OtpValidationException("Contact verification OTP is invalid");
        }

        challenge.setStatus(ChallengeStatus.VERIFIED);
        challenge.setVerifiedAt(now);
        if (challenge.getChannel() == DeliveryChannel.EMAIL) {
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(now);
        } else {
            user.setMobileVerified(true);
            user.setMobileVerifiedAt(now);
        }
        users.save(user);
        events.record(userId, SecurityEventType.CONTACT_VERIFIED,
                SecurityEventSeverity.INFO, challenge.getChannel() + " contact verified", metadata);
        log.info("Contact verified userId={} channel={} challengeId={}",
                userId, challenge.getChannel(), challenge.getId());
        return new ContactVerificationResponse(
                challenge.getChannel(),
                challenge.getDestinationMasked(),
                true,
                now,
                challenge.getChannel() + " contact verified successfully");
    }

    private UserAccount user(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    private void ensureSupported(DeliveryChannel channel) {
        if (channel != DeliveryChannel.EMAIL && channel != DeliveryChannel.SMS) {
            throw new InvalidRequestException("Only EMAIL and SMS contacts can be verified");
        }
    }

    private void ensureNotVerified(UserAccount user, DeliveryChannel channel) {
        boolean verified = channel == DeliveryChannel.EMAIL
                ? user.isEmailVerified()
                : user.isMobileVerified();
        if (verified) {
            throw new ConflictException(channel + " contact is already verified");
        }
    }

    private OtpPurpose purpose(DeliveryChannel channel) {
        return channel == DeliveryChannel.EMAIL
                ? OtpPurpose.EMAIL_VERIFICATION
                : OtpPurpose.MOBILE_VERIFICATION;
    }

    private String generateOtp() {
        int bound = (int) Math.pow(10, properties.getOtpLength());
        return String.format("%0" + properties.getOtpLength() + "d", random.nextInt(bound));
    }
}
