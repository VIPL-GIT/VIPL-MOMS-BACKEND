package com.tattvamedha.moms.consumer.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import com.tattvamedha.moms.common.api.PageResponse;
import org.springframework.stereotype.Repository;

/**
 * Patient search at hospital scope, written in SQL so PostgreSQL can use the trigram indexes (V7).
 *
 * <p>Every word of the search must match one of: first name, last name, mobile, UHID; a single-word
 * search also matches the MRN. The two sides are a UNION of index-backed lookups rather than one OR across two
 * tables, which the planner can only answer with a full scan. Returns one page of registration IDs (in order)
 * and the total; the caller loads the rows with their patient in one query.
 */
@Repository
public class PatientSearchQuery {

    /** {@code capped}: total was counted only up to {@link PageResponse#COUNT_CAP} + 1. */
    public record PageOfIds(List<UUID> ids, long total, boolean capped) {
        public PageOfIds(List<UUID> ids, long total) {
            this(ids, total, false);
        }
    }

    private final NamedParameterJdbcTemplate jdbc;

    public PatientSearchQuery(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public PageOfIds search(UUID tenantId, UUID hospitalId, String q, String status, String sortProperty,
                            boolean ascending, int page, int size) {
        List<String> terms = terms(q);
        if (terms.stream().noneMatch(w -> w.chars().anyMatch(Character::isDigit))) {
            return searchByName(tenantId, hospitalId, terms, status, sortProperty, ascending, page, size);
        }
        var p = new MapSqlParameterSource().addValue("t", tenantId).addValue("h", hospitalId)
                .addValue("limit", size).addValue("offset", (long) page * size);
        String statusFilter = "";
        if (status != null) {
            p.addValue("status", status);
            statusFilter = " AND p.status = :status";
        }
        // Start from the matching patients (trigram bitmap scans), join their registration at this hospital,
        // and carry the sort columns so the page is cut without joining back.
        StringBuilder hits = new StringBuilder("SELECT r.id, r.registered_at, r.mrn, lower(p.first_name) AS first_name, p.uhid"
                + " FROM patients p JOIN patient_registrations r ON r.patient_id = p.id AND r.tenant_id = :t AND r.hospital_id = :h"
                + " WHERE p.tenant_id = :t").append(statusFilter);
        for (int i = 0; i < terms.size(); i++) {
            String k = "q" + i;
            p.addValue(k, "%" + escape(terms.get(i)) + "%");
            hits.append(" AND (lower(p.first_name) LIKE :").append(k)
                    .append(" OR lower(p.last_name) LIKE :").append(k)
                    .append(" OR p.mobile LIKE :").append(k)
                    .append(" OR lower(p.uhid) LIKE :").append(k).append(')');
        }
        if (terms.size() == 1) {
            hits.append(" UNION SELECT r.id, r.registered_at, r.mrn, lower(p.first_name), p.uhid FROM patient_registrations r"
                    + " JOIN patients p ON p.id = r.patient_id WHERE r.tenant_id = :t AND r.hospital_id = :h AND lower(r.mrn) LIKE :q0")
                    .append(statusFilter);
        }
        String sql = "WITH hits AS (" + hits + ") SELECT id, count(*) OVER () AS total FROM hits ORDER BY "
                + order(sortProperty, ascending, "") + " LIMIT :limit OFFSET :offset";
        List<UUID> ids = new ArrayList<>();
        long[] total = {0};
        jdbc.query(sql, p, rs -> {
            ids.add(rs.getObject(1, UUID.class));
            total[0] = rs.getLong(2);
        });
        if (ids.isEmpty() && page > 0) {
            Long n = jdbc.queryForObject("WITH hits AS (" + hits + ") SELECT count(*) FROM hits", p, Long.class);
            total[0] = n == null ? 0 : n;
        }
        return new PageOfIds(ids, total[0]);
    }

    /**
     * One field only (search modes on the Patients page): UHID, MRN or mobile, partial match within this hospital.
     * Names use {@link #search}; ABHA is exact and handled by {@link #registrationsOf}.
     */
    public PageOfIds searchField(UUID tenantId, UUID hospitalId, String field, String q, String status, String sortProperty,
                                 boolean ascending, int page, int size) {
        String term = q.trim().toLowerCase(Locale.ROOT);
        if ("MOBILE".equals(field)) {
            List<String> t = terms(q);
            term = t.isEmpty() ? term : t.get(0);
        }
        var p = new MapSqlParameterSource().addValue("t", tenantId).addValue("h", hospitalId)
                .addValue("limit", size).addValue("offset", (long) page * size)
                .addValue("q", "%" + escape(term.length() > 40 ? term.substring(0, 40) : term) + "%");
        String where = switch (field) {
            case "UHID" -> " AND lower(p.uhid) LIKE :q";
            case "MRN" -> " AND lower(r.mrn) LIKE :q";
            case "MOBILE" -> " AND (p.mobile LIKE :q OR p.alternate_mobile LIKE :q)";
            default -> throw new IllegalArgumentException(field);
        };
        if (status != null) {
            p.addValue("status", status);
            where += " AND p.status = :status";
        }
        String hits = "SELECT r.id, r.registered_at, r.mrn, lower(p.first_name) AS first_name, p.uhid FROM patient_registrations r"
                + " JOIN patients p ON p.id = r.patient_id AND p.tenant_id = :t WHERE r.tenant_id = :t AND r.hospital_id = :h" + where;
        List<UUID> ids = new ArrayList<>();
        long[] total = {0};
        jdbc.query("WITH hits AS (" + hits + ") SELECT id, count(*) OVER () AS total FROM hits ORDER BY "
                + order(sortProperty, ascending, "") + " LIMIT :limit OFFSET :offset", p, rs -> {
            ids.add(rs.getObject(1, UUID.class));
            total[0] = rs.getLong(2);
        });
        if (ids.isEmpty() && page > 0) {
            Long n = jdbc.queryForObject("WITH hits AS (" + hits + ") SELECT count(*) FROM hits", p, Long.class);
            total[0] = n == null ? 0 : n;
        }
        return new PageOfIds(ids, total[0]);
    }

    /** This hospital's registrations of the given patients (exact ABHA search), newest first. */
    public PageOfIds registrationsOf(UUID tenantId, UUID hospitalId, List<UUID> patientIds, String status, int page, int size) {
        if (patientIds.isEmpty()) {
            return new PageOfIds(List.of(), 0);
        }
        var p = new MapSqlParameterSource().addValue("t", tenantId).addValue("h", hospitalId).addValue("ids", patientIds)
                .addValue("limit", size).addValue("offset", (long) page * size);
        String where = " FROM patient_registrations r JOIN patients p ON p.id = r.patient_id"
                + " WHERE r.tenant_id = :t AND r.hospital_id = :h AND r.patient_id IN (:ids)";
        if (status != null) {
            p.addValue("status", status);
            where += " AND p.status = :status";
        }
        List<UUID> ids = jdbc.queryForList("SELECT r.id" + where + " ORDER BY r.registered_at DESC, r.id LIMIT :limit OFFSET :offset", p, UUID.class);
        Long n = jdbc.queryForObject("SELECT count(*)" + where, p, Long.class);
        return new PageOfIds(ids, n == null ? 0 : n);
    }

    /**
     * Letters only (names): matched on the registration's search text through the hospital + trigram index, the
     * page cut newest first, and the total counted only up to {@link PageResponse#COUNT_CAP} + 1.
     */
    private PageOfIds searchByName(UUID tenantId, UUID hospitalId, List<String> terms, String status, String sortProperty,
                                   boolean ascending, int page, int size) {
        var p = new MapSqlParameterSource().addValue("t", tenantId).addValue("h", hospitalId)
                .addValue("limit", size).addValue("offset", (long) page * size)
                .addValue("cap", com.tattvamedha.moms.common.api.PageResponse.COUNT_CAP + 1);
        // The registration's own search_text (first name, last name, UHID; maintained by database triggers, V9) is
        // matched through the (hospital_id, trigram) index (V10), so only this hospital's matching registrations are
        // read. The patient is joined only for a status filter or a name/UHID sort.
        boolean needsPatient = status != null || "patient.firstName".equals(sortProperty) || "patient.uhid".equals(sortProperty);
        StringBuilder from = new StringBuilder(" FROM patient_registrations r"
                + (needsPatient ? " JOIN patients p ON p.id = r.patient_id AND p.tenant_id = :t" : "")
                + " WHERE r.tenant_id = :t AND r.hospital_id = :h");
        if (status != null) {
            p.addValue("status", status);
            from.append(" AND p.status = :status");
        }
        for (int i = 0; i < terms.size(); i++) {
            String k = "q" + i;
            p.addValue(k, "%" + escape(terms.get(i)) + "%");
            from.append(" AND r.search_text LIKE :").append(k);
        }
        List<UUID> ids = jdbc.queryForList("SELECT r.id" + from + " ORDER BY " + order(sortProperty, ascending, "r.")
                + " LIMIT :limit OFFSET :offset", p, UUID.class);
        Long counted = jdbc.queryForObject("SELECT count(*) FROM (SELECT 1" + from + " LIMIT :cap) c", p, Long.class);
        return new PageOfIds(ids, counted == null ? 0 : counted, true);
    }

    /**
     * The hospital's patient list without a search term: one index walk for the page
     * ({@code idx_patient_registrations_recent}) and a count that stops at {@link PageResponse#COUNT_CAP} + 1.
     */
    public PageOfIds list(UUID tenantId, UUID hospitalId, String status, String sortProperty, boolean ascending,
                          int page, int size) {
        var p = new MapSqlParameterSource().addValue("t", tenantId).addValue("h", hospitalId)
                .addValue("limit", size).addValue("offset", (long) page * size)
                .addValue("cap", com.tattvamedha.moms.common.api.PageResponse.COUNT_CAP + 1);
        boolean needsPatient = status != null || "patient.firstName".equals(sortProperty) || "patient.uhid".equals(sortProperty);
        String from = " FROM patient_registrations r" + (needsPatient ? " JOIN patients p ON p.id = r.patient_id" : "")
                + " WHERE r.tenant_id = :t AND r.hospital_id = :h";
        if (status != null) {
            p.addValue("status", status);
            from += " AND p.status = :status";
        }
        List<UUID> ids = jdbc.queryForList("SELECT r.id" + from + " ORDER BY " + order(sortProperty, ascending, "r.")
                + " LIMIT :limit OFFSET :offset", p, UUID.class);
        Long counted = jdbc.queryForObject("SELECT count(*) FROM (SELECT 1" + from + " LIMIT :cap) c", p, Long.class);
        return new PageOfIds(ids, counted == null ? 0 : counted, true);
    }

    private static String order(String property, boolean ascending, String alias) {
        String column = switch (property == null ? "" : property) {
            case "mrn" -> alias + "mrn";
            case "patient.firstName" -> alias.isEmpty() ? "first_name" : "lower(p.first_name)";
            case "patient.uhid" -> alias.isEmpty() ? "uhid" : "p.uhid";
            default -> alias + "registered_at";
        };
        return column + (ascending ? " ASC" : " DESC") + ", " + alias + "id";
    }

    /**
     * Lower-cased words, at most 5, each at most 40 characters (keeps the query bounded). A search that looks like a
     * phone number ("+91 98450-12345", "098450 12345") becomes one term of its digits, without the country code or
     * trunk zero, because mobiles are stored as 10 digits.
     */
    static List<String> terms(String q) {
        List<String> out = new ArrayList<>();
        if (q == null) {
            return out;
        }
        String trimmed = q.trim();
        // Dashes alone are left as typed so a partial UHID or MRN ("2026-000005") still matches.
        if (trimmed.matches("[+0-9 ()\\-.]+") && (trimmed.matches(".*[+ ().].*") || trimmed.matches("[0-9]{11,12}"))) {
            String digits = trimmed.replaceAll("[^0-9]", "");
            if (digits.length() == 12 && digits.startsWith("91")) {
                digits = digits.substring(2);
            } else if (digits.length() == 11 && digits.startsWith("0")) {
                digits = digits.substring(1);
            }
            if (digits.length() >= 4) {
                out.add(digits.length() > 40 ? digits.substring(0, 40) : digits);
                return out;
            }
        }
        for (String w : q.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!w.isBlank() && out.size() < 5) {
                out.add(w.length() > 40 ? w.substring(0, 40) : w);
            }
        }
        return out;
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
