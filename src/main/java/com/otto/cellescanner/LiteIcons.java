package com.otto.cellescanner;

/**
 * The pictures in the Lite window. Each is a handful of triangles on a 16 by
 * 16 grid, shaded by how densely they are dotted, with a pen line round the
 * outside: low poly, because that is what a picture made of a few flat facets
 * is, and because it survives being drawn three times its size in the corner
 * of the window. The outlines are drawn with the same shivering pen as the
 * rest (LiteSketch).
 */
public final class LiteIcons {

    public static final int SCANNER = 0, PICKAXE = 1, FAST = 2, FISH = 3, CRATE = 4, SPROUT = 5, CLOCK = 6;

    private static final int P = LiteCanvas.PAPER, K = LiteCanvas.INK, B = LiteCanvas.BLUE, R = LiteCanvas.RED;
    private static final int Q = LiteCanvas.QUARTER, H = LiteCanvas.HALF, M = LiteCanvas.MOST, S = LiteCanvas.SOLID;

    /** Facets: x1,y1, x2,y2, x3,y3, colour, tone. */
    private static final float[][][] FACETS = new float[7][][];
    /** Pen strokes: colour, then the points of one unbroken line. */
    private static final float[][][] STROKES = new float[7][][];

    private LiteIcons() {
    }

    static {
        // A barred cell window with a magnifying glass over one corner.
        FACETS[SCANNER] = new float[][] {
                {1, 1, 11, 1, 1, 12, P, S}, {11, 1, 11, 12, 1, 12, P, S},
                {7, 9, 9, 6, 12, 6, B, Q}, {7, 9, 12, 6, 14, 9, B, H},
                {7, 9, 14, 9, 12, 12, B, M}, {7, 9, 12, 12, 9, 12, B, H},
        };
        STROKES[SCANNER] = new float[][] {
                {K, 1, 1, 11, 1}, {K, 11, 1, 11, 5}, {K, 1, 1, 1, 12}, {K, 1, 12, 6, 12},
                {K, 4, 1, 4, 12}, {K, 5, 1, 5, 12}, {K, 8, 1, 8, 5},
                {K, 7, 9, 9, 6, 12, 6, 14, 9, 12, 12, 9, 12, 7, 9},
                {R, 12, 12, 15, 15}, {R, 13, 12, 16, 15}, {R, 12, 13, 15, 16},
        };

        // A pickaxe: the head is an arc of six facets, light on the upper side.
        float[][] head = {
                {3, 5, 8, 2, 8, 5, B, M}, {8, 2, 12, 4, 8, 5, B, S}, {12, 4, 11, 7, 8, 5, B, H},
                {12, 4, 14, 8, 11, 7, B, S}, {14, 8, 12, 10, 11, 7, B, M}, {14, 8, 13, 13, 12, 10, B, H},
        };
        float[][] shaft = {{2, 13, 10, 6, 11, 7, K, H}, {2, 13, 11, 7, 3, 14, K, Q}};
        FACETS[PICKAXE] = join(shaft, head);
        STROKES[PICKAXE] = new float[][] {
                {K, 3, 5, 8, 2, 12, 4, 14, 8, 13, 13, 12, 10, 11, 7, 8, 5, 3, 5},
                {K, 2, 13, 10, 6}, {K, 3, 14, 11, 7}, {K, 2, 13, 3, 14},
        };

        // The same pickaxe in red, going fast.
        FACETS[FAST] = join(shaft, recolour(head, R));
        STROKES[FAST] = new float[][] {
                {K, 3, 5, 8, 2, 12, 4, 14, 8, 13, 13, 12, 10, 11, 7, 8, 5, 3, 5},
                {K, 2, 13, 10, 6}, {K, 3, 14, 11, 7}, {K, 2, 13, 3, 14},
                {R, 0, 8, 4, 8}, {R, 0, 10, 3, 10}, {R, 5, 12, 8, 12}, {R, 6, 14, 10, 14},
        };

        // A fish, nose to the left.
        FACETS[FISH] = new float[][] {
                {1, 8, 6, 4, 6, 8, B, Q}, {1, 8, 6, 8, 6, 12, B, H},
                {6, 4, 10, 6, 6, 8, B, H}, {6, 8, 10, 6, 11, 8, B, M},
                {6, 8, 11, 8, 10, 10, B, S}, {6, 8, 10, 10, 6, 12, B, M},
                {11, 8, 15, 4, 15, 8, R, S}, {11, 8, 15, 8, 15, 12, R, H},
        };
        STROKES[FISH] = new float[][] {
                {K, 1, 8, 6, 4, 10, 6, 11, 8, 15, 4, 15, 12, 11, 8, 10, 10, 6, 12, 1, 8},
                {K, 4, 7, 4, 7},
        };

        // A crate seen from a corner: light on top, darkest on the right.
        FACETS[CRATE] = new float[][] {
                {8, 2, 14, 5, 8, 8, B, Q}, {8, 2, 8, 8, 2, 5, P, S},
                {2, 5, 8, 8, 8, 14, B, H}, {2, 5, 8, 14, 2, 11, B, M},
                {8, 8, 14, 5, 14, 11, B, S}, {8, 8, 14, 11, 8, 14, B, M},
                {10, 9, 12, 8, 12, 11, R, S}, {10, 9, 12, 11, 10, 12, R, S},
        };
        STROKES[CRATE] = new float[][] {
                {K, 8, 2, 14, 5, 14, 11, 8, 14, 2, 11, 2, 5, 8, 2},
                {K, 2, 5, 8, 8, 14, 5}, {K, 8, 8, 8, 14},
        };

        // A sprout in a mound of earth: two leaves and a bud.
        FACETS[SPROUT] = new float[][] {
                {1, 15, 4, 12, 8, 15, K, H}, {4, 12, 12, 12, 8, 15, K, Q}, {12, 12, 15, 15, 8, 15, K, H},
                {8, 10, 2, 7, 5, 11, B, S}, {8, 10, 2, 7, 6, 7, B, H},
                {8, 8, 14, 5, 11, 9, B, M}, {8, 8, 14, 5, 10, 5, B, Q},
                {8, 5, 5, 3, 8, 0, R, S}, {8, 5, 8, 0, 11, 3, R, H},
        };
        STROKES[SPROUT] = new float[][] {
                {K, 1, 15, 4, 12, 12, 12, 15, 15, 1, 15},
                {K, 8, 12, 8, 5},
                {K, 8, 10, 5, 11, 2, 7, 6, 7, 8, 10}, {K, 8, 8, 11, 9, 14, 5, 10, 5, 8, 8},
                {K, 8, 5, 5, 3, 8, 0, 11, 3, 8, 5},
        };

        // A clock face in eight facets.
        float[][] rim = {{5, 2}, {11, 2}, {14, 5}, {14, 11}, {11, 14}, {5, 14}, {2, 11}, {2, 5}};
        int[] tone = {0, Q, H, Q, 0, Q, H, Q};
        FACETS[CLOCK] = new float[8][];
        for (int i = 0; i < 8; i++) {
            float[] a = rim[i], b = rim[(i + 1) % 8];
            FACETS[CLOCK][i] = new float[] {8, 8, a[0], a[1], b[0], b[1], tone[i] == 0 ? P : B, tone[i] == 0 ? S : tone[i]};
        }
        STROKES[CLOCK] = new float[][] {
                {K, 5, 2, 11, 2, 14, 5, 14, 11, 11, 14, 5, 14, 2, 11, 2, 5, 5, 2},
                {K, 8, 8, 8, 4}, {R, 8, 8, 11, 10}, {R, 8, 9, 11, 11},
        };
    }

