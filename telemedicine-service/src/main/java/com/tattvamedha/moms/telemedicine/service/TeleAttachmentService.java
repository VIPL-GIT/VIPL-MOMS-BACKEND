package com.tattvamedha.moms.telemedicine.service;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.telemedicine.client.TeleFileClient;
import com.tattvamedha.moms.telemedicine.dto.ReferralDtos.AttachmentRequest;
import com.tattvamedha.moms.telemedicine.dto.ReferralDtos.AttachmentResponse;
import com.tattvamedha.moms.telemedicine.entity.TeleReferral;
import com.tattvamedha.moms.telemedicine.entity.TeleReferralAttachment;
import com.tattvamedha.moms.telemedicine.entity.enums.ReferralMode;
import com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus;
import com.tattvamedha.moms.telemedicine.repository.TeleReferralAttachmentRepository;
import com.tattvamedha.moms.telemedicine.repository.TeleReferralRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Store-and-forward: ECG tracings, X-ray and clinical photographs and reports sent with a referral, which the hub
 * specialist reviews later (with a finding per file) before advising. Files stay with the referral when it is
 * escalated, so the next hub sees them; only the referring facility and the hub currently holding it can open them.
 */
@Service
public class TeleAttachmentService {

    static final int MAX_FILES = 20;

    private final TeleReferralRepository referrals;
    private final TeleReferralAttachmentRepository attachments;
    private final TeleReferralService referralService;
    private final FileReferenceClient files;
    private final TeleFileClient fileContent;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final Clock clock;

    public TeleAttachmentService(TeleReferralRepository referrals, TeleReferralAttachmentRepository attachments,
                                 TeleReferralService referralService, FileReferenceClient files, TeleFileClient fileContent,
                                 ScopeResolver scopes, AuditPublisher audit, Clock clock) {
        this.referrals = referrals;
        this.attachments = attachments;
        this.referralService = referralService;
        this.files = files;
        this.fileContent = fileContent;
        this.scopes = scopes;
        this.audit = audit;
        this.clock = clock;
    }

    public record Download(byte[] bytes, String contentType, String filename) {
    }

