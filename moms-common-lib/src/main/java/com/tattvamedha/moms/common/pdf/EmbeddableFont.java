package com.tattvamedha.moms.common.pdf;

import java.awt.Font;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A TrueType font (glyf outlines) that can be embedded in a PDF as a subset: the metrics the PDF needs and a
 * subsetter that keeps glyph ids unchanged (so Identity CID-to-GID mapping works) and drops the outlines of every
 * glyph that is not used.
 */
public final class EmbeddableFont {

    private static final String[] KEEP = {"head", "hhea", "hmtx", "maxp", "loca", "glyf", "cvt ", "fpgm", "prep"};

    private final String key;
    private final Font awt;
    private final byte[] file;
    private final Map<String, int[]> tables; // tag -> {offset, length}
    private final int unitsPerEm;
    private final int[] bbox;
    private final int ascent;
    private final int descent;
    private final int[] advances;
    private final boolean longLoca;
    private final int numGlyphs;
    private final String postScriptName;

    private EmbeddableFont(String key, Font awt, byte[] file, Map<String, int[]> tables) {
        this.key = key;
        this.awt = awt;
        this.file = file;
        this.tables = tables;
        ByteBuffer b = ByteBuffer.wrap(file);
        int head = tables.get("head")[0];
        unitsPerEm = b.getShort(head + 18) & 0xFFFF;
        bbox = new int[]{b.getShort(head + 36), b.getShort(head + 38), b.getShort(head + 40), b.getShort(head + 42)};
        longLoca = b.getShort(head + 50) == 1;
        int hhea = tables.get("hhea")[0];
        ascent = b.getShort(hhea + 4);
        descent = b.getShort(hhea + 6);
        int numberOfHMetrics = b.getShort(hhea + 34) & 0xFFFF;
        numGlyphs = b.getShort(tables.get("maxp")[0] + 4) & 0xFFFF;
        advances = new int[numGlyphs];
        int hmtx = tables.get("hmtx")[0];
        int last = 0;
        for (int i = 0; i < numGlyphs; i++) {
            if (i < numberOfHMetrics) {
                last = b.getShort(hmtx + 4 * i) & 0xFFFF;
            }
            advances[i] = last;
        }
        String ps = awt.getPSName() == null ? "UnicodeFont" : awt.getPSName();
        postScriptName = ps.replaceAll("[^A-Za-z0-9-]", "");
    }

