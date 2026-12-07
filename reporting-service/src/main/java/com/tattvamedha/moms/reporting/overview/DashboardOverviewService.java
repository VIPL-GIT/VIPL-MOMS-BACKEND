package com.tattvamedha.moms.reporting.overview;

import com.tattvamedha.moms.common.authz.AuthzContext;
import com.tattvamedha.moms.common.entitlement.EntitlementService;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.web.TraceContext;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Context;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Level;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Meta;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Overview;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Status;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Widget;
import com.tattvamedha.moms.reporting.overview.DashboardModels.WorkspaceOption;
import com.tattvamedha.moms.reporting.overview.DelegatedClient.Caller;
import com.tattvamedha.moms.reporting.overview.WidgetPlans.Ctx;
import com.tattvamedha.moms.reporting.overview.WidgetPlans.Loaded;
import com.tattvamedha.moms.reporting.overview.WidgetPlans.Plan;
import com.tattvamedha.moms.reporting.overview.WidgetPlans.Spec;
import com.tattvamedha.moms.reporting.overview.Workspace.Perms;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * The role-based dashboard behind {@code GET /api/v1/dashboard/overview}: one request from the client, the right
 * widgets for the person, every source asked in parallel with a time budget.
 *
 * <p>Identity, permissions, organisation and hospital come only from the verified token and the effective access
 * that auth-service resolved for this request. A hospital other than the person's own is accepted only when
 * {@link ScopeResolver} confirms the assignment (same check as every other module). A workspace chosen by the
 * client must be one of those the permissions open; it never adds access.</p>
 */
@Service
public class DashboardOverviewService {

    private static final Logger log = LoggerFactory.getLogger(DashboardOverviewService.class);
    private static final String ANALYTICS_FEATURE = "ADVANCED_ANALYTICS";

    private final DelegatedClient api;
    private final StatsSource stats;
    private final ScopeResolver scopes;
    private final ObjectProvider<EntitlementService> entitlements;
    private final ZoneId zone;
    private final Duration budget;
    private final ExecutorService widgetPool;
    private final ExecutorService fanoutPool;
    private Clock clock = Clock.systemUTC();

    public DashboardOverviewService(DelegatedClient api, StatsSource stats, ScopeResolver scopes,
                                    ObjectProvider<EntitlementService> entitlements,
                                    @Value("${moms.dashboard.timezone:Asia/Kolkata}") String timezone,
                                    @Value("${moms.dashboard.widget-budget:PT6S}") Duration budget,
                                    @Value("${moms.dashboard.threads:24}") int threads) {
        this.api = api;
        this.stats = stats;
        this.scopes = scopes;
        this.entitlements = entitlements;
        this.zone = ZoneId.of(timezone);
        this.budget = budget;
        this.widgetPool = Executors.newFixedThreadPool(threads, named("dashboard-widget"));
        this.fanoutPool = Executors.newFixedThreadPool(Math.max(4, threads / 2), named("dashboard-fanout"));
    }

    void clock(Clock clock) {
        this.clock = clock;
    }

    @PreDestroy
    void stop() {
        widgetPool.shutdownNow();
        fanoutPool.shutdownNow();
    }

