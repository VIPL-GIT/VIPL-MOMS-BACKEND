package com.tattvamedha.moms.consumer.abha;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ABHA linkage of a patient record: Find existing patient, verify ABHA, review the matching details, confirm the
 * linkage, save.
 *
 * <p>Rules that hold everywhere:
 * <ul>
 *   <li>The UHID and MRNs never change. An ABHA is an additional identity on the record, never a replacement.</li>
 *   <li>Nothing is linked from typed input alone: a typed ABHA is kept as VERIFICATION_PENDING until verified.</li>
 *   <li>A verification (OTP, profile share) comes from integration-service, which talks to ABDM (or the clearly
 *       labelled mock); the browser cannot assert that something was verified.</li>
 *   <li>Demographics are compared, never merged: a mismatch needs a staff reason, and an ABHA already linked to
 *       another record is refused (resolve with a supervised merge or by revoking the other link).</li>
 *   <li>Identifiers are encrypted and keyed-hashed (IdentifierProtector); logs carry IDs and statuses only.</li>
 * </ul>
 */
@Service
public class AbhaLinkService {

    private static final Logger log = LoggerFactory.getLogger(AbhaLinkService.class);
    static final Set<String> OPEN = Set.of("VERIFICATION_PENDING", "VERIFIED", "REQUIRES_REVIEW", "LINKED");
    private static final String INTEGRATION = "integration-service";
    private static final String VERIFICATIONS = "/api/v1/integrations/internal/abdm/verifications/";

    private final JdbcTemplate jdbc;
    private final IdentifierProtector protector;
    private final InternalServiceClient services;
    private final AuditPublisher audit;

    public AbhaLinkService(JdbcTemplate jdbc, IdentifierProtector protector, InternalServiceClient services, AuditPublisher audit) {
        this.jdbc = jdbc;
        this.protector = protector;
        this.services = services;
        this.audit = audit;
    }

    // ------------------------------------------------------------------------------------------------ views

    /** What the screens show. {@code status} is NOT_LINKED when there is no open link. */
    public record AbhaSummary(UUID linkId, String status, String maskedNumber, String maskedAddress, String source,
                              String environment, boolean simulated, String verificationMethod, String matchSummary,
                              String reviewReason, Instant verifiedAt, Instant linkedAt, boolean canConfirm,
                              boolean requiresReason) {

        static AbhaSummary notLinked() {
            return new AbhaSummary(null, "NOT_LINKED", null, null, null, "NONE", false, null, null, null, null, null,
                    false, false);
        }
    }

    public record LinkEvent(UUID id, String action, String fromStatus, String toStatus, String actorName, String note,
                            Instant occurredAt) {
    }

    public record Comparison(String field, String hospitalValue, String abdmValue, boolean matches) {
    }

    /** Result of reviewing a verification against the patient record. */
    public record Review(AbhaSummary link, List<Comparison> comparison, String duplicateUhid, String verificationStatus,
                         String failureReason) {
    }

    /** The verified identity as integration-service returns it (internal call only). */
    public record Verification(UUID id, UUID tenantId, UUID hospitalId, UUID patientId, String status, String method,
                               String environment, boolean simulated, String abhaNumber, String abhaAddress,
                               String fullName, String gender, Integer yearOfBirth, String failureReason,
                               Instant verifiedAt) {
    }

    private record Row(UUID id, UUID tenantId, UUID hospitalId, UUID patientId, String numberCipher, String numberHash,
                       String numberMasked, String addressCipher, String addressHash, String addressMasked,
                       String status, String source, String environment, UUID verificationId, String method,
                       String matchSummary, String reviewReason, Instant verifiedAt, Instant linkedAt) {
    }

    private record PatientFacts(UUID id, UUID tenantId, String uhid, String firstName, String middleName, String lastName,
                                String gender, LocalDate dateOfBirth, boolean dobEstimated, String status) {
    }

