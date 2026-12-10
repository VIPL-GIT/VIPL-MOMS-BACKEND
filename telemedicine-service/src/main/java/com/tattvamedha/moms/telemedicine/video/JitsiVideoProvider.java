package com.tattvamedha.moms.telemedicine.video;

import com.tattvamedha.moms.telemedicine.config.TelemedicineProperties;
import com.tattvamedha.moms.telemedicine.entity.enums.VideoProviderType;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * Self-hosted Jitsi Meet (https://jitsi.github.io/handbook/). With an app secret configured the server must run
 * prosody token authentication ({@code ENABLE_AUTH=1, AUTH_TYPE=jwt, JWT_APP_ID, JWT_APP_SECRET} in
 * docker-jitsi-meet) and every join carries a short-lived HS256 token limited to one room. Without a secret (local
 * development only) rooms are open to anyone who knows the room name; start-up is refused outside local/dev/test.
 */
public class JitsiVideoProvider implements VideoProvider {

    private static final Logger log = LoggerFactory.getLogger(JitsiVideoProvider.class);
    private static final Set<String> NON_PRODUCTION = Set.of("local", "dev", "development", "test");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TelemedicineProperties.Jitsi config;
    private final NimbusJwtEncoder encoder;
    private final String domain;
    private final Clock clock;

    public JitsiVideoProvider(TelemedicineProperties properties, Environment env, Clock clock) {
        this.config = properties.jitsi();
        this.clock = clock;
        this.domain = URI.create(config.baseUrl()).getHost();
        if (config.tokenAuth()) {
            if (config.appSecret().getBytes(StandardCharsets.UTF_8).length < 32) {
                throw new IllegalStateException("MOMS_TELE_JITSI_APP_SECRET must be at least 32 bytes.");
            }
            this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                    new SecretKeySpec(config.appSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        } else {
            String environment = env.getProperty("MOMS_ENVIRONMENT", env.getProperty("moms.environment", "local"))
                    .trim().toLowerCase(Locale.ROOT);
            if (!NON_PRODUCTION.contains(environment)) {
                throw new IllegalStateException("Teleconsultation rooms must be protected: set MOMS_TELE_JITSI_APP_SECRET "
                        + "(and token authentication on the Jitsi server) when MOMS_ENVIRONMENT=" + environment + ".");
            }
            log.warn("Jitsi token authentication is OFF (MOMS_ENVIRONMENT={}): rooms can be joined by anyone who knows "
                    + "the room name. Local development only.", environment);
            this.encoder = null;
        }
    }

    @Override
    public VideoProviderType type() {
        return VideoProviderType.JITSI;
    }

    /** 128 random bits: the room name itself never reveals the patient, doctor or hospital. */
    @Override
    public String newRoomName() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return "moms" + HexFormat.of().formatHex(bytes);
    }

    @Override
    public JoinTicket join(String roomName, VideoParticipant participant, boolean audioOnly) {
        Instant now = clock.instant();
        Instant expires = now.plusSeconds(config.tokenMinutes() * 60L);
        String token = encoder == null ? null : token(roomName, participant, now, expires);
        StringBuilder url = new StringBuilder(config.baseUrl()).append('/').append(roomName);
        if (token != null) {
            url.append("?jwt=").append(token);
        }
        // Jitsi reads these from the URL fragment (never sent to the server).
        url.append("#config.prejoinConfig.enabled=false")
                .append("&config.disableDeepLinking=true")
                .append("&userInfo.displayName=").append(fragment('"' + participant.displayName() + '"'));
        if (audioOnly) {
            url.append("&config.startAudioOnly=true&config.startWithVideoMuted=true");
        }
        return new JoinTicket(type().name(), url.toString(), domain, roomName, token, participant.displayName(),
                participant.moderator(), audioOnly, encoder == null ? null : expires);
    }

    private String token(String roomName, VideoParticipant participant, Instant now, Instant expires) {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", participant.userId() == null ? null : participant.userId().toString());
        user.put("name", participant.displayName());
        if (participant.email() != null) {
            user.put("email", participant.email());
        }
        user.put("moderator", participant.moderator());
        user.values().removeIf(java.util.Objects::isNull);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(config.appId())
                .audience(java.util.List.of("jitsi"))
                .subject(domain)
                .issuedAt(now)
                .notBefore(now.minusSeconds(30))
                .expiresAt(expires)
                .claim("room", roomName)
                .claim("moderator", participant.moderator())
                .claim("context", Map.of("user", user))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(), claims))
                .getTokenValue();
    }

    private static String fragment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
