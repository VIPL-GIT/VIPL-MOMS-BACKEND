package com.tattvamedha.moms.consumer.card;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.consumer.entity.Patient;
import com.tattvamedha.moms.consumer.entity.PatientRegistration;
import com.tattvamedha.moms.consumer.repository.PatientRegistrationRepository;
import com.tattvamedha.moms.consumer.repository.PatientRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 25b: the patient's main barcode. One card per patient in the organisation (valid at every hospital where the
 * patient is registered), printed at registration or later, replaced when lost.
 *
 * <p>Scanning finds the patient only. It accepts the patient card, an admission wristband (which leads to its
 * patient) or a typed UHID / MRN, and returns who the patient is and their current admission here. What the user may
 * then open (history, admission, orders) is decided by their own permissions and care-team rules, exactly as if they
 * had searched for the patient by name. Every scan is audited.
 */
@Slf4j
@Service
public class PatientCardService {

    private final JdbcTemplate jdbc;
    private final PatientRepository patients;
    private final PatientRegistrationRepository registrations;
    private final InternalServiceClient services;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final ScanRefusalAudit refusals;

    public PatientCardService(JdbcTemplate jdbc, PatientRepository patients, PatientRegistrationRepository registrations,
                              InternalServiceClient services, ScopeResolver scopes, AuditPublisher audit,
                              ScanRefusalAudit refusals) {
        this.jdbc = jdbc;
        this.patients = patients;
        this.registrations = registrations;
        this.services = services;
        this.scopes = scopes;
        this.audit = audit;
        this.refusals = refusals;
    }

    public record Card(UUID id, UUID patientId, String code, String status, Instant issuedAt, String issuedByName, int printCount,
                       Instant lastPrintedAt, String patientName, String uhid, String mrn, String gender, LocalDate dateOfBirth,
                       List<PastCard> previous) {
    }

    public record PastCard(String status, Instant issuedAt, Instant endedAt, String endReason) {
    }

    public record ScanAdmission(UUID patientId, UUID admissionId, String admissionNumber, String status, String wardName,
                                String bedNumber, String wristbandStatus) {
    }

    /** matchedBy: CARD, WRISTBAND, UHID or MRN. */
    public record ScanResult(UUID patientId, String uhid, String mrn, String patientName, String gender, LocalDate dateOfBirth,
                             String matchedBy, ScanAdmission currentAdmission) {
    }

    // ------------------------------------------------------------------ staff: card

    /** The patient's current card (issued now if the patient has none yet). Patient must be registered here. */
    @Transactional
    public Card card(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration reg = registeredHere(scope, patientId);
        ensureCard(scope, reg.getPatient());
        return view(scope.tenantId(), reg.getPatient(), reg.getMrn());
    }

