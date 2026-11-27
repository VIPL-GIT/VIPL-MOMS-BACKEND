package com.tattvamedha.moms.common.numbering;

import java.time.Year;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Generates human-readable business numbers (PAT-2026-000001, INV-2026-000042, ...) per hospital, per prefix,
 * per year using an atomic PostgreSQL upsert. Safe under concurrency and across service replicas.
 *
 * <p>Requires the {@code document_sequences} table (created by each service's platform migration).
 */
public class DocumentNumberService {

    private final JdbcTemplate jdbc;

    public DocumentNumberService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String next(UUID tenantId, UUID hospitalId, String prefix) {
        int year = Year.now(ZoneOffset.UTC).getValue();
        Long value = jdbc.queryForObject("""
                INSERT INTO document_sequences (tenant_id, hospital_id, prefix, period_year, last_value)
                VALUES (?, ?, ?, ?, 1)
                ON CONFLICT (tenant_id, hospital_id, prefix, period_year)
                DO UPDATE SET last_value = document_sequences.last_value + 1
                RETURNING last_value
                """, Long.class, tenantId, hospitalId, prefix, year);
        return "%s-%d-%06d".formatted(prefix, year, value);
    }
}
