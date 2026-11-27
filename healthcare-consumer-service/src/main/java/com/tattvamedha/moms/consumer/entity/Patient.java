package com.tattvamedha.moms.consumer.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.consumer.entity.enums.BloodGroup;
import com.tattvamedha.moms.consumer.entity.enums.Gender;
import com.tattvamedha.moms.consumer.entity.enums.IdentityDocumentType;
import com.tattvamedha.moms.consumer.entity.enums.MaritalStatus;
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;

/** Enterprise patient identity shared by all hospitals of a tenant (longitudinal record anchor). */
@Getter
@Setter
@Entity
@Table(name = "patients")
public class Patient extends TenantScopedEntity {

    @Column(name = "uhid", nullable = false, updatable = false, length = 30)
    private String uhid;

    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @Column(name = "middle_name", length = 80)
    private String middleName;

    @Column(name = "last_name", length = 80)
    private String lastName;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", nullable = false)
    private Gender gender;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "date_of_birth_estimated", nullable = false)
    private boolean dateOfBirthEstimated = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "blood_group")
    private BloodGroup bloodGroup = BloodGroup.UNKNOWN;

    @Enumerated(EnumType.STRING)
    @Column(name = "marital_status")
    private MaritalStatus maritalStatus;

    @Column(name = "mobile", length = 10)
    private String mobile;

    /** The patient's photograph in the central file store (records-service); null when none. */
    @Column(name = "photo_file_id")
    private java.util.UUID photoFileId;

    @Column(name = "alternate_mobile", length = 10)
    private String alternateMobile;

    @Column(name = "email", length = 200)
    private String email;

    @Column(name = "abha_number", length = 14)
    private String abhaNumber;

    @Column(name = "abha_address", length = 100)
    private String abhaAddress;

    @Enumerated(EnumType.STRING)
    @Column(name = "identity_document_type")
    private IdentityDocumentType identityDocumentType;

    @Column(name = "identity_document_last4", length = 4)
    private String identityDocumentLast4;

    @Column(name = "address_line1", length = 250)
    private String addressLine1;

    @Column(name = "address_line2", length = 250)
    private String addressLine2;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "district", length = 100)
    private String district;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "postal_code", length = 6)
    private String postalCode;

    @Column(name = "country", length = 60)
    private String country;

    @Column(name = "preferred_language", length = 40)
    private String preferredLanguage;

    @Column(name = "occupation", length = 100)
    private String occupation;

    @Column(name = "confidential", nullable = false)
    private boolean confidential = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PatientStatus status = PatientStatus.ACTIVE;

    @Column(name = "merged_into_patient_id")
    private UUID mergedIntoPatientId;

    @Column(name = "deceased_at")
    private Instant deceasedAt;
}
