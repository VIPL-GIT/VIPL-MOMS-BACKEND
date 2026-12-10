package com.tattvamedha.moms.telemedicine.video;

import java.time.Instant;

/**
 * What a browser needs to enter a room. {@code url} opens the room directly (with the token when the server uses
 * token authentication); {@code domain}, {@code roomName} and {@code token} let the portal embed it instead.
 * The token is personal and short-lived: it must not be logged, stored or forwarded.
 */
public record JoinTicket(String provider, String url, String domain, String roomName, String token, String displayName,
                         boolean moderator, boolean audioOnly, Instant expiresAt) {
}
