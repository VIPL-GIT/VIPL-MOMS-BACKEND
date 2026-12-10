package com.tattvamedha.moms.telemedicine.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import com.tattvamedha.moms.telemedicine.entity.enums.AttachmentKind;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A file sent with a referral (store-and-forward), held in the central file store, and the specialist's finding on it. */
@Getter
@Setter
@Entity
@Table(name = "tele_referral_attachments")
public class TeleReferralAttachment extends TenantScopedEntity {

    @Column(name = "referral_id", nullable = false, updatable = false)
    private UUID referralId;

    @Column(name = "file_id", nullable = false, updatable = false)
    private UUID fileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 30)
    private AttachmentKind kind;

    @Column(name = "original_filename", length = 255)
    private String originalFilename;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "captured_at")
    private Instant capturedAt;

    /** SPOKE or HUB: which side sent it. */
    @Column(name = "side", nullable = false, length = 10)
    private String side;

    @Column(name = "hospital_id", nullable = false)
    private UUID hospitalId;

    @Column(name = "uploaded_by_staff_id")
    private UUID uploadedByStaffId;

    @Column(name = "uploaded_by_name", length = 200)
    private String uploadedByName;

    @Column(name = "finding", length = 2000)
    private String finding;

    @Column(name = "reviewed_by_staff_id")
    private UUID reviewedByStaffId;

    @Column(name = "reviewed_by_name", length = 200)
    private String reviewedByName;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "removed_at")
    private Instant removedAt;
}
