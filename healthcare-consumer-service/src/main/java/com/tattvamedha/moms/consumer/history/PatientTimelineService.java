package com.tattvamedha.moms.consumer.history;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.history.HistoryCursor;
import com.tattvamedha.moms.common.history.HistoryPage;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.history.HistorySources;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.annotation.PreDestroy;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The longitudinal patient timeline. Each clinical service owns its records and answers one bounded, indexed
 * query per page ({@code /internal/history/events}); this service decides which patient records and hospitals
 * the caller may see, asks the sources in parallel, and merges the pages by (occurred time, source, key).
 *
 * <ul>
 *   <li>Patient identity: the patient plus every record merged into it (merges keep the original IDs in the
 *       clinical services, so their history follows the surviving record).</li>
 *   <li>Hospitals (staff): the current hospital, plus each other hospital where the patient is registered and the
 *       caller holds {@code patient.history.view} in that hospital. Hospitals left out are counted, not named.</li>
 *   <li>Patient app: every hospital of the organisation, patient-appropriate events only (released results,
 *       no internal notes or drafts).</li>
 *   <li>A source that fails is reported in {@code unavailable}; the rest of the page is still shown.</li>
 * </ul>
 * No history is copied or cached here, so there is nothing to reconcile: every page reads the owning services.
 */
@Service
public class PatientTimelineService {

    private static final Logger log = LoggerFactory.getLogger(PatientTimelineService.class);
    static final String VIEW_PERMISSION = "patient.history.view";

    /** Owning service and its path prefix. Order is irrelevant: pages are merged. */
    static final List<String[]> SOURCES = List.of(
            new String[] {"appointment-service", "/api/v1/appointments", "Appointments"},
            new String[] {"treatment-service", "/api/v1/treatments", "Consultations and treatment"},
            new String[] {"admission-service", "/api/v1/admissions", "Admissions"},
            new String[] {"laboratory-service", "/api/v1/laboratory", "Laboratory"},
            new String[] {"radiology-service", "/api/v1/radiology", "Radiology"},
            new String[] {"pharmacy-service", "/api/v1/pharmacy", "Pharmacy"},
            new String[] {"billing-service", "/api/v1/billing", "Billing"},
            new String[] {"records-service", "/api/v1/records", "Medical records"},
            new String[] {"telemedicine-service", "/api/v1/telemedicine", "Telemedicine"});

    public record Timeline(List<com.tattvamedha.moms.common.history.HistoryEvent> events, String nextCursor,
                           List<String> unavailable, List<UUID> hospitalIds, List<HospitalName> hospitals,
                           int otherHospitalsNotShown) {
    }

    /** Display name of a hospital whose records are included (so screens never show a bare ID). */
    public record HospitalName(UUID id, String name) {
    }

    private record CachedName(String name, long until) {
    }

    private final java.util.Map<UUID, CachedName> names = new java.util.concurrent.ConcurrentHashMap<>();

    private final JdbcTemplate jdbc;
    private final InternalServiceClient client;
    private final ScopeResolver scopes;
    private final CrossHospitalAccess crossHospital;
    private final AuditPublisher audit;
    private final org.springframework.transaction.support.TransactionTemplate tx;
    private final ExecutorService pool;
    private final long timeoutMillis;

    public PatientTimelineService(JdbcTemplate jdbc, InternalServiceClient client, ScopeResolver scopes,
                                  CrossHospitalAccess crossHospital, AuditPublisher audit,
                                  org.springframework.transaction.PlatformTransactionManager transactions,
                                  @Value("${moms.history.fan-out-threads:16}") int threads,
                                  @Value("${moms.history.source-timeout-ms:4000}") long timeoutMillis) {
        this.jdbc = jdbc;
        this.client = client;
        this.scopes = scopes;
        this.crossHospital = crossHospital;
        this.audit = audit;
        this.tx = new org.springframework.transaction.support.TransactionTemplate(transactions);
        this.pool = Executors.newFixedThreadPool(Math.max(2, threads), r -> {
            Thread t = new Thread(r, "patient-history");
            t.setDaemon(true);
            return t;
        });
        this.timeoutMillis = timeoutMillis;
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }

