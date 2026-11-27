package com.tattvamedha.moms.auth.dto.request;

import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Paging, sorting and filtering for the administrator user list.
 *
 * @param status {@code ALL}, {@code ANY_ACTIVE} (everything except deleted/archived) or one {@link AccountStatus}
 */
public record UserListFilter(int page, int size, String sort, String search, String status) {

    /** Same ceiling as the platform services, so picker lists (which ask for up to 200 rows) are not refused. */
    public static final int MAX_SIZE = 200;
    private static final Set<String> SORTABLE = Set.of("displayName", "username", "accountStatus", "userType",
            "lastLoginAt", "registeredAt", "createdAt");

    public Pageable pageable() {
        if (page < 0) {
            throw new InvalidRequestException("Page number cannot be negative");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidRequestException("Page size must be between 1 and " + MAX_SIZE);
        }
        String requested = sort == null || sort.isBlank() ? "displayName,asc" : sort;
        String[] parts = requested.split(",");
        String property = parts[0].trim();
        if (!SORTABLE.contains(property)) {
            throw new InvalidRequestException("Sorting by '" + property + "' is not supported");
        }
        Sort.Direction direction = parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim())
                ? Sort.Direction.DESC : Sort.Direction.ASC;
        return PageRequest.of(page, size, Sort.by(direction, property).and(Sort.by(Sort.Direction.ASC, "id")));
    }

    /** Lower-cased {@code %term%}, or empty for no search. LIKE wildcards in the input are escaped. */
    public String pattern() {
        if (search == null || search.isBlank()) {
            return "";
        }
        String term = search.strip().toLowerCase(Locale.ROOT);
        if (term.length() > 100) {
            throw new InvalidRequestException("Search text is too long");
        }
        return "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    public List<AccountStatus> statuses() {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) {
            return List.of(AccountStatus.values());
        }
        if ("ANY_ACTIVE".equalsIgnoreCase(status)) {
            return Arrays.stream(AccountStatus.values()).filter(s -> s != AccountStatus.ARCHIVED).toList();
        }
        try {
            return List.of(AccountStatus.valueOf(status.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            throw new InvalidRequestException("Unknown account status filter");
        }
    }
}
