package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.integration.abdm.gateway.AbdmGateway;
import com.tattvamedha.moms.integration.abdm.gateway.MockAbdmGateway;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Staff endpoints of the ABDM integration (hospital-scoped). */
@RestController
@RequestMapping("/api/v1/integrations/abdm")
@Tag(name = "ABDM")
public class AbdmController {

    static final String ANY_ABDM = "hasAnyAuthority('abdm.abha.verify', 'abdm.abha.link', 'abdm.abha.create', 'abdm.scan_share', "
            + "'abdm.settings.manage', 'abdm.external_records.request', 'abdm.external_records.read', 'abdm.consent.manage', "
            + "'abdm.hip.manage', 'abdm.hiu.manage', 'abdm.audit.read', 'healthcare.consumer.read')";

    private final ScopeResolver scopes;
    private final AbdmSettingsService settings;
    private final AbhaVerificationService verifications;
    private final ScanShareService scanShare;
    private final CareContextService careContexts;
    private final HiuService hiu;
    private final AbdmActivityLog activity;
    private final ReferenceDataClient references;

    public AbdmController(ScopeResolver scopes, AbdmSettingsService settings, AbhaVerificationService verifications, ScanShareService scanShare,
                          CareContextService careContexts, HiuService hiu, AbdmActivityLog activity, ReferenceDataClient references) {
        this.scopes = scopes;
        this.settings = settings;
        this.verifications = verifications;
        this.scanShare = scanShare;
        this.careContexts = careContexts;
        this.hiu = hiu;
        this.activity = activity;
        this.references = references;
    }

    public record Status(String environment, boolean simulated, String statusLabel, boolean verificationEnabled, boolean creationEnabled,
                         boolean scanShareEnabled, boolean hipEnabled, boolean hiuEnabled, String readinessState, String readinessMessage) {
    }

    public record StartVerification(UUID patientId,
                                    @NotBlank(message = "Choose how the patient receives the code") String method,
                                    @NotBlank(message = "Enter the ABHA number or ABHA address") @Size(max = 80, message = "Too long") String identifier) {
    }

    public record ConfirmVerification(@NotBlank(message = "Enter the code") @Size(max = 8, message = "Too long") String otp) {
    }

    public record PatientRequest(@NotNull(message = "Choose the patient") UUID patientId) {
    }

    public record SimulateShare(@NotBlank(message = "Choose a synthetic identity") String identifier, String counterCode) {
    }

    public record CloseToken(@NotBlank(message = "Choose an outcome") String outcome, UUID patientId) {
    }

    public record LinkContexts(@NotEmpty(message = "Choose the records to link") List<UUID> careContextIds) {
    }

    public record ConsentInput(String purposeCode, @NotEmpty(message = "Choose the kinds of records") List<String> hiTypes, LocalDate dateFrom,
                               LocalDate dateTo, Integer eraseAfterDays,
                               @NotBlank(message = "Say why the records are needed") @Size(max = 500, message = "At most 500 characters") String reason) {
    }

    public record Decision(@NotBlank(message = "Choose grant or deny") String decision) {
    }

    // ------------------------------------------------------------------------------------------------ status, settings

    @GetMapping("/status")
    @PreAuthorize(ANY_ABDM)
    public ApiResponse<Status> status() {
        Scope scope = scopes.hospitalScope();
        AbdmSettingsService.SettingsView v = settings.view(scope.tenantId(), scope.hospitalId());
        var s = v.settings();
        return ApiResponse.ok(new Status(s.environment(), v.simulated(), v.statusLabel(), s.abhaVerificationEnabled(), s.abhaCreationEnabled(),
                s.scanShareEnabled(), s.hipEnabled(), s.hiuEnabled(), v.readinessState(), v.readinessMessage()));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAnyAuthority('abdm.settings.manage', 'abdm.audit.read')")
    public ApiResponse<AbdmSettingsService.SettingsView> settings() {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(settings.view(scope.tenantId(), scope.hospitalId()));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('abdm.settings.manage')")
    public ApiResponse<AbdmSettingsService.SettingsView> updateSettings(@Valid @RequestBody AbdmSettingsService.SettingsRequest r) {
        return ApiResponse.ok("ABDM_SETTINGS_SAVED", "ABDM settings saved.", settings.update(scopes.hospitalScope(), r));
    }

    @PostMapping("/settings/test-connection")
    @PreAuthorize("hasAuthority('abdm.settings.manage')")
    public ApiResponse<AbdmGateway.Readiness> testConnection() {
        return ApiResponse.ok(settings.testConnection(scopes.hospitalScope()));
    }

    /** Mock mode only: the synthetic identities the simulator knows (they are not real people). */
    @GetMapping("/mock/identities")
    @PreAuthorize(ANY_ABDM)
    public ApiResponse<List<MockAbdmGateway.MockIdentity>> mockIdentities() {
        Scope scope = scopes.hospitalScope();
        if (!"MOCK".equals(settings.get(scope.tenantId(), scope.hospitalId()).environment())) {
            throw new BusinessRuleException("SIMULATION_MOCK_ONLY", "Synthetic identities are available in mock mode only.");
        }
        return ApiResponse.ok(MockAbdmGateway.DIRECTORY);
    }

    // ------------------------------------------------------------------------------------------------ M1 verification

    @PostMapping("/verifications")
    @PreAuthorize("hasAuthority('abdm.abha.verify')")
    public ResponseEntity<ApiResponse<AbhaVerificationService.StartResult>> start(@Valid @RequestBody StartVerification r) {
        Scope scope = scopes.hospitalScope();
        if (r.patientId() != null) {
            references.activePatient(scope, r.patientId());
        }
        var result = verifications.start(scope.tenantId(), scope.hospitalId(), r.patientId(), r.method(), r.identifier(), false);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("ABHA_OTP_SENT",
                result.simulated() ? "Code sent (mock: nothing was sent to a phone)." : "Code sent to the patient.", result));
    }

    @PostMapping("/verifications/{id}/confirm")
    @PreAuthorize("hasAuthority('abdm.abha.verify')")
    public ApiResponse<AbhaVerificationService.ConfirmResult> confirm(@PathVariable UUID id, @Valid @RequestBody ConfirmVerification r) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(verifications.confirm(scope.tenantId(), scope.hospitalId(), null, id, r.otp(), false));
    }

