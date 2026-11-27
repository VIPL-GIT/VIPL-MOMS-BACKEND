package com.tattvamedha.moms.common.api;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Builds a bounded {@link Pageable} from request parameters, restricting sorting to an allow-list so clients cannot
 * sort on arbitrary (possibly sensitive or unindexed) columns.
 */
public final class PageRequests {

    public static final int MAX_PAGE_SIZE = 200;

    private PageRequests() {
    }

    public static Pageable of(int page, int size, String sort, Set<String> sortable, String defaultSort) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String requested = (sort == null || sort.isBlank()) ? defaultSort : sort;
        String[] parts = requested.split(",");
        String property = parts[0].trim();
        if (!sortable.contains(property)) {
            throw new BusinessRuleException("INVALID_SORT", "Sorting by '" + property + "' is not supported");
        }
        Sort.Direction direction = parts.length > 1 && "asc".equalsIgnoreCase(parts[1].trim())
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort order = Sort.by(direction, property);
        // Stable ordering: rows with equal sort values must not swap between pages.
        if (!"id".equals(property)) {
            order = order.and(Sort.by(Sort.Direction.ASC, "id"));
        }
        return PageRequest.of(safePage, safeSize, order);
    }

    /** Largest page any history/audit/inbox style list returns. */
    public static final int MAX_LIST_PAGE_SIZE = 100;

    /**
     * Pageable for lists with a fixed, server-chosen order (histories, audit trails, inboxes, ledgers).
     * Out-of-range input is clamped rather than rejected: page below 0 becomes 0, size is kept within 1..100.
     * An {@code id} tie-breaker is appended so rows with the same timestamp never swap between pages.
     */
    public static Pageable bounded(int page, int size, Sort order) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_LIST_PAGE_SIZE);
        Sort stable = order.getOrderFor("id") == null ? order.and(Sort.by(Sort.Direction.ASC, "id")) : order;
        return PageRequest.of(safePage, safeSize, stable);
    }

    /** Newest first by {@code createdAt}, the order used by every history and audit list. */
    public static Pageable newestFirst(int page, int size) {
        return bounded(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
