package com.otto.cellescanner;

import java.io.IOException;
import java.util.Arrays;

/**
 * The letters in a .ttf file. The file may come from anybody, so it is read
 * here, where the worst that can happen is that it is turned down, and not by
 * Java's or the computer's own reader. Every place in it is looked up in an
 * array that knows how long it is, and there is an end to everything.
 */
final class Ttf {

    static final String OTHER = "Kun skrifter i en .ttf-fil kan bruges.", BROKEN = "Skriften kan ikke læses.";
    /** What Danish needs on top of the ordinary letters. */
    static final String DANISH = "\u00e6\u00f8\u00e5\u00c6\u00d8\u00c5";
    private static final int POINTS = 20000, DEEP = 5, SIDE = 400;

    private final byte[] b;
    private final int glyf, glyfEnd, loca, hmtx, count, wide, em;
    private final boolean large;
    /** Which drawing each letter has. 0 is none. */
    private final char[] of = new char[65536];
    /** How high a capital letter is, in the units of the file. */
    final int cap;

    Ttf(byte[] file) throws IOException {
        b = file;
        try {
            if (i32(0) != 1 << 16 && !new String(b, 0, 4, "ISO-8859-1").equals("true")) {
                throw new ThemeFile.Bad(OTHER);
            }
            int head = table("head"), maxp = table("maxp"), hhea = table("hhea");
            hmtx = table("hmtx");
            loca = table("loca");
            glyf = table("glyf");
            glyfEnd = glyf + size("glyf");
            em = u16(head + 18);
            large = u16(head + 50) != 0;
            count = u16(maxp + 4);
            wide = u16(hhea + 34);
            if (em < 16 || em > 16384 || count == 0 || wide == 0) {
                throw new ThemeFile.Bad(BROKEN);
            }
            cmap(table("cmap"));
            for (char c = 'a'; c <= 'z'; c++) {
                if (!has(c) || !has((char) (c - 32))) {
                    throw new ThemeFile.Bad(BROKEN);
                }
            }
            Shape h = shape('H');
            cap = h == null ? 0 : Math.round(h.top);
            if (cap < em / 20 || cap > em * 3) {
                throw new ThemeFile.Bad(BROKEN);
            }
        } catch (RuntimeException outside) {
            throw new ThemeFile.Bad(BROKEN);
        }
    }

    private int u8(int at) {
        return b[at] & 255;
    }

    private int u16(int at) {
        return (b[at] & 255) << 8 | b[at + 1] & 255;
    }

    private int i16(int at) {
        return (short) u16(at);
    }

    private int i32(int at) {
        return u16(at) << 16 | u16(at + 2);
    }

    private int find(String name) {
        int n = Math.min(100, u16(4));
        for (int i = 0; i < n; i++) {
            int at = 12 + i * 16;
            if (b[at] == name.charAt(0) && b[at + 1] == name.charAt(1) && b[at + 2] == name.charAt(2) && b[at + 3] == name.charAt(3)) {
                return at;
            }
        }
        return -1;
    }

    private int table(String name) throws IOException {
        int at = find(name);
        if (at < 0) {
            throw new ThemeFile.Bad(name.equals("glyf") || name.equals("loca") ? OTHER : BROKEN);
        }
        int from = i32(at + 8);
        if (from < 0 || from > b.length || size(name) < 0 || size(name) > b.length - from) {
            throw new ThemeFile.Bad(BROKEN);
        }
        return from;
    }

    private int size(String name) {
        return i32(find(name) + 12);
    }

    // ---- which drawing belongs to which letter ---------------------------------------------

