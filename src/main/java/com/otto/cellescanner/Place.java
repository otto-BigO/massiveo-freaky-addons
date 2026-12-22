package com.otto.cellescanner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Objects;

/**
 * Where a part sits on its surface and how it is written. It is tied to an edge
 * or the middle, so it sits right on every size of screen and box. FILL reaches
 * from one edge to the other: x and w are then the room left on each side, and
 * y and h the same up and down.
 */
final class Place {

    enum Side { LEFT, MIDDLE, RIGHT, FILL }

    enum Edge { TOP, MIDDLE, BOTTOM, FILL }

    static final int FAR = 600, MAX_TEXT = 80;

    Side side = Side.LEFT;
    Edge edge = Edge.TOP;
    int x, y;
    /** 0: as large as what is in it. For text, w is the most it may take. */
    int w, h;
    /** The writing, in percent of normal. */
    int size = 100;
    /** -1: the colour the theme gives it. */
    int rgb = -1;
    boolean shadow, shown = true;
    /** Over the others when above 0, under them when below. */
    int layer;
    /** The writing itself, with {names} for what changes. Null: as the mod writes it. */
    String text;

    Place(Side side, int x, Edge edge, int y, int w, int h) {
        this.side = side;
        this.edge = edge;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    Place shadow() {
        shadow = true;
        return this;
    }

    /** Not there unless a theme says so. */
    Place hidden() {
        shown = false;
        return this;
    }

    Place copy() {
        Place p = new Place(side, x, edge, y, w, h);
        p.size = size;
        p.rgb = rgb;
        p.shadow = shadow;
        p.shown = shown;
        p.layer = layer;
        p.text = text;
        return p;
    }

    /** Moved this far to the right and down, whatever it is tied to. */
    Place moved(int dx, int dy) {
        Place p = copy();
        p.x += side == Side.RIGHT ? -dx : dx;
        p.w -= side == Side.FILL ? dx : 0;
        p.y += edge == Edge.BOTTOM ? -dy : dy;
        p.h -= edge == Edge.FILL ? dy : 0;
        return p;
    }

    /** Where that is, for something this large. Never outside the surface, nor larger than it. */
    Box on(Box s, int cw, int ch, int least) {
        int bw = side == Side.FILL ? s.w - x - w : w > 0 ? w : cw;
        int bh = edge == Edge.FILL ? s.h - y - h : h > 0 ? h : ch;
        bw = Math.min(s.w, Math.max(bw, least));
        bh = Math.min(s.h, Math.max(bh, least));
        int bx = side == Side.RIGHT ? s.w - x - bw : side == Side.MIDDLE ? (s.w - bw) / 2 + x : x;
        int by = edge == Edge.BOTTOM ? s.h - y - bh : edge == Edge.MIDDLE ? (s.h - bh) / 2 + y : y;
        return new Box(s.x + Math.max(0, Math.min(s.w - bw, bx)), s.y + Math.max(0, Math.min(s.h - bh, by)), bw, bh);
    }

    /** Within what is allowed, so a file cannot ask for anything silly. */
    Place fit(Part.Kind kind) {
        x = clamp(x, side == Side.MIDDLE ? -FAR : 0, FAR);
        y = clamp(y, edge == Edge.MIDDLE ? -FAR : 0, FAR);
        w = clamp(w, 0, FAR);
        h = clamp(h, 0, FAR);
        layer = clamp(layer, -99, 99);
        if (kind == Part.Kind.TEXT) {
            size = clamp(size, 50, 400);
            h = 0;
            edge = edge == Edge.FILL ? Edge.TOP : edge;
            text = text == null ? null : clean(text);
        } else {
            size = 100;
            shadow = false;
            text = null;
        }
        rgb = kind == Part.Kind.TEXT || kind == Part.Kind.BOX ? rgb < 0 ? -1 : rgb & 0xFFFFFF : -1;
        return this;
    }

    private static int clamp(int v, int from, int to) {
        return Math.max(from, Math.min(to, v));
    }

    static String clean(String s) {
        s = s.replaceAll("[\\p{Cntrl}\u00a7]", "");
        return s.substring(0, Math.min(MAX_TEXT, s.length()));
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Place)) {
            return false;
        }
        Place p = (Place) o;
        return side == p.side && edge == p.edge && x == p.x && y == p.y && w == p.w && h == p.h && size == p.size
                && rgb == p.rgb && shadow == p.shadow && shown == p.shown && layer == p.layer && Objects.equals(text, p.text);
    }

    @Override
    public int hashCode() {
        return Objects.hash(side, edge, x, y, w, h, size, rgb, shadow, shown, layer, text);
    }

    // ---- the file --------------------------------------------------------------

    /** Only what is different from the other one. */
    JsonObject toJson(Place from) {
        JsonObject o = new JsonObject();
        if (side != from.side) o.addProperty("side", side.name().toLowerCase());
        if (edge != from.edge) o.addProperty("edge", edge.name().toLowerCase());
        if (x != from.x) o.addProperty("x", x);
        if (y != from.y) o.addProperty("y", y);
        if (w != from.w) o.addProperty("w", w);
        if (h != from.h) o.addProperty("h", h);
        if (size != from.size) o.addProperty("size", size);
        if (rgb != from.rgb) o.addProperty("color", rgb < 0 ? "none" : String.format("#%06X", rgb));
        if (shadow != from.shadow) o.addProperty("shadow", shadow);
        if (shown != from.shown) o.addProperty("shown", shown);
        if (layer != from.layer) o.addProperty("layer", layer);
        if (text != null && !text.equals(from.text)) o.addProperty("text", text);
        return o;
    }

    /** The other one with what the file says changed. What makes no sense is left as it was. */
    static Place read(JsonObject o, Place from) {
        Place p = from.copy();
        p.side = one(o, "side", Side.values(), p.side);
        p.edge = one(o, "edge", Edge.values(), p.edge);
        p.x = number(o, "x", p.x);
        p.y = number(o, "y", p.y);
        p.w = number(o, "w", p.w);
        p.h = number(o, "h", p.h);
        p.size = number(o, "size", p.size);
        p.layer = number(o, "layer", p.layer);
        p.shadow = bool(o, "shadow", p.shadow);
        p.shown = bool(o, "shown", p.shown);
        String s = string(o, "color");
        if (s != null && s.matches("#[0-9A-Fa-f]{6}")) {
            p.rgb = Integer.parseInt(s.substring(1), 16);
        } else if ("none".equals(s)) {
            p.rgb = -1;
        }
        s = string(o, "text");
        p.text = s == null ? p.text : s;
        return p;
    }

    static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }

    static int number(JsonObject o, String key, int otherwise) {
        try {
            return o.has(key) ? o.get(key).getAsInt() : otherwise;
        } catch (RuntimeException notThat) {
            return otherwise;
        }
    }

    private static boolean bool(JsonObject o, String key, boolean otherwise) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : otherwise;
    }

    static <E extends Enum<E>> E one(JsonObject o, String key, E[] all, E otherwise) {
        String s = string(o, key);
        for (E e : all) {
            if (e.name().equalsIgnoreCase(s)) {
                return e;
            }
        }
        return otherwise;
    }
}
