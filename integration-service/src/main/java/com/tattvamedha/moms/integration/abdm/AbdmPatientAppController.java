package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Patient app: verify the patient's own ABHA (linking itself happens in healthcare-consumer-service) and see the
 * consent requests hospitals of the organisation have made about them. Only for records linked to the app account.
 */
@RestController
@RequestMapping("/api/v1/integrations/abdm/me/patients/{patientId}")
public class AbdmPatientAppController {

    private final PatientSelfAccess self;
    private final AbhaVerificationService verifications;
    private final HiuService hiu;
    private final JdbcTemplate jdbc;

    public AbdmPatientAppController(PatientSelfAccess self, AbhaVerificationService verifications, HiuService hiu, JdbcTemplate jdbc) {
        this.self = self;
        this.verifications = verifications;
        this.hiu = hiu;
        this.jdbc = jdbc;
    }

    public record Availability(boolean available, String environment, boolean simulated, String message) {
    }

    @GetMapping("/availability")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<Availability> availability(@PathVariable UUID patientId) {
        PatientSelfAccess.Link link = self.require(patientId);
        String[] h = hospital(link.tenantId());
        if (h == null) {
            return ApiResponse.ok(new Availability(false, "DISABLED", false, "Your hospital has not turned on ABHA linking yet."));
        }
        boolean mock = "MOCK".equals(h[1]);
        return ApiResponse.ok(new Availability(true, h[1], mock, mock
                ? "Practice mode: the hospital uses the ABDM simulator, so only synthetic test ABHAs work and nothing is government-verified."
                : "Verification goes through ABDM."));
    }

    @PostMapping("/verifications")
    @PreAuthorize("hasAuthority('patient.self.link')")
    public ResponseEntity<ApiResponse<AbhaVerificationService.StartResult>> start(@PathVariable UUID patientId,
                                                                                @Valid @RequestBody AbdmController.StartVerification r) {
        PatientSelfAccess.Link link = self.require(patientId);
        String[] h = hospital(link.tenantId());
        if (h == null) {
            throw new BusinessRuleException("ABDM_DISABLED", "Your hospital has not turned on ABHA linking yet.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("ABHA_OTP_SENT", "Code sent.",
                verifications.start(link.tenantId(), UUID.fromString(h[0]), patientId, r.method(), r.identifier(), true)));
    }

    @PostMapping("/verifications/{id}/confirm")
    @PreAuthorize("hasAuthority('patient.self.link')")
    public ApiResponse<AbhaVerificationService.ConfirmResult> confirm(@PathVariable UUID patientId, @PathVariable UUID id,
                                                                      @Valid @RequestBody AbdmController.ConfirmVerification r) {
        PatientSelfAccess.Link link = self.require(patientId);
        return ApiResponse.ok(verifications.confirm(link.tenantId(), null, patientId, id, r.otp(), true));
    }

    @GetMapping("/consents")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<List<HiuService.ConsentRequest>> consents(@PathVariable UUID patientId) {
        PatientSelfAccess.Link link = self.require(patientId);
        return ApiResponse.ok(hiu.listForPatient(link.tenantId(), patientId));
    }

    /** The organisation's hospital whose ABDM settings serve the patient app: {hospitalId, environment}, or null. */
    private String[] hospital(UUID tenantId) {
        return jdbc.query("""
                SELECT hospital_id, environment FROM abdm_settings WHERE tenant_id = ? AND environment <> 'DISABLED'
                AND abha_verification_enabled ORDER BY updated_at DESC LIMIT 1""",
                rs -> rs.next() ? new String[] {rs.getString(1), rs.getString(2)} : null, tenantId);
    }
}
