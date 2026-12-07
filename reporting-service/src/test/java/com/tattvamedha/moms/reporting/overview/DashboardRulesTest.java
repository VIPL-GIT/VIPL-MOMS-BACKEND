package com.tattvamedha.moms.reporting.overview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Level;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Status;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Widget;
import com.tattvamedha.moms.reporting.overview.DashboardModels.WidgetType;
import com.tattvamedha.moms.reporting.overview.StatsSource.Source;
import com.tattvamedha.moms.reporting.overview.WidgetPlans.Plan;
import com.tattvamedha.moms.reporting.overview.WidgetPlans.Spec;
import com.tattvamedha.moms.reporting.overview.Workspace.Perms;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class DashboardRulesTest {

    static Perms perms(String... codes) {
        return new Perms(Set.of(codes));
    }

    // ------------------------------------------------------------------ workspaces

    @Test
    void workspacesComeFromPermissionsNotRoleNames() {
        assertThat(Workspace.available(Level.HOSPITAL, perms("appointment.consult", "reports.dashboard.read"), true, false))
                .containsExactly(Workspace.DOCTOR, Workspace.HOSPITAL_OPERATIONS);
        // Same permissions without a staff record: no personal clinical dashboard.
        assertThat(Workspace.available(Level.HOSPITAL, perms("appointment.consult", "reports.dashboard.read"), false, false))
                .containsExactly(Workspace.HOSPITAL_OPERATIONS);
        // A role called "...ADMIN" with only a lab permission gets the lab dashboard and nothing else.
        assertThat(Workspace.available(Level.HOSPITAL, perms("laboratory.sample.collect"), false, false)).containsExactly(Workspace.LABORATORY);
        assertThat(Workspace.available(Level.HOSPITAL, perms("profile.read"), true, false)).isEmpty();
        // Billing staff do not get finance analytics without a finance permission.
        assertThat(Workspace.available(Level.HOSPITAL, perms("billing.read", "billing.payment.collect"), false, false))
                .containsExactly(Workspace.BILLING);
        // Organisation and platform levels never offer hospital work areas.
        assertThat(Workspace.available(Level.ORGANISATION, perms("hospital.read", "appointment.consult"), true, false))
                .containsExactly(Workspace.ORGANISATION);
        assertThat(Workspace.available(Level.PLATFORM, perms("tenant.read"), false, false)).isEmpty();
        assertThat(Workspace.available(Level.PLATFORM, perms("tenant.read"), false, true)).containsExactly(Workspace.PLATFORM);
    }

    @Test
    void frontDeskNeedsAFrontDeskActionAndNotJustReading() {
        assertThat(Workspace.available(Level.HOSPITAL, perms("appointment.read"), false, false)).isEmpty();
        assertThat(Workspace.available(Level.HOSPITAL, perms("appointment.read", "appointment.checkin"), false, false))
                .containsExactly(Workspace.FRONT_DESK);
    }

    // ------------------------------------------------------------------ quick actions and view-all links

    @Test
    void quickActionsFollowPermissionsAndWorkspace() {
        var nurse = QuickActions.forWorkspace(Workspace.NURSING, perms("admission.nursing.manage"));
        assertThat(nurse).extracting(DashboardModels.QuickAction::actionKey).containsExactly("MY_WARD", "SCAN_PATIENT", "HANDOVERS");
        assertThat(QuickActions.forWorkspace(Workspace.DOCTOR, perms("appointment.consult")))
                .extracting(DashboardModels.QuickAction::actionKey).containsExactly("MY_OPD_QUEUE");
        assertThat(QuickActions.allowed("LAB_WORKLIST", perms("reports.dashboard.read"))).isFalse();
        assertThat(QuickActions.allowed("LAB_WORKLIST", perms("laboratory.read"))).isTrue();
        assertThat(QuickActions.allowed(null, perms("laboratory.read"))).isFalse();
        assertThat(QuickActions.keys()).doesNotHaveDuplicates().allMatch(k -> k.matches("[A-Z_]+"));
    }

    // ------------------------------------------------------------------ failure states

    @Test
    void failuresAreNamedNotZeroed() {
        Plan plan = new Plan(List.of(new Spec("x", WidgetType.KPI, "X", null, "LAB_WORKLIST", 1)), () -> null);
        Perms p = perms("laboratory.read");
        assertThat(DashboardOverviewService.failed(plan, new TimeoutException(), p).get(0).status()).isEqualTo(Status.UNAVAILABLE);
        assertThat(DashboardOverviewService.failed(plan, new DelegatedClient.SourceException(503, "x"), p).get(0).status()).isEqualTo(Status.UNAVAILABLE);
        assertThat(DashboardOverviewService.failed(plan, new DelegatedClient.SourceException(403, "x"), p).get(0).status()).isEqualTo(Status.NO_PERMISSION);
        assertThat(DashboardOverviewService.failed(plan, new DelegatedClient.SourceException(404, "x"), p).get(0).status()).isEqualTo(Status.NOT_APPLICABLE);
        assertThat(DashboardOverviewService.failed(plan, new WidgetPlans.NotIncluded("n"), p).get(0).status()).isEqualTo(Status.NOT_INCLUDED);
        Widget w = DashboardOverviewService.failed(plan, new RuntimeException("boom"), p).get(0);
        assertThat(w.status()).isEqualTo(Status.UNAVAILABLE);
        assertThat(w.data()).isNull();
        assertThat(w.message()).doesNotContain("boom");
        assertThat(w.viewAllKey()).isEqualTo("LAB_WORKLIST");
        assertThat(DashboardOverviewService.failed(plan, new TimeoutException(), perms("billing.read")).get(0).viewAllKey()).isNull();
    }

    // ------------------------------------------------------------------ KPI arithmetic

    @Test
    void appointmentsOfTheDayLeaveOutCancelledAndUnpaidHolds() {
        assertThat(WidgetPlans.activeAppointments(Map.of("appointmentsToday", 12, "cancelledToday", 2, "pendingPaymentToday", 1)))
                .isEqualByComparingTo("9");
        assertThat(WidgetPlans.activeAppointments(Map.of())).isEqualByComparingTo("0");
        // never negative even when the inputs disagree
        assertThat(WidgetPlans.activeAppointments(Map.of("appointmentsToday", 1, "cancelledToday", 2))).isEqualByComparingTo("0");
    }

    @Test
    void occupancyAndBedAlertsUseOnlyRealBeds() {
        assertThat(WidgetPlans.occupancyNote(Map.of("totalBeds", 20, "occupiedBeds", 7))).isEqualTo("35% occupied (7 of 20)");
        assertThat(WidgetPlans.occupancyNote(Map.of("totalBeds", 0, "occupiedBeds", 0))).isEqualTo("No beds set up");
        assertThat(WidgetPlans.bedAlerts(Map.of("totalBeds", 10, "bedsReady", 0))).extracting(a -> a.get("level")).containsExactly("CRITICAL");
        // no beds at all is not a shortage alert, and an unknown ready count is not treated as zero
        assertThat(WidgetPlans.bedAlerts(Map.of("totalBeds", 0, "bedsReady", 0))).isEmpty();
        assertThat(WidgetPlans.bedAlerts(Map.of("totalBeds", 10))).isEmpty();
    }

    @Test
    void moneyIsKeptAsDecimals() {
        Map<String, Object> items = WidgetPlans.financeItems(Map.of("collectedToday", new BigDecimal("1250.50"), "outstandingAmount", new BigDecimal("300.00")));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> list = (List<Map<String, Object>>) items.get("items");
        assertThat(list.get(0).get("value")).isEqualTo(new BigDecimal("1250.50"));
        assertThat(list.get(0).get("unit")).isEqualTo("INR");
        assertThat(list).extracting(m -> m.get("key")).containsExactly("collected", "invoices", "outstanding", "unbilled", "claims");
    }

    // ------------------------------------------------------------------ statistics cache

    @Test
    @SuppressWarnings("unchecked")
    void statisticsAreCachedPerHospitalAndFallBackToStaleFiguresWithTheirTime() {
        InternalServiceClient client = mock(InternalServiceClient.class);
        StatsSource s = new StatsSource(client, Duration.ofSeconds(30), Duration.ofMinutes(10));
        Instant t0 = Instant.parse("2026-12-06T04:00:00Z");
        s.clock(Clock.fixed(t0, ZoneOffset.UTC));
        UUID tenant = UUID.randomUUID();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 12, 6);
        when(client.getOptional(eq("laboratory-service"), any(), eq(tenant), eq(a), any()))
                .thenReturn(Optional.of(ApiResponse.ok(Map.of("pendingCollection", 3))));
        when(client.getOptional(eq("laboratory-service"), any(), eq(tenant), eq(b), any()))
                .thenReturn(Optional.of(ApiResponse.ok(Map.of("pendingCollection", 8))));
        AtomicInteger calls = new AtomicInteger();

        assertThat(s.get(tenant, a, Source.LABORATORY, day, calls).values()).containsEntry("pendingCollection", 3);
        assertThat(s.get(tenant, a, Source.LABORATORY, day, calls).values()).containsEntry("pendingCollection", 3);
        assertThat(s.get(tenant, b, Source.LABORATORY, day, calls).values()).containsEntry("pendingCollection", 8);
        verify(client, times(1)).getOptional(eq("laboratory-service"), any(), eq(tenant), eq(a), any());
        assertThat(calls.get()).isEqualTo(2);

        // After the fresh period the source is asked again; when it fails, the last figures come back marked stale.
        s.clock(Clock.fixed(t0.plusSeconds(60), ZoneOffset.UTC));
        when(client.getOptional(eq("laboratory-service"), any(), eq(tenant), eq(a), any()))
                .thenThrow(new ExternalServiceException("down"));
        StatsSource.Stats stale = s.get(tenant, a, Source.LABORATORY, day, calls);
        assertThat(stale.stale()).isTrue();
        assertThat(stale.asOf()).isEqualTo(t0);

        // Beyond the stale limit nothing is shown rather than old figures.
        s.clock(Clock.fixed(t0.plus(Duration.ofMinutes(11)), ZoneOffset.UTC));
        assertThatThrownBy(() -> s.get(tenant, a, Source.LABORATORY, day, calls)).isInstanceOf(DelegatedClient.SourceException.class);
        // A different day is a different entry: no figures of another day are reused.
        assertThatThrownBy(() -> s.get(tenant, a, Source.LABORATORY, day.minusDays(1), calls)).isInstanceOf(DelegatedClient.SourceException.class);
    }

    @Test
    void pageHelpersReadAllPageShapes() {
        assertThat(DelegatedClient.total(Map.of("content", List.of(Map.of()), "totalElements", 41))).isEqualTo(41);
        assertThat(DelegatedClient.total(Map.of("content", List.of(Map.of()), "total", 7))).isEqualTo(7);
        assertThat(DelegatedClient.total(List.of(Map.of(), Map.of()))).isEqualTo(2);
        assertThat(DelegatedClient.rows(Map.of("content", List.of(Map.of("a", 1))))).hasSize(1);
        assertThat(DelegatedClient.unwrap(Map.of("success", true, "data", List.of(1)))).isEqualTo(List.of(1));
        assertThat(DelegatedClient.unwrap(Map.of("content", List.of()))).isEqualTo(Map.of("content", List.of()));
    }
}
