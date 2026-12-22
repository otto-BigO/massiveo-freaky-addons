package com.otto.cellescanner;

/**
 * Works out what a line, a box or a route looks like in the way a theme wants
 * it: flat pieces with a colour in each corner, as seen from an eye. The game
 * draws them, and so does the Studio, so they look the same in both.
 *
 * Lines are strips turned to face the eye rather than lines of the graphics
 * card, since some cards draw no line wider than one pixel.
 */
final class Strokes {

    /** Four corners after each other, x y z each, and a colour for each. The arrays are used again. */
    interface Sink {
        /** @param walls one of Marks.THROUGH, FAINT and SEEN: for what comes after this */
        void next(Mark m, int walls);

        void quad(double[] at, int[] argb);

        /** @param at the lower left corner of the picture first, then round to the right */
        void picture(Img i, double[] at, int argb);
    }

    /** From here on a colour that changes with the distance is all the way to the other one. */
    private static final double FAR = 32;
    private static final int PLAIN_SECOND = -1;

    private final Sink sink;
    private final Marks marks;
    private final double ex, ey, ez;
    /** How large a pixel is one block away. */
    private final double pixel;
    private final double time;

    private Mark m;
    private int rgb, type, paint, second;
    private double alpha, width, clock;
    private final double[] at = new double[12];
    private final int[] colours = new int[4];

    /** @param ms the clock what moves goes by */
    Strokes(Sink sink, Marks marks, double ex, double ey, double ez, double pixel, long ms) {
        this.sink = sink;
        this.marks = marks;
        this.ex = ex;
        this.ey = ey;
        this.ez = ez;
        this.pixel = pixel;
        this.time = ms % 3600000 / 1000.0;
    }

    private void start(Mark m, int rgb, double alpha, double width) {
        this.m = m;
        this.rgb = rgb & 0xFFFFFF;
        this.alpha = alpha * marks.part(m, Marks.N.OPACITY);
        this.width = Math.max(1.0, width * marks.part(m, Marks.N.WIDTH));
        type = marks.get(m, Marks.N.TYPE);
        paint = marks.get(m, Marks.N.PAINT);
        second = marks.get(m, Marks.C.SECOND);
        clock = time * marks.part(m, Marks.N.SPEED);
        sink.next(m, marks.get(m, Marks.N.WALLS));
    }

    // ---- colours -----------------------------------------------------------------

    /** How much of the other colour. @param t how far along it is, 0 to 1 @param far blocks from the start */
    private static double much(int paint, double t, double far, double dist, double clock) {
        switch (paint) {
            case Marks.FADE: return t;
            case Marks.DISTANCE: return Math.max(0, Math.min(1, dist / FAR));
            case Marks.PULSE: return 0.5 - 0.5 * Math.cos(clock * Math.PI);
            case Marks.FLOW: return 0.5 - 0.5 * Math.cos((far / 4 - clock * 0.5) * 2 * Math.PI);
            default: return 0;
        }
    }

    private static int mix(int rgb, int second, double k, double alpha) {
        double a = Math.min(1, alpha);
        if (second == PLAIN_SECOND) {
            a *= 1 - 0.85 * k; // nothing chosen: it fades away
        } else {
            rgb = Style.mix(0xFF000000 | rgb, 0xFF000000 | second, (float) k);
        }
        return (int) Math.round(a * 255) << 24 | rgb & 0xFFFFFF;
    }

    private int colour(double t, double far, double x, double y, double z, double part) {
        return mix(rgb, second, paint == Marks.ONE ? 0 : much(paint, t, far, distance(x, y, z), clock), alpha * part);
    }

    /**
     * The colour of something that has one all over, such as a figure. In a few
     * steps only: what has the same colour is drawn together.
     */
    static int whole(Marks marks, Mark m, int rgb, double dist, long ms) {
        int paint = marks.get(m, Marks.N.PAINT);
        if (paint == Marks.ONE) {
            return rgb;
        }
        int second = marks.get(m, Marks.C.SECOND);
        double k = much(paint, 0, 0, dist, ms % 3600000 / 1000.0 * marks.part(m, Marks.N.SPEED));
        k = Math.round(k * 16) / 16.0;
        return Style.mix(0xFF000000 | rgb, second == -1 ? Style.mix(0xFF000000 | rgb, 0xFF000000, 0.7f) : 0xFF000000 | second, (float) k) & 0xFFFFFF;
    }

