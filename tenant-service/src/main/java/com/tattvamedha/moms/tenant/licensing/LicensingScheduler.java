package com.tattvamedha.moms.tenant.licensing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps subscription statuses in step with their dates (grace period, expiry) and sends expiry reminders. Runs every
 * hour (and shortly after start-up); enforcement itself never waits for it, because every check works the status out
 * from the dates.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(prefix = "moms.licensing.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LicensingScheduler {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private static final Logger log = LoggerFactory.getLogger(LicensingScheduler.class);
    private final SubscriptionService subscriptions;

    public LicensingScheduler(SubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
    }


    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(initialDelayString = "${moms.licensing.scheduler.initial-delay:PT2M}", fixedDelayString = "${moms.licensing.scheduler.interval:PT1H}")
    public void runOnSchedule() {
        if (jobLock == null) {
            run();
            return;
        }
        jobLock.runExclusive("tenant.licensing-status", java.time.Duration.ofMinutes(30), java.time.Duration.ofMinutes(5), () -> run());
    }

    public void run() {
        try {
            int changed = subscriptions.syncStatuses(SubscriptionService.today());
            if (changed > 0) log.info("Licensing status job changed {} subscriptions", changed);
        } catch (RuntimeException e) {
            log.error("Licensing status job failed: {}", e.getMessage(), e);
        }
    }
}
