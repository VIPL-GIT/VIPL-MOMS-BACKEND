package com.tattvamedha.moms.common.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/** Phase 24: Indian-script text is shaped and embedded, or reported as not printable — never turned into "?". */
class PdfWriterUnicodeTest {

    static final String FREE_SERIF = "/usr/share/fonts/truetype/freefont/FreeSerif.ttf";

    @AfterAll
    static void restore() {
        PdfFonts.reload(PdfFonts.configured());
    }

    @Test
    void devanagariIsEmbeddedAsSubsetFont() {
        Assumptions.assumeTrue(new File(FREE_SERIF).isFile(), "FreeSerif not installed");
        PdfFonts.reload(List.of(FREE_SERIF));
        PdfWriter w = new PdfWriter("Hospital", "राजेश कुमार", (p, n) -> "footer");
        w.paragraph("Patient: राजेश कुमार क्षत्रिय");
        byte[] pdf = w.toBytes();
        String raw = new String(pdf, StandardCharsets.ISO_8859_1);
        assertThat(w.hasUnprintableText()).isFalse();
        assertThat(raw).contains("/Subtype /CIDFontType2").contains("/Encoding /Identity-H").contains("/FontFile2")
                .contains("/ToUnicode").contains("+FreeSerif");
        assertThat(raw).doesNotContain("(Patient: ?");
    }

    @Test
    void textNoFontCanShowIsMarkedNotSilentlyReplaced() throws Exception {
        PdfFonts.reload(List.of("/nonexistent/font.ttf"));
        PdfWriter w = new PdfWriter("Hospital", "x", (p, n) -> "footer");
        w.paragraph("Name: తెలుగు");
        String content = contents(w.toBytes());
        assertThat(w.hasUnprintableText()).isTrue();
        assertThat(content).contains("[not printable]").doesNotContain("Name: ?");
    }

    @Test
    void latinOnlyDocumentEmbedsNothing() {
        PdfWriter w = new PdfWriter("Hospital", "Ravi Teja", (p, n) -> "footer");
        w.paragraph("Consultation fee Rs. 500.00 – paid");
        String raw = new String(w.toBytes(), StandardCharsets.ISO_8859_1);
        assertThat(raw).doesNotContain("FontFile2");
        assertThat(PdfWriter.width("abc", false, 10)).isGreaterThan(0);
    }

    @Test
    void subsetKeepsGlyphIdsAndIsSmallerThanTheFont() throws Exception {
        Assumptions.assumeTrue(new File(FREE_SERIF).isFile(), "FreeSerif not installed");
        PdfFonts.reload(List.of(FREE_SERIF));
        EmbeddableFont f = PdfFonts.fonts().get(0);
        PdfFonts.Shaped s = PdfFonts.shape(f, "क्षत्रिय");
        assertThat(s.gids()).isNotEmpty();
        java.util.Set<Integer> gids = new java.util.HashSet<>();
        for (int g : s.gids()) {
            gids.add(g);
        }
        byte[] sub = f.subset(gids);
        assertThat(sub.length).isLessThan((int) new File(FREE_SERIF).length() / 4);
        // The subset parses as a TrueType font with the same number of glyphs (ids unchanged).
        EmbeddableFont again = EmbeddableFont.parse("T", f.awt(), sub, 0);
        assertThat(again).isNotNull();
        assertThat(again.width(s.gids()[0])).isEqualTo(f.width(s.gids()[0]));
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(sub);
        assertThat(b.getInt(0)).isEqualTo(0x00010000);
    }

    /** Decompressed page content streams. */
    static String contents(byte[] pdf) throws Exception {
        String raw = new String(pdf, StandardCharsets.ISO_8859_1);
        StringBuilder out = new StringBuilder();
        int at = 0;
        while ((at = raw.indexOf(">>\nstream\n", at)) >= 0) {
            int start = at + 10;
            int end = raw.indexOf("\nendstream", start);
            java.util.zip.Inflater inf = new java.util.zip.Inflater();
            inf.setInput(pdf, start, end - start);
            byte[] buf = new byte[1 << 16];
            int n = inf.inflate(buf);
            out.append(new String(buf, 0, n, StandardCharsets.ISO_8859_1));
            at = end;
        }
        return out.toString();
    }
}
