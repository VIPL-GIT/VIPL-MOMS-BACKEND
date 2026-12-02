package com.tattvamedha.moms.records.summary;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One version of an OPD Visit Summary or IPD Discharge Summary (Phase 23). A FINAL version is never changed. */
@Getter
@Setter
@Entity
@Table(name = "clinical_summaries")
public class ClinicalSummary {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private UUID hospitalId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "summary_type", nullable = false, updatable = false, length = 30)
    private String summaryType;

    @Column(name = "source_type", nullable = false, updatable = false, length = 20)
    private String sourceType;

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    @Column(name = "summary_number", nullable = false, length = 80)
    private String summaryNumber;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "patient_name", length = 250)
    private String patientName;

    @Column(name = "patient_uhid", length = 60)
    private String patientUhid;

    @Column(name = "department_name", length = 200)
    private String departmentName;

    @Column(name = "doctor_name", length = 200)
    private String doctorName;

    @Column(name = "period_start")
    private Instant periodStart;

    @Column(name = "period_end")
    private Instant periodEnd;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "snapshot", nullable = false, columnDefinition = "jsonb")
    private String snapshot;

    @Column(name = "snapshot_sha256", nullable = false, length = 64)
    private String snapshotSha256;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "clinician_input", nullable = false, columnDefinition = "jsonb")
    private String clinicianInput;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt;

    @Column(name = "generated_by")
    private UUID generatedBy;

    @Column(name = "generated_by_name", length = 200)
    private String generatedByName;

    @Column(name = "finalized_at")
    private Instant finalizedAt;

    @Column(name = "finalized_by")
    private UUID finalizedBy;

    @Column(name = "finalized_by_name", length = 200)
    private String finalizedByName;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "signature_block", columnDefinition = "jsonb")
    private String signatureBlock;

    @Column(name = "pdf_storage_key", length = 500)
    private String pdfStorageKey;

    @Column(name = "pdf_sha256", length = 64)
    private String pdfSha256;

    @Column(name = "pdf_size_bytes")
    private Long pdfSizeBytes;

    @Column(name = "amendment_reason", length = 1000)
    private String amendmentReason;

    @Column(name = "supersedes_id")
    private UUID supersedesId;

    @Column(name = "superseded_at")
    private Instant supersededAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
