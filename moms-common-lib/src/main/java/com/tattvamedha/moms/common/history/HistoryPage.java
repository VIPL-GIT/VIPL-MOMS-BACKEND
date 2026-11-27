package com.tattvamedha.moms.common.history;

import java.util.List;

/**
 * A page of timeline events, newest first. {@code nextCursor} is null on the last page. {@code unavailable} names
 * sources that could not be read for this page (the page is then incomplete and says so).
 */
public record HistoryPage(List<HistoryEvent> events, String nextCursor, List<String> unavailable) {

    public HistoryPage {
        events = events == null ? List.of() : List.copyOf(events);
        unavailable = unavailable == null ? List.of() : List.copyOf(unavailable);
    }
}
