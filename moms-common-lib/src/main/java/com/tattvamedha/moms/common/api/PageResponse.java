package com.tattvamedha.moms.common.api;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Stable pagination payload, independent of Spring Data's serialized Page format. */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        boolean totalCapped) {

    /**
     * Largest total counted exactly. Very large lists (lakhs of patients, millions of transactions) report
     * "10,000+" ({@code totalCapped = true}) instead of counting every row on every page request.
     */
    public static final long COUNT_CAP = 10_000;

    public PageResponse(List<T> content, int page, int size, long totalElements, int totalPages, boolean first, boolean last) {
        this(content, page, size, totalElements, totalPages, first, last, false);
    }

    /** A page whose total was counted only up to {@link #COUNT_CAP}; {@code countedUpTo} is min(real, cap + 1). */
    public static <T> PageResponse<T> capped(List<T> content, int page, int size, long countedUpTo) {
        boolean capped = countedUpTo > COUNT_CAP;
        long total = capped ? COUNT_CAP : countedUpTo;
        int pages = size == 0 ? 0 : (int) ((total + size - 1) / size);
        boolean last = !capped && (page + 1) >= pages;
        return new PageResponse<>(content, page, size, total, pages, page == 0, last, capped);
    }

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast());
    }

    /** True when a later page exists. */
    @com.fasterxml.jackson.annotation.JsonProperty("hasNext")
    public boolean hasNext() {
        return !last;
    }

    /** True when an earlier page exists. */
    @com.fasterxml.jackson.annotation.JsonProperty("hasPrevious")
    public boolean hasPrevious() {
        return !first;
    }
}
