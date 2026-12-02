package com.tattvamedha.moms.common.pdf;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;

/**
 * A small A4 PDF writer for clinical and financial documents, built on the JDK only: the build has no PDF library and
 * the documents need nothing beyond text, tables, lines, one logo and page numbers. Phase 23 introduced it in
 * records-service; Phase 24 moved it here so billing documents share it, and added Unicode text.
 *
 * <p>Latin text uses the PDF standard fonts Helvetica / Helvetica-Bold (WinAnsi), so nothing is embedded for it.
 * Text in other scripts (Indian-language names, addresses) is shaped by the JDK's OpenType engine and drawn with an
 * embedded subset of a Unicode TrueType font from {@link PdfFonts} (Nirmala UI on Windows, Noto / FreeFont on Linux).
 * When no installed font can show a piece of text it is printed as {@value #UNPRINTABLE} and
 * {@link #hasUnprintableText()} is true, so the document can say so; characters are never silently replaced by "?".
 *
 * <p>Usage: add blocks top to bottom; pages break by themselves; {@link #toBytes()} writes the file with a header
 * band and "Page x of y" footer on every page, and an optional diagonal watermark (used for drafts).
 */
public final class PdfWriter {

    public static final float PAGE_W = 595.28f;
    public static final float PAGE_H = 841.89f;
    static final float MARGIN = 40f;
    static final float HEADER_H = 26f;
    static final float FOOTER_H = 30f;
    private static final float TOP = PAGE_H - MARGIN - HEADER_H;
    private static final float BOTTOM = MARGIN + FOOTER_H;
    public static final float CONTENT_W = PAGE_W - 2 * MARGIN;

    // Helvetica and Helvetica-Bold advance widths (1/1000 em) for characters 32..126, from the standard AFM metrics.
    private static final int[] HELV = {278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556, 1015, 667, 667, 722, 722, 667, 611,
            778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278,
            469, 556, 333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556, 556, 556, 333, 500, 278,
            556, 500, 722, 500, 500, 500, 334, 260, 334, 584};
    private static final int[] HELV_B = {278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611, 975, 722, 722, 722, 722, 667, 611,
            778, 722, 278, 556, 722, 611, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333,
            584, 556, 333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611, 611, 611, 389, 556, 333,
            611, 556, 778, 556, 556, 500, 389, 280, 389, 584};

    /** Colours used by the documents (RGB 0..1). */
    public static final float[] INK = {0.11f, 0.15f, 0.20f};
    public static final float[] MUTED = {0.38f, 0.44f, 0.50f};
    public static final float[] ACCENT = {0.05f, 0.33f, 0.47f};
    public static final float[] RULE = {0.80f, 0.84f, 0.87f};
    public static final float[] FILL = {0.94f, 0.96f, 0.97f};

    private final List<StringBuilder> pages = new ArrayList<>();
    private StringBuilder page;
    private float y;
    private final String headerLeft;
    private final String headerRight;
    private final BiFunction<Integer, Integer, String> footer;
    private String watermark;
    private byte[] logoJpeg;
    private int logoW;
    private int logoH;
    private final List<float[]> logoPlacements = new ArrayList<>(); // page index, x, y, w, h
    /** Embedded fonts used so far: glyph id -> the characters it stands for (ToUnicode, so text can be copied). */
    private final Map<EmbeddableFont, Map<Integer, String>> used = new LinkedHashMap<>();
    private boolean unprintable;

    /** Printed in place of text no installed font can show. */
    public static final String UNPRINTABLE = "[not printable]";

    /**
     * @param headerLeft  repeated small text at the top left of every page after the first (e.g. hospital name)
     * @param headerRight repeated small text at the top right (e.g. patient name and UHID)
     * @param footer      footer text for (page, pages)
     */
    public PdfWriter(String headerLeft, String headerRight, BiFunction<Integer, Integer, String> footer) {
        this.headerLeft = headerLeft;
        this.headerRight = headerRight;
        this.footer = footer;
        newPage();
    }

