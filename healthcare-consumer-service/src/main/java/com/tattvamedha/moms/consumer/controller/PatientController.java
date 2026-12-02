package com.tattvamedha.moms.consumer.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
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
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;
import com.tattvamedha.moms.consumer.service.PatientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/healthcare-consumers")
@Tag(name = "Patients")
@RequiredArgsConstructor
public class PatientController {

    private static final String READ = "hasAnyAuthority('healthcare.consumer.read', 'internal.service')";
    private static final String MANAGE = "hasAuthority('healthcare.consumer.manage')";

    private final PatientService service;

    @PostMapping("/patients")
    @Operation(summary = "Register a new patient at the current hospital (duplicate-checked)")
    @PreAuthorize("hasAuthority('healthcare.consumer.create')")
    public ResponseEntity<ApiResponse<PatientView>> register(@Valid @RequestBody RegisterPatientRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PATIENT_CREATED", "Patient registered successfully.", service.register(request, idempotencyKey)));
    }

    @PostMapping("/patients/register-existing")
    @Operation(summary = "Register an existing tenant patient at the current hospital")
    @PreAuthorize("hasAuthority('healthcare.consumer.create')")
    public ResponseEntity<ApiResponse<PatientView>> registerExisting(@Valid @RequestBody RegisterExistingPatientRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PATIENT_REGISTERED", "Patient registered at this hospital", service.registerExisting(request)));
    }

