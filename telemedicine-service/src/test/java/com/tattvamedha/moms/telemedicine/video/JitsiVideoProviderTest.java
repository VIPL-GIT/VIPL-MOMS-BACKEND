package com.tattvamedha.moms.telemedicine.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tattvamedha.moms.telemedicine.config.TelemedicineProperties;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class JitsiVideoProviderTest {

    private static final String SECRET = "jitsi-test-secret-that-is-at-least-32-bytes-long";

    private static TelemedicineProperties props(String secret) {
        return new TelemedicineProperties(null, new TelemedicineProperties.Jitsi("https://meet.example.gov.in/", "moms", secret, 60), null, null);
    }

    @Test
    void tokenIsLimitedToOneRoomAndCarriesTheParticipant() {
        Clock clock = Clock.fixed(Instant.now(), ZoneOffset.UTC);
        var provider = new JitsiVideoProvider(props(SECRET), new MockEnvironment().withProperty("MOMS_ENVIRONMENT", "production"), clock);
        String room = provider.newRoomName();
        UUID user = UUID.randomUUID();

        JoinTicket ticket = provider.join(room, new VideoParticipant(user, "Dr. Asha Rao", null, true), false);

        assertThat(ticket.url()).startsWith("https://meet.example.gov.in/" + room + "?jwt=");
        assertThat(ticket.domain()).isEqualTo("meet.example.gov.in");
        assertThat(ticket.moderator()).isTrue();
        Jwt jwt = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .build().decode(ticket.token());
        assertThat(jwt.getClaimAsString("room")).isEqualTo(room);
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("moms");
        assertThat(jwt.getAudience()).containsExactly("jitsi");
        assertThat(jwt.getSubject()).isEqualTo("meet.example.gov.in");
        @SuppressWarnings("unchecked")
        Map<String, Object> u = (Map<String, Object>) ((Map<String, Object>) jwt.getClaims().get("context")).get("user");
        assertThat(u).containsEntry("name", "Dr. Asha Rao").containsEntry("id", user.toString()).containsEntry("moderator", true);
        assertThat(ticket.expiresAt()).isEqualTo(clock.instant().plusSeconds(3600));
    }

    @Test
    void roomNamesAreRandomAndRevealNothing() {
        var provider = new JitsiVideoProvider(props(SECRET), new MockEnvironment(), Clock.systemUTC());
        String a = provider.newRoomName();
        assertThat(a).matches("moms[0-9a-f]{32}");
        assertThat(provider.newRoomName()).isNotEqualTo(a);
    }

    @Test
    void audioOnlyAndDisplayNameGoInTheFragment() {
        var provider = new JitsiVideoProvider(props(SECRET), new MockEnvironment(), Clock.systemUTC());
        JoinTicket t = provider.join("room1", new VideoParticipant(null, "Ravi Kumar", null, false), true);
        String fragment = t.url().substring(t.url().indexOf('#'));
        assertThat(fragment).contains("config.startAudioOnly=true").contains("userInfo.displayName=%22Ravi%20Kumar%22");
        assertThat(t.url().substring(0, t.url().indexOf('#'))).doesNotContain("Ravi");
    }

    @Test
    void openRoomsAreRefusedOutsideDevelopment() {
        assertThatThrownBy(() -> new JitsiVideoProvider(props(""), new MockEnvironment().withProperty("MOMS_ENVIRONMENT", "production"), Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("MOMS_TELE_JITSI_APP_SECRET");
        var dev = new JitsiVideoProvider(props(""), new MockEnvironment().withProperty("MOMS_ENVIRONMENT", "local"), Clock.systemUTC());
        JoinTicket t = dev.join("room1", new VideoParticipant(null, "X", null, false), false);
        assertThat(t.token()).isNull();
        assertThat(t.url()).startsWith("https://meet.example.gov.in/room1#");
    }

    @Test
    void shortSecretIsRefused() {
        assertThatThrownBy(() -> new JitsiVideoProvider(props("short"), new MockEnvironment(), Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class);
    }
}
