package com.tattvamedha.moms.records.files;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Identifies a file by its content, never by its name or the browser's claim: JPEG, PNG, WebP and PDF only.
 * Image dimensions are read from the header without decoding the whole picture.
 */
public final class FileSignatures {

    public record Detected(String contentType, String extension) {
        public boolean image() { return contentType.startsWith("image/"); }
    }

    public record Dimensions(int width, int height) {
    }

    private FileSignatures() {
    }

    /** The detected type, or null when the content is not one of the supported kinds. */
    public static Detected detect(byte[] head) {
        if (head.length >= 3 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) {
            return new Detected("image/jpeg", ".jpg");
        }
        if (head.length >= 8 && (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G'
                && head[4] == 0x0D && head[5] == 0x0A && head[6] == 0x1A && head[7] == 0x0A) {
            return new Detected("image/png", ".png");
        }
        if (head.length >= 12 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P') {
            return new Detected("image/webp", ".webp");
        }
        if (head.length >= 5 && head[0] == '%' && head[1] == 'P' && head[2] == 'D' && head[3] == 'F' && head[4] == '-') {
            return new Detected("application/pdf", ".pdf");
        }
        return null;
    }

    public static byte[] head(Path file, int n) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return in.readNBytes(n);
        }
    }

    /** Width and height of a JPEG, PNG or WebP; null when they cannot be read (the file is then refused). */
    public static Dimensions dimensions(Path file, String contentType) {
        try {
            if ("image/webp".equals(contentType)) {
                return webp(head(file, 64));
            }
            try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
                if (in == null) return null;
                Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
                if (!readers.hasNext()) return null;
                ImageReader reader = readers.next();
                try {
                    reader.setInput(in, true, true);
                    return new Dimensions(reader.getWidth(0), reader.getHeight(0));
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    /** WebP: lossy (VP8), lossless (VP8L) and extended (VP8X) headers. */
    static Dimensions webp(byte[] h) {
        if (h.length < 30) return null;
        String chunk = new String(h, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
        switch (chunk) {
            case "VP8 " -> {
                int w = ((h[26] & 0xFF) | (h[27] & 0xFF) << 8) & 0x3FFF;
                int ht = ((h[28] & 0xFF) | (h[29] & 0xFF) << 8) & 0x3FFF;
                return w > 0 && ht > 0 ? new Dimensions(w, ht) : null;
            }
            case "VP8L" -> {
                if ((h[20] & 0xFF) != 0x2F) return null;
                int b0 = h[21] & 0xFF, b1 = h[22] & 0xFF, b2 = h[23] & 0xFF, b3 = h[24] & 0xFF;
                int w = 1 + (((b1 & 0x3F) << 8) | b0);
                int ht = 1 + (((b3 & 0x0F) << 10) | (b2 << 2) | ((b1 & 0xC0) >> 6));
                return new Dimensions(w, ht);
            }
            case "VP8X" -> {
                int w = 1 + ((h[24] & 0xFF) | (h[25] & 0xFF) << 8 | (h[26] & 0xFF) << 16);
                int ht = 1 + ((h[27] & 0xFF) | (h[28] & 0xFF) << 8 | (h[29] & 0xFF) << 16);
                return new Dimensions(w, ht);
            }
            default -> {
                return null;
            }
        }
    }

    /** The original name as display metadata only: no path parts, no control characters, at most 200 characters. */
    public static String safeDisplayName(String original) {
        if (original == null) return null;
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("[\\p{Cntrl}<>:\"|?*]", "_").strip();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) return null;
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }

    /**
     * The EXIF orientation of a JPEG (1 = upright, 2-8 = mirrored and/or rotated), read from the APP1 "Exif" segment.
     * Returns 1 when there is none or it cannot be read. Only the first 128 KB are examined.
     */
    public static int jpegOrientation(Path file) {
        try {
            return jpegOrientation(head(file, 128 * 1024));
        } catch (IOException ex) {
            return 1;
        }
    }

    static int jpegOrientation(byte[] b) {
        if (b.length < 4 || (b[0] & 0xff) != 0xFF || (b[1] & 0xff) != 0xD8) return 1;
        int i = 2;
        while (i + 4 <= b.length) {
            if ((b[i] & 0xff) != 0xFF) return 1;
            int marker = b[i + 1] & 0xff;
            if (marker == 0xDA || marker == 0xD9) return 1; // image data starts: no EXIF before it
            int len = ((b[i + 2] & 0xff) << 8) | (b[i + 3] & 0xff);
            if (len < 2) return 1;
            int start = i + 4;
            if (marker == 0xE1 && start + 6 <= b.length && b[start] == 'E' && b[start + 1] == 'x' && b[start + 2] == 'i'
                    && b[start + 3] == 'f' && b[start + 4] == 0 && b[start + 5] == 0) {
                return tiffOrientation(b, start + 6, Math.min(b.length, start + len - 2));
            }
            i = start + len - 2;
        }
        return 1;
    }

    private static int tiffOrientation(byte[] b, int tiff, int end) {
        if (tiff + 8 > end) return 1;
        boolean little;
        if (b[tiff] == 'I' && b[tiff + 1] == 'I') little = true;
        else if (b[tiff] == 'M' && b[tiff + 1] == 'M') little = false;
        else return 1;
        int ifd = tiff + (int) u32(b, tiff + 4, little);
        if (ifd < tiff || ifd + 2 > end) return 1;
        int entries = u16(b, ifd, little);
        for (int e = 0; e < entries; e++) {
            int at = ifd + 2 + e * 12;
            if (at + 12 > end) return 1;
            if (u16(b, at, little) == 0x0112) {
                int value = u16(b, at + 8, little);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static int u16(byte[] b, int at, boolean little) {
        return little ? (b[at] & 0xff) | ((b[at + 1] & 0xff) << 8) : ((b[at] & 0xff) << 8) | (b[at + 1] & 0xff);
    }

    private static long u32(byte[] b, int at, boolean little) {
        return little
                ? (b[at] & 0xffL) | ((b[at + 1] & 0xffL) << 8) | ((b[at + 2] & 0xffL) << 16) | ((b[at + 3] & 0xffL) << 24)
                : ((b[at] & 0xffL) << 24) | ((b[at + 1] & 0xffL) << 16) | ((b[at + 2] & 0xffL) << 8) | (b[at + 3] & 0xffL);
    }
}
