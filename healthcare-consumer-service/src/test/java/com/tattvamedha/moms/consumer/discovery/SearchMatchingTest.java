package com.tattvamedha.moms.consumer.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SearchMatchingTest {

    @Test
    void directPartialAliasAndTypoMatches() {
        assertThat(PublicDiscoveryService.has("cardiology interventional cardiology", "cardio")).isTrue();
        assertThat(PublicDiscoveryService.has("cardiology", "heart")).isTrue();          // alias
        assertThat(PublicDiscoveryService.has("orthopaedics", "bone")).isTrue();
        assertThat(PublicDiscoveryService.has("cardiology", "cardiolgy")).isTrue();      // one letter missing
        assertThat(PublicDiscoveryService.has("kukatpally hyderabad", "kukatpaly")).isTrue();
        assertThat(PublicDiscoveryService.has("hyderabad", "hydrabad")).isTrue();
        assertThat(PublicDiscoveryService.has("neurology", "cardiology")).isFalse();
        assertThat(PublicDiscoveryService.has("general medicine", "gen")).isTrue();
        assertThat(PublicDiscoveryService.has("500001 hyderabad", "500002")).isFalse(); // PIN codes are exact
        assertThat(PublicDiscoveryService.has("ent clinic", "dent")).isFalse();
    }

    @Test
    void tokensDropFillerWordsAndAllMustMatch() {
        List<String> t = PublicDiscoveryService.tokens("Cardiology hospitals in Hyderabad");
        assertThat(t).containsExactly("cardiology", "hospitals", "hyderabad");
        assertThat(PublicDiscoveryService.matchesAll(List.of("cardiology", "hyderabad"), "Cardiology Hyderabad")).isTrue();
        assertThat(PublicDiscoveryService.matchesAll(List.of("cardiology", "vijayawada"), "Cardiology Hyderabad")).isFalse();
    }

    @Test
    void distanceStopsEarly() {
        assertThat(PublicDiscoveryService.distance("kitten", "sitting", 3)).isEqualTo(3);
        assertThat(PublicDiscoveryService.distance("abc", "abcdefgh", 2)).isEqualTo(3);
    }
}
