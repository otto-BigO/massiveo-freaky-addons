package com.otto.cellescanner;

/** A picture that is ready to be drawn. Never changed once it is made: the texture for it is remembered by which one it is. */
final class Img {

    final int w, h;
    final int[] argb;
    /** Evened out between the pixels, as a photo wants and a drawn icon does not. */
    final boolean smooth;

    Img(int w, int h, int[] argb, boolean smooth) {
        this.w = w;
        this.h = h;
        this.argb = argb;
        this.smooth = smooth;
    }

    int at(float x, float y) {
        return argb[Math.max(0, Math.min(h - 1, (int) y)) * w + Math.max(0, Math.min(w - 1, (int) x))];
    }

    /** One colour seen through another. */
    static int times(int a, int b) {
        int out = 0;
        for (int s = 0; s < 32; s += 8) {
            out |= Math.round((a >>> s & 255) * (b >>> s & 255) / 255f) << s;
        }
        return out;
    }

    /** Made to this size. Each new pixel is all of what it covers, so nothing is lost when it gets smaller. */
    Img sized(int tw, int th) {
        if (tw == w && th == h) {
            return this;
        }
        int[] out = new int[tw * th];
        for (int y = 0; y < th; y++) {
            int y0 = (int) ((long) y * h / th), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * h / th));
            for (int x = 0; x < tw; x++) {
                int x0 = (int) ((long) x * w / tw), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * w / tw));
                out[y * tw + x] = average(x0, y0, x1, y1);
            }
        }
        return new Img(tw, th, out, smooth);
    }

    private int average(int x0, int y0, int x1, int y1) {
        long a = 0, r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = y0; y < Math.min(h, y1); y++) {
            for (int x = x0; x < Math.min(w, x1); x++) {
                int p = argb[y * w + x], pa = p >>> 24;
                a += pa;
                r += (p >> 16 & 255) * pa; // what cannot be seen has no say in the colour
                g += (p >> 8 & 255) * pa;
                b += (p & 255) * pa;
                n++;
            }
        }
        if (a == 0 || n == 0) {
            return 0;
        }
        return (int) (a / n) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
    }

    /** Out of focus. It is made small first, which cannot be seen afterwards and takes no time. @param much 1 to 20 */
    Img blurred(int much) {
        float k = Math.min(1f, 240f / Math.max(w, h));
        Img s = sized(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
        int[] a = s.argb.clone(), b = new int[a.length];
        int r = Math.max(1, Math.round(much * Math.max(s.w, s.h) / 480f));
        for (int i = 0; i < 3; i++) {
            soften(a, b, s.w, s.h, r);
            soften(b, a, s.h, s.w, r);
        }
        return new Img(s.w, s.h, a, true);
    }

    /** Along the lines, and written down on its side, so twice does both ways. */
    private static void soften(int[] from, int[] to, int w, int h, int r) {
        for (int y = 0; y < h; y++) {
            int a = 0, red = 0, g = 0, b = 0;
            for (int x = -r; x < w + r; x++) {
                int in = from[y * w + Math.max(0, Math.min(w - 1, x + r))];
                a += in >>> 24;
                red += in >> 16 & 255;
                g += in >> 8 & 255;
                b += in & 255;
                if (x > r) {
                    int out = from[y * w + Math.max(0, Math.min(w - 1, x - r - 1))];
                    a -= out >>> 24;
                    red -= out >> 16 & 255;
                    g -= out >> 8 & 255;
                    b -= out & 255;
                }
                if (x == -r) { // the first time all of it is the pixel at the edge
                    int e = from[y * w], n = 2 * r;
                    a = (e >>> 24) * n + (in >>> 24);
                    red = (e >> 16 & 255) * n + (in >> 16 & 255);
                    g = (e >> 8 & 255) * n + (in >> 8 & 255);
                    b = (e & 255) * n + (in & 255);
                } else if (x <= r) {
                    int e = from[y * w];
                    a -= e >>> 24;
                    red -= e >> 16 & 255;
                    g -= e >> 8 & 255;
                    b -= e & 255;
                }
                if (x >= 0 && x < w) {
                    int n = 2 * r + 1;
                    to[x * h + y] = a / n << 24 | red / n << 16 | g / n << 8 | b / n;
                }
            }
        }
    }
}
