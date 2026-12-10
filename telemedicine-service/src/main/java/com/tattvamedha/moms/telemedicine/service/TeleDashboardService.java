package com.tattvamedha.moms.telemedicine.service;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.DashboardResponse;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.FacilityStats;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.PackageStats;
import com.tattvamedha.moms.telemedicine.entity.TeleFacility;
import com.tattvamedha.moms.telemedicine.repository.TeleFacilityRepository;
import com.tattvamedha.moms.telemedicine.repository.TeleSessionRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Organisation-wide teleconsultation figures per facility (the State / district command view). */
@Service
public class TeleDashboardService {

    private final TeleSessionRepository sessions;
    private final TeleFacilityRepository facilities;
    private final com.tattvamedha.moms.telemedicine.repository.TeleReferralRepository referrals;
    private final ScopeResolver scopes;
    private final java.time.Clock clock;

    public TeleDashboardService(TeleSessionRepository sessions, TeleFacilityRepository facilities,
                                com.tattvamedha.moms.telemedicine.repository.TeleReferralRepository referrals,
                                ScopeResolver scopes, java.time.Clock clock) {
        this.sessions = sessions;
        this.facilities = facilities;
        this.referrals = referrals;
        this.scopes = scopes;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardResponse summary(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new BusinessRuleException("INVALID_PERIOD", "The start date must not be after the end date.");
        }
        if (ChronoUnit.DAYS.between(from, to) > 366) {
            throw new BusinessRuleException("PERIOD_TOO_LONG", "Choose a period of at most one year.");
        }
        UUID tenantId = scopes.tenantScope();
        Map<UUID, TeleFacility> network = new HashMap<>();
        facilities.findByTenantIdOrderByFacilityLevelAscHospitalNameAsc(tenantId).forEach(f -> network.put(f.getHospitalId(), f));

        Map<UUID, long[]> counts = new LinkedHashMap<>();   // total, completed, cancelled, open, timed
        Map<UUID, Double> minutes = new HashMap<>();
        for (Object[] row : sessions.summarise(tenantId, from, to)) {
            UUID hospital = (UUID) row[0];
            String status = (String) row[1];
            long n = ((Number) row[2]).longValue();
            long[] c = counts.computeIfAbsent(hospital, k -> new long[5]);
            c[0] += n;
            switch (status) {
                case "ENDED" -> c[1] += n;
                case "CANCELLED" -> c[2] += n;
                default -> c[3] += n;
            }
            c[4] += ((Number) row[4]).longValue();
            minutes.merge(hospital, ((Number) row[3]).doubleValue(), Double::sum);
        }
        Map<UUID, Long> sent = new HashMap<>();
        for (Object[] row : referrals.sentBySpoke(tenantId, from, to)) {
            sent.put((UUID) row[0], ((Number) row[1]).longValue());
            counts.computeIfAbsent((UUID) row[0], k -> new long[5]);   // a spoke that only refers still gets a row
        }
        List<FacilityStats> rows = new ArrayList<>();
        long total = 0, completed = 0, cancelled = 0, open = 0, timed = 0;
        double allMinutes = 0;
        for (var e : counts.entrySet()) {
            long[] c = e.getValue();
            TeleFacility f = network.get(e.getKey());
            double m = minutes.getOrDefault(e.getKey(), 0d);
            rows.add(new FacilityStats(e.getKey(), f == null ? null : f.getHospitalName(),
                    f == null ? null : f.getFacilityLevel(), f == null ? null : f.getDistrict(),
                    c[0], c[1], c[2], c[3], c[4] == 0 ? null : round(m / c[4]),
                    f != null && f.isAamDesignated(), sent.getOrDefault(e.getKey(), 0L)));
            total += c[0];
            completed += c[1];
            cancelled += c[2];
            open += c[3];
            timed += c[4];
            allMinutes += m;
        }
        rows.sort(Comparator.comparingLong(FacilityStats::total).reversed());
        List<com.tattvamedha.moms.telemedicine.dto.ReferralDtos.HubReferralStats> hubs = new ArrayList<>();
        for (Object[] row : referrals.summarise(tenantId, from, to, clock.instant())) {
            long responded = ((Number) row[8]).longValue();
            hubs.add(new com.tattvamedha.moms.telemedicine.dto.ReferralDtos.HubReferralStats((UUID) row[0], (String) row[1],
                    ((Number) row[2]).longValue(), ((Number) row[3]).longValue(), ((Number) row[4]).longValue(),
                    ((Number) row[5]).longValue(), ((Number) row[6]).longValue(),
                    responded == 0 ? null : round(((Number) row[7]).doubleValue() / responded)));
        }
        hubs.sort(Comparator.comparingLong(com.tattvamedha.moms.telemedicine.dto.ReferralDtos.HubReferralStats::received).reversed());
        Map<com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage, long[]> pk = new java.util.EnumMap<>(
                com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage.class);
        for (Object[] row : sessions.byServicePackage(tenantId, from, to)) {
            pk.computeIfAbsent(com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage.valueOf((String) row[0]), k -> new long[2])[0]
                    += ((Number) row[1]).longValue();
        }
        for (Object[] row : referrals.byServicePackage(tenantId, from, to)) {
            pk.computeIfAbsent(com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage.valueOf((String) row[0]), k -> new long[2])[1]
                    += ((Number) row[1]).longValue();
        }
        List<PackageStats> packages = pk.entrySet().stream()
                .map(e -> new PackageStats(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();
        return new DashboardResponse(from, to, total, completed, cancelled, open,
                timed == 0 ? null : round(allMinutes / timed), rows, hubs, packages);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
