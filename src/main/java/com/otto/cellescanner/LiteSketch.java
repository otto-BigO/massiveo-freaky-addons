package com.otto.cellescanner;

/**
 * The pen. Lines drawn a pixel at a time that are nearly straight and not
 * quite, and that are drawn slightly differently on each of three frames, so
 * the whole window shivers a little the way a Flipnote does when every frame
 * was traced by hand.
 *
 * Nothing here is random: every wobble comes from the seed the caller gives
 * the stroke and the frame number. The same stroke on the same frame is the
 * same pixels, which is what keeps the picture still between two boils.
 */
public final class LiteSketch {

    /** How many different drawings of the window there are. */
    public static final int FRAMES = 3;
    /** How long each one is shown, in milliseconds. About seven a second. */
    public static final long FRAME_MS = 140;

    private LiteSketch() {
    }

    public static int frame(long now) {
        return (int) ((now / FRAME_MS) % FRAMES);
    }

    /** A number from a seed: the same for the same seed, unrelated for the next. */
    static int hash(int a, int b) {
        int h = a * 0x9E3779B1 + b * 0x85EBCA6B;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return h & 0x7FFFFFFF;
    }

    /**
     * A pen line from (x1,y1) to (x2,y2). It strays a pixel to one side here
     * and there, in gentle runs rather than as noise, and now and then the pen
     * presses and the line is two pixels thick for a stretch. A short line is
     * just a line: there is no room in eight pixels for a hand to wander.
     */
    public static void line(LiteCanvas c, int x1, int y1, int x2, int y2, int rgb, int seed, int frame) {
        int dx = x2 - x1, dy = y2 - y1;
        int steps = Math.max(Math.abs(dx), Math.abs(dy));
        if (steps < 9) {
            plain(c, x1, y1, x2, y2, rgb);
            return;
        }
        boolean flat = Math.abs(dx) >= Math.abs(dy); // wander up and down, or side to side
        int s = hash(seed, frame * 7919 + 13);
        int knot = 9 + s % 6; // the hand corrects itself about this often
        for (int i = 0; i <= steps; i++) {
            int px = x1 + Math.round(dx * (float) i / steps);
            int py = y1 + Math.round(dy * (float) i / steps);
            int k = i / knot;
            float t = (i % knot) / (float) knot;
            float a = stray(s, k, steps, knot), b = stray(s, k + 1, steps, knot);
            int off = Math.round(a + (b - a) * t);
            if (flat) {
                py += off;
            } else {
                px += off;
            }
            c.rect(px, py, 1, 1, rgb, LiteCanvas.SOLID);
            if (hash(s, k * 31 + 5) % 9 == 0 && i % knot > 2 && i % knot < knot - 2) {
                c.rect(flat ? px : px + 1, flat ? py + 1 : py, 1, 1, rgb, LiteCanvas.SOLID); // the pen pressed
            }
        }
    }

    /** A straight line of pixels, no wander. For anything too small to wobble and still be read. */
    public static void plain(LiteCanvas c, int x1, int y1, int x2, int y2, int rgb) {
        int dx = x2 - x1, dy = y2 - y1;
        int steps = Math.max(Math.abs(dx), Math.abs(dy));
        for (int i = 0; i <= steps; i++) {
            int px = steps == 0 ? x1 : x1 + Math.round(dx * (float) i / steps);
            int py = steps == 0 ? y1 : y1 + Math.round(dy * (float) i / steps);
            c.rect(px, py, 1, 1, rgb, LiteCanvas.SOLID);
        }
    }

    /** How far off the line the pen is at knot k: nothing at either end, so corners still meet. */
    private static float stray(int s, int k, int steps, int knot) {
        if (k <= 0 || k * knot >= steps) {
            return 0f;
        }
        int r = hash(s, k) % 8;
        return r == 0 ? 0.8f : (r == 1 ? -0.8f : (r == 2 ? 0.5f : (r == 3 ? -0.5f : 0f)));
    }

    /**
     * A box drawn in four strokes. The corners are left a pixel short, the way
     * a box comes out when it is drawn quickly, which also reads as the small
     * rounded corners a Windows 7 control has.
     */
    public static void box(LiteCanvas c, int x, int y, int w, int h, int rgb, int seed, int frame) {
        line(c, x + 1, y, x + w - 2, y, rgb, seed, frame);
        line(c, x + w - 1, y + 1, x + w - 1, y + h - 2, rgb, seed + 1, frame);
        line(c, x + w - 2, y + h - 1, x + 1, y + h - 1, rgb, seed + 2, frame);
        line(c, x, y + h - 2, x, y + 1, rgb, seed + 3, frame);
    }

    /** The same box with its corners rounded a pixel further: for the window itself. */
    public static void roundBox(LiteCanvas c, int x, int y, int w, int h, int rgb, int seed, int frame) {
        line(c, x + 3, y, x + w - 4, y, rgb, seed, frame);
        line(c, x + w - 1, y + 3, x + w - 1, y + h - 4, rgb, seed + 1, frame);
        line(c, x + w - 4, y + h - 1, x + 3, y + h - 1, rgb, seed + 2, frame);
        line(c, x, y + h - 4, x, y + 3, rgb, seed + 3, frame);
        int[][] corner = {{1, 2}, {1, 1}, {2, 1}};
        for (int[] p : corner) {
            c.rect(x + p[0], y + p[1], 1, 1, rgb, LiteCanvas.SOLID);
            c.rect(x + w - 1 - p[0], y + p[1], 1, 1, rgb, LiteCanvas.SOLID);
            c.rect(x + p[0], y + h - 1 - p[1], 1, 1, rgb, LiteCanvas.SOLID);
            c.rect(x + w - 1 - p[0], y + h - 1 - p[1], 1, 1, rgb, LiteCanvas.SOLID);
        }
    }

    /** A squiggle under a heading, the kind drawn in one go without lifting the pen. */
    public static void squiggle(LiteCanvas c, int x, int y, int w, int rgb, int seed, int frame) {
        int s = hash(seed, frame * 131);
        int px = x, py = y;
        for (int i = 0; i < w; i += 4) {
            int ny = y + ((i / 4) % 2 == 0 ? 1 : -1) + (hash(s, i) % 3 == 0 ? 1 : 0);
            int nx = Math.min(x + w, x + i + 4);
            line(c, px, py, nx, ny, rgb, seed + i, frame);
            px = nx;
            py = ny;
        }
    }

    /** Text on a plate of plain paper: the way to put words on top of dithering and still read them. */
    public static void plate(LiteCanvas c, String s, int x, int y, int rgb) {
        int w = c.textWidth(s);
        c.rect(x - 2, y - 2, w + 3, 11, LiteCanvas.PAPER, LiteCanvas.SOLID);
        c.rect(x - 3, y - 1, 1, 9, LiteCanvas.PAPER, LiteCanvas.SOLID);
        c.rect(x + w + 1, y - 1, 1, 9, LiteCanvas.PAPER, LiteCanvas.SOLID);
        c.text(s, x, y, rgb, 1);
    }

    /** Text with a paper edge all round it, so it reads on top of dithering. */
    public static void label(LiteCanvas c, String s, int x, int y, int rgb, int scale) {
        for (int ox = -1; ox <= 1; ox++) {
            for (int oy = -1; oy <= 1; oy++) {
                if (ox != 0 || oy != 0) {
                    c.text(s, x + ox * scale, y + oy * scale, LiteCanvas.PAPER, scale);
                }
            }
        }
        c.text(s, x, y, rgb, scale);
    }
}
