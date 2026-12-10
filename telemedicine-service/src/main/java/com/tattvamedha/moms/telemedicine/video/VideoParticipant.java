package com.tattvamedha.moms.telemedicine.video;

import java.util.UUID;

/** A person entering a room. {@code moderator}: may mute others and end the meeting for all (the doctor). */
public record VideoParticipant(UUID userId, String displayName, String email, boolean moderator) {
}
