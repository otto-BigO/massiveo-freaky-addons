package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * A small piece of a world with one of everything the mod draws in it, for the
 * Studio. The lines and boxes come from {@link Strokes} as they do in the
 * game. Only what puts them on a picture is made here: a few hundred flat
 * pieces, how far away each pixel is, and nothing of the graphics card.
 */
final class WorldView implements Strokes.Sink {

    private static final double FOV = Math.tan(Math.toRadians(25)), NEAR = 0.15;
    /** Pixels of a screen to each one of the menu, at the size most have it. */
    private static final double SCREEN = 2;

    /** Words that belong to something, for the page to write. In parts of the picture. */
    static final class Label {
        Mark mark;
        String text;
        float x, y;
        int colour, plate;
    }

    /** Takes the pieces instead, when the graphics card draws them. */
    interface Card {
        int SOLID = 0, SHADE = 1, MARK = 2;

        /** Whether it has kept what never changes. */
        boolean still();

        /** Four corners, x y z each. The arrays are used again. */
        void put(int kind, int walls, double[] at, int[] argb, Img i);

        /** A line round these boxes, this many pixels wide. */
        void around(double[][] boxes, double wide, int argb);
    }

    float yaw = 0f, pitch = 34f, far = 19.5f;
    private Card card;

    private int w, h;
    private int[] out;
    private float[] depth;
    private byte[] whose;
    private double sy, cy, sp, cp, ex, ey, ez, wide;
    private int walls;
    private Mark now;
    private Img last;
    private String lastKey = "";
    final List<Label> labels = new ArrayList<Label>();
    /** Where each thing is, all of it: left, top, right, bottom. A thing can be there more than once. */
    private final List<int[]> places = new ArrayList<int[]>();
    private int[] place;

    /** @param f how many pixels to each one of the menu */
    Img get(Theme t, int vw, int vh, int f, Mark chosen) {
        long ms = Pictures.now();
        boolean moving = chosen == Mark.KILL;
        for (Mark m : Mark.values()) {
            moving |= t.marks.get(m, Marks.N.PAINT) == Marks.PULSE || t.marks.get(m, Marks.N.PAINT) == Marks.FLOW;
            Film film = t.marks.image(m, Marks.Slot.PICTURE) == null ? null : Pictures.get(t.marks.image(m, Marks.Slot.PICTURE));
            moving |= film != null && film.frames.length > 1;
        }
        StringBuilder key = new StringBuilder().append(t.marks.hashCode()).append(' ').append(vw).append(' ').append(vh).append(' ').append(f).append(' ')
                .append(yaw).append(' ').append(pitch).append(' ').append(far).append(' ').append(chosen).append(' ').append(moving ? ms / 50 : 0);
        for (ThemeKey k : ThemeKey.values()) {
            if (k.world()) {
                key.append(' ').append(t.get(k));
            }
        }
        if (!key.toString().equals(lastKey)) {
            lastKey = key.toString();
            HubGl.forget(last);
            last = make(t, vw * f, vh * f, f, chosen, moving ? ms : 0);
        }
        return last;
    }

    private String foundKey = "";

    /** Only works out where things are, for {@link #at}, half as large. */
    void find(Theme t, int vw, int vh) {
        String key = t.marks.hashCode() + " " + vw + " " + vh + " " + yaw + " " + pitch + " " + far;
        if (!key.equals(foundKey)) {
            foundKey = key;
            make(t, Math.max(1, vw / 2), Math.max(1, vh / 2), 0.5, null, 0);
        }
    }

    /** The thing at a spot in the picture, 0 to 1 each way: a line close by, or else the smallest thing it is inside. */
    Mark at(double x, double y) {
        if (whose == null) {
            return null;
        }
        int px = (int) (x * w), py = (int) (y * h), best = Integer.MAX_VALUE, near = Math.max(3, h / 60);
        Mark is = null;
        for (int dy = -near; dy <= near; dy++) {
            for (int dx = -near; dx <= near; dx++) {
                int ax = px + dx, ay = py + dy, d = dx * dx + dy * dy;
                if (ax >= 0 && ay >= 0 && ax < w && ay < h && d < best && whose[ay * w + ax] != 0) {
                    best = d;
                    is = Mark.values()[whose[ay * w + ax] - 1];
                }
            }
        }
        if (is != null) {
            return is;
        }
        long small = Long.MAX_VALUE;
        for (int[] p : places) {
            long size = (long) (p[3] - p[1]) * (p[4] - p[2]);
            if (px >= p[1] && px <= p[3] && py >= p[2] && py <= p[4] && size < small && Mark.values()[p[0]].kind != Mark.Kind.ROUTE
                    && Mark.values()[p[0]].kind != Mark.Kind.LINE) {
                small = size;
                is = Mark.values()[p[0]];
            }
        }
        return is;
    }

