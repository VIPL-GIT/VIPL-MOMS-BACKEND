package com.tattvamedha.moms.common.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * Dates and clock times (appointment slots, schedules, shift times, dates of birth) are stored exactly as entered.
 *
 * <p>Every service's application.yml sets {@code hibernate.jdbc.time_zone: UTC}. All timestamp columns are
 * {@code TIMESTAMPTZ} (absolute instants), which that setting does not need, but Hibernate also applied it to plain
 * {@code TIME} values: on a server whose clock is in Indian time a 10:00 slot was written as 04:30 (and a 00:00
 * schedule start became 18:30 the day before). The application converted it back when reading, so booking screens
 * looked right, while patient histories, reports and every other SQL-built text showed the shifted time. The tests
 * always ran in UTC, which hid it. This customiser drops the setting for every service without editing their
 * configuration files.</p>
 */
@AutoConfiguration
@ConditionalOnClass(HibernatePropertiesCustomizer.class)
public class ClockTimeStorageAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ClockTimeStorageAutoConfiguration.class);
    static final String JDBC_TIME_ZONE = "hibernate.jdbc.time_zone";

    @Bean
    HibernatePropertiesCustomizer momsClockTimeStorage() {
        return properties -> {
            Object configured = properties.get(JDBC_TIME_ZONE);
            // Same zone as the JVM: Hibernate's conversion of plain times then cancels out, while TIMESTAMPTZ
            // instants are unaffected either way.
            String jvmZone = java.util.TimeZone.getDefault().getID();
            properties.put(JDBC_TIME_ZONE, jvmZone);
            if (configured != null && !jvmZone.equals(String.valueOf(configured))) {
                log.info("Storing dates and clock times as entered ({}={} replaced by the server zone {})",
                        JDBC_TIME_ZONE, configured, jvmZone);
            }
        };
    }
}
