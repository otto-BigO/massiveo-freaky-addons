package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The 3D pictures in the Lite window: a model on a turntable, drawn the way a
 * PlayStation drew things.
 *
 * That look is four habits of that machine, and all four are here because
 * they are cheap, not in spite of it:
 *
 *  - Few triangles, each one flat colour. No smoothing.
 *  - Corners land on whole pixels. As the model turns they jump from one
 *    pixel to the next instead of sliding, and the whole thing wobbles.
 *  - No depth buffer: the triangles are sorted and painted back to front, and
 *    now and then two of them are in the wrong order for a frame.
 *  - Shade is made by dotting one colour over another (the same four tones as
 *    the rest of the window), not by mixing them.
 *
 * It is drawn through LiteCanvas like everything else, so the same model
 * turns in the game and in the preview pictures.
 */
public final class LiteModel {

    // What a face is made of: its colour in the light and in the shade.
    static final int STEEL = 0, WOOD = 1, STONE = 2, ORE = 3, RED = 4, BLUE = 5, GREEN = 6, GOLD = 7, WHITE = 8,
            DARK = 9;
    private static final int[] LIT = {0xDCE4F4, 0xC68E54, 0xA6A8BA, 0xF2C89C, 0xFF5A4E, 0x5A82FF, 0x6CDC64,
            0xFFE264, 0xFDFCF5, 0x56566A};
    private static final int[] SHADE = {0x48567E, 0x5A3418, 0x46485A, 0x9C6234, 0x7C1A1C, 0x1A2A7A, 0x1A5A2C,
            0x8E5E10, 0x8A8CA6, 0x16151C};

    // The sky behind: dark at the top, dotted lighter towards the bottom.
    private static final int SKY_TOP = 0x10102E, SKY_LOW = 0x3A40A0;

    /** Points, and triangles of three point numbers and what they are made of. */
    static final class Mesh {
        final List<float[]> points = new ArrayList<float[]>();
        final List<int[]> faces = new ArrayList<int[]>();

        int mark() {
            return points.size();
        }

        int point(float x, float y, float z) {
            points.add(new float[] {x, y, z});
            return points.size() - 1;
        }

        void face(int a, int b, int c, int material) {
            faces.add(new int[] {a, b, c, material});
        }

        void quad(int a, int b, int c, int d, int material) {
            face(a, b, c, material);
            face(a, c, d, material);
        }

        /** A box, corner to corner. */
        void box(float x0, float y0, float z0, float x1, float y1, float z1, int material) {
            int p = mark();
            for (int i = 0; i < 8; i++) {
                point((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
            }
            quad(p, p + 1, p + 3, p + 2, material);
            quad(p + 4, p + 5, p + 7, p + 6, material);
            quad(p, p + 1, p + 5, p + 4, material);
            quad(p + 2, p + 3, p + 7, p + 6, material);
            quad(p, p + 2, p + 6, p + 4, material);
            quad(p + 1, p + 3, p + 7, p + 5, material);
        }

        /** Four points running to one: a spike off the side of something. */
        void spike(int a, int b, int c, int d, float x, float y, float z, int material) {
            int tip = point(x, y, z);
            face(a, b, tip, material);
            face(b, c, tip, material);
            face(c, d, tip, material);
            face(d, a, tip, material);
        }

        /** A round slab lying flat, of n sides, its top cut like a cake in two colours. */
        void slab(float radius, float y0, float y1, int n, int topA, int topB, int rim) {
            int p = mark();
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n;
                point((float) Math.cos(a) * radius, y0, (float) Math.sin(a) * radius);
                point((float) Math.cos(a) * radius, y1, (float) Math.sin(a) * radius);
            }
            int centre = point(0, y1, 0);
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                face(centre, p + i * 2 + 1, p + j * 2 + 1, i % 2 == 0 ? topA : topB);
                quad(p + i * 2, p + j * 2, p + j * 2 + 1, p + i * 2 + 1, rim);
            }
        }

