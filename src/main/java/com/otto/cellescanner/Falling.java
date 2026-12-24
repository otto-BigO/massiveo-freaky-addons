package com.otto.cellescanner;

import java.util.HashMap;
import java.util.Map;

/**
 * What falls behind the window: snow, petals and the like. Where each is comes
 * from the time alone, so there is nothing to keep track of, and it goes on
 * where it was when the window is opened again.
 */
final class Falling {

    /** So they move in small steps: the canvas only knows whole ones. */
    private static final int FINE = 8;
    private static final int SIDE = 32, TURNS = 8, MOST = 260;
    private static final Map<String, Img> SHAPES = new HashMap<String, Img>();

    private Falling() {
    }

    /** Something that always is the same for the same numbers, from 0 to 1. */
    private static float chance(int i, long round, int what) {
        long h = i * 0x9E3779B97F4A7C15L + round * 0xC2B2AE3D27D4EB4FL + what * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 40) / (float) (1 << 24);
    }

    /** How many there are at once on a screen of the ordinary size, how large one is, and how far it falls in a second. */
    private static float[] kind(Feel.Falls f) {
        switch (f) {
            case SNOW: return new float[] {70, 5, 22};
            case PETALS: return new float[] {34, 8, 20};
            case EMBERS: return new float[] {45, 4, 26};
            case STARS: return new float[] {60, 8, 3};
            case BUBBLES: return new float[] {30, 10, 18};
            case RAIN: return new float[] {110, 12, 260};
            default: return new float[] {24, 14, 24};
        }
    }

    static int count(Feel f, int w, int h) {
        float room = Math.max(0.3f, Math.min(2f, w * h / (640f * 360f)));
        return f.ownFalls() ? Math.max(1, Math.min(MOST, Math.round(kind(f.falls)[0] * f.part(Feel.N.AMOUNT) * room))) : 0;
    }

    /** @param fade how much of it there is to be seen, for when the window is on its way up */
    static void draw(HubCanvas c, Feel f, int x0, int y0, int w, int h, long time, float fade) {
        int n = count(f, w, h);
        Film own = f.falls == Feel.Falls.OWN && f.picture != null ? Pictures.get(f.picture) : null;
        if (n == 0 || fade <= 0.02f || f.falls == Feel.Falls.OWN && own == null) {
            return;
        }
        float[] kind = kind(f.falls);
        float size = kind[1] * f.part(Feel.N.SIZE), fall = kind[2] * f.part(Feel.N.FALL), wind = f.part(Feel.N.WIND);
        boolean up = f.falls == Feel.Falls.EMBERS || f.falls == Feel.Falls.BUBBLES;
        double s = time / 1000.0;
        c.scaled(0, 0, 1f / FINE, () -> {
            for (int i = 0; i < n; i++) {
                float mine = size * (0.6f + 0.8f * chance(i, 0, 1)), high = h + 2 * mine;
                double gone = s * fall * (0.7 + 0.6 * chance(i, 0, 2)) / high + chance(i, 0, 3);
                long round = (long) Math.floor(gone);
                float down = (float) (gone - round), sway = f.falls == Feel.Falls.RAIN ? 0
                        : (float) Math.sin(s * (0.6 + chance(i, 0, 4)) + 7 * chance(i, 0, 5)) * mine * 1.2f;
                float y = (up ? 1 - down : down) * high - mine;
                // Blown to the side as far as it has come, and in again on the other side.
                float x = chance(i, round, 6) + wind * down * high / w * (f.falls == Feel.Falls.RAIN ? 0.5f : 1f);
                x = (x - (float) Math.floor(x)) * (w + 2 * mine) - mine + sway;
                float seen = fade * f.part(Feel.N.SEEN) * (0.55f + 0.45f * chance(i, 0, 7));
                if (f.falls == Feel.Falls.STARS) {
                    seen *= 0.5f + 0.5f * (float) Math.sin(s * (0.8 + 1.5 * chance(i, 0, 8)) + 9 * chance(i, 0, 9));
                } else if (f.falls == Feel.Falls.EMBERS) {
                    seen *= 1 - down * 0.8f; // they burn out on the way
                }
                if (own != null) {
                    Img p = own.at(time, 0);
                    float k = mine / Math.max(p.w, p.h);
                    put(c, p, x0 + x, y0 + y, p.w * k, p.h * k, Style.fade(-1, seen));
                } else {
                    int turn = f.falls == Feel.Falls.PETALS ? (int) Math.floor(s * (1 + 2 * chance(i, 0, 10)) + 8 * chance(i, 0, 11)) & TURNS - 1
                            : f.falls == Feel.Falls.RAIN ? Math.round(wind * 10) : 0;
                    put(c, shape(f.falls, turn), x0 + x, y0 + y, mine, mine, Style.fade(0xFF000000 | f.colour(), seen));
                }
            }
        });
    }

    private static void put(HubCanvas c, Img i, float x, float y, float w, float h, int argb) {
        if (argb >>> 24 > 3) {
            c.image(i, 0, 0, i.w, i.h, Math.round(x * FINE), Math.round(y * FINE), Math.max(1, Math.round(w * FINE)), Math.max(1, Math.round(h * FINE)), argb);
        }
    }

    // ---- what they look like: white, and given their colour as they are drawn ------------------------

    private static Img shape(Feel.Falls f, int turn) {
        String id = f.id + turn;
        Img i = SHAPES.get(id);
        if (i == null) {
            int[] a = new int[SIDE * SIDE];
            for (int y = 0; y < SIDE; y++) {
                for (int x = 0; x < SIDE; x++) {
                    float in = 0;
                    for (int n = 0; n < 16; n++) { // looked at in sixteen places, for a soft edge
                        in += much(f, turn, (x + (n % 4 + 0.5f) / 4) / SIDE * 2 - 1, (y + (n / 4 + 0.5f) / 4) / SIDE * 2 - 1);
                    }
                    a[y * SIDE + x] = Style.fade(-1, in / 16);
                }
            }
            SHAPES.put(id, i = new Img(SIDE, SIDE, a, true));
        }
        return i;
    }

    /** How solid it is there, where the middle is 0 and the edges -1 and 1. */
    private static float much(Feel.Falls f, int turn, float x, float y) {
        float r = (float) Math.sqrt(x * x + y * y);
        switch (f) {
            case SNOW:
                return Math.max(0, Math.min(1, (0.92f - r) * 2.4f));
            case EMBERS:
                return r < 0.45f ? 1 : Math.max(0, (0.95f - r) * 0.9f);
            case STARS: { // four points
                float p = (float) (Math.sqrt(Math.abs(x)) + Math.sqrt(Math.abs(y)));
                return p < 0.95f ? 1 : 0;
            }
            case BUBBLES: {
                float shine = (float) Math.hypot(x + 0.35f, y + 0.38f);
                return r > 0.95f ? 0 : r > 0.82f ? 0.9f : shine < 0.16f ? 0.95f : 0.12f;
            }
            case RAIN: { // leaning the way the wind blows
                float lean = turn / 10f * 0.5f, off = Math.abs(x + lean * y);
                return Math.abs(y) < 0.95f && off < 0.07f ? 0.35f + 0.6f * (y + 1) / 2 : 0;
            }
            default: { // a petal, seen from the side now and then
                double by = turn * Math.PI * 2 / TURNS;
                float u = (float) (x * Math.cos(by) + y * Math.sin(by)), v = (float) (-x * Math.sin(by) + y * Math.cos(by));
                float wide = (0.28f + 0.26f * Math.abs((float) Math.cos(by * 1.5))) * (1 - v * v * 0.9f) * (1 - 0.35f * v);
                return Math.abs(v) < 0.9f && Math.abs(u) < wide ? 0.75f + 0.25f * (v + 1) / 2 : 0;
            }
        }
    }
}
