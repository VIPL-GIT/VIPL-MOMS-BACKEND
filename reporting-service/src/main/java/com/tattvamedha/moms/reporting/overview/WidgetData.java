package com.tattvamedha.moms.reporting.overview;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Builders for widget {@code data} (see {@link DashboardModels.Widget}). */
final class WidgetData {

    private WidgetData() {
    }

    static Map<String, Object> kpi(Object value, String unit, String note) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("value", value);
        if (unit != null) {
            m.put("unit", unit);
        }
        if (note != null) {
            m.put("note", note);
        }
        return m;
    }

    static Map<String, Object> toned(Map<String, Object> data, String tone) {
        if (tone != null) {
            data.put("tone", tone);
        }
        return data;
    }

    static Map<String, Object> item(String key, String label, Object value, String unit, String tone) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("label", label);
        m.put("value", value);
        if (unit != null) {
            m.put("unit", unit);
        }
        if (tone != null) {
            m.put("tone", tone);
        }
        return m;
    }

    static Map<String, Object> items(List<Map<String, Object>> items) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("items", items);
        return m;
    }

    static Map<String, Object> row(String id, String primary, String secondary, String meta, String status, String tone, String time) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("primary", primary == null ? "—" : primary);
        if (secondary != null) {
            m.put("secondary", secondary);
        }
        if (meta != null && !meta.isBlank()) {
            m.put("meta", meta);
        }
        if (status != null) {
            m.put("status", status);
        }
        if (tone != null) {
            m.put("tone", tone);
        }
        if (time != null) {
            m.put("time", time);
        }
        return m;
    }

    static Map<String, Object> worklist(long total, List<Map<String, Object>> rows) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", total);
        m.put("rows", rows);
        return m;
    }

    static Map<String, Object> column(String key, String label, String unit) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("label", label);
        if (unit != null) {
            m.put("unit", unit);
        }
        return m;
    }

    static Map<String, Object> tableRow(String id, Map<String, Object> cells) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("cells", cells);
        return m;
    }

    static Map<String, Object> table(List<Map<String, Object>> columns, List<Map<String, Object>> rows, boolean truncated) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("columns", columns);
        m.put("rows", rows);
        if (truncated) {
            m.put("truncated", true);
        }
        return m;
    }

    static Map<String, Object> alert(String level, String text, String actionKey) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("level", level);
        m.put("text", text);
        if (actionKey != null) {
            m.put("actionKey", actionKey);
        }
        return m;
    }

    static Map<String, Object> alerts(List<Map<String, Object>> items) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("items", items);
        return m;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    static String str(Object o) {
        return o == null ? null : o.toString();
    }

    static long num(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        if (o == null) {
            return 0;
        }
        try {
            return new BigDecimal(o.toString()).longValue();
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static BigDecimal dec(Object o) {
        if (o instanceof BigDecimal b) {
            return b;
        }
        if (o == null) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(o.toString());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** "CHECKED_IN" -> "Checked in". */
    static String label(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String s = code.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String joined(String sep, String... parts) {
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                out.add(p);
            }
        }
        return out.isEmpty() ? null : String.join(sep, out);
    }

    static boolean same(Object a, Object b) {
        return Objects.equals(a, b);
    }
}