    /** Staff view (portal, MOMS Staff). */
    public Timeline forStaff(UUID patientId, String cursor, Instant from, Instant to, String categories, UUID hospitalFilter,
                             UUID encounterId, int size) {
        return forStaff(patientId, cursor, from, to, categories, hospitalFilter, encounterId, null, size);
    }

    /** Staff view with the Phase 25 admission filter (every encounter, order, round and consultation of one stay). */
    public Timeline forStaff(UUID patientId, String cursor, Instant from, Instant to, String categories, UUID hospitalFilter,
                             UUID encounterId, UUID admissionId, int size) {
        Scope scope = scopes.hospitalScope();
        List<UUID> patientIds = identity(scope.tenantId(), patientId);
        List<UUID> registered = jdbc.queryForList("""
                SELECT DISTINCT hospital_id FROM patient_registrations WHERE tenant_id = ? AND patient_id = ANY(?)""",
                UUID.class, scope.tenantId(), patientIds.toArray(new UUID[0]));
        if (!registered.contains(scope.hospitalId())) {
            throw new ResourceNotFoundException("PATIENT_NOT_FOUND", "Patient record was not found at this hospital.");
        }
        Set<UUID> allowed = new LinkedHashSet<>();
        allowed.add(scope.hospitalId());
        int withheld = 0;
        for (UUID h : registered) {
            if (!h.equals(scope.hospitalId())) {
                if (crossHospital.allowed(scope.actor().userId(), h, VIEW_PERMISSION)) {
                    allowed.add(h);
                } else {
                    withheld++;
                }
            }
        }
        List<UUID> hospitals = hospitalFilter == null ? List.copyOf(allowed)
                : allowed.contains(hospitalFilter) ? List.of(hospitalFilter) : List.of();
        if (hospitals.isEmpty()) {
            throw new com.tattvamedha.moms.common.exception.MomsException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED", "You do not have permission to view this patient's history at the selected hospital.");
        }
        Timeline t = fetch(scope.tenantId(), patientIds, hospitals, cursor, from, to, categories, encounterId, admissionId, false, size, withheld);
        // Audited in its own short transaction: no database connection is held while the sources are called.
        tx.executeWithoutResult(s -> audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS,
                "PATIENT_HISTORY_VIEWED", "Patient", patientId, patientId,
                "hospitals=" + hospitals.size() + (hospitals.size() > 1 ? " (cross-hospital)" : "")));
        log.info("Patient history page patientId={} hospitals={} events={} unavailable={}", patientId, hospitals.size(),
                t.events().size(), t.unavailable());
        return t;
    }

    /** MOMS Patient app: a patient linked to the signed-in account; every hospital of the organisation. */
    public Timeline forPatientApp(UUID tenantId, UUID patientId, String cursor, String categories, int size) {
        List<UUID> patientIds = identity(tenantId, patientId);
        List<UUID> hospitals = jdbc.queryForList("""
                SELECT DISTINCT hospital_id FROM patient_registrations WHERE tenant_id = ? AND patient_id = ANY(?)""",
                UUID.class, tenantId, patientIds.toArray(new UUID[0]));
        if (hospitals.isEmpty()) {
            return new Timeline(List.of(), null, List.of(), List.of(), List.of(), 0);
        }
        return fetch(tenantId, patientIds, hospitals, cursor, null, null, categories, null, null, true, size, 0);
    }

    /** The patient and the records merged into it (merged records keep their IDs in the clinical services). */
    private List<UUID> identity(UUID tenantId, UUID patientId) {
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM patients WHERE id = ? AND tenant_id = ?", Integer.class,
                patientId, tenantId);
        if (exists == null || exists == 0) {
            throw new ResourceNotFoundException("PATIENT_NOT_FOUND", "Patient record was not found.");
        }
        List<UUID> ids = new ArrayList<>();
        ids.add(patientId);
        ids.addAll(jdbc.queryForList("""
                WITH RECURSIVE m(id) AS (
                  SELECT source_patient_id FROM patient_merges WHERE tenant_id = ? AND survivor_patient_id = ?
                  UNION SELECT pm.source_patient_id FROM patient_merges pm JOIN m ON pm.survivor_patient_id = m.id
                    WHERE pm.tenant_id = ?)
                SELECT id FROM m LIMIT 50""", UUID.class, tenantId, patientId, tenantId));
        return ids;
    }

    private Timeline fetch(UUID tenantId, List<UUID> patientIds, List<UUID> hospitals, String cursor, Instant from, Instant to,
                           String categories, UUID encounterId, UUID admissionId, boolean patientAudience, int size, int withheld) {
        HistoryCursor.decode(cursor); // reject a malformed cursor before calling anyone
        int limit = Math.max(1, Math.min(size, 100));
        StringBuilder q = new StringBuilder("/internal/history/events?limit=").append(limit);
        patientIds.forEach(p -> q.append("&patientId=").append(p));
        hospitals.forEach(h -> q.append("&hospitalId=").append(h));
        if (cursor != null && !cursor.isBlank()) {
            q.append("&cursor=").append(enc(cursor));
        }
        if (from != null) {
            q.append("&from=").append(enc(from.toString()));
        }
        if (to != null) {
            q.append("&to=").append(enc(to.toString()));
        }
        if (categories != null && !HistorySources.categories(categories).isEmpty()) {
            q.append("&categories=").append(enc(String.join(",", HistorySources.categories(categories))));
        }
        if (encounterId != null) {
            q.append("&encounterId=").append(encounterId);
        }
        if (admissionId != null) {
            q.append("&admissionId=").append(admissionId);
        }
        if (patientAudience) {
            q.append("&patientAudience=true");
        }
        UUID headerHospital = hospitals.get(0);
        List<Future<HistoryPage>> futures = new ArrayList<>();
        java.util.Map<String, String> mdc = org.slf4j.MDC.getCopyOfContextMap(); // keeps the correlation ID downstream
        for (String[] s : SOURCES) {
            futures.add(pool.submit(() -> {
                if (mdc != null) {
                    org.slf4j.MDC.setContextMap(mdc);
                }
                try {
                    return client.getOptional(s[0], s[1] + q, tenantId, headerHospital,
                                    new ParameterizedTypeReference<ApiResponse<HistoryPage>>() { })
                            .map(ApiResponse::data).orElse(new HistoryPage(List.of(), null, List.of()));
                } finally {
                    org.slf4j.MDC.clear();
                }
            }));
        }
        List<HistoryPage> pages = new ArrayList<>();
        List<String> unavailable = new ArrayList<>();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        for (int i = 0; i < futures.size(); i++) {
            try {
                long wait = Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
                pages.add(futures.get(i).get(wait, TimeUnit.MILLISECONDS));
            } catch (Exception e) {
                futures.get(i).cancel(true);
                unavailable.add(SOURCES.get(i)[2]);
                log.warn("History source failed service={} error={}", SOURCES.get(i)[0], e.getClass().getSimpleName());
            }
        }
        HistoryPage merged = HistoryQueryRunner.merge(pages, limit, unavailable);
        return new Timeline(merged.events(), merged.nextCursor(), merged.unavailable(), hospitals,
                hospitals.stream().map(h -> new HospitalName(h, hospitalName(h))).toList(), withheld);
    }

    /** Hospital names from hospital-service, cached for 10 minutes; a lookup failure shows a neutral label. */
    private String hospitalName(UUID hospitalId) {
        CachedName c = names.get(hospitalId);
        if (c != null && c.until() > System.currentTimeMillis()) {
            return c.name();
        }
        try {
            String name = client.getOptional("hospital-service", "/api/v1/internal/hospitals/" + hospitalId + "/scope", null, null,
                            new ParameterizedTypeReference<com.tattvamedha.moms.common.security.RemoteHospitalDirectory.HospitalScope>() { })
                    .map(com.tattvamedha.moms.common.security.RemoteHospitalDirectory.HospitalScope::hospitalName)
                    .orElse("Hospital");
            if (names.size() > 5_000) {
                names.clear();
            }
            names.put(hospitalId, new CachedName(name, System.currentTimeMillis() + 600_000));
            return name;
        } catch (RuntimeException e) {
            log.warn("Hospital name lookup failed hospitalId={} error={}", hospitalId, e.getClass().getSimpleName());
            return "Hospital";
        }
    }

    private static String enc(String v) {
        return URLEncoder.encode(v, StandardCharsets.UTF_8);
    }
}
