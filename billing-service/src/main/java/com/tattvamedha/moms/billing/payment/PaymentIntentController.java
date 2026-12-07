package com.tattvamedha.moms.billing.payment;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentIntentController {

    private final PaymentIntentService payments;
    private final ScopeResolver scopes;
    private final PatientSelfAccess access;
    private final boolean mockEnabled;

    public PaymentIntentController(PaymentIntentService payments, ScopeResolver scopes, PatientSelfAccess access, Environment env,
                                   @Value("${moms.payments.mock.enabled:true}") boolean mockEnabled) {
        this.payments = payments;
        this.scopes = scopes;
        this.access = access;
        boolean production = java.util.Arrays.stream(env.getActiveProfiles()).anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        if (mockEnabled && production) {
            throw new IllegalStateException("The mock payment gateway (moms.payments.mock.enabled) must not run in production.");
        }
        this.mockEnabled = mockEnabled;
    }

    // ---------------------------------------------------------------- service-to-service (appointment-service)

    @PostMapping("/api/v1/billing/internal/payment-intents")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> create(@RequestBody PaymentIntentService.CreateIntent body) {
        Scope scope = scopes.hospitalScope();
        if (!mockEnabled) {
            throw new BusinessRuleException("ONLINE_PAYMENT_UNAVAILABLE", "Online payment is not available. Please pay at the hospital.");
        }
        return payments.create(scope.tenantId(), scope.hospitalId(), body);
    }

    @GetMapping("/api/v1/billing/internal/payment-intents/{id}")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> get(@PathVariable UUID id) {
        return payments.view(id);
    }

    @PostMapping("/api/v1/billing/internal/payment-intents/{id}/refund")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> refund(@PathVariable UUID id, @RequestBody(required = false) Map<String, String> body) {
        return payments.refund(id, body == null ? null : body.get("reason"));
    }

    // ---------------------------------------------------------------- patient: mock gateway page

    @GetMapping("/api/v1/billing/payments/me/{id}")
    @PreAuthorize("hasAuthority('patient.self.book')")
    public ApiResponse<Map<String, Object>> mine(@PathVariable UUID id) {
        return ApiResponse.ok(payments.viewFor(id, access.currentUser()));
    }

    public record MockOutcome(String outcome) {
    }

    /** The mock gateway: the patient chooses the outcome. Refused when the mock is switched off. */
    @PostMapping("/api/v1/billing/payments/me/{id}/mock-complete")
    @PreAuthorize("hasAuthority('patient.self.book')")
    public ApiResponse<Map<String, Object>> completeMock(@PathVariable UUID id, @RequestBody MockOutcome body) {
        if (!mockEnabled) throw new BusinessRuleException("ONLINE_PAYMENT_UNAVAILABLE", "Online payment is not available.");
        boolean success = body != null && "SUCCESS".equalsIgnoreCase(body.outcome());
        return ApiResponse.ok(payments.completeMock(id, access.currentUser(), success));
    }

    // ---------------------------------------------------------------- staff

    @GetMapping("/api/v1/billing/payment-intents")
    @PreAuthorize("hasAnyAuthority('billing.read','appointment.read','appointment.book')")
    public ApiResponse<List<Map<String, Object>>> forAppointment(@RequestParam UUID appointmentId) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(payments.forAppointment(scope.tenantId(), scope.hospitalId(), appointmentId));
    }
}
