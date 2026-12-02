package com.tattvamedha.moms.common.pdf;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Unicode fonts the PDF writer may embed for text outside the standard PDF fonts (Indian scripts in patient names,
 * addresses and notes).
 *
 * <p>The list comes from the system property {@code moms.pdf.unicode-fonts} or the environment variable
 * {@code MOMS_PDF_UNICODE_FONTS} (paths separated by ";"), otherwise a default list of fonts that are commonly installed:
 * Nirmala UI on Windows (all Indian scripts) and Noto / FreeFont on Linux. Missing files are skipped. Fonts whose
 * licence bits forbid embedding (OS/2 fsType "restricted") are skipped too.
 *
 * <p>Shaping (conjuncts, vowel-sign reordering) is done by the JDK's OpenType layout engine; the glyph ids it returns
 * are the font's own glyph ids, which is what an embedded CIDFontType2 with Identity mapping needs.
 */
public final class PdfFonts {

    private static final Logger log = LoggerFactory.getLogger(PdfFonts.class);

    static final List<String> DEFAULTS = List.of(
            "C:/Windows/Fonts/Nirmala.ttf", "C:/Windows/Fonts/Nirmala.ttc", "C:/Windows/Fonts/NirmalaS.ttf",
            "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansDevanagari-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansTelugu-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansTamil-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansKannada-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansMalayalam-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansBengali-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansGujarati-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansGurmukhi-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansOriya-Regular.ttf",
            "/usr/share/fonts/truetype/freefont/FreeSerif.ttf",
            "/usr/share/fonts/truetype/freefont/FreeSans.ttf",
            "/Library/Fonts/Arial Unicode.ttf");

    private static volatile List<EmbeddableFont> fonts;
    private static final Map<String, Shaped> CACHE = Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Shaped> e) {
            return size() > 4000;
        }
    });
    private static final FontRenderContext FRC = new FontRenderContext(null, false, true);

    private PdfFonts() {
    }

    /** The usable fonts in priority order (loaded once). */
    public static List<EmbeddableFont> fonts() {
        List<EmbeddableFont> f = fonts;
        if (f == null) {
            synchronized (PdfFonts.class) {
                if (fonts == null) {
                    fonts = load(configured());
                }
                f = fonts;
            }
        }
        return f;
    }

    /** Replaces the font list (tests, or an administrator changing the configuration at runtime). */
    public static synchronized void reload(List<String> paths) {
        fonts = load(paths);
        CACHE.clear();
    }

    static List<String> configured() {
        String v = System.getProperty("moms.pdf.unicode-fonts");
        if (v == null || v.isBlank()) {
            v = System.getenv("MOMS_PDF_UNICODE_FONTS");
        }
        if (v == null || v.isBlank()) {
            return DEFAULTS;
        }
        List<String> out = new ArrayList<>();
        for (String p : v.split(";")) {
            if (!p.isBlank()) {
                out.add(p.trim());
            }
        }
        return out;
    }

    private static List<EmbeddableFont> load(List<String> paths) {
        List<EmbeddableFont> out = new ArrayList<>();
        int n = 0;
        for (String path : paths) {
            File file = new File(path);
            if (!file.isFile()) {
                continue;
            }
            try {
                byte[] bytes = Files.readAllBytes(file.toPath());
                Font[] awt = Font.createFonts(file);
                int[] dirs = tableDirectories(bytes, awt.length);
                for (int i = 0; i < awt.length; i++) {
                    EmbeddableFont ef = EmbeddableFont.parse("U" + (++n), awt[i].deriveFont(1000f), bytes, dirs[i]);
                    if (ef == null) {
                        log.info("PDF font {} (#{}) cannot be embedded (licence or format); skipped", path, i);
                        continue;
                    }
                    out.add(ef);
                    if (path.toLowerCase(Locale.ROOT).endsWith(".ttc")) {
                        break; // the first face of a collection is the regular one (Nirmala UI)
                    }
                }
            } catch (Exception e) {
                log.warn("PDF font {} could not be loaded: {}", path, e.getMessage());
            }
        }
        log.info("PDF Unicode fonts available: {}", out.stream().map(EmbeddableFont::postScriptName).toList());
        return List.copyOf(out);
    }

    /** Offsets of each face's table directory: 0 for a plain font, from the header of a TrueType collection. */
    static int[] tableDirectories(byte[] b, int faces) {
        ByteBuffer buf = ByteBuffer.wrap(b);
        if (b.length > 12 && buf.getInt(0) == 0x74746366) { // 'ttcf'
            int num = buf.getInt(8);
            int[] out = new int[Math.min(num, faces)];
            for (int i = 0; i < out.length; i++) {
                out[i] = buf.getInt(12 + 4 * i);
            }
            return out;
        }
        int[] out = new int[faces];
        return out;
    }

    /** The first font that can display every character of {@code text}, or null. */
    public static EmbeddableFont fontFor(String text) {
        for (EmbeddableFont f : fonts()) {
            if (f.awt().canDisplayUpTo(text) == -1) {
                return f;
            }
        }
        return null;
    }

    /** Glyphs and positions of {@code text} shaped with {@code font}, in 1/1000 em. */
    public static Shaped shape(EmbeddableFont font, String text) {
        String key = font.key() + "\u0000" + text;
        Shaped s = CACHE.get(key);
        if (s != null) {
            return s;
        }
        char[] c = text.toCharArray();
        GlyphVector gv = font.awt().layoutGlyphVector(FRC, c, 0, c.length, Font.LAYOUT_LEFT_TO_RIGHT);
        int n = gv.getNumGlyphs();
        List<Integer> gids = new ArrayList<>();
        List<float[]> pos = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        int[] charIdx = new int[n];
        for (int i = 0; i < n; i++) {
            charIdx[i] = gv.getGlyphCharIndex(i);
        }
        for (int i = 0; i < n; i++) {
            int gid = gv.getGlyphCode(i);
            if (gid >= 0xFFFE || gid < 0) {
                continue; // invisible (e.g. zero-width joiner)
            }
            var p = gv.getGlyphPosition(i);
            int start = charIdx[i];
            int end = c.length;
            boolean firstOfCluster = true;
            for (int j = 0; j < n; j++) {
                if (charIdx[j] > start && charIdx[j] < end) {
                    end = charIdx[j];
                }
                if (j < i && charIdx[j] == start) {
                    firstOfCluster = false;
                }
            }
            gids.add(gid);
            pos.add(new float[]{(float) p.getX(), (float) -p.getY()});
            texts.add(firstOfCluster ? text.substring(start, end) : "");
        }
        float advance = (float) gv.getGlyphPosition(n).getX();
        int[] g = gids.stream().mapToInt(Integer::intValue).toArray();
        s = new Shaped(g, pos.toArray(new float[0][]), texts.toArray(new String[0]), advance);
        CACHE.put(key, s);
        return s;
    }

    /** Shaped text: glyph ids, their x/y offsets and the characters each glyph stands for (for copy/search). */
    public record Shaped(int[] gids, float[][] positions, String[] texts, float advance) {
    }
}
