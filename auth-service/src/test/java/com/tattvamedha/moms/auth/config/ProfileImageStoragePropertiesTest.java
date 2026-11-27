package com.tattvamedha.moms.auth.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProfileImageStoragePropertiesTest {
    @Test
    void storesPhotosUnderTheCentralStorageRootByDefault() {
        ProfileImageStorageProperties properties = new ProfileImageStorageProperties();

        // Default: the "users" folder under the central MOMS storage root; the old folder is only copied from.
        assertThat(properties.getRootDirectory()).isEmpty();
        assertThat(properties.resolvedRootDirectory().getFileName().toString()).isEqualTo("users");
        assertThat(properties.getLegacyDirectory()).isEqualTo("C:/moms-storage/profile-images");
        properties.setRootDirectory("/srv/custom/photos");
        assertThat(properties.resolvedRootDirectory().toString()).endsWith("photos");
        assertThat(properties.getMaximumFileSizeBytes())
                .isEqualTo(5L * 1024L * 1024L);
        assertThat(properties.getAllowedContentTypes())
                .containsExactlyInAnyOrder("image/jpeg", "image/png", "image/webp");
    }
}
