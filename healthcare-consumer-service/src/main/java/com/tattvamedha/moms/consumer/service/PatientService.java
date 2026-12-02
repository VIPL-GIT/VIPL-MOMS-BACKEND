package com.tattvamedha.moms.consumer.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.consumer.dto.request.PatientConsentRequest;
import com.tattvamedha.moms.consumer.dto.request.PatientContactRequest;
import com.tattvamedha.moms.consumer.dto.request.PatientRequest;
import com.tattvamedha.moms.consumer.dto.request.PatientStatusRequest;
import com.tattvamedha.moms.consumer.dto.request.RegisterExistingPatientRequest;
import com.tattvamedha.moms.consumer.dto.request.RegisterPatientRequest;
import com.tattvamedha.moms.consumer.dto.request.WithdrawConsentRequest;
import com.tattvamedha.moms.consumer.dto.response.PatientConsentResponse;
import com.tattvamedha.moms.consumer.dto.response.PatientContactResponse;
import com.tattvamedha.moms.consumer.dto.response.PatientMatch;
import com.tattvamedha.moms.consumer.dto.response.PatientSummary;
import com.tattvamedha.moms.consumer.dto.response.PatientView;
import com.tattvamedha.moms.consumer.entity.enums.ConsentType;
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Patient master index operations (Flow C). */
public interface PatientService {

    /** Registers a new person at the caller's hospital, with duplicate detection across the tenant. */
    PatientView register(RegisterPatientRequest request);

    /**
     * Register with an optional idempotency key: a repeat of the same key (double click, retry) answers with the
     * patient created by the first request instead of creating a duplicate record.
     */
    default PatientView register(RegisterPatientRequest request, String idempotencyKey) {
        return register(request);
    }

    /** Registers an existing tenant patient (seen at another branch) at the caller's hospital. */
    PatientView registerExisting(RegisterExistingPatientRequest request);

    PatientView get(UUID patientId);

    PatientView getByMrn(String mrn);

    PatientView update(UUID patientId, PatientRequest request);

    /** Sets (fileId) or removes (null) the patient's photograph; the previous one is retired in the file store. */
    PatientView setPhoto(UUID patientId, UUID fileId);

    PatientView changeStatus(UUID patientId, PatientStatusRequest request);

    /**
     * Supervised merge: retires {@code patientId} (the duplicate, registered at the current hospital) into the
     * survivor. Hospital registrations and contacts move to the survivor, blank survivor demographics are filled
     * from the duplicate, and the duplicate becomes MERGED. Clinical, billing and audit records in other services
     * keep the duplicate's id and are reachable through the merge record.
     */
    PatientView merge(UUID patientId, com.tattvamedha.moms.consumer.dto.request.PatientMergeRequest request);

    com.tattvamedha.moms.consumer.dto.response.PatientHistoryResponse history(UUID patientId);

    PageResponse<PatientView> search(String q, PatientStatus status, int page, int size, String sort);

    /** Local search by one field (ALL, UHID, MRN, NAME, MOBILE, ABHA). */
    PageResponse<PatientView> search(String q, String field, PatientStatus status, int page, int size, String sort);

    /** Tenant-wide exact lookup by UHID, ABHA number, or mobile + date of birth. Returns minimal data only. */
    List<PatientMatch> lookup(String uhid, String abhaNumber, String mobile, LocalDate dateOfBirth);

    List<PatientMatch> possibleDuplicates(String firstName, String mobile, LocalDate dateOfBirth, String abhaNumber);

    PatientSummary summary(UUID patientId);

    List<PatientContactResponse> contacts(UUID patientId);

    PatientContactResponse addContact(PatientContactRequest request);

    PatientContactResponse updateContact(UUID contactId, PatientContactRequest request);

    void removeContact(UUID contactId);

    List<PatientConsentResponse> consents(UUID patientId);

    PatientConsentResponse grantConsent(PatientConsentRequest request);

    PatientConsentResponse withdrawConsent(UUID consentId, WithdrawConsentRequest request);

    boolean hasActiveConsent(UUID patientId, ConsentType type);
}
