package com.otto.cellescanner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * The letters of a theme: how wide each is, and what one looks like in pixels.
 * They take up about as much room as the game's own, so everything that has been
 * put somewhere fits as it did. Nothing from the game in here.
 */
final class Letters {

    /** The one letters are put down with. */
    interface Pen {
        /**
         * @param x from where the text begins
         * @param own false when the font does not have it, and the game's own has to do
         */
        void letter(char c, float x, float wide, boolean own, boolean bold, boolean slanted, int rgb);

        /** A line under, or through, what is written. */
        void line(float x, float wide, boolean under, int rgb);
    }

    /** The game's own, for a letter this does not have. */
    interface Spare {
        int width(char c);
    }

    /** A capital letter in the game's own is this high, and stands this far down. */
    static final float HIGH = 7f;
    /** What a small letter takes up in the game's own, on average. A font that is wider is made smaller. */
    private static final float WIDE = 5.6f;
    /** The sixteen colours there are codes for, and what a black one is. */
    private static final int[] CODES = new int[16];

    static {
        for (int i = 0; i < 16; i++) {
            int all = (i >> 3 & 1) * 85, r = (i >> 2 & 1) * 170 + all + (i == 6 ? 85 : 0), g = (i >> 1 & 1) * 170 + all, b = (i & 1) * 170 + all;
            CODES[i] = r << 16 | g << 8 | b;
        }
    }

    private static final Map<Feel.Font, Ttf> OURS = new HashMap<Feel.Font, Ttf>();
    private static volatile Letters last;

    private final Object of;
    private final int size;
    final Ttf ttf;
    /** How high a capital letter is. */
    final float high;
    private final float[] wide = new float[65536];
    private final Map<Integer, Map<Character, Ttf.Pixels>> drawn = new HashMap<Integer, Map<Character, Ttf.Pixels>>();

    private Letters(Object of, int size, Ttf ttf) {
        this.of = of;
        this.size = size;
        this.ttf = ttf;
        float all = 0;
        for (char c = 'a'; c <= 'z'; c++) {
            all += ttf.advance(c);
        }
        high = Math.min(HIGH, WIDE / Math.max(0.1f, all / 26)) * size / 100f;
        Arrays.fill(wide, -1);
    }

    /** Those of this theme. Null when they are the game's own, or are still being read. */
    static Letters of(Feel f) {
        if (f.font == Feel.Font.GAME) {
            return null;
        }
        Object of = f.font == Feel.Font.OWN ? f.file : f.font;
        int size = f.get(Feel.N.FONT_SIZE);
        Letters l = last;
        if (l != null && l.size == size && l.of.equals(of)) {
            return l;
        }
        Ttf t = f.font == Feel.Font.OWN ? Extras.font(f.file) : ours(f.font);
        if (t == null) {
            return null;
        }
        return last = new Letters(of, size, t);
    }

    private static Ttf ours(Feel.Font f) {
        synchronized (OURS) {
            if (!OURS.containsKey(f)) {
                Ttf t = null;
                try {
                    InputStream in = Letters.class.getResourceAsStream("/assets/cellescanner/fonts/" + f.id + ".ttf");
                    try {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] b = new byte[16384];
                        for (int n = in.read(b); n >= 0; n = in.read(b)) {
                            out.write(b, 0, n);
                        }
                        t = new Ttf(out.toByteArray());
                    } finally {
                        in.close();
                    }
                } catch (IOException | RuntimeException e) {
                    System.err.println("[CelleScanner] No letters: " + f + ": " + e);
                }
                OURS.put(f, t);
            }
            return OURS.get(f);
        }
    }

    boolean has(char c) {
        return ttf.has(c);
    }

    float wide(char c, Spare spare) {
        if (wide[c] < 0) {
            wide[c] = has(c) ? ttf.advance(c) * high : Math.max(0, spare.width(c));
        }
        return wide[c];
    }

    int width(String s, Spare spare) {
        return (int) Math.ceil(write(s, 0, spare, null) - 0.05f);
    }

    static int code(char c) {
        int i = "0123456789abcdef".indexOf(Character.toLowerCase(c));
        return i < 0 ? -1 : CODES[i];
    }

    /** Goes through a text the way the game does, with its codes for colours and the rest. @return how wide it came out */
    float write(String s, int rgb, Spare spare, Pen pen) {
        float x = 0;
        int now = rgb;
        boolean bold = false, slanted = false, under = false, through = false, odd = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00a7') {
                if (++i >= s.length()) {
                    break;
                }
                char how = Character.toLowerCase(s.charAt(i));
                int colour = code(how);
                switch (how) {
                    case 'k': odd = true; break;
                    case 'l': bold = true; break;
                    case 'm': through = true; break;
                    case 'n': under = true; break;
                    case 'o': slanted = true; break;
                    default:
                        bold = slanted = under = through = odd = false;
                        now = colour < 0 ? rgb : colour;
                }
                continue;
            }
            float w = wide(c, spare) + (bold ? 1 : 0);
            if (pen != null) {
                if (c > ' ' && c != '\u00a0') {
                    char shown = odd && has(c) ? (char) ('a' + (int) (Math.random() * 26)) : c;
                    pen.letter(shown, x, w, has(shown), bold, slanted, now);
                }
                if (under || through) {
                    pen.line(x, w, !through, now);
                    if (under && through) {
                        pen.line(x, w, true, now);
                    }
                }
            }
            x += w;
        }
        return x;
    }

    /** How high a capital letter is at this many pixels to one of the window's: a whole number of them. */
    int pixels(float scale) {
        return Math.max(1, Math.round(high * scale));
    }

    /** Null when there is nothing to see. Kept, so it is only made once. */
    synchronized Ttf.Pixels draw(char c, float scale) {
        int key = Math.round(scale * 64);
        Map<Character, Ttf.Pixels> all = drawn.get(key);
        if (all == null) {
            if (drawn.size() > 12) {
                drawn.clear();
            }
            drawn.put(key, all = new HashMap<Character, Ttf.Pixels>());
        }
        if (!all.containsKey(c)) {
            all.put(c, ttf.draw(c, high * scale, pixels(scale)));
        }
        return all.get(c);
    }

    /** How far down the letters stand, so small and large ones have their middle where the game's have theirs. */
    float base() {
        return HIGH / 2 + high / 2;
    }
}
