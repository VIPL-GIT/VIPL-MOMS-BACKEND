package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.integration.abdm.gateway.AbdmGateway;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Settings → ABDM / ABHA Integration, one row per hospital. No secret is stored here. */
@Service
public class AbdmSettingsService {

    private final JdbcTemplate jdbc;
    private final AbdmGateways gateways;
    private final AuditPublisher audit;
    private final AbdmActivityLog activity;

    public AbdmSettingsService(JdbcTemplate jdbc, AbdmGateways gateways, AuditPublisher audit, AbdmActivityLog activity) {
        this.jdbc = jdbc;
        this.gateways = gateways;
        this.audit = audit;
        this.activity = activity;
    }

    public record Settings(String environment, String hipId, String hipName, String hiuId, boolean abhaVerificationEnabled,
                           boolean abhaCreationEnabled, boolean scanShareEnabled, boolean hipEnabled, boolean hiuEnabled,
                           int defaultConsentDays, String notes, Instant updatedAt, long version) {

        static Settings defaults() {
            return new Settings("DISABLED", null, null, null, true, false, true, false, false, 30, null, null, -1);
        }
    }

    public record SettingsRequest(
            @NotBlank(message = "Choose an environment") @Pattern(regexp = "DISABLED|MOCK|SANDBOX|PRODUCTION", message = "Choose an environment") String environment,
            @Size(max = 60, message = "HIP ID must be at most 60 characters") @Pattern(regexp = "^[A-Za-z0-9_\\-]*$", message = "HIP ID may contain letters, digits, - and _ only") String hipId,
            @Size(max = 200, message = "Facility name must be at most 200 characters") String hipName,
            @Size(max = 60, message = "HIU ID must be at most 60 characters") @Pattern(regexp = "^[A-Za-z0-9_\\-]*$", message = "HIU ID may contain letters, digits, - and _ only") String hiuId,
            Boolean abhaVerificationEnabled, Boolean abhaCreationEnabled, Boolean scanShareEnabled, Boolean hipEnabled,
            Boolean hiuEnabled,
            @Min(value = 1, message = "Consent period must be 1 to 365 days") @Max(value = 365, message = "Consent period must be 1 to 365 days") Integer defaultConsentDays,
            @Size(max = 1000, message = "Notes must be at most 1000 characters") String notes,
            Long version) {
    }

    /** Settings plus what the server knows about the gateway; the page never receives credentials. */
    /** One line per ABDM capability: what is built and what this hospital can use now. */
    public record Capability(String milestone, String name, String status, String detail) {
    }

    public record ConnectionCheck(Instant checkedAt, String state, String message, Instant lastSuccessAt) {
    }

    public record SettingsView(Settings settings, String readinessState, String readinessMessage, boolean simulated,
                               String statusLabel, String callbackReadiness, ConnectionCheck lastCheck, List<Capability> capabilities,
                               boolean credentialsConfigured) {
    }

