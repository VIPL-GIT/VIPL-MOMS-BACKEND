package com.tattvamedha.moms.common.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Cursor encoding, category parsing and the newest-first merge of several sources' pages. */
class HistoryPagingTest {

    static HistoryEvent e(String service, String key, Instant at) {
        return new HistoryEvent(service + ":" + key, key, "T", "CONSULTATION", UUID.randomUUID(), null, UUID.randomUUID(), null,
                null, null, null, null, at, at, "S", service, "X", UUID.randomUUID(), "s", true);
    }

    @Test
    void cursorRoundTripsWithMicrosecondsAndRejectsForgeries() {
        Instant at = Instant.parse("2026-11-13T05:00:00.123456Z");
        HistoryCursor c = new HistoryCursor(at, "treatment-service", "ENCOUNTER:abc");
        HistoryCursor back = HistoryCursor.decode(c.encode());
        assertThat(back).isEqualTo(c);
        assertThat(HistoryCursor.decode(null)).isNull();
        assertThat(HistoryCursor.decode(" ")).isNull();
        assertThatThrownBy(() -> HistoryCursor.decode("not-a-cursor!")).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> HistoryCursor.decode(java.util.Base64.getUrlEncoder().encodeToString("x|y".getBytes())))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void categoriesIgnoreUnknownValues() {
        assertThat(HistorySources.categories("prescription, BILLING ,bogus")).containsExactlyInAnyOrder("PRESCRIPTION", "BILLING");
        assertThat(HistorySources.categories(null)).isEmpty();
    }

    @Test
    void mergeIsNewestFirstDeterministicAndDeduplicated() {
        Instant t = Instant.parse("2026-11-13T05:00:00Z");
        HistoryPage a = new HistoryPage(List.of(e("b-service", "2", t), e("b-service", "1", t.minusSeconds(60))), "next", List.of());
        HistoryPage b = new HistoryPage(List.of(e("a-service", "9", t), e("a-service", "8", t.minusSeconds(30))), null, List.of());
        HistoryPage dup = new HistoryPage(List.of(e("a-service", "9", t)), null, List.of());
        HistoryPage merged = HistoryQueryRunner.merge(List.of(a, b, dup), 3, List.of("Billing"));
        assertThat(merged.events()).extracting(HistoryEvent::eventId)
                .containsExactly("b-service:2", "a-service:9", "a-service:8"); // same instant: higher source first
        assertThat(merged.nextCursor()).isNotNull();
        assertThat(merged.unavailable()).containsExactly("Billing");
        HistoryCursor c = HistoryCursor.decode(merged.nextCursor());
        assertThat(c.sourceService()).isEqualTo("a-service");
        assertThat(c.eventKey()).isEqualTo("8");
    }

    @Test
    void walkingMergedPagesNeverRepeatsOrSkips() {
        // Two sources with interleaved times; page through with the runner's merge and a simulated per-source query.
        Instant t = Instant.parse("2026-11-13T05:00:00Z");
        List<HistoryEvent> s1 = new ArrayList<>();
        List<HistoryEvent> s2 = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            s1.add(e("x-service", String.format("%03d", i), t.minusSeconds(i * 7L)));
            s2.add(e("y-service", String.format("%03d", i), t.minusSeconds(i * 5L)));
        }
        s1.sort(HistoryCursor::compareNewestFirst);
        s2.sort(HistoryCursor::compareNewestFirst);
        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            HistoryCursor c = HistoryCursor.decode(cursor);
            List<HistoryPage> pages = List.of(after(s1, c, 4), after(s2, c, 4));
            HistoryPage p = HistoryQueryRunner.merge(pages, 4, List.of());
            p.events().forEach(ev -> seen.add(ev.eventId()));
            cursor = p.nextCursor();
        } while (cursor != null);
        assertThat(seen).hasSize(50).doesNotHaveDuplicates();
    }

    private static HistoryPage after(List<HistoryEvent> all, HistoryCursor c, int limit) {
        List<HistoryEvent> out = all.stream().filter(ev -> c == null
                || HistoryCursor.compareNewestFirst(ev, new HistoryEvent(null, c.eventKey(), null, null, null, null, null, null, null,
                        null, null, null, c.occurredAt(), null, null, c.sourceService(), null, null, null, false)) > 0)
                .limit(limit + 1L).toList();
        boolean more = out.size() > limit;
        return new HistoryPage(more ? out.subList(0, limit) : out, more ? "more" : null, List.of());
    }
}
