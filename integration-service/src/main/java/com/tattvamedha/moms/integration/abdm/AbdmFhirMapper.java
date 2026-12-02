package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * FHIR R4 document bundles for HIP care contexts, shaped after the ABDM / NRCeS document profiles (a Bundle of type
 * "document" whose first entry is a Composition typed with the SNOMED CT code of the record kind).
 *
 * <p>Scope, stated plainly: the Composition carries the record's safe one-line summary from the owning service, the
 * patient (UHID / MRN identifiers), the hospital and the clinician. Clinical detail resources (Observation,
 * MedicationRequest, DiagnosticReport with results, Condition) are not mapped yet, and the bundle has not been
 * validated against the NRCeS profiles; that is part of sandbox testing and certification.
 */
public final class AbdmFhirMapper {

    private AbdmFhirMapper() {
    }

    /** Record kinds (ABDM HI types) and their Composition type codes (SNOMED CT). */
    static final Map<String, String[]> TYPES = Map.of(
            "OPConsultation", new String[] {"371530004", "Clinical consultation report", "OPConsultRecord"},
            "Prescription", new String[] {"440545006", "Prescription record", "PrescriptionRecord"},
            "DiagnosticReport", new String[] {"721981007", "Diagnostic studies report", "DiagnosticReportRecord"},
            "DischargeSummary", new String[] {"373942005", "Discharge summary", "DischargeSummaryRecord"});

    public record CareContextFacts(String reference, String display, String hiType, Instant recordDate, String summary,
                                   String clinicianName) {
    }

    public static Map<String, Object> documentBundle(CareContextFacts cc, PatientRef patient, UUID hospitalId, String hospitalName,
                                                     String hipId) {
        String[] type = TYPES.getOrDefault(cc.hiType(), new String[] {"419891008", "Record artifact", "HealthDocumentRecord"});
        String patientUrl = "urn:uuid:" + patient.patientId();
        String orgUrl = "urn:uuid:" + hospitalId;
        UUID practitionerId = UUID.nameUUIDFromBytes(("practitioner:" + cc.reference()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String practitionerUrl = "urn:uuid:" + practitionerId;
        UUID compositionId = UUID.nameUUIDFromBytes(("composition:" + hospitalId + ":" + cc.reference()).getBytes(java.nio.charset.StandardCharsets.UTF_8));

        Map<String, Object> composition = new LinkedHashMap<>();
        composition.put("resourceType", "Composition");
        composition.put("id", compositionId.toString());
        composition.put("meta", Map.of("profile", List.of("https://nrces.in/ndhm/fhir/r4/StructureDefinition/" + type[2])));
        composition.put("identifier", Map.of("system", "urn:moms:hospital:" + hospitalId + ":care-context", "value", cc.reference()));
        composition.put("status", "final");
        composition.put("type", Map.of("coding", List.of(Map.of("system", "http://snomed.info/sct", "code", type[0], "display", type[1])),
                "text", type[1]));
        composition.put("subject", Map.of("reference", patientUrl, "display", patient.fullName()));
        composition.put("date", cc.recordDate().toString());
        composition.put("author", List.of(Map.of("reference", cc.clinicianName() == null ? orgUrl : practitionerUrl)));
        composition.put("title", cc.display());
        composition.put("custodian", Map.of("reference", orgUrl, "display", hospitalName == null ? "Hospital" : hospitalName));
        composition.put("section", List.of(Map.of(
                "title", type[1],
                "code", Map.of("coding", List.of(Map.of("system", "http://snomed.info/sct", "code", type[0], "display", type[1]))),
                "text", Map.of("status", "generated", "div", "<div xmlns=\"http://www.w3.org/1999/xhtml\">" + escape(cc.summary()) + "</div>"))));

        Map<String, Object> patientResource = new LinkedHashMap<>();
        patientResource.put("resourceType", "Patient");
        patientResource.put("id", patient.patientId().toString());
        patientResource.put("identifier", List.of(
                Map.of("system", "urn:moms:tenant:" + patient.tenantId() + ":uhid", "value", patient.uhid()),
                Map.of("type", Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/v2-0203", "code", "MR"))),
                        "system", "urn:moms:hospital:" + patient.hospitalId() + ":mrn", "value", patient.mrn())));
        patientResource.put("name", List.of(Map.of("text", patient.fullName())));
        patientResource.put("gender", switch (patient.gender() == null ? "" : patient.gender()) {
            case "MALE" -> "male";
            case "FEMALE" -> "female";
            case "OTHER" -> "other";
            default -> "unknown";
        });
        if (patient.dateOfBirth() != null) {
            patientResource.put("birthDate", patient.dateOfBirth().toString());
        }

        Map<String, Object> organization = new LinkedHashMap<>();
        organization.put("resourceType", "Organization");
        organization.put("id", hospitalId.toString());
        if (hipId != null) {
            organization.put("identifier", List.of(Map.of("system", "https://facility.abdm.gov.in", "value", hipId)));
        }
        organization.put("name", hospitalName == null ? "Hospital" : hospitalName);

        List<Map<String, Object>> entries = new java.util.ArrayList<>(List.of(
                Map.of("fullUrl", "urn:uuid:" + compositionId, "resource", composition),
                Map.of("fullUrl", patientUrl, "resource", patientResource),
                Map.of("fullUrl", orgUrl, "resource", organization)));
        if (cc.clinicianName() != null) {
            entries.add(Map.of("fullUrl", practitionerUrl, "resource", Map.of("resourceType", "Practitioner",
                    "id", practitionerId.toString(), "name", List.of(Map.of("text", cc.clinicianName())))));
        }
        Map<String, Object> bundle = new LinkedHashMap<>();
        bundle.put("resourceType", "Bundle");
        bundle.put("id", UUID.nameUUIDFromBytes(("bundle:" + compositionId).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
        bundle.put("meta", Map.of("lastUpdated", Instant.now().toString()));
        bundle.put("identifier", Map.of("system", "urn:moms:hospital:" + hospitalId + ":bundle", "value", cc.reference()));
        bundle.put("type", "document");
        bundle.put("timestamp", Instant.now().toString());
        bundle.put("entry", entries);
        return bundle;
    }

    static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