    private double distance(double x, double y, double z) {
        x -= ex;
        y -= ey;
        z -= ez;
        return Math.sqrt(x * x + y * y + z * z);
    }

    // ---- lines -------------------------------------------------------------------

    void line(Mark m, double x0, double y0, double z0, double x1, double y1, double z1, int rgb, double alpha0, double alpha1, double width) {
        start(m, rgb, 1, width);
        double len = length(x1 - x0, y1 - y0, z1 - z0);
        edge(x0, y0, z0, x1, y1, z1, 0, 1, 0, alpha0, alpha1, period(len), 0);
    }

    private static double length(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** How far there is from one dash to the next on something this long, so that it ends with one too. */
    private double period(double len) {
        double wanted = Math.max(0.3 * Math.max(1, Math.sqrt(width / 2.5)), len / 48);
        return len / (Math.max(2, Math.round(len / wanted)) - 0.4);
    }

    /**
     * A straight piece in the type that is chosen.
     *
     * @param far   how far along the whole thing it starts, in blocks
     * @param each  from one dash to the next
     * @param moved how far the dashes have moved along
     */
    private void edge(double x0, double y0, double z0, double x1, double y1, double z1, double t0, double t1, double far, double a0, double a1, double each, double moved) {
        double len = length(x1 - x0, y1 - y0, z1 - z0);
        if (len < 1e-6) {
            return;
        }
        if (type == Marks.WHOLE) {
            int n = paint == Marks.FLOW ? Math.max(1, Math.min(200, (int) Math.ceil(len / 0.4))) : paint == Marks.DISTANCE ? Math.max(1, Math.min(32, (int) Math.ceil(len / 2))) : 1;
            for (int i = 0; i < n; i++) {
                piece(x0, y0, z0, x1, y1, z1, t0, t1, far, a0, a1, len, i / (double) n, (i + 1) / (double) n);
            }
            return;
        }
        double first = Math.floor((far - moved) / each) * each + moved - far;
        for (double s = first; s < len; s += each) {
            if (type == Marks.DOTS) {
                double mid = s + each * 0.3;
                if (mid >= 0 && mid <= len) {
                    double k = mid / len;
                    dot(x0 + (x1 - x0) * k, y0 + (y1 - y0) * k, z0 + (z1 - z0) * k, t0 + (t1 - t0) * k, far + mid, a0 + (a1 - a0) * k);
                }
            } else {
                double from = Math.max(0, s), to = Math.min(len, s + each * 0.6);
                if (to > from) {
                    piece(x0, y0, z0, x1, y1, z1, t0, t1, far, a0, a1, len, from / len, to / len);
                }
            }
        }
    }

    private void piece(double x0, double y0, double z0, double x1, double y1, double z1, double t0, double t1, double far, double a0, double a1, double len, double k0, double k1) {
        double ax = x0 + (x1 - x0) * k0, ay = y0 + (y1 - y0) * k0, az = z0 + (z1 - z0) * k0;
        double bx = x0 + (x1 - x0) * k1, by = y0 + (y1 - y0) * k1, bz = z0 + (z1 - z0) * k1;
        int ca = colour(t0 + (t1 - t0) * k0, far + len * k0, ax, ay, az, a0 + (a1 - a0) * k0);
        int cb = colour(t0 + (t1 - t0) * k1, far + len * k1, bx, by, bz, a0 + (a1 - a0) * k1);
        strip(ax, ay, az, bx, by, bz, ca, cb, 0);
    }

    /** A strip that faces the eye. Something long that goes by close is cut up, since it is wide there and narrow at its ends. */
    private void strip(double ax, double ay, double az, double bx, double by, double bz, int ca, int cb, int deep) {
        double dx = bx - ax, dy = by - ay, dz = bz - az, len = length(dx, dy, dz);
        if (len < 1e-9) {
            return;
        }
        double k = Math.max(0, Math.min(1, ((ex - ax) * dx + (ey - ay) * dy + (ez - az) * dz) / (len * len)));
        double near = distance(ax + dx * k, ay + dy * k, az + dz * k);
        if (deep < 7 && len > Math.max(0.3, near)) {
            double mx = (ax + bx) / 2, my = (ay + by) / 2, mz = (az + bz) / 2;
            int c = half(ca, cb);
            strip(ax, ay, az, mx, my, mz, ca, c, deep + 1);
            strip(mx, my, mz, bx, by, bz, c, cb, deep + 1);
            return;
        }
        double vx = ex - (ax + bx) / 2, vy = ey - (ay + by) / 2, vz = ez - (az + bz) / 2;
        double sx = dy * vz - dz * vy, sy = dz * vx - dx * vz, sz = dx * vy - dy * vx, s = length(sx, sy, sz);
        if (s < 1e-9) {
            return; // seen right from its end
        }
        double wa = width / 2 * pixel * distance(ax, ay, az) / s, wb = width / 2 * pixel * distance(bx, by, bz) / s;
        put(0, ax - sx * wa, ay - sy * wa, az - sz * wa, ca);
        put(1, ax + sx * wa, ay + sy * wa, az + sz * wa, ca);
        put(2, bx + sx * wb, by + sy * wb, bz + sz * wb, cb);
        put(3, bx - sx * wb, by - sy * wb, bz - sz * wb, cb);
        sink.quad(at, colours);
    }

    private static int half(int a, int b) {
        int out = 0;
        for (int s = 0; s < 32; s += 8) {
            out |= ((a >>> s & 255) + (b >>> s & 255)) / 2 << s;
        }
        return out;
    }

    private void put(int i, double x, double y, double z, int argb) {
        at[i * 3] = x;
        at[i * 3 + 1] = y;
        at[i * 3 + 2] = z;
        colours[i] = argb;
    }

    /** Six sides, which is round at the size it has. */
    private void dot(double x, double y, double z, double t, double far, double part) {
        double vx = ex - x, vy = ey - y, vz = ez - z, d = length(vx, vy, vz);
        if (d < 1e-6) {
            return;
        }
        double flat = Math.sqrt(vx * vx + vz * vz), r = Math.max(1.5, width * 0.8) * pixel * d;
        // to the right, and up, for somebody looking at it
        double rx = flat < 1e-6 ? 1 : vz / flat, rz = flat < 1e-6 ? 0 : -vx / flat;
        double ux = vy * rz / d, uy = (vz * rx - vx * rz) / d, uz = -vy * rx / d;
        int c = colour(t, far, x, y, z, part);
        for (int half = 0; half < 2; half++) {
            for (int i = 0; i < 4; i++) {
                double a = Math.PI * half + Math.PI / 3 * i, u = Math.cos(a) * r, v = Math.sin(a) * r;
                put(i, x + rx * u + ux * v, y + uy * v, z + rz * u + uz * v, c);
            }
            sink.quad(at, colours);
        }
    }

    // ---- boxes -------------------------------------------------------------------

    /** @param fill how much is filled in, 0 to 1. What the theme says about that is asked by the caller */
    void box(Mark m, double x0, double y0, double z0, double x1, double y1, double z1, int rgb, double alpha, double width, double fill) {
        faces(m, x0, y0, z0, x1, y1, z1, rgb, fill, 63);
        start(m, rgb, alpha, width);
        int shape = marks.get(m, Marks.N.SHAPE);
        double w = x1 - x0, h = y1 - y0, d = z1 - z0;
        if (shape == Marks.BOTH) {
            double was = this.alpha, wide = this.width;
            this.alpha = was * 0.3;
            this.width = Math.max(1, wide * 0.6);
            edges(x0, y0, z0, x1, y1, z1, false);
            this.alpha = was;
            this.width = wide;
        }
        if (shape == Marks.FULL || shape == Marks.FLAT) {
            edges(x0, y0, z0, x1, y1, z1, shape == Marks.FLAT);
            return;
        }
        boolean top = shape == Marks.TOP;
        double lx = Math.min(1.5, w * 0.3), ly = Math.min(1.5, h * 0.3), lz = Math.min(1.5, d * 0.3);
        for (int i = 0; i < 8; i++) {
            boolean ax = (i & 1) == 0, ay = (i & 2) == 0, az = (i & 4) == 0;
            if (top && ay) {
                continue;
            }
            double x = ax ? x0 : x1, y = ay ? y0 : y1, z = az ? z0 : z1;
            corner(x, y, z, ax ? lx : -lx, 0, 0, w, h, d, x0, y0, z0);
            corner(x, y, z, 0, 0, az ? lz : -lz, w, h, d, x0, y0, z0);
            if (!top) {
                corner(x, y, z, 0, ay ? ly : -ly, 0, w, h, d, x0, y0, z0);
            }
        }
    }

    private void corner(double x, double y, double z, double dx, double dy, double dz, double w, double h, double d, double x0, double y0, double z0) {
        double t = up(y, y0, h), far = x - x0 + y - y0 + z - z0;
        edge(x, y, z, x + dx, y + dy, z + dz, t, up(y + dy, y0, h), far, 1, 1, period(length(dx, dy, dz)), far);
    }

    private static double up(double y, double y0, double h) {
        return h < 1e-6 ? 0 : (y - y0) / h;
    }

    private void edges(double x0, double y0, double z0, double x1, double y1, double z1, boolean flat) {
        for (int i = 0; i < 8; i++) {
            for (int axis = 0; axis < 3; axis++) {
                if ((i & 1 << axis) != 0 || flat && (axis == 1 || (i & 2) == 0)) {
                    continue;
                }
                double x = (i & 1) == 0 ? x0 : x1, y = (i & 2) == 0 ? y0 : y1, z = (i & 4) == 0 ? z0 : z1;
                side(x, y, z, axis == 0 ? x1 : x, axis == 1 ? y1 : y, axis == 2 ? z1 : z, x0, y0, z0, y1 - y0);
            }
        }
    }

    private void side(double ax, double ay, double az, double bx, double by, double bz, double x0, double y0, double z0, double h) {
        double far = ax - x0 + ay - y0 + az - z0;
        edge(ax, ay, az, bx, by, bz, up(ay, y0, h), up(by, y0, h), far, 1, 1, period(length(bx - ax, by - ay, bz - az)), far);
    }

    /** One edge of something made of several boxes. */
    void edge(Mark m, double ax, double ay, double az, double bx, double by, double bz, int rgb, double alpha, double width) {
        start(m, rgb, alpha, width);
        side(ax, ay, az, bx, by, bz, Math.min(ax, bx), Math.floor(Math.min(ay, by)), Math.min(az, bz), 1);
    }

    /** @param open which sides: down, up, north, south, west, east */
    void faces(Mark m, double x0, double y0, double z0, double x1, double y1, double z1, int rgb, double fill, int open) {
        if (fill <= 0) {
            return;
        }
        start(m, rgb, 1, 1);
        alpha = fill; // how clear the line is, is about the line
        double[] xs = {x0, x1}, ys = {y0, y1}, zs = {z0, z1};
        for (int i = 0; i < 6; i++) {
            if ((open & 1 << i) == 0) {
                continue;
            }
            int hi = i & 1;
            for (int k = 0; k < 4; k++) {
                int u = k == 1 || k == 2 ? 1 : 0, v = k >> 1;
                double x = i < 4 ? xs[u] : xs[hi], y = i < 2 ? ys[hi] : ys[v], z = i < 2 ? zs[v] : i < 4 ? zs[hi] : zs[u];
                put(k, x, y, z, colour(up(y, y0, y1 - y0), x - x0 + y - y0 + z - z0, x, y, z, 1));
            }
            sink.quad(at, colours);
        }
    }

    // ---- round and along the ground ------------------------------------------------

    void ring(Mark m, double x, double y, double z, double r, int argb, double width) {
        start(m, argb, (argb >>> 24) / 255.0, width);
        int n = 72;
        double each = 2 * r * Math.sin(Math.PI / n), dash = period(n * each);
        // As many as go up in it, so it meets itself.
        dash = n * each / Math.max(3, Math.round(n * each / dash));
        double moved = paint == Marks.FLOW ? clock % 1000 * 0.6 : 0;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            edge(x + Math.cos(a) * r, y, z + Math.sin(a) * r, x + Math.cos(b) * r, y, z + Math.sin(b) * r, i / (double) n, (i + 1.0) / n, i * each, 1, 1, dash, moved);
        }
    }

