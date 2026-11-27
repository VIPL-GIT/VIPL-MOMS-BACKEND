package com.tattvamedha.moms.records.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tattvamedha.moms.common.files.StorageRoot;
import com.tattvamedha.moms.records.files.FileCategory.SizeGroup;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Storage location rules, content detection and upload-rule inheritance (no database needed). */
class FileStorageUnitTest {

    @Test
    void windowsDefaultIsProgramData() {
        assertThat(StorageRoot.resolve(Map.of("ProgramData", "C:\\ProgramData"), "Windows 11", "C:\\Users\\dev\\swastya").toString())
                .isEqualTo(Path.of("C:\\ProgramData", "MOMS", "uploads").toAbsolutePath().normalize().toString());
    }

    /**
     * Linux paths can only be judged by a JVM running on Linux/macOS: on Windows "/var/lib/..." has no drive letter,
     * so Java resolves it against the current drive. (Phase 17: this check failed when the build ran on Windows.)
     */
    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void linuxDefaultOverrideAndProjectFolderRules() {
        assertThat(StorageRoot.resolve(Map.of(), "Linux", "/opt/moms/app")).isEqualTo(Path.of("/var/lib/moms/uploads"));
        assertThat(StorageRoot.resolve(Map.of("MOMS_STORAGE_ROOT", "/mnt/moms-data"), "Linux", "/opt/moms/app"))
                .isEqualTo(Path.of("/mnt/moms-data"));
        assertThatThrownBy(() -> StorageRoot.resolve(Map.of("MOMS_STORAGE_ROOT", "uploads"), "Linux", "/opt/moms/app"))
                .hasMessageContaining("absolute");
        assertThatThrownBy(() -> StorageRoot.resolve(Map.of("MOMS_STORAGE_ROOT", "/opt/moms/app/uploads"), "Linux", "/opt/moms/app"))
                .hasMessageContaining("outside the application folder");
    }