    /** The same for somebody else to draw. What is left here is where the words and the things are. */
    void give(Theme t, int w, int h, double f, Mark chosen, long ms, Card to) {
        this.w = w;
        this.h = h;
        whose = null;
        card = to;
        try {
            stand();
            if (!to.still()) {
                solids();
            }
            if (chosen == Mark.KILL) {
                kill(t, ms);
            }
            marks(t, f, ms);
        } finally {
            card = null;
        }
    }

    /** How wide a pixel is one block away, after {@link #give}, and where the eye is. */
    double wide() {
        return wide;
    }

    double[] eye() {
        return new double[] {ex, ey, ez};
    }

    /** The air, this many degrees over the horizon. */
    static int air(double up) {
        return Style.mix(0xFF000000 | HAZE, 0xFF7FA9DA, (float) Math.max(0, Math.min(1, up / 38)));
    }

    /** What is chosen, as boxes in parts of the picture: left, top, right, bottom. */
    List<float[]> around(Mark m) {
        List<float[]> l = new ArrayList<float[]>();
        for (int[] p : places) {
            if (p[0] == m.ordinal() && p[1] <= p[3]) {
                float[] b = {p[1] / (float) w, p[2] / (float) h, p[3] / (float) w, p[4] / (float) h};
                boolean same = false;
                for (float[] o : l) { // a box is drawn in more than one go
                    float x = (b[0] + b[2]) / 2, y = (b[1] + b[3]) / 2;
                    if (x >= o[0] && x <= o[2] && y >= o[1] && y <= o[3]) {
                        o[0] = Math.min(o[0], b[0]);
                        o[1] = Math.min(o[1], b[1]);
                        o[2] = Math.max(o[2], b[2]);
                        o[3] = Math.max(o[3], b[3]);
                        same = true;
                        break;
                    }
                }
                if (!same) {
                    l.add(b);
                }
            }
        }
        return l;
    }

    // ---- the world -----------------------------------------------------------------

    private static final int HAZE = 0xDCE7EE, HAIR = 0x5A4030, GRASS = 0x7DA35C, STONE = 0x8A8A8A, WOOD = 0xA9834F, SIGN = 0xC8A468, SHIRT = 0x4F86B8, SKIN = 0xD9A982, LEGS = 0x4A4A78;
    private static final double[] YOU = {0, 0, 6.5};

    private Img make(Theme t, int w, int h, double f, Mark chosen, long ms) {
        this.w = w;
        this.h = h;
        out = new int[w * h];
        depth = new float[w * h];
        whose = new byte[w * h];
        stand();
        for (int y = 0; y < h; y++) {
            Arrays.fill(out, y * w, y * w + w, air(Math.toDegrees(Math.atan((h / 2.0 - y - 0.5) * wide)) - pitch));
        }
        solids();
        if (chosen == Mark.KILL) {
            kill(t, ms);
        }
        marks(t, f, ms);
        return new Img(w, h, out, false);
    }

    private void stand() {
        labels.clear();
        places.clear();
        place = null;
        now = null;
        wide = Math.max(2 * FOV / h, 2 * FOV * 1.5 / w); // all of it, also when there is not much room to the sides
        sy = Math.sin(Math.toRadians(yaw));
        cy = Math.cos(Math.toRadians(yaw));
        sp = Math.sin(Math.toRadians(pitch));
        cp = Math.cos(Math.toRadians(pitch));
        ex = far * cp * sy;
        ey = 0.6 + far * sp;
        ez = 1.1 + far * cp * cy;
    }

