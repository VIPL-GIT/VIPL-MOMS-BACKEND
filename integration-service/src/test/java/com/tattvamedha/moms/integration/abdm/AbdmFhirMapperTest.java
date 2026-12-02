package com.tattvamedha.moms.integration.abdm;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.integration.abdm.gateway.AbdmGateway;
import com.tattvamedha.moms.integration.abdm.gateway.LiveAbdmGateway;
import com.tattvamedha.moms.integration.abdm.gateway.MockAbdmGateway;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AbdmFhirMapperTest {

    @Test
    @SuppressWarnings("unchecked")
    void documentBundleCarriesCompositionPatientAndOrganisation() {
        UUID patient = UUID.randomUUID();
        UUID hospital = UUID.randomUUID();
        PatientRef ref = new PatientRef(patient, UUID.randomUUID(), hospital, "U-1", "M-1", "Asha <Test>", "FEMALE",
                LocalDate.of(1990, 4, 4), "UNKNOWN", null, "ACTIVE");
        Map<String, Object> b = AbdmFhirMapper.documentBundle(new AbdmFhirMapper.CareContextFacts("RX-1", "Prescription, 1 Nov 2026",
                "Prescription", Instant.parse("2026-11-01T10:00:00Z"), "Two medicines <issued>", null), ref, hospital, "City Hospital", "HFR-1");
        assertThat(b.get("type")).isEqualTo("document");
        List<Map<String, Object>> entries = (List<Map<String, Object>>) b.get("entry");
        Map<String, Object> composition = (Map<String, Object>) entries.get(0).get("resource");
        assertThat(composition.get("resourceType")).isEqualTo("Composition");
        assertThat(composition.toString()).contains("440545006").contains("&lt;issued&gt;").doesNotContain("<issued>");
        Map<String, Object> pat = (Map<String, Object>) entries.get(1).get("resource");
        assertThat(pat.get("gender")).isEqualTo("female");
        assertThat(pat.get("birthDate")).isEqualTo("1990-04-04");
        assertThat(entries.get(2).get("resource").toString()).contains("HFR-1");
        // Stable identifiers for the same care context.
        Map<String, Object> again = AbdmFhirMapper.documentBundle(new AbdmFhirMapper.CareContextFacts("RX-1", "x", "Prescription",
                Instant.now(), "y", null), ref, hospital, null, null);
        assertThat(again.get("id")).isEqualTo(b.get("id"));
    }

    @Test
    void liveGatewayRefusesWithoutCredentialsAndNeverFakes() {
        LiveAbdmGateway g = new LiveAbdmGateway("SANDBOX", "https://dev.abdm.gov.in", "", "");
        assertThat(g.readiness().state()).isEqualTo("AWAITING_CREDENTIALS");
        assertThat(g.testConnection().state()).isEqualTo("AWAITING_CREDENTIALS");
        try {
            g.requestOtp("ABHA_MOBILE_OTP", "ravi@sbx");
            throw new AssertionError("expected refusal");
        } catch (AbdmGateway.AbdmUnavailableException e) {
            assertThat(e.code()).isEqualTo("AWAITING_CREDENTIALS");
        }
        LiveAbdmGateway prod = new LiveAbdmGateway("PRODUCTION", "", "id", "secret");
        assertThat(prod.readiness().state()).isEqualTo("NOT_CONFIGURED");
        LiveAbdmGateway built = new LiveAbdmGateway("SANDBOX", "https://dev.abdm.gov.in", "id", "secret");
        try {
            built.linkCareContexts("h", "a@sbx", "p", List.of());
            throw new AssertionError("expected refusal");
        } catch (AbdmGateway.AbdmUnavailableException e) {
            assertThat(e.code()).isEqualTo("NOT_IMPLEMENTED");
        }
    }

    @Test
    void simulatorOnlyKnowsSyntheticIdentitiesAndTheTestCode() {
        MockAbdmGateway m = new MockAbdmGateway();
        assertThat(MockAbdmGateway.DIRECTORY).allMatch(i -> i.abhaNumber().startsWith("00") && i.abhaAddress().endsWith("@mock"));
        var challenge = m.requestOtp("ABHA_MOBILE_OTP", "00-1111-2222-0002");
        assertThat(m.verifyOtp("ABHA_MOBILE_OTP", challenge.transactionRef(), "000000").verified()).isFalse();
        assertThat(m.verifyOtp("ABHA_MOBILE_OTP", challenge.transactionRef(), MockAbdmGateway.TEST_OTP).fullName()).isEqualTo("Ravi Testpatient");
        assertThat(m.fetchHealthInformation("h", "mock-ca-123456", "a@mock", List.of("OPConsultation"), LocalDate.now().minusDays(5), LocalDate.now()))
                .singleElement().satisfies(r -> assertThat(r.fhirBundleJson()).contains("Not a clinical record").contains("MOCK"));
        assertThat(AbhaFormat.mask("asha.testpatient@mock")).isEqualTo("as**************@mock");
    }
}
