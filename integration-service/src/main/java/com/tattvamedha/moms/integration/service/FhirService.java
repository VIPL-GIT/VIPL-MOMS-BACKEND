package com.tattvamedha.moms.integration.service;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Minimal FHIR R4 mapping for interoperability groundwork (e.g. ABDM health-information exchange). This produces
 * structurally valid FHIR R4 Patient resources; it is NOT an ABDM-certified HIP/HIU implementation - certification
 * requires ABDM sandbox onboarding, consent-manager integration and profile conformance (NRCeS IG) testing.
 */
@Service
@RequiredArgsConstructor
public class FhirService {

    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Transactional
    public Map<String, Object> patient(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        PatientRef p = references.activePatient(scope, patientId);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.EXPORT, "FHIR_PATIENT_EXPORTED", "Patient", patientId, patientId, null);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("resourceType", "Patient");
        r.put("id", p.patientId().toString());
        r.put("identifier", List.of(
                Map.of("system", "urn:moms:tenant:" + p.tenantId() + ":uhid", "value", p.uhid()),
                Map.of("system", "urn:moms:hospital:" + p.hospitalId() + ":mrn", "value", p.mrn(),
                        "type", Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/v2-0203", "code", "MR"))))));
        r.put("active", "ACTIVE".equals(p.status()));
        r.put("name", List.of(Map.of("text", p.fullName())));
        r.put("gender", switch (p.gender() == null ? "" : p.gender()) {
            case "MALE" -> "male";
            case "FEMALE" -> "female";
            case "OTHER" -> "other";
            default -> "unknown";
        });
        if (p.dateOfBirth() != null) {
            r.put("birthDate", p.dateOfBirth().toString());
        }
        if (p.mobile() != null) {
            r.put("telecom", List.of(Map.of("system", "phone", "value", p.mobile(), "use", "mobile")));
        }
        r.put("meta", Map.of("source", "moms/" + p.hospitalId().toString().toLowerCase(Locale.ROOT)));
        return r;
    }
}