    private void cmap(int at) throws IOException {
        int best = -1, how = 0;
        int n = Math.min(100, u16(at + 2));
        for (int i = 0; i < n; i++) {
            int platform = u16(at + 4 + i * 8), kind = u16(at + 6 + i * 8), sub = at + i32(at + 8 + i * 8);
            int format = sub < at || sub + 2 > b.length ? 0 : u16(sub);
            boolean letters = platform == 0 || platform == 3 && (kind == 1 || kind == 10);
            if (letters && (format == 12 || format == 4) && format > how) {
                best = sub;
                how = format;
            }
        }
        if (best < 0) {
            throw new ThemeFile.Bad(BROKEN);
        }
        int left = 300000; // more than any real one has, and they may lie on top of each other
        if (how == 12) {
            int groups = i32(best + 12);
            for (int g = 0; g < groups; g++) {
                int row = best + 16 + g * 12, from = i32(row), to = i32(row + 4), first = i32(row + 8);
                if (from < 0 || from > 65535) {
                    break;
                }
                for (int c = from; c <= to && c < 65536; c++) {
                    put(c, first + c - from);
                    if (--left < 0) {
                        throw new ThemeFile.Bad(BROKEN);
                    }
                }
            }
            return;
        }
        int two = u16(best + 6), ends = best + 14, starts = ends + two + 2, moves = starts + two, offsets = moves + two;
        for (int s = 0; s < two; s += 2) {
            int from = u16(starts + s), to = u16(ends + s), move = u16(moves + s), offset = u16(offsets + s);
            for (int c = from; c <= to && c < 65535; c++) {
                int g = offset == 0 ? c : u16(offsets + s + offset + (c - from) * 2);
                put(c, g == 0 ? 0 : g + move & 65535);
                if (--left < 0) {
                    throw new ThemeFile.Bad(BROKEN);
                }
            }
        }
    }

    private void put(int c, int glyph) {
        if (glyph > 0 && glyph < count) {
            of[c] = (char) glyph;
        }
    }

    boolean has(char c) {
        return of[c] != 0;
    }

    /** How far it is to the next letter, where a capital letter is 1 high. */
    float advance(char c) {
        int a = u16(hmtx + Math.min(of[c], wide - 1) * 4);
        return Math.min(a, em * 4) / (float) cap;
    }

    // ---- the drawing itself --------------------------------------------------------------------

    /** Straight lines round a letter, four numbers for each. */
    private static final class Shape {
        float[] at = new float[256];
        int n, points;
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, top = -Float.MAX_VALUE, low = Float.MAX_VALUE;

        void line(float x0, float y0, float x1, float y1) {
            if (n + 4 > at.length) {
                at = Arrays.copyOf(at, at.length * 2);
            }
            at[n++] = x0;
            at[n++] = y0;
            at[n++] = x1;
            at[n++] = y1;
            left = Math.min(left, Math.min(x0, x1));
            right = Math.max(right, Math.max(x0, x1));
            top = Math.max(top, Math.max(y0, y1));
            low = Math.min(low, Math.min(y0, y1));
        }

        void curve(float x0, float y0, float cx, float cy, float x1, float y1) {
            float fx = x0, fy = y0;
            for (int i = 1; i <= 6; i++) {
                float t = i / 6f, s = 1 - t;
                float x = s * s * x0 + 2 * s * t * cx + t * t * x1, y = s * s * y0 + 2 * s * t * cy + t * t * y1;
                line(fx, fy, x, y);
                fx = x;
                fy = y;
            }
        }
    }

    /** Null when there is nothing to see, as in a space. */
    private Shape shape(char c) throws IOException {
        Shape s = new Shape();
        glyph(of[c], 1, 0, 0, 1, 0, 0, s, 0);
        return s.n == 0 ? null : s;
    }

