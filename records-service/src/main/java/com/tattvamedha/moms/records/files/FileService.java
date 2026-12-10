package com.tattvamedha.moms.records.files;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.files.FileReferenceClient.FileRef;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.records.files.FileCategory.SizeGroup;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * The central file store: the only place in MOMS that writes, reads or removes uploaded files. Business services keep
 * a file id and use {@link #attach}/{@link #retire} (through the internal API) when one of their records starts or
 * stops using a file.
 */
@Service
public class FileService {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private static final Logger log = LoggerFactory.getLogger(FileService.class);
    private static final List<String> PATIENT_CARE_READ = List.of("healthcare.consumer.read", "appointment.read",
            "treatment.read", "records.read", "admission.read", "emergency.manage");

    private final JdbcTemplate jdbc;
    private final FileStore store;
    private final FileSettingsService settings;
    private final ScopeResolver scopes;
    private final ObjectProvider<PatientSelfAccess> selfAccess;

    public FileService(JdbcTemplate jdbc, FileStore store, FileSettingsService settings, ScopeResolver scopes,
                       ObjectProvider<PatientSelfAccess> selfAccess) {
        this.jdbc = jdbc;
        this.store = store;
        this.settings = settings;
        this.scopes = scopes;
        this.selfAccess = selfAccess;
    }

    /** A stored file's metadata (never its location). */
    public record StoredFile(UUID id, UUID tenantId, UUID hospitalId, FileCategory category, String ownerType, UUID ownerId,
                             String storageKey, String originalFilename, String contentType, String extension,
                             long sizeBytes, String checksum, Integer imageWidth, Integer imageHeight, String thumbnailKey,
                             String status, boolean confidential, UUID createdBy, Instant createdAt,
                             UUID subjectPatientId, boolean patientVisible) {

        public FileRef ref() {
            return new FileRef(id, category.name(), ownerId, originalFilename, contentType, sizeBytes, checksum,
                    imageWidth, imageHeight, status);
        }

        public Map<String, Object> view() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("category", category.name());
            m.put("ownerType", ownerType);
            m.put("ownerId", ownerId);
            m.put("originalFilename", originalFilename);
            m.put("contentType", contentType);
            m.put("sizeBytes", sizeBytes);
            m.put("imageWidth", imageWidth);
            m.put("imageHeight", imageHeight);
            m.put("hasThumbnail", thumbnailKey != null);
            m.put("status", status);
            m.put("contentUrl", "/api/v1/files/" + id + "/content");
            m.put("createdAt", createdAt);
            return m;
        }
    }

    public record Content(StoredFile file, Path path, String contentType) {
    }

    // ------------------------------------------------------------------ upload

    /**
     * Stores an upload for a record (not yet linked to it). The record's service links it with {@link #attach}; an
     * upload that is never attached is removed after the configured retention. Not one transaction: the only
     * database write is the final insert, and a refused upload's failure record must be kept.
     */
    public StoredFile upload(FileCategory category, UUID ownerId, MultipartFile part) {
        long started = System.nanoTime();
        CurrentActor actor = ActorResolver.current();
        if (ownerId == null) {
            throw new BusinessRuleException("FILE_OWNER_REQUIRED", "Choose the record this file belongs to.");
        }
        UUID tenantId = uploadTenant(actor, category, ownerId);
        // An organisation logo belongs to the organisation, and a patient's outside report to the patient: neither is
        // tied to the hospital selected at the top of the page.
        UUID hospitalId = category == FileCategory.TENANT_LOGO || (category == FileCategory.EXTERNAL_REPORT && actor.tenantId() == null)
                ? null : optionalHospital();
        requireUpload(actor, category, ownerId);
        FileSettings rules = settings.effective(tenantId, hospitalId);
        if (part == null || part.isEmpty()) {
            fail(tenantId, hospitalId, category, "FILE_EMPTY");
            throw new BusinessRuleException("FILE_EMPTY", "Please choose a file to upload.");
        }
        long maxBytes = rules.maxBytes(category.sizeGroup());
        FileStore.Received received;
        try (InputStream in = part.getInputStream()) {
            received = store.receive(in, maxBytes, tooLarge(category, rules));
        } catch (BusinessRuleException ex) {
            fail(tenantId, hospitalId, category, ex.getCode());
            throw ex;
        } catch (IOException ex) {
            fail(tenantId, hospitalId, category, "READ_FAILED");
            throw new BusinessRuleException("FILE_UNREADABLE", "This file could not be uploaded. Please try again.");
        }
        Path temp = received.temp();
        String storageKey = null;
        try {
            FileSignatures.Detected detected = FileSignatures.detect(FileSignatures.head(temp, 16));
            if (detected == null || !accepted(category, detected, rules)) {
                fail(tenantId, hospitalId, category, "UNSUPPORTED_TYPE");
                throw new BusinessRuleException("FILE_TYPE_NOT_ALLOWED", unsupported(category, rules));
            }
            Integer width = null;
            Integer height = null;
            long size = received.size();
            String sha = received.sha256();
            if (detected.image() && "image/jpeg".equals(detected.contentType()) && !category.protectedRecord()
                    && Boolean.TRUE.equals(rules.autoOrientImages())) {
                int orientation = FileSignatures.jpegOrientation(temp);
                if (orientation > 1 && store.orient(temp, orientation, rules.imageQuality())) {
                    size = Files.size(temp);
                    sha = sha256(temp);
                }
            }
            if (detected.image()) {
                FileSignatures.Dimensions d = FileSignatures.dimensions(temp, detected.contentType());
                if (d == null) {
                    fail(tenantId, hospitalId, category, "IMAGE_UNREADABLE");
                    throw new BusinessRuleException("IMAGE_UNREADABLE", "Please choose a valid image.");
                }
                boolean resizable = !category.protectedRecord() && Boolean.TRUE.equals(rules.resizeLargeImages());
                if (d.width() > rules.maxImageWidth() || d.height() > rules.maxImageHeight()) {
                    if (resizable && store.shrink(temp, detected.contentType(), rules.maxImageWidth(), rules.maxImageHeight(), rules.imageQuality())) {
                        d = FileSignatures.dimensions(temp, detected.contentType());
                        size = Files.size(temp);
                        sha = sha256(temp);
                    } else {
                        fail(tenantId, hospitalId, category, "IMAGE_TOO_LARGE");
                        throw new BusinessRuleException("IMAGE_DIMENSIONS_TOO_LARGE", "Images must be at most "
                                + rules.maxImageWidth() + " × " + rules.maxImageHeight() + " pixels.");
                    }
                }
                width = d == null ? null : d.width();
                height = d == null ? null : d.height();
            }
            UUID id = UUID.randomUUID();
            String storedName = UUID.randomUUID() + detected.extension();
            storageKey = tenantId + "/" + category.folder(ownerId) + "/" + storedName;
            store.commit(temp, storageKey);
            String thumbKey = detected.image() && Boolean.TRUE.equals(rules.thumbnailsEnabled()) && !category.protectedRecord()
                    ? store.thumbnail(storageKey, detected.contentType(), rules.thumbnailSize(), rules.imageQuality()) : null;
            Timestamp now = Timestamp.from(Instant.now());
            jdbc.update("""
                    INSERT INTO file_objects (id, tenant_id, hospital_id, category, owner_type, owner_id, storage_key,
                        stored_filename, original_filename, content_type, file_extension, file_size_bytes, checksum_sha256,
                        image_width, image_height, thumbnail_key, status, created_by, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?)""",
                    id, tenantId, hospitalId, category.name(), category.ownerType(), ownerId, storageKey, storedName,
                    FileSignatures.safeDisplayName(part.getOriginalFilename()), detected.contentType(),
                    detected.extension().substring(1), size, sha, width, height, thumbKey, actor.userId(), now, now);
            log.info("File uploaded fileId={} category={} tenantId={} hospitalId={} bytes={} durationMs={}",
                    id, category, tenantId, hospitalId, size, (System.nanoTime() - started) / 1_000_000);
            return find(id);
        } catch (RuntimeException | IOException ex) {
            store.deleteQuietly(temp);
            if (storageKey != null) {
                store.delete(storageKey);
                store.delete(storageKey.replaceFirst("(\\.[a-z]+)$", "-thumb$1"));
            }
            if (ex instanceof RuntimeException re) throw re;
            throw new BusinessRuleException("FILE_UNREADABLE", "This file could not be uploaded. Please try again.");
        }
    }

    /** An upload not yet linked to any record may be cancelled by the person who uploaded it. */
    @Transactional
    public void cancelPending(UUID fileId) {
        CurrentActor actor = ActorResolver.current();
        // Only the uploader may cancel, so the uploader check is the boundary (works for platform and patient accounts).
        StoredFile f = findAny(fileId);
        if (f == null || "DELETED".equals(f.status())) throw notAvailable();
        if (!"PENDING".equals(f.status()) || !Objects.equals(f.createdBy(), actor.userId())) {
            throw new BusinessRuleException("FILE_IN_USE", "This file is in use. Remove it from its record instead.");
        }
        markDeleted(f);
    }

    // ------------------------------------------------------------------ business-service links (internal)

    /** Links a file to its record. Refused unless category, owner and organisation all match the upload. */
    @Transactional
    public StoredFile attach(UUID fileId, String category, UUID ownerId, Scope scope) {
        return attach(fileId, category, ownerId, null, scope);
    }

    /**
     * Links an uploaded file to its record. Idempotent: linking the same file to the same record again is harmless.
     * The link is unconfirmed until the owning service's own save commits ({@link #confirm}); if that save rolls
     * back, the service calls {@link #release} and the file waits for a retry or the normal clean-up.
     */
    @Transactional
    public StoredFile attach(UUID fileId, String category, UUID ownerId, UUID subjectPatientId, Scope scope) {
        StoredFile f = findInTenant(fileId, scope.tenantId());
        if (!f.category().name().equals(category)) {
            throw new BusinessRuleException("FILE_WRONG_KIND", "This file was uploaded for a different purpose. Please upload it again here.");
        }
        if (!f.ownerId().equals(ownerId)) {
            throw new BusinessRuleException("FILE_WRONG_RECORD", "This file was uploaded for a different record. Please upload it again here.");
        }
        if ("RETIRED".equals(f.status()) || "DELETED".equals(f.status())) {
            throw new ResourceNotFoundException("FILE_NOT_AVAILABLE", "The requested file is no longer available.");
        }
        jdbc.update("""
                UPDATE file_objects SET status = 'ATTACHED', attached_at = COALESCE(attached_at, now()),
                    hospital_id = COALESCE(hospital_id, ?), subject_patient_id = COALESCE(?, subject_patient_id),
                    updated_at = now(), version = version + 1
                WHERE id = ?""", scope.hospitalId(), subjectPatientId, fileId);
        log.info("File attached fileId={} category={} ownerId={}", fileId, category, ownerId);
        return find(fileId);
    }

    /** The record no longer uses the file. Photos and logos are removed after the retention; clinical files never. */
    @Transactional
    public void retire(UUID fileId, UUID ownerId, Scope scope) {
        StoredFile f = findInTenant(fileId, scope.tenantId());
        if (ownerId != null && !f.ownerId().equals(ownerId)) {
            throw new BusinessRuleException("FILE_WRONG_RECORD", "This file belongs to a different record.");
        }
        if ("ATTACHED".equals(f.status()) || "PENDING".equals(f.status())) {
            jdbc.update("UPDATE file_objects SET status = 'RETIRED', retired_at = now(), updated_at = now(), version = version + 1 WHERE id = ?", fileId);
            log.info("File retired fileId={} category={}", fileId, f.category());
        }
    }

    /** The owning service's save committed: the link is final. */
    @Transactional
    public void confirm(UUID fileId, UUID ownerId, Scope scope) {
        StoredFile f = findInTenant(fileId, scope.tenantId());
        if (!f.ownerId().equals(ownerId)) {
            throw new BusinessRuleException("FILE_WRONG_RECORD", "This file belongs to a different record.");
        }
        jdbc.update("UPDATE file_objects SET link_confirmed_at = COALESCE(link_confirmed_at, now()), updated_at = now() WHERE id = ? AND status = 'ATTACHED'", fileId);
    }

    /**
     * The owning service's save rolled back after the file was linked: the link is undone (back to waiting), so the
     * person can retry and an abandoned upload is removed by the normal clean-up. A confirmed link is never undone.
     */
    @Transactional
    public void release(UUID fileId, UUID ownerId, Scope scope) {
        StoredFile f = findInTenant(fileId, scope.tenantId());
        if (!f.ownerId().equals(ownerId)) {
            throw new BusinessRuleException("FILE_WRONG_RECORD", "This file belongs to a different record.");
        }
        int n = jdbc.update("""
                UPDATE file_objects SET status = 'PENDING', attached_at = NULL, updated_at = now(), version = version + 1
                WHERE id = ? AND status = 'ATTACHED' AND link_confirmed_at IS NULL""", fileId);
        if (n > 0) log.warn("File link undone after the owning save failed fileId={} category={}", fileId, f.category());
    }

    /**
     * The owning report was released: its attachments become visible to the patient in the MOMS Patient app
     * (never before, and never files marked confidential). Returns how many files were released.
     */
    @Transactional
    public int releaseToPatient(String category, UUID ownerId, UUID patientId, Scope scope) {
        FileCategory c = FileCategory.valueOf(category);
        if (c.view() != FileCategory.View.LABORATORY && c.view() != FileCategory.View.IMAGING && c.view() != FileCategory.View.PROCEDURE) {
            throw new BusinessRuleException("FILE_RELEASE_NOT_SUPPORTED", "Only laboratory, imaging and procedure attachments are released to patients.");
        }
        return jdbc.update("""
                UPDATE file_objects SET patient_visible = TRUE, subject_patient_id = ?, updated_at = now()
                WHERE tenant_id = ? AND category = ? AND owner_id = ? AND status = 'ATTACHED'""",
                patientId, scope.tenantId(), c.name(), ownerId);
    }

    /** Attached files of one record that the signed-in person may see (staff, or the patient for released files). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listForOwner(String category, UUID ownerId) {
        FileCategory c = FileCategory.valueOf(category);
        CurrentActor actor = ActorResolver.current();
        List<StoredFile> rows = actor.tenantId() != null
                ? jdbc.query("SELECT * FROM file_objects WHERE tenant_id = ? AND category = ? AND owner_id = ? AND status = 'ATTACHED' ORDER BY created_at",
                        this::row, actor.tenantId(), c.name(), ownerId)
                : jdbc.query("SELECT * FROM file_objects WHERE category = ? AND owner_id = ? AND status = 'ATTACHED' ORDER BY created_at",
                        this::row, c.name(), ownerId);
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        RuntimeException refused = null;
        for (StoredFile f : rows) {
            try {
                findVisible(f.id());
                out.add(f.view());
            } catch (ScopeViolationException | ResourceNotFoundException ex) {
                refused = ex;
            }
        }
        // Staff who may not see this kind of file are told so, rather than shown an empty list.
        if (out.isEmpty() && refused instanceof ScopeViolationException && actor.tenantId() != null) {
            throw refused;
        }
        return out;
    }

    /** Marks a clinical document's file confidential (patients cannot open it in the app). */
    @Transactional
    public void setConfidential(UUID fileId, boolean confidential) {
        jdbc.update("UPDATE file_objects SET confidential = ?, updated_at = now() WHERE id = ?", confidential, fileId);
    }

    // ------------------------------------------------------------------ reading

    public StoredFile metadata(UUID fileId) {
        StoredFile f = findVisible(fileId);
        return f;
    }

    /** The bytes of a file the caller may see; the preview when asked for and available. */
    public Content content(UUID fileId, boolean thumbnail) {
        StoredFile f = findVisible(fileId);
        String key = thumbnail && f.thumbnailKey() != null ? f.thumbnailKey() : f.storageKey();
        if (!store.exists(key)) {
            log.error("Stored file missing on disk fileId={} category={}", f.id(), f.category());
            throw new ResourceNotFoundException("FILE_NOT_AVAILABLE", "The requested file is no longer available.");
        }
        return new Content(f, store.resolve(key), f.contentType());
    }

    /** Categories whose owning service checks access itself and reads the bytes over the internal API. */
    static final java.util.Set<FileCategory> SERVICE_READ_CATEGORIES = java.util.EnumSet.of(FileCategory.TELE_ATTACHMENT);

    /**
     * Service callers only: the bytes of an attached file of a service-checked category, for the owner and organisation
     * the caller names. The calling service has already decided that its user may see the owner record.
     */
    public Content internalContent(UUID fileId, String category, UUID ownerId, UUID tenantId) {
        StoredFile f = findAny(fileId);
        if (f == null || !"ATTACHED".equals(f.status()) || !SERVICE_READ_CATEGORIES.contains(f.category())
                || !f.category().name().equals(category) || !Objects.equals(f.ownerId(), ownerId)
                || !Objects.equals(f.tenantId(), tenantId)) {
            throw notAvailable();
        }
        if (!store.exists(f.storageKey())) throw notAvailable();
        return new Content(f, store.resolve(f.storageKey()), f.contentType());
    }

    /** Image categories that may be shown on public hospital pages (once the owner record is published). */
    static final java.util.Set<FileCategory> PUBLIC_IMAGE_CATEGORIES = java.util.EnumSet.of(FileCategory.HOSPITAL_LOGO,
            FileCategory.DEPARTMENT_IMAGE, FileCategory.STAFF_PHOTO);

    /**
     * Public discovery (service callers only): the bytes of an attached logo, department picture or staff photo, and only
     * for the owner the caller names. Whether the owner is published is checked by the caller (healthcare-consumer).
     */
    public Content publicImage(UUID fileId, String category, UUID ownerId, boolean thumbnail) {
        StoredFile f = findAny(fileId);
        if (f == null || !"ATTACHED".equals(f.status()) || f.confidential() || !PUBLIC_IMAGE_CATEGORIES.contains(f.category())
                || !f.category().name().equals(category) || !Objects.equals(f.ownerId(), ownerId)) {
            throw notAvailable();
        }
        String key = thumbnail && f.thumbnailKey() != null ? f.thumbnailKey() : f.storageKey();
        if (!store.exists(key)) throw notAvailable();
        return new Content(f, store.resolve(key), f.contentType());
    }

    private StoredFile findVisible(UUID fileId) {
        CurrentActor actor = ActorResolver.current();
        StoredFile f = findAny(fileId);
        if (f == null || "DELETED".equals(f.status()) || "RETIRED".equals(f.status())) {
            throw notAvailable();
        }
        if ("PENDING".equals(f.status())) {
            if (!Objects.equals(f.createdBy(), actor.userId())) throw notAvailable();
            return f;
        }
        if (actor.primeSuperAdmin()) return f;
        if (actor.tenantId() == null) {
            // MOMS Patient app: only files of a patient linked to this account.
            if (patientSelf(f) && !f.confidential()) return f;
            if (f.patientVisible() && f.subjectPatientId() != null && !f.confidential() && patientLinked(f.subjectPatientId(), f.tenantId())) return f;
            if (f.category().view() == FileCategory.View.ORGANISATION && patientAppTenant(f.tenantId())) return f;
            throw notAvailable();
        }
        if (!actor.tenantId().equals(f.tenantId())) {
            throw notAvailable();
        }
        boolean allowed = switch (f.category().view()) {
            case ORGANISATION -> true;
            case PATIENT_CARE -> actor.hasAny(PATIENT_CARE_READ.toArray(String[]::new));
            case CLINICAL_RECORD -> actor.has("records.read") && sameHospital(actor, f);
            case STAFF_RECORD -> actor.hasAny(FileCategory.StaffAuthorities.READ.toArray(String[]::new))
                    || f.ownerId().equals(actor.staffId());
            case LABORATORY -> actor.hasAny("laboratory.read", "laboratory.result.enter", "laboratory.result.verify", "treatment.read")
                    && sameHospital(actor, f);
            case IMAGING -> actor.hasAny("radiology.read", "radiology.report.write", "radiology.report.verify", "treatment.read")
                    && sameHospital(actor, f);
            case PROCEDURE -> actor.hasAny("treatment.read", "procedure.perform", "procedure.report", "procedure.verify")
                    && sameHospital(actor, f);
            case BILLING -> actor.hasAny("billing.read", "billing.invoice.create", "billing.payment.collect") && sameHospital(actor, f);
            // A patient's outside report belongs to the patient, not to one hospital: clinicians of the organisation may read it.
            case EXTERNAL_REPORT -> actor.hasAny("records.read", "treatment.read");
            // Opened only through telemedicine-service, which checks the referral (see internalContent).
            case TELEMEDICINE -> false;
        };
        if (!allowed) {
            log.warn("File access refused fileId={} category={} userId={}", f.id(), f.category(), actor.userId());
            throw new ScopeViolationException("FILE_ACCESS_DENIED", "You do not have permission to view this document.");
        }
        return f;
    }

    private boolean sameHospital(CurrentActor actor, StoredFile f) {
        if (f.hospitalId() == null) return true;
        UUID working = optionalHospital();
        return working == null ? actor.hospitalId() == null : working.equals(f.hospitalId());
    }

    private boolean patientSelf(StoredFile f) {
        if (!"PATIENT".equals(f.ownerType())) return false;
        PatientSelfAccess access = selfAccess.getIfAvailable();
        if (access == null) return false;
        try {
            return access.links().stream().anyMatch(l -> l.patientId().equals(f.ownerId()) && l.tenantId().equals(f.tenantId()));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private boolean patientLinked(UUID patientId, UUID tenantId) {
        PatientSelfAccess access = selfAccess.getIfAvailable();
        if (access == null) return false;
        try {
            return access.links().stream().anyMatch(l -> l.patientId().equals(patientId) && l.tenantId().equals(tenantId));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private boolean patientAppTenant(UUID tenantId) {
        PatientSelfAccess access = selfAccess.getIfAvailable();
        if (access == null) return false;
        try {
            return access.links().stream().anyMatch(l -> l.tenantId().equals(tenantId));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    // ------------------------------------------------------------------ rules for the client

    /** The rules the upload screens show and pre-check (the server enforces the same values). */
    public Map<String, Object> clientRules() {
        UUID tenantId = ActorResolver.current().tenantId() != null || ActorResolver.current().primeSuperAdmin()
                ? safeTenant() : null;
        FileSettings r = settings.effective(tenantId, tenantId == null ? null : optionalHospital());
        Map<String, Object> categories = new LinkedHashMap<>();
        for (FileCategory c : FileCategory.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("maxBytes", r.maxBytes(c.sizeGroup()));
            m.put("maxMegabytes", r.maxMegabytes(c.sizeGroup()));
            m.put("types", acceptedTypes(c, r));
            m.put("hint", hint(c, r));
            categories.put(c.name(), m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("megabyteBytes", r.megabyteBytes());
        out.put("maxFilesPerUpload", r.maxFilesPerUpload());
        out.put("maxImageWidth", r.maxImageWidth());
        out.put("maxImageHeight", r.maxImageHeight());
        out.put("minRecommendedImageWidth", r.minRecommendedImageWidth());
        out.put("minRecommendedImageHeight", r.minRecommendedImageHeight());
        out.put("categories", categories);
        return out;
    }

    private UUID safeTenant() {
        try {
            return scopes.tenantScope();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    static List<String> acceptedTypes(FileCategory c, FileSettings r) {
        if (c.kind() == FileCategory.Kind.IMAGE) return r.allowedImageTypes();
        List<String> all = new java.util.ArrayList<>(r.allowedImageTypes());
        all.addAll(r.allowedDocumentTypes());
        return all;
    }

    static String hint(FileCategory c, FileSettings r) {
        String names = String.join(", ", acceptedTypes(c, r).stream().map(FileService::shortName).toList());
        int idx = names.lastIndexOf(", ");
        if (idx > 0) names = names.substring(0, idx) + " or " + names.substring(idx + 2);
        return names + ". Maximum " + r.maxMegabytes(c.sizeGroup()) + " MB.";
    }

    static String shortName(String type) {
        return switch (type) {
            case "image/jpeg" -> "JPG";
            case "image/png" -> "PNG";
            case "image/webp" -> "WebP";
            case "application/pdf" -> "PDF";
            default -> type;
        };
    }

    private static boolean accepted(FileCategory c, FileSignatures.Detected d, FileSettings r) {
        return acceptedTypes(c, r).contains(d.contentType());
    }

    private static String tooLarge(FileCategory c, FileSettings r) {
        int mb = r.maxMegabytes(c.sizeGroup());
        return c.isPhoto() ? "Profile photos must be " + mb + " MB or smaller."
                : c.sizeGroup() == SizeGroup.LOGO ? "Logos must be " + mb + " MB or smaller."
                : "This file exceeds the allowed upload size of " + mb + " MB.";
    }

    private static String unsupported(FileCategory c, FileSettings r) {
        return c.kind() == FileCategory.Kind.IMAGE ? "Please choose a supported image (" + hint(c, r).split("\\.")[0] + ")."
                : "Please select a supported image or PDF file.";
    }

    // ------------------------------------------------------------------ permissions

    /**
     * The organisation an upload belongs to. Most uploads use the caller's organisation (an administrator above one
     * organisation chooses it at the top of the page). An organisation logo belongs to the organisation being edited,
     * so a platform administrator needs no organisation selected and an organisation's own administrator can only
     * upload their own logo. A patient uploading an outside report must be linked to that patient record.
     */
    UUID uploadTenant(CurrentActor actor, FileCategory category, UUID ownerId) {
        if (category == FileCategory.TENANT_LOGO) {
            if (actor.primeSuperAdmin() || actor.tenantId() == null && actor.has("tenant.update")) {
                return ownerId;
            }
            if (actor.tenantId() != null && actor.tenantId().equals(ownerId)) {
                return ownerId;
            }
            throw new ScopeViolationException("FILE_UPLOAD_DENIED", "You can only change the logo of your own organisation.");
        }
        if (category == FileCategory.EXTERNAL_REPORT && actor.tenantId() == null && !actor.primeSuperAdmin()) {
            PatientSelfAccess access = selfAccess.getIfAvailable();
            if (access == null) {
                throw new ScopeViolationException("FILE_UPLOAD_DENIED", "You do not have permission to upload this file.");
            }
            return access.require(ownerId).tenantId();
        }
        return scopes.tenantScope();
    }

    private void requireUpload(CurrentActor actor, FileCategory category, UUID ownerId) {
        if (actor.primeSuperAdmin()) return;
        if (category == FileCategory.EXTERNAL_REPORT && actor.tenantId() == null) {
            // MOMS Patient app: the account is linked to this patient (checked in uploadTenant) and may upload reports.
            if (actor.has("patient.self.upload")) return;
            throw new ScopeViolationException("FILE_UPLOAD_DENIED", "Uploading reports is not enabled for your account. Sign out and sign in again.");
        }
        if (actor.hasAny(category.uploadAuthorities().toArray(String[]::new))) return;
        if ((category == FileCategory.STAFF_PHOTO) && ownerId.equals(actor.staffId())) return;
        throw new ScopeViolationException("FILE_UPLOAD_DENIED", "You do not have permission to upload this file.");
    }

    private UUID optionalHospital() {
        try {
            return scopes.hospitalScope().hospitalId();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    // ------------------------------------------------------------------ clean-up

    /**
     * Hourly: removes uploads never linked to a record, retired photos/logos past their retention, and abandoned
     * temporary files. Clinical and legal documents are only ever retired, never deleted automatically.
     */

    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(fixedDelayString = "${moms.files.cleanup-interval-ms:3600000}", initialDelayString = "${moms.files.cleanup-initial-delay-ms:300000}")
    public void scheduledCleanupOnSchedule() {
        if (jobLock == null) {
            scheduledCleanup();
            return;
        }
        jobLock.runExclusive("records.file-cleanup", java.time.Duration.ofHours(1), java.time.Duration.ofMinutes(5), () -> scheduledCleanup());
    }

    public void scheduledCleanup() {
        try {
            cleanup(Instant.now());
        } catch (RuntimeException ex) {
            log.error("File clean-up failed cause={}", ex.getClass().getSimpleName());
        }
    }

    public record CleanupResult(int pendingRemoved, int retiredRemoved, int tempRemoved) {
    }

    @Transactional
    public CleanupResult cleanup(Instant now) {
        FileSettings rules = settings.effective(null, null);
        if (!Boolean.TRUE.equals(rules.cleanupEnabled())) return new CleanupResult(0, 0, 0);
        Timestamp pendingCutoff = Timestamp.from(now.minus(rules.pendingUploadRetentionHours(), ChronoUnit.HOURS));
        Timestamp retiredCutoff = Timestamp.from(now.minus(rules.retiredFileRetentionDays(), ChronoUnit.DAYS));
        List<StoredFile> pending = jdbc.query("SELECT * FROM file_objects WHERE status = 'PENDING' AND created_at < ? LIMIT 500",
                this::row, pendingCutoff);
        List<String> protectedCategories = java.util.Arrays.stream(FileCategory.values())
                .filter(FileCategory::protectedRecord).map(Enum::name).toList();
        List<StoredFile> retired = jdbc.query("SELECT * FROM file_objects WHERE status = 'RETIRED' AND retired_at < ? LIMIT 500",
                this::row, retiredCutoff).stream().filter(f -> !protectedCategories.contains(f.category().name())).toList();
        pending.forEach(this::markDeleted);
        retired.forEach(this::markDeleted);
        int temp = store.cleanIncoming(Duration.ofHours(6));
        if (!pending.isEmpty() || !retired.isEmpty() || temp > 0) {
            log.info("File clean-up pendingRemoved={} retiredRemoved={} tempRemoved={}", pending.size(), retired.size(), temp);
        }
        return new CleanupResult(pending.size(), retired.size(), temp);
    }

    private void markDeleted(StoredFile f) {
        store.delete(f.storageKey());
        store.delete(f.thumbnailKey());
        jdbc.update("UPDATE file_objects SET status = 'DELETED', deleted_at = now(), updated_at = now(), version = version + 1 WHERE id = ?", f.id());
    }

    // ------------------------------------------------------------------ overview

    /** Storage health for administrators. The location is only included for platform administrators. */
    public Map<String, Object> overview(boolean platformView, UUID tenantId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", "LOCAL");
        out.put("healthy", store.problem() == null);
        out.put("problem", store.problem());
        if (platformView) {
            out.put("location", store.root().toString());
            long[] space = store.space();
            if (space != null) {
                out.put("availableBytes", space[0]);
                out.put("totalBytes", space[1]);
            }
            out.put("serverCeilingBytes", settings.ceilingBytes());
        }
        String where = platformView && tenantId == null ? "" : " AND tenant_id = ?";
        Object[] args = platformView && tenantId == null ? new Object[0] : new Object[] {tenantId};
        out.put("files", jdbc.queryForObject("SELECT count(*) FROM file_objects WHERE status = 'ATTACHED'" + where, Long.class, args));
        out.put("usedBytes", jdbc.queryForObject("SELECT coalesce(sum(file_size_bytes), 0) FROM file_objects WHERE status IN ('ATTACHED','PENDING','RETIRED')" + where, Long.class, args));
        out.put("pending", jdbc.queryForObject("SELECT count(*) FROM file_objects WHERE status = 'PENDING'" + where, Long.class, args));
        // Linked, but the owning record's save never confirmed it (a crash between the two steps). Reported, never deleted.
        out.put("unconfirmedLinks", jdbc.queryForObject("SELECT count(*) FROM file_objects WHERE status = 'ATTACHED' AND link_confirmed_at IS NULL"
                + " AND attached_at < now() - interval '1 hour'" + where, Long.class, args));
        out.put("byCategory", jdbc.queryForList("SELECT category, count(*) AS files, sum(file_size_bytes) AS bytes FROM file_objects WHERE status = 'ATTACHED'"
                + where + " GROUP BY category ORDER BY category", args));
        out.put("failuresLast7Days", jdbc.queryForObject("SELECT count(*) FROM file_upload_failures WHERE created_at > now() - interval '7 days'"
                + where, Long.class, args));
        List<StoredFile> recent = jdbc.query("SELECT * FROM file_objects WHERE status = 'ATTACHED'" + where + " ORDER BY created_at DESC LIMIT 200", this::row, args);
        out.put("missingInRecentSample", recent.stream().filter(f -> !store.exists(f.storageKey())).count());
        return out;
    }

    // ------------------------------------------------------------------ rows

    private void fail(UUID tenantId, UUID hospitalId, FileCategory c, String reason) {
        try {
            jdbc.update("INSERT INTO file_upload_failures (id, tenant_id, hospital_id, category, reason_code, created_at) VALUES (?, ?, ?, ?, ?, now())",
                    UUID.randomUUID(), tenantId, hospitalId, c.name(), reason);
        } catch (RuntimeException ignored) {
            log.debug("Upload failure could not be counted");
        }
        log.warn("Upload refused category={} tenantId={} reason={}", c, tenantId, reason);
    }

    private static ResourceNotFoundException notAvailable() {
        return new ResourceNotFoundException("FILE_NOT_AVAILABLE", "The requested file is no longer available.");
    }

    public StoredFile find(UUID id) {
        StoredFile f = findAny(id);
        if (f == null) throw notAvailable();
        return f;
    }

    private StoredFile findAny(UUID id) {
        List<StoredFile> rows = jdbc.query("SELECT * FROM file_objects WHERE id = ?", this::row, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private StoredFile findInTenant(UUID id, UUID tenantId) {
        StoredFile f = findAny(id);
        if (f == null || !f.tenantId().equals(tenantId)) throw notAvailable();
        return f;
    }

    private StoredFile row(ResultSet rs, int i) throws SQLException {
        return new StoredFile((UUID) rs.getObject("id"), (UUID) rs.getObject("tenant_id"), (UUID) rs.getObject("hospital_id"),
                FileCategory.valueOf(rs.getString("category")), rs.getString("owner_type"), (UUID) rs.getObject("owner_id"),
                rs.getString("storage_key"), rs.getString("original_filename"), rs.getString("content_type"),
                rs.getString("file_extension"), rs.getLong("file_size_bytes"), rs.getString("checksum_sha256"),
                (Integer) rs.getObject("image_width"), (Integer) rs.getObject("image_height"), rs.getString("thumbnail_key"),
                rs.getString("status"), rs.getBoolean("confidential"), (UUID) rs.getObject("created_by"),
                rs.getTimestamp("created_at").toInstant(), (UUID) rs.getObject("subject_patient_id"), rs.getBoolean("patient_visible"));
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) d.update(buf, 0, n);
            return HexFormat.of().formatHex(d.digest());
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
    }
}