    public Settings get(UUID tenantId, UUID hospitalId) {
        return jdbc.query("""
                SELECT environment, hip_id, hip_name, hiu_id, abha_verification_enabled, abha_creation_enabled, scan_share_enabled,
                       hip_enabled, hiu_enabled, default_consent_days, notes, updated_at, version
                FROM abdm_settings WHERE tenant_id = ? AND hospital_id = ?""",
                rs -> rs.next() ? new Settings(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5),
                        rs.getBoolean(6), rs.getBoolean(7), rs.getBoolean(8), rs.getBoolean(9), rs.getInt(10), rs.getString(11),
                        rs.getTimestamp(12).toInstant(), rs.getLong(13)) : Settings.defaults(),
                tenantId, hospitalId);
    }

    public SettingsView view(UUID tenantId, UUID hospitalId) {
        Settings s = get(tenantId, hospitalId);
        AbdmGateway g = gateways.forEnvironment(s.environment());
        ConnectionCheck check = jdbc.query("SELECT last_check_at, last_check_state, last_check_message, last_success_at FROM abdm_settings"
                + " WHERE tenant_id = ? AND hospital_id = ?",
                rs -> rs.next() && rs.getTimestamp(1) != null ? new ConnectionCheck(rs.getTimestamp(1).toInstant(), rs.getString(2), rs.getString(3),
                        rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()) : null, tenantId, hospitalId);
        List<Capability> caps = capabilities(s);
        if (g == null) {
            return new SettingsView(s, "DISABLED", "ABDM integration is turned off for this hospital.", false, "Disabled",
                    "Not applicable", check, caps, gateways.credentialsConfigured());
        }
        AbdmGateway.Readiness r = g.readiness();
        String callbacks = "MOCK".equals(s.environment())
                ? "Not used in mock mode: the simulator delivers messages directly."
                : "Not ready: ABDM callbacks are refused until gateway-token verification is configured, and the bridge URL must be registered with ABDM.";
        String label = switch (s.environment()) {
            case "MOCK" -> "Mock-tested only (simulator)";
            case "SANDBOX" -> "READY".equals(r.state()) ? "Sandbox" : "Sandbox: awaiting credentials or implementation";
            default -> "Production: awaiting credentials and certification";
        };
        return new SettingsView(s, r.state(), r.message(), "MOCK".equals(s.environment()), label, callbacks, check, caps,
                gateways.credentialsConfigured());
    }

    @Transactional
    public SettingsView update(Scope scope, SettingsRequest r) {
        Settings current = get(scope.tenantId(), scope.hospitalId());
        if (r.version() != null && current.version() >= 0 && r.version() != current.version()) {
            throw new BusinessRuleException("STALE_SETTINGS", "Someone else changed these settings. Reload and try again.");
        }
        boolean hip = Boolean.TRUE.equals(r.hipEnabled());
        boolean hiu = Boolean.TRUE.equals(r.hiuEnabled());
        if (("SANDBOX".equals(r.environment()) || "PRODUCTION".equals(r.environment())) && (hip || Boolean.TRUE.equals(r.scanShareEnabled()))
                && blank(r.hipId())) {
            throw new BusinessRuleException("HIP_ID_REQUIRED", "Enter the facility's HFR ID (used as the HIP ID) for sandbox or production.");
        }
        if (("SANDBOX".equals(r.environment()) || "PRODUCTION".equals(r.environment())) && hiu && blank(r.hiuId())) {
            throw new BusinessRuleException("HIU_ID_REQUIRED", "Enter the HIU ID registered for this facility.");
        }
        UUID actor = ActorResolver.currentUserIdOrNull();
        int days = r.defaultConsentDays() == null ? 30 : r.defaultConsentDays();
        jdbc.update("""
                INSERT INTO abdm_settings (id, tenant_id, hospital_id, environment, hip_id, hip_name, hiu_id, abha_verification_enabled,
                  abha_creation_enabled, scan_share_enabled, hip_enabled, hiu_enabled, default_consent_days, notes, created_at, updated_at,
                  created_by, updated_by, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), ?, ?, 0)
                ON CONFLICT (tenant_id, hospital_id) DO UPDATE SET environment = EXCLUDED.environment, hip_id = EXCLUDED.hip_id,
                  hip_name = EXCLUDED.hip_name, hiu_id = EXCLUDED.hiu_id, abha_verification_enabled = EXCLUDED.abha_verification_enabled,
                  abha_creation_enabled = EXCLUDED.abha_creation_enabled, scan_share_enabled = EXCLUDED.scan_share_enabled,
                  hip_enabled = EXCLUDED.hip_enabled, hiu_enabled = EXCLUDED.hiu_enabled, default_consent_days = EXCLUDED.default_consent_days,
                  notes = EXCLUDED.notes, updated_at = now(), updated_by = EXCLUDED.updated_by, version = abdm_settings.version + 1""",
                UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), r.environment(), trim(r.hipId()), trim(r.hipName()), trim(r.hiuId()),
                r.abhaVerificationEnabled() == null || r.abhaVerificationEnabled(), Boolean.TRUE.equals(r.abhaCreationEnabled()),
                r.scanShareEnabled() == null || r.scanShareEnabled(), hip, hiu, days, trim(r.notes()), actor, actor);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.SECURITY, "ABDM_SETTINGS_UPDATED", "AbdmSettings", null, null,
                "ABDM environment " + current.environment() + " -> " + r.environment());
        activity.record(scope.tenantId(), scope.hospitalId(), null, "SETTINGS_UPDATED", "OK", r.environment(),
                "Environment " + current.environment() + " -> " + r.environment());
        return view(scope.tenantId(), scope.hospitalId());
    }

    public AbdmGateway.Readiness testConnection(Scope scope) {
        Settings s = get(scope.tenantId(), scope.hospitalId());
        AbdmGateway g = gateways.forEnvironment(s.environment());
        AbdmGateway.Readiness r = g == null ? new AbdmGateway.Readiness("DISABLED", "ABDM integration is turned off for this hospital.")
                : g.testConnection();
        boolean ok = "CONNECTED".equals(r.state()) || ("READY".equals(r.state()) && "MOCK".equals(s.environment()));
        jdbc.update("UPDATE abdm_settings SET last_check_at = now(), last_check_state = ?, last_check_message = ?,"
                + " last_success_at = CASE WHEN ? THEN now() ELSE last_success_at END WHERE tenant_id = ? AND hospital_id = ?",
                r.state(), r.message().length() > 300 ? r.message().substring(0, 300) : r.message(), ok, scope.tenantId(), scope.hospitalId());
        activity.record(scope.tenantId(), scope.hospitalId(), null, "CONNECTION_TEST", r.state(), s.environment(), r.message());
        return r;
    }

    /** The gateway for a feature, or a clear refusal when the hospital has it off. */
    public Active require(UUID tenantId, UUID hospitalId, String feature) {
        Settings s = get(tenantId, hospitalId);
        AbdmGateway g = gateways.forEnvironment(s.environment());
        if (g == null) {
            throw new BusinessRuleException("ABDM_DISABLED", "ABDM integration is turned off for this hospital. An administrator can enable it in Settings → ABDM / ABHA Integration.");
        }
        boolean on = switch (feature) {
            case "VERIFY" -> s.abhaVerificationEnabled();
            case "CREATE" -> s.abhaCreationEnabled();
            case "SCAN_SHARE" -> s.scanShareEnabled();
            case "HIP" -> s.hipEnabled();
            case "HIU" -> s.hiuEnabled();
            default -> false;
        };
        if (!on) {
            throw new BusinessRuleException("ABDM_FEATURE_OFF", switch (feature) {
                case "VERIFY" -> "ABHA verification is turned off for this hospital.";
                case "CREATE" -> "ABHA creation is turned off for this hospital.";
                case "SCAN_SHARE" -> "Scan & Share is turned off for this hospital.";
                case "HIP" -> "Sharing records through ABDM (HIP) is turned off for this hospital.";
                default -> "Requesting external records through ABDM (HIU) is turned off for this hospital.";
            });
        }
        return new Active(s, g);
    }

    public record Active(Settings settings, AbdmGateway gateway) {
        public String environment() {
            return gateway.environment();
        }

        public boolean simulated() {
            return "MOCK".equals(gateway.environment());
        }
    }

    /** Honest capability list for the settings page (Mock-tested / Awaiting credentials / Not implemented). */
    static List<Capability> capabilities(Settings s) {
        boolean mock = "MOCK".equals(s.environment());
        String live = "Not implemented for the real gateway (needs sandbox credentials to build and test)";
        return List.of(
                new Capability("M1", "ABHA verification (OTP)", mock ? "Mock-tested" : live, onOff(s.abhaVerificationEnabled())),
                new Capability("M1", "Link ABHA to UHID (review and confirm)", "Implemented locally", "Works with any verification source"),
                new Capability("M1", "Create ABHA", mock ? "Mock only (synthetic)" : "Not implemented (Aadhaar-based enrolment needs ABDM approval)",
                        onOff(s.abhaCreationEnabled())),
                new Capability("M1", "Scan & Share", mock ? "Mock-tested (simulated shares)" : "Awaiting credentials: callback not accepted yet",
                        onOff(s.scanShareEnabled())),
                new Capability("M2", "HIP care contexts and FHIR documents", "Implemented locally (summary-level FHIR)", onOff(s.hipEnabled())),
                new Capability("M2", "Care-context linking with ABDM", mock ? "Mock-tested" : live, onOff(s.hipEnabled())),
                new Capability("M2", "Patient discovery and data transfer (callbacks)", "Not implemented", "Needs gateway callbacks and Fidelius encryption"),
                new Capability("M3", "Consent requests and external records", mock ? "Mock-tested (simulated patient decisions)" : live, onOff(s.hiuEnabled())),
                new Capability("Registry", "HFR facility / HPR professional registration", "Not integrated",
                        s.hipId() == null ? "No HFR ID entered" : "HFR ID entered by an administrator (not checked with HFR)"));
    }

    private static String onOff(boolean on) {
        return on ? "Turned on for this hospital" : "Turned off for this hospital";
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String trim(String s) {
        return blank(s) ? null : s.trim();
    }
}
