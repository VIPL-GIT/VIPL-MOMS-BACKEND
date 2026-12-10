package com.tattvamedha.moms.telemedicine.video;

import com.tattvamedha.moms.telemedicine.entity.enums.VideoProviderType;

/**
 * The video engine behind teleconsultations. Phase 1 ships a self-hosted Jitsi Meet implementation; other engines
 * (eSanjeevani integration, a commercial SDK) can be added by implementing this interface.
 */
public interface VideoProvider {

    VideoProviderType type();

    /** A new unguessable room name. */
    String newRoomName();

    /** Admits one participant to a room. */
    JoinTicket join(String roomName, VideoParticipant participant, boolean audioOnly);
}