    private void glyph(int g, float a, float bb, float cc, float d, float dx, float dy, Shape s, int deep) throws IOException {
        if (g >= count || deep > DEEP) {
            throw new ThemeFile.Bad(BROKEN);
        }
        int at = glyf + (large ? i32(loca + g * 4) : u16(loca + g * 2) * 2), end = glyf + (large ? i32(loca + g * 4 + 4) : u16(loca + g * 2 + 2) * 2);
        if (at < glyf || end > glyfEnd || at >= end) {
            return;
        }
        int rings = i16(at), p = at + 10;
        if (rings >= 0) {
            simple(rings, p, a, bb, cc, d, dx, dy, s);
            return;
        }
        for (int more = 1; more != 0; ) {
            int flags = u16(p), part = u16(p + 2);
            float x, y, m0 = 1, m1 = 0, m2 = 0, m3 = 1;
            p += 4;
            if ((flags & 1) != 0) {
                x = i16(p);
                y = i16(p + 2);
                p += 4;
            } else {
                x = b[p];
                y = b[p + 1];
                p += 2;
            }
            if ((flags & 2) == 0) { // two points that should meet, which nobody uses
                x = y = 0;
            }
            if ((flags & 8) != 0) {
                m0 = m3 = i16(p) / 16384f;
                p += 2;
            } else if ((flags & 64) != 0) {
                m0 = i16(p) / 16384f;
                m3 = i16(p + 2) / 16384f;
                p += 4;
            } else if ((flags & 128) != 0) {
                m0 = i16(p) / 16384f;
                m1 = i16(p + 2) / 16384f;
                m2 = i16(p + 4) / 16384f;
                m3 = i16(p + 6) / 16384f;
                p += 8;
            }
            s.points += 20;
            if (s.points > POINTS) {
                throw new ThemeFile.Bad(BROKEN);
            }
            glyph(part, a * m0 + cc * m1, bb * m0 + d * m1, a * m2 + cc * m3, bb * m2 + d * m3, a * x + cc * y + dx, bb * x + d * y + dy, s, deep + 1);
            more = flags & 32;
        }
    }

    private void simple(int rings, int p, float a, float bb, float cc, float d, float dx, float dy, Shape s) throws IOException {
        if (rings == 0) {
            return;
        }
        int n = u16(p + rings * 2 - 2) + 1, ends = p;
        s.points += n;
        if (s.points > POINTS) {
            throw new ThemeFile.Bad(BROKEN);
        }
        p += rings * 2;
        p += 2 + u16(p); // how it is to be bent to fit a coarse screen, which is a program, and is not run
        byte[] flags = new byte[n];
        for (int i = 0; i < n; ) {
            byte f = b[p++];
            int times = (f & 8) != 0 ? u8(p++) + 1 : 1;
            while (times-- > 0 && i < n) {
                flags[i++] = f;
            }
        }
        float[] x = new float[n], y = new float[n];
        int v = 0;
        for (int i = 0; i < n; i++) {
            if ((flags[i] & 2) != 0) {
                v += (flags[i] & 16) != 0 ? u8(p) : -u8(p);
                p++;
            } else if ((flags[i] & 16) == 0) {
                v += i16(p);
                p += 2;
            }
            x[i] = v;
        }
        v = 0;
        for (int i = 0; i < n; i++) {
            if ((flags[i] & 4) != 0) {
                v += (flags[i] & 32) != 0 ? u8(p) : -u8(p);
                p++;
            } else if ((flags[i] & 32) == 0) {
                v += i16(p);
                p += 2;
            }
            y[i] = v;
        }
        for (int i = 0; i < n; i++) {
            float ox = x[i], oy = y[i];
            x[i] = a * ox + cc * oy + dx;
            y[i] = bb * ox + d * oy + dy;
        }
        int first = 0;
        for (int r = 0; r < rings; r++) {
            int last = u16(ends + r * 2);
            if (last >= n) {
                throw new ThemeFile.Bad(BROKEN);
            }
            if (last - first >= 1) {
                ring(flags, x, y, first, last, s);
            }
            first = Math.max(first, last + 1);
        }
    }

    private static void ring(byte[] flags, float[] x, float[] y, int first, int last, Shape s) {
        int n = last - first + 1, from = 0;
        while (from < n && (flags[first + from] & 1) == 0) {
            from++;
        }
        float sx, sy;
        if (from == n) { // only curves: it begins between two of them
            from = 0;
            sx = (x[first] + x[last]) / 2;
            sy = (y[first] + y[last]) / 2;
        } else {
            sx = x[first + from];
            sy = y[first + from];
            from++;
            n--;
        }
        float px = sx, py = sy, cx = 0, cy = 0;
        boolean bent = false;
        for (int i = 0; i < n; i++) {
            int k = first + (from + i) % (last - first + 1);
            if ((flags[k] & 1) != 0) {
                if (bent) {
                    s.curve(px, py, cx, cy, x[k], y[k]);
                } else {
                    s.line(px, py, x[k], y[k]);
                }
                px = x[k];
                py = y[k];
                bent = false;
            } else {
                if (bent) {
                    float mx = (cx + x[k]) / 2, my = (cy + y[k]) / 2;
                    s.curve(px, py, cx, cy, mx, my);
                    px = mx;
                    py = my;
                }
                cx = x[k];
                cy = y[k];
                bent = true;
            }
        }
        if (bent) {
            s.curve(px, py, cx, cy, sx, sy);
        } else {
            s.line(px, py, sx, sy);
        }
    }

