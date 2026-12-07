package com.tattvamedha.moms.records.summary;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.records.files.FileStore;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Phase 23: OPD Visit Summaries and IPD Discharge Summaries.
 *
 * <pre>
 * prepare (DRAFT v1) -> edit clinician text / refresh data -> finalize (FINAL, PDF stored, immutable)
 * FINAL -> amend (reason) -> DRAFT v2 -> finalize -> v2 FINAL, v1 SUPERSEDED (its PDF is kept)
 * </pre>
 *
 * Drafts are seen only by staff who may prepare or finalize summaries; patients see FINAL versions only. A draft is
 * finalized only if the records it was prepared from are unchanged (otherwise the doctor refreshes and reviews again).
 */
@Service
public class ClinicalSummaryService {

    public static final String READ = "clinical.summary.read";
    public static final String PREPARE = "clinical.summary.draft";
    public static final String FINALIZE = "clinical.summary.finalize";
    static final String DRAFT = "DRAFT";
    static final String FINAL = "FINAL";
    static final String SUPERSEDED = "SUPERSEDED";
    private static final long MAX_PDF = 20L * 1024 * 1024;
    private static final Logger log = LoggerFactory.getLogger(ClinicalSummaryService.class);
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() { };

    private static final Set<String> OPD_INPUT = Set.of("advice", "followUpDate", "additionalNotes");
    private static final Set<String> IPD_INPUT = Set.of("reasonForAdmission", "relevantHistory", "hospitalCourse",
            "conditionAtDischarge", "dischargeMedications", "noDischargeMedications", "dischargeAdvice", "followUpDate",
            "followUpInstructions", "pendingReportsFollowUp");
    private static final Set<String> MED_KEYS = Set.of("medicine", "dose", "route", "frequency", "duration", "instructions");

    private final ClinicalSummaryRepository summaries;
    private final ClinicalSummaryEventRepository events;
    private final SummaryAssembler assembler;
    private final SummarySources sources;
    private final ScopeResolver scopes;
    private final JsonMapper json;
    private final FileStore store;
    private final AuditPublisher audit;
    private final ReferenceDataClient references;
    private final PatientSelfAccess selfAccess;

    /** Tells the patient's Swastya accounts (own and family) that a summary is ready; optional so unit tests can omit it. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    public ClinicalSummaryService(ClinicalSummaryRepository summaries, ClinicalSummaryEventRepository events, SummaryAssembler assembler,
                                  SummarySources sources, ScopeResolver scopes, JsonMapper json, FileStore store, AuditPublisher audit,
                                  ReferenceDataClient references, PatientSelfAccess selfAccess) {
        this.summaries = summaries;
        this.events = events;
        this.assembler = assembler;
        this.sources = sources;
        this.scopes = scopes;
        this.json = json;
        this.store = store;
        this.audit = audit;
        this.references = references;
        this.selfAccess = selfAccess;
    }

    // ================================================================== views

    public record EventView(String event, String actorName, Instant occurredAt, String note) {
    }

    public record SummaryRow(UUID id, String summaryType, String sourceType, UUID sourceId, String summaryNumber, int version,
                             String status, UUID patientId, String patientName, String patientUhid, String departmentName,
                             String doctorName, Instant periodStart, Instant periodEnd, Instant generatedAt, String generatedByName,
                             Instant finalizedAt, String finalizedByName, String amendmentReason, UUID supersedesId,
                             Instant supersededAt) {
    }

    public record SummaryView(SummaryRow summary, Map<String, Object> snapshot, Map<String, Object> input,
                              Map<String, Object> signature, List<EventView> events, List<SummaryRow> versions,
                              long rowVersion) {
    }

    public record Pdf(byte[] bytes, String filename) {
    }

    public record PageResult(List<SummaryRow> content, int page, int size, long totalElements, int totalPages) {
    }

    // ================================================================== staff

    /** Prepares (or returns) the draft of a source. A finalized summary is changed only by an amendment. */
    @Transactional
    public SummaryView prepare(String summaryType, UUID sourceId) {
        Scope scope = scopes.hospitalScope();
        require(scope, PREPARE, FINALIZE);
        String sourceType = sourceType(summaryType);
        var existing = summaries.findBySourceTypeAndSourceIdAndStatus(sourceType, sourceId, DRAFT);
        if (existing.isPresent()) {
            return view(scope, inScope(scope, existing.get()));
        }
        if (summaries.findBySourceTypeAndSourceIdAndStatus(sourceType, sourceId, FINAL).isPresent()) {
            throw new InvalidStateTransitionException("SUMMARY_ALREADY_FINAL",
                    "This summary is already finalized. Open it and choose Amend to make a corrected version.");
        }
        SummaryAssembler.Assembled a = assemble(scope, summaryType, sourceId);
        ClinicalSummary s = new ClinicalSummary();
        s.setTenantId(scope.tenantId());
        s.setHospitalId(scope.hospitalId());
        s.setPatientId(a.patientId());
        s.setSummaryType(summaryType);
        s.setSourceType(sourceType);
        s.setSourceId(sourceId);
        s.setSummaryNumber(a.summaryNumber());
        s.setVersionNumber(1);
        s.setStatus(DRAFT);
        apply(s, a);
        s.setClinicianInput(write(a.defaultInput()));
        s.setGeneratedBy(actorId(scope));
        s.setGeneratedByName(ActorResolver.currentDisplayName());
        try {
            summaries.saveAndFlush(s);
        } catch (DataIntegrityViolationException race) { // someone prepared it at the same moment
            return view(scope, summaries.findBySourceTypeAndSourceIdAndStatus(sourceType, sourceId, DRAFT)
                    .orElseThrow(() -> race));
        }
        event(s, "GENERATED", null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CLINICAL_SUMMARY_DRAFTED",
                "ClinicalSummary", s.getId(), s.getPatientId(), summaryType);
        return view(scope, s);
    }

