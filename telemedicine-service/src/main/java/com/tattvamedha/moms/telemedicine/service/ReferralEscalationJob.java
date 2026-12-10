package com.tattvamedha.moms.telemedicine.service;

import com.tattvamedha.moms.telemedicine.repository.TeleReferralRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every minute: referrals still waiting for a specialist past their response target move to the next hub up the
 * network (or, at the top, are flagged to every doctor there once). One instance at a time when scaled out.
 */
@Component
public class ReferralEscalationJob {

    private static final Logger log = LoggerFactory.getLogger(ReferralEscalationJob.class);

    @Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private final TeleReferralRepository referrals;
    private final TeleReferralService service;
    private final Clock clock;

    public ReferralEscalationJob(TeleReferralRepository referrals, TeleReferralService service, Clock clock) {
        this.referrals = referrals;
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${moms.telemedicine.referral.job-interval:PT1M}", initialDelayString = "PT45S")
    public void runOnSchedule() {
        if (jobLock == null) {
            runOnce();
            return;
        }
        jobLock.runExclusive("telemedicine.referral-escalation", Duration.ofMinutes(5), Duration.ofSeconds(10), this::runOnce);
    }

    /** One pass (also called by tests). Returns how many referrals were handled. */
    public int runOnce() {
        int handled = 0;
        for (UUID id : referrals.overdueIds(clock.instant(), PageRequest.of(0, 100))) {
            try {
                service.handleOverdue(id);
                handled++;
            } catch (RuntimeException ex) {
                log.warn("Referral escalation failed referralId={}: {}", id, ex.getMessage());
            }
        }
        return handled;
    }
}
