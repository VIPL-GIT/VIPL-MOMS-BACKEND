package com.tattvamedha.moms.hospital.licensing;

import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.integration.licensing.HospitalLicenseClient;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * One-time licensing of organisations that existed before hospital licensing (4 Dec 2026). After start-up it sends
 * each organisation's hospitals to tenant-service, which gives an organisation that has never been licensed a Legacy
 * subscription with one licence per hospital that is not closed or archived. tenant-service remembers every
 * organisation it migrated, so this is safe to repeat at every start; it retries every few minutes until
 * tenant-service answers, then stops.
 */
@Component
@ConditionalOnProperty(prefix = "moms.licensing.legacy-migration", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LegacyLicensingRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LegacyLicensingRunner.class);

    private final HospitalRepository hospitals;
    private final HospitalLicenseClient licenses;
    private final long delaySeconds;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "legacy-licensing");
        t.setDaemon(true);
        return t;
    });

    public LegacyLicensingRunner(HospitalRepository hospitals, HospitalLicenseClient licenses,
                                 @Value("${moms.licensing.legacy-migration.delay-seconds:60}") long delaySeconds) {
        this.hospitals = hospitals;
        this.licenses = licenses;
        this.delaySeconds = delaySeconds;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!licenses.enabled()) return;
        executor.schedule(this::attempt, delaySeconds, TimeUnit.SECONDS);
    }

    void attempt() {
        try {
            int migrated = migrateAll();
            log.info("Legacy licensing check finished; organisations licensed now: {}", migrated);
            executor.shutdown();
        } catch (RuntimeException e) {
            log.warn("Legacy licensing check postponed (tenant-service not reachable yet): {}", e.getMessage());
            executor.schedule(this::attempt, 5, TimeUnit.MINUTES);
        }
    }

    /** Returns how many organisations were licensed in this run. */
    public int migrateAll() {
        Map<UUID, List<Hospital>> byTenant = hospitals.findAll().stream().collect(Collectors.groupingBy(Hospital::getTenantId));
        int migrated = 0;
        for (Map.Entry<UUID, List<Hospital>> e : byTenant.entrySet()) {
            List<Map<String, Object>> list = new ArrayList<>();
            for (Hospital h : e.getValue()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("hospitalId", h.getId());
                m.put("name", h.getHospitalName());
                m.put("status", h.isDeleted() ? "ARCHIVED" : h.getStatus().name());
                list.add(m);
            }
            Map<String, Object> result = licenses.legacyMigration(e.getKey(), list);
            if (result != null && "MIGRATED".equals(result.get("outcome"))) {
                migrated++;
                log.info("Legacy licences given tenantId={} licensed={} skipped={}", e.getKey(), result.get("licensed"), result.get("skipped"));
            }
        }
        return migrated;
    }
}