    // ---- into pixels -----------------------------------------------------------------------------

    /** How much of each pixel a letter covers. */
    static final class Pixels {
        final int w, h;
        /** Where the first pixel is from where the letter stands: to the right, and up to the top of it. */
        final int left, top;
        final byte[] much;

        Pixels(int w, int h, int left, int top, byte[] much) {
            this.w = w;
            this.h = h;
            this.left = left;
            this.top = top;
            this.much = much;
        }
    }

    /**
     * Null when there is nothing to see.
     *
     * @param high how many pixels a capital letter is, in whole ones so its edges are sharp
     * @param wide the same to the side, which need not be whole
     */
    Pixels draw(char c, float wide, float high) {
        Shape s;
        try {
            s = shape(c);
        } catch (IOException | RuntimeException broken) {
            return null;
        }
        if (s == null) {
            return null;
        }
        float kx = wide / cap, ky = high / cap;
        int left = (int) Math.floor(s.left * kx), top = (int) Math.ceil(s.top * ky);
        int w = (int) Math.ceil(s.right * kx) - left + 1, h = top - (int) Math.floor(s.low * ky) + 1;
        if (!(w > 0 && h > 0 && w <= SIDE && h <= SIDE)) {
            return null;
        }
        float[] a = new float[(w + 2) * h + 2];
        for (int i = 0; i < s.n; i += 4) {
            edge(a, w + 2, h, s.at[i] * kx - left, top - s.at[i + 1] * ky, s.at[i + 2] * kx - left, top - s.at[i + 3] * ky);
        }
        byte[] much = new byte[w * h];
        for (int y = 0; y < h; y++) {
            float sum = 0;
            for (int x = 0; x < w; x++) {
                sum += a[y * (w + 2) + x];
                much[y * w + x] = (byte) Math.round(255 * Math.min(1f, Math.abs(sum)));
            }
        }
        return new Pixels(w, h, left, top, much);
    }

    /** What one line changes about how much is covered from there and to the right. */
    private static void edge(float[] a, int w, int h, float x0, float y0, float x1, float y1) {
        if (y0 == y1) {
            return;
        }
        float way = 1;
        if (y0 > y1) {
            float t = x0;
            x0 = x1;
            x1 = t;
            t = y0;
            y0 = y1;
            y1 = t;
            way = -1;
        }
        float slope = (x1 - x0) / (y1 - y0), x = x0;
        for (int y = Math.max(0, (int) y0); y < Math.min(h, (int) Math.ceil(y1)); y++) {
            float dy = Math.min(y + 1, y1) - Math.max(y, y0), next = x + slope * dy, d = dy * way;
            float l = Math.max(0, Math.min(x, next)), r = Math.min(w - 2, Math.max(x, next));
            int li = (int) l, ri = (int) Math.ceil(r), at = y * w;
            if (ri <= li + 1) {
                float mid = (l + r) / 2 - li;
                a[at + li] += d - d * mid;
                a[at + li + 1] += d * mid;
            } else {
                float s = 1 / (r - l), lf = l - li, first = 0.5f * s * (1 - lf) * (1 - lf), rf = r - ri + 1, end = 0.5f * s * rf * rf;
                a[at + li] += d * first;
                if (ri == li + 2) {
                    a[at + li + 1] += d * (1 - first - end);
                } else {
                    float second = s * (1.5f - lf);
                    a[at + li + 1] += d * (second - first);
                    for (int i = li + 2; i < ri - 1; i++) {
                        a[at + i] += d * s;
                    }
                    a[at + ri - 1] += d * (1 - (second + (ri - li - 3) * s) - end);
                }
                a[at + ri] += d * end;
            }
            x = next;
        }
    }
}
