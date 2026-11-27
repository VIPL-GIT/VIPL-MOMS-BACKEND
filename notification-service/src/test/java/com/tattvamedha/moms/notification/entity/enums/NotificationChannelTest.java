package com.tattvamedha.moms.notification.entity.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationChannelTest {

    @Test
    void includesInAppAndPushAlongsideExternalDeliveryChannels() {
        assertThat(NotificationChannel.values())
                .containsExactly(
                        NotificationChannel.EMAIL,
                        NotificationChannel.SMS,
                        NotificationChannel.WHATSAPP,
                        NotificationChannel.IN_APP,
                        NotificationChannel.PUSH);
    }
}
