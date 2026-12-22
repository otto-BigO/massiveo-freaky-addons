package com.otto.cellescanner;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

/**
 * An icon somebody has drawn: up to four states, of which only the first has to
 * be there, and up to sixteen frames when it moves. Never changed, only made
 * anew, so undo is only a matter of keeping the old one.
 */
final class Icon {

    enum State { NORMAL, HOVER, ON, OFF }

    static final int[] SIZES = {12, 16, 32, 64};
    static final int FRAMES = 16;

    final int size, frames, ms;
    /** The colour that is drawn as the accent colour of the theme. -1 for none. */
    final int accent;
    /** By state and then frame. Null for a state that has not been drawn. */
    private final int[][][] px;

    private final Img[][] ready = new Img[4][];
    private int readyFor;

    private Icon(int size, int frames, int ms, int accent, int[][][] px) {
        this.size = size;
        this.frames = frames;
        this.ms = Math.max(20, Math.min(5000, ms));
        this.accent = accent < 0 ? -1 : accent & 0xFFFFFF;
        this.px = px;
    }

    /** One picture, as large as the icon. */
    static Icon of(int size, int[] argb) {
        return new Icon(size, 1, 120, -1, new int[][][] {{argb.clone()}, null, null, null});
    }

    static boolean fits(int size) {
        return Arrays.binarySearch(SIZES, size) >= 0;
    }

    boolean has(State s) {
        return px[s.ordinal()] != null;
    }

    /** What has been drawn, or for a state that has not, what it is worked out to be. Not to be changed. */
    int[] get(State s, int frame) {
        int[][] own = px[s.ordinal()];
        if (own != null) {
            return own[frame];
        }
        int[] from = px[0][frame], out = new int[from.length];
        for (int i = 0; i < out.length; i++) {
            int p = from[i];
            out[i] = s == State.HOVER ? Style.mix(p, p | ~(255 << 24), 0.3f) : s == State.OFF ? Style.fade(p, 0.55f) : p;
        }
        return out;
    }

    Icon with(State s, int frame, int[] argb) {
        int[][][] now = px.clone();
        int[][] here = new int[frames][];
        for (int f = 0; f < frames; f++) {
            here[f] = f == frame ? argb.clone() : get(s, f);
        }
        now[s.ordinal()] = here;
        return new Icon(size, frames, ms, accent, now);
    }

    /** Without what was drawn for a state. The first one stays. */
    Icon without(State s) {
        int[][][] now = px.clone();
        now[s.ordinal()] = s == State.NORMAL ? px[0] : null;
        return new Icon(size, frames, ms, accent, now);
    }

    Icon speed(int ms) {
        return new Icon(size, frames, ms, accent, px);
    }

    Icon accent(int rgb) {
        return new Icon(size, frames, ms, rgb, px);
    }

    /** One more frame, a copy of this one and right after it. The same when there is no room. */
    Icon more(int frame) {
        return frames >= FRAMES ? this : framed(frames + 1, f -> f <= frame ? f : f - 1);
    }

    Icon fewer(int frame) {
        return frames <= 1 ? this : framed(frames - 1, f -> f < frame ? f : f + 1);
    }

    private Icon framed(int n, java.util.function.IntUnaryOperator from) {
        int[][][] now = new int[4][][];
        for (int s = 0; s < 4; s++) {
            if (px[s] != null) {
                now[s] = new int[n][];
                for (int f = 0; f < n; f++) {
                    now[s][f] = px[s][from.applyAsInt(f)];
                }
            }
        }
        return new Icon(size, n, ms, accent, now);
    }

    /** In another size. Larger is whole pixels where it can be; smaller is what each new one covers. */
    Icon sized(int to) {
        int[][][] now = new int[4][][];
        for (int s = 0; s < 4; s++) {
            if (px[s] != null) {
                now[s] = new int[frames][];
                for (int f = 0; f < frames; f++) {
                    int[] a = new Img(size, size, px[s][f], false).sized(to, to).argb;
                    for (int i = 0; i < a.length; i++) {
                        a[i] = a[i] >>> 24 < 40 ? 0 : a[i];
                    }
                    now[s][f] = a;
                }
            }
        }
        return new Icon(to, frames, ms, accent, now);
    }