    @GetMapping("/patients")
    @Operation(summary = "Search patients registered at the current hospital")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<PatientView>> search(@RequestParam(required = false) String q,
                                                         @RequestParam(required = false) String field,
                                                         @RequestParam(required = false) PatientStatus status,
                                                         @RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "20") int size,
                                                         @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.search(q, field, status, page, size, sort));
    }

    @GetMapping("/patients/{patientId}")
    @PreAuthorize(READ)
    public ApiResponse<PatientView> get(@PathVariable UUID patientId) {
        return ApiResponse.ok(service.get(patientId));
    }

    @GetMapping("/patients/by-mrn/{mrn}")
    @PreAuthorize(READ)
    public ApiResponse<PatientView> byMrn(@PathVariable String mrn) {
        return ApiResponse.ok(service.getByMrn(mrn));
    }

    @PutMapping("/patients/{patientId}")
    @PreAuthorize("hasAuthority('healthcare.consumer.update')")
    public ApiResponse<PatientView> update(@PathVariable UUID patientId, @Valid @RequestBody PatientRequest request) {
        return ApiResponse.ok("PATIENT_UPDATED", "Patient details updated", service.update(patientId, request));
    }

    /** Sets the patient's photograph to a file already uploaded to the file store for this patient. */
    @PutMapping("/patients/{patientId}/photo")
    @PreAuthorize("hasAnyAuthority('healthcare.consumer.update', 'healthcare.consumer.create')")
    public ApiResponse<PatientView> setPhoto(@PathVariable UUID patientId, @RequestBody PhotoRequest request) {
        return ApiResponse.ok("PATIENT_PHOTO_UPDATED", "Profile photo uploaded successfully.", service.setPhoto(patientId, request.fileId()));
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/patients/{patientId}/photo")
    @PreAuthorize("hasAuthority('healthcare.consumer.update')")
    public ApiResponse<PatientView> removePhoto(@PathVariable UUID patientId) {
        return ApiResponse.ok("PATIENT_PHOTO_REMOVED", "Profile photo removed.", service.setPhoto(patientId, null));
    }

    public record PhotoRequest(UUID fileId) {
    }

    /** Supervised merge of a duplicate into the record to keep. */
    @PostMapping("/patients/{patientId}/merge")
    @PreAuthorize("hasAuthority('healthcare.consumer.merge')")
    public ApiResponse<PatientView> merge(@PathVariable UUID patientId,
            @jakarta.validation.Valid @RequestBody com.tattvamedha.moms.consumer.dto.request.PatientMergeRequest request) {
        return ApiResponse.ok("PATIENT_MERGED", "Duplicate record merged", service.merge(patientId, request));
    }

    @GetMapping("/patients/{patientId}/history")
    @PreAuthorize("hasAuthority('healthcare.consumer.history.read')")
    public ApiResponse<com.tattvamedha.moms.consumer.dto.response.PatientHistoryResponse> history(@PathVariable UUID patientId) {
        return ApiResponse.ok("PATIENT_HISTORY", "Patient history", service.history(patientId));
    }

    @PatchMapping("/patients/{patientId}/status")
    @Operation(summary = "Change patient status (inactive / deceased)")
    @PreAuthorize("hasAuthority('healthcare.consumer.status.update')")
    public ApiResponse<PatientView> changeStatus(@PathVariable UUID patientId, @Valid @RequestBody PatientStatusRequest request) {
        return ApiResponse.ok("PATIENT_STATUS_CHANGED", "Patient status updated", service.changeStatus(patientId, request));
    }

    @GetMapping("/patients/lookup")
    @Operation(summary = "Tenant-wide exact lookup (UHID, ABHA, or mobile + date of birth); returns minimal data")
    @PreAuthorize(READ)
    public ApiResponse<List<PatientMatch>> lookup(@RequestParam(required = false) String uhid,
                                                  @RequestParam(required = false) String abhaNumber,
                                                  @RequestParam(required = false) String mobile,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateOfBirth) {
        return ApiResponse.ok(service.lookup(uhid, abhaNumber, mobile, dateOfBirth));
    }

    @GetMapping("/patients/duplicates")
    @Operation(summary = "Possible duplicates for a prospective registration")
    @PreAuthorize("hasAnyAuthority('healthcare.consumer.create', 'healthcare.consumer.merge')")
    public ApiResponse<List<PatientMatch>> duplicates(@RequestParam(required = false) String firstName,
                                                      @RequestParam(required = false) String mobile,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateOfBirth,
                                                      @RequestParam(required = false) String abhaNumber) {
        return ApiResponse.ok(service.possibleDuplicates(firstName, mobile, dateOfBirth, abhaNumber));
    }

    @GetMapping("/patients/{patientId}/summary")
    @Operation(summary = "Reference summary used by other services")
    @PreAuthorize(READ)
    public ApiResponse<PatientSummary> summary(@PathVariable UUID patientId) {
        return ApiResponse.ok(service.summary(patientId));
    }

    // ------------------------------------------------------------------ contacts

    @GetMapping("/patients/{patientId}/contacts")
    @PreAuthorize(READ)
    public ApiResponse<List<PatientContactResponse>> contacts(@PathVariable UUID patientId) {
        return ApiResponse.ok(service.contacts(patientId));
    }

    @PostMapping("/patient-contacts")
    @PreAuthorize("hasAuthority('healthcare.consumer.contact.manage')")
    public ResponseEntity<ApiResponse<PatientContactResponse>> addContact(@Valid @RequestBody PatientContactRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PATIENT_CONTACT_CREATED", "Contact added", service.addContact(request)));
    }

    @PutMapping("/patient-contacts/{contactId}")
    @PreAuthorize("hasAuthority('healthcare.consumer.contact.manage')")
    public ApiResponse<PatientContactResponse> updateContact(@PathVariable UUID contactId, @Valid @RequestBody PatientContactRequest request) {
        return ApiResponse.ok("PATIENT_CONTACT_UPDATED", "Contact updated", service.updateContact(contactId, request));
    }

    @DeleteMapping("/patient-contacts/{contactId}")
    @PreAuthorize("hasAuthority('healthcare.consumer.contact.manage')")
    public ApiResponse<Void> removeContact(@PathVariable UUID contactId) {
        service.removeContact(contactId);
        return ApiResponse.ok("PATIENT_CONTACT_REMOVED", "Contact removed", null);
    }

    // ------------------------------------------------------------------ consents

    @GetMapping("/patients/{patientId}/consents")
    @PreAuthorize(READ)
    public ApiResponse<List<PatientConsentResponse>> consents(@PathVariable UUID patientId) {
        return ApiResponse.ok(service.consents(patientId));
    }

    @PostMapping("/patient-consents")
    @PreAuthorize("hasAuthority('healthcare.consumer.consent.manage')")
    public ResponseEntity<ApiResponse<PatientConsentResponse>> grant(@Valid @RequestBody PatientConsentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("CONSENT_GRANTED", "Consent recorded", service.grantConsent(request)));
    }

    @PostMapping("/patient-consents/{consentId}/withdraw")
    @PreAuthorize("hasAuthority('healthcare.consumer.consent.manage')")
    public ApiResponse<PatientConsentResponse> withdraw(@PathVariable UUID consentId, @Valid @RequestBody WithdrawConsentRequest request) {
        return ApiResponse.ok("CONSENT_WITHDRAWN", "Consent withdrawn", service.withdrawConsent(consentId, request));
    }
}