    @Transactional // writes a clinical-access audit record
    public SummaryView get(UUID id) {
        Scope scope = scopes.hospitalScope();
        ClinicalSummary s = load(scope, id);
        if (DRAFT.equals(s.getStatus())) {
            require(scope, PREPARE, FINALIZE);
        } else {
            require(scope, READ, PREPARE, FINALIZE);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "CLINICAL_SUMMARY_VIEWED",
                "ClinicalSummary", s.getId(), s.getPatientId(), null);
        return view(scope, s);
    }

    /** The versions of one encounter's or admission's summary, newest first (drafts only for those who prepare them). */
    @Transactional(readOnly = true)
    public List<SummaryRow> forSource(String summaryType, UUID sourceId) {
        Scope scope = scopes.hospitalScope();
        require(scope, READ, PREPARE, FINALIZE);
        boolean drafts = has(scope, PREPARE, FINALIZE);
        return summaries.findBySourceTypeAndSourceIdOrderByVersionNumberDesc(sourceType(summaryType), sourceId).stream()
                .filter(s -> s.getTenantId().equals(scope.tenantId()) && s.getHospitalId().equals(scope.hospitalId()))
                .filter(s -> drafts || !DRAFT.equals(s.getStatus()))
                .map(ClinicalSummaryService::row).toList();
    }