    public Overview overview(String workspaceParam, LocalDate dateParam, HttpServletRequest request) {
        long started = System.nanoTime();
        CurrentActor actor = ActorResolver.current();
        if (actor.serviceAccount()) {
            throw new ScopeViolationException("DASHBOARD_FOR_PEOPLE", "The dashboard is for signed-in people.");
        }
        LocalDate today = LocalDate.now(clock.withZone(zone));
        LocalDate date = dateParam == null ? today : dateParam;
        if (date.isAfter(today) || date.isBefore(today.minusDays(366))) {
            throw new BusinessRuleException("INVALID_DATE", "Choose a date within the last year, up to today.");
        }

        // ---- level and scope (validated exactly as every module validates them)
        String headerHospital = request.getHeader(ScopeResolver.HOSPITAL_HEADER);
        if (headerHospital != null && !headerHospital.isBlank()) {
            try {
                UUID.fromString(headerHospital.trim());
            } catch (IllegalArgumentException e) {
                throw new BusinessRuleException("INVALID_HOSPITAL", "The selected hospital is not valid.");
            }
        }
        Level level;
        UUID tenantId;
        UUID hospitalId = null;
        if (actor.hospitalId() != null || (headerHospital != null && !headerHospital.isBlank())) {
            Scope scope = scopes.hospitalScope();
            level = Level.HOSPITAL;
            tenantId = scope.tenantId();
            hospitalId = scope.hospitalId();
        } else if (actor.tenantId() != null) {
            level = Level.ORGANISATION;
            tenantId = actor.tenantId();
        } else {
            level = Level.PLATFORM;
            tenantId = null;
        }
        Perms perms = new Perms(actor.authorities());
        boolean staffLinked = actor.staffId() != null;
        boolean platformUser = actor.tenantId() == null;
        boolean canChoose = actor.hospitalId() == null
                || AuthzContext.current().map(a -> a.authorizedHospitals().size() > 1).orElse(false);

        // ---- workspace: one of those the permissions open, never more
        List<Workspace> available = Workspace.available(level, perms, staffLinked, platformUser);
        Workspace workspace = available.isEmpty() ? null : available.get(0);
        if (workspaceParam != null && !workspaceParam.isBlank()) {
            Workspace asked;
            try {
                asked = Workspace.valueOf(workspaceParam.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BusinessRuleException("INVALID_WORKSPACE", "That dashboard does not exist.");
            }
            if (!available.contains(asked)) {
                throw new ScopeViolationException("WORKSPACE_NOT_AVAILABLE", "That dashboard is not available for your account here.");
            }
            workspace = asked;
        }

        AtomicInteger calls = new AtomicInteger();
        Caller caller = new Caller(request.getHeader("Authorization"), hospitalId, TraceContext.currentTraceId(), calls);
        boolean analytics = tenantId == null || analyticsIncluded(tenantId);
        Ctx ctx = new Ctx(caller, perms, tenantId, hospitalId, actor.staffId(), date, today, analytics, api, stats, this::fanout);

        List<Widget> widgets = workspace == null ? List.of() : run(WidgetPlans.plans(workspace, ctx), perms);
        boolean partial = widgets.stream().anyMatch(w -> w.status() == Status.UNAVAILABLE || w.status() == Status.STALE);
        List<WorkspaceOption> options = available.stream().map(w -> new WorkspaceOption(w.name(), w.label())).toList();
        Context context = new Context(level, workspace == null ? null : workspace.name(), workspace == null ? null : workspace.label(),
                options, tenantId, hospitalId, canChoose && level != Level.PLATFORM, staffLinked);
        long elapsed = (System.nanoTime() - started) / 1_000_000;
        log.info("Dashboard overview userId={} level={} workspace={} hospitalId={} widgets={} partial={} downstreamCalls={} elapsedMs={}",
                actor.userId(), level, workspace, hospitalId, widgets.size(), partial, calls.get(), elapsed);
        return new Overview(DashboardModels.CONTRACT_VERSION, Instant.now(clock), zone.getId(), date, context, widgets,
                workspace == null ? List.of() : QuickActions.forWorkspace(workspace, perms), partial,
                new Meta(calls.get(), elapsed, widgets.size()));
    }

    private boolean analyticsIncluded(UUID tenantId) {
        EntitlementService service = entitlements.getIfAvailable();
        if (service == null) {
            return true;
        }
        try {
            return service.get(tenantId).has(ANALYTICS_FEATURE);
        } catch (RuntimeException e) {
            // Same rule as the subscription filter: when the subscription cannot be confirmed, analytics stay closed.
            log.warn("Subscription could not be confirmed for dashboard analytics tenantId={}", tenantId);
            return false;
        }
    }

    /** Runs every plan in parallel; each finishes within the budget or is reported unavailable. */
    List<Widget> run(List<Plan> plans, Perms perms) {
        var security = org.springframework.security.core.context.SecurityContextHolder.getContext();
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        List<CompletableFuture<List<Widget>>> futures = new ArrayList<>();
        for (Plan plan : plans) {
            futures.add(CompletableFuture.supplyAsync(() -> {
                org.springframework.security.core.context.SecurityContextHolder.setContext(security);
                if (mdc != null) {
                    MDC.setContextMap(mdc);
                }
                try {
                    return build(plan, plan.loader().load(), null, null, perms);
                } finally {
                    org.springframework.security.core.context.SecurityContextHolder.clearContext();
                    MDC.clear();
                }
            }, widgetPool).completeOnTimeout(null, budget.toMillis(), TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> failed(plan, unwrap(ex), perms))
                    .thenApply(list -> list == null ? failed(plan, new TimeoutException(), perms) : list));
        }
        List<Widget> out = new ArrayList<>();
        for (CompletableFuture<List<Widget>> f : futures) {
            out.addAll(f.join());
        }
        out.sort(Comparator.comparingInt(Widget::order));
        return out;
    }

    private static Throwable unwrap(Throwable ex) {
        Throwable t = ex;
        while ((t instanceof java.util.concurrent.CompletionException || t instanceof java.util.concurrent.ExecutionException)
                && t.getCause() != null) {
            t = t.getCause();
        }
        return t;
    }

    private static List<Widget> build(Plan plan, Loaded loaded, Status status, String message, Perms perms) {
        List<Widget> out = new ArrayList<>();
        for (Spec s : plan.specs()) {
            Map<String, Object> data = loaded == null ? null : loaded.data().get(s.id());
            Status st = status != null ? status : loaded.staleAsOf() != null ? Status.STALE : Status.AVAILABLE;
            if (st == Status.AVAILABLE && data == null) {
                continue; // a plan may legitimately omit a widget (for example nothing to compare)
            }
            String msg = message != null ? message
                    : st == Status.STALE ? "Could not refresh; showing the last figures." : null;
            out.add(new Widget(s.id(), s.type(), s.title(), s.description(), st, msg,
                    loaded == null ? null : loaded.staleAsOf(),
                    QuickActions.allowed(s.viewAllKey(), perms) ? s.viewAllKey() : null, s.order(), data));
        }
        return out;
    }

    static List<Widget> failed(Plan plan, Throwable error, Perms perms) {
        Status status;
        String message;
        if (error instanceof WidgetPlans.NotApplicable na) {
            status = Status.NOT_APPLICABLE;
            message = na.getMessage();
        } else if (error instanceof WidgetPlans.NotIncluded ni) {
            status = Status.NOT_INCLUDED;
            message = ni.getMessage();
        } else if (error instanceof DelegatedClient.SourceException se && (se.status() == 401 || se.status() == 403)) {
            status = Status.NO_PERMISSION;
            message = "Your account cannot open this information here.";
        } else if (error instanceof DelegatedClient.SourceException se && se.status() == 404) {
            status = Status.NOT_APPLICABLE;
            message = "Not set up for this hospital.";
        } else {
            status = Status.UNAVAILABLE;
            message = "Temporarily unavailable. Figures are not shown rather than shown as zero.";
            if (!(error instanceof DelegatedClient.SourceException) && !(error instanceof TimeoutException)) {
                log.warn("Dashboard widget failed widgets={} error={}", plan.specs().stream().map(Spec::id).toList(),
                        error == null ? null : error.getClass().getSimpleName());
            }
        }
        return build(plan, null, status, message, perms);
    }

    /** Parallel sub-requests for one widget (organisation comparison); a failed task yields null. */
    private <T> List<T> fanout(List<Supplier<T>> tasks) {
        var security = org.springframework.security.core.context.SecurityContextHolder.getContext();
        List<CompletableFuture<T>> fs = tasks.stream().map(t -> CompletableFuture.supplyAsync(() -> {
            org.springframework.security.core.context.SecurityContextHolder.setContext(security);
            try {
                return t.get();
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }, fanoutPool).completeOnTimeout(null, Math.max(1000, budget.toMillis() - 1000), TimeUnit.MILLISECONDS)
                .exceptionally(ex -> null)).toList();
        List<T> out = new ArrayList<>();
        fs.forEach(f -> out.add(f.join()));
        return out;
    }

    private static ThreadFactory named(String prefix) {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, prefix + "-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }
}
