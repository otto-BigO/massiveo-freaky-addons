package com.otto.cellescanner;

/** Finds the colours of a theme in a photo: calm ones, and always such that the writing can be read. */
final class Palette {

    private Palette() {
    }

    /** Makes the picture the background of the menu, and gives everything colours that go with it. */
    static void into(Theme t, Film f) {
        Img small = f.frames[0].sized(48, 48);
        double[] weight = new double[24], hx = new double[24], hy = new double[24], sat = new double[24];
        double r = 0, g = 0, b = 0;
        for (int p : small.argb) {
            float[] v = hsv(p);
            // What has colour counts, and neither what is nearly black nor what is nearly white.
            double w = v[1] * v[1] * (1 - Math.abs(v[2] - 0.6)) * (p >>> 24) / 255.0;
            int i = Math.min(23, (int) (v[0] * 24));
            weight[i] += w;
            hx[i] += w * Math.cos(v[0] * 2 * Math.PI);
            hy[i] += w * Math.sin(v[0] * 2 * Math.PI);
            sat[i] += w * v[1];
            r += p >> 16 & 255;
            g += p >> 8 & 255;
            b += p & 255;
        }
        int best = 0;
        double most = -1;
        for (int i = 0; i < 24; i++) {
            double sum = weight[i] + 0.5 * (weight[(i + 1) % 24] + weight[(i + 23) % 24]);
            if (sum > most) {
                most = sum;
                best = i;
            }
        }
        int n = small.argb.length;
        float[] mean = hsv(255 << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n));
        boolean grey = weight[best] < n * 0.004;
        float hue = grey ? mean[0] : (float) ((Math.atan2(hy[best], hx[best]) / (2 * Math.PI) + 1) % 1.0);
        float full = grey ? 0.12f : (float) Math.max(0.22, Math.min(0.48, sat[best] / weight[best] * 0.7));
        float tint = Math.min(0.32f, mean[1] * 0.6f);

        int window = colour(mean[0], tint, 0.10f), accent = colour(hue, full, 0.76f);
        for (float v = 0.76f; contrast(accent, window) < 4.5 && v < 1f; v += 0.04f) {
            accent = colour(hue, full, v);
        }
        int text = colour(hue, 0.03f, 0.97f), dim = colour(hue, 0.06f, 0.80f);
        t.set(ThemeKey.ACCENT, accent);
        t.set(ThemeKey.WINDOW, window);
        t.set(ThemeKey.LINE, colour(mean[0], tint, 0.27f));
        t.set(ThemeKey.TEXT, text);
        t.set(ThemeKey.TEXT_DIM, dim);
        t.set(ThemeKey.TEXT_LIST, colour(hue, 0.05f, 0.86f));
        t.set(ThemeKey.TEXT_ITEM, colour(hue, 0.04f, 0.91f));
        t.set(ThemeKey.TEXT_FAINT, colour(hue, 0.07f, 0.70f));
        t.set(ThemeKey.BUTTON, colour(mean[0], tint, 0.21f));
        t.set(ThemeKey.BUTTON_HOVER, colour(mean[0], tint, 0.28f));
        t.set(ThemeKey.BUTTON_PRESS, colour(mean[0], tint, 0.38f));
        t.set(ThemeKey.BUTTON_OFF, colour(mean[0], tint, 0.13f));
        t.set(ThemeKey.SWITCH_OFF, colour(mean[0], tint, 0.26f));
        t.set(ThemeKey.FIELD, colour(mean[0], tint, 0.07f));

        t.set(ThemeKey.OPACITY, 90);
        t.layout.put(Part.WINDOW_CARD, new Cover(Pictures.add(f)).with(Cover.BLUR, 2).with(Cover.DIM, dim(small, dim)));
    }

    /** How much darker the picture has to be for this colour to be read all over it. */
    static int dim(Img small, int writing) {
        Img soft = small.sized(16, 16);
        for (int dim = 30; dim < 95; dim += 5) {
            int light = Math.round(255 * (100 - dim) / 100f), low = 0;
            for (int p : soft.argb) {
                low += contrast(writing, Img.times(p, 255 << 24 | light << 16 | light << 8 | light)) < 4.5 ? 1 : 0;
            }
            if (low == 0) {
                return dim;
            }
        }
        return 95;
    }

    /** The same colour, moved no further towards white or black than it takes to be read on this. */
    static int readable(int rgb, int on, double least) {
        int to = contrast(0xFFFFFF, on) > contrast(0, on) ? 0xFFFFFF : 0, out = rgb;
        for (int i = 1; i <= 20 && contrast(out, on) < least; i++) {
            out = Style.mix(0xFF000000 | rgb, 0xFF000000 | to, i / 20f) & 0xFFFFFF;
        }
        return out;
    }

    /** How well one can be read on the other: 1 is not at all, 21 is black on white, and 4.5 is enough. */
    static double contrast(int a, int b) {
        double x = light(a), y = light(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double light(int rgb) {
        double sum = 0;
        double[] share = {0.0722, 0.7152, 0.2126};
        for (int i = 0; i < 3; i++) {
            double v = (rgb >> i * 8 & 255) / 255.0;
            sum += share[i] * (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    private static int colour(float hue, float sat, float val) {
        return 255 << 24 | StudioUi.rgb(hue, sat, val);
    }

    static float[] hsv(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, max = Math.max(r, Math.max(g, b));
        float d = max - Math.min(r, Math.min(g, b)), hue = 0;
        if (d > 0) {
            hue = max == r ? (g - b) / d : max == g ? 2 + (b - r) / d : 4 + (r - g) / d;
        }
        return new float[] {(hue / 6f + 1f) % 1f, max == 0 ? 0 : d / max, max / 255f};
    }
}