    /** Staff screens act on patients registered at their hospital only. */
    public void assertRegistered(UUID tenantId, UUID hospitalId, UUID patientId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM patient_registrations WHERE tenant_id = ? AND hospital_id = ? AND patient_id = ?",
                Integer.class, tenantId, hospitalId, patientId);
        if (n == null || n == 0) {
            throw new ResourceNotFoundException("Patient");
        }
    }

    public AbhaSummary summary(UUID tenantId, UUID patientId) {
        return openLink(tenantId, patientId).map(this::toSummary).orElse(AbhaSummary.notLinked());
    }

    public List<LinkEvent> history(UUID tenantId, UUID patientId) {
        return jdbc.query("""
                SELECT id, action, from_status, to_status, actor_name, note, occurred_at FROM patient_abha_link_events
                WHERE tenant_id = ? AND patient_id = ? ORDER BY occurred_at DESC, id LIMIT 100""",
                (rs, i) -> new LinkEvent(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), instant(rs, 7)), tenantId, patientId);
    }

    /** Patients (any open link status) holding this ABHA number or address in the organisation. */
    public List<UUID> patientsWith(UUID tenantId, String text) {
        String number = AbhaIdentifiers.looksLikeNumber(text) ? AbhaIdentifiers.normaliseNumber(text) : null;
        String address = number == null && AbhaIdentifiers.looksLikeAddress(text) ? AbhaIdentifiers.normaliseAddress(text) : null;
        if (number == null && address == null) {
            return List.of();
        }
        return jdbc.queryForList("""
                SELECT DISTINCT patient_id FROM patient_abha_links WHERE tenant_id = ?
                AND status IN ('VERIFICATION_PENDING', 'VERIFIED', 'REQUIRES_REVIEW', 'LINKED')
                AND (abha_number_hash = ? OR abha_address_hash = ?)""", UUID.class,
                tenantId, protector.hash(number), protector.hash(address));
    }

    // ------------------------------------------------------------------------------------------------ manual entry

    /**
     * A hand-typed ABHA (registration form or API): kept as VERIFICATION_PENDING. Refused when it is already linked
     * to another record, or the patient already has a different open link.
     */
    @Transactional
    public void recordManualEntry(UUID tenantId, UUID hospitalId, UUID patientId, String numberText, String addressText) {
        String number = AbhaIdentifiers.normaliseNumber(numberText);
        String address = AbhaIdentifiers.normaliseAddress(addressText);
        if (number == null && address == null) {
            return;
        }
        Optional<Row> open = openLink(tenantId, patientId);
        if (open.isPresent()) {
            Row r = open.get();
            boolean same = (number == null || protector.hash(number).equals(r.numberHash()))
                    && (address == null || protector.hash(address).equals(r.addressHash()));
            if (same) {
                return;
            }
            throw new BusinessRuleException("ABHA_CHANGE_NOT_ALLOWED",
                    "This patient already has an ABHA on record. Use the ABHA panel to verify or revoke it before entering another.");
        }
        refuseIfLinkedElsewhere(tenantId, patientId, number, address);
        UUID id = UUID.randomUUID();
        insert(id, tenantId, hospitalId, patientId, number, address, "VERIFICATION_PENDING", "MANUAL_ENTRY", "NONE",
                null, null, null, null, null, null);
        event(tenantId, hospitalId, id, patientId, "RECORDED_UNVERIFIED", null, "VERIFICATION_PENDING",
                "Entered by staff; not verified with ABDM");
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "ABHA_RECORDED_UNVERIFIED", "PatientAbhaLink", id,
                patientId, "ABHA entered by hand; awaiting verification");
    }

    // ------------------------------------------------------------------------------------------------ review

    /**
     * Compares a completed verification with the patient record and stores the outcome as VERIFIED (all details
     * match) or REQUIRES_REVIEW. A failed verification marks a pending link VERIFICATION_FAILED.
     */
    @Transactional
    public Review review(UUID tenantId, UUID hospitalId, UUID patientId, UUID verificationId, boolean patientApp) {
        PatientFacts patient = patient(tenantId, patientId);
        if ("MERGED".equals(patient.status())) {
            throw new InvalidStateTransitionException("PATIENT_MERGED", "Merged patient records cannot be linked.");
        }
        Verification v = verification(tenantId, hospitalId, verificationId);
        if (v.patientId() != null && !v.patientId().equals(patientId)) {
            throw new BusinessRuleException("VERIFICATION_OTHER_PATIENT", "This verification was started for a different patient.");
        }
        Optional<Row> existing = linkByVerification(verificationId);
        if (existing.isPresent()) {
            Row r = existing.get();
            if (!r.patientId().equals(patientId)) {
                throw new BusinessRuleException("VERIFICATION_ALREADY_USED", "This verification has already been used for another patient.");
            }
            return new Review(toSummary(r), compare(patient, v), duplicateUhid(tenantId, patientId, r.numberHash(), r.addressHash()),
                    v.status(), v.failureReason());
        }
        if (!"VERIFIED".equals(v.status())) {
            openLink(tenantId, patientId).filter(r -> "VERIFICATION_PENDING".equals(r.status())).ifPresent(r -> {
                transition(r, "VERIFICATION_FAILED", "VERIFICATION_FAILED", v.failureReason());
            });
            return new Review(summary(tenantId, patientId), List.of(), null, v.status(),
                    v.failureReason() == null ? "The ABHA could not be verified." : v.failureReason());
        }
        String number = v.abhaNumber() == null ? null : AbhaIdentifiers.normaliseNumber(v.abhaNumber());
        String address = v.abhaAddress() == null ? null : AbhaIdentifiers.normaliseAddress(v.abhaAddress());
        if (number == null && address == null) {
            throw new BusinessRuleException("VERIFICATION_EMPTY", "The verification returned no ABHA identifier.");
        }
        List<Comparison> comparison = compare(patient, v);
        boolean allMatch = comparison.stream().allMatch(Comparison::matches);
        String duplicate = duplicateUhid(tenantId, patientId, protector.hash(number), protector.hash(address));
        String reason = duplicate != null ? "This ABHA is already linked to UHID " + duplicate + "."
                : allMatch ? null : "Details differ: " + comparison.stream().filter(c -> !c.matches())
                        .map(Comparison::field).collect(Collectors.joining(", ")) + ".";
        String status = duplicate == null && allMatch ? "VERIFIED" : "REQUIRES_REVIEW";
        String summaryText = comparison.stream().map(c -> c.field() + (c.matches() ? " matches" : " differs"))
                .collect(Collectors.joining("; "));

        Optional<Row> open = openLink(tenantId, patientId);
        if (open.isPresent()) {
            Row r = open.get();
            if ("LINKED".equals(r.status())) {
                boolean same = Objects.equals(r.numberHash(), protector.hash(number)) || Objects.equals(r.addressHash(), protector.hash(address));
                throw new BusinessRuleException(same ? "ABHA_ALREADY_LINKED" : "ABHA_LINK_EXISTS", same
                        ? "This ABHA is already linked to this patient."
                        : "This patient already has a linked ABHA. Revoke it before linking a different one.");
            }
            // A pending or earlier reviewed entry is superseded by the verified one.
            transition(r, "REVOKED", "SUPERSEDED", "Replaced by a verified ABHA");
        }
        UUID id = UUID.randomUUID();
        String source = patientApp ? "PATIENT_APP" : switch (v.method() == null ? "" : v.method()) {
            case "SCAN_SHARE" -> "ABDM_PROFILE_SHARE";
            case "QR" -> "ABDM_QR";
            default -> "ABDM_OTP";
        };
        insert(id, tenantId, hospitalId, patientId, number, address, status, source, v.environment(), verificationId,
                v.method(), v.fullName(), v.gender(), v.yearOfBirth(), summaryText);
        jdbc.update("UPDATE patient_abha_links SET verified_at = ?, review_reason = ? WHERE id = ?",
                Timestamp.from(v.verifiedAt() == null ? Instant.now() : v.verifiedAt()), reason, id);
        event(tenantId, hospitalId, id, patientId, "VERIFIED", null, status,
                (v.simulated() ? "Mock verification (not government-verified). " : "") + (reason == null ? "All details match" : reason));
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "ABHA_VERIFIED", "PatientAbhaLink", id, patientId,
                "ABHA verification reviewed; status " + status + (v.simulated() ? " (mock)" : ""));
        log.info("ABHA verification reviewed patientId={} linkId={} status={} environment={}", patientId, id, status, v.environment());
        return new Review(toSummary(row(id)), comparison, duplicate, v.status(), null);
    }

    /** Staff confirmation. A link under review needs a reason; an ABHA linked to another record is never confirmed. */
    @Transactional
    public AbhaSummary confirm(UUID tenantId, UUID patientId, UUID linkId, String reason) {
        Row r = row(linkId);
        if (!r.tenantId().equals(tenantId) || !r.patientId().equals(patientId)) {
            throw new ResourceNotFoundException("ABHA link");
        }
        if ("LINKED".equals(r.status())) {
            return toSummary(r);
        }
        if (!"VERIFIED".equals(r.status()) && !"REQUIRES_REVIEW".equals(r.status())) {
            throw new InvalidStateTransitionException("ABHA_NOT_VERIFIED", "Only a verified ABHA can be linked. Verify it first.");
        }
        String duplicate = duplicateUhid(tenantId, patientId, r.numberHash(), r.addressHash());
        if (duplicate != null) {
            throw new DuplicateResourceException("ABHA_LINKED_ELSEWHERE", "This ABHA is already linked to UHID " + duplicate
                    + ". Review both records; merge them or revoke the other link first.");
        }
        String note = reason == null ? null : reason.trim();
        if ("REQUIRES_REVIEW".equals(r.status()) && (note == null || note.length() < 10)) {
            throw new BusinessRuleException("ABHA_REVIEW_REASON_REQUIRED",
                    "The ABHA details differ from the hospital record. Explain why they belong to the same person (at least 10 characters).");
        }
        consumeVerification(r);
        CurrentActor actor = ActorResolver.currentOptional().orElse(null);
        try {
            jdbc.update("""
                    UPDATE patient_abha_links SET status = 'LINKED', linked_at = now(), linked_by = ?, review_reason = COALESCE(?, review_reason),
                    updated_at = now(), updated_by = ?, version = version + 1 WHERE id = ?""",
                    actor == null ? null : actor.userId(), note, actor == null ? null : actor.userId(), linkId);
        } catch (DuplicateKeyException e) {
            throw new DuplicateResourceException("ABHA_LINKED_ELSEWHERE", "This ABHA was just linked to another patient record.");
        }
        event(tenantId, r.hospitalId(), linkId, patientId, "LINKED", r.status(), "LINKED", note);
        audit.record(tenantId, r.hospitalId(), AuditCategory.DATA_CHANGE, "ABHA_LINKED", "PatientAbhaLink", linkId, patientId,
                "ABHA linked to the patient record" + ("MOCK".equals(r.environment()) ? " (mock verification)" : ""));
        log.info("ABHA linked patientId={} linkId={}", patientId, linkId);
        return toSummary(row(linkId));
    }

    @Transactional
    public AbhaSummary revoke(UUID tenantId, UUID patientId, String reason) {
        if (reason == null || reason.trim().length() < 5) {
            throw new BusinessRuleException("REASON_REQUIRED", "Give a reason for removing the ABHA link.");
        }
        Row r = openLink(tenantId, patientId).orElseThrow(() -> new ResourceNotFoundException("ABHA_NOT_LINKED", "This patient has no ABHA on record."));
        CurrentActor actor = ActorResolver.currentOptional().orElse(null);
        jdbc.update("""
                UPDATE patient_abha_links SET status = 'REVOKED', revoked_at = now(), revoked_by = ?, revoke_reason = ?,
                updated_at = now(), version = version + 1 WHERE id = ?""", actor == null ? null : actor.userId(), reason.trim(), r.id());
        event(tenantId, r.hospitalId(), r.id(), patientId, "REVOKED", r.status(), "REVOKED", reason.trim());
        audit.record(tenantId, r.hospitalId(), AuditCategory.DATA_CHANGE, "ABHA_LINK_REVOKED", "PatientAbhaLink", r.id(), patientId,
                "ABHA link removed");
        return AbhaSummary.notLinked();
    }

    /**
     * Patient app: the patient verified their own ABHA. Linked straight away only when every detail matches and the
     * ABHA is not on another record; otherwise left for hospital staff to review.
     */
    @Transactional
    public Review selfLink(UUID tenantId, UUID patientId, UUID verificationId) {
        UUID hospital = jdbc.query("SELECT hospital_id FROM patient_registrations WHERE tenant_id = ? AND patient_id = ? ORDER BY registered_at LIMIT 1",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, patientId);
        Review review = review(tenantId, hospital, patientId, verificationId, true);
        if (review.link() != null && "VERIFIED".equals(review.link().status())) {
            return new Review(confirm(tenantId, patientId, review.link().linkId(), null), review.comparison(), null,
                    review.verificationStatus(), null);
        }
        return review;
    }

    // ------------------------------------------------------------------------------------------------ merge, legacy

    /**
     * Supervised merge: the survivor keeps its own open link; otherwise the duplicate's open link moves to it.
     * Two records linked to different ABHAs cannot be merged (they may be two people).
     */
    @Transactional
    public String transferOnMerge(UUID tenantId, UUID sourceId, UUID survivorId) {
        Optional<Row> source = openLink(tenantId, sourceId);
        if (source.isEmpty()) {
            return null;
        }
        Optional<Row> survivor = openLink(tenantId, survivorId);
        Row s = source.get();
        if (survivor.isPresent()) {
            Row k = survivor.get();
            boolean same = (s.numberHash() != null && s.numberHash().equals(k.numberHash()))
                    || (s.addressHash() != null && s.addressHash().equals(k.addressHash()));
            if (!same && "LINKED".equals(s.status()) && "LINKED".equals(k.status())) {
                throw new BusinessRuleException("MERGE_ABHA_CONFLICT",
                        "The two records are linked to different ABHAs and may be different people. Revoke the wrong link before merging.");
            }
            transition(s, "REVOKED", "MERGED_AWAY", "Record merged into another patient");
            return null;
        }
        jdbc.update("UPDATE patient_abha_links SET patient_id = ?, updated_at = now(), version = version + 1 WHERE id = ?", survivorId, s.id());
        event(tenantId, s.hospitalId(), s.id(), survivorId, "MOVED_BY_MERGE", s.status(), s.status(), "Moved from merged record");
        return "abha";
    }

    /** Outcome of one legacy batch: the last patient ID read (null when there was nothing left). */
    public record LegacyBatch(UUID lastId, int moved, int closed) {
    }

    /**
     * Moves values from the deprecated plaintext columns into encrypted links and empties the columns. Nothing is
     * discarded: a value that can become the patient's open link is kept as VERIFICATION_PENDING (flagged when its
     * format is not valid); a value on a merged record, or on a patient who already has another ABHA entry, is kept
     * encrypted as a REVOKED entry with the reason. Idempotent; runs in batches at start-up.
     */
    @Transactional
    public LegacyBatch migrateLegacyBatch(UUID after, int batch) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, tenant_id, abha_number, abha_address, status FROM patients
                WHERE (abha_number IS NOT NULL OR abha_address IS NOT NULL) AND (?::uuid IS NULL OR id > ?::uuid)
                ORDER BY id LIMIT ? FOR UPDATE SKIP LOCKED""", after, after, batch);
        int moved = 0;
        int closed = 0;
        UUID last = null;
        for (Map<String, Object> p : rows) {
            UUID patientId = (UUID) p.get("id");
            UUID tenantId = (UUID) p.get("tenant_id");
            last = patientId;
            String rawNumber = blankToNull((String) p.get("abha_number"));
            String rawAddress = blankToNull((String) p.get("abha_address"));
            if (rawNumber == null && rawAddress == null) {
                jdbc.update("UPDATE patients SET abha_number = NULL, abha_address = NULL WHERE id = ?", patientId);
                continue;
            }
            String number = safe(() -> AbhaIdentifiers.normaliseNumber(rawNumber));
            String address = safe(() -> AbhaIdentifiers.normaliseAddress(rawAddress));
            boolean invalid = (rawNumber != null && number == null) || (rawAddress != null && address == null);
            number = number != null ? number : rawNumber == null ? null : rawNumber.trim();
            address = address != null ? address : rawAddress == null ? null : rawAddress.trim().toLowerCase(Locale.ROOT);
            UUID hospital = jdbc.query("SELECT hospital_id FROM patient_registrations WHERE patient_id = ? ORDER BY registered_at LIMIT 1",
                    rs -> rs.next() ? rs.getObject(1, UUID.class) : null, patientId);
            String closeReason = "MERGED".equals(p.get("status")) ? "Carried over from a record that was merged into another patient"
                    : openLink(tenantId, patientId).isPresent() ? "The patient already had another ABHA entry" : null;
            UUID id = UUID.randomUUID();
            insert(id, tenantId, hospital, patientId, number, address, closeReason == null ? "VERIFICATION_PENDING" : "REVOKED",
                    "LEGACY_ENTRY", "NONE", null, null, null, null, null, null);
            if (closeReason != null) {
                jdbc.update("UPDATE patient_abha_links SET revoked_at = now(), revoke_reason = ? WHERE id = ?", closeReason, id);
                closed++;
            } else {
                if (invalid) {
                    jdbc.update("UPDATE patient_abha_links SET review_reason = ? WHERE id = ?",
                            "The value recorded earlier is not a valid ABHA format. Verify the patient's ABHA.", id);
                }
                moved++;
            }
            event(tenantId, hospital, id, patientId, "RECORDED_UNVERIFIED", null, closeReason == null ? "VERIFICATION_PENDING" : "REVOKED",
                    closeReason == null ? "Carried over from the earlier registration form; not verified with ABDM" : closeReason);
            jdbc.update("UPDATE patients SET abha_number = NULL, abha_address = NULL WHERE id = ?", patientId);
        }
        return new LegacyBatch(last, moved, closed);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    // ------------------------------------------------------------------------------------------------ internal

    /** Decrypted identifiers of a LINKED ABHA, for integration-service (HIP / HIU). Audited. */
    @Transactional
    public Map<String, Object> linkedIdentity(UUID tenantId, UUID patientId) {
        Row r = openLink(tenantId, patientId).filter(x -> "LINKED".equals(x.status()))
                .orElseThrow(() -> new ResourceNotFoundException("ABHA_NOT_LINKED", "This patient has no linked ABHA."));
        audit.record(tenantId, r.hospitalId(), AuditCategory.CLINICAL_ACCESS, "ABHA_IDENTITY_READ_FOR_ABDM", "PatientAbhaLink", r.id(), patientId,
                "Linked ABHA read by the ABDM integration");
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("linkId", r.id());
        m.put("patientId", patientId);
        m.put("abhaNumber", protector.decrypt(r.numberCipher()));
        m.put("abhaAddress", protector.decrypt(r.addressCipher()));
        m.put("environment", r.environment());
        return m;
    }

    /**
     * "Does this verified ABHA already belong to a patient here?" for reception before registering someone new
     * (after OTP verification or Scan & Share). Exact keyed-hash match within the organisation only.
     */
    public List<Map<String, Object>> matchesForVerification(UUID tenantId, UUID hospitalId, UUID verificationId) {
        Verification v = verification(tenantId, hospitalId, verificationId);
        if (!"VERIFIED".equals(v.status())) {
            throw new BusinessRuleException("VERIFICATION_NOT_USABLE", "The verification is " + String.valueOf(v.status()).toLowerCase(Locale.ROOT)
                    + ". Verify the ABHA again.");
        }
        return match(tenantId, hospitalId, v.abhaNumber(), v.abhaAddress());
    }

    /** Matching patients for an identifier received from ABDM (scan & share, HIP discovery). Linked or pending only. */
    public List<Map<String, Object>> match(UUID tenantId, UUID hospitalId, String number, String address) {
        String n = number == null || number.isBlank() ? null : AbhaIdentifiers.normaliseNumber(number);
        String a = address == null || address.isBlank() ? null : AbhaIdentifiers.normaliseAddress(address);
        if (n == null && a == null) {
            return List.of();
        }
        return jdbc.query("""
                SELECT l.patient_id, l.status, p.uhid, p.first_name, p.last_name,
                       EXISTS (SELECT 1 FROM patient_registrations r WHERE r.patient_id = l.patient_id AND r.hospital_id = ?) AS here
                FROM patient_abha_links l JOIN patients p ON p.id = l.patient_id
                WHERE l.tenant_id = ? AND l.status IN ('VERIFICATION_PENDING', 'VERIFIED', 'REQUIRES_REVIEW', 'LINKED')
                  AND (l.abha_number_hash = ? OR l.abha_address_hash = ?)""",
                (rs, i) -> Map.<String, Object>of("patientId", rs.getObject(1, UUID.class), "linkStatus", rs.getString(2),
                        "uhid", rs.getString(3), "displayName", (rs.getString(4) + " " + Objects.toString(rs.getString(5), "")).trim(),
                        "registeredHere", rs.getBoolean(6)),
                hospitalId, tenantId, protector.hash(n), protector.hash(a));
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private Verification verification(UUID tenantId, UUID hospitalId, UUID verificationId) {
        Verification v = services.getOptional(INTEGRATION, VERIFICATIONS + verificationId, tenantId, hospitalId,
                        new ParameterizedTypeReference<ApiResponse<Verification>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("VERIFICATION_NOT_FOUND", "The ABHA verification was not found or has expired. Start again."));
        if (!tenantId.equals(v.tenantId())) {
            throw new ResourceNotFoundException("VERIFICATION_NOT_FOUND", "The ABHA verification was not found or has expired. Start again.");
        }
        return v;
    }

    private void consumeVerification(Row r) {
        if (r.verificationId() == null) {
            return;
        }
        services.post(INTEGRATION, VERIFICATIONS + r.verificationId() + "/consume", r.tenantId(), r.hospitalId(),
                "abha-consume:" + r.verificationId(), Map.of("patientId", r.patientId(), "linkId", r.id()),
                new ParameterizedTypeReference<ApiResponse<Object>>() { });
    }

    private PatientFacts patient(UUID tenantId, UUID patientId) {
        return jdbc.query("""
                SELECT id, tenant_id, uhid, first_name, middle_name, last_name, gender, date_of_birth, date_of_birth_estimated, status
                FROM patients WHERE id = ? AND tenant_id = ?""",
                rs -> rs.next() ? new PatientFacts(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getObject(8, LocalDate.class), rs.getBoolean(9), rs.getString(10)) : null,
                patientId, tenantId);
    }

    /** Name (word sets, ignoring case, accents and order), gender and year of birth. */
    static List<Comparison> compareFacts(String hospitalName, String hospitalGender, LocalDate dob, boolean estimated,
                                         String abdmName, String abdmGender, Integer abdmYear) {
        List<Comparison> out = new ArrayList<>();
        Set<String> ours = words(hospitalName);
        Set<String> theirs = words(abdmName);
        boolean nameMatch = !ours.isEmpty() && !theirs.isEmpty()
                && (ours.equals(theirs) || (ours.containsAll(theirs) && theirs.size() >= 2) || (theirs.containsAll(ours) && ours.size() >= 2));
        out.add(new Comparison("Name", hospitalName, abdmName, nameMatch));
        String g = switch (hospitalGender == null ? "" : hospitalGender) {
            case "MALE" -> "M";
            case "FEMALE" -> "F";
            case "OTHER" -> "O";
            default -> "U";
        };
        String ag = abdmGender == null ? "" : abdmGender.trim().toUpperCase(Locale.ROOT);
        ag = ag.isEmpty() ? "" : ag.substring(0, 1);
        out.add(new Comparison("Gender", label(g), label(ag), g.equals(ag)));
        Integer year = dob == null ? null : dob.getYear();
        boolean yearMatch = year != null && abdmYear != null && (estimated ? Math.abs(year - abdmYear) <= 2 : year.equals(abdmYear));
        out.add(new Comparison("Year of birth", year == null ? "Not recorded" : year + (estimated ? " (estimated)" : ""),
                abdmYear == null ? "Not shared" : abdmYear.toString(), yearMatch));
        return out;
    }

    private List<Comparison> compare(PatientFacts p, Verification v) {
        String name = String.join(" ", Arrays.asList(p.firstName(), p.middleName(), p.lastName()).stream()
                .filter(Objects::nonNull).filter(s -> !s.isBlank()).toList());
        return compareFacts(name, p.gender(), p.dateOfBirth(), p.dobEstimated(), v.fullName(), v.gender(), v.yearOfBirth());
    }

    private static String label(String g) {
        return switch (g) {
            case "M" -> "Male";
            case "F" -> "Female";
            case "O" -> "Other";
            default -> "Not recorded";
        };
    }

    private static Set<String> words(String name) {
        if (name == null) {
            return Set.of();
        }
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return Arrays.stream(plain.split("[^a-z]+")).filter(w -> w.length() > 1).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String duplicateUhid(UUID tenantId, UUID patientId, String numberHash, String addressHash) {
        if (numberHash == null && addressHash == null) {
            return null;
        }
        return jdbc.query("""
                SELECT p.uhid FROM patient_abha_links l JOIN patients p ON p.id = l.patient_id
                WHERE l.tenant_id = ? AND l.status = 'LINKED' AND l.patient_id <> ?
                  AND (l.abha_number_hash = ? OR l.abha_address_hash = ?) LIMIT 1""",
                rs -> rs.next() ? rs.getString(1) : null, tenantId, patientId, numberHash, addressHash);
    }

    private void refuseIfLinkedElsewhere(UUID tenantId, UUID patientId, String number, String address) {
        String uhid = duplicateUhid(tenantId, patientId, protector.hash(number), protector.hash(address));
        if (uhid != null) {
            throw new DuplicateResourceException("PATIENT_ABHA_EXISTS",
                    "A patient with this ABHA is already registered (UHID " + uhid + "). Use 'Register existing patient' instead.");
        }
        Integer pending = jdbc.queryForObject("""
                SELECT count(*) FROM patient_abha_links WHERE tenant_id = ? AND patient_id <> ?
                AND status IN ('VERIFICATION_PENDING', 'VERIFIED', 'REQUIRES_REVIEW')
                AND (abha_number_hash = ? OR abha_address_hash = ?)""", Integer.class,
                tenantId, patientId, protector.hash(number), protector.hash(address));
        if (pending != null && pending > 0) {
            throw new DuplicateResourceException("PATIENT_ABHA_EXISTS",
                    "This ABHA is already recorded on another patient record. Search for it before registering.");
        }
    }

    private void insert(UUID id, UUID tenantId, UUID hospitalId, UUID patientId, String number, String address, String status,
                        String source, String environment, UUID verificationId, String method, String abdmName,
                        String abdmGender, Integer abdmYear, String matchSummary) {
        UUID actor = ActorResolver.currentUserIdOrNull();
        jdbc.update("""
                INSERT INTO patient_abha_links (id, tenant_id, hospital_id, patient_id, abha_number_cipher, abha_number_hash,
                  abha_number_masked, abha_address_cipher, abha_address_hash, abha_address_masked, status, source, environment,
                  verification_id, verification_method, abdm_name_cipher, abdm_gender, abdm_birth_year, match_summary,
                  created_at, updated_at, created_by, updated_by, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), ?, ?, 0)""",
                id, tenantId, hospitalId, patientId, protector.encrypt(number), protector.hash(number),
                AbhaIdentifiers.maskNumber(number), protector.encrypt(address), protector.hash(address),
                AbhaIdentifiers.maskAddress(address), status, source, environment == null ? "NONE" : environment,
                verificationId, method, protector.encrypt(abdmName), abdmGender, abdmYear, matchSummary, actor, actor);
    }

    private void transition(Row r, String to, String action, String note) {
        jdbc.update("UPDATE patient_abha_links SET status = ?, updated_at = now(), version = version + 1"
                + ("REVOKED".equals(to) ? ", revoked_at = now(), revoke_reason = ?" : ", review_reason = COALESCE(?, review_reason)")
                + " WHERE id = ?", to, note, r.id());
        event(r.tenantId(), r.hospitalId(), r.id(), r.patientId(), action, r.status(), to, note);
    }

    private void event(UUID tenantId, UUID hospitalId, UUID linkId, UUID patientId, String action, String from, String to, String note) {
        CurrentActor actor = ActorResolver.currentOptional().orElse(null);
        String name = actor == null ? "system" : ActorResolver.currentDisplayName();
        jdbc.update("""
                INSERT INTO patient_abha_link_events (id, tenant_id, hospital_id, link_id, patient_id, action, from_status, to_status,
                  actor_id, actor_name, note, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp())""",
                UUID.randomUUID(), tenantId, hospitalId, linkId, patientId, action, from, to,
                actor == null ? null : actor.userId(), name, note == null ? null : note.length() > 500 ? note.substring(0, 500) : note);
    }

    private static final String COLUMNS = """
            id, tenant_id, hospital_id, patient_id, abha_number_cipher, abha_number_hash, abha_number_masked,
            abha_address_cipher, abha_address_hash, abha_address_masked, status, source, environment, verification_id,
            verification_method, match_summary, review_reason, verified_at, linked_at""";

    private Optional<Row> openLink(UUID tenantId, UUID patientId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM patient_abha_links WHERE tenant_id = ? AND patient_id = ?"
                + " AND status IN ('VERIFICATION_PENDING', 'VERIFIED', 'REQUIRES_REVIEW', 'LINKED')", this::map, tenantId, patientId)
                .stream().findFirst();
    }

    private Optional<Row> linkByVerification(UUID verificationId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM patient_abha_links WHERE verification_id = ?", this::map, verificationId)
                .stream().findFirst();
    }

    private Row row(UUID id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM patient_abha_links WHERE id = ?", this::map, id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ABHA link"));
    }

    private Row map(ResultSet rs, int i) throws SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(13),
                rs.getObject(14, UUID.class), rs.getString(15), rs.getString(16), rs.getString(17), instant(rs, 18), instant(rs, 19));
    }

    private AbhaSummary toSummary(Row r) {
        boolean confirmable = ("VERIFIED".equals(r.status()) || "REQUIRES_REVIEW".equals(r.status()))
                && duplicateUhid(r.tenantId(), r.patientId(), r.numberHash(), r.addressHash()) == null;
        return new AbhaSummary(r.id(), r.status(), r.numberMasked(), r.addressMasked(), r.source(), r.environment(),
                "MOCK".equals(r.environment()), r.method(), r.matchSummary(), r.reviewReason(), r.verifiedAt(), r.linkedAt(),
                confirmable, "REQUIRES_REVIEW".equals(r.status()));
    }

    private static Instant instant(ResultSet rs, int col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    private static String safe(java.util.function.Supplier<String> s) {
        try {
            return s.get();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
