package com.tattvamedha.moms.billing.room;

import com.tattvamedha.moms.billing.entity.BillingAccount;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
import com.tattvamedha.moms.billing.repository.BillingAccountRepository;
import com.tattvamedha.moms.billing.repository.ChargeRepository;
import com.tattvamedha.moms.billing.room.RoomChargeCalculator.Interval;
import com.tattvamedha.moms.billing.room.RoomChargeCalculator.Period;
import com.tattvamedha.moms.billing.room.RoomChargeCalculator.Segment;
import com.tattvamedha.moms.billing.service.AccountEvents;
import com.tattvamedha.moms.billing.service.BillingPolicyService;
import com.tattvamedha.moms.billing.service.ChargeIntakeService;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.security.Scope;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Phase 24: room charges computed by billing from the admission's actual bed stays (admission-service owns them).
 *
 * <p>Each closed period (calendar day or 24 hours, per the admission's frozen policy) becomes one charge with key
 * {@code room:{admission}:{period}:{service}:{tariffClass}:{quantity}} and source {@code ROOM_PERIOD /
 * nameUUID(admission:period)}. Running the engine again changes nothing; if late information (a back-dated transfer)
 * changes an <em>unbilled</em> period, the old charge is voided and the right one posted. Invoiced periods are never
 * changed automatically. Bed-day charges posted by the earlier admission-service job are recognised so no day is
 * charged twice.
 */
@Slf4j
@Service
public class RoomChargeEngine {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    public static final String SOURCE = "ROOM_PERIOD";
    static final String LEGACY_SOURCE = "BED_DAY";
    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final InternalServiceClient client;
    private final ReferenceDataClient references;
    private final ChargeIntakeService intake;
    private final ChargeRepository charges;
    private final BillingAccountRepository accounts;
    private final BillingPolicyService policies;
    private final AccountEvents events;
    private final TransactionTemplate tx;
    private Clock clock = Clock.systemUTC();

    @Autowired
    public RoomChargeEngine(InternalServiceClient client, ReferenceDataClient references, ChargeIntakeService intake,
                            ChargeRepository charges, BillingAccountRepository accounts, BillingPolicyService policies,
                            AccountEvents events, org.springframework.transaction.PlatformTransactionManager txm) {
        this.client = client;
        this.references = references;
        this.intake = intake;
        this.charges = charges;
        this.accounts = accounts;
        this.policies = policies;
        this.events = events;
        this.tx = new TransactionTemplate(txm);
        this.tx.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
    }

    /** Tests move time to run multi-day scenarios without changing real transaction timestamps. */
    public void useClock(Clock c) {
        this.clock = c;
    }

    public Instant now() {
        return clock.instant();
    }

    // ------------------------------------------------------------------ what admission-service returns

    public record OccupancyInterval(UUID occupancyId, UUID wardId, String wardName, String wardType, String tariffClass,
                                    UUID bedChargeServiceId, String roomNumber, String roomName, String bedNumber,
                                    Instant occupiedAt, Instant releasedAt) {
    }

    public record Occupancy(UUID admissionId, UUID patientId, String admissionNumber, String status, Instant admittedAt,
                            Instant dischargeInitiatedAt, Instant dischargedAt, List<OccupancyInterval> intervals) {
    }

    // ------------------------------------------------------------------ what the statement shows

    public record PeriodView(String key, Instant start, Instant end, String wardName, String roomBed, String tariffClass,
                             BigDecimal unitPrice, BigDecimal quantity, BigDecimal taxPercent, String status, String note) {
    }

    public record RoomStatement(boolean available, String policy, String admissionStatus, Instant admittedAt, Instant dischargedAt,
                                Instant chargesThrough, List<OccupancyInterval> intervals, List<PeriodView> periods,
                                List<String> warnings) {
        static RoomStatement unavailable(String why) {
            return new RoomStatement(false, null, null, null, null, null, List.of(), List.of(), List.of(why));
        }
    }

    public Optional<Occupancy> occupancy(Scope scope, UUID admissionId) {
        try {
            return client.getOptional("admission-service", "/api/v1/admissions/internal/occupancy/" + admissionId,
                    scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<Occupancy>>() { }).map(ApiResponse::data);
        } catch (RuntimeException e) {
            log.warn("Occupancy of admission {} could not be loaded: {}", admissionId, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Brings the account's room charges up to date (when {@code post}) and returns the period-by-period view. Runs in
     * the caller's transaction.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public RoomStatement reconcile(Scope scope, BillingAccount account, boolean post) {
        if (!"IPD".equals(account.getAccountType()) || account.getAdmissionId() == null) {
            return new RoomStatement(true, null, null, null, null, null, List.of(), List.of(), List.of());
        }
        Optional<Occupancy> loaded = occupancy(scope, account.getAdmissionId());
        if (loaded.isEmpty()) {
            return RoomStatement.unavailable("Bed occupancy could not be loaded from the admission service; room charges were not updated.");
        }
        Occupancy occ = loaded.get();
        List<String> warnings = new ArrayList<>();
        List<Charge> existing = new ArrayList<>(charges.findByTenantIdAndHospitalIdAndAdmissionIdAndSourceTypeAndReversalOfIdIsNull(
                scope.tenantId(), scope.hospitalId(), account.getAdmissionId(), SOURCE));
        List<Charge> legacy = charges.findByTenantIdAndHospitalIdAndAdmissionIdAndSourceTypeAndReversalOfIdIsNull(
                scope.tenantId(), scope.hospitalId(), account.getAdmissionId(), LEGACY_SOURCE);

        if ("CANCELLED".equals(occ.status())) {
            if (post) {
                for (Charge c : existing) {
                    voidCharge(scope, c, "Admission cancelled");
                }
                for (Charge c : legacy) {
                    voidCharge(scope, c, "Admission cancelled");
                }
            }
            return new RoomStatement(true, null, occ.status(), occ.admittedAt(), null, null, occ.intervals(), List.of(),
                    List.of("The admission was cancelled; no room charges apply."));
        }

        RoomPolicy policy = account.getRoomPolicy() != null ? RoomPolicy.parse(account.getRoomPolicy())
                : policies.roomPolicy(scope.tenantId(), scope.hospitalId());
        if (!legacy.isEmpty() && !policy.calendarDay()) {
            policy = policy.withMode("CALENDAR_DAY");
            warnings.add("Charged per calendar day because bed-days were already posted before Phase 24.");
        }
        if (post && account.getRoomPolicy() == null) {
            account.setRoomPolicy(policy.serialize());
        }

        Instant now = now();
        Instant frozen = account.getRoomChargesThrough();
        Instant until = frozen != null && frozen.isBefore(now) ? frozen : now;
        Instant actualEnd = null;
        if ("DISCHARGED".equals(occ.status())) {
            actualEnd = occ.dischargedAt();
            if (actualEnd == null) {
                actualEnd = occ.intervals().stream().map(OccupancyInterval::releasedAt).filter(java.util.Objects::nonNull)
                        .max(Instant::compareTo).orElse(now);
            }
        }
        Instant stayEnd = actualEnd;
        if (frozen != null && (stayEnd == null || frozen.isBefore(stayEnd))) {
            stayEnd = frozen;
        }
        List<Interval> intervals = occ.intervals().stream()
                .map(i -> new Interval(i.occupancyId(), i.wardId(), i.wardName(), i.wardType(), i.tariffClass(), i.bedChargeServiceId(),
                        roomLabel(i), i.bedNumber(), i.occupiedAt(), i.releasedAt()))
                .toList();
        List<Period> periods = RoomChargeCalculator.periods(intervals, stayEnd, until, policy, ZONE);

        Map<String, PriceRef> priceCache = new HashMap<>();
        List<PeriodView> views = new ArrayList<>();
        Set<String> chargedPeriods = new HashSet<>();
        for (Period p : periods) {
            List<BigDecimal> prices = new ArrayList<>();
            List<PriceRef> refs = new ArrayList<>();
            for (Segment s : p.segments()) {
                PriceRef ref = price(scope, s.interval(), p.priceDate(), priceCache, warnings);
                refs.add(ref);
                prices.add(ref == null ? null : ref.unitPrice());
            }
            int chosen = RoomChargeCalculator.choose(p.segments(), prices, policy.transferRule());
            if (chosen < 0) {
                Segment any = p.segments().isEmpty() ? null : p.segments().get(0);
                views.add(new PeriodView(p.key(), p.start(), p.end(), any == null ? null : any.interval().wardName(),
                        any == null ? null : bedLabel(any.interval()), any == null ? null : any.interval().tariffClass(),
                        null, BigDecimal.ZERO, null, "NOT_CHARGED", "No room tariff is configured for this ward"));
                continue;
            }
            Segment seg = p.segments().get(chosen);
            PriceRef ref = refs.get(chosen);
            String status;
            String note = p.note();
            if (!p.closed()) {
                status = "PROVISIONAL"; // the running day / period: decided when it ends or at settlement
                if (note == null) {
                    note = "Charged when the day ends or at settlement";
                }
            } else if (p.quantity().signum() == 0) {
                status = "NOT_CHARGED";
            } else {
                chargedPeriods.add(p.key());
                status = post ? postPeriod(scope, account, occ, p, seg, ref, existing, legacy) : current(account, p, existing, legacy);
                if ("LOCKED".equals(status)) {
                    note = "Already invoiced at the earlier rate; corrections are made by credit note";
                    status = "POSTED";
                }
            }
            if (p.segments().size() > 1 && note == null) {
                note = "Transfer during this period; charged at " + seg.interval().wardName();
            }
            views.add(new PeriodView(p.key(), p.start(), p.end(), seg.interval().wardName(), bedLabel(seg.interval()),
                    seg.interval().tariffClass(), ref.unitPrice(), p.quantity(), null, status, note));
        }
        if (post) {
            // Charges for periods that are no longer chargeable (e.g. a stay corrected to end earlier).
            for (Charge c : existing) {
                String periodKey = periodKeyOf(c);
                if (periodKey != null && !chargedPeriods.contains(periodKey) && c.getStatus() != ChargeStatus.CANCELLED
                        && periods.stream().anyMatch(p -> p.key().equals(periodKey) && p.closed()) ) {
                    voidCharge(scope, c, "Room period no longer chargeable");
                }
            }
        }
        return new RoomStatement(true, policy.describe(), occ.status(), occ.admittedAt(), actualEnd, frozen, occ.intervals(), views, warnings);
    }

    private String postPeriod(Scope scope, BillingAccount account, Occupancy occ, Period p, Segment seg, PriceRef ref,
                              List<Charge> existing, List<Charge> legacy) {
        if (p.key().length() == 10 && legacyCovers(legacy, account.getAdmissionId(), p.key())) {
            return "POSTED";
        }
        String key = key(account.getAdmissionId(), p, seg.interval(), ref);
        UUID source = periodSource(account.getAdmissionId(), p.key());
        List<Charge> forPeriod = existing.stream().filter(c -> source.equals(c.getSourceId()) && c.getStatus() != ChargeStatus.CANCELLED).toList();
        if (forPeriod.stream().anyMatch(c -> key.equals(c.getIdempotencyKey()))) {
            return "POSTED";
        }
        if (forPeriod.stream().anyMatch(c -> c.getStatus() == ChargeStatus.BILLED)) {
            return "LOCKED";
        }
        if (charges.findByIdempotencyKey(key).isPresent()) {
            return "WAIVED"; // posted earlier and then reversed by an authorised user: never re-posted
        }
        for (Charge c : forPeriod) {
            voidCharge(scope, c, "Room period re-evaluated (transfer recorded later)");
        }
        Interval i = seg.interval();
        String desc = "Room charges - " + i.wardName() + (bedLabel(i) == null ? "" : " (" + bedLabel(i) + ")") + " - "
                + (p.key().startsWith("P") ? "period " + p.key().substring(1) + " from " + p.start().atZone(ZONE).toLocalDate() : p.key());
        ChargeRequest r = new ChargeRequest(key, scope.tenantId(), scope.hospitalId(), account.getPatientId(), account.getPatientName(),
                account.getPatientUhid(), null, account.getAdmissionId(), "billing-service", SOURCE, source, ref.serviceId(),
                ref.serviceCode(), desc.length() > 300 ? desc.substring(0, 300) : desc, "BED_CHARGE", p.quantity(), ref.unitPrice(),
                ref.taxPercent(), ref.hsnSacCode(), ref.discountAllowed(), ref.departmentId(), null, p.end());
        Charge c = intake.post(scope, r, key, new ChargeIntakeService.Extras(i.tariffClass(), "CATALOGUE:" + ref.priceSource(),
                p.priceDate(), p.start(), p.end(), i.wardType(), null, account.getId()));
        existing.add(c);
        return "POSTED";
    }

    private String current(BillingAccount account, Period p, List<Charge> existing, List<Charge> legacy) {
        if (p.key().length() == 10 && legacyCovers(legacy, account.getAdmissionId(), p.key())) {
            return "POSTED";
        }
        UUID source = periodSource(account.getAdmissionId(), p.key());
        return existing.stream().anyMatch(c -> source.equals(c.getSourceId()) && c.getStatus() != ChargeStatus.CANCELLED)
                ? "POSTED" : "DUE";
    }

    private void voidCharge(Scope scope, Charge c, String reason) {
        if (c.getStatus() == ChargeStatus.CANCELLED || c.getStatus() == ChargeStatus.BILLED) {
            return; // billed periods are corrected by credit note, never automatically
        }
        intake.cancel(new com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeCancellation(scope.tenantId(), scope.hospitalId(),
                c.getSourceType(), c.getSourceId(), reason));
    }

    private PriceRef price(Scope scope, Interval i, LocalDate day, Map<String, PriceRef> cache, List<String> warnings) {
        if (i.bedChargeServiceId() == null) {
            return null;
        }
        String k = i.bedChargeServiceId() + "|" + i.tariffClass() + "|" + day;
        if (cache.containsKey(k)) {
            return cache.get(k);
        }
        PriceRef ref = null;
        try {
            ref = references.price(scope, i.bedChargeServiceId(), i.tariffClass(), day);
        } catch (RuntimeException e) {
            warnings.add("Room tariff of " + i.wardName() + " could not be read for " + day + ": " + e.getMessage());
        }
        cache.put(k, ref);
        return ref;
    }

    static boolean legacyCovers(List<Charge> legacy, UUID admissionId, String day) {
        UUID src = UUID.nameUUIDFromBytes((admissionId + ":" + day).getBytes(StandardCharsets.UTF_8));
        return legacy.stream().anyMatch(c -> src.equals(c.getSourceId()) && c.getStatus() != ChargeStatus.CANCELLED);
    }

    public static UUID periodSource(UUID admissionId, String periodKey) {
        return UUID.nameUUIDFromBytes(("room:" + admissionId + ":" + periodKey).getBytes(StandardCharsets.UTF_8));
    }

    static String key(UUID admissionId, Period p, Interval i, PriceRef ref) {
        return "room:" + admissionId + ":" + p.key() + ":" + ref.serviceId() + ":" + i.tariffClass() + ":" + p.quantity().stripTrailingZeros().toPlainString();
    }

    static String periodKeyOf(Charge c) {
        String k = c.getIdempotencyKey();
        if (k == null || !k.startsWith("room:")) {
            return null;
        }
        String[] parts = k.split(":");
        return parts.length > 2 ? parts[2] : null;
    }

    private static String roomLabel(OccupancyInterval i) {
        return i.roomName() != null ? i.roomName() : i.roomNumber();
    }

    private static String bedLabel(Interval i) {
        String room = i.roomLabel();
        if (room == null && i.bedNumber() == null) {
            return null;
        }
        return (room == null ? "" : "Room " + room + ", ") + "Bed " + (i.bedNumber() == null ? "-" : i.bedNumber());
    }

    // ------------------------------------------------------------------ scheduler

    /** Hourly: closes the periods that ended (midnight for calendar days) for every open inpatient account. */

    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(cron = "${moms.billing.room-charge-cron:0 7 * * * *}", zone = "Asia/Kolkata")
    public void closeEndedPeriodsOnSchedule() {
        if (jobLock == null) {
            closeEndedPeriods();
            return;
        }
        jobLock.runExclusive("billing.room-charges", java.time.Duration.ofMinutes(50), java.time.Duration.ofMinutes(5), () -> closeEndedPeriods());
    }

    public void closeEndedPeriods() {
        List<UUID> ids = accounts.openInpatientAccounts().stream().map(BillingAccount::getId).toList();
        int failed = 0;
        for (UUID id : ids) {
            try {
                tx.executeWithoutResult(s -> {
                    BillingAccount a = accounts.findById(id).orElseThrow();
                    reconcile(new Scope(a.getTenantId(), a.getHospitalId(), null), a, true);
                });
            } catch (RuntimeException e) {
                failed++;
                log.warn("Room charges not updated for account {}: {}", id, e.getMessage());
            }
        }
        if (!ids.isEmpty()) {
            log.info("Room charge run: {} open inpatient account(s), {} failed", ids.size(), failed);
        }
    }

    AccountEvents events() {
        return events;
    }
}
