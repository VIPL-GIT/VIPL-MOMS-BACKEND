package com.tattvamedha.moms.records.summary;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Phase 23: reads what a summary needs from the services that own it (treatment, admission, laboratory, radiology,
 * hospital, patient registry, administration), with the service token and the caller's hospital. records-service
 * never reads another service's tables.
 */
@Component
public class SummarySources {

    private static final ParameterizedTypeReference<ApiResponse<Map<String, Object>>> ONE = new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<ApiResponse<List<Map<String, Object>>>> MANY = new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<Map<String, Object>> PLAIN = new ParameterizedTypeReference<>() { };

    private final InternalServiceClient client;
    private final JdbcTemplate jdbc;
    private final com.tattvamedha.moms.records.files.FileStore store;

    public SummarySources(InternalServiceClient client, JdbcTemplate jdbc, com.tattvamedha.moms.records.files.FileStore store) {
        this.client = client;
        this.jdbc = jdbc;
        this.store = store;
    }

    public Map<String, Object> encounter(Scope s, UUID encounterId) {
        return one("treatment-service", "/api/v1/treatments/internal/summary-source/encounters/" + encounterId, s, "Encounter");
    }

    public Map<String, Object> admissionTreatment(Scope s, UUID admissionId, UUID encounterId) {
        return one("treatment-service", "/api/v1/treatments/internal/summary-source/admissions/" + admissionId
                + (encounterId == null ? "" : "?encounterId=" + encounterId), s, "Admission treatment record");
    }

    public Map<String, Object> admission(Scope s, UUID admissionId) {
        return one("admission-service", "/api/v1/admissions/internal/summary-source/" + admissionId, s, "Admission");
    }

    public List<Map<String, Object>> lab(Scope s, List<UUID> encounterIds) {
        return many("laboratory-service", "/api/v1/laboratory/internal/summary-source?encounterIds=" + ids(encounterIds), s, encounterIds);
    }

    public List<Map<String, Object>> radiology(Scope s, List<UUID> encounterIds) {
        return many("radiology-service", "/api/v1/radiology/internal/summary-source?encounterIds=" + ids(encounterIds), s, encounterIds);
    }

    public Map<String, Object> patient(Scope s, UUID patientId) {
        return one("healthcare-consumer-service", "/api/v1/healthcare-consumers/patients/" + patientId + "/summary", s, "Patient");
    }

    public Map<String, Object> hospital(Scope s) {
        return client.getOptional("hospital-service", "/api/v1/internal/hospitals/" + s.hospitalId() + "/document-header",
                s.tenantId(), s.hospitalId(), PLAIN).orElse(Map.of("hospitalName", "Hospital"));
    }

    /** Specialty and registration of the signing doctor, as recorded in their professional profile (may be empty). */
    public Map<String, Object> signatureBlock(Scope s, UUID staffId) {
        if (staffId == null) {
            return Map.of();
        }
        return client.getOptional("administration-service", "/api/v1/administration/internal/clinicians/" + staffId
                + "/signature-block?tenantId=" + s.tenantId(), s.tenantId(), s.hospitalId(), PLAIN).orElse(Map.of());
    }

    /** The hospital logo bytes from this service's own file store, or null. */
    public byte[] logo(Object logoFileId) {
        if (logoFileId == null) {
            return null;
        }
        try {
            List<String> keys = jdbc.queryForList("SELECT storage_key FROM file_objects WHERE id = ? AND status = 'ATTACHED'",
                    String.class, UUID.fromString(String.valueOf(logoFileId)));
            if (keys.isEmpty() || !store.exists(keys.get(0))) {
                return null;
            }
            return java.nio.file.Files.readAllBytes(store.resolve(keys.get(0)));
        } catch (Exception e) {
            return null; // a document is never refused because of its logo
        }
    }

    private Map<String, Object> one(String service, String path, Scope s, String what) {
        return client.getOptional(service, path, s.tenantId(), s.hospitalId(), ONE).map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException(what.toUpperCase().replace(' ', '_') + "_NOT_FOUND", what + " was not found at this hospital."));
    }

    private List<Map<String, Object>> many(String service, String path, Scope s, List<UUID> encounterIds) {
        if (encounterIds.isEmpty()) {
            return List.of();
        }
        return Optional.ofNullable(client.getOptional(service, path, s.tenantId(), s.hospitalId(), MANY).map(ApiResponse::data).orElse(null))
                .orElse(List.of());
    }

    private static String ids(List<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(","));
    }
}
