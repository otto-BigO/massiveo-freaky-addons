package com.otto.cellescanner;

import java.util.Arrays;

/** A block turning in the middle of nothing: worked out a pixel at a time, so it needs no game. */
final class CubeView {

    static final float[] LIGHT = {1f, 0.55f, 0.82f, 0.82f, 0.64f, 0.64f};
    /** Which picture each side has: 0 and 1 are along x, 2 and 3 along y, 4 and 5 along z. */
    static final int[] IS = {4, 5, 1, 0, 2, 3};
    private Object madeOf;
    private Img made;

    /**
     * @param faces the top, the bottom, and then north, south, west and east
     * @param side  how large the picture is
     */
    Img get(Img[] faces, int side, float yaw, float pitch) {
        Object of = Arrays.asList(Arrays.asList(faces), side, Math.round(yaw), Math.round(pitch));
        if (of.equals(madeOf)) {
            return made;
        }
        double sy = Math.sin(Math.toRadians(yaw)), cy = Math.cos(Math.toRadians(yaw)), sp = Math.sin(Math.toRadians(pitch)), cp = Math.cos(Math.toRadians(pitch));
        double[] way = {-cp * sy, -sp, -cp * cy}, right = {cy, 0, -sy}, up = {-sp * sy, cp, -sp * cy};
        int[] out = new int[side * side];
        double[] from = new double[3];
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                double u = (x + 0.5) / side * 1.8 - 0.9, v = 0.9 - (y + 0.5) / side * 1.8;
                for (int n = 0; n < 3; n++) {
                    from[n] = 0.5 + right[n] * u + up[n] * v - way[n] * 3;
                }
                out[y * side + x] = hit(faces, from, way);
            }
        }
        HubGl.forget(made);
        madeOf = of;
        return made = new Img(side, side, out, false);
    }

    /** What is seen that way: through what can be seen through, the other side of it. */
    private static int hit(Img[] faces, double[] from, double[] way) {
        double in = -1e9, last = 1e9;
        int a = -1, b = -1;
        for (int n = 0; n < 3; n++) {
            if (Math.abs(way[n]) < 1e-9) {
                if (from[n] < 0 || from[n] > 1) {
                    return 0;
                }
                continue;
            }
            double t0 = -from[n] / way[n], t1 = (1 - from[n]) / way[n];
            if (Math.min(t0, t1) > in) {
                in = Math.min(t0, t1);
                a = n * 2 + (way[n] > 0 ? 0 : 1);
            }
            if (Math.max(t0, t1) < last) {
                last = Math.max(t0, t1);
                b = n * 2 + (way[n] > 0 ? 1 : 0);
            }
        }
        if (in >= last) {
            return 0;
        }
        int near = at(faces, a, from, way, in);
        return near >>> 24 == 255 ? near : GameLook.over(near, at(faces, b, from, way, last));
    }

    /** Where on its picture a spot on a side is. */
    static double[] on(int face, double x, double y, double z) {
        switch (face) {
            case 0: return new double[] {z, 1 - y};
            case 1: return new double[] {1 - z, 1 - y};
            case 2: return new double[] {x, 1 - z};
            case 3: return new double[] {x, z};
            case 4: return new double[] {1 - x, 1 - y};
            default: return new double[] {x, 1 - y};
        }
    }

    private static int at(Img[] faces, int face, double[] from, double[] way, double t) {
        double[] uv = on(face, from[0] + way[0] * t, from[1] + way[1] * t, from[2] + way[2] * t);
        int is = IS[face];
        Img i = faces[is];
        int p = i.at((float) (uv[0] * i.w), (float) (uv[1] * i.h));
        return p & 255 << 24 | GameLook.mix(p, 0, 1 - LIGHT[is]) & 0xFFFFFF;
    }
}
