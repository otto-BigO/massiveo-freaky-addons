package com.otto.cellescanner;

import java.util.ArrayDeque;

/** Drawing in a square of pixels. Everything gives back a new square and leaves the old one as it was. */
final class Pixels {

    private Pixels() {
    }

    private static void dot(int[] a, int size, int x, int y, int argb, boolean mirror) {
        if (x >= 0 && y >= 0 && x < size && y < size) {
            a[y * size + x] = argb;
            if (mirror) {
                a[y * size + size - 1 - x] = argb;
            }
        }
    }

    static int[] line(int[] from, int size, int x0, int y0, int x1, int y1, int argb, boolean mirror) {
        int[] a = from.clone();
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= n; i++) {
            float t = n == 0 ? 0 : i / (float) n;
            dot(a, size, Math.round(x0 + (x1 - x0) * t), Math.round(y0 + (y1 - y0) * t), argb, mirror);
        }
        return a;
    }

    static int[] box(int[] from, int size, int x0, int y0, int x1, int y1, int argb, boolean filled, boolean mirror) {
        int[] a = from.clone();
        int l = Math.max(-1, Math.min(x0, x1)), r = Math.min(size, Math.max(x0, x1)), t = Math.max(-1, Math.min(y0, y1)), b = Math.min(size, Math.max(y0, y1));
        for (int y = t; y <= b; y++) {
            for (int x = l; x <= r; x++) {
                if (filled || x == l || x == r || y == t || y == b) {
                    dot(a, size, x, y, argb, mirror);
                }
            }
        }
        return a;
    }

    /** As large as there is room for between the two corners. */
    static int[] circle(int[] from, int size, int x0, int y0, int x1, int y1, int argb, boolean filled, boolean mirror) {
        int[] a = from.clone();
        int l = Math.min(x0, x1), r = Math.max(x0, x1), t = Math.min(y0, y1), b = Math.max(y0, y1);
        for (int y = Math.max(0, t); y <= Math.min(size - 1, b); y++) {
            for (int x = Math.max(0, l); x <= Math.min(size - 1, r); x++) {
                if (in(x, y, l, t, r, b) && (filled || !in(x - 1, y, l, t, r, b) || !in(x + 1, y, l, t, r, b)
                        || !in(x, y - 1, l, t, r, b) || !in(x, y + 1, l, t, r, b))) {
                    dot(a, size, x, y, argb, mirror);
                }
            }
        }
        return a;
    }

    private static boolean in(int x, int y, int l, int t, int r, int b) {
        double rx = (r - l + 1) / 2.0, ry = (b - t + 1) / 2.0, dx = (x + 0.5 - l - rx) / rx, dy = (y + 0.5 - t - ry) / ry;
        return dx * dx + dy * dy <= 1.0;
    }

    /** Everything of the same colour that hangs together with this one. */
    static int[] fill(int[] from, int size, int x, int y, int argb, boolean mirror) {
        if (x < 0 || y < 0 || x >= size || y >= size) {
            return from.clone();
        }
        int[] a = flood(from, size, x, y, argb);
        return mirror ? flood(a, size, size - 1 - x, y, argb) : a;
    }

    private static int[] flood(int[] from, int size, int x, int y, int argb) {
        int[] a = from.clone();
        int was = a[y * size + x];
        if (was == argb) {
            return a;
        }
        ArrayDeque<Integer> next = new ArrayDeque<Integer>();
        a[y * size + x] = argb;
        next.add(y * size + x);
        while (!next.isEmpty()) {
            int i = next.poll(), cx = i % size;
            for (int to : new int[] {cx > 0 ? i - 1 : -1, cx < size - 1 ? i + 1 : -1, i - size, i + size}) {
                if (to >= 0 && to < a.length && a[to] == was) {
                    a[to] = argb;
                    next.add(to);
                }
            }
        }
        return a;
    }

    static int[] moved(int[] from, int size, int dx, int dy) {
        int[] a = new int[from.length];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int sx = x - dx, sy = y - dy;
                a[y * size + x] = sx < 0 || sy < 0 || sx >= size || sy >= size ? 0 : from[sy * size + sx];
            }
        }
        return a;
    }

    /** @param down upside down, else left for right */
    static int[] flipped(int[] from, int size, boolean down) {
        int[] a = new int[from.length];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                a[y * size + x] = from[(down ? size - 1 - y : y) * size + (down ? x : size - 1 - x)];
            }
        }
        return a;
    }

    /** A quarter turn, the way a clock goes. */
    static int[] turned(int[] from, int size) {
        int[] a = new int[from.length];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                a[y * size + x] = from[(size - 1 - x) * size + y];
            }
        }
        return a;
    }
}
