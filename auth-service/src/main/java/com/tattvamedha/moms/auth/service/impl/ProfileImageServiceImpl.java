package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.ProfileImageStorageProperties;
import com.tattvamedha.moms.auth.dto.response.ProfileImageContent;
import com.tattvamedha.moms.auth.dto.response.UserResponse;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.mapper.UserMapper;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.ProfileImageService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProfileImageServiceImpl implements ProfileImageService {
    private static final Logger log = LoggerFactory.getLogger(ProfileImageServiceImpl.class);
    private static final byte[] PNG_SIGNATURE = new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private final UserAccountRepository users;
    private final UserMapper mapper;
    private final SecurityEventService events;
    private final ProfileImageStorageProperties properties;
    private final Path rootDirectory;

    public ProfileImageServiceImpl(
            UserAccountRepository users,
            UserMapper mapper,
            SecurityEventService events,
            ProfileImageStorageProperties properties) {
        this.users = users;
        this.mapper = mapper;
        this.events = events;
        this.properties = properties;
        this.rootDirectory = properties.resolvedRootDirectory();
        createRootDirectory();
        copyLegacyImages(properties.getLegacyDirectory());
    }

    @Override
    @Transactional
    public UserResponse update(
            UUID userId,
            MultipartFile image,
            ClientRequestMetadata metadata) {
        UserAccount user = findUser(userId);
        ValidatedImage validated = validate(image);
        String oldStorageKey = user.getProfileImageStorageKey();
        Instant updatedAt = Instant.now();
        String storageKey = userId + "/" + UUID.randomUUID() + validated.extension();
        Path target = resolveStorageKey(storageKey);
        Path temporary = null;

        try {
            Files.createDirectories(target.getParent());
            temporary = Files.createTempFile(target.getParent(), "profile-", ".upload");
            try (InputStream input = image.getInputStream()) {
                Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
            }
            moveAtomicallyWhenPossible(temporary, target);

            user.setProfileImageStorageKey(storageKey);
            user.setProfileImageContentType(validated.contentType());
            user.setProfileImageUpdatedAt(updatedAt);
            user.setProfileImageUrl(buildProfileImageUrl(userId, updatedAt));
            user.setUpdatedBy(userId);
            user = users.saveAndFlush(user);

            deleteQuietly(oldStorageKey);
            events.record(userId, SecurityEventType.PROFILE_IMAGE_UPDATED,
                    SecurityEventSeverity.INFO, "Profile image updated", metadata);
            log.info("Profile image updated userId={} storageKey={} contentType={} bytes={}",
                    userId, storageKey, validated.contentType(), image.getSize());
            return mapper.toResponse(user);
        } catch (IOException ex) {
            deleteQuietly(storageKey);
            throw new InvalidRequestException("Profile image could not be stored");
        } catch (RuntimeException ex) {
            deleteQuietly(storageKey);
            throw ex;
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    log.debug("Temporary profile image could not be deleted path={}", temporary);
                }
            }
        }
    }

    @Override
    @Transactional
    public UserResponse remove(UUID userId, ClientRequestMetadata metadata) {
        UserAccount user = findUser(userId);
        String oldStorageKey = user.getProfileImageStorageKey();
        user.setProfileImageStorageKey(null);
        user.setProfileImageContentType(null);
        user.setProfileImageUpdatedAt(null);
        user.setProfileImageUrl(null);
        user.setUpdatedBy(userId);
        user = users.saveAndFlush(user);
        deleteQuietly(oldStorageKey);
        events.record(userId, SecurityEventType.PROFILE_IMAGE_REMOVED,
                SecurityEventSeverity.INFO, "Profile image removed", metadata);
        log.info("Profile image removed userId={}", userId);
        return mapper.toResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public ProfileImageContent load(UUID requesterId, UUID profileUserId) {
        if (!Objects.equals(requesterId, profileUserId)) {
            throw new AccessDeniedException("A user may read only their own profile image");
        }
        UserAccount user = findUser(profileUserId);
        String storageKey = user.getProfileImageStorageKey();
        if (storageKey == null || storageKey.isBlank()) {
            throw new ResourceNotFoundException("Profile image is not available");
        }
        Path imagePath = resolveStorageKey(storageKey);
        if (!Files.isRegularFile(imagePath)) {
            throw new ResourceNotFoundException("Profile image file is not available");
        }
        try {
            return new ProfileImageContent(
                    new FileSystemResource(imagePath),
                    user.getProfileImageContentType() == null
                            ? "application/octet-stream"
                            : user.getProfileImageContentType(),
                    Files.size(imagePath),
                    user.getProfileImageUpdatedAt());
        } catch (IOException ex) {
            throw new ResourceNotFoundException("Profile image file could not be read");
        }
    }

    private UserAccount findUser(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    private ValidatedImage validate(MultipartFile image) {
        if (image == null || image.isEmpty()) {
            throw new InvalidRequestException("Select a non-empty profile image");
        }
        if (image.getSize() > properties.getMaximumFileSizeBytes()) {
            throw new InvalidRequestException(
                    "Profile image exceeds the configured maximum file size");
        }
        String declaredType = normalizeContentType(image.getContentType());
        if (!properties.getAllowedContentTypes().contains(declaredType)) {
            throw new InvalidRequestException(
                    "Only JPEG, PNG, or WEBP profile images are supported");
        }

        byte[] header = new byte[12];
        int bytesRead;
        try (InputStream input = image.getInputStream()) {
            bytesRead = input.read(header);
        } catch (IOException ex) {
            throw new InvalidRequestException("Profile image could not be read");
        }
        if (!matchesSignature(declaredType, header, bytesRead)) {
            throw new InvalidRequestException(
                    "The uploaded file content does not match its image type");
        }
        return new ValidatedImage(declaredType, extensionFor(declaredType));
    }

    private boolean matchesSignature(String contentType, byte[] header, int bytesRead) {
        if ("image/jpeg".equals(contentType)) {
            return bytesRead >= 3
                    && (header[0] & 0xFF) == 0xFF
                    && (header[1] & 0xFF) == 0xD8
                    && (header[2] & 0xFF) == 0xFF;
        }
        if ("image/png".equals(contentType)) {
            return bytesRead >= PNG_SIGNATURE.length
                    && Arrays.equals(
                            Arrays.copyOf(header, PNG_SIGNATURE.length),
                            PNG_SIGNATURE);
        }
        if ("image/webp".equals(contentType)) {
            return bytesRead >= 12
                    && header[0] == 'R' && header[1] == 'I'
                    && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'E'
                    && header[10] == 'B' && header[11] == 'P';
        }
        return false;
    }

    private String normalizeContentType(String contentType) {
        return contentType == null
                ? ""
                : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }

    private String extensionFor(String contentType) {
        return switch (contentType) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> throw new InvalidRequestException("Unsupported profile image type");
        };
    }

    private String buildProfileImageUrl(UUID userId, Instant updatedAt) {
        return "/api/v1/profile/images/" + userId + "?v=" + updatedAt.toEpochMilli();
    }

    private Path resolveStorageKey(String storageKey) {
        Path resolved = rootDirectory.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDirectory)) {
            throw new InvalidRequestException("Invalid profile image storage path");
        }
        return resolved;
    }

    private void createRootDirectory() {
        try {
            Files.createDirectories(rootDirectory);
            log.info("Profile image storage initialized directory={}", rootDirectory);
        } catch (IOException ex) {
            throw new IllegalStateException(
                    "Could not initialize profile image storage directory: " + rootDirectory,
                    ex);
        }
    }

    /**
     * One-off move to the central storage root: copies photos that exist only in the old folder (same relative keys,
     * so user records stay valid). The old folder is never changed; copying again is a no-op.
     */
    private void copyLegacyImages(String legacy) {
        if (legacy == null || legacy.isBlank()) return;
        Path old = Path.of(legacy).toAbsolutePath().normalize();
        if (old.equals(rootDirectory) || !Files.isDirectory(old)) return;
        int copied = 0;
        try (var files = Files.walk(old)) {
            for (Path source : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                Path target = rootDirectory.resolve(old.relativize(source).toString()).normalize();
                if (!target.startsWith(rootDirectory) || Files.exists(target)) continue;
                Files.createDirectories(target.getParent());
                Files.copy(source, target);
                copied++;
            }
        } catch (IOException | RuntimeException ex) {
            log.warn("Profile photos could not all be copied from the old folder cause={}", ex.getClass().getSimpleName());
        }
        if (copied > 0) {
            log.info("Profile photos copied to the central storage root count={}", copied);
        }
    }

    private void moveAtomicallyWhenPossible(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void deleteQuietly(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        try {
            Path path = resolveStorageKey(storageKey);
            Files.deleteIfExists(path);
            Path parent = path.getParent();
            if (parent != null && !parent.equals(rootDirectory)) {
                try {
                    Files.delete(parent);
                } catch (IOException ignored) {
                    // The directory still contains another image or cannot be removed.
                }
            }
        } catch (IOException | RuntimeException ex) {
            log.warn("Profile image file cleanup failed storageKey={}", storageKey, ex);
        }
    }

    private record ValidatedImage(String contentType, String extension) { }
}