        /** A round slab standing up, facing forwards and back. */
        void coin(float cx, float cy, float radius, float z0, float z1, int n, int face, int rim) {
            int p = mark();
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * (i + 0.5) / n;
                point(cx + (float) Math.cos(a) * radius, cy + (float) Math.sin(a) * radius, z0);
                point(cx + (float) Math.cos(a) * radius, cy + (float) Math.sin(a) * radius, z1);
            }
            int front = point(cx, cy, z0), back = point(cx, cy, z1);
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                face(front, p + i * 2, p + j * 2, face);
                face(back, p + i * 2 + 1, p + j * 2 + 1, face);
                quad(p + i * 2, p + j * 2, p + j * 2 + 1, p + i * 2 + 1, rim);
            }
        }

        /** Lean everything added since the mark over, about a point. */
        void lean(int from, float degrees, float cx, float cy) {
            double a = Math.toRadians(degrees);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            for (int i = from; i < points.size(); i++) {
                float[] p = points.get(i);
                float x = p[0] - cx, y = p[1] - cy;
                p[0] = cx + x * cos - y * sin;
                p[1] = cy + x * sin + y * cos;
            }
        }
    }

    private static final Mesh[] MODELS = new Mesh[7];
    private static final Mesh TABLE = new Mesh();

    private LiteModel() {
    }

    static {
        TABLE.slab(1.08f, -1.12f, -0.96f, 8, BLUE, DARK, STONE);

        MODELS[LiteIcons.PICKAXE] = pickaxe(-16f, false);
        MODELS[LiteIcons.FAST] = pickaxe(-34f, true);

        // A cell door: two posts, a bar top and bottom, four bars between, and the lock.
        Mesh door = new Mesh();
        door.box(-0.64f, -0.94f, -0.07f, -0.52f, 0.86f, 0.07f, DARK);
        door.box(0.52f, -0.94f, -0.07f, 0.64f, 0.86f, 0.07f, DARK);
        door.box(-0.64f, 0.74f, -0.07f, 0.64f, 0.86f, 0.07f, DARK);
        door.box(-0.64f, -0.94f, -0.07f, 0.64f, -0.82f, 0.07f, DARK);
        for (int i = 0; i < 4; i++) {
            float x = -0.33f + i * 0.22f;
            door.box(x - 0.04f, -0.82f, -0.04f, x + 0.04f, 0.74f, 0.04f, STEEL);
        }
        door.box(0.16f, -0.18f, -0.11f, 0.48f, 0.14f, 0.11f, GOLD);
        door.box(-0.09f, 0.86f, -0.09f, 0.09f, 1.02f, 0.09f, RED);
        MODELS[LiteIcons.SCANNER] = door;

        // A fish: a nose, a ring of four points, a tail joint, and fins as flat triangles.
        Mesh fish = new Mesh();
        int nose = fish.point(-0.9f, 0.05f, 0f), joint = fish.point(0.42f, 0.05f, 0f);
        int top = fish.point(-0.12f, 0.5f, 0f), under = fish.point(-0.12f, -0.34f, 0f);
        int near = fish.point(-0.12f, 0.08f, -0.24f), far = fish.point(-0.12f, 0.08f, 0.24f);
        fish.face(nose, top, near, BLUE);
        fish.face(nose, far, top, BLUE);
        fish.face(nose, near, under, WHITE);
        fish.face(nose, under, far, WHITE);
        fish.face(joint, near, top, BLUE);
        fish.face(joint, top, far, BLUE);
        fish.face(joint, under, near, WHITE);
        fish.face(joint, far, under, WHITE);
        int t1 = fish.point(0.98f, 0.52f, 0f), t2 = fish.point(0.8f, 0.05f, 0f), t3 = fish.point(0.98f, -0.42f, 0f);
        fish.face(joint, t1, t2, RED);
        fish.face(joint, t2, t3, RED);
        fish.face(fish.point(-0.32f, 0.42f, 0f), fish.point(0.16f, 0.32f, 0f), fish.point(0.02f, 0.78f, 0f), RED);
        fish.box(-0.58f, 0.12f, -0.17f, -0.48f, 0.22f, 0.17f, DARK); // an eye either side
        MODELS[LiteIcons.FISH] = fish;

        // A crate: a box, a post up each corner, a lid, a lock on the front.
        Mesh crate = new Mesh();
        crate.box(-0.56f, -0.94f, -0.56f, 0.56f, 0.2f, 0.56f, WOOD);
        for (int i = 0; i < 4; i++) {
            float x = (i & 1) == 0 ? -0.62f : 0.46f, z = (i & 2) == 0 ? -0.62f : 0.46f;
            crate.box(x, -0.94f, z, x + 0.16f, 0.2f, z + 0.16f, DARK);
        }
        crate.box(-0.64f, 0.2f, -0.64f, 0.64f, 0.38f, 0.64f, STEEL);
        crate.box(-0.11f, -0.02f, -0.67f, 0.11f, 0.26f, -0.56f, GOLD);
        MODELS[LiteIcons.CRATE] = crate;

        // A plant in a pot: the pot is wider at the top, the leaves are flat.
        Mesh plant = new Mesh();
        int pot = plant.mark();
        for (int i = 0; i < 4; i++) {
            float sx = (i == 0 || i == 3) ? -1 : 1, sz = i < 2 ? -1 : 1;
            plant.point(sx * 0.3f, -0.94f, sz * 0.3f);
            plant.point(sx * 0.46f, -0.42f, sz * 0.46f);
        }
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            plant.quad(pot + i * 2, pot + j * 2, pot + j * 2 + 1, pot + i * 2 + 1, RED);
        }
        plant.quad(pot + 1, pot + 3, pot + 5, pot + 7, DARK);
        plant.box(-0.045f, -0.42f, -0.045f, 0.045f, 0.5f, 0.045f, GREEN);
        plant.quad(plant.point(0f, 0.02f, 0f), plant.point(-0.5f, 0.24f, 0.16f), plant.point(-0.8f, 0.56f, 0f),
                plant.point(-0.42f, 0.42f, -0.16f), GREEN);
        plant.quad(plant.point(0f, 0.26f, 0f), plant.point(0.46f, 0.48f, -0.16f), plant.point(0.74f, 0.82f, 0f),
                plant.point(0.36f, 0.68f, 0.16f), GREEN);
        int bud = plant.mark();
        plant.point(-0.1f, 0.5f, -0.1f);
        plant.point(0.1f, 0.5f, -0.1f);
        plant.point(0.1f, 0.5f, 0.1f);
        plant.point(-0.1f, 0.5f, 0.1f);
        plant.spike(bud, bud + 1, bud + 2, bud + 3, 0f, 0.96f, 0f, GOLD);
        MODELS[LiteIcons.SPROUT] = plant;

        // A clock on two feet, with hands on both faces.
        Mesh clock = new Mesh();
        clock.coin(0f, 0.08f, 0.78f, -0.13f, 0.13f, 8, WHITE, STEEL);
        for (int side = -1; side <= 1; side += 2) {
            float z0 = side < 0 ? -0.19f : 0.14f, z1 = side < 0 ? -0.14f : 0.19f;
            clock.box(-0.06f, 0.08f, z0, 0.06f, 0.58f, z1, DARK);
            clock.box(0f, 0.02f, z0, 0.5f * side * -1f, 0.14f, z1, RED);
        }
        clock.box(-0.52f, -0.94f, -0.1f, -0.32f, -0.6f, 0.1f, STEEL);
        clock.box(0.32f, -0.94f, -0.1f, 0.52f, -0.6f, 0.1f, STEEL);
        MODELS[LiteIcons.CLOCK] = clock;
    }

    /** A pickaxe standing on the end of its handle, leaning. The fast one has three streaks behind it. */
    private static Mesh pickaxe(float lean, boolean streaks) {
        Mesh m = new Mesh();
        m.box(-0.075f, -0.9f, -0.075f, 0.075f, 0.62f, 0.075f, WOOD);
        int head = m.mark();
        m.box(-0.3f, 0.56f, -0.11f, 0.3f, 0.82f, 0.11f, streaks ? RED : STEEL);
        // The two ends of the head: the box's own end faces run out to a point, drooping.
        m.spike(head, head + 2, head + 6, head + 4, -0.98f, 0.36f, 0f, streaks ? RED : STEEL);
        m.spike(head + 1, head + 3, head + 7, head + 5, 0.98f, 0.36f, 0f, streaks ? RED : STEEL);
        m.lean(0, lean, 0f, -0.9f);
        if (streaks) {
            m.box(-1.02f, 0.3f, -0.03f, -0.5f, 0.36f, 0.03f, GOLD);
            m.box(-1.08f, 0.02f, -0.03f, -0.42f, 0.08f, 0.03f, GOLD);
            m.box(-0.96f, -0.26f, -0.03f, -0.5f, -0.2f, 0.03f, GOLD);
        }
        return m;
    }

    /**
     * Draw one model on its turntable in a box of the window.
     *
     * @param lively the thing it stands for is switched on: it turns faster and bobs
     */
    public static void draw(LiteCanvas c, int icon, int x, int y, int w, int h, long now, boolean lively) {
        sky(c, x, y, w, h, now);

        // Time in steps of a fifteenth of a second: the turn is a little jerky, as it was.
        double t = (now / 66L) * 0.066;
        double yaw = t * (lively ? 1.5 : 0.55);
        float lift = lively ? (float) Math.sin(t * 4.0) * 0.06f : 0f;
        double tilt = Math.toRadians(-22);
        float cosY = (float) Math.cos(yaw), sinY = (float) Math.sin(yaw);
        float cosT = (float) Math.cos(tilt), sinT = (float) Math.sin(tilt);
        float focal = h * 1.5f, away = 4.6f;
        float cx = x + w / 2f, cy = y + h * 0.42f;

        Mesh model = MODELS[icon];
        int nt = TABLE.points.size(), n = nt + model.points.size();
        float[][] view = new float[n][];
        int[][] screen = new int[n][];
        for (int i = 0; i < n; i++) {
            float[] p = i < nt ? TABLE.points.get(i) : model.points.get(i - nt);
            float px = p[0], py = p[1] + (i < nt ? 0f : lift), pz = p[2];
            float rx = px * cosY + pz * sinY, rz = -px * sinY + pz * cosY;
            float ry = py * cosT - rz * sinT;
            rz = py * sinT + rz * cosT + away;
            view[i] = new float[] {rx, ry, rz};
            // Whole pixels only. This is where the wobble comes from.
            screen[i] = new int[] {Math.round(cx + focal * rx / rz), Math.round(cy - focal * ry / rz)};
        }

        int total = TABLE.faces.size() + model.faces.size();
        final float[] depth = new float[total];
        Integer[] order = new Integer[total];
        int[][] faces = new int[total][];
        for (int i = 0; i < total; i++) {
            int[] f = i < TABLE.faces.size() ? TABLE.faces.get(i) : model.faces.get(i - TABLE.faces.size());
            int off = i < TABLE.faces.size() ? 0 : nt;
            faces[i] = new int[] {f[0] + off, f[1] + off, f[2] + off, f[3]};
            depth[i] = view[faces[i][0]][2] + view[faces[i][1]][2] + view[faces[i][2]][2];
            order[i] = i;
        }
        Arrays.sort(order, new Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                return Float.compare(depth[b], depth[a]); // furthest first
            }
        });

        for (Integer oi : order) {
            int[] f = faces[oi];
            float[] a = view[f[0]], b = view[f[1]], d = view[f[2]];
            // The way the face points, turned to face us whichever way round it was made.
            float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
            float vx = d[0] - a[0], vy = d[1] - a[1], vz = d[2] - a[2];
            float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6f) {
                continue;
            }
            if (nz > 0) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }
            // Light from over the left shoulder.
            float light = (nx * -0.42f + ny * 0.72f + nz * -0.55f) / len;
            int level = Math.round((0.22f + 0.78f * Math.max(0f, light)) * 4f);
            int[] s0 = screen[f[0]], s1 = screen[f[1]], s2 = screen[f[2]];
            c.tri(s0[0], s0[1], s1[0], s1[1], s2[0], s2[1], SHADE[f[3]], LiteCanvas.SOLID);
            if (level > 0) {
                c.tri(s0[0], s0[1], s1[0], s1[1], s2[0], s2[1], LIT[f[3]], Math.min(level, LiteCanvas.SOLID));
            }
        }
    }

    /** The sky: night at the top, dotted lighter band by band, and a few stars that are not always there. */
    private static void sky(LiteCanvas c, int x, int y, int w, int h, long now) {
        c.rect(x, y, w, h, SKY_TOP, LiteCanvas.SOLID);
        int band = h / 5;
        for (int i = 1; i <= 4; i++) {
            c.rect(x, y + band * i, w, i == 4 ? h - band * 4 : band, SKY_LOW, i);
        }
        int blink = (int) ((now / 420L) % 5);
        for (int i = 0; i < 7; i++) {
            if (i % 5 == blink) {
                continue;
            }
            int sx = x + 2 + LiteSketch.hash(i, 41) % Math.max(1, w - 4);
            int sy = y + 2 + LiteSketch.hash(i, 43) % Math.max(1, band * 2 - 2);
            c.rect(sx, sy, 1, 1, 0xFDFCF5, LiteCanvas.SOLID);
        }
    }
}
