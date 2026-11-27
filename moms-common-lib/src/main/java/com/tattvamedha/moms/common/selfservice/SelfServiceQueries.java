package com.tattvamedha.moms.common.selfservice;

import com.tattvamedha.moms.common.api.PageResponse;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Read-only, paged queries for MOMS Patient app endpoints. Every query is restricted to the (organisation, patient)
 * pairs the app account is linked to, selects only the columns the endpoint names (no internal notes), and returns
 * camelCase keys. Paging fetches size + 1 rows and counts at most {@link PageResponse#COUNT_CAP} + 1.
 */
public final class SelfServiceQueries {

    private SelfServiceQueries() {
    }

    public static PageResponse<Map<String, Object>> page(JdbcTemplate jdbc, String columns, String table, String extraWhere,
                                                         List<PatientSelfAccess.Link> links, String orderBy, int page, int size,
                                                         Object... extraParams) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        if (links.isEmpty()) {
            return PageResponse.capped(List.of(), safePage, safeSize, 0);
        }
        List<Object> params = new ArrayList<>();
        StringBuilder in = new StringBuilder("(tenant_id, patient_id) IN (");
        for (int i = 0; i < links.size(); i++) {
            in.append(i == 0 ? "(?, ?)" : ", (?, ?)");
            params.add(links.get(i).tenantId());
            params.add(links.get(i).patientId());
        }
        in.append(')');
        String where = " FROM " + table + " WHERE " + in + (extraWhere == null || extraWhere.isBlank() ? "" : " AND " + extraWhere);
        params.addAll(List.of(extraParams));
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(safeSize + 1);
        pageParams.add((long) safePage * safeSize);
        List<Map<String, Object>> rows = jdbc.query("SELECT " + columns + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                (rs, n) -> {
                    ResultSetMetaData md = rs.getMetaData();
                    Map<String, Object> m = new LinkedHashMap<>();
                    for (int c = 1; c <= md.getColumnCount(); c++) {
                        Object v = rs.getObject(c);
                        if (v instanceof java.sql.Timestamp t) v = t.toInstant();
                        else if (v instanceof java.sql.Date d) v = d.toLocalDate();
                        else if (v instanceof java.sql.Time t) v = t.toLocalTime();
                        m.put(camel(md.getColumnLabel(c)), v);
                    }
                    return m;
                }, pageParams.toArray());
        boolean hasNext = rows.size() > safeSize;
        List<Map<String, Object>> content = hasNext ? rows.subList(0, safeSize) : rows;
        long before = (long) safePage * safeSize;
        long total;
        if (!hasNext && !(content.isEmpty() && safePage > 0)) {
            total = before + content.size();
        } else {
            List<Object> countParams = new ArrayList<>(params);
            countParams.add(PageResponse.COUNT_CAP + 1);
            Long n = jdbc.queryForObject("SELECT count(*) FROM (SELECT 1" + where + " LIMIT ?) c", Long.class, countParams.toArray());
            total = n == null ? 0 : n;
        }
        return PageResponse.capped(new ArrayList<>(content), safePage, safeSize, total);
    }

    static String camel(String column) {
        StringBuilder b = new StringBuilder();
        boolean up = false;
        for (char ch : column.toLowerCase().toCharArray()) {
            if (ch == '_') {
                up = true;
            } else {
                b.append(up ? Character.toUpperCase(ch) : ch);
                up = false;
            }
        }
        return b.toString();
    }
}
