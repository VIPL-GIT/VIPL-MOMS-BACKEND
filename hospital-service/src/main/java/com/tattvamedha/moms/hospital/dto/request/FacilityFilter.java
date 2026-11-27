package com.tattvamedha.moms.hospital.dto.request;

import com.tattvamedha.moms.hospital.exception.InvalidRequestException;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Paging, sorting and filtering for facility lists. Page size is limited to {@value #MAX_SIZE}; sorting is
 * restricted to an allow-list per list and always ends with an {@code id} tie-breaker so pages are stable.
 *
 * @param status {@code ACTIVE}, {@code INACTIVE} or blank for all
 */
public record FacilityFilter(int page, int size, String sort, String search, String status) {

    public static final int DEFAULT_SIZE = 20;
    /** Same ceiling as the platform services, so picker lists (which ask for up to 200 rows) are not refused. */
    public static final int MAX_SIZE = 200;

    public Pageable pageable(Set<String> sortable, String defaultSort) {
        if (page < 0) {
            throw new InvalidRequestException("Page number cannot be negative");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidRequestException("Page size must be between 1 and " + MAX_SIZE);
        }
        String requested = sort == null || sort.isBlank() ? defaultSort : sort;
        String[] parts = requested.split(",");
        String property = parts[0].trim();
        if (!sortable.contains(property)) {
            throw new InvalidRequestException("Sorting by '" + property + "' is not supported");
        }
        Sort.Direction direction = parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim())
                ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort order = Sort.by(direction, property).and(Sort.by(Sort.Direction.ASC, "id"));
        return PageRequest.of(page, size, order);
    }

    /** Lower-cased {@code %term%} pattern for the repository, or empty for "no search". */
    public String pattern() {
        if (search == null || search.isBlank()) {
            return "";
        }
        String term = search.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        if (term.length() > 100) {
            throw new InvalidRequestException("Search text is too long");
        }
        return "%" + term + "%";
    }

    /** null = all, TRUE = active only, FALSE = inactive only. */
    public Boolean active() {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) {
            return null;
        }
        if ("ACTIVE".equalsIgnoreCase(status)) {
            return Boolean.TRUE;
        }
        if ("INACTIVE".equalsIgnoreCase(status)) {
            return Boolean.FALSE;
        }
        throw new InvalidRequestException("Status filter must be ACTIVE, INACTIVE or ALL");
    }
}