    private void solids() {
        now = null;
        for (int x = -EDGE; x < EDGE; x += 2) {
            for (int z = -EDGE; z < EDGE; z += 2) {
                if (x * x + z * z > (EDGE + 2) * (EDGE + 2)) {
                    continue;
                }
                float dark = (x / 2 + z / 2 & 1) * 0.035f;
                polygon(new double[] {x, 0, z, x + 2, 0, z, x + 2, 0, z + 2, x, 0, z + 2},
                        new int[] {grass(x, z, dark), grass(x + 2, z, dark), grass(x + 2, z + 2, dark), grass(x, z + 2, dark)}, null, 1f, true);
            }
        }
        shade(3, -6, 8, -1);
        shade(-9, -4.5, 0, -4);
        shade(-10, 0, -6, 4);
        shade(-2, 3, -1, 4);
        shade(4.06, 7.06, 4.94, 7.94);
        shade(6, 8, 7, 9);
        shade(-7.3, 7.7, -6.7, 8.3);
        shade(-4.9, 8.1, -3.8, 8.7);
        shade(-2.1, 9.4, -1.9, 9.6);
        for (double[] p : new double[][] {{YOU[0], YOU[2]}, {-2.5, 1.5}, {-5, -6.8}, {1.6, -3.2}, {2.4, 4.3}, {9, 7}}) {
            shade(p[0] - 0.3, p[1] - 0.15, p[0] + 0.3, p[1] + 0.15);
        }
        solid(3, 0, -6, 8, 2, -1, STONE);
        for (int x = 3; x < 8; x++) {
            for (int z = -6; z < -1; z++) {
                if (x == 3 && z > -5) {
                    continue; // dug already
                }
                boolean iron = x == 6 && z == -2 || x == 7 && z == -3;
                solid(x, 2, z, x + 1, 3, z + 1, iron ? 0xB59A86 : (x + z & 1) == 0 ? STONE : 0x7E7E7E);
            }
        }
        solid(-9, 0, -4.5, 0, 3, -4, WOOD);
        for (int i = 0; i < 6; i++) {
            solid(celleX(i) + 0.05, 1.25, -4, celleX(i) + 0.95, 1.75, -3.88, SIGN);
        }
        solid(-10, 0, 0, -6, 1, 4, STONE);
        solid(-2, 0, 3, -1, 1, 4, STONE);
        for (int i = 0; i < 2; i++) {
            solid(10.45, 0, -0.5 + i * 2, 10.55, 0.6, -0.4 + i * 2, WOOD);
            solid(10.1, 0.5, -0.5 + i * 2, 10.9, 1, -0.4 + i * 2, SIGN);
        }
        solid(4.06, 0, 7.06, 4.94, 0.88, 7.94, 0xA06A25);
        solid(6, 0, 8, 7, 1, 9, 0x7FA8A8);
        person(YOU[0], YOU[2], 0x5A5A5A);
        person(-2.5, 1.5, SHIRT);
        person(-5, -6.8, 0x3E7F56);
        person(1.6, -3.2, 0x8A4040);
        person(2.4, 4.3, 0x7A5A8A);
        person(9, 7, 0x666666);
        solid(-7.3, 0.4, 7.85, -6.7, 1.15, 8.15, 0x5FA052); // a creeper
        solid(-7.25, 1.15, 7.75, -6.75, 1.65, 8.25, 0x5FA052);
        solid(-7.3, 0, 7.7, -6.7, 0.4, 8.3, 0x4E8A44);
        solid(-4.9, 0.35, 8.1, -4.1, 0.85, 8.7, 0xE0A0A0); // a pig
        solid(-4.2, 0.4, 8.15, -3.8, 0.9, 8.65, 0xE8AEAE);
        solid(-2.1, 0.15, 9.4, -1.9, 0.35, 9.6, 0x6FE0E0); // a diamond
    }

    /** How far the grass goes. It is lost in the haze before that. */
    private static final int EDGE = 44;

    private static int grass(int x, int z, float dark) {
        float k = Math.max(0f, Math.min(1f, ((float) Math.sqrt(x * x + z * z) - 17f) / (EDGE - 19f)));
        return Style.mix(Style.mix(0xFF000000 | GRASS, 0xFF000000, dark), 0xFF000000 | HAZE, k * (2f - k));
    }