    @PostMapping("/abha/mock-create")
    @PreAuthorize("hasAuthority('abdm.abha.create')")
    public ApiResponse<AbhaVerificationService.ConfirmResult> mockCreate(@Valid @RequestBody PatientRequest r) {
        return ApiResponse.ok("MOCK_ABHA_CREATED", "Synthetic ABHA created in the simulator. It is not a real ABHA.",
                verifications.mockCreate(scopes.hospitalScope(), r.patientId()));
    }

    // ------------------------------------------------------------------------------------------------ Scan & Share

    @GetMapping("/scan-share/tokens")
    @PreAuthorize("hasAuthority('abdm.scan_share')")
    public ApiResponse<List<ScanShareService.Token>> tokens(@RequestParam(required = false) String status) {
        return ApiResponse.ok(scanShare.queue(scopes.hospitalScope(), status));
    }

    @GetMapping("/scan-share/tokens/{id}")
    @PreAuthorize("hasAuthority('abdm.scan_share')")
    public ApiResponse<ScanShareService.Token> token(@PathVariable UUID id) {
        return ApiResponse.ok(scanShare.get(scopes.hospitalScope(), id));
    }

    @PostMapping("/scan-share/simulate")
    @PreAuthorize("hasAuthority('abdm.scan_share')")
    public ApiResponse<ScanShareService.Token> simulate(@Valid @RequestBody SimulateShare r) {
        return ApiResponse.ok("MOCK_SHARE_RECEIVED", "Simulated share received (mock).", scanShare.simulate(scopes.hospitalScope(), r.identifier(), r.counterCode()));
    }

    @PostMapping("/scan-share/tokens/{id}/close")
    @PreAuthorize("hasAuthority('abdm.scan_share')")
    public ApiResponse<ScanShareService.Token> close(@PathVariable UUID id, @Valid @RequestBody CloseToken r) {
        return ApiResponse.ok(scanShare.close(scopes.hospitalScope(), id, r.outcome(), r.patientId()));
    }

    @GetMapping("/scan-share/facility-qr")
    @PreAuthorize("hasAnyAuthority('abdm.scan_share', 'abdm.settings.manage')")
    public ApiResponse<ScanShareService.FacilityQr> facilityQr(@RequestParam(required = false) String counter) {
        return ApiResponse.ok(scanShare.facilityQr(scopes.hospitalScope(), counter));
    }

    // ------------------------------------------------------------------------------------------------ M2 HIP

    @GetMapping("/patients/{patientId}/care-contexts")
    @PreAuthorize("hasAuthority('abdm.hip.manage')")
    public ApiResponse<List<CareContextService.CareContext>> careContexts(@PathVariable UUID patientId) {
        Scope scope = scopes.hospitalScope();
        references.activePatient(scope, patientId);
        return ApiResponse.ok(careContexts.list(scope, patientId));
    }

    @PostMapping("/patients/{patientId}/care-contexts/refresh")
    @PreAuthorize("hasAuthority('abdm.hip.manage')")
    public ApiResponse<CareContextService.Refresh> refresh(@PathVariable UUID patientId) {
        return ApiResponse.ok(careContexts.refresh(scopes.hospitalScope(), patientId));
    }