    /**
     * A way to go.
     *
     * @param to     x y z after each other, on the ground
     * @param behind how many of them have been walked already
     * @param jumps  whether the piece up to each point is a jump or a ladder
     * @param fading whether it gets fainter further along by itself
     */
    void route(Mark m, double[] to, int behind, boolean[] jumps, int rgb, double alpha, double width, boolean fading) {
        start(m, rgb, alpha, width);
        double up = marks.get(m, Marks.N.HEIGHT) / 100.0;
        int n = to.length / 3, walked = marks.get(m, Marks.C.WALKED), jump = marks.get(m, Marks.C.JUMP), goal = marks.get(m, Marks.C.GOAL);
        double range = marks.get(m, Marks.N.RANGE), all = 0;
        for (int i = behind + 1; i < n; i++) {
            all += piece(to, i);
        }
        double end = range > 0 ? Math.min(range, all) : all;
        double moved = paint == Marks.FLOW ? clock % 1000 * 1.5 : 0;
        double size = 0.34 * Math.max(0.35, Math.min(4, marks.part(m, Marks.N.WIDTH)));
        double each = type == Marks.DASHED ? 0.7 : type == Marks.DOTS ? 0.45 : type == Marks.FEET ? size * 1.5 : size * 2.4;
        Img picture = type == Marks.PICTURES ? marks.picture(m, Marks.Slot.PICTURE) : null;
        int own = this.rgb, usual = paint;
        if (walked != -1) {
            this.rgb = walked;
            paint = Marks.ONE;
            for (int i = 1; i <= behind && i < n; i++) {
                way(to, i, up, 0, 1, 0, 0.6, 0.6, each, 0, size, picture);
            }
            paint = usual;
        }
        double far = 0;
        for (int i = behind + 1; i < n && far < end; i++) {
            double len = piece(to, i), k = Math.min(1, (end - far) / Math.max(1e-9, len));
            this.rgb = jump != -1 && jumps != null && jumps[i] ? jump : own;
            double a0 = faded(far, range, fading), a1 = faded(far + len * k, range, fading);
            double x0 = to[i * 3 - 3], y0 = to[i * 3 - 2], z0 = to[i * 3 - 1];
            double[] cut = k == 1 ? to : new double[] {x0, y0, z0, x0 + (to[i * 3] - x0) * k, y0 + (to[i * 3 + 1] - y0) * k, z0 + (to[i * 3 + 2] - z0) * k};
            way(cut, k == 1 ? i : 1, up, far / Math.max(0.01, end), (far + len * k) / Math.max(0.01, end), far, a0, a1, each, moved, size, picture);
            far += len;
        }
        this.rgb = own;
        if (goal != -1 && n > 0 && (range <= 0 || all <= range)) {
            this.rgb = goal;
            type = Marks.WHOLE;
            paint = usual == Marks.PULSE ? usual : Marks.ONE;
            double x = to[n * 3 - 3], y = to[n * 3 - 2] + up, z = to[n * 3 - 1];
            edges(x - 0.42, y, z - 0.42, x + 0.42, y, z + 0.42, true);
            edges(x - 0.22, y, z - 0.22, x + 0.22, y, z + 0.22, true);
        }
    }

