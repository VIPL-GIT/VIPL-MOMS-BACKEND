package com.tattvamedha.moms.records.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.records.entity.enums.DocumentSource;
import com.tattvamedha.moms.records.entity.enums.DocumentType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;

/** Metadata of a clinical document. Binary content lives in object storage (storageKey + checksum); corrections create a new version linked to the previous one. */
@Getter
@Setter
@Entity
@Table(name = "clinical_documents")
public class ClinicalDocument extends HospitalScopedEntity {

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "encounter_id")
    private UUID encounterId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false)
    private DocumentType documentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false)
    private DocumentSource source;

    @Column(name = "title", nullable = false, length = 250)
    private String title;

    @Column(name = "document_date", nullable = false)
    private LocalDate documentDate;

    @Column(name = "external_facility", length = 250)
    private String externalFacility;

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "version_number", nullable = false)
    private Integer versionNumber = 1;

    @Column(name = "supersedes_id")
    private UUID supersedesId;

    @Column(name = "confidential", nullable = false)
    private boolean confidential = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RecordStatus status = RecordStatus.ACTIVE;
}