    /** Ready to be drawn, with the accent colour the theme has now. */
    synchronized Img img(State s, long time) {
        int rgb = Style.getAccentColor() & 0xFFFFFF, i = s.ordinal(), f = (int) (time / ms % frames);
        if (rgb != readyFor) {
            Arrays.fill(ready, null);
            readyFor = rgb;
        }
        if (ready[i] == null) {
            ready[i] = new Img[frames];
        }
        if (ready[i][f] == null) {
            int[] a = (px[i] != null ? px[i] : px[0])[f].clone();
            for (int n = 0; accent >= 0 && n < a.length; n++) {
                a[n] = (a[n] & 0xFFFFFF) == accent ? a[n] & 0xFF000000 | rgb : a[n];
            }
            Icon seen = px[i] != null ? null : new Icon(size, 1, ms, -1, new int[][][] {{a}, null, null, null});
            ready[i][f] = new Img(size, size, seen == null ? a : seen.get(s, 0), false);
        }
        return ready[i][f];
    }

    @Override
    public boolean equals(Object o) {
        if (o == this) {
            return true;
        }
        if (!(o instanceof Icon)) {
            return false;
        }
        Icon i = (Icon) o;
        return size == i.size && frames == i.frames && ms == i.ms && accent == i.accent && Arrays.deepEquals(px, i.px);
    }

    @Override
    public int hashCode() {
        return Arrays.deepHashCode(px);
    }

    // ---- the file: the frames across, the states that are drawn down --------------------

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("size", size);
        if (frames > 1) {
            o.addProperty("frames", frames);
            o.addProperty("ms", ms);
        }
        if (accent >= 0) {
            o.addProperty("accent", String.format("#%06X", accent));
        }
        JsonArray drawn = new JsonArray();
        for (State s : State.values()) {
            if (has(s)) {
                drawn.add(new com.google.gson.JsonPrimitive(s.name().toLowerCase()));
            }
        }
        o.add("states", drawn);
        return o;
    }

    void write(File to) throws IOException {
        int[] all = new int[0];
        for (int[][] state : px) {
            if (state == null) {
                continue;
            }
            int from = all.length;
            all = Arrays.copyOf(all, from + frames * size * size);
            for (int f = 0; f < frames; f++) {
                for (int y = 0; y < size; y++) {
                    System.arraycopy(state[f], y * size, all, from + (y * frames + f) * size, size);
                }
            }
        }
        int w = size * frames;
        Pictures.write(new Img[] {new Img(w, all.length / w, all, false)}, to);
    }

    static Icon read(JsonObject o, File file) throws IOException {
        int size = Place.number(o, "size", 0), n = Place.number(o, "frames", 1);
        if (!fits(size) || n < 1 || n > FRAMES || !o.has("states") || !o.get("states").isJsonArray()) {
            throw new IOException("not an icon");
        }
        boolean[] drawn = new boolean[4];
        int states = 0;
        for (JsonElement e : o.getAsJsonArray("states")) {
            for (State s : State.values()) {
                if (e.isJsonPrimitive() && e.getAsString().equals(s.name().toLowerCase()) && !drawn[s.ordinal()]) {
                    drawn[s.ordinal()] = true;
                    states++;
                }
            }
        }
        Img all = Pictures.png(file, 64 * FRAMES, 1);
        if (!drawn[0] || all.w != size * n || all.h != size * states) {
            throw new IOException("the picture does not fit");
        }
        int[][][] px = new int[4][][];
        int row = 0;
        for (int s = 0; s < 4; s++) {
            if (!drawn[s]) {
                continue;
            }
            px[s] = new int[n][size * size];
            for (int f = 0; f < n; f++) {
                for (int y = 0; y < size; y++) {
                    System.arraycopy(all.argb, (row * size + y) * all.w + f * size, px[s][f], y * size, size);
                }
            }
            row++;
        }
        String follow = Place.string(o, "accent");
        return new Icon(size, n, Place.number(o, "ms", 120),
                follow != null && follow.matches("#[0-9A-Fa-f]{6}") ? Integer.parseInt(follow.substring(1), 16) : -1, px);
    }
}
