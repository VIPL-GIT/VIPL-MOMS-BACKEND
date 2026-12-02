package com.tattvamedha.moms.integration.abdm.gateway;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * Local ABDM simulator for development and automated tests. It knows a handful of SYNTHETIC identities (numbers
 * start with 00, which real ABHA numbers do not, and addresses end in {@code @mock}), accepts the fixed test code
 * {@value #TEST_OTP}, and returns synthetic FHIR documents that say so. Nothing here reaches ABDM, and nothing it
 * returns may be shown as government-verified: every caller labels MOCK results.
 */
public class MockAbdmGateway implements AbdmGateway {

    /** The only code the simulator accepts. Not a real OTP: printed on the screen in mock mode. */
    public static final String TEST_OTP = "123456";
    public static final String EXTERNAL_HIP_ID = "MOCK-EXT-HIP-01";
    public static final String EXTERNAL_HIP_NAME = "Mock External Hospital (synthetic)";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Synthetic identities. Use matching demographics on a test patient to exercise the "all details match" path. */
    public record MockIdentity(String abhaNumber, String abhaAddress, String fullName, String gender, int yearOfBirth,
                               String mobileMasked) {
    }

    public static final List<MockIdentity> DIRECTORY = List.of(
            new MockIdentity("00111122220001", "asha.testpatient@mock", "Asha Testpatient", "F", 1990, "******1001"),
            new MockIdentity("00111122220002", "ravi.testpatient@mock", "Ravi Testpatient", "M", 1984, "******1002"),
            new MockIdentity("00111122220003", "meena.testpatient@mock", "Meena Testpatient", "F", 1975, "******1003"),
            new MockIdentity("00111122220004", "arjun.sample@mock", "Arjun Sample", "M", 2001, "******1004"));

    @Override
    public String environment() {
        return "MOCK";
    }

    @Override
    public Readiness readiness() {
        return new Readiness("READY", "Simulator: synthetic identities and documents only. Not connected to ABDM.");
    }

    @Override
    public Readiness testConnection() {
        return readiness();
    }

    public static MockIdentity find(String identifier) {
        if (identifier == null) {
            return null;
        }
        String id = identifier.trim().toLowerCase(Locale.ROOT);
        String digits = id.replaceAll("[^0-9]", "");
        return DIRECTORY.stream().filter(m -> m.abhaAddress().equals(id) || (digits.length() == 14 && m.abhaNumber().equals(digits)))
                .findFirst().orElse(null);
    }

    @Override
    public OtpChallenge requestOtp(String method, String identifier) {
        MockIdentity m = find(identifier);
        if (m == null) {
            throw new AbdmUnavailableException("ABHA_NOT_FOUND",
                    "No ABHA matches this number or address in the mock directory. Mock mode knows only the synthetic test identities.");
        }
        String destination = "ABHA_AADHAAR_OTP".equals(method) ? "the mobile linked to Aadhaar (mock)" : m.mobileMasked() + " (mock)";
        return new OtpChallenge("mock:" + DIRECTORY.indexOf(m) + ":" + UUID.randomUUID(), destination,
                Instant.now().plus(10, ChronoUnit.MINUTES), "Mock mode: enter the test code " + TEST_OTP + ".");
    }

    @Override
    public VerifiedProfile verifyOtp(String method, String transactionRef, String otp) {
        String[] parts = transactionRef == null ? new String[0] : transactionRef.split(":");
        if (parts.length != 3 || !"mock".equals(parts[0])) {
            return new VerifiedProfile(false, "The verification session is not valid. Start again.", false, null, null, null, null, null, null);
        }
        if (!TEST_OTP.equals(otp)) {
            return new VerifiedProfile(false, "The code is not correct.", true, null, null, null, null, null, null);
        }
        MockIdentity m = DIRECTORY.get(Integer.parseInt(parts[1]));
        return new VerifiedProfile(true, null, false, m.abhaNumber(), m.abhaAddress(), m.fullName(), m.gender(), m.yearOfBirth(),
                m.mobileMasked());
    }

    @Override
    public LinkResult linkCareContexts(String hipId, String abhaAddress, String patientReference, List<CareContextRef> contexts) {
        return new LinkResult(true, "Linked in the simulator (mock). Nothing was sent to ABDM.");
    }

    @Override
    public ConsentResult requestConsent(String hiuId, String abhaAddress, ConsentDraft draft) {
        return new ConsentResult(true, "mock-req-" + UUID.randomUUID(), "mock-cr-" + UUID.randomUUID(),
                "Consent request created in the simulator (mock). No request reached the patient's ABHA app.");
    }

    @Override
    public List<FetchedRecord> fetchHealthInformation(String hiuId, String artefactRef, String abhaAddress, List<String> hiTypes,
                                                      LocalDate from, LocalDate to) {
        List<FetchedRecord> out = new ArrayList<>();
        LocalDate day = to.isAfter(LocalDate.now()) ? LocalDate.now() : to;
        for (String type : hiTypes) {
            String title = switch (type) {
                case "OPConsultation" -> "OP consultation (synthetic)";
                case "Prescription" -> "Prescription (synthetic)";
                case "DiagnosticReport" -> "Diagnostic report (synthetic)";
                case "DischargeSummary" -> "Discharge summary (synthetic)";
                default -> type + " (synthetic)";
            };
            String ref = "MOCK-CC-" + type.toUpperCase(Locale.ROOT) + "-" + artefactRef.substring(Math.max(0, artefactRef.length() - 6));
            out.add(new FetchedRecord(EXTERNAL_HIP_ID, EXTERNAL_HIP_NAME, ref, type, title, day.isBefore(from) ? from : day,
                    syntheticBundle(type, title, ref)));
        }
        return out;
    }

    private static String syntheticBundle(String type, String title, String ref) {
        var composition = new java.util.LinkedHashMap<String, Object>();
        composition.put("resourceType", "Composition");
        composition.put("id", ref);
        composition.put("status", "final");
        composition.put("title", title);
        composition.put("text", java.util.Map.of("status", "generated",
                "div", "<div xmlns=\"http://www.w3.org/1999/xhtml\">Synthetic test document from the MOMS ABDM simulator ("
                        + type + "). Not a clinical record.</div>"));
        var bundle = new java.util.LinkedHashMap<String, Object>();
        bundle.put("resourceType", "Bundle");
        bundle.put("id", UUID.randomUUID().toString());
        bundle.put("type", "document");
        bundle.put("meta", java.util.Map.of("tag", List.of(java.util.Map.of("system", "urn:moms:abdm", "code", "MOCK",
                "display", "Synthetic data from the ABDM simulator"))));
        bundle.put("entry", List.of(java.util.Map.of("fullUrl", "urn:uuid:" + UUID.randomUUID(), "resource", composition)));
        return JSON.writeValueAsString(bundle);
    }
}
