package com.otto.cellescanner;

import com.google.gson.JsonObject;

import java.util.Objects;

/** A picture that fills a box: which one, what part of it, and how clear it is. Never changed, only made anew. */
final class Cover {

    static final int ZOOM = 0, X = 1, Y = 2, BLUR = 3, DIM = 4, SEE = 5;
    static final String[] IDS = {"zoom", "x", "y", "blur", "dim", "see"};
    static final int[] LEAST = {100, 0, 0, 0, 0, 5}, MOST = {800, 100, 100, 20, 95, 100}, PLAIN = {100, 50, 50, 0, 0, 100};

    final String image;
    private final int[] v;

    Cover(String image) {
        this(image, PLAIN);
    }

    private Cover(String image, int[] v) {
        this.image = image;
        this.v = v;
    }

    int get(int what) {
        return v[what];
    }

    Cover with(int what, int value) {
        int[] now = v.clone();
        now[what] = Math.max(LEAST[what], Math.min(MOST[what], value));
        return new Cover(image, now);
    }

    /** Another picture, seen the same way. */
    Cover with(String image) {
        return new Cover(image, v).with(X, 50).with(Y, 50).with(ZOOM, 100);
    }

    /** The piece of the picture that is seen in a box of this shape: x, y, width and height in its pixels. */
    float[] piece(int iw, int ih, int w, int h) {
        float k = Math.max(w / (float) iw, h / (float) ih) * v[ZOOM] / 100f, pw = w / k, ph = h / k;
        return new float[] {(iw - pw) * v[X] / 100f, (ih - ph) * v[Y] / 100f, pw, ph};
    }

    /** @param card leaves out the four corner pixels, like the box behind it */
    void draw(HubCanvas c, Box b, boolean card, float fade) {
        Film f = Pictures.get(image);
        if (f == null || b.w < 1 || b.h < 1) {
            return;
        }
        Img i = f.at(Pictures.now(), v[BLUR]);
        float[] p = piece(i.w, i.h, b.w, b.h);
        int light = Math.round(255 * (100 - v[DIM]) / 100f);
        int tint = Style.fade(255 << 24 | light << 16 | light << 8 | light, fade * v[SEE] / 100f);
        if (!card || b.h < 3 || b.w < 3) {
            c.image(i, p[0], p[1], p[2], p[3], b.x, b.y, b.w, b.h, tint);
            return;
        }
        float u = p[2] / b.w, d = p[3] / b.h;
        c.image(i, p[0] + u, p[1], p[2] - 2 * u, d, b.x + 1, b.y, b.w - 2, 1, tint);
        c.image(i, p[0], p[1] + d, p[2], p[3] - 2 * d, b.x, b.y + 1, b.w, b.h - 2, tint);
        c.image(i, p[0] + u, p[1] + p[3] - d, p[2] - 2 * u, d, b.x + 1, b.y + b.h - 1, b.w - 2, 1, tint);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Cover && image.equals(((Cover) o).image) && java.util.Arrays.equals(v, ((Cover) o).v);
    }

    @Override
    public int hashCode() {
        return Objects.hash(image, java.util.Arrays.hashCode(v));
    }

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("image", image);
        for (int i = 0; i < v.length; i++) {
            if (v[i] != PLAIN[i]) {
                o.addProperty(IDS[i], v[i]);
            }
        }
        return o;
    }

    /** Null when it does not say which picture. */
    static Cover read(JsonObject o) {
        String image = Place.string(o, "image");
        if (!Pictures.named(image)) {
            return null;
        }
        Cover c = new Cover(image);
        for (int i = 0; i < IDS.length; i++) {
            c = c.with(i, Place.number(o, IDS[i], PLAIN[i]));
        }
        return c;
    }
}