    /** Null when the font has no TrueType outlines or its licence bits forbid embedding. */
    static EmbeddableFont parse(String key, Font awt, byte[] file, int directory) {
        ByteBuffer b = ByteBuffer.wrap(file);
        int count = b.getShort(directory + 4) & 0xFFFF;
        Map<String, int[]> t = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            int rec = directory + 12 + 16 * i;
            byte[] tag = new byte[4];
            b.get(rec, tag);
            t.put(new String(tag, java.nio.charset.StandardCharsets.ISO_8859_1), new int[]{b.getInt(rec + 8), b.getInt(rec + 12)});
        }
        for (String need : new String[]{"head", "hhea", "hmtx", "maxp", "loca", "glyf"}) {
            if (!t.containsKey(need)) {
                return null; // CFF-flavoured OpenType: not supported by this writer
            }
        }
        int[] os2 = t.get("OS/2");
        if (os2 != null) {
            int fsType = b.getShort(os2[0] + 8) & 0xFFFF;
            if ((fsType & 0x000F) == 0x0002) {
                return null; // restricted licence embedding
            }
        }
        return new EmbeddableFont(key, awt, file, t);
    }

    public String key() {
        return key;
    }

    public Font awt() {
        return awt;
    }

    public String postScriptName() {
        return postScriptName;
    }

    /** Advance width of a glyph in 1/1000 em. */
    public int width(int gid) {
        return gid < advances.length ? Math.round(advances[gid] * 1000f / unitsPerEm) : 1000;
    }

    public int[] bbox1000() {
        return new int[]{scale(bbox[0]), scale(bbox[1]), scale(bbox[2]), scale(bbox[3])};
    }

    public int ascent1000() {
        return scale(ascent);
    }

    public int descent1000() {
        return scale(descent);
    }

    private int scale(int v) {
        return Math.round(v * 1000f / unitsPerEm);
    }

    // ------------------------------------------------------------------ subsetting

    /**
     * A standalone TrueType file with the same glyph ids, containing outlines only for {@code used} (plus glyph 0 and
     * the components of composite glyphs).
     */
    public byte[] subset(Set<Integer> used) {
        ByteBuffer b = ByteBuffer.wrap(file);
        TreeSet<Integer> keep = new TreeSet<>(used);
        keep.add(0);
        int glyf = tables.get("glyf")[0];
        Deque<Integer> todo = new ArrayDeque<>(keep);
        while (!todo.isEmpty()) { // composite glyphs need their components
            int g = todo.pop();
            int[] r = glyphRange(b, g);
            if (r[1] - r[0] < 10 || b.getShort(glyf + r[0]) >= 0) {
                continue;
            }
            int p = glyf + r[0] + 10;
            while (true) {
                int flags = b.getShort(p) & 0xFFFF;
                int comp = b.getShort(p + 2) & 0xFFFF;
                if (keep.add(comp)) {
                    todo.push(comp);
                }
                p += 4 + ((flags & 0x0001) != 0 ? 4 : 2);
                if ((flags & 0x0008) != 0) {
                    p += 2;
                } else if ((flags & 0x0040) != 0) {
                    p += 4;
                } else if ((flags & 0x0080) != 0) {
                    p += 8;
                }
                if ((flags & 0x0020) == 0) {
                    break;
                }
            }
        }
        ByteArrayOutputStream newGlyf = new ByteArrayOutputStream();
        int[] newLoca = new int[numGlyphs + 1];
        for (int g = 0; g < numGlyphs; g++) {
            newLoca[g] = newGlyf.size();
            if (keep.contains(g)) {
                int[] r = glyphRange(b, g);
                newGlyf.write(file, glyf + r[0], r[1] - r[0]);
                while (newGlyf.size() % 4 != 0) {
                    newGlyf.write(0);
                }
            }
        }
        newLoca[numGlyphs] = newGlyf.size();
        ByteBuffer loca = ByteBuffer.allocate((numGlyphs + 1) * 4);
        for (int v : newLoca) {
            loca.putInt(v); // always long format in the subset
        }

        Map<String, byte[]> out = new TreeMap<>();
        for (String tag : KEEP) {
            int[] r = tables.get(tag);
            if (r == null) {
                continue;
            }
            byte[] data = switch (tag) {
                case "glyf" -> newGlyf.toByteArray();
                case "loca" -> loca.array();
                default -> java.util.Arrays.copyOfRange(file, r[0], r[0] + r[1]);
            };
            if (tag.equals("head")) {
                ByteBuffer h = ByteBuffer.wrap(data);
                h.putInt(8, 0);          // checkSumAdjustment, set below
                h.putShort(50, (short) 1); // indexToLocFormat: long
            }
            out.put(tag, data);
        }
        return assemble(out);
    }

    /** Start and end of a glyph's data inside 'glyf'. */
    private int[] glyphRange(ByteBuffer b, int g) {
        int loca = tables.get("loca")[0];
        if (g + 1 > numGlyphs) {
            return new int[]{0, 0};
        }
        if (longLoca) {
            return new int[]{b.getInt(loca + 4 * g), b.getInt(loca + 4 * g + 4)};
        }
        return new int[]{(b.getShort(loca + 2 * g) & 0xFFFF) * 2, (b.getShort(loca + 2 * g + 2) & 0xFFFF) * 2};
    }

    private static byte[] assemble(Map<String, byte[]> t) {
        int n = t.size();
        int searchRange = Integer.highestOneBit(n) * 16;
        int entrySelector = Integer.numberOfTrailingZeros(Integer.highestOneBit(n));
        int offset = 12 + 16 * n;
        ByteBuffer dir = ByteBuffer.allocate(offset);
        dir.putInt(0x00010000).putShort((short) n).putShort((short) searchRange).putShort((short) entrySelector)
                .putShort((short) (n * 16 - searchRange));
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        int headAt = -1;
        for (Map.Entry<String, byte[]> e : t.entrySet()) {
            byte[] data = e.getValue();
            if (e.getKey().equals("head")) {
                headAt = offset + body.size();
            }
            dir.put(e.getKey().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            dir.putInt(checksum(data)).putInt(offset + body.size()).putInt(data.length);
            body.writeBytes(data);
            while (body.size() % 4 != 0) {
                body.write(0);
            }
        }
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.writeBytes(dir.array());
        all.writeBytes(body.toByteArray());
        byte[] font = all.toByteArray();
        if (headAt >= 0) {
            ByteBuffer.wrap(font).putInt(headAt + 8, (int) (0xB1B0AFBAL - (checksum(font) & 0xFFFFFFFFL)));
        }
        return font;
    }

    private static int checksum(byte[] d) {
        long sum = 0;
        for (int i = 0; i < d.length; i += 4) {
            long v = 0;
            for (int j = 0; j < 4; j++) {
                v = (v << 8) | (i + j < d.length ? d[i + j] & 0xFF : 0);
            }
            sum += v;
        }
        return (int) sum;
    }
}