    /** The same rules with Windows paths, checked when the build runs on Windows. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsOverrideAndProjectFolderRules() {
        assertThat(StorageRoot.resolve(Map.of("MOMS_STORAGE_ROOT", "D:\\moms-data"), "Windows 11", "C:\\Users\\dev\\swastya"))
                .isEqualTo(Path.of("D:\\moms-data"));
        assertThatThrownBy(() -> StorageRoot.resolve(Map.of("MOMS_STORAGE_ROOT", "uploads"), "Windows 11", "C:\\Users\\dev\\swastya"))
                .hasMessageContaining("absolute");
        assertThatThrownBy(() -> StorageRoot.resolve(Map.of("MOMS_STORAGE_ROOT", "C:\\Users\\dev\\swastya\\uploads"), "Windows 11",
                "C:\\Users\\dev\\swastya")).hasMessageContaining("outside the application folder");
    }

    @Test
    void storageKeysCannotLeaveTheRoot(@TempDir Path root) {
        FileStore store = new FileStore(root.toString());
        assertThat(store.resolve("t/patients/p/profile/a.png").toString()).startsWith(root.toString());
        for (String bad : List.of("../x", "a/../../x", "/etc/passwd", "C:\\x", "a\\..\\b", "")) {
            assertThatThrownBy(() -> store.resolve(bad)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(store.exists("../outside")).isFalse();
    }

    @Test
    void typesAreDetectedFromContent() {
        assertThat(FileSignatures.detect(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}).contentType()).isEqualTo("image/jpeg");
        assertThat(FileSignatures.detect("%PDF-1.7".getBytes()).extension()).isEqualTo(".pdf");
        assertThat(FileSignatures.detect("RIFF0000WEBPVP8 ".getBytes()).contentType()).isEqualTo("image/webp");
        assertThat(FileSignatures.detect("MZ\u0090\u0000".getBytes())).isNull();
        assertThat(FileSignatures.detect("<svg/>".getBytes())).isNull();
        assertThat(FileSignatures.safeDisplayName("C:\\fakepath\\..\\report<1>.pdf")).isEqualTo("report_1_.pdf");
        assertThat(FileSignatures.safeDisplayName("../..")).isNull();
    }

    @Test
    void webpDimensionsAreReadFromTheHeader() {
        byte[] lossless = new byte[30];
        System.arraycopy("RIFF\0\0\0\0WEBPVP8L".getBytes(), 0, lossless, 0, 16);
        lossless[20] = 0x2F;
        // width 100 (99 = 0x63), height 50 (49): 14 bits each
        int w = 99, h = 49;
        lossless[21] = (byte) (w & 0xFF);
        lossless[22] = (byte) (((w >> 8) & 0x3F) | ((h & 0x03) << 6));
        lossless[23] = (byte) ((h >> 2) & 0xFF);
        lossless[24] = (byte) ((h >> 10) & 0x0F);
        assertThat(FileSignatures.webp(lossless)).isEqualTo(new FileSignatures.Dimensions(100, 50));
    }

    @Test
    void lowerLevelsInheritAndMayOnlyBeStricter() {
        FileSettings platform = FileSettings.defaults();
        assertThat(platform.maxBytes(SizeGroup.PROFILE_PHOTO)).isEqualTo(5L * 1_048_576);
        assertThat(platform.maxBytes(SizeGroup.MEDICAL_DOCUMENT)).isEqualTo(4L * 1_048_576);

        FileSettings tenant = new FileSettings(null, Map.of(SizeGroup.PROFILE_PHOTO, 3), null, List.of("image/jpeg"),
                null, null, null, null, null, null, null, null, null, null, null, null, null);
        assertThat(tenant.problems(platform, 25L * 1_048_576)).isEmpty();
        FileSettings effective = tenant.over(platform);
        assertThat(effective.maxMegabytes(SizeGroup.PROFILE_PHOTO)).isEqualTo(3);
        assertThat(effective.maxMegabytes(SizeGroup.LOGO)).isEqualTo(4);
        assertThat(effective.allowedImageTypes()).containsExactly("image/jpeg");
        assertThat(effective.thumbnailsEnabled()).isTrue();

        FileSettings looser = new FileSettings(1_000_000L, Map.of(SizeGroup.PROFILE_PHOTO, 4), null, List.of("image/png"),
                null, null, null, null, null, true, null, null, null, null, null, null, null);
        assertThat(looser.problems(effective, 25L * 1_048_576)).containsKeys(
                "megabyteBytes", "maxMegabytes.PROFILE_PHOTO", "allowedImageTypes", "imageProcessing");

        FileSettings overCeiling = new FileSettings(FileSettings.MB, Map.of(SizeGroup.MEDICAL_DOCUMENT, 30), null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null);
        assertThat(overCeiling.problems(null, 25L * 1_048_576)).containsKey("maxMegabytes.MEDICAL_DOCUMENT");
        assertThat(FileSettings.defaults().problems(null, 25L * 1_048_576)).isEmpty();
    }

    @Test
    void hintsDescribeTheRules() {
        FileSettings rules = FileSettings.defaults();
        assertThat(FileService.hint(FileCategory.STAFF_PHOTO, rules)).isEqualTo("JPG, PNG or WebP. Maximum 5 MB.");
        assertThat(FileService.hint(FileCategory.STAFF_DOCUMENT, rules)).isEqualTo("JPG, PNG, WebP or PDF. Maximum 4 MB.");
        assertThat(FileService.hint(FileCategory.HOSPITAL_LOGO, rules)).isEqualTo("JPG, PNG or WebP. Maximum 4 MB.");
    }

    @Test
    void exifOrientationIsReadFromTheJpegHeader() {
        assertThat(FileSignatures.jpegOrientation(exifJpegHead(6, true))).isEqualTo(6);
        assertThat(FileSignatures.jpegOrientation(exifJpegHead(8, false))).isEqualTo(8);
        assertThat(FileSignatures.jpegOrientation(exifJpegHead(1, true))).isEqualTo(1);
        assertThat(FileSignatures.jpegOrientation(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xDA, 0, 2})).isEqualTo(1);
        assertThat(FileSignatures.jpegOrientation("%PDF-1.7".getBytes())).isEqualTo(1);
        assertThat(FileSignatures.jpegOrientation(new byte[0])).isEqualTo(1);
    }

    @Test
    void everyOrientationEndsUpUpright() {
        // A 3 x 2 picture with a red top-left corner. After correction the red pixel must be top-left again.
        int w = 3, h = 2;
        java.awt.image.BufferedImage upright = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        upright.setRGB(0, 0, 0xFF0000);
        upright.setRGB(2, 1, 0x0000FF);
        for (int o = 1; o <= 8; o++) {
            java.awt.image.BufferedImage stored = storedAs(upright, o);
            java.awt.image.BufferedImage fixed = FileStore.oriented(stored, o);
            assertThat(fixed.getWidth()).as("orientation %d width", o).isEqualTo(w);
            assertThat(fixed.getHeight()).as("orientation %d height", o).isEqualTo(h);
            assertThat(fixed.getRGB(0, 0) & 0xFFFFFF).as("orientation %d top-left", o).isEqualTo(0xFF0000);
            assertThat(fixed.getRGB(2, 1) & 0xFFFFFF).as("orientation %d bottom-right", o).isEqualTo(0x0000FF);
        }
    }

    /** What a camera stores for a picture that should display as {@code upright} with the given EXIF orientation. */
    private static java.awt.image.BufferedImage storedAs(java.awt.image.BufferedImage up, int o) {
        int w = up.getWidth(), h = up.getHeight();
        boolean swap = o >= 5;
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(swap ? h : w, swap ? w : h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int sx, sy; // where the upright pixel (x, y) sits in the stored image
                switch (o) {
                    case 2 -> { sx = w - 1 - x; sy = y; }
                    case 3 -> { sx = w - 1 - x; sy = h - 1 - y; }
                    case 4 -> { sx = x; sy = h - 1 - y; }
                    case 5 -> { sx = y; sy = x; }
                    case 6 -> { sx = y; sy = w - 1 - x; }
                    case 7 -> { sx = h - 1 - y; sy = w - 1 - x; }
                    case 8 -> { sx = h - 1 - y; sy = x; }
                    default -> { sx = x; sy = y; }
                }
                out.setRGB(sx, sy, up.getRGB(x, y));
            }
        }
        return out;
    }

    private static byte[] exifJpegHead(int orientation, boolean little) {
        java.io.ByteArrayOutputStream tiff = new java.io.ByteArrayOutputStream();
        if (little) {
            tiff.writeBytes(new byte[] {'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, (byte) orientation, 0, 0, 0, 0, 0, 0, 0});
        } else {
            tiff.writeBytes(new byte[] {'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0});
        }
        byte[] t = tiff.toByteArray();
        int len = 2 + 6 + t.length;
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        b.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, (byte) (len >> 8), (byte) len, 'E', 'x', 'i', 'f', 0, 0});
        b.writeBytes(t);
        b.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xDA, 0, 2});
        return b.toByteArray();
    }
}
