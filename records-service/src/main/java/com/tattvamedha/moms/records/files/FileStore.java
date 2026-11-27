package com.tattvamedha.moms.records.files;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.common.files.StorageRoot;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The files on disk. Every location is derived from a storage key that this class generated, resolved under the
 * storage root and checked to stay inside it; uploaded names are never used as paths. Writes go to a temporary file
 * in the same volume first and are moved into place atomically, so a failure never leaves a half-written file.
 */
@Component
public class FileStore {

    private static final Logger log = LoggerFactory.getLogger(FileStore.class);
    private static final String INCOMING = ".incoming";

    private final Path root;
    private volatile String problem;

    public FileStore(@Value("${moms.files.storage-root:}") String configuredRoot) {
        this.root = configuredRoot == null || configuredRoot.isBlank()
                ? StorageRoot.resolve() : Path.of(configuredRoot).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root.resolve(INCOMING));
            if (!Files.isWritable(root)) {
                problem = "The storage directory is not writable.";
            }
            log.info("File storage ready root={}", root);
        } catch (IOException | SecurityException ex) {
            problem = "The storage directory could not be created.";
            log.error("File storage unavailable root={} cause={}", root, ex.getClass().getSimpleName());
        }
    }

    public Path root() {
        return root;
    }

    /** Null when healthy, otherwise a short description for administrators. */
    public String problem() {
        return problem;
    }

    public record Received(Path temp, long size, String sha256) {
    }

    /** Copies the upload to a temporary file, refusing it as soon as it passes maxBytes. */
    public Received receive(InputStream input, long maxBytes, String tooLargeMessage) {
        requireHealthy();
        Path temp = null;
        try {
            temp = Files.createTempFile(root.resolve(INCOMING), "upload-", ".part");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0;
            try (InputStream in = new DigestInputStream(input, digest); OutputStream out = Files.newOutputStream(temp)) {
                byte[] buffer = new byte[64 * 1024];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    total += n;
                    if (total > maxBytes) {
                        throw new BusinessRuleException("FILE_TOO_LARGE", tooLargeMessage);
                    }
                    out.write(buffer, 0, n);
                }
            }
            if (total == 0) {
                throw new BusinessRuleException("FILE_EMPTY", "The selected file is empty.");
            }
            return new Received(temp, total, HexFormat.of().formatHex(digest.digest()));
        } catch (BusinessRuleException ex) {
            deleteQuietly(temp);
            throw ex;
        } catch (IOException | NoSuchAlgorithmException ex) {
            deleteQuietly(temp);
            log.error("Upload could not be written cause={}", ex.getClass().getSimpleName());
            throw new ExternalServiceException("STORAGE_UNAVAILABLE", "Storage is temporarily unavailable. Please try again.");
        }
    }

    /** Moves a received temporary file to its final place. */
    public void commit(Path temp, String storageKey) {
        Path target = resolve(storageKey);
        try {
            Files.createDirectories(target.getParent());
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            deleteQuietly(temp);
            log.error("Upload could not be stored key={} cause={}", storageKey, ex.getClass().getSimpleName());
            throw new ExternalServiceException("STORAGE_UNAVAILABLE", "Storage is temporarily unavailable. Please try again.");
        }
    }

    /** A storage key's path; refuses anything that would leave the storage root. */
    public Path resolve(String storageKey) {
        if (storageKey == null || storageKey.isBlank() || storageKey.contains("..") || storageKey.startsWith("/")
                || storageKey.contains("\\") || storageKey.contains(":")) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        Path path = root.resolve(storageKey).normalize();
        if (!path.startsWith(root) || path.equals(root)) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return path;
    }

    public boolean exists(String storageKey) {
        try {
            return Files.isRegularFile(resolve(storageKey));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    public void delete(String storageKey) {
        if (storageKey == null) return;
        try {
            Files.deleteIfExists(resolve(storageKey));
        } catch (IOException | IllegalArgumentException ex) {
            log.warn("Stored file could not be removed key={} cause={}", storageKey, ex.getClass().getSimpleName());
        }
    }

    public void deleteQuietly(Path temp) {
        if (temp == null) return;
        try {
            Files.deleteIfExists(temp);
        } catch (IOException ignored) {
            log.debug("Temporary upload could not be removed");
        }
    }

    /** Free and total space of the storage volume, or null when the platform cannot tell. */
    public long[] space() {
        try {
            java.nio.file.FileStore store = Files.getFileStore(root);
            return new long[] {store.getUsableSpace(), store.getTotalSpace()};
        } catch (IOException | SecurityException ex) {
            return null;
        }
    }

    /** Removes abandoned temporary files older than the given age. */
    public int cleanIncoming(java.time.Duration olderThan) {
        int removed = 0;
        java.time.Instant cutoff = java.time.Instant.now().minus(olderThan);
        try (var files = Files.list(root.resolve(INCOMING))) {
            for (Path p : (Iterable<Path>) files::iterator) {
                if (Files.getLastModifiedTime(p).toInstant().isBefore(cutoff)) {
                    Files.deleteIfExists(p);
                    removed++;
                }
            }
        } catch (IOException ex) {
            log.warn("Temporary uploads could not be cleaned cause={}", ex.getClass().getSimpleName());
        }
        return removed;
    }

    /**
     * Shrinks a JPEG or PNG in place (keeping its format) when it is larger than the limits. Only used for photos and
     * logos; clinical and legal files are never altered. Returns true when the file was changed.
     */
    public boolean shrink(Path file, String contentType, int maxWidth, int maxHeight, int quality) {
        if (!"image/jpeg".equals(contentType) && !"image/png".equals(contentType)) return false;
        try {
            BufferedImage src = ImageIO.read(file.toFile());
            if (src == null || (src.getWidth() <= maxWidth && src.getHeight() <= maxHeight)) return false;
            BufferedImage scaled = scale(src, maxWidth, maxHeight, "image/png".equals(contentType));
            write(scaled, contentType, file, quality);
            return true;
        } catch (IOException | RuntimeException ex) {
            log.warn("Image could not be resized; keeping the original cause={}", ex.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Turns a JPEG upright according to its EXIF orientation (phones store photos sideways and rely on this flag,
     * which browsers and the apps do not all honour). Re-encodes the image, which also drops the EXIF block (and
     * with it any GPS location). Only used for photos and logos, never for clinical or financial files.
     */
    public boolean orient(Path file, int orientation, int quality) {
        if (orientation <= 1 || orientation > 8) return false;
        try {
            BufferedImage src = ImageIO.read(file.toFile());
            if (src == null) return false;
            write(oriented(src, orientation), "image/jpeg", file, quality);
            return true;
        } catch (IOException | RuntimeException ex) {
            log.warn("Image orientation could not be corrected; keeping the original cause={}", ex.getClass().getSimpleName());
            return false;
        }
    }

    static BufferedImage oriented(BufferedImage src, int orientation) {
        int w = src.getWidth();
        int h = src.getHeight();
        boolean swap = orientation >= 5;
        java.awt.geom.AffineTransform t = new java.awt.geom.AffineTransform();
        switch (orientation) {
            case 2 -> { t.translate(w, 0); t.scale(-1, 1); }
            case 3 -> { t.translate(w, h); t.rotate(Math.PI); }
            case 4 -> { t.translate(0, h); t.scale(1, -1); }
            case 5 -> { t.rotate(-Math.PI / 2); t.scale(-1, 1); }
            case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }
            case 7 -> { t.scale(-1, 1); t.translate(-h, 0); t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            case 8 -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            default -> { return src; }
        }
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(src, t, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    /** Writes a small preview next to the file (JPEG or PNG sources). Returns the preview's key, or null. */
    public String thumbnail(String storageKey, String contentType, int size, int quality) {
        if (!"image/jpeg".equals(contentType) && !"image/png".equals(contentType)) return null;
        try {
            BufferedImage src = ImageIO.read(resolve(storageKey).toFile());
            if (src == null) return null;
            boolean png = "image/png".equals(contentType);
            BufferedImage scaled = scale(src, size, size, png);
            String key = storageKey.replaceFirst("(\\.[a-z]+)$", "-thumb$1");
            Path target = resolve(key);
            write(scaled, contentType, target, quality);
            return key;
        } catch (IOException | RuntimeException ex) {
            log.warn("Preview could not be created key={} cause={}", storageKey, ex.getClass().getSimpleName());
            return null;
        }
    }

    private static BufferedImage scale(BufferedImage src, int maxW, int maxH, boolean alpha) {
        double ratio = Math.min(1.0, Math.min((double) maxW / src.getWidth(), (double) maxH / src.getHeight()));
        int w = Math.max(1, (int) Math.round(src.getWidth() * ratio));
        int h = Math.max(1, (int) Math.round(src.getHeight() * ratio));
        BufferedImage out = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static void write(BufferedImage image, String contentType, Path target, int quality) throws IOException {
        Path tmp = Files.createTempFile(target.getParent(), "img-", ".part");
        try {
            if ("image/png".equals(contentType)) {
                ImageIO.write(image, "png", tmp.toFile());
            } else {
                Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
                ImageWriter writer = writers.next();
                try (ImageOutputStream out = ImageIO.createImageOutputStream(tmp.toFile())) {
                    ImageWriteParam param = writer.getDefaultWriteParam();
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(Math.max(0.4f, Math.min(1f, quality / 100f)));
                    writer.setOutput(out);
                    writer.write(null, new IIOImage(image, null, null), param);
                } finally {
                    writer.dispose();
                }
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void requireHealthy() {
        if (problem != null) {
            throw new ExternalServiceException("STORAGE_UNAVAILABLE", "Storage is temporarily unavailable. Please try again.");
        }
    }
}
