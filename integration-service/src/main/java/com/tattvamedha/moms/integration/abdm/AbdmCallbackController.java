package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entry point for ABDM gateway callbacks (Scan & Share profile share, HIP discovery / link, consent notifications,
 * health-information requests). Reachable without a MOMS JWT; authenticated here instead.
 *
 * <p>Routing: the X-HIP-ID (or X-HIU-ID) header names the facility; it must match a hospital whose ABDM settings use
 * the sandbox or production gateway. Authentication: {@link AbdmCallbackGuard#verifyGatewayToken}, which refuses
 * every call until gateway-token verification is configured with ABDM credentials. No payload is parsed or stored
 * before authentication succeeds, and payload handling per callback type is not built yet.
 */
@RestController
public class AbdmCallbackController {

    private static final Logger log = LoggerFactory.getLogger(AbdmCallbackController.class);

    private final AbdmCallbackGuard guard;
    private final JdbcTemplate jdbc;

    public AbdmCallbackController(AbdmCallbackGuard guard, JdbcTemplate jdbc) {
        this.guard = guard;
        this.jdbc = jdbc;
    }

    @PostMapping("/api/v1/integrations/abdm/callbacks/**")
    public ResponseEntity<ApiResponse<Void>> receive(HttpServletRequest request,
                                                     @RequestHeader(value = "Authorization", required = false) String authorization,
                                                     @RequestHeader(value = "X-HIP-ID", required = false) String hipId,
                                                     @RequestHeader(value = "X-HIU-ID", required = false) String hiuId) {
        String facility = hipId != null ? hipId : hiuId;
        String environment = facility == null ? null : jdbc.query("""
                SELECT environment FROM abdm_settings WHERE environment IN ('SANDBOX', 'PRODUCTION')
                AND (hip_id = ? OR hiu_id = ?) LIMIT 1""", rs -> rs.next() ? rs.getString(1) : null, facility, facility);
        if (environment == null) {
            log.warn("ABDM callback refused: unknown facility path={}", request.getRequestURI());
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(404, "ABDM_FACILITY_UNKNOWN", "No facility here is configured for this ABDM ID.", null));
        }
        AbdmCallbackGuard.GatewayTokenCheck check = guard.verifyGatewayToken(environment, authorization);
        if (!check.valid()) {
            log.warn("ABDM callback refused: gateway token not accepted path={} environment={}", request.getRequestURI(), environment);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.error(401, "ABDM_CALLBACK_UNAUTHENTICATED", check.reason(), null));
        }
        // Unreachable until gateway-token verification exists; payload handling is built together with it.
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED)
                .body(ApiResponse.error(501, "ABDM_CALLBACK_NOT_IMPLEMENTED", "This callback type is not handled yet.", null));
    }
}
