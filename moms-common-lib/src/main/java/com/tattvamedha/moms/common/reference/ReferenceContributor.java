package com.tattvamedha.moms.common.reference;

import java.util.List;
import java.util.Map;

/**
 * Declares which of this service's tables hold IDs owned by another service, so that service can ask
 * "is this record still used?" before deleting it permanently.
 *
 * <p>Each entry maps a reference type (e.g. {@code "medicine"}) to SQL statements of the form
 * {@code select count(*) from <table> where <column> = ?}. Only fixed, developer-written SQL is allowed; the
 * single parameter is the referenced ID.</p>
 */
@FunctionalInterface
public interface ReferenceContributor {

    Map<String, List<String>> references();

    /** Convenience for the common case: one column checked in several tables. */
    static String count(String table, String column) {
        if (!table.matches("[a-z_]+") || !column.matches("[a-z_]+")) {
            throw new IllegalArgumentException("Invalid table/column name");
        }
        return "select count(*) from " + table + " where " + column + " = ?";
    }
}