    @Transactional
    public AttachmentResponse add(UUID referralId, AttachmentRequest req) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        TeleReferral r = lock(scope, referralId);
        String side = TeleReferralService.side(scope, r);
        TeleReferralService.requireOpen(r);
        if (r.getAttachmentCount() >= MAX_FILES) {
            throw new BusinessRuleException("TOO_MANY_FILES", "A referral can carry at most " + MAX_FILES + " files. Remove one first.");
        }
        if (attachments.existsByFileId(req.fileId())) {
            throw new BusinessRuleException("FILE_ALREADY_ATTACHED", "This file is already attached.");
        }
        if (req.capturedAt() != null && req.capturedAt().isAfter(clock.instant().plusSeconds(300))) {
            throw new BusinessRuleException("CAPTURED_IN_FUTURE", "The time the file was taken cannot be in the future.");
        }
        FileReferenceClient.FileRef ref = files.attach(scope, req.fileId(), TeleFileClient.CATEGORY, r.getId(), r.getPatientId());
        TeleReferralAttachment a = new TeleReferralAttachment();
        a.setTenantId(r.getTenantId());
        a.setReferralId(r.getId());
        a.setFileId(req.fileId());
        a.setKind(req.kind());
        a.setOriginalFilename(ref.originalFilename());
        a.setContentType(ref.contentType());
        a.setSizeBytes(ref.sizeBytes());
        a.setDescription(TeleReferralService.blankToNull(req.description()));
        a.setCapturedAt(req.capturedAt());
        a.setSide(side);
        a.setHospitalId(scope.hospitalId());
        a.setUploadedByStaffId(actor.staffId());
        a.setUploadedByName(ActorResolver.currentDisplayName());
        a = attachments.saveAndFlush(a);
        r.setAttachmentCount(r.getAttachmentCount() + 1);
        if (TeleReferralService.SPOKE.equals(side)) {
            r.setUnreviewedCount(r.getUnreviewedCount() + 1);
        }
        referralService.log(r, scope.hospitalId(), "FILE_ADDED", actor, label(a));
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TELE_FILE_ADDED", "TeleReferral", r.getId(),
                r.getPatientId(), "File attached to teleconsultation referral " + r.getReferralNumber() + ": " + a.getKind());
        return AttachmentResponse.of(a);
    }

    @Transactional(readOnly = true)
    public List<AttachmentResponse> list(UUID referralId) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = find(scope, referralId);
        TeleReferralService.side(scope, r);
        return attachments.findByReferralIdAndRemovedAtIsNullOrderByCreatedAtAsc(r.getId()).stream().map(AttachmentResponse::of).toList();
    }

    /** The file's bytes, for the referring facility or the hub holding the referral. Every opening is audited. */
    @Transactional
    public Download content(UUID referralId, UUID attachmentId) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = find(scope, referralId);
        TeleReferralService.side(scope, r);
        TeleReferralAttachment a = attachments.findByIdAndReferralIdAndRemovedAtIsNull(attachmentId, r.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File"));
        byte[] bytes = fileContent.content(r.getTenantId(), scope.hospitalId(), a.getFileId(), r.getId());
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "TELE_FILE_VIEWED", "TeleReferral", r.getId(),
                r.getPatientId(), "Teleconsultation referral file opened: " + label(a));
        return new Download(bytes, a.getContentType(), a.getOriginalFilename());
    }

    /** The hub specialist's finding on one file ("ECG: sinus rhythm, ST elevation V1–V4"). */
    @Transactional
    public AttachmentResponse review(UUID referralId, UUID attachmentId, String finding) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        TeleReferral r = referralService.lockAs(scope, referralId, TeleReferralService.HUB);
        if (r.getStatus() == TeleReferralStatus.REQUESTED && r.getMode() == ReferralMode.ASYNC) {
            referralService.assign(scope, actor, r, null);   // reviewing a written referral takes it, like advising does
        } else if (r.getStatus() != TeleReferralStatus.ACCEPTED) {
            throw new InvalidStateTransitionException("REFERRAL_NOT_ACCEPTED", "Accept the referral before reviewing its files.");
        }
        TeleReferralService.requireAssigned(actor, r);
        TeleReferralAttachment a = attachments.findByIdAndReferralIdAndRemovedAtIsNull(attachmentId, r.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File"));
        if (a.getReviewedAt() == null && TeleReferralService.SPOKE.equals(a.getSide())) {
            r.setUnreviewedCount(Math.max(0, r.getUnreviewedCount() - 1));
        }
        a.setFinding(finding.trim());
        a.setReviewedAt(clock.instant());
        a.setReviewedByStaffId(actor.staffId());
        a.setReviewedByName(ActorResolver.currentDisplayName());
        referralService.log(r, scope.hospitalId(), "FILE_REVIEWED", actor, label(a));
        return AttachmentResponse.of(a);
    }

    /** The side that sent a file may take it back while the referral is open and before the specialist reviewed it. */
    @Transactional
    public void remove(UUID referralId, UUID attachmentId) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = lock(scope, referralId);
        String side = TeleReferralService.side(scope, r);
        TeleReferralService.requireOpen(r);
        TeleReferralAttachment a = attachments.findByIdAndReferralIdAndRemovedAtIsNull(attachmentId, r.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File"));
        if (!side.equals(a.getSide())) {
            throw new ScopeViolationException("NOT_YOUR_FILE", "Only the facility that sent this file can remove it.");
        }
        if (a.getReviewedAt() != null) {
            throw new InvalidStateTransitionException("FILE_REVIEWED", "The specialist has reviewed this file; it stays with the referral.");
        }
        a.setRemovedAt(clock.instant());
        r.setAttachmentCount(Math.max(0, r.getAttachmentCount() - 1));
        if (TeleReferralService.SPOKE.equals(a.getSide())) {
            r.setUnreviewedCount(Math.max(0, r.getUnreviewedCount() - 1));
        }
        files.retire(scope, a.getFileId(), r.getId());
        referralService.log(r, scope.hospitalId(), "FILE_REMOVED", scope.actor(), label(a));
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TELE_FILE_REMOVED", "TeleReferral", r.getId(),
                r.getPatientId(), "File removed from teleconsultation referral " + r.getReferralNumber() + ": " + a.getKind());
    }

    private TeleReferral lock(Scope scope, UUID id) {
        return referrals.lock(id, scope.tenantId()).orElseThrow(() -> new ResourceNotFoundException("Referral"));
    }

    private TeleReferral find(Scope scope, UUID id) {
        return referrals.findById(id).filter(x -> x.getTenantId().equals(scope.tenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Referral"));
    }

    private static String label(TeleReferralAttachment a) {
        return a.getKind() + (a.getOriginalFilename() == null ? "" : " · " + a.getOriginalFilename());
    }
}