    private static float[][] join(float[][] a, float[][] b) {
        float[][] out = new float[a.length + b.length][];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static float[][] recolour(float[][] facets, int rgb) {
        float[][] out = new float[facets.length][];
        for (int i = 0; i < facets.length; i++) {
            out[i] = facets[i].clone();
            out[i][6] = rgb;
        }
        return out;
    }

    /** Draw an icon with its top left at (x,y), {@code scale} pixels to each grid square. */
    public static void draw(LiteCanvas c, int icon, int x, int y, int scale, int frame) {
        for (float[] f : FACETS[icon]) {
            c.tri(x + f[0] * scale, y + f[1] * scale, x + f[2] * scale, y + f[3] * scale,
                    x + f[4] * scale, y + f[5] * scale, (int) f[6], (int) f[7]);
        }
        int n = 0;
        for (float[] s : STROKES[icon]) {
            int rgb = (int) s[0];
            for (int i = 1; i + 3 < s.length; i += 2) {
                int x1 = x + Math.round(s[i] * scale), y1 = y + Math.round(s[i + 1] * scale);
                int x2 = x + Math.round(s[i + 2] * scale), y2 = y + Math.round(s[i + 3] * scale);
                int seed = icon * 1000 + (n++) * 17 + scale;
                if (scale == 1) {
                    LiteSketch.plain(c, x1, y1, x2, y2, rgb); // too small to wobble and still be read
                    continue;
                }
                LiteSketch.line(c, x1, y1, x2, y2, rgb, seed, frame);
                if (scale >= 3) {
                    LiteSketch.line(c, x1 + 1, y1, x2 + 1, y2, rgb, seed, frame); // a thicker pen for the big one
                }
            }
            if (s.length == 5) { // a single point: a dot of the pen
                c.rect(x + Math.round(s[1] * scale), y + Math.round(s[2] * scale), Math.max(1, scale / 2),
                        Math.max(1, scale / 2), rgb, LiteCanvas.SOLID);
            }
        }
    }
}
