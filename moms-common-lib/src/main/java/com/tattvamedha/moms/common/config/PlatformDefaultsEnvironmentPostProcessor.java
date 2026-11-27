package com.tattvamedha.moms.common.config;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Lowest-priority defaults for every MOMS service. Anything set in application.yml, the environment or the
 * command line wins.
 *
 * <p>{@code spring.transaction.default-timeout=50s}: a transaction that validated a referenced record (for example
 * "department is ACTIVE") must commit or roll back within 50 seconds. Permanent deletion waits a quiet period of
 * 60 seconds after deactivation, so every write that saw the record as active is either visible to the deletion's
 * reference check or has been rolled back. Keep the quiet period longer than this timeout.
 */
public class PlatformDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor {

    public static final String SOURCE = "momsPlatformDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.getPropertySources().contains(SOURCE)) {
            return;
        }
        environment.getPropertySources().addLast(new MapPropertySource(SOURCE, Map.of(
                "spring.transaction.default-timeout", "50s",
                // Pool sizes stay in each service's application.yml. Leak detection logs any connection held
                // longer than the transaction timeout (a missing close or a runaway loop).
                "spring.datasource.hikari.leak-detection-threshold", "55000",
                // No connection-level statement_timeout: it would also cut Flyway index builds on large tables
                // (measured: a 5-lakh-row trigram index). Queries inside a transaction are already bounded by the
                // transaction timeout, which Spring applies as the JDBC/JPA query timeout.
                // Flyway's default transactional advisory lock keeps a transaction open on a second connection;
                // CREATE INDEX CONCURRENTLY waits for every older transaction and the upgrade hangs (measured on
                // the patient search indexes). A session-level lock avoids that.
                "spring.flyway.postgresql.transactional-lock", "false",
                "spring.jpa.properties.hibernate.jdbc.batch_size", "50",
                "spring.jpa.properties.hibernate.order_inserts", "true",
                "spring.jpa.properties.hibernate.order_updates", "true")));
    }
}