    public PdfWriter watermark(String text) {
        this.watermark = text;
        return this;
    }

    // ------------------------------------------------------------------ text measurement

    public static float width(String s, boolean bold, float size) {
        float w = 0;
        for (Run r : runs(s)) {
            if (r.font() != null) {
                w += PdfFonts.shape(r.font(), r.text()).advance() * size / 1000f;
            } else {
                w += standardWidth(r.font() == null && r.unprintable() ? UNPRINTABLE : r.text(), bold, size);
            }
        }
        return w;
    }

    static float standardWidth(String s, boolean bold, float size) {
        float w = 0;
        int[] t = bold ? HELV_B : HELV;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            w += (c >= 32 && c <= 126) ? t[c - 32] : 556;
        }
        return w * size / 1000f;
    }

    /** A piece of text drawn with one font: a standard font (font null), an embedded font, or not printable. */
    record Run(String text, EmbeddableFont font, boolean unprintable) {
    }

    /** Splits text into standard-font runs and runs of other scripts with the embedded font that can show them. */
    static List<Run> runs(String s) {
        List<Run> out = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            boolean std = winAnsi(s.charAt(i)) >= 0;
            int j = i + 1;
            while (j < s.length() && (winAnsi(s.charAt(j)) >= 0) == std) {
                j++;
            }
            String part = s.substring(i, j);
            if (std) {
                out.add(new Run(part, null, false));
            } else {
                EmbeddableFont f = PdfFonts.fontFor(part);
                out.add(f == null ? new Run(part, null, true) : new Run(part, f, false));
            }
            i = j;
        }
        return out;
    }

    /** Lines of {@code text} that fit {@code maxWidth}; explicit line breaks are kept, very long words are cut. */
    public static List<String> wrap(String text, boolean bold, float size, float maxWidth) {
        List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (String para : clean(text).split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (width(candidate, bold, size) <= maxWidth) {
                    line.setLength(0);
                    line.append(candidate);
                    continue;
                }
                if (!line.isEmpty()) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                String w = word;
                while (width(w, bold, size) > maxWidth && w.length() > 1) { // a word longer than the line
                    int cut = w.length();
                    while (cut > 1 && width(w.substring(0, cut), bold, size) > maxWidth) {
                        cut--;
                    }
                    out.add(w.substring(0, cut));
                    w = w.substring(cut);
                }
                line.append(w);
            }
            out.add(line.toString());
        }
        return out;
    }

    /** Normalised text: common punctuation mapped to what the standard fonts have; other scripts are kept as they are. */
    static String clean(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\r' -> { }
                case '\t' -> b.append("    ");
                case '→' -> b.append("->");
                case '←' -> b.append("<-");
                case '₹' -> b.append("Rs.");
                case '≤' -> b.append("<=");
                case '≥' -> b.append(">=");
                case '−' -> b.append('-');
                case ' ' -> b.append(' ');
                default -> {
                    if (c >= 32 || c == '\n') {
                        b.append(c);
                    }
                }
            }
        }
        return b.toString();
    }

    /** WinAnsi code of a character, or -1. */
    static int winAnsi(char c) {
        if (c >= 32 && c <= 126) {
            return c;
        }
        if (c >= 0xA0 && c <= 0xFF) {
            return c;
        }
        return switch (c) {
            case '€' -> 0x80;
            case '‘' -> 0x91;
            case '’' -> 0x92;
            case '“' -> 0x93;
            case '”' -> 0x94;
            case '•' -> 0x95;
            case '–' -> 0x96;
            case '—' -> 0x97;
            case '™' -> 0x99;
            case '…' -> 0x85;
            default -> -1;
        };
    }

    // ------------------------------------------------------------------ page flow

    private void newPage() {
        page = new StringBuilder();
        pages.add(page);
        y = TOP;
    }

    /** Starts a new page when less than {@code needed} points are left. */
    public void ensure(float needed) {
        if (y - needed < BOTTOM) {
            newPage();
        }
    }

    public float remaining() {
        return y - BOTTOM;
    }

    public void space(float h) {
        y -= h;
        if (y < BOTTOM) {
            newPage();
        }
    }

    /** Wrapped text at the current position. */
    public void text(String text, boolean bold, float size, float[] color, float indent) {
        if (text == null || text.isBlank()) {
            return;
        }
        float lead = size * 1.35f;
        for (String line : wrap(text, bold, size, CONTENT_W - indent)) {
            ensure(lead);
            y -= lead;
            drawText(MARGIN + indent, y + size * 0.28f, line, bold, size, color);
        }
    }

    public void paragraph(String text) {
        text(text, false, 9.5f, INK, 0);
        space(3);
    }

    /** A section heading with a rule under it; kept with at least {@code keepWith} points of what follows. */
    public void heading(String text, float keepWith) {
        ensure(26 + keepWith);
        space(8);
        y -= 13;
        drawText(MARGIN, y + 3, clean(text), true, 11f, ACCENT);
        y -= 4;
        line(MARGIN, y, MARGIN + CONTENT_W, y, ACCENT, 0.8f);
        y -= 5;
    }

    public void subheading(String text) {
        ensure(30);
        space(3);
        text(text, true, 9.5f, INK, 0);
        space(1);
    }

    /** Label / value pairs laid out in {@code columns} columns. */
    public void keyValues(List<String[]> pairs, int columns) {
        float colW = CONTENT_W / columns;
        for (int i = 0; i < pairs.size(); i += columns) {
            float rowH = 0;
            List<List<String>> wrapped = new ArrayList<>();
            for (int c = 0; c < columns && i + c < pairs.size(); c++) {
                List<String> v = wrap(nz(pairs.get(i + c)[1]), false, 9f, colW - 8);
                wrapped.add(v);
                rowH = Math.max(rowH, 11 + v.size() * 11.5f);
            }
            ensure(rowH + 2);
            for (int c = 0; c < wrapped.size(); c++) {
                float x = MARGIN + c * colW;
                drawText(x, y - 8, clean(pairs.get(i + c)[0]), false, 7.2f, MUTED);
                float ly = y - 8;
                for (String l : wrapped.get(c)) {
                    ly -= 11.5f;
                    drawText(x, ly + 2, l, false, 9f, INK);
                }
            }
            y -= rowH + 2;
        }
    }

    /**
     * A table with a shaded header row; column widths are fractions of the content width. Rows break across pages and
     * the header repeats on each new page.
     */
    public void table(String[] headers, float[] fractions, List<String[]> rows) {
        table(headers, fractions, rows, null);
    }

    /** A table whose columns marked in {@code rightAligned} (amounts, quantities) are aligned to the right. */
    public void table(String[] headers, float[] fractions, List<String[]> rows, boolean[] rightAligned) {
        float size = 8.4f;
        float lead = 10.6f;
        float[] w = new float[fractions.length];
        for (int i = 0; i < w.length; i++) {
            w[i] = fractions[i] * CONTENT_W;
        }
        ensure(18 + lead * 2);
        tableHeader(headers, w, rightAligned);
        for (String[] row : rows) {
            List<List<String>> cells = new ArrayList<>();
            int lines = 1;
            for (int i = 0; i < w.length; i++) {
                List<String> c = wrap(i < row.length ? nz(row[i]) : "", false, size, w[i] - 6);
                cells.add(c);
                lines = Math.max(lines, c.size());
            }
            float h = lines * lead + 5;
            if (y - h < BOTTOM) {
                newPage();
                tableHeader(headers, w, rightAligned);
            }
            float x = MARGIN;
            for (int i = 0; i < w.length; i++) {
                float ly = y - 3;
                boolean right = rightAligned != null && i < rightAligned.length && rightAligned[i];
                for (String l : cells.get(i)) {
                    ly -= lead;
                    float lx = right ? x + w[i] - 3 - width(l, false, size) : x + 3;
                    drawText(lx, ly + 2.5f, l, false, size, INK);
                }
                x += w[i];
            }
            y -= h;
            line(MARGIN, y, MARGIN + CONTENT_W, y, RULE, 0.5f);
        }
        y -= 4;
    }

    private void tableHeader(String[] headers, float[] w, boolean[] rightAligned) {
        float h = 15;
        rect(MARGIN, y - h, CONTENT_W, h, FILL);
        float x = MARGIN;
        for (int i = 0; i < headers.length; i++) {
            String t = wrap(headers[i], true, 7.6f, w[i] - 6).stream().findFirst().orElse("");
            boolean right = rightAligned != null && i < rightAligned.length && rightAligned[i];
            drawText(right ? x + w[i] - 3 - width(t, true, 7.6f) : x + 3, y - 10.5f, t, true, 7.6f, MUTED);
            x += w[i];
        }
        y -= h;
        line(MARGIN, y, MARGIN + CONTENT_W, y, RULE, 0.6f);
    }

    /** A bulleted list. */
    public void bullets(List<String> items) {
        for (String it : items) {
            List<String> lines = wrap(it, false, 9f, CONTENT_W - 12);
            for (int i = 0; i < lines.size(); i++) {
                ensure(12);
                y -= 12;
                if (i == 0) {
                    drawText(MARGIN + 2, y + 2.5f, "•", false, 9f, MUTED);
                }
                drawText(MARGIN + 12, y + 2.5f, lines.get(i), false, 9f, INK);
            }
        }
        space(3);
    }

    /** A box with a light fill and wrapped text (for notices such as "pending"). */
    public void notice(String text) {
        List<String> lines = wrap(text, false, 8.6f, CONTENT_W - 16);
        float h = lines.size() * 11.5f + 9;
        ensure(h + 4);
        rect(MARGIN, y - h, CONTENT_W, h, new float[]{1f, 0.97f, 0.90f});
        float ly = y - 4;
        for (String l : lines) {
            ly -= 11.5f;
            drawText(MARGIN + 8, ly + 2.5f, l, false, 8.6f, INK);
        }
        y -= h + 4;
    }

    /**
     * The first-page letterhead: logo (optional) at the left, hospital name and contact lines, and a title band.
     */
    public void letterhead(byte[] logo, String name, List<String> lines, String title, String subtitle) {
        float x = MARGIN;
        float top = PAGE_H - MARGIN;
        float logoBox = 46;
        if (logo != null && setLogo(logo)) {
            float scale = Math.min(logoBox / logoW, logoBox / logoH);
            float w = logoW * scale;
            float h = logoH * scale;
            logoPlacements.add(new float[]{pages.size() - 1, MARGIN, top - h, w, h});
            x = MARGIN + w + 12;
        }
        drawText(x, top - 14, clean(nz(name)), true, 14f, INK);
        float ly = top - 14;
        for (String l : lines) {
            if (l == null || l.isBlank()) {
                continue;
            }
            ly -= 10.5f;
            drawText(x, ly, clean(l), false, 8f, MUTED);
        }
        y = Math.min(top - logoBox, ly) - 10;
        rect(MARGIN, y - 26, CONTENT_W, 26, ACCENT);
        drawText(MARGIN + 10, y - 17.5f, clean(title), true, 13f, new float[]{1, 1, 1});
        if (subtitle != null) {
            float sw = width(clean(subtitle), false, 8.5f);
            drawText(MARGIN + CONTENT_W - 10 - sw, y - 16.5f, clean(subtitle), false, 8.5f, new float[]{1, 1, 1});
        }
        y -= 34;
    }

    private boolean setLogo(byte[] image) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(image));
            if (src == null) {
                return false;
            }
            BufferedImage rgb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            g.drawImage(src, 0, 0, null);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(rgb, "jpg", out)) {
                return false;
            }
            logoJpeg = out.toByteArray();
            logoW = rgb.getWidth();
            logoH = rgb.getHeight();
            return true;
        } catch (Exception e) {
            return false; // a broken logo never stops the document
        }
    }

    // ------------------------------------------------------------------ drawing primitives

    private void drawText(float x, float baseline, String s, boolean bold, float size, float[] color) {
        page.append(textOps(x, baseline, s, bold, size, color));
    }

    /** True when some text could not be shown with any installed font (printed as {@value #UNPRINTABLE}). */
    public boolean hasUnprintableText() {
        return unprintable;
    }

    /** Content-stream operators that draw {@code s} starting at (x, baseline), switching fonts per script run. */
    private String textOps(float x, float baseline, String s, boolean bold, float size, float[] color) {
        StringBuilder b = new StringBuilder();
        float cx = x;
        for (Run r : runs(s)) {
            if (r.font() == null) {
                String t = r.unprintable() ? UNPRINTABLE : r.text();
                if (r.unprintable()) {
                    unprintable = true;
                }
                b.append(String.format(Locale.ROOT, "BT /%s %.2f Tf %.3f %.3f %.3f rg %.2f %.2f Td (%s) Tj ET%n",
                        bold ? "F2" : "F1", size, color[0], color[1], color[2], cx, baseline, escape(t)));
                cx += standardWidth(t, bold, size);
                continue;
            }
            PdfFonts.Shaped sh = PdfFonts.shape(r.font(), r.text());
            Map<Integer, String> glyphs = used.computeIfAbsent(r.font(), k -> new LinkedHashMap<>());
            b.append(String.format(Locale.ROOT, "BT /%s %.2f Tf %.3f %.3f %.3f rg", r.font().key(), size, color[0], color[1], color[2]));
            if (bold) { // no bold face embedded: fill and stroke the outline instead
                b.append(String.format(Locale.ROOT, " %.3f %.3f %.3f RG 2 Tr %.3f w", color[0], color[1], color[2], size * 0.035f));
            }
            for (int i = 0; i < sh.gids().length; i++) {
                int gid = sh.gids()[i];
                String text = sh.texts()[i];
                String known = glyphs.get(gid);
                if (known == null || (known.isEmpty() && !text.isEmpty())) {
                    glyphs.put(gid, text);
                }
                b.append(String.format(Locale.ROOT, " 1 0 0 1 %.2f %.2f Tm <%04X> Tj", cx + sh.positions()[i][0] * size / 1000f,
                        baseline + sh.positions()[i][1] * size / 1000f, gid));
            }
            b.append(bold ? " 0 Tr ET\n" : " ET\n");
            cx += sh.advance() * size / 1000f;
        }
        return b.toString();
    }

    private void line(float x1, float y1, float x2, float y2, float[] color, float width) {
        page.append(String.format(Locale.ROOT, "%.3f %.3f %.3f RG %.2f w %.2f %.2f m %.2f %.2f l S%n",
                color[0], color[1], color[2], width, x1, y1, x2, y2));
    }

    private void rect(float x, float yy, float w, float h, float[] color) {
        page.append(String.format(Locale.ROOT, "%.3f %.3f %.3f rg %.2f %.2f %.2f %.2f re f%n", color[0], color[1], color[2], x, yy, w, h));
    }

    private static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int code = winAnsi(c);
            if (code < 0) {
                code = '?';
            }
            if (c == '(' || c == ')' || c == '\\') {
                b.append('\\').append(c);
            } else if (code > 126) {
                b.append(String.format("\\%03o", code));
            } else {
                b.append((char) code);
            }
        }
        return b.toString();
    }

    private static String nz(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    // ------------------------------------------------------------------ file

    public int pageCount() {
        return pages.size();
    }

    /**
     * Writes the PDF: catalog, pages, two standard fonts, embedded subset fonts (if any text needed them), the optional
     * logo and one compressed stream per page.
     */
    public byte[] toBytes() {
        int n = pages.size();
        // Page contents first: the running header and footer may add glyphs of embedded fonts.
        List<String> contents = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            StringBuilder c = new StringBuilder();
            if (watermark != null) {
                float cos = 0.7071f;
                c.append(String.format(Locale.ROOT, "q 0.88 0.90 0.92 rg BT /F2 86 Tf %.4f %.4f %.4f %.4f 120 250 Tm (%s) Tj ET Q%n",
                        cos, cos, -cos, cos, escape(clean(watermark))));
            }
            for (float[] p : logoPlacements) {
                if ((int) p[0] == i) {
                    c.append(String.format(Locale.ROOT, "q %.2f 0 0 %.2f %.2f %.2f cm /Im1 Do Q%n", p[3], p[4], p[1], p[2]));
                }
            }
            c.append(pages.get(i));
            if (i > 0) { // running header from page 2
                c.append(textOps(MARGIN, PAGE_H - MARGIN - 8, clean(nz(headerLeft)), false, 7.5f, MUTED));
                String r = clean(nz(headerRight));
                c.append(textOps(PAGE_W - MARGIN - width(r, false, 7.5f), PAGE_H - MARGIN - 8, r, false, 7.5f, MUTED));
                c.append(String.format(Locale.ROOT, "%.3f %.3f %.3f RG 0.5 w %.2f %.2f m %.2f %.2f l S%n", RULE[0], RULE[1], RULE[2],
                        MARGIN, PAGE_H - MARGIN - 13, PAGE_W - MARGIN, PAGE_H - MARGIN - 13));
            }
            String f = clean(footer.apply(i + 1, n));
            c.append(String.format(Locale.ROOT, "%.3f %.3f %.3f RG 0.5 w %.2f %.2f m %.2f %.2f l S%n", RULE[0], RULE[1], RULE[2],
                    MARGIN, MARGIN + 16, PAGE_W - MARGIN, MARGIN + 16));
            c.append(textOps(MARGIN, MARGIN + 5, f, false, 7.5f, MUTED));
            String pg = "Page " + (i + 1) + " of " + n;
            c.append(textOps(PAGE_W - MARGIN - width(pg, false, 7.5f), MARGIN + 5, pg, false, 7.5f, MUTED));
            contents.add(c.toString());
        }

        List<byte[]> objects = new ArrayList<>();
        objects.add(null); // 1 catalog
        objects.add(null); // 2 pages
        objects.add(ascii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"));      // 3
        objects.add(ascii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")); // 4
        StringBuilder fontRes = new StringBuilder("/F1 3 0 R /F2 4 0 R");
        for (Map.Entry<EmbeddableFont, Map<Integer, String>> e : used.entrySet()) {
            int type0 = embedFont(objects, e.getKey(), e.getValue());
            fontRes.append(" /").append(e.getKey().key()).append(' ').append(type0).append(" 0 R");
        }
        int logoObj = 0;
        if (logoJpeg != null) {
            objects.add(stream("<< /Type /XObject /Subtype /Image /Width " + logoW + " /Height " + logoH
                    + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode", logoJpeg));
            logoObj = objects.size();
        }
        int first = objects.size() + 1;
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) {
            kids.append(first + i * 2).append(" 0 R ");
        }
        objects.set(0, ascii("<< /Type /Catalog /Pages 2 0 R >>"));
        objects.set(1, ascii("<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>"));
        String resources = "<< /Font << " + fontRes + " >>" + (logoObj > 0 ? " /XObject << /Im1 " + logoObj + " 0 R >>" : "") + " >>";
        for (int i = 0; i < n; i++) {
            objects.add(ascii("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + PAGE_W + " " + PAGE_H + "] /Resources " + resources
                    + " /Contents " + (first + i * 2 + 1) + " 0 R >>"));
            objects.add(stream("<< /Filter /FlateDecode", deflate(contents.get(i).getBytes(StandardCharsets.ISO_8859_1))));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, "%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n");
        long[] offsets = new long[objects.size()];
        for (int i = 0; i < objects.size(); i++) {
            offsets[i] = out.size();
            write(out, (i + 1) + " 0 obj\n");
            out.writeBytes(objects.get(i));
            write(out, "\nendobj\n");
        }
        long xref = out.size();
        StringBuilder x = new StringBuilder("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n");
        for (long o : offsets) {
            x.append(String.format("%010d 00000 n \n", o));
        }
        x.append("trailer\n<< /Size ").append(objects.size() + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        write(out, x.toString());
        return out.toByteArray();
    }

    /** Adds the five objects of an embedded subset font and returns the number of its Type0 font object. */
    private static int embedFont(List<byte[]> objects, EmbeddableFont f, Map<Integer, String> glyphs) {
        String tag = subsetTag(glyphs.keySet());
        String name = tag + "+" + f.postScriptName();
        byte[] file = f.subset(glyphs.keySet());
        objects.add(stream("<< /Filter /FlateDecode /Length1 " + file.length, deflate(file)));
        int fontFile = objects.size();
        int[] bb = f.bbox1000();
        objects.add(ascii("<< /Type /FontDescriptor /FontName /" + name + " /Flags 32 /FontBBox [" + bb[0] + " " + bb[1] + " " + bb[2]
                + " " + bb[3] + "] /ItalicAngle 0 /Ascent " + f.ascent1000() + " /Descent " + f.descent1000() + " /CapHeight "
                + f.ascent1000() + " /StemV 80 /FontFile2 " + fontFile + " 0 R >>"));
        int descriptor = objects.size();
        StringBuilder w = new StringBuilder();
        for (int gid : new java.util.TreeSet<>(glyphs.keySet())) {
            w.append(gid).append(" [").append(f.width(gid)).append("] ");
        }
        objects.add(ascii("<< /Type /Font /Subtype /CIDFontType2 /BaseFont /" + name
                + " /CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /FontDescriptor " + descriptor
                + " 0 R /DW 1000 /W [" + w + "] /CIDToGIDMap /Identity >>"));
        int cid = objects.size();
        objects.add(stream("<< /Filter /FlateDecode", deflate(toUnicode(glyphs).getBytes(StandardCharsets.ISO_8859_1))));
        int toUnicode = objects.size();
        objects.add(ascii("<< /Type /Font /Subtype /Type0 /BaseFont /" + name + " /Encoding /Identity-H /DescendantFonts [" + cid
                + " 0 R] /ToUnicode " + toUnicode + " 0 R >>"));
        return objects.size();
    }

    private static String subsetTag(java.util.Set<Integer> gids) {
        long h = 1125899906842597L;
        for (int g : new java.util.TreeSet<>(gids)) {
            h = 31 * h + g;
        }
        StringBuilder t = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            t.append((char) ('A' + Math.floorMod(h >> (i * 5), 26)));
        }
        return t.toString();
    }

    private static String toUnicode(Map<Integer, String> glyphs) {
        List<String> entries = new ArrayList<>();
        for (Map.Entry<Integer, String> e : new java.util.TreeMap<>(glyphs).entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) {
                continue;
            }
            StringBuilder hex = new StringBuilder();
            for (char c : e.getValue().toCharArray()) {
                hex.append(String.format("%04X", (int) c));
            }
            entries.add(String.format("<%04X> <%s>", e.getKey(), hex));
        }
        StringBuilder b = new StringBuilder("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n"
                + "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n/CMapName /Adobe-Identity-UCS def\n"
                + "/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n");
        for (int i = 0; i < entries.size(); i += 100) {
            List<String> chunk = entries.subList(i, Math.min(entries.size(), i + 100));
            b.append(chunk.size()).append(" beginbfchar\n");
            for (String c : chunk) {
                b.append(c).append('\n');
            }
            b.append("endbfchar\n");
        }
        b.append("endcmap\nCMapName currentdict /CMapName exch defineresource pop\nend\nend\n");
        return b.toString();
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static byte[] stream(String dictStart, byte[] data) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.writeBytes(ascii(dictStart + " /Length " + data.length + " >>\nstream\n"));
        b.writeBytes(data);
        b.writeBytes(ascii("\nendstream"));
        return b.toByteArray();
    }

    private static byte[] deflate(byte[] data) {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(data);
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        while (!d.finished()) {
            out.write(buf, 0, d.deflate(buf));
        }
        d.end();
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String s) {
        out.writeBytes(s.getBytes(StandardCharsets.ISO_8859_1));
    }
}
