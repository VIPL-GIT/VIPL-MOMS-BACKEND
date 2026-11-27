package com.tattvamedha.moms.auth.config;

import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Externalized local-disk settings for user profile images.
 *
 * <p>The directory is deliberately configurable so Windows development can use
 * {@code C:/moms-storage/profile-images}, while Linux/Docker deployments can
 * override it with {@code MOMS_PROFILE_IMAGE_DIRECTORY}.</p>
 */
@ConfigurationProperties(prefix = "moms.storage.profile-images")
public class ProfileImageStorageProperties {
    private String rootDirectory = "";
    /** Where profile photos were kept before the central storage root; copied across once, never deleted. */
    private String legacyDirectory = "C:/moms-storage/profile-images";
    private long maximumFileSizeBytes = 5L * 1024L * 1024L;
    private Set<String> allowedContentTypes = new LinkedHashSet<>(Set.of(
            "image/jpeg",
            "image/png",
            "image/webp"));

    public String getRootDirectory() {
        return rootDirectory;
    }

    public void setRootDirectory(String rootDirectory) {
        this.rootDirectory = rootDirectory;
    }

    /** The directory to use: the configured one, or "users" under the central MOMS storage root. */
    public java.nio.file.Path resolvedRootDirectory() {
        if (rootDirectory != null && !rootDirectory.isBlank()) {
            return java.nio.file.Path.of(rootDirectory).toAbsolutePath().normalize();
        }
        return com.tattvamedha.moms.common.files.StorageRoot.resolve().resolve("users");
    }

    public String getLegacyDirectory() {
        return legacyDirectory;
    }

    public void setLegacyDirectory(String legacyDirectory) {
        this.legacyDirectory = legacyDirectory;
    }

    public long getMaximumFileSizeBytes() {
        return maximumFileSizeBytes;
    }

    public void setMaximumFileSizeBytes(long maximumFileSizeBytes) {
        this.maximumFileSizeBytes = maximumFileSizeBytes;
    }

    public Set<String> getAllowedContentTypes() {
        return allowedContentTypes;
    }

    public void setAllowedContentTypes(Set<String> allowedContentTypes) {
        this.allowedContentTypes = allowedContentTypes == null
                ? new LinkedHashSet<>()
                : new LinkedHashSet<>(allowedContentTypes);
    }
}
