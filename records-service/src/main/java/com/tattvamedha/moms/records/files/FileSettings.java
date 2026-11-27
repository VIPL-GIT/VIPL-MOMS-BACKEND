package com.tattvamedha.moms.records.files;

import com.tattvamedha.moms.records.files.FileCategory.SizeGroup;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Upload rules. Stored as JSON per level (platform, organisation, hospital); every field is optional on the lower
 * levels and inherited when absent. Lower levels may only be stricter: smaller sizes, fewer types, smaller images.
 * Switches that change how files are processed (resizing, thumbnails, clean-up, the size unit) are platform-only.
 *
 * <p>Sizes are whole megabytes; {@link #megabyteBytes} says whether a megabyte is 1,048,576 or 1,000,000 bytes and
 * is applied the same way in the server and the portal.
 */
public record FileSettings(
        Long megabyteBytes,
        Map<SizeGroup, Integer> maxMegabytes,
        Integer maxFilesPerUpload,
        List<String> allowedImageTypes,
        List<String> allowedDocumentTypes,
        Integer maxImageWidth,
        Integer maxImageHeight,
        Integer minRecommendedImageWidth,
        Integer minRecommendedImageHeight,
        Boolean resizeLargeImages,
        Integer imageQuality,
        Boolean thumbnailsEnabled,
        Integer thumbnailSize,
        Boolean cleanupEnabled,
        Integer pendingUploadRetentionHours,
        Integer retiredFileRetentionDays,
        Boolean autoOrientImages) {

    public static final long MIB = 1_048_576L;
    public static final long MB = 1_000_000L;
    public static final List<String> IMAGE_TYPES = List.of("image/jpeg", "image/png", "image/webp");
    public static final List<String> DOCUMENT_TYPES = List.of("application/pdf");

    /** Platform defaults: 5 MB profile photos, 4 MB everything else, JPEG/PNG/WebP and PDF. */
    public static FileSettings defaults() {
        Map<SizeGroup, Integer> sizes = new EnumMap<>(SizeGroup.class);
        sizes.put(SizeGroup.PROFILE_PHOTO, 5);
        sizes.put(SizeGroup.LOGO, 4);
        sizes.put(SizeGroup.FACILITY_IMAGE, 4);
        sizes.put(SizeGroup.MEDICINE_IMAGE, 4);
        sizes.put(SizeGroup.MEDICAL_DOCUMENT, 4);
        sizes.put(SizeGroup.CERTIFICATE, 4);
        sizes.put(SizeGroup.FINANCIAL_DOCUMENT, 4);
        return new FileSettings(MIB, sizes, 1, IMAGE_TYPES, DOCUMENT_TYPES, 6000, 6000, 200, 200,
                true, 85, true, 256, true, 24, 30, true);
    }

    /** A level with nothing set (inherits everything). */
    public static FileSettings empty() {
        return new FileSettings(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    public long maxBytes(SizeGroup group) {
        return (long) maxMegabytes.get(group) * megabyteBytes;
    }

    public int maxMegabytes(SizeGroup group) {
        return maxMegabytes.get(group);
    }

    /** This level's values over the inherited ones (the inherited level must be complete). */
    public FileSettings over(FileSettings inherited) {
        Map<SizeGroup, Integer> sizes = new EnumMap<>(SizeGroup.class);
        sizes.putAll(inherited.maxMegabytes);
        if (maxMegabytes != null) {
            maxMegabytes.forEach((k, v) -> { if (v != null) sizes.put(k, v); });
        }
        return new FileSettings(
                pick(megabyteBytes, inherited.megabyteBytes), sizes,
                pick(maxFilesPerUpload, inherited.maxFilesPerUpload),
                pick(allowedImageTypes, inherited.allowedImageTypes),
                pick(allowedDocumentTypes, inherited.allowedDocumentTypes),
                pick(maxImageWidth, inherited.maxImageWidth), pick(maxImageHeight, inherited.maxImageHeight),
                pick(minRecommendedImageWidth, inherited.minRecommendedImageWidth),
                pick(minRecommendedImageHeight, inherited.minRecommendedImageHeight),
                pick(resizeLargeImages, inherited.resizeLargeImages), pick(imageQuality, inherited.imageQuality),
                pick(thumbnailsEnabled, inherited.thumbnailsEnabled), pick(thumbnailSize, inherited.thumbnailSize),
                pick(cleanupEnabled, inherited.cleanupEnabled),
                pick(pendingUploadRetentionHours, inherited.pendingUploadRetentionHours),
                pick(retiredFileRetentionDays, inherited.retiredFileRetentionDays),
                pick(autoOrientImages, inherited.autoOrientImages));
    }

    private static <T> T pick(T mine, T inherited) {
        return mine != null ? mine : inherited;
    }

    /**
     * Problems with this level's values, as field → message. {@code parent} is the effective level above (null for the
     * platform); {@code ceilingBytes} is the server's fixed request ceiling that no setting can exceed.
     */
    public Map<String, String> problems(FileSettings parent, long ceilingBytes) {
        Map<String, String> out = new LinkedHashMap<>();
        boolean platform = parent == null;
        if (!platform) {
            if (megabyteBytes != null) out.put("megabyteBytes", "Only the platform sets the size unit.");
            if (resizeLargeImages != null || imageQuality != null || thumbnailsEnabled != null || thumbnailSize != null
                    || autoOrientImages != null)
                out.put("imageProcessing", "Only the platform sets image processing.");
            if (cleanupEnabled != null || pendingUploadRetentionHours != null || retiredFileRetentionDays != null)
                out.put("cleanup", "Only the platform sets clean-up and retention.");
        } else if (megabyteBytes != null && megabyteBytes != MIB && megabyteBytes != MB) {
            out.put("megabyteBytes", "A megabyte is either 1,048,576 or 1,000,000 bytes.");
        }
        long unit = megabyteBytes != null ? megabyteBytes : (platform ? MIB : parent.megabyteBytes);
        if (maxMegabytes != null) {
            for (Map.Entry<SizeGroup, Integer> e : maxMegabytes.entrySet()) {
                Integer v = e.getValue();
                if (v == null) continue;
                String field = "maxMegabytes." + e.getKey().name();
                if (v < 1) out.put(field, "Must be at least 1 MB.");
                else if (!platform && v > parent.maxMegabytes.get(e.getKey()))
                    out.put(field, "Must not be more than " + parent.maxMegabytes.get(e.getKey()) + " MB (the limit set above this level).");
                else if (v * unit > ceilingBytes)
                    out.put(field, "Must not be more than " + (ceilingBytes / unit) + " MB (the server's upload ceiling).");
            }
        }
        range(out, "maxFilesPerUpload", maxFilesPerUpload, 1, platform ? 20 : parent.maxFilesPerUpload);
        subset(out, "allowedImageTypes", allowedImageTypes, platform ? IMAGE_TYPES : parent.allowedImageTypes);
        subset(out, "allowedDocumentTypes", allowedDocumentTypes, platform ? DOCUMENT_TYPES : parent.allowedDocumentTypes);
        range(out, "maxImageWidth", maxImageWidth, 100, platform ? 20000 : parent.maxImageWidth);
        range(out, "maxImageHeight", maxImageHeight, 100, platform ? 20000 : parent.maxImageHeight);
        range(out, "minRecommendedImageWidth", minRecommendedImageWidth, 0, 5000);
        range(out, "minRecommendedImageHeight", minRecommendedImageHeight, 0, 5000);
        range(out, "imageQuality", imageQuality, 40, 100);
        range(out, "thumbnailSize", thumbnailSize, 64, 1024);
        range(out, "pendingUploadRetentionHours", pendingUploadRetentionHours, 1, 720);
        range(out, "retiredFileRetentionDays", retiredFileRetentionDays, 1, 3650);
        return out;
    }

    private static void range(Map<String, String> out, String field, Integer v, int min, int max) {
        if (v != null && (v < min || v > max)) out.put(field, "Must be between " + min + " and " + max + ".");
    }

    private static void subset(Map<String, String> out, String field, List<String> v, List<String> allowed) {
        if (v == null) return;
        if (v.isEmpty()) { out.put(field, "Allow at least one type."); return; }
        List<String> extra = new ArrayList<>(v);
        extra.removeAll(allowed);
        if (!extra.isEmpty()) out.put(field, "Not allowed at this level: " + String.join(", ", extra) + ".");
    }
}
