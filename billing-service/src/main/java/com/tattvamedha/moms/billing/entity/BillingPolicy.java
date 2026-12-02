package com.tattvamedha.moms.billing.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Phase 24: a hospital's billing rules (room charging, diagnostic charge point, discount limits). */
@Getter
@Setter
@Entity
@Table(name = "billing_policies")
public class BillingPolicy extends HospitalScopedEntity {

    @Column(name = "room_billing_mode", nullable = false, length = 20)
    private String roomBillingMode = "CALENDAR_DAY";

    @Column(name = "checkout_cutoff", nullable = false)
    private LocalTime checkoutCutoff = LocalTime.NOON;

    @Column(name = "grace_minutes", nullable = false)
    private int graceMinutes = 60;

    @Column(name = "partial_period_rule", nullable = false, length = 10)
    private String partialPeriodRule = "FULL";

    @Column(name = "half_day_hours", nullable = false)
    private int halfDayHours = 6;

    @Column(name = "same_day_transfer_rule", nullable = false, length = 20)
    private String sameDayTransferRule = "HIGHER_TARIFF";

    @Column(name = "lab_charge_point", nullable = false, length = 12)
    private String labChargePoint = "ORDER";

    @Column(name = "radiology_charge_point", nullable = false, length = 12)
    private String radiologyChargePoint = "ORDER";

    @Column(name = "cashier_discount_limit_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal cashierDiscountLimitPercent = BigDecimal.TEN;

    @Column(name = "supervisor_discount_limit_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal supervisorDiscountLimitPercent = BigDecimal.valueOf(50);

    @Column(name = "supply_state", length = 60)
    private String supplyState;

    /** The hospital's GST registration, printed on tax invoices. */
    @Column(name = "gstin", length = 15)
    private String gstin;
}
