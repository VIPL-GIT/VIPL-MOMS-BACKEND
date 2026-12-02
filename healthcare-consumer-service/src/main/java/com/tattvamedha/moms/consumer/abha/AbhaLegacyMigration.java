package com.tattvamedha.moms.consumer.abha;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Start-up step (Phase 22): moves ABHA values out of the deprecated plaintext patient columns into encrypted links.
 * Safe to run on every start: it only touches rows whose plaintext columns are still filled.
 */
@Component
public class AbhaLegacyMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AbhaLegacyMigration.class);
    private final AbhaLinkService links;

    public AbhaLegacyMigration(AbhaLinkService links) {
        this.links = links;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int moved = 0;
            int closed = 0;
            UUID after = null;
            while (true) {
                AbhaLinkService.LegacyBatch b = links.migrateLegacyBatch(after, 200);
                if (b.lastId() == null) {
                    break;
                }
                moved += b.moved();
                closed += b.closed();
                after = b.lastId();
            }
            if (moved + closed > 0) {
                log.info("Moved earlier ABHA entries into encrypted links pending={} closed={}", moved, closed);
            }
        } catch (RuntimeException e) {
            // Never block start-up; the next start retries. The message carries no identifier values.
            log.error("ABHA legacy migration did not complete: {}", e.getClass().getSimpleName());
        }
    }
}
