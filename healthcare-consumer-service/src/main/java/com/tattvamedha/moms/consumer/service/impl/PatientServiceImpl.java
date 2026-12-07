package com.tattvamedha.moms.consumer.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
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
import com.tattvamedha.moms.consumer.entity.Patient;
import com.tattvamedha.moms.consumer.entity.PatientConsent;
import com.tattvamedha.moms.consumer.entity.PatientContact;
import com.tattvamedha.moms.consumer.entity.PatientRegistration;
import com.tattvamedha.moms.consumer.entity.enums.ConsentStatus;
import com.tattvamedha.moms.consumer.entity.enums.ConsentType;
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;
import com.tattvamedha.moms.consumer.mapper.PatientConsentMapper;
import com.tattvamedha.moms.consumer.mapper.PatientContactMapper;
import com.tattvamedha.moms.consumer.mapper.PatientMapper;
import com.tattvamedha.moms.consumer.repository.PatientConsentRepository;
import com.tattvamedha.moms.consumer.repository.PatientContactRepository;
import com.tattvamedha.moms.consumer.repository.PatientRegistrationRepository;
import com.tattvamedha.moms.consumer.repository.PatientRepository;
import com.tattvamedha.moms.consumer.service.PatientService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PatientServiceImpl implements PatientService {

    /** Tenant-wide sequences (UHID) use this fixed hospital key in document_sequences. */
    static final UUID TENANT_SEQUENCE = new UUID(0L, 0L);

    private static final Set<String> SORTABLE = Set.of("registeredAt", "mrn", "patient.firstName", "patient.uhid");

    private final PatientRepository patients;
    private final PatientRegistrationRepository registrations;
    private final com.tattvamedha.moms.consumer.repository.PatientSearchQuery searchQuery;
    private final PatientContactRepository contacts;
    private final PatientConsentRepository consents;
    private final PatientMapper patientMapper;
    private final PatientContactMapper contactMapper;
    private final PatientConsentMapper consentMapper;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.consumer.repository.PatientStatusHistoryRepository statusHistory;
    private final com.tattvamedha.moms.consumer.repository.PatientMergeRepository merges;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final com.tattvamedha.moms.common.outbox.OutboxService outbox;
    private final com.tattvamedha.moms.common.files.FileReferenceClient fileRefs;
    private final com.tattvamedha.moms.consumer.abha.AbhaLinkService abhaLinks;

    // ---------------------------------------------------------------- registration

    @Override
    @Transactional
    public PatientView register(RegisterPatientRequest request) {
        return register(request, null);
    }

    @Override
    @Transactional
    public PatientView register(RegisterPatientRequest request, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        if (key != null) {
            if (key.length() > 100) {
                throw new BusinessRuleException("INVALID_IDEMPOTENCY_KEY", "Please reload the page and try again.");
            }
            // A concurrent request with the same key holds the row until it commits; this insert waits for it.
            int claimed = jdbc.update("""
                    INSERT INTO patient_registration_requests (tenant_id, idempotency_key, hospital_id) VALUES (?, ?, ?)
                    ON CONFLICT (tenant_id, idempotency_key) DO NOTHING""", scope.tenantId(), key, scope.hospitalId());
            if (claimed == 0) {
                UUID existing = jdbc.query("SELECT patient_id FROM patient_registration_requests WHERE tenant_id = ? AND idempotency_key = ?",
                        rs -> rs.next() ? rs.getObject(1, UUID.class) : null, scope.tenantId(), key);
                if (existing == null) {
                    throw new com.tattvamedha.moms.common.exception.DuplicateResourceException("REGISTRATION_IN_PROGRESS",
                            "This registration is still being saved. Please wait a moment and refresh.");
                }
                log.info("Repeated registration answered with the existing patient patientId={}", existing);
                return view(registrationAtHospital(scope, existing).getPatient(), registrationAtHospital(scope, existing));
            }
        }
        PatientView created = registerNew(scope, request);
        if (key != null) {
            patients.flush(); // the patient row must exist before the request row points at it
            jdbc.update("UPDATE patient_registration_requests SET patient_id = ? WHERE tenant_id = ? AND idempotency_key = ?",
                    created.patient().id(), scope.tenantId(), key);
        }
        return created;
    }

    private PatientView registerNew(Scope scope, RegisterPatientRequest request) {
        PatientRequest p = request.patient();
        validateDemographics(p);
        log.info("Registering new patient registrationType={}", request.registrationType());

        if (p.abhaNumber() != null) {
            abhaLinks.patientsWith(scope.tenantId(), p.abhaNumber()).stream().findFirst()
                    .flatMap(id -> patients.findByIdAndTenantId(id, scope.tenantId())).ifPresent(existing -> {
                throw new DuplicateResourceException("PATIENT_ABHA_EXISTS",
                        "A patient with this ABHA number is already registered (UHID " + existing.getUhid()
                                + "). Use 'Register existing patient' instead.");
            });
        }
        if (!Boolean.TRUE.equals(request.confirmNotDuplicate())) {
            List<PatientMatch> matches = possibleDuplicatesIn(scope, p.firstName(), p.mobile(), p.dateOfBirth(), null);
            if (!matches.isEmpty()) {
                throw new DuplicateResourceException("POSSIBLE_DUPLICATE_PATIENT",
                        "A patient with similar details may already exist. Please review the matching records, "
                                + "or confirm this is a different person.");
            }
        }

        Patient patient = patientMapper.toEntity(p);
        patient.setTenantId(scope.tenantId());
        patient.setStatus(PatientStatus.ACTIVE);
        if (patient.getBloodGroup() == null) {
            patient.setBloodGroup(com.tattvamedha.moms.consumer.entity.enums.BloodGroup.UNKNOWN);
        }
        patient.setUhid(numbers.next(scope.tenantId(), TENANT_SEQUENCE, "UHID"));
        patients.save(patient);

        PatientRegistration registration = newRegistration(scope, patient, request.registrationType());
        if (p.abhaNumber() != null || p.abhaAddress() != null) {
            patients.flush(); // the link references the patient row
            // Typed ABHA: kept as an unverified entry, never as a verified identity (Phase 22).
            abhaLinks.recordManualEntry(scope.tenantId(), scope.hospitalId(), patient.getId(), p.abhaNumber(), p.abhaAddress());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_REGISTERED",
                "Patient", patient.getId(), patient.getId(), "New patient registered");
        log.info("Patient registered patientId={} uhid={} mrn={}", patient.getId(), patient.getUhid(), registration.getMrn());
        return view(patient, registration);
    }

    @Override
    @Transactional
    public PatientView registerExisting(RegisterExistingPatientRequest request) {
        Scope scope = scopes.hospitalScope();
        Patient patient = patients.findByIdAndTenantId(request.patientId(), scope.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient"));
        if (patient.getStatus() == PatientStatus.MERGED || patient.getStatus() == PatientStatus.DECEASED) {
            throw new InvalidStateTransitionException("PATIENT_NOT_REGISTRABLE",
                    "This patient record is " + patient.getStatus().name().toLowerCase() + " and cannot be registered.");
        }
        if (registrations.existsByTenantIdAndHospitalIdAndPatient_Id(scope.tenantId(), scope.hospitalId(), patient.getId())) {
            throw new DuplicateResourceException("PATIENT_ALREADY_REGISTERED", "This patient is already registered at this hospital.");
        }
        PatientRegistration registration = newRegistration(scope, patient, request.registrationType());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_REGISTERED_AT_HOSPITAL",
                "Patient", patient.getId(), patient.getId(), "Existing patient registered at hospital");
        log.info("Existing patient registered at hospital patientId={} mrn={}", patient.getId(), registration.getMrn());
        return view(patient, registration);
    }

    private PatientRegistration newRegistration(Scope scope, Patient patient, RegistrationType type) {
        PatientRegistration r = new PatientRegistration();
        r.setTenantId(scope.tenantId());
        r.setHospitalId(scope.hospitalId());
        r.setPatient(patient);
        r.setRegistrationType(type);
        r.setRegisteredAt(Instant.now());
        r.setStatus(com.tattvamedha.moms.consumer.entity.enums.RegistrationStatus.ACTIVE);
        r.setMrn(numbers.next(scope.tenantId(), scope.hospitalId(), "MRN"));
        return registrations.save(r);
    }

    // ---------------------------------------------------------------- read / update

    @Override
    @Transactional // not read-only: writes a clinical-access audit record
    public PatientView get(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration registration = registrationAtHospital(scope, patientId);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "PATIENT_VIEWED",
                "Patient", patientId, patientId, "Patient demographics viewed");
        return view(registration.getPatient(), registration);
    }

    @Override
    @Transactional(readOnly = true)
    public PatientView getByMrn(String mrn) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration registration = registrations.findByTenantIdAndHospitalIdAndMrn(scope.tenantId(), scope.hospitalId(), mrn)
                .orElseThrow(() -> new ResourceNotFoundException("Patient"));
        return view(registration.getPatient(), registration);
    }

    @Override
    @Transactional
    public PatientView update(UUID patientId, PatientRequest request) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration registration = registrationAtHospital(scope, patientId);
        Patient patient = registration.getPatient();
        if (patient.getStatus() == PatientStatus.MERGED) {
            throw new InvalidStateTransitionException("PATIENT_MERGED", "Merged patient records cannot be edited.");
        }
        validateDemographics(request);
        if (request.abhaNumber() != null || request.abhaAddress() != null) {
            // Same rules as registration: kept unverified; refused when it belongs to another record.
            abhaLinks.recordManualEntry(scope.tenantId(), scope.hospitalId(), patientId, request.abhaNumber(), request.abhaAddress());
        }
        String nameBefore = fullName(patient);
        String mobileBefore = patient.getMobile();
        patientMapper.update(request, patient);
        if (!java.util.Objects.equals(nameBefore, fullName(patient)) || !java.util.Objects.equals(mobileBefore, patient.getMobile())) {
            // Appointments keep a copy of the name and mobile for fast lists and search; refresh it everywhere.
            outbox.enqueue(new com.tattvamedha.moms.common.outbox.OutboxService.OutboxMessage("PATIENT_DETAILS_CHANGED", "Patient",
                    patientId, "appointment-service", "/api/v1/appointments/internal/patient-details",
                    scope.tenantId(), scope.hospitalId(), "patient-details:" + patientId + ":" + UUID.randomUUID(),
                    java.util.Map.of("patientId", patientId, "fullName", fullName(patient), "uhid", patient.getUhid(),
                            "mobile", patient.getMobile() == null ? "" : patient.getMobile())));
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_UPDATED",
                "Patient", patientId, patientId, "Demographics updated");
        log.info("Patient demographics updated patientId={}", patientId);
        return view(patient, registration);
    }

    @Override
    @Transactional
    public PatientView setPhoto(UUID patientId, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration registration = registrationAtHospital(scope, patientId);
        Patient patient = registration.getPatient();
        if (patient.getStatus() == PatientStatus.MERGED) {
            throw new InvalidStateTransitionException("PATIENT_MERGED", "Merged patient records cannot be edited.");
        }
        UUID previous = patient.getPhotoFileId();
        if (java.util.Objects.equals(previous, fileId)) {
            return view(patient, registration);
        }
        if (fileId != null) {
            // The file store checks the file is a patient photo uploaded for this very patient, in this organisation.
            fileRefs.attach(scope, fileId, "PATIENT_PHOTO", patientId);
        }
        patient.setPhotoFileId(fileId);
        if (previous != null) {
            fileRefs.retire(scope, previous, patientId);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE,
                fileId == null ? "PATIENT_PHOTO_REMOVED" : "PATIENT_PHOTO_UPDATED", "Patient", patientId, patientId,
                fileId == null ? "Photo removed" : "Photo updated");
        log.info("Patient photo {} patientId={}", fileId == null ? "removed" : "updated", patientId);
        return view(patient, registration);
    }

    @Override
    @Transactional
    public PatientView changeStatus(UUID patientId, PatientStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration registration = registrationAtHospital(scope, patientId);
        Patient patient = registration.getPatient();
        PatientStatus from = patient.getStatus();
        PatientStatus to = request.status();
        boolean allowed = switch (from) {
            case ACTIVE -> to == PatientStatus.INACTIVE || to == PatientStatus.DECEASED;
            case INACTIVE -> to == PatientStatus.ACTIVE || to == PatientStatus.DECEASED;
            case DECEASED, MERGED -> false;
        };
        if (to == PatientStatus.MERGED) {
            throw new BusinessRuleException("MERGE_NOT_SUPPORTED_HERE",
                    "Patient merges require a dedicated, supervised merge workflow.");
        }
        if (!allowed) {
            throw new InvalidStateTransitionException("A patient record that is " + from.name().toLowerCase().replace('_', ' ') + " cannot be marked " + to.name().toLowerCase().replace('_', ' ') + ".");
        }
        if (to == PatientStatus.DECEASED && (request.reason() == null || request.reason().isBlank())) {
            throw new BusinessRuleException("REASON_REQUIRED", "A reason is required when recording a death.");
        }
        patient.setStatus(to);
        recordStatus(scope, patient.getId(), from, to, request.reason());
        if (to == PatientStatus.DECEASED) {
            patient.setDeceasedAt(Instant.now());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_STATUS_CHANGED",
                "Patient", patientId, patientId, from + " -> " + to);
        log.info("Patient status changed patientId={} from={} to={}", patientId, from, to);
        return view(patient, registration);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PatientView> search(String q, PatientStatus status, int page, int size, String sort) {
        return search(q, null, status, page, size, sort);
    }

    /**
     * Local search (this hospital's registrations only). {@code field}: ALL (default; an ABHA-shaped term is matched
     * exactly), UHID, MRN, NAME, MOBILE or ABHA. ABHA matching is exact on the keyed hash, never partial, and never
     * reaches outside the organisation: looking someone up nationally is ABDM verification, not search.
     */
    @Override
    @Transactional(readOnly = true)
    public PageResponse<PatientView> search(String q, String field, PatientStatus status, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        String mode = field == null || field.isBlank() ? "ALL" : field.trim().toUpperCase(java.util.Locale.ROOT);
        if (!Set.of("ALL", "UHID", "MRN", "NAME", "MOBILE", "ABHA").contains(mode)) {
            throw new BusinessRuleException("INVALID_SEARCH_FIELD", "Search by UHID, MRN, name, mobile or ABHA.");
        }
        boolean hasTerm = q != null && !q.isBlank();
        if ("ABHA".equals(mode) && hasTerm && !com.tattvamedha.moms.consumer.abha.AbhaIdentifiers.looksLikeNumber(q)
                && !com.tattvamedha.moms.consumer.abha.AbhaIdentifiers.looksLikeAddress(q)) {
            throw new BusinessRuleException("INVALID_ABHA_SEARCH", "Enter the full 14-digit ABHA number or the full ABHA address (name@abdm).");
        }
        if (hasTerm && ("ABHA".equals(mode) || ("ALL".equals(mode) && (com.tattvamedha.moms.consumer.abha.AbhaIdentifiers.looksLikeNumber(q)
                || com.tattvamedha.moms.consumer.abha.AbhaIdentifiers.looksLikeAddress(q))))) {
            var pageable = PageRequests.of(page, size, null, SORTABLE, "registeredAt,desc");
            var hits = searchQuery.registrationsOf(scope.tenantId(), scope.hospitalId(), abhaLinks.patientsWith(scope.tenantId(), q),
                    status == null ? null : status.name(), pageable.getPageNumber(), pageable.getPageSize());
            java.util.Map<UUID, PatientRegistration> found = new java.util.HashMap<>();
            registrations.findByIdIn(hits.ids()).forEach(r -> found.put(r.getId(), r));
            List<PatientView> rows = hits.ids().stream().map(found::get).filter(java.util.Objects::nonNull)
                    .map(r -> view(r.getPatient(), r)).toList();
            return PageResponse.of(new org.springframework.data.domain.PageImpl<>(rows, pageable, hits.total()), v -> v);
        }
        if (hasTerm && Set.of("UHID", "MRN", "MOBILE").contains(mode)) {
            var pageable = PageRequests.of(page, size, sort, SORTABLE, "registeredAt,desc");
            var order = pageable.getSort().stream().filter(o -> !o.getProperty().equals("id")).findFirst();
            var hits = searchQuery.searchField(scope.tenantId(), scope.hospitalId(), mode, q, status == null ? null : status.name(),
                    order.map(org.springframework.data.domain.Sort.Order::getProperty).orElse("registeredAt"),
                    order.map(org.springframework.data.domain.Sort.Order::isAscending).orElse(false),
                    pageable.getPageNumber(), pageable.getPageSize());
            java.util.Map<UUID, PatientRegistration> byId = new java.util.HashMap<>();
            registrations.findByIdIn(hits.ids()).forEach(r -> byId.put(r.getId(), r));
            List<PatientView> rows = hits.ids().stream().map(byId::get).filter(java.util.Objects::nonNull)
                    .map(r -> view(r.getPatient(), r)).toList();
            return PageResponse.of(new org.springframework.data.domain.PageImpl<>(rows, pageable, hits.total()), v -> v);
        }
        if (hasTerm && "NAME".equals(mode) && q.chars().anyMatch(Character::isDigit)) {
            throw new BusinessRuleException("INVALID_NAME_SEARCH", "A name search cannot contain digits.");
        }
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "registeredAt,desc");
        var order = pageable.getSort().stream().filter(o -> !o.getProperty().equals("id")).findFirst();
        String sortProperty = order.map(org.springframework.data.domain.Sort.Order::getProperty).orElse("registeredAt");
        boolean ascending = order.map(org.springframework.data.domain.Sort.Order::isAscending).orElse(false);
        String statusName = status == null ? null : status.name();
        boolean searching = q != null && !q.isBlank();
        // Index-backed SQL for both paths (measured, docs/PERFORMANCE.md); then one query for the page's rows
        // with their patients.
        var hits = searching
                ? searchQuery.search(scope.tenantId(), scope.hospitalId(), q, statusName, sortProperty, ascending,
                        pageable.getPageNumber(), pageable.getPageSize())
                : searchQuery.list(scope.tenantId(), scope.hospitalId(), statusName, sortProperty, ascending,
                        pageable.getPageNumber(), pageable.getPageSize());
        java.util.Map<UUID, PatientRegistration> byId = new java.util.HashMap<>();
        if (!hits.ids().isEmpty()) {
            for (PatientRegistration r : registrations.findByIdIn(hits.ids())) {
                byId.put(r.getId(), r);
            }
        }
        List<PatientView> rows = hits.ids().stream().map(byId::get).filter(java.util.Objects::nonNull)
                .map(r -> view(r.getPatient(), r)).toList();
        if (hits.capped()) {
            return PageResponse.capped(rows, pageable.getPageNumber(), pageable.getPageSize(), hits.total());
        }
        return PageResponse.of(new org.springframework.data.domain.PageImpl<>(rows, pageable, hits.total()), v -> v);
    }

    // ---------------------------------------------------------------- tenant lookup / duplicates

    @Override
    @Transactional // not read-only: writes an access audit record
    public List<PatientMatch> lookup(String uhid, String abhaNumber, String mobile, LocalDate dateOfBirth) {
        Scope scope = scopes.hospitalScope();
        List<Patient> found = new ArrayList<>();
        if (uhid != null && !uhid.isBlank()) {
            patients.findByTenantIdAndUhid(scope.tenantId(), uhid.trim()).ifPresent(found::add);
        } else if (abhaNumber != null && !abhaNumber.isBlank()) {
            // Exact match on the keyed hash; ABHA is never matched partially.
            abhaLinks.patientsWith(scope.tenantId(), abhaNumber.trim())
                    .forEach(id -> patients.findByIdAndTenantId(id, scope.tenantId()).ifPresent(found::add));
        } else if (mobile != null && dateOfBirth != null) {
            found.addAll(patients.findAll(Specs.<Patient>all(Specs.tenant(scope.tenantId()),
                    Specs.eq("mobile", mobile.trim()), Specs.eq("dateOfBirth", dateOfBirth))));
        } else {
            throw new BusinessRuleException("LOOKUP_CRITERIA_REQUIRED",
                    "Search by UHID, ABHA number, or mobile number together with date of birth.");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "PATIENT_TENANT_LOOKUP",
                "Patient", null, null, "Tenant-wide patient lookup, results=" + found.size());
        return found.stream().filter(p -> p.getStatus() != PatientStatus.MERGED).map(p -> match(scope, p)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientMatch> possibleDuplicates(String firstName, String mobile, LocalDate dateOfBirth, String abhaNumber) {
        Scope scope = scopes.hospitalScope();
        return possibleDuplicatesIn(scope, firstName, mobile, dateOfBirth, abhaNumber);
    }

    private List<PatientMatch> possibleDuplicatesIn(Scope scope, String firstName, String mobile, LocalDate dob, String abha) {
        if (abha == null && (mobile == null || dob == null || firstName == null)) {
            return List.of();
        }
        java.util.LinkedHashMap<UUID, Patient> out = new java.util.LinkedHashMap<>();
        if (abha != null && !abha.isBlank()) {
            abhaLinks.patientsWith(scope.tenantId(), abha).forEach(id -> patients.findByIdAndTenantId(id, scope.tenantId())
                    .filter(p -> p.getStatus() != PatientStatus.MERGED).ifPresent(p -> out.put(p.getId(), p)));
        }
        if (mobile != null && dob != null && firstName != null) {
            patients.findPossibleDuplicates(scope.tenantId(), null, mobile, dob, firstName).forEach(p -> out.putIfAbsent(p.getId(), p));
        }
        return out.values().stream().map(p -> match(scope, p)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PatientSummary summary(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration r = registrationAtHospital(scope, patientId);
        Patient p = r.getPatient();
        return new PatientSummary(p.getId(), p.getTenantId(), r.getHospitalId(), p.getUhid(), r.getMrn(), fullName(p),
                p.getGender(), p.getDateOfBirth(), p.getBloodGroup(), p.getMobile(), p.getStatus());
    }

    // ---------------------------------------------------------------- merge & history

    @Override
    @Transactional
    public PatientView merge(UUID patientId, com.tattvamedha.moms.consumer.dto.request.PatientMergeRequest request) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration sourceRegistration = registrationAtHospital(scope, patientId);
        Patient source = sourceRegistration.getPatient();
        if (request.survivorPatientId().equals(patientId)) {
            throw new BusinessRuleException("MERGE_SAME_PATIENT", "Choose a different patient to keep.");
        }
        Patient survivor = patients.findByIdAndTenantId(request.survivorPatientId(), scope.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient to keep"));
        if (source.getStatus() == PatientStatus.MERGED || survivor.getStatus() == PatientStatus.MERGED) {
            throw new InvalidStateTransitionException("PATIENT_MERGED", "A patient that was already merged cannot be merged again.");
        }
        if ((source.getStatus() == PatientStatus.DECEASED) != (survivor.getStatus() == PatientStatus.DECEASED)) {
            throw new BusinessRuleException("MERGE_DECEASED_CONFLICT",
                    "One record is marked deceased and the other is not. Resolve the deceased status before merging.");
        }
        if (source.getGender() != null && survivor.getGender() != null && source.getGender() != survivor.getGender()
                && !"OTHER".equals(source.getGender().name()) && !"OTHER".equals(survivor.getGender().name())) {
            throw new BusinessRuleException("MERGE_GENDER_CONFLICT",
                    "The two records have different genders. Correct the wrong record before merging.");
        }

        // 1. Hospital registrations: move to the survivor where it has none; otherwise retire the duplicate's.
        int movedRegistrations = 0;
        for (PatientRegistration r : registrations.findByTenantIdAndPatient_Id(scope.tenantId(), patientId)) {
            if (registrations.existsByTenantIdAndHospitalIdAndPatient_Id(scope.tenantId(), r.getHospitalId(), survivor.getId())) {
                r.setStatus(com.tattvamedha.moms.consumer.entity.enums.RegistrationStatus.INACTIVE);
            } else {
                r.setPatient(survivor);
                movedRegistrations++;
            }
            registrations.save(r);
        }

        // 2. Contacts: copy those the survivor lacks (same name + mobile), keep the duplicate's as history.
        var survivorContacts = contacts.findByTenantIdAndPatient_IdAndActiveTrueOrderByPrimaryContactDescCreatedAtAsc(scope.tenantId(), survivor.getId());
        boolean survivorHasPrimary = survivorContacts.stream().anyMatch(PatientContact::isPrimaryContact);
        int movedContacts = 0;
        for (PatientContact c : contacts.findByTenantIdAndPatient_IdAndActiveTrueOrderByPrimaryContactDescCreatedAtAsc(scope.tenantId(), patientId)) {
            boolean duplicate = survivorContacts.stream().anyMatch(x -> x.getFullName().equalsIgnoreCase(c.getFullName())
                    && java.util.Objects.equals(x.getMobile(), c.getMobile()));
            c.setActive(false);
            boolean wasPrimary = c.isPrimaryContact();
            c.setPrimaryContact(false);
            contacts.saveAndFlush(c);
            if (!duplicate) {
                PatientContact copy = new PatientContact();
                copy.setTenantId(scope.tenantId());
                copy.setPatient(survivor);
                copy.setContactType(c.getContactType());
                copy.setFullName(c.getFullName());
                copy.setRelationship(c.getRelationship());
                copy.setMobile(c.getMobile());
                copy.setEmail(c.getEmail());
                copy.setAddress(c.getAddress());
                copy.setLegalGuardian(c.isLegalGuardian());
                copy.setPrimaryContact(wasPrimary && !survivorHasPrimary);
                survivorHasPrimary |= copy.isPrimaryContact();
                copy.setActive(true);
                contacts.save(copy);
                movedContacts++;
            }
        }

        // 3. Fill blank survivor demographics from the duplicate (never overwrite recorded values).
        java.util.List<String> filled = new java.util.ArrayList<>();
        // ABHA: the survivor keeps its own link; otherwise the duplicate's link moves (refused if both differ).
        if (abhaLinks.transferOnMerge(scope.tenantId(), patientId, survivor.getId()) != null) {
            filled.add("abha");
        }
        fill(filled, "dateOfBirth", survivor.getDateOfBirth(), source.getDateOfBirth(), survivor::setDateOfBirth);
        fill(filled, "mobile", survivor.getMobile(), source.getMobile(), survivor::setMobile);
        fill(filled, "alternateMobile", survivor.getAlternateMobile(), source.getAlternateMobile(), survivor::setAlternateMobile);
        fill(filled, "email", survivor.getEmail(), source.getEmail(), survivor::setEmail);
        fill(filled, "addressLine1", survivor.getAddressLine1(), source.getAddressLine1(), survivor::setAddressLine1);
        fill(filled, "city", survivor.getCity(), source.getCity(), survivor::setCity);
        fill(filled, "state", survivor.getState(), source.getState(), survivor::setState);
        fill(filled, "postalCode", survivor.getPostalCode(), source.getPostalCode(), survivor::setPostalCode);
        if ((survivor.getBloodGroup() == null || "UNKNOWN".equals(survivor.getBloodGroup().name()))
                && source.getBloodGroup() != null && !"UNKNOWN".equals(source.getBloodGroup().name())) {
            survivor.setBloodGroup(source.getBloodGroup());
            filled.add("bloodGroup");
        }
        if (source.isConfidential() && !survivor.isConfidential()) {
            survivor.setConfidential(true); // never lose a restriction
            filled.add("confidential");
        }
        patients.save(survivor);

        // 3b. Patient app links: an app account linked to the duplicate keeps seeing this person's records through the
        // survivor. A link the account already has to the survivor is kept; the duplicate's link is ended.
        // The kept record already has its own patient's account: a moved "own record" link becomes family member.
        jdbc.update("""
                UPDATE patient_app_links l SET relationship = 'GUARDIAN', updated_at = now(), version = version + 1
                WHERE l.tenant_id = ? AND l.patient_id = ? AND l.status = 'ACTIVE' AND l.relationship = 'SELF'
                  AND EXISTS (SELECT 1 FROM patient_app_links s WHERE s.patient_id = ? AND s.status = 'ACTIVE' AND s.relationship = 'SELF'
                              AND s.user_account_id <> l.user_account_id)""", scope.tenantId(), patientId, survivor.getId());
        int movedAppLinks = jdbc.update("""
                UPDATE patient_app_links l SET patient_id = ?, updated_at = now(), version = version + 1
                WHERE l.tenant_id = ? AND l.patient_id = ? AND l.status = 'ACTIVE'
                  AND NOT EXISTS (SELECT 1 FROM patient_app_links s WHERE s.patient_id = ? AND s.user_account_id = l.user_account_id
                                  AND s.status = 'ACTIVE')""", survivor.getId(), scope.tenantId(), patientId, survivor.getId());
        jdbc.update("""
                UPDATE patient_app_links SET status = 'REVOKED', revoked_at = now(), revoked_reason = 'MERGED_INTO_SURVIVOR',
                    updated_at = now(), version = version + 1
                WHERE tenant_id = ? AND patient_id = ? AND status = 'ACTIVE'""", scope.tenantId(), patientId);
        if (movedAppLinks > 0) {
            filled.add("appLinks");
        }

        // 4. Retire the duplicate.
        PatientStatus from = source.getStatus();
        source.setStatus(PatientStatus.MERGED);
        source.setMergedIntoPatientId(survivor.getId());
        patients.save(source);
        recordStatus(scope, patientId, from, PatientStatus.MERGED, "Merged into " + survivor.getUhid() + ": " + request.reason());

        com.tattvamedha.moms.consumer.entity.PatientMerge merge = new com.tattvamedha.moms.consumer.entity.PatientMerge();
        merge.setTenantId(scope.tenantId());
        merge.setSourcePatientId(patientId);
        merge.setSurvivorPatientId(survivor.getId());
        merge.setHospitalId(scope.hospitalId());
        merge.setReason(request.reason().trim());
        merge.setMovedRegistrations(movedRegistrations);
        merge.setMovedContacts(movedContacts);
        merge.setFilledFields(filled.isEmpty() ? null : String.join(",", filled));
        merge.setMergedAt(Instant.now());
        merges.save(merge);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_MERGED",
                "Patient", patientId, survivor.getId(), "Duplicate " + source.getUhid() + " merged into " + survivor.getUhid()
                        + " (" + movedRegistrations + " registrations, " + movedContacts + " contacts, " + movedAppLinks + " patient app links moved). Reason: " + request.reason());
        log.warn("Patient merged sourceId={} survivorId={} registrations={} contacts={}", patientId, survivor.getId(),
                movedRegistrations, movedContacts);
        PatientRegistration survivorHere = registrations
                .findByTenantIdAndHospitalIdAndPatient_Id(scope.tenantId(), scope.hospitalId(), survivor.getId())
                .orElse(null);
        return view(survivor, survivorHere);
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.consumer.dto.response.PatientHistoryResponse history(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        Patient patient = patients.findByIdAndTenantId(patientId, scope.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient"));
        if (patient.getStatus() != PatientStatus.MERGED) {
            registrationAtHospital(scope, patientId); // live records: only where the patient is registered
        }
        var changes = statusHistory.findByTenantIdAndPatientIdOrderByChangedAtDesc(scope.tenantId(), patientId).stream()
                .map(h -> new com.tattvamedha.moms.consumer.dto.response.PatientHistoryResponse.StatusChange(h.getId(),
                        h.getFromStatus().name(), h.getToStatus().name(), h.getReason(), h.getCreatedBy(),
                        h.getHospitalId(), h.getChangedAt()))
                .toList();
        var into = merges.findByTenantIdAndSurvivorPatientIdOrderByMergedAtDesc(scope.tenantId(), patientId).stream()
                .map(m -> mergeView(scope, m)).toList();
        var out = merges.findByTenantIdAndSourcePatientId(scope.tenantId(), patientId).stream()
                .map(m -> mergeView(scope, m)).findFirst().orElse(null);
        return new com.tattvamedha.moms.consumer.dto.response.PatientHistoryResponse(changes, into, out);
    }

    private com.tattvamedha.moms.consumer.dto.response.PatientHistoryResponse.Merge mergeView(Scope scope,
            com.tattvamedha.moms.consumer.entity.PatientMerge m) {
        Patient source = patients.findByIdAndTenantId(m.getSourcePatientId(), scope.tenantId()).orElse(null);
        Patient survivor = patients.findByIdAndTenantId(m.getSurvivorPatientId(), scope.tenantId()).orElse(null);
        return new com.tattvamedha.moms.consumer.dto.response.PatientHistoryResponse.Merge(m.getId(), m.getSourcePatientId(),
                source == null ? null : source.getUhid(), source == null ? null : fullName(source),
                m.getSurvivorPatientId(), survivor == null ? null : survivor.getUhid(),
                survivor == null ? null : fullName(survivor), m.getReason(), m.getMovedRegistrations(),
                m.getMovedContacts(), m.getFilledFields(), m.getCreatedBy(), m.getMergedAt());
    }

    private void recordStatus(Scope scope, UUID patientId, PatientStatus from, PatientStatus to, String reason) {
        com.tattvamedha.moms.consumer.entity.PatientStatusHistory h = new com.tattvamedha.moms.consumer.entity.PatientStatusHistory();
        h.setTenantId(scope.tenantId());
        h.setPatientId(patientId);
        h.setHospitalId(scope.hospitalId());
        h.setFromStatus(from);
        h.setToStatus(to);
        h.setReason(reason == null || reason.isBlank() ? null : reason.trim().substring(0, Math.min(500, reason.trim().length())));
        h.setChangedAt(Instant.now());
        statusHistory.save(h);
    }

    private static <T> void fill(java.util.List<String> filled, String name, T current, T candidate,
                                 java.util.function.Consumer<T> setter) {
        boolean blank = current == null || (current instanceof String text && text.isBlank());
        boolean present = candidate != null && !(candidate instanceof String text && text.isBlank());
        if (blank && present) {
            setter.accept(candidate);
            filled.add(name);
        }
    }

    // ---------------------------------------------------------------- contacts

    @Override
    @Transactional(readOnly = true)
    public List<PatientContactResponse> contacts(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        registrationAtHospital(scope, patientId);
        return contacts.findByTenantIdAndPatient_IdAndActiveTrueOrderByPrimaryContactDescCreatedAtAsc(scope.tenantId(), patientId)
                .stream().map(contactMapper::toResponse).toList();
    }

    @Override
    @Transactional
    public PatientContactResponse addContact(PatientContactRequest request) {
        Scope scope = scopes.hospitalScope();
        Patient patient = registrationAtHospital(scope, request.patientId()).getPatient();
        PatientContact contact = contactMapper.toEntity(request);
        contact.setTenantId(scope.tenantId());
        contact.setPatient(patient);
        contact.setActive(true);
        if (contact.isPrimaryContact()) {
            clearPrimary(scope, patient.getId(), null);
        }
        contacts.save(contact);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_CONTACT_ADDED",
                "PatientContact", contact.getId(), patient.getId(), contact.getContactType().name());
        return contactMapper.toResponse(contact);
    }

    @Override
    @Transactional
    public PatientContactResponse updateContact(UUID contactId, PatientContactRequest request) {
        Scope scope = scopes.hospitalScope();
        PatientContact contact = contacts.findByIdAndTenantId(contactId, scope.tenantId())
                .filter(PatientContact::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Patient contact"));
        registrationAtHospital(scope, contact.getPatient().getId());
        contactMapper.update(request, contact);
        if (contact.isPrimaryContact()) {
            clearPrimary(scope, contact.getPatient().getId(), contact.getId());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_CONTACT_UPDATED",
                "PatientContact", contactId, contact.getPatient().getId(), "Updated");
        return contactMapper.toResponse(contact);
    }

    @Override
    @Transactional
    public void removeContact(UUID contactId) {
        Scope scope = scopes.hospitalScope();
        PatientContact contact = contacts.findByIdAndTenantId(contactId, scope.tenantId())
                .filter(PatientContact::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Patient contact"));
        registrationAtHospital(scope, contact.getPatient().getId());
        contact.setActive(false); // retained for history; never hard-deleted
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_CONTACT_REMOVED",
                "PatientContact", contactId, contact.getPatient().getId(), "Deactivated");
    }

    private void clearPrimary(Scope scope, UUID patientId, UUID keep) {
        contacts.findByTenantIdAndPatient_IdAndActiveTrueOrderByPrimaryContactDescCreatedAtAsc(scope.tenantId(), patientId)
                .stream().filter(c -> !c.getId().equals(keep)).forEach(c -> c.setPrimaryContact(false));
    }

    // ---------------------------------------------------------------- consents

    @Override
    @Transactional(readOnly = true)
    public List<PatientConsentResponse> consents(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        registrationAtHospital(scope, patientId);
        return consents.findByTenantIdAndPatient_IdOrderByGrantedAtDesc(scope.tenantId(), patientId).stream()
                .map(this::expireIfNeeded).map(consentMapper::toResponse).toList();
    }

    @Override
    @Transactional
    public PatientConsentResponse grantConsent(PatientConsentRequest request) {
        Scope scope = scopes.hospitalScope();
        Patient patient = registrationAtHospital(scope, request.patientId()).getPatient();
        // A new grant supersedes any active consent of the same type.
        consents.findByTenantIdAndPatient_IdOrderByGrantedAtDesc(scope.tenantId(), patient.getId()).stream()
                .filter(c -> c.getConsentType() == request.consentType() && c.getStatus() == ConsentStatus.GRANTED)
                .forEach(c -> {
                    c.setStatus(ConsentStatus.WITHDRAWN);
                    c.setWithdrawnAt(Instant.now());
                    c.setWithdrawalReason("Superseded by a new consent");
                });
        PatientConsent consent = consentMapper.toEntity(request);
        consent.setTenantId(scope.tenantId());
        consent.setPatient(patient);
        consent.setRecordedHospitalId(scope.hospitalId());
        consent.setStatus(ConsentStatus.GRANTED);
        consent.setGrantedAt(Instant.now());
        consents.save(consent);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "CONSENT_GRANTED",
                "PatientConsent", consent.getId(), patient.getId(), consent.getConsentType().name());
        log.info("Consent granted patientId={} type={}", patient.getId(), consent.getConsentType());
        return consentMapper.toResponse(consent);
    }

    @Override
    @Transactional
    public PatientConsentResponse withdrawConsent(UUID consentId, WithdrawConsentRequest request) {
        Scope scope = scopes.hospitalScope();
        PatientConsent consent = consents.findByIdAndTenantId(consentId, scope.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient consent"));
        registrationAtHospital(scope, consent.getPatient().getId());
        if (consent.getStatus() != ConsentStatus.GRANTED) {
            throw new InvalidStateTransitionException("Only an active consent can be withdrawn.");
        }
        consent.setStatus(ConsentStatus.WITHDRAWN);
        consent.setWithdrawnAt(Instant.now());
        consent.setWithdrawalReason(request.reason());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "CONSENT_WITHDRAWN",
                "PatientConsent", consentId, consent.getPatient().getId(), consent.getConsentType().name());
        log.info("Consent withdrawn consentId={} type={}", consentId, consent.getConsentType());
        return consentMapper.toResponse(consent);
    }

    @Override
    @Transactional
    public boolean hasActiveConsent(UUID patientId, ConsentType type) {
        Scope scope = scopes.hospitalScope();
        registrationAtHospital(scope, patientId);
        return consents.findByTenantIdAndPatient_IdOrderByGrantedAtDesc(scope.tenantId(), patientId).stream()
                .map(this::expireIfNeeded)
                .anyMatch(c -> c.getConsentType() == type && c.getStatus() == ConsentStatus.GRANTED);
    }

    private PatientConsent expireIfNeeded(PatientConsent c) {
        if (c.getStatus() == ConsentStatus.GRANTED && c.getValidUntil() != null && c.getValidUntil().isBefore(LocalDate.now())) {
            c.setStatus(ConsentStatus.EXPIRED);
        }
        return c;
    }

    // ---------------------------------------------------------------- helpers

    private PatientRegistration registrationAtHospital(Scope scope, UUID patientId) {
        return registrations.findByTenantIdAndHospitalIdAndPatient_Id(scope.tenantId(), scope.hospitalId(), patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient"));
    }

    private void validateDemographics(PatientRequest p) {
        if (p.dateOfBirth() != null && p.dateOfBirth().isBefore(LocalDate.now().minusYears(130))) {
            throw new BusinessRuleException("INVALID_DATE_OF_BIRTH", "Date of birth is not plausible.");
        }
        if (p.mobile() != null && p.mobile().equals(p.alternateMobile())) {
            throw new BusinessRuleException("DUPLICATE_MOBILE", "Alternate mobile must differ from the primary mobile.");
        }
        if ((p.identityDocumentType() == null) != (p.identityDocumentLast4() == null)) {
            throw new BusinessRuleException("IDENTITY_DOCUMENT_INCOMPLETE",
                    "Provide both the identity document type and its last 4 characters, or neither.");
        }
    }

    private PatientView view(Patient p, PatientRegistration r) {
        if (r == null) { // e.g. merge survivor not registered at the current hospital
            return new PatientView(patientMapper.toResponse(p), null, null, null, null, abhaLinks.summary(p.getTenantId(), p.getId()));
        }
        return new PatientView(patientMapper.toResponse(p), r.getId(), r.getMrn(), r.getRegistrationType(), r.getRegisteredAt(),
                abhaLinks.summary(p.getTenantId(), p.getId()));
    }

    private PatientMatch match(Scope scope, Patient p) {
        boolean here = registrations.existsByTenantIdAndHospitalIdAndPatient_Id(scope.tenantId(), scope.hospitalId(), p.getId());
        return new PatientMatch(p.getId(), p.getUhid(), fullName(p), p.getGender(),
                p.getDateOfBirth() == null ? null : p.getDateOfBirth().getYear(), mask(p.getMobile()), here);
    }

    static String fullName(Patient p) {
        return Stream.of(p.getFirstName(), p.getMiddleName(), p.getLastName())
                .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(" "));
    }

    static String mask(String mobile) {
        if (mobile == null || mobile.length() < 4) {
            return null;
        }
        return "******" + mobile.substring(mobile.length() - 4);
    }
}
