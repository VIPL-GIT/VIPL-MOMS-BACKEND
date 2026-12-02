package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.entity.BillingPolicy;
import com.tattvamedha.moms.billing.repository.BillingPolicyRepository;
import com.tattvamedha.moms.billing.room.RoomPolicy;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Phase 24: per-hospital billing policy (defaults apply until a hospital saves its own). */
@Service
@RequiredArgsConstructor
public class BillingPolicyService {

    private final BillingPolicyRepository policies;
    private final ScopeResolver scopes;
    private final JdbcTemplate jdbc;
    private final AuditPublisher audit;

    public record PolicyView(String roomBillingMode, LocalTime checkoutCutoff, int graceMinutes, String partialPeriodRule,
                             int halfDayHours, String sameDayTransferRule, String labChargePoint, String radiologyChargePoint,
                             BigDecimal cashierDiscountLimitPercent, BigDecimal supervisorDiscountLimitPercent, String supplyState,
                             String gstin, boolean configured, Instant updatedAt, String roomRuleSummary) {
    }

    public record PolicyRequest(
            @NotNull @Pattern(regexp = "CALENDAR_DAY|TWENTY_FOUR_HOUR", message = "Choose calendar day or 24-hour billing") String roomBillingMode,
            @NotNull(message = "Checkout time is required") LocalTime checkoutCutoff,
            @Min(0) @Max(720) int graceMinutes,
            @NotNull @Pattern(regexp = "FULL|HALF") String partialPeriodRule,
            @Min(1) @Max(23) int halfDayHours,
            @NotNull @Pattern(regexp = "HIGHER_TARIFF|LONGEST_STAY|END_OF_PERIOD") String sameDayTransferRule,
            @NotNull @Pattern(regexp = "ORDER|PERFORMED") String labChargePoint,
            @NotNull @Pattern(regexp = "ORDER|PERFORMED") String radiologyChargePoint,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal cashierDiscountLimitPercent,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal supervisorDiscountLimitPercent,
            @Size(max = 60) String supplyState,
            @Pattern(regexp = "^$|^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]Z[0-9A-Z]$", message = "Enter a valid 15-character GSTIN") String gstin,
            @NotBlank(message = "Say why the policy is changing") @Size(max = 500) String reason) {
    }

    /** The effective policy of a hospital (its saved row, or the defaults). */
    @Transactional(readOnly = true)
    public BillingPolicy effective(UUID tenantId, UUID hospitalId) {
        return policies.findByTenantIdAndHospitalId(tenantId, hospitalId).orElseGet(BillingPolicy::new);
    }

    public RoomPolicy roomPolicy(UUID tenantId, UUID hospitalId) {
        BillingPolicy p = effective(tenantId, hospitalId);
        return new RoomPolicy(p.getRoomBillingMode(), p.getCheckoutCutoff(), p.getGraceMinutes(), p.getPartialPeriodRule(),
                p.getHalfDayHours(), p.getSameDayTransferRule());
    }

    @Transactional(readOnly = true)
    public PolicyView get() {
        Scope scope = scopes.hospitalScope();
        var saved = policies.findByTenantIdAndHospitalId(scope.tenantId(), scope.hospitalId());
        return view(saved.orElseGet(BillingPolicy::new), saved.isPresent());
    }

    @Transactional
    public PolicyView update(PolicyRequest r) {
        Scope scope = scopes.hospitalScope();
        if (r.supervisorDiscountLimitPercent().compareTo(r.cashierDiscountLimitPercent()) < 0) {
            throw new BusinessRuleException("DISCOUNT_LIMITS_INVALID", "The supervisor's discount limit cannot be lower than the cashier's.");
        }
        BillingPolicy p = policies.findByTenantIdAndHospitalId(scope.tenantId(), scope.hospitalId()).orElseGet(() -> {
            BillingPolicy n = new BillingPolicy();
            n.setTenantId(scope.tenantId());
            n.setHospitalId(scope.hospitalId());
            return n;
        });
        String before = p.getId() == null ? null : summary(p);
        p.setRoomBillingMode(r.roomBillingMode());
        p.setCheckoutCutoff(r.checkoutCutoff());
        p.setGraceMinutes(r.graceMinutes());
        p.setPartialPeriodRule(r.partialPeriodRule());
        p.setHalfDayHours(r.halfDayHours());
        p.setSameDayTransferRule(r.sameDayTransferRule());
        p.setLabChargePoint(r.labChargePoint());
        p.setRadiologyChargePoint(r.radiologyChargePoint());
        p.setCashierDiscountLimitPercent(r.cashierDiscountLimitPercent());
        p.setSupervisorDiscountLimitPercent(r.supervisorDiscountLimitPercent());
        p.setSupplyState(r.supplyState() == null || r.supplyState().isBlank() ? null : r.supplyState().trim());
        p.setGstin(r.gstin() == null || r.gstin().isBlank() ? null : r.gstin().trim());
        policies.saveAndFlush(p);
        jdbc.update("""
                INSERT INTO billing_policy_changes (id, tenant_id, hospital_id, changed_by, changed_by_name, changed_at, reason, before_value, after_value)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", UUID.randomUUID(), scope.tenantId(), scope.hospitalId(),
                scope.actor().userId(), ActorResolver.currentDisplayName(), Timestamp.from(Instant.now()), r.reason().trim(), before, summary(p));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "BILLING_POLICY_CHANGED", "BillingPolicy",
                p.getId(), null, r.reason().trim());
        return view(p, true);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> history() {
        Scope scope = scopes.hospitalScope();
        return jdbc.queryForList("""
                SELECT changed_by_name AS "changedByName", changed_at AS "changedAt", reason, before_value AS "before", after_value AS "after"
                FROM billing_policy_changes WHERE tenant_id = ? AND hospital_id = ? ORDER BY changed_at DESC LIMIT 50""",
                scope.tenantId(), scope.hospitalId());
    }

    static String summary(BillingPolicy p) {
        return "room=" + p.getRoomBillingMode() + ", checkout=" + p.getCheckoutCutoff() + ", grace=" + p.getGraceMinutes()
                + "min, partial=" + p.getPartialPeriodRule() + "/" + p.getHalfDayHours() + "h, transfer=" + p.getSameDayTransferRule()
                + ", lab=" + p.getLabChargePoint() + ", radiology=" + p.getRadiologyChargePoint() + ", discount limits="
                + p.getCashierDiscountLimitPercent() + "%/" + p.getSupervisorDiscountLimitPercent() + "%";
    }

    private static PolicyView view(BillingPolicy p, boolean configured) {
        RoomPolicy rp = new RoomPolicy(p.getRoomBillingMode(), p.getCheckoutCutoff(), p.getGraceMinutes(), p.getPartialPeriodRule(),
                p.getHalfDayHours(), p.getSameDayTransferRule());
        return new PolicyView(p.getRoomBillingMode(), p.getCheckoutCutoff(), p.getGraceMinutes(), p.getPartialPeriodRule(),
                p.getHalfDayHours(), p.getSameDayTransferRule(), p.getLabChargePoint(), p.getRadiologyChargePoint(),
                p.getCashierDiscountLimitPercent(), p.getSupervisorDiscountLimitPercent(), p.getSupplyState(), p.getGstin(), configured,
                p.getUpdatedAt(), rp.describe());
    }
}