    private static double piece(double[] to, int i) {
        return length(to[i * 3] - to[i * 3 - 3], to[i * 3 + 1] - to[i * 3 - 2], to[i * 3 + 2] - to[i * 3 - 1]);
    }

    private static double faded(double far, double range, boolean fading) {
        if (range > 0) {
            return Math.max(0, Math.min(1, (range - far) / (range * 0.3)));
        }
        return fading ? Math.max(0.15, 1 - far / 40) : 1;
    }

    /** One straight piece of a route: a line, or what is laid along it. */
    private void way(double[] to, int i, double up, double t0, double t1, double far, double a0, double a1, double each, double moved, double size, Img picture) {
        double x0 = to[i * 3 - 3], y0 = to[i * 3 - 2] + up, z0 = to[i * 3 - 1], x1 = to[i * 3], y1 = to[i * 3 + 1] + up, z1 = to[i * 3 + 2];
        if (type <= Marks.DOTS) {
            edge(x0, y0, z0, x1, y1, z1, t0, t1, far, a0, a1, each, moved);
            return;
        }
        double len = length(x1 - x0, y1 - y0, z1 - z0);
        if (len < 1e-6) {
            return;
        }
        double fx = (x1 - x0) / len, fy = (y1 - y0) / len, fz = (z1 - z0) / len, flat = Math.sqrt(fx * fx + fz * fz);
        double rx = flat < 1e-3 ? 1 : -fz / flat, rz = flat < 1e-3 ? 0 : fx / flat;
        for (long n = (long) Math.ceil((far - moved) / each); n * each + moved - far < len; n++) {
            double s = n * each + moved - far, k = s / len;
            if (s < 0) {
                continue;
            }
            double x = x0 + (x1 - x0) * k, y = y0 + (y1 - y0) * k, z = z0 + (z1 - z0) * k;
            int c = colour(t0 + (t1 - t0) * k, far + s, x, y, z, a0 + (a1 - a0) * k);
            if (type == Marks.PICTURES && picture != null) {
                double h = size * Math.min(3, picture.h / (double) picture.w);
                lay(x, y, z, fx, fy, fz, rx, rz, -size, -h, size, -h, size, h, -size, h, c);
                sink.picture(picture, at, c | -1 >>> 8);
            } else if (type == Marks.FEET) {
                double side = (n & 1) == 0 ? -size * 0.42 : size * 0.42;
                lay(x, y, z, fx, fy, fz, rx, rz, side - size * 0.24, -size * 0.1, side + size * 0.24, -size * 0.1, side + size * 0.3, size * 0.7, side - size * 0.3, size * 0.7, c);
                sink.quad(at, colours);
                lay(x, y, z, fx, fy, fz, rx, rz, side - size * 0.2, -size * 0.65, side + size * 0.2, -size * 0.65, side + size * 0.2, -size * 0.25, side - size * 0.2, -size * 0.25, c);
                sink.quad(at, colours);
            } else {
                lay(x, y, z, fx, fy, fz, rx, rz, 0, size * 0.7, 0, size * 0.15, -size * 0.8, -size * 0.65, -size * 0.8, -size * 0.1, c);
                sink.quad(at, colours);
                lay(x, y, z, fx, fy, fz, rx, rz, 0, size * 0.7, 0, size * 0.15, size * 0.8, -size * 0.65, size * 0.8, -size * 0.1, c);
                sink.quad(at, colours);
            }
        }
    }

    /** Four corners on the ground: to the right and forward of a point, each. */
    private void lay(double x, double y, double z, double fx, double fy, double fz, double rx, double rz,
                     double r0, double f0, double r1, double f1, double r2, double f2, double r3, double f3, int c) {
        put(0, x + rx * r0 + fx * f0, y + fy * f0, z + rz * r0 + fz * f0, c);
        put(1, x + rx * r1 + fx * f1, y + fy * f1, z + rz * r1 + fz * f1, c);
        put(2, x + rx * r2 + fx * f2, y + fy * f2, z + rz * r2 + fz * f2, c);
        put(3, x + rx * r3 + fx * f3, y + fy * f3, z + rz * r3 + fz * f3, c);
    }
}