    /** The soft shadow on the grass under something that stands there. */
    private void shade(double x0, double z0, double x1, double z1) {
        double s = Math.min(0.7, 0.3 + Math.min(x1 - x0, z1 - z0) * 0.12), y = 0.012;
        double[] x = {x0 - s, x0, x1, x1 + s}, z = {z0 - s, z0, z1, z1 + s};
        shading = true;
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                int[] c = new int[4];
                for (int k = 0; k < 4; k++) {
                    int a = i + (k == 1 || k == 2 ? 1 : 0), b = j + (k > 1 ? 1 : 0);
                    c[k] = a > 0 && a < 3 && b > 0 && b < 3 ? 0x4A000000 : 0;
                }
                double[] at = {x[i], y, z[j], x[i + 1], y, z[j], x[i + 1], y, z[j + 1], x[i], y, z[j + 1]};
                if (i != j && i + j == 2) { // cut the other way, so all four corners are round
                    at = new double[] {at[3], at[4], at[5], at[6], at[7], at[8], at[9], at[10], at[11], at[0], at[1], at[2]};
                    c = new int[] {c[1], c[2], c[3], c[0]};
                }
                polygon(at, c, null, 1f, true);
            }
        }
        shading = false;
    }

    private boolean shading;

    private static double celleX(int i) {
        return -8.8 + i * 1.45;
    }

    private void person(double x, double z, int shirt) {
        for (double[] b : body(x, z)) {
            solid(b[0], b[1], b[2], b[3], b[4], b[5], b[6] == 0 ? SKIN : b[6] == 1 ? shirt : LEGS);
        }
        solid(x - 0.265, 1.68, z - 0.265, x + 0.265, 1.815, z + 0.265, HAIR);
        for (int i = -1; i < 2; i += 2) {
            double at = x + i * 0.11;
            quad(new double[] {at - 0.035, 1.53, z + 0.254, at + 0.035, 1.53, z + 0.254, at + 0.035, 1.61, z + 0.254, at - 0.035, 1.61, z + 0.254}, 0xFF33302E);
        }
    }

    private static double[][] body(double x, double z) {
        return new double[][] {{x - 0.25, 1.35, z - 0.25, x + 0.25, 1.8, z + 0.25, 0}, {x - 0.25, 0.7, z - 0.12, x + 0.25, 1.35, z + 0.12, 1},
                {x - 0.48, 0.7, z - 0.12, x - 0.25, 1.35, z + 0.12, 0}, {x + 0.25, 0.7, z - 0.12, x + 0.48, 1.35, z + 0.12, 0},
                {x - 0.25, 0, z - 0.12, x + 0.25, 0.7, z + 0.12, 2}};
    }

    private void marks(Theme t, double f, long ms) {
        Marks m = t.marks;
        Strokes pen = new Strokes(this, m, ex, ey, ez, wide * f / SCREEN, ms);
        box(pen, t, Mark.MINE_AREA, 3, 0, -6, 8, 3, -1, 0.95, 2.5);
        box(pen, t, Mark.MINE_LAYER, 3, 2, -6, 8, 3.01, -1, 0.7, 2);
        block(pen, t, Mark.MINE_IRON, 6, 2, -2, 0.8, 1.5);
        block(pen, t, Mark.MINE_IRON, 7, 2, -3, 0.8, 1.5);
        block(pen, t, Mark.MINE_GIVEN_UP, 7, 2, -6, 0.6, 1.5);
        block(pen, t, Mark.MINE_GOAL, 5, 2, -2, 0.95, 3);
        block(pen, t, Mark.MINE_DIG, 4, 2, -2, 0.95, 3);
        block(pen, t, Mark.MINE_SHOP, 10, 0, -1, 0.9, 2.5);
        box(pen, t, Mark.AIMED_BLOCK, -2, 0, 3, -1, 1, 4, GameLook.clear(t.get(ThemeKey.AIMED_BLOCK)), 2);
        block(pen, t, Mark.MINE_BIN, 10, 0, 1, 0.9, 2.5);
        block(pen, t, Mark.MINE_DROP, 10, 0, 3, 0.9, 2.5);

        route(pen, t, Mark.ROUTE_WALK, 2, new double[] {3, 0, 10.5, 1, 0, 8.5, YOU[0], 0, YOU[2], -2, 0, 5.5, -4.5, 0, 4.5, -5.5, 0, 2.5, -6.5, 1, 2.5, -8, 1, 1.5}, 0.85, true);
        route(pen, t, Mark.ROUTE_FOLLOW, 1, new double[] {YOU[0], 0, YOU[2], -0.2, 0, 4.6, -1.5, 1, 3.5, -2.2, 0, 2.2}, 0.85, true);
        route(pen, t, Mark.ROUTE_MINE, 1, new double[] {9, 0, 5.5, 7.5, 0, 4.5, 6.5, 0, 2.5, 3.5, 0, 0.5, 2.5, 0, -1.5, 2.5, 1, -2.5, 3.5, 2, -2.5}, 0.9, false);

        Mark[] who = {Mark.FRIEND, Mark.STAFF, Mark.OTHER};
        double[][] at = {{-2.5, 1.5}, {-5, -6.8}, {1.6, -3.2}};
        String[] called = {"Mads", "Vagt", "Freja_01"};
        int fill = t.get(ThemeKey.ESP_FILL), line = t.get(ThemeKey.ESP_LINE);
        for (int i = 0; i < 3; i++) {
            int c = m.named(Marks.Of.PLAYER, called[i], t.get(who[i].key));
            boolean own = m.called(Marks.Of.PLAYER, called[i]);
            double x = at[i][0], z = at[i][1];
            pen.faces(who[i], x - 0.3, 0, z - 0.3, x + 0.3, 1.8, z + 0.3, fill == -1 || own ? c : fill, m.fill(who[i], 55 / 255f), 63);
            pen.box(who[i], x - 0.3, 0, z - 0.3, x + 0.3, 1.8, z + 0.3, c, 230 / 255.0, 2.5, 0);
            pen.line(Mark.PLAYER_LINE, YOU[0], 1.6, YOU[2] - 0.4, x, 0.9, z, line == -1 || own ? c : line, 40 / 255.0, 210 / 255.0, 1.5);
            label(Mark.NAME, called[i], x, 2.3, z, i == 0 && m.names.isEmpty() ? t.get(ThemeKey.NAME_TEXT) : c, 0x73000000 | t.get(ThemeKey.NAME_PLATE) & 0xFFFFFF);
            label(Mark.HEARTS, i == 0 ? "20" : i == 1 ? "13" : "6", x, 2.75, z, t.get(ThemeKey.HEART_NUMBER), 0);
        }

        named(pen, t, Mark.MOBS, "creeper", -7.35, -0.05, 7.65, -6.65, 1.7, 8.35);
        named(pen, t, Mark.ANIMALS, "pig", -4.95, -0.05, 8, -3.75, 0.95, 8.8);
        named(pen, t, Mark.ITEMS, "minecraft:diamond", -2.2, 0.05, 9.3, -1.8, 0.45, 9.7);

        int chest = m.named(Marks.Of.BLOCK, "minecraft:chest", t.get(ThemeKey.BLOCK_CHEST));
        int ore = m.named(Marks.Of.BLOCK, "minecraft:diamond_ore", t.get(ThemeKey.BLOCK_DIAMOND));
        pen.box(Mark.BLOCKS, 4.06, 0, 7.06, 4.94, 0.88, 7.94, chest, 0.9, 2, m.fill(Mark.BLOCKS, 60 / 255f));
        pen.box(Mark.BLOCKS, 6, 0, 8, 7, 1, 9, ore, 0.9, 2, m.fill(Mark.BLOCKS, 60 / 255f));
        pen.line(Mark.BLOCK_LINE, YOU[0], 1.6, YOU[2] - 0.4, 4.5, 0.44, 7.5, chest, 0.16, 0.82, 1.5);
        pen.line(Mark.BLOCK_LINE, YOU[0], 1.6, YOU[2] - 0.4, 6.5, 0.5, 8.5, ore, 0.16, 0.82, 1.5);
        label(Mark.BLOCK_LABEL, Lang.t("Kiste") + " 4m", 4.5, 1.35, 7.5, chest, 170 << 24 | t.get(ThemeKey.BLOCK_LABEL) & 0xFFFFFF);

        Mark[] celler = {Mark.CELLE_FREE, Mark.CELLE_SOLD, Mark.CELLE_SOON, Mark.CELLE_FOUND, Mark.CELLE_PICKED};
        for (int i = 0; i < 6; i++) {
            boolean own = i == 5, thick = i > 2;
            double x = celleX(i), pad = i == 4 ? 0.05 : 0.02;
            int c = t.get(own ? ThemeKey.CELLE_OWN : celler[i].key);
            if (!own) {
                pen.box(celler[i], x - pad, 1 - pad, -4 - pad, x + 1 + pad, 2 + pad, -3 + pad, c, thick ? 1 : 0.9, thick ? 4 : 2.5, m.fill(celler[i], 0));
            }
            label(own ? Mark.CELLE_OWN : Mark.CELLE_LABEL, "A" + (12 + i), x + 0.5, 2.45, -3.5, c, own ? 0 : t.get(ThemeKey.CELLE_LABEL));
        }

        int logged = t.get(ThemeKey.LOGOUT);
        pen.box(Mark.LOGGER, 8.7, 0, 6.7, 9.3, 1.8, 7.3, logged, 0.95, 2.5, m.fill(Mark.LOGGER, 0.16f));
        label(Mark.LOGGER_LABEL, "Lukas (2 min)", 9, 2.3, 7, logged, t.get(ThemeKey.LOGOUT_LABEL));
        pen.ring(Mark.AIM_RING, YOU[0], 0.02, YOU[2], 3.3, t.get(ThemeKey.AIM_LOCKED), 2);
        aim(t, f);
    }

    private void box(Strokes pen, Theme t, Mark m, double x0, double y0, double z0, double x1, double y1, double z1, double alpha, double width) {
        double p = 0.004;
        pen.box(m, x0 - p, y0 - p, z0 - p, x1 + p, y1 + p, z1 + p, t.get(m.key), alpha, width, t.marks.get(m, Marks.N.FILL) / 100.0);
    }

    private void block(Strokes pen, Theme t, Mark m, int x, int y, int z, double alpha, double width) {
        box(pen, t, m, x, y, z, x + 1, y + 1, z + 1, alpha, width);
    }

    private void named(Strokes pen, Theme t, Mark m, String name, double x0, double y0, double z0, double x1, double y1, double z1) {
        pen.box(m, x0, y0, z0, x1, y1, z1, t.marks.named(Marks.Of.KIND, name, t.get(m.key)), 220 / 255.0, 2, t.marks.fill(m, 45 / 255f));
    }

    private void route(Strokes pen, Theme t, Mark m, int behind, double[] to, double alpha, boolean fading) {
        boolean[] jumps = new boolean[to.length / 3];
        for (int i = 1; i < jumps.length; i++) {
            jumps[i] = to[i * 3 + 1] - to[i * 3 - 2] > 0.6;
        }
        pen.route(m, to, behind, jumps, t.get(m.key), alpha, 3, fading);
    }

    /** The line round somebody: what lies this near to them and is not them. */
    private void aim(Theme t, double f) {
        Marks m = t.marks;
        Img own = m.picture(Mark.AIM_MARK, Marks.Slot.PICTURE);
        next(Mark.AIM_MARK, Marks.THROUGH);
        float size = m.part(Mark.AIM_MARK, Marks.N.WIDTH), clear = Math.min(1f, m.part(Mark.AIM_MARK, Marks.N.OPACITY));
        if (own != null) {
            double high = 0.5 * size, side = high * own.w / own.h / 2, x = 2.4, y = 2.55, z = 4.3;
            picture(own, new double[] {x - cy * side, y, z + sy * side, x + cy * side, y, z - sy * side, x + cy * side, y + high, z - sy * side,
                    x - cy * side, y + high, z + sy * side}, Style.fade(-1, clear));
            return;
        }
        double thick = 2 * size * f / SCREEN;
        int line = Style.fade(0xFF000000 | t.get(ThemeKey.AIM_MARK), clear);
        if (card != null) {
            for (double[] b : body(2.4, 4.3)) {
                spot(new double[] {b[0], b[1], b[2], b[3], b[4], b[5]});
                spot(new double[] {b[3], b[1], b[2], b[0], b[4], b[5]});
            }
            card.around(body(2.4, 4.3), thick, line);
            return;
        }
        int[] keep = out;
        float[] deep = depth;
        out = new int[w * h];
        depth = new float[w * h];
        now = null;
        for (double[] b : body(2.4, 4.3)) {
            solid(b[0], b[1], b[2], b[3], b[4], b[5], 0);
        }
        int[] mask = out;
        out = keep;
        depth = deep;
        next(Mark.AIM_MARK, Marks.THROUGH);
        int r = Math.max(1, (int) Math.round(thick)), c = line;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (mask[y * w + x] == 0 && by(mask, x, y, r)) {
                    dot(x, y, c, 1f);
                }
            }
        }
    }

    private boolean by(int[] mask, int x, int y, int r) {
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                int ax = x + dx, ay = y + dy;
                if (dx * dx + dy * dy <= r * r && ax >= 0 && ay >= 0 && ax < w && ay < h && mask[ay * w + ax] != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Somebody bursting, over and over, as long as that is what is being changed. */
    private void kill(Theme t, long ms) {
        Marks m = t.marks;
        Random r = new Random(5);
        float age = ms == 0 ? 0.5f : ms % 1500 / 1000f, // with animations off it hangs in the air
                size = m.part(Mark.KILL, Marks.N.WIDTH), quick = m.part(Mark.KILL, Marks.N.SPEED), heavy = m.part(Mark.KILL, Marks.N.GRAVITY);
        Img own = m.picture(Mark.KILL, Marks.Slot.PICTURE);
        ThemeKey[] keys = {ThemeKey.CONFETTI_1, ThemeKey.CONFETTI_2, ThemeKey.CONFETTI_3, ThemeKey.CONFETTI_4, ThemeKey.CONFETTI_5, ThemeKey.CONFETTI_6, ThemeKey.KILL_LIGHT};
        next(Mark.KILL, Marks.SEEN);
        float slow = (1 - (float) Math.exp(-1.6f * age)) / 1.6f;
        for (int i = 0; i < Math.round(60 * m.part(Mark.KILL, Marks.N.AMOUNT)); i++) {
            double a = r.nextDouble() * Math.PI * 2, s = 1 + r.nextDouble() * 3, up = 3 + r.nextDouble() * 4;
            double x = 1 + Math.cos(a) * s * quick * slow, z = 0.5 + Math.sin(a) * s * quick * slow, y = 1 + up * quick * slow - 3 * heavy * age * age;
            double d = (0.06 + r.nextDouble() * 0.06) * size;
            if (y < 0) {
                continue;
            }
            int c = Style.fade(0xFF000000 | t.get(keys[i % keys.length]), Math.min(1f, (1.5f - age) * 2));
            double[] p = {x - cy * d, y - d, z + sy * d, x + cy * d, y - d, z - sy * d, x + cy * d, y + d, z - sy * d, x - cy * d, y + d, z + sy * d};
            if (own != null) {
                picture(own, p, c | 0xFFFFFF);
            } else {
                quad(p, new int[] {c, c, c, c});
            }
        }
    }

    private void label(Mark m, String text, double x, double y, double z, int colour, int plate) {
        double[] p = seen(x, y, z);
        if (p[2] < NEAR) {
            return;
        }
        Label l = new Label();
        l.mark = m;
        l.text = text;
        l.x = (float) (p[0] / p[2] / wide / w + 0.5);
        l.y = (float) (0.5 - p[1] / p[2] / wide / h);
        l.colour = 0xFF000000 | colour;
        l.plate = plate;
        labels.add(l);
    }

    // ---- onto the picture --------------------------------------------------------------

    @Override
    public void next(Mark m, int walls) {
        if (now != m || m.kind != Mark.Kind.ROUTE) {
            place = new int[] {m.ordinal(), Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            places.add(place);
        }
        now = m;
        this.walls = walls;
    }

    @Override
    public void quad(double[] at, int[] argb) {
        if (walls == Marks.FAINT) {
            polygon(at, argb, null, 0.3f, false);
        }
        polygon(at, argb, null, 1f, walls != Marks.THROUGH);
    }

    @Override
    public void picture(Img i, double[] at, int argb) {
        int[] c = {argb, argb, argb, argb};
        if (walls == Marks.FAINT) {
            polygon(at, c, i, 0.3f, false);
        }
        polygon(at, c, i, 1f, walls != Marks.THROUGH);
    }

    /** Something solid. */
    private void quad(double[] at, int c) {
        polygon(at, new int[] {c, c, c, c}, null, 1f, true);
    }

    private void solid(double x0, double y0, double z0, double x1, double y1, double z1, int rgb) {
        now = null;
        int c = 0xFF000000 | rgb, front = Style.mix(c, 0xFF000000, 0.14f), side = Style.mix(c, 0xFF000000, 0.27f);
        quad(new double[] {x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1}, c);
        wall(new double[] {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1}, front);
        wall(new double[] {x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0}, front);
        wall(new double[] {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0}, side);
        wall(new double[] {x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0}, side);
    }

    /** A little darker at the bottom than at the top. */
    private void wall(double[] at, int c) {
        int low = Style.mix(c, 0xFF000000, 0.16f);
        polygon(at, new int[] {low, low, c, c}, null, 1f, true);
    }

    /** Makes the place of what is being drawn large enough for two corners. */
    private void spot(double[] at) {
        for (int k = 0; k + 2 < at.length && place != null; k += 3) {
            double[] p = seen(at[k], at[k + 1], at[k + 2]);
            if (p[2] >= NEAR) {
                double x = p[0] / p[2] / wide + w / 2.0, y = h / 2.0 - p[1] / p[2] / wide;
                place[1] = Math.min(place[1], (int) x);
                place[2] = Math.min(place[2], (int) y);
                place[3] = Math.max(place[3], (int) x);
                place[4] = Math.max(place[4], (int) y);
            }
        }
    }

    /** To the right, up and ahead of the eye. */
    private double[] seen(double x, double y, double z) {
        x -= ex;
        y -= ey;
        z -= ez;
        double back = x * sy + z * cy;
        return new double[] {x * cy - z * sy, y * cp - back * sp, -(back * cp + y * sp), 0, 0, 0, 0, 0, 0};
    }

    private void polygon(double[] at, int[] argb, Img i, float part, boolean tested) {
        if (card != null) {
            if (now != null) {
                spot(at);
            }
            if (part == 1f) { // it draws the faint ones twice itself
                card.put(now != null ? Card.MARK : shading ? Card.SHADE : Card.SOLID, walls, at, argb, i);
            }
            return;
        }
        List<double[]> in = new ArrayList<double[]>(6), cut = new ArrayList<double[]>(6);
        for (int k = 0; k < 4; k++) {
            double[] p = seen(at[k * 3], at[k * 3 + 1], at[k * 3 + 2]);
            for (int s = 0; s < 4; s++) {
                p[3 + s] = argb[k] >>> 24 - s * 8 & 255;
            }
            p[7] = k == 1 || k == 2 ? 1 : 0;
            p[8] = k < 2 ? 1 : 0;
            in.add(p);
        }
        for (int k = 0; k < 4; k++) {
            double[] a = in.get(k), b = in.get((k + 1) % 4);
            if (a[2] >= NEAR) {
                cut.add(a);
            }
            if (a[2] >= NEAR != b[2] >= NEAR) {
                double t = (NEAR - a[2]) / (b[2] - a[2]);
                double[] p = new double[9];
                for (int s = 0; s < 9; s++) {
                    p[s] = a[s] + (b[s] - a[s]) * t;
                }
                cut.add(p);
            }
        }
        for (double[] p : cut) {
            // One over how far, which is what is even across a picture. The rest is divided by it too.
            double q = 1 / p[2];
            p[0] = p[0] * q / wide + w / 2.0;
            p[1] = h / 2.0 - p[1] * q / wide;
            for (int s = 3; s < 9; s++) {
                p[s] *= q;
            }
            p[2] = q;
            if (place != null && now != null) {
                place[1] = Math.min(place[1], (int) p[0]);
                place[2] = Math.min(place[2], (int) p[1]);
                place[3] = Math.max(place[3], (int) p[0]);
                place[4] = Math.max(place[4], (int) p[1]);
            }
        }
        for (int k = 2; k < cut.size(); k++) {
            triangle(cut.get(0), cut.get(k - 1), cut.get(k), i, part, tested);
        }
    }

    private void triangle(double[] a, double[] b, double[] c, Img img, float part, boolean tested) {
        double area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1e-9) {
            return;
        }
        if (area < 0) {
            double[] s = b;
            b = c;
            c = s;
            area = -area;
        }
        int x0 = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = (int) Math.min(w - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = (int) Math.min(h - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                double px = x + 0.5, py = y + 0.5;
                double u = side(b, c, px, py), v = side(c, a, px, py), s = side(a, b, px, py);
                if (u < 0 || v < 0 || s < 0 || u == 0 && !first(b, c) || v == 0 && !first(c, a) || s == 0 && !first(a, b)) {
                    continue;
                }
                u /= area;
                v /= area;
                s /= area;
                double q = a[2] * u + b[2] * v + c[2] * s;
                int n = y * w + x;
                if (tested && q * (now == null ? 1 : 1.0015) < depth[n]) {
                    continue;
                }
                int argb = 0;
                for (int k = 0; k < 4; k++) {
                    argb = argb << 8 | (int) Math.max(0, Math.min(255, Math.round((a[3 + k] * u + b[3 + k] * v + c[3 + k] * s) / q)));
                }
                if (img != null) {
                    argb = Img.times(argb, img.at((float) ((a[7] * u + b[7] * v + c[7] * s) / q * img.w), (float) ((a[8] * u + b[8] * v + c[8] * s) / q * img.h)));
                }
                if (shading) {
                    out[n] = 0xFF000000 | Style.mix(out[n], 0xFF000000, (argb >>> 24) / 255f);
                } else if (now == null) {
                    depth[n] = (float) q;
                    out[n] = argb;
                } else {
                    dot(x, y, argb, part);
                }
            }
        }
    }

    private static double side(double[] a, double[] b, double x, double y) {
        return (b[0] - a[0]) * (y - a[1]) - (b[1] - a[1]) * (x - a[0]);
    }

    /** Which of two that share a side has the pixels right on it. */
    private static boolean first(double[] a, double[] b) {
        return b[1] < a[1] || b[1] == a[1] && b[0] > a[0];
    }

    private void dot(int x, int y, int argb, float part) {
        int n = y * w + x;
        float a = (argb >>> 24) / 255f * part;
        out[n] = 0xFF000000 | Style.mix(out[n], 0xFF000000 | argb, a);
        if (a > 0.24f && (now.has(Marks.N.FILL) ? a > 0.45f : true)) {
            whose[n] = (byte) (now.ordinal() + 1);
        }
    }
}