    @Transactional(readOnly = true)
    public PageResult list(UUID patientId, String summaryType, String status, String q, int page, int size) {
        Scope scope = scopes.hospitalScope();
        require(scope, READ, PREPARE, FINALIZE);
        boolean drafts = has(scope, PREPARE, FINALIZE);
        Specification<ClinicalSummary> spec = (r, c, cb) -> cb.and(cb.equal(r.get("tenantId"), scope.tenantId()),
                cb.equal(r.get("hospitalId"), scope.hospitalId()));
        if (patientId != null) {
            spec = spec.and((r, c, cb) -> cb.equal(r.get("patientId"), patientId));
        }
        if (summaryType != null && !summaryType.isBlank()) {
            spec = spec.and((r, c, cb) -> cb.equal(r.get("summaryType"), summaryType));
        }
        if (status != null && !status.isBlank()) {
            spec = spec.and((r, c, cb) -> cb.equal(r.get("status"), status));
        }
        if (!drafts) {
            spec = spec.and((r, c, cb) -> cb.notEqual(r.get("status"), DRAFT));
        }
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase() + "%";
            spec = spec.and((r, c, cb) -> cb.or(cb.like(cb.lower(r.get("patientName")), like), cb.like(cb.lower(r.get("patientUhid")), like),
                    cb.like(cb.lower(r.get("summaryNumber")), like), cb.like(cb.lower(r.get("doctorName")), like)));
        }
        int s = Math.min(Math.max(size, 1), 100);
        Page<ClinicalSummary> p = summaries.findAll(spec, PageRequest.of(Math.max(page, 0), s,
                Sort.by(Sort.Direction.DESC, "periodStart").and(Sort.by("versionNumber").descending())));
        return new PageResult(p.getContent().stream().map(ClinicalSummaryService::row).toList(), p.getNumber(), p.getSize(),
                p.getTotalElements(), p.getTotalPages());
    }

    /** Saves the doctor's text of a draft. {@code rowVersion} must be the version the doctor edited (no lost update). */
    @Transactional
    public SummaryView saveInput(UUID id, Map<String, Object> input, long rowVersion) {
        Scope scope = scopes.hospitalScope();
        require(scope, PREPARE, FINALIZE);
        ClinicalSummary s = draft(scope, id, rowVersion);
        s.setClinicianInput(write(validInput(s.getSummaryType(), input)));
        summaries.saveAndFlush(s);
        event(s, "EDITED", null);
        return view(scope, s);
    }

    /** Re-reads the records a draft is made from (after new results, a late round, a corrected order …). */
    @Transactional
    public SummaryView refresh(UUID id) {
        Scope scope = scopes.hospitalScope();
        require(scope, PREPARE, FINALIZE);
        ClinicalSummary s = draft(scope, id, null);
        apply(s, assemble(scope, s.getSummaryType(), s.getSourceId()));
        summaries.saveAndFlush(s);
        event(s, "REFRESHED", null);
        return view(scope, s);
    }

    /**
     * Signs a draft: checks the doctor's text, checks the records did not change since the doctor reviewed them, renders
     * the PDF and stores it. From now on this version never changes.
     */
    @Transactional
    public SummaryView finalizeSummary(UUID id, long rowVersion) {
        Scope scope = scopes.hospitalScope();
        require(scope, FINALIZE);
        ClinicalSummary s = draft(scope, id, rowVersion);
        UUID staffId = scope.actor().staffId();
        if (staffId == null) {
            throw new ScopeViolationException("DOCTOR_REQUIRED", "Only a doctor can finalize a clinical summary.");
        }
        var doctor = references.clinician(scope, staffId, null, List.of("DOCTOR"));
        Map<String, Object> input = read(s.getClinicianInput());
        List<String> missing = missingForFinal(s.getSummaryType(), input, read(s.getSnapshot()));
        if (!missing.isEmpty()) {
            throw new BusinessRuleException("SUMMARY_INCOMPLETE", "Complete before finalizing: " + String.join(", ", missing) + ".");
        }
        SummaryAssembler.Assembled now = assemble(scope, s.getSummaryType(), s.getSourceId());
        if (!sha256(write(now.snapshot())).equals(s.getSnapshotSha256())) {
            throw new InvalidStateTransitionException("SOURCES_CHANGED",
                    "The patient's records changed after this draft was prepared. Refresh the draft, review it and finalize again.");
        }
        Map<String, Object> signature = new LinkedHashMap<>(sources.signatureBlock(scope, staffId));
        signature.putIfAbsent("displayName", doctor.displayName());
        Instant at = Instant.now();
        s.setFinalizedAt(at);
        s.setFinalizedBy(staffId);
        s.setFinalizedByName(doctor.displayName());
        s.setSignatureBlock(write(signature));
        byte[] pdf = render(s, FINAL);
        String key = "patients/%s/summaries/%s-v%d.pdf".formatted(s.getPatientId(), s.getId(), s.getVersionNumber());
        FileStore.Received received = store.receive(new ByteArrayInputStream(pdf), MAX_PDF, "The summary document is too large.");
        store.commit(received.temp(), key);
        s.setPdfStorageKey(key);
        s.setPdfSha256(received.sha256());
        s.setPdfSizeBytes(received.size());
        if (s.getSupersedesId() != null) {
            summaries.findById(s.getSupersedesId()).ifPresent(previous -> {
                previous.setStatus(SUPERSEDED);
                previous.setSupersededAt(at);
                summaries.saveAndFlush(previous); // before this version becomes the one FINAL of the source
                event(previous, "SUPERSEDED", "By version " + s.getVersionNumber());
            });
        }
        s.setStatus(FINAL);
        summaries.saveAndFlush(s);
        event(s, "FINALIZED", null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CLINICAL_SUMMARY_FINALIZED",
                "ClinicalSummary", s.getId(), s.getPatientId(), s.getSummaryType() + " v" + s.getVersionNumber());
        log.info("Clinical summary finalized id={} type={} version={}", s.getId(), s.getSummaryType(), s.getVersionNumber());
        notifyPatient(scope, s);
        return view(scope, s);
    }

    /**
     * In-app and push message to the Swastya accounts linked to the patient (local QA 5 Dec 2026: a parent was not told
     * that the child's visit summary was ready). Names the kind of summary and the patient; no clinical details.
     */
    private void notifyPatient(Scope scope, ClinicalSummary s) {
        if (alerts == null) return;
        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("summaryKind", SummaryAssembler.IPD.equals(s.getSummaryType()) ? "Discharge summary" : "Visit summary");
        if (s.getPatientName() != null) vars.put("patientName", s.getPatientName());
        alerts.toPatient(scope.tenantId(), scope.hospitalId(), "RECORD_SUMMARY_READY",
                "summary-ready:" + s.getId() + ":v" + s.getVersionNumber(), s.getPatientId(),
                "moms://records/summaries/" + s.getId(), vars, "ClinicalSummary", s.getId());
    }

    /** Starts a corrected version of a finalized summary. The finalized version stays as it is until the new one is signed. */
    @Transactional
    public SummaryView amend(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        require(scope, FINALIZE);
        ClinicalSummary current = load(scope, id);
        if (!FINAL.equals(current.getStatus())) {
            throw new InvalidStateTransitionException("SUMMARY_NOT_FINAL", "Only the current finalized version can be amended.");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("AMENDMENT_REASON_REQUIRED", "Give the reason for the amendment.");
        }
        if (summaries.findBySourceTypeAndSourceIdAndStatus(current.getSourceType(), current.getSourceId(), DRAFT).isPresent()) {
            throw new InvalidStateTransitionException("AMENDMENT_IN_PROGRESS", "An amendment of this summary is already being prepared.");
        }
        int next = summaries.findBySourceTypeAndSourceIdOrderByVersionNumberDesc(current.getSourceType(), current.getSourceId())
                .get(0).getVersionNumber() + 1;
        ClinicalSummary s = new ClinicalSummary();
        s.setTenantId(current.getTenantId());
        s.setHospitalId(current.getHospitalId());
        s.setPatientId(current.getPatientId());
        s.setSummaryType(current.getSummaryType());
        s.setSourceType(current.getSourceType());
        s.setSourceId(current.getSourceId());
        s.setSummaryNumber(current.getSummaryNumber());
        s.setVersionNumber(next);
        s.setStatus(DRAFT);
        apply(s, assemble(scope, current.getSummaryType(), current.getSourceId()));
        s.setClinicianInput(current.getClinicianInput());
        s.setAmendmentReason(reason.trim());
        s.setSupersedesId(current.getId());
        s.setGeneratedBy(actorId(scope));
        s.setGeneratedByName(ActorResolver.currentDisplayName());
        summaries.saveAndFlush(s);
        event(s, "AMENDMENT_STARTED", reason.trim());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CLINICAL_SUMMARY_AMENDMENT_STARTED",
                "ClinicalSummary", s.getId(), s.getPatientId(), "from v" + current.getVersionNumber());
        return view(scope, s);
    }

    /** A draft is rendered on request (marked DRAFT); a final or superseded version is the stored, unchanged file. */
    @Transactional
    public Pdf pdf(UUID id) {
        Scope scope = scopes.hospitalScope();
        ClinicalSummary s = load(scope, id);
        if (DRAFT.equals(s.getStatus())) {
            require(scope, PREPARE, FINALIZE);
            return new Pdf(render(s, DRAFT), filename(s) + "-DRAFT.pdf");
        }
        require(scope, READ, PREPARE, FINALIZE);
        event(s, "DOWNLOADED", null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.EXPORT, "CLINICAL_SUMMARY_DOWNLOADED",
                "ClinicalSummary", s.getId(), s.getPatientId(), "v" + s.getVersionNumber());
        return new Pdf(stored(s), filename(s) + ".pdf");
    }

    // ================================================================== patient app

    /** The signed-in patient's finalized summaries (current versions only). */
    @Transactional(readOnly = true)
    public List<SummaryRow> mine(UUID patientId) {
        List<SummaryRow> out = new ArrayList<>();
        for (PatientSelfAccess.Link link : selfAccess.select(patientId)) {
            summaries.findByTenantIdAndPatientIdInAndStatusOrderByPeriodStartDesc(link.tenantId(), List.of(link.patientId()), FINAL)
                    .forEach(s -> out.add(row(s)));
        }
        out.sort((a, b) -> String.valueOf(b.periodStart()).compareTo(String.valueOf(a.periodStart())));
        return out;
    }

    @Transactional // writes an export audit record
    public Pdf minePdf(UUID id) {
        ClinicalSummary s = summaries.findById(id).filter(x -> FINAL.equals(x.getStatus()))
                .orElseThrow(() -> new ResourceNotFoundException("SUMMARY_NOT_FOUND", "This summary is not available."));
        PatientSelfAccess.Link link = selfAccess.require(s.getPatientId());
        if (!link.tenantId().equals(s.getTenantId())) {
            throw new ResourceNotFoundException("SUMMARY_NOT_FOUND", "This summary is not available.");
        }
        audit.record(s.getTenantId(), s.getHospitalId(), AuditCategory.EXPORT, "CLINICAL_SUMMARY_DOWNLOADED_BY_PATIENT",
                "ClinicalSummary", s.getId(), s.getPatientId(), "v" + s.getVersionNumber());
        return new Pdf(stored(s), filename(s) + ".pdf");
    }

    // ================================================================== helpers

    private SummaryAssembler.Assembled assemble(Scope scope, String type, UUID sourceId) {
        return SummaryAssembler.OPD.equals(type) ? assembler.opd(scope, sourceId) : assembler.ipd(scope, sourceId);
    }

    private void apply(ClinicalSummary s, SummaryAssembler.Assembled a) {
        String snapshot = write(a.snapshot());
        s.setSnapshot(snapshot);
        s.setSnapshotSha256(sha256(snapshot));
        s.setPatientName(a.patientName());
        s.setPatientUhid(a.patientUhid());
        s.setDepartmentName(a.departmentName());
        s.setDoctorName(a.doctorName());
        s.setPeriodStart(a.periodStart());
        s.setPeriodEnd(a.periodEnd());
        s.setGeneratedAt(Instant.now());
    }

    private byte[] render(ClinicalSummary s, String asStatus) {
        Map<String, Object> snapshot = read(s.getSnapshot());
        Map<String, Object> signature = s.getSignatureBlock() == null ? Map.of() : read(s.getSignatureBlock());
        return SummaryRenderer.render(snapshot, read(s.getClinicianInput()),
                new SummaryRenderer.Meta(s.getId().toString(), s.getSummaryNumber(), s.getVersionNumber(), asStatus, s.getGeneratedAt(),
                        s.getFinalizedAt(), s.getFinalizedByName(), signature, s.getAmendmentReason()),
                sources.logo(SummaryAssembler.map(snapshot, "hospital").get("logoFileId")));
    }

    /** The stored PDF, checked against its recorded checksum. */
    private byte[] stored(ClinicalSummary s) {
        try {
            byte[] bytes = Files.readAllBytes(store.resolve(s.getPdfStorageKey()));
            if (!sha256(bytes).equals(s.getPdfSha256())) {
                log.error("Stored summary does not match its checksum id={}", s.getId());
                throw new BusinessRuleException("SUMMARY_FILE_DAMAGED", "The stored document could not be verified. Contact the administrator.");
            }
            return bytes;
        } catch (java.io.IOException e) {
            throw new ResourceNotFoundException("SUMMARY_FILE_MISSING", "The stored document is not available.");
        }
    }

    static List<String> missingForFinal(String type, Map<String, Object> input, Map<String, Object> snapshot) {
        List<String> missing = new ArrayList<>();
        if (SummaryAssembler.IPD.equals(type)) {
            if (blank(input.get("hospitalCourse"))) {
                missing.add("hospital course");
            }
            if (blank(input.get("conditionAtDischarge"))) {
                missing.add("condition at discharge");
            }
            boolean meds = input.get("dischargeMedications") instanceof List<?> l && !l.isEmpty();
            if (!meds && !Boolean.TRUE.equals(input.get("noDischargeMedications"))) {
                missing.add("discharge medicines (or tick 'no medicines after discharge')");
            }
            if (!SummaryAssembler.list(snapshot, "pending").isEmpty() && blank(input.get("pendingReportsFollowUp"))) {
                missing.add("who follows up the pending reports");
            }
        }
        return missing;
    }

    /** Keeps only the known fields of the summary type, as text of reasonable length. */
    @SuppressWarnings("unchecked")
    Map<String, Object> validInput(String type, Map<String, Object> input) {
        Set<String> allowed = SummaryAssembler.OPD.equals(type) ? OPD_INPUT : IPD_INPUT;
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : allowed) {
            Object v = input == null ? null : input.get(k);
            if ("dischargeMedications".equals(k)) {
                List<Map<String, Object>> meds = new ArrayList<>();
                if (v instanceof List<?> l) {
                    if (l.size() > 60) {
                        throw new BusinessRuleException("TOO_MANY_MEDICINES", "At most 60 discharge medicines.");
                    }
                    for (Object o : l) {
                        if (!(o instanceof Map<?, ?> m)) {
                            continue;
                        }
                        Map<String, Object> line = new LinkedHashMap<>();
                        for (String mk : MED_KEYS) {
                            line.put(mk, text(((Map<String, Object>) m).get(mk), 500));
                        }
                        if (line.get("medicine") == null) {
                            throw new BusinessRuleException("DISCHARGE_MEDICINE_NAME_REQUIRED", "Each discharge medicine needs its name.");
                        }
                        meds.add(line);
                    }
                }
                out.put(k, meds);
            } else if ("noDischargeMedications".equals(k)) {
                out.put(k, Boolean.TRUE.equals(v));
            } else if ("followUpDate".equals(k)) {
                String d = text(v, 10);
                if (d != null) {
                    try {
                        java.time.LocalDate.parse(d);
                    } catch (Exception e) {
                        throw new BusinessRuleException("FOLLOW_UP_DATE_INVALID", "Follow-up date must be a date (YYYY-MM-DD).");
                    }
                }
                out.put(k, d);
            } else {
                out.put(k, text(v, 8000));
            }
        }
        return out;
    }

    private static String text(Object v, int max) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.length() > max) {
            throw new BusinessRuleException("TEXT_TOO_LONG", "A field is longer than " + max + " characters.");
        }
        return s;
    }

    private static boolean blank(Object v) {
        return v == null || String.valueOf(v).isBlank();
    }

    private ClinicalSummary draft(Scope scope, UUID id, Long rowVersion) {
        ClinicalSummary s = load(scope, id);
        if (!DRAFT.equals(s.getStatus())) {
            throw new InvalidStateTransitionException("SUMMARY_NOT_DRAFT", "A finalized summary cannot be changed. Use Amend.");
        }
        if (rowVersion != null && rowVersion != s.getRowVersion()) {
            throw new InvalidStateTransitionException("SUMMARY_CHANGED", "Someone else changed this draft. Reload it and try again.");
        }
        return s;
    }

    private ClinicalSummary load(Scope scope, UUID id) {
        return summaries.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("SUMMARY_NOT_FOUND", "Summary not found."));
    }

    private ClinicalSummary inScope(Scope scope, ClinicalSummary s) {
        if (!s.getTenantId().equals(scope.tenantId()) || !s.getHospitalId().equals(scope.hospitalId())) {
            throw new ResourceNotFoundException("SUMMARY_NOT_FOUND", "Summary not found.");
        }
        return s;
    }

    private static String sourceType(String summaryType) {
        if (SummaryAssembler.OPD.equals(summaryType)) {
            return "ENCOUNTER";
        }
        if (SummaryAssembler.IPD.equals(summaryType)) {
            return "ADMISSION";
        }
        throw new BusinessRuleException("SUMMARY_TYPE_INVALID", "Unknown summary type.");
    }

    private static boolean has(Scope scope, String... authorities) {
        for (String a : authorities) {
            if (scope.actor().has(a)) {
                return true;
            }
        }
        return false;
    }

    private static void require(Scope scope, String... authorities) {
        if (!has(scope, authorities)) {
            throw new ScopeViolationException("SUMMARY_ACCESS_DENIED", "You do not have access to this summary.");
        }
    }

    private static UUID actorId(Scope scope) {
        return scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId();
    }

    private void event(ClinicalSummary s, String event, String note) {
        ClinicalSummaryEvent e = new ClinicalSummaryEvent();
        e.setSummaryId(s.getId());
        e.setEvent(event);
        var actor = ActorResolver.currentOptional().orElse(null);
        e.setActorId(actor == null ? null : actor.staffId() != null ? actor.staffId() : actor.userId());
        e.setActorName(ActorResolver.currentDisplayName());
        e.setOccurredAt(Instant.now());
        e.setNote(note);
        events.save(e);
    }

    private SummaryView view(Scope scope, ClinicalSummary s) {
        List<ClinicalSummary> all = summaries.findBySourceTypeAndSourceIdOrderByVersionNumberDesc(s.getSourceType(), s.getSourceId());
        boolean drafts = has(scope, PREPARE, FINALIZE);
        List<SummaryRow> versions = all.stream().filter(x -> drafts || !DRAFT.equals(x.getStatus())).map(ClinicalSummaryService::row).toList();
        List<EventView> history = events.findBySummaryIdInOrderByOccurredAtAsc(all.stream().map(ClinicalSummary::getId).toList()).stream()
                .map(e -> new EventView(e.getEvent(), e.getActorName(), e.getOccurredAt(), e.getNote())).toList();
        return new SummaryView(row(s), read(s.getSnapshot()), read(s.getClinicianInput()),
                s.getSignatureBlock() == null ? null : read(s.getSignatureBlock()), history, versions, s.getRowVersion());
    }

    static SummaryRow row(ClinicalSummary s) {
        return new SummaryRow(s.getId(), s.getSummaryType(), s.getSourceType(), s.getSourceId(), s.getSummaryNumber(), s.getVersionNumber(),
                s.getStatus(), s.getPatientId(), s.getPatientName(), s.getPatientUhid(), s.getDepartmentName(), s.getDoctorName(),
                s.getPeriodStart(), s.getPeriodEnd(), s.getGeneratedAt(), s.getGeneratedByName(), s.getFinalizedAt(), s.getFinalizedByName(),
                s.getAmendmentReason(), s.getSupersedesId(), s.getSupersededAt());
    }

    private static String filename(ClinicalSummary s) {
        return (s.getSummaryNumber() + "-v" + s.getVersionNumber()).replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private String write(Object o) {
        return json.writeValueAsString(o);
    }

    private Map<String, Object> read(String s) {
        return s == null ? Map.of() : json.readValue(s, MAP);
    }

    static String sha256(String s) {
        return sha256(s.getBytes(StandardCharsets.UTF_8));
    }

    static String sha256(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean same(Object a, Object b) {
        return Objects.equals(a, b);
    }
}