    @PostMapping("/patients/{patientId}/care-contexts/link")
    @PreAuthorize("hasAuthority('abdm.hip.manage')")
    public ApiResponse<List<CareContextService.CareContext>> link(@PathVariable UUID patientId, @Valid @RequestBody LinkContexts r) {
        Scope scope = scopes.hospitalScope();
        references.activePatient(scope, patientId);
        return ApiResponse.ok("CARE_CONTEXTS_LINKED", "Records linked to the patient's ABHA.", careContexts.link(scope, patientId, r.careContextIds()));
    }

    @GetMapping("/care-contexts/{id}/fhir")
    @PreAuthorize("hasAuthority('abdm.hip.manage')")
    public ApiResponse<Map<String, Object>> fhir(@PathVariable UUID id) {
        return ApiResponse.ok(careContexts.fhir(scopes.hospitalScope(), id));
    }

    // ------------------------------------------------------------------------------------------------ M3 HIU

    @GetMapping("/patients/{patientId}/consents")
    @PreAuthorize("hasAnyAuthority('abdm.external_records.request', 'abdm.external_records.read', 'abdm.consent.manage', 'abdm.hiu.manage')")
    public ApiResponse<List<HiuService.ConsentRequest>> consents(@PathVariable UUID patientId) {
        Scope scope = scopes.hospitalScope();
        references.activePatient(scope, patientId);
        return ApiResponse.ok(hiu.list(scope, patientId));
    }

    @PostMapping("/patients/{patientId}/consents")
    @PreAuthorize("hasAuthority('abdm.external_records.request')")
    public ResponseEntity<ApiResponse<HiuService.ConsentRequest>> requestConsent(@PathVariable UUID patientId, @Valid @RequestBody ConsentInput r) {
        HiuService.ConsentRequest c = hiu.create(scopes.hospitalScope(), patientId,
                new HiuService.ConsentRequestInput(r.purposeCode(), r.hiTypes(), r.dateFrom(), r.dateTo(), r.eraseAfterDays(), r.reason()));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("CONSENT_REQUESTED", c.simulated()
                ? "Consent request created in the simulator (mock). No real request was sent."
                : "Consent request sent. The patient approves or denies it in their ABHA app.", c));
    }

    @PostMapping("/consents/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('abdm.consent.manage', 'abdm.external_records.request')")
    public ApiResponse<HiuService.ConsentRequest> cancel(@PathVariable UUID id) {
        return ApiResponse.ok("CONSENT_REQUEST_WITHDRAWN", "Consent request withdrawn.", hiu.cancel(scopes.hospitalScope(), id));
    }

    @PostMapping("/consents/{id}/simulate")
    @PreAuthorize("hasAuthority('abdm.hiu.manage')")
    public ApiResponse<HiuService.ConsentRequest> simulateDecision(@PathVariable UUID id, @Valid @RequestBody Decision r) {
        return ApiResponse.ok("CONSENT_DECISION_SIMULATED", "Patient decision simulated (mock). This is not a real ABDM consent.",
                hiu.simulateDecision(scopes.hospitalScope(), id, r.decision()));
    }

    @PostMapping("/consents/{id}/simulate-revocation")
    @PreAuthorize("hasAuthority('abdm.hiu.manage')")
    public ApiResponse<HiuService.ConsentRequest> simulateRevocation(@PathVariable UUID id) {
        return ApiResponse.ok("CONSENT_REVOCATION_SIMULATED", "Revocation simulated (mock). Retrieved records were erased.",
                hiu.simulateRevocation(scopes.hospitalScope(), id));
    }

    @PostMapping("/consents/{id}/fetch")
    @PreAuthorize("hasAnyAuthority('abdm.external_records.request', 'abdm.hiu.manage')")
    public ApiResponse<HiuService.ConsentRequest> fetch(@PathVariable UUID id) {
        return ApiResponse.ok("RECORDS_FETCHED", "Permitted records retrieved.", hiu.fetch(scopes.hospitalScope(), id));
    }

    @GetMapping("/patients/{patientId}/external-records")
    @PreAuthorize("hasAuthority('abdm.external_records.read')")
    public ApiResponse<List<HiuService.ExternalRecordSummary>> externalRecords(@PathVariable UUID patientId) {
        Scope scope = scopes.hospitalScope();
        references.activePatient(scope, patientId);
        return ApiResponse.ok(hiu.records(scope, patientId));
    }

    @GetMapping("/external-records/{id}")
    @PreAuthorize("hasAuthority('abdm.external_records.read')")
    public ApiResponse<HiuService.ExternalRecord> externalRecord(@PathVariable UUID id) {
        return ApiResponse.ok(hiu.record(scopes.hospitalScope(), id));
    }

    // ------------------------------------------------------------------------------------------------ audit

    @GetMapping("/activity")
    @PreAuthorize("hasAuthority('abdm.audit.read')")
    public ApiResponse<List<AbdmActivityLog.Entry>> activity(@RequestParam(required = false) UUID patientId,
                                                             @RequestParam(defaultValue = "100") int limit) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(activity.recent(scope.tenantId(), scope.hospitalId(), patientId, limit));
    }
}
