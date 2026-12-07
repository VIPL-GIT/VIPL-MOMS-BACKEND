package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.request.*;
import com.tattvamedha.moms.auth.dto.response.ContactChangeResponse;
import com.tattvamedha.moms.auth.entity.*;
import com.tattvamedha.moms.auth.entity.enums.*;
import com.tattvamedha.moms.auth.exception.*;
import com.tattvamedha.moms.auth.repository.*;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.security.SecureHashService;
import com.tattvamedha.moms.auth.service.*;
import com.tattvamedha.moms.auth.service.gateway.OtpDeliveryGateway;
import com.tattvamedha.moms.auth.service.gateway.command.OtpDeliveryCommand;
import com.tattvamedha.moms.auth.util.IdentityNormalizer;
import com.tattvamedha.moms.auth.util.MaskingUtils;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContactChangeServiceImpl implements ContactChangeService {
    private static final Logger log = LoggerFactory.getLogger(ContactChangeServiceImpl.class);
    private final UserAccountRepository users; private final ContactChangeChallengeRepository changes;
    private final ContactVerificationHistoryRepository history; private final SecureHashService hash;
    private final OtpDeliveryGateway otp; private final TokenSessionService sessions;
    private final SecurityEventService events; private final AuthSecurityProperties properties;
    private final SecureRandom random = new SecureRandom();
    public ContactChangeServiceImpl(UserAccountRepository users, ContactChangeChallengeRepository changes,
            ContactVerificationHistoryRepository history, SecureHashService hash, OtpDeliveryGateway otp,
            TokenSessionService sessions, SecurityEventService events, AuthSecurityProperties properties) {
        this.users=users; this.changes=changes; this.history=history; this.hash=hash; this.otp=otp;
        this.sessions=sessions; this.events=events; this.properties=properties;
    }

    @Override @Transactional
    public ContactChangeResponse requestSelf(UUID userId, RequestSelfContactChangeRequest request, ClientRequestMetadata metadata) {
        UserAccount user = user(userId); ensureContactChannel(request.channel());
        String normalizedNew = normalize(request.channel(), request.newValue()); ensureAvailable(userId, request.channel(), normalizedNew);
        DeliveryChannel oldChannel = selectOldVerificationChannel(user, request.oldVerificationChannel());
        String oldDestination = destination(user, oldChannel); String code = code(); Instant now = Instant.now();
        cancelOpen(userId);
        ContactChangeChallenge change = base(user, userId, ContactChangeMode.SELF_SERVICE, request.channel(),
                request.newValue(), normalizedNew, metadata, null, null);
        change.setOldVerificationChannel(oldChannel); change.setOldContactMasked(MaskingUtils.mask(oldDestination));
        change.setOldContactHash(hash.hash(oldDestination)); change.setOldOtpHash(hash.hash(code));
        change.setStatus(ContactChangeStatus.OLD_CONTACT_PENDING); change = changes.save(change);
        send(change, oldChannel, oldDestination, OtpPurpose.CONTACT_CHANGE_OLD, code);
        events.record(userId, SecurityEventType.CONTACT_CHANGE_REQUESTED, SecurityEventSeverity.WARNING,
                request.channel() + " change requested with old-contact verification", metadata);
        return response(change, "VERIFY_OLD_CONTACT", "OTP sent to the existing verified contact");
    }

    @Override @Transactional(noRollbackFor = OtpValidationException.class)
    public ContactChangeResponse verifyOld(UUID userId, VerifyContactChangeOtpRequest request, ClientRequestMetadata metadata) {
        ContactChangeChallenge change = owned(request.challengeId(), userId);
        if (change.getMode()!=ContactChangeMode.SELF_SERVICE || change.getStatus()!=ContactChangeStatus.OLD_CONTACT_PENDING)
            throw new OtpValidationException("Contact change is not waiting for old-contact verification");
        validateDeviceExpiryAttempts(change, metadata); verifyCode(change, request.otp(), change.getOldOtpHash());
        UserAccount user = user(userId); String current = destination(user, change.getOldVerificationChannel());
        if (change.getOldContactHash()==null || !hash.matches(current, change.getOldContactHash()))
            throw new OtpValidationException("Existing contact changed after the request");
        change.setOldVerifiedAt(Instant.now()); change.setStatus(ContactChangeStatus.NEW_CONTACT_PENDING);
        String nextCode=code(); change.setNewOtpHash(hash.hash(nextCode)); change.setAttemptCount(0);
        change.setExpiresAt(Instant.now().plusSeconds(properties.getOtpTtlSeconds()));
        send(change, change.getChannel(), change.getNewContactValue(), OtpPurpose.CONTACT_CHANGE_NEW, nextCode);
        events.record(userId, SecurityEventType.CONTACT_CHANGE_OLD_VERIFIED, SecurityEventSeverity.INFO,
                "Old contact verified; OTP sent to new " + change.getChannel(), metadata);
        return response(change, "VERIFY_NEW_CONTACT", "Old contact verified. OTP sent to the new contact");
    }

    @Override @Transactional(noRollbackFor = OtpValidationException.class)
    public ContactChangeResponse verifyNew(UUID userId, VerifyContactChangeOtpRequest request,
            UUID currentSessionId, ClientRequestMetadata metadata) {
        ContactChangeChallenge change = owned(request.challengeId(), userId);
        if (change.getMode()!=ContactChangeMode.SELF_SERVICE || change.getStatus()!=ContactChangeStatus.NEW_CONTACT_PENDING)
            throw new OtpValidationException("Contact change is not waiting for new-contact verification");
        validateDeviceExpiryAttempts(change, metadata); verifyCode(change, request.otp(), change.getNewOtpHash());
        apply(change, user(userId), userId, false, metadata);
        sessions.revokeAllForUserExcept(userId, currentSessionId, "Contact changed; other sessions revoked", metadata);
        return response(change, "COMPLETED", "Contact changed and verified successfully");
    }

    @Override @Transactional
    public ContactChangeResponse requestAdmin(UUID actorId, UUID targetUserId, AdminContactChangeRequest request,
            ClientRequestMetadata metadata) {
        UserAccount actor=user(actorId), target=user(targetUserId); assertAdminScope(actor,target); ensureContactChannel(request.channel());
        String normalized=normalize(request.channel(),request.newValue()); ensureAvailable(targetUserId,request.channel(),normalized);
        ContactChangeMode mode=isPlatformScope(actor)?ContactChangeMode.PRIME_ADMIN_ASSISTED:ContactChangeMode.HOSPITAL_ADMIN_ASSISTED;
        ContactChangeChallenge change=base(target,actorId,mode,request.channel(),request.newValue(),normalized,metadata,
                request.reason(),null); String value=code(); change.setNewOtpHash(hash.hash(value));
        change.setStatus(ContactChangeStatus.NEW_CONTACT_PENDING); change=changes.save(change);
        send(change,request.channel(),request.newValue(),OtpPurpose.CONTACT_CHANGE_NEW,value);
        events.record(targetUserId, SecurityEventType.CONTACT_CHANGE_ADMIN_ASSISTED, SecurityEventSeverity.WARNING,
                "Administrator-assisted contact change requested by " + actorId + ". Reason: " + request.reason(), metadata);
        return response(change,"VERIFY_NEW_CONTACT","OTP sent to the new contact; old-contact OTP is not required for approved admin recovery");
    }

    @Override @Transactional(noRollbackFor = OtpValidationException.class)
    public ContactChangeResponse verifyAdmin(UUID actorId, UUID targetUserId, VerifyContactChangeOtpRequest request,
            ClientRequestMetadata metadata) {
        UserAccount actor=user(actorId), target=user(targetUserId); assertAdminScope(actor,target);
        ContactChangeChallenge change=changes.findById(request.challengeId())
                .orElseThrow(() -> new OtpValidationException("Contact change challenge is invalid"));
        if (!targetUserId.equals(change.getUserAccountId()) || !actorId.equals(change.getInitiatedByUserId())
                || change.getMode()==ContactChangeMode.SELF_SERVICE || change.getStatus()!=ContactChangeStatus.NEW_CONTACT_PENDING)
            throw new OtpValidationException("Administrator contact change challenge is invalid");
        validateExpiryAttempts(change); verifyCode(change,request.otp(),change.getNewOtpHash());
        apply(change,target,actorId,true,metadata);
        sessions.revokeAllForUser(targetUserId,"Administrator changed a verified contact",metadata);
        return response(change,"COMPLETED","Administrator-assisted contact change completed");
    }

    @Override @Transactional
    public ContactChangeResponse emergencyOverride(UUID actorId, UUID targetUserId, EmergencyContactOverrideRequest request,
            ClientRequestMetadata metadata) {
        UserAccount actor=user(actorId), target=user(targetUserId);
        if (!actor.isPrimeSuperAdmin()) throw new AccessPolicyViolationException("Only the prime super administrator may use emergency override");
        if (!request.emergencyOverride()) throw new InvalidRequestException("emergencyOverride must be explicitly true");
        ensureContactChannel(request.channel()); String normalized=normalize(request.channel(),request.newValue());
        ensureAvailable(targetUserId,request.channel(),normalized);
        ContactChangeChallenge change=base(target,actorId,ContactChangeMode.PRIME_ADMIN_EMERGENCY_OVERRIDE,
                request.channel(),request.newValue(),normalized,metadata,request.reason(),request.referenceNumber());
        change.setStatus(ContactChangeStatus.EMERGENCY_COMPLETED); change.setCompletedAt(Instant.now()); change=changes.save(change);
        applyValue(change,target); target.setUpdatedBy(actorId); users.save(target); recordHistory(change,actorId,true,metadata);
        sessions.revokeAllForUser(targetUserId,"Prime administrator emergency contact override",metadata);
        events.record(targetUserId,SecurityEventType.CONTACT_CHANGE_EMERGENCY_OVERRIDE,SecurityEventSeverity.CRITICAL,
                "Prime-admin emergency contact override reference="+request.referenceNumber()+" reason="+request.reason(),metadata);
        return response(change,"COMPLETED","Emergency contact override completed and all sessions revoked");
    }

    private ContactChangeChallenge base(UserAccount target, UUID actorId, ContactChangeMode mode, DeliveryChannel channel,
            String rawNew, String normalized, ClientRequestMetadata metadata, String reason, String reference) {
        ContactChangeChallenge c=new ContactChangeChallenge(); c.setUserAccountId(target.getId()); c.setInitiatedByUserId(actorId);
        c.setHospitalId(target.getPrimaryHospitalId()); c.setMode(mode); c.setChannel(channel); c.setNewContactValue(rawNew.trim());
        c.setNormalizedNewContact(normalized); c.setNewContactMasked(MaskingUtils.mask(rawNew)); c.setExpiresAt(Instant.now().plusSeconds(properties.getOtpTtlSeconds()));
        c.setMaximumAttempts(properties.getOtpMaximumAttempts()); c.setDeviceHash(metadata.deviceHash()); c.setRequestIp(metadata.ipAddress());
        c.setReason(reason); c.setReferenceNumber(reference); c.setCreatedBy(actorId); return c;
    }
    private void send(ContactChangeChallenge c, DeliveryChannel channel, String destination, OtpPurpose purpose, String value) {
        UserAccount target=user(c.getUserAccountId());
        otp.send(new OtpDeliveryCommand(c.getId(),target.getId(),target.getOrganizationId(),target.getPrimaryHospitalId(),
                purpose,channel,destination,target.getDisplayName(),value,properties.getOtpTtlSeconds(),"en-IN"));
    }
    private void apply(ContactChangeChallenge change, UserAccount target, UUID actorId, boolean admin, ClientRequestMetadata metadata) {
        change.setNewVerifiedAt(Instant.now()); change.setStatus(ContactChangeStatus.COMPLETED); change.setCompletedAt(Instant.now());
        applyValue(change,target); target.setUpdatedBy(actorId); users.save(target); recordHistory(change,actorId,admin,metadata);
        events.record(target.getId(),SecurityEventType.CONTACT_CHANGE_COMPLETED,SecurityEventSeverity.WARNING,
                change.getChannel()+" changed and verified"+(admin?" by administrator":""),metadata);
    }
    private void applyValue(ContactChangeChallenge c, UserAccount u) {
        Instant now=Instant.now();
        if(c.getChannel()==DeliveryChannel.EMAIL){u.setEmail(c.getNewContactValue());u.setNormalizedEmail(c.getNormalizedNewContact());u.setEmailVerified(true);u.setEmailVerifiedAt(now);}
        else{u.setMobileNumber(c.getNewContactValue());u.setNormalizedMobile(c.getNormalizedNewContact());u.setMobileVerified(true);u.setMobileVerifiedAt(now);}
    }
    private void recordHistory(ContactChangeChallenge c,UUID actor,boolean admin,ClientRequestMetadata metadata){
        ContactVerificationHistory h=new ContactVerificationHistory();h.setUserAccountId(c.getUserAccountId());h.setChannel(c.getChannel());
        h.setMaskedContact(c.getNewContactMasked());h.setVerificationPurpose("CONTACT_CHANGE");
        h.setVerificationMethod(c.getMode()==ContactChangeMode.PRIME_ADMIN_EMERGENCY_OVERRIDE?"PRIME_ADMIN_EMERGENCY_OVERRIDE":"OTP");
        h.setVerifiedAt(Instant.now());h.setPerformedByUserId(actor);h.setAdminAssisted(admin);h.setHospitalId(c.getHospitalId());h.setCorrelationId(metadata.correlationId());h.setCreatedBy(actor);history.save(h);
    }
    private void validateDeviceExpiryAttempts(ContactChangeChallenge c,ClientRequestMetadata metadata){
        if(c.getDeviceHash()!=null&&!Objects.equals(c.getDeviceHash(),metadata.deviceHash()))throw new OtpValidationException("Contact change must continue from the requesting device"); validateExpiryAttempts(c);
    }
    private void validateExpiryAttempts(ContactChangeChallenge c){if(c.expired(Instant.now())){c.setStatus(ContactChangeStatus.EXPIRED);throw new OtpValidationException("Contact change OTP has expired");}c.incrementAttempt();if(c.getAttemptCount()>c.getMaximumAttempts()){c.setStatus(ContactChangeStatus.FAILED);throw new OtpValidationException("Contact change OTP attempt limit exceeded");}}
    private void verifyCode(ContactChangeChallenge c,String raw,String expected){if(expected==null||!hash.matches(raw,expected)){if(c.getAttemptCount()>=c.getMaximumAttempts())c.setStatus(ContactChangeStatus.FAILED);throw new OtpValidationException("Contact change OTP is invalid");}}
    private ContactChangeChallenge owned(UUID id,UUID userId){ContactChangeChallenge c=changes.findById(id).orElseThrow(()->new OtpValidationException("Contact change challenge is invalid"));if(!userId.equals(c.getUserAccountId()))throw new OtpValidationException("Contact change challenge does not belong to this account");return c;}
    private UserAccount user(UUID id){return users.findById(id).orElseThrow(()->new ResourceNotFoundException("User account not found"));}
    private void assertAdminScope(UserAccount actor,UserAccount target){if(isPlatformScope(actor))return;if(target.isPrimeSuperAdmin())throw new AccessPolicyViolationException("Hospital administrators cannot manage the prime super administrator");if(actor.getPrimaryHospitalId()==null||!actor.getPrimaryHospitalId().equals(target.getPrimaryHospitalId()))throw new AccessPolicyViolationException("Target user is outside the administrator hospital scope");}
    private boolean isPlatformScope(UserAccount actor){return actor.isPrimeSuperAdmin()||actor.getUserType()==UserType.PLATFORM_ADMIN;}
    private void ensureContactChannel(DeliveryChannel c){if(c!=DeliveryChannel.EMAIL&&c!=DeliveryChannel.SMS)throw new InvalidRequestException("Only EMAIL and SMS contacts can be changed");}
    private String normalize(DeliveryChannel c,String v){String n=c==DeliveryChannel.EMAIL?IdentityNormalizer.email(v):IdentityNormalizer.mobile(v);if(n==null)throw new InvalidRequestException("A valid new contact is required");return n;}
    private void ensureAvailable(UUID target,DeliveryChannel c,String n){com.tattvamedha.moms.auth.entity.enums.AccountKind kind=com.tattvamedha.moms.auth.entity.enums.AccountKind.of(user(target).getUserType());UserAccount existing=(c==DeliveryChannel.EMAIL?users.findByEmail(kind,n):users.findByMobile(kind,n)).orElse(null);if(existing!=null&&!existing.getId().equals(target))throw new ConflictException("The new contact already belongs to another account");}
    private DeliveryChannel selectOldVerificationChannel(UserAccount u,DeliveryChannel requested){if(requested!=null){ensureContactChannel(requested);if(verified(u,requested))return requested;throw new ContactNotVerifiedException(requested+" is not verified");}if(u.isMobileVerified()&&u.getMobileNumber()!=null)return DeliveryChannel.SMS;if(u.isEmailVerified()&&u.getEmail()!=null)return DeliveryChannel.EMAIL;throw new ContactNotVerifiedException("No verified old contact is available");}
    private boolean verified(UserAccount u,DeliveryChannel c){return c==DeliveryChannel.EMAIL?u.isEmailVerified():u.isMobileVerified();}
    private String destination(UserAccount u,DeliveryChannel c){String value=c==DeliveryChannel.EMAIL?u.getEmail():u.getMobileNumber();if(value==null||value.isBlank())throw new InvalidRequestException("Selected contact is unavailable");return value;}
    private void cancelOpen(UUID userId){for(ContactChangeStatus status:new ContactChangeStatus[]{ContactChangeStatus.OLD_CONTACT_PENDING,ContactChangeStatus.NEW_CONTACT_PENDING})changes.findAllByUserAccountIdAndStatus(userId,status).forEach(c->c.setStatus(ContactChangeStatus.CANCELLED));}
    private String code(){int bound=(int)Math.pow(10,properties.getOtpLength());return String.format("%0"+properties.getOtpLength()+"d",random.nextInt(bound));}
    private ContactChangeResponse response(ContactChangeChallenge c,String next,String message){return new ContactChangeResponse(c.getId(),c.getUserAccountId(),c.getChannel(),c.getMode(),c.getStatus(),c.getOldContactMasked(),c.getNewContactMasked(),c.getExpiresAt(),next,message);}
}