    /** A lost or damaged card: the old code stops working at once; a new one is issued. */
    @Transactional
    public Card replace(UUID patientId, String reason) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration reg = registeredHere(scope, patientId);
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("REASON_REQUIRED", "Say why the card is replaced (for example: lost).");
        }
        jdbc.update("""
                UPDATE patient_cards SET status = 'REPLACED', ended_at = now(), end_reason = ?
                WHERE tenant_id = ? AND patient_id = ? AND status = 'ACTIVE'""", reason.trim(), scope.tenantId(), patientId);
        issue(scope, reg.getPatient());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_CARD_REPLACED", "Patient", patientId,
                patientId, reason.trim());
        return view(scope.tenantId(), reg.getPatient(), reg.getMrn());
    }

    @Transactional
    public Card printed(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        PatientRegistration reg = registeredHere(scope, patientId);
        ensureCard(scope, reg.getPatient());
        jdbc.update("""
                UPDATE patient_cards SET print_count = print_count + 1, last_printed_at = now()
                WHERE tenant_id = ? AND patient_id = ? AND status = 'ACTIVE'""", scope.tenantId(), patientId);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_CARD_PRINTED", "Patient", patientId,
                patientId, null);
        return view(scope.tenantId(), reg.getPatient(), reg.getMrn());
    }

    // ------------------------------------------------------------------ staff: scan

    @Transactional
    public ScanResult scan(String raw) {
        Scope scope = scopes.hospitalScope();
        if (raw == null || raw.isBlank()) {
            throw new BusinessRuleException("SCAN_EMPTY", "Scan the patient's card or wristband, or type the UHID.");
        }
        String input = raw.trim();
        String upper = input.toUpperCase(Locale.ROOT);
        UUID patientId;
        String matchedBy;
        ScanAdmission admission = null;
        if (upper.startsWith("PC1")) {
            String code = PatientCardCode.normalise(input);
            if (!PatientCardCode.valid(code)) {
                throw new BusinessRuleException("CARD_CODE_INVALID", "The code was not read correctly. Scan again or type the UHID.");
            }
            List<Object[]> rows = jdbc.query("SELECT patient_id, status, ended_at FROM patient_cards WHERE tenant_id = ? AND card_code = ?",
                    (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3)}, scope.tenantId(), code);
            if (rows.isEmpty()) {
                refused(scope, "CARD_NOT_FOUND");
                throw new ResourceNotFoundException("CARD_NOT_FOUND", "No patient has this card in your organisation.");
            }
            if (!"ACTIVE".equals(rows.get(0)[1])) {
                refused(scope, "CARD_REPLACED");
                throw new BusinessRuleException("CARD_REPLACED", "This card was replaced" + (rows.get(0)[2] == null ? ""
                        : " on " + ((java.sql.Timestamp) rows.get(0)[2]).toInstant().toString().substring(0, 10))
                        + ". Ask for the patient's current card or search by UHID.");
            }
            patientId = (UUID) rows.get(0)[0];
            matchedBy = "CARD";
        } else if (upper.startsWith("WB1.")) {
            admission = wristband(scope, upper);
            if (admission == null) {
                refused(scope, "WRISTBAND_NOT_FOUND");
                throw new ResourceNotFoundException("WRISTBAND_NOT_FOUND", "No wristband of this hospital has this code.");
            }
            if (admission.wristbandStatus() != null && !"ACTIVE".equals(admission.wristbandStatus())) {
                refused(scope, "WRISTBAND_REPLACED");
                throw new BusinessRuleException("WRISTBAND_REPLACED", "This wristband is no longer valid. Scan the current band or the patient card.");
            }
            patientId = admission.patientId();
            matchedBy = "WRISTBAND";
        } else {
            Optional<Patient> byUhid = patients.findByTenantIdAndUhid(scope.tenantId(), upper);
            if (byUhid.isPresent()) {
                patientId = byUhid.get().getId();
                matchedBy = "UHID";
            } else {
                PatientRegistration byMrn = registrations.findByTenantIdAndHospitalIdAndMrn(scope.tenantId(), scope.hospitalId(), upper)
                        .orElse(null);
                if (byMrn == null) {
                    refused(scope, "PATIENT_NOT_FOUND");
                    throw new ResourceNotFoundException("PATIENT_NOT_FOUND", "No patient matches this code or UHID.");
                }
                patientId = byMrn.getPatient().getId();
                matchedBy = "MRN";
            }
        }
        Patient p = followMerges(scope, patientId);
        PatientRegistration reg = registrations.findByTenantIdAndHospitalIdAndPatient_Id(scope.tenantId(), scope.hospitalId(), p.getId())
                .orElse(null);
        if (reg == null) {
            refused(scope, "PATIENT_NOT_REGISTERED_HERE");
            throw new ResourceNotFoundException("PATIENT_NOT_REGISTERED_HERE",
                    "This patient is not registered at this hospital yet. Reception: Register patient, then Register this patient here.");
        }
        if (admission == null || !admission.patientId().equals(p.getId())) {
            admission = currentAdmission(scope, p.getId());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "PATIENT_SCANNED", "Patient", p.getId(), p.getId(),
                "matched by " + matchedBy);
        log.info("Patient identified by scan matchedBy={}", matchedBy);
        return new ScanResult(p.getId(), p.getUhid(), reg.getMrn(), name(p), p.getGender() == null ? null : String.valueOf(p.getGender()),
                p.getDateOfBirth(), matchedBy, admission);
    }

    // ------------------------------------------------------------------ patient app

    /** The patient's own card, shown in the patient app (issued if none yet; no hospital registration needed). */
    @Transactional
    public Card mine(UUID tenantId, UUID patientId) {
        Patient p = patients.findByIdAndTenantId(patientId, tenantId).orElseThrow(() -> new ResourceNotFoundException("Patient"));
        Scope scope = new Scope(tenantId, null, ActorResolver.current());
        ensureCard(scope, p);
        Card c = view(tenantId, p, null);
        return new Card(c.id(), c.patientId(), c.code(), c.status(), c.issuedAt(), null, c.printCount(), c.lastPrintedAt(), c.patientName(),
                c.uhid(), null, c.gender(), c.dateOfBirth(), List.of());
    }

    // ------------------------------------------------------------------ helpers

    private void ensureCard(Scope scope, Patient p) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM patient_cards WHERE tenant_id = ? AND patient_id = ? AND status = 'ACTIVE'",
                Integer.class, scope.tenantId(), p.getId());
        if (n == null || n == 0) {
            issue(scope, p);
        }
    }

    private void issue(Scope scope, Patient p) {
        for (int attempt = 0; attempt < 5; attempt++) {
            // ON CONFLICT DO NOTHING: a code collision or a card issued at the same moment by another request never
            // aborts the transaction.
            jdbc.update("""
                    INSERT INTO patient_cards (id, tenant_id, patient_id, card_code, status, issued_at, issued_hospital_id, issued_by, issued_by_name)
                    VALUES (?, ?, ?, ?, 'ACTIVE', now(), ?, ?, ?) ON CONFLICT DO NOTHING""", UUID.randomUUID(), scope.tenantId(), p.getId(),
                    PatientCardCode.generate(), scope.hospitalId(), scope.actor().userId(),
                    scope.actor().serviceAccount() ? "System" : ActorResolver.currentDisplayName());
            Integer active = jdbc.queryForObject("SELECT count(*) FROM patient_cards WHERE patient_id = ? AND status = 'ACTIVE'",
                    Integer.class, p.getId());
            if (active != null && active > 0) {
                return;
            }
        }
        throw new IllegalStateException("Could not issue a unique patient card code");
    }

    private Card view(UUID tenantId, Patient p, String mrn) {
        List<Card> current = jdbc.query("""
                SELECT id, card_code, status, issued_at, issued_by_name, print_count, last_printed_at FROM patient_cards
                WHERE tenant_id = ? AND patient_id = ? AND status = 'ACTIVE'""",
                (rs, i) -> new Card(rs.getObject(1, UUID.class), p.getId(), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(),
                        rs.getString(5), rs.getInt(6), rs.getTimestamp(7) == null ? null : rs.getTimestamp(7).toInstant(), name(p), p.getUhid(), mrn,
                        p.getGender() == null ? null : String.valueOf(p.getGender()), p.getDateOfBirth(), null), tenantId, p.getId());
        List<PastCard> previous = jdbc.query("""
                SELECT status, issued_at, ended_at, end_reason FROM patient_cards
                WHERE tenant_id = ? AND patient_id = ? AND status <> 'ACTIVE' ORDER BY issued_at DESC""",
                (rs, i) -> new PastCard(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant(),
                        rs.getString(4)), tenantId, p.getId());
        Card c = current.get(0);
        return new Card(c.id(), c.patientId(), c.code(), c.status(), c.issuedAt(), c.issuedByName(), c.printCount(), c.lastPrintedAt(),
                c.patientName(), c.uhid(), c.mrn(), c.gender(), c.dateOfBirth(), previous);
    }

    private Patient followMerges(Scope scope, UUID patientId) {
        Patient p = patients.findByIdAndTenantId(patientId, scope.tenantId()).orElseThrow(() -> new ResourceNotFoundException("Patient"));
        for (int i = 0; i < 5 && p.getMergedIntoPatientId() != null; i++) {
            p = patients.findByIdAndTenantId(p.getMergedIntoPatientId(), scope.tenantId()).orElseThrow(() -> new ResourceNotFoundException("Patient"));
        }
        return p;
    }

    private PatientRegistration registeredHere(Scope scope, UUID patientId) {
        return registrations.findByTenantIdAndHospitalIdAndPatient_Id(scope.tenantId(), scope.hospitalId(), patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient"));
    }

    private ScanAdmission wristband(Scope scope, String code) {
        try {
            return services.getOptional("admission-service", "/api/v1/admissions/internal/patient-scan?wristband=" + code, scope.tenantId(),
                    scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<ScanAdmission>>() { }).map(ApiResponse::data).orElse(null);
        } catch (RuntimeException e) {
            throw new BusinessRuleException("ADMISSIONS_UNAVAILABLE", "Wristbands cannot be read right now. Scan the patient card or type the UHID.");
        }
    }

    private ScanAdmission currentAdmission(Scope scope, UUID patientId) {
        try {
            return services.getOptional("admission-service", "/api/v1/admissions/internal/patient-scan?patientId=" + patientId, scope.tenantId(),
                    scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<ScanAdmission>>() { }).map(ApiResponse::data).orElse(null);
        } catch (RuntimeException e) {
            return null; // the patient is still found; the admission link is shown on the patient page
        }
    }

    private void refused(Scope scope, String why) {
        refusals.refused(scope.tenantId(), scope.hospitalId(), why);
    }

    private static String name(Patient p) {
        return (p.getFirstName() + " " + (p.getLastName() == null ? "" : p.getLastName())).trim();
    }
}
