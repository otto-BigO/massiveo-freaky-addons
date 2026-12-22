package com.otto.cellescanner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * How a theme draws what is in the world: how thick, how clear, dashed or
 * whole. Also the colours for one player, one kind of mob or one block. Never
 * changed, only made anew. It says nothing about what is shown: that is a setting.
 */
final class Marks {

    static final int WHOLE = 0, DASHED = 1, DOTS = 2, ARROWS = 3, FEET = 4, PICTURES = 5, TYPES = 6;
    static final int BOTH = 0, FULL = 1, CORNERS = 2, TOP = 3, FLAT = 4, SHAPES = 5;
    static final int ONE = 0, DISTANCE = 1, PULSE = 2, FADE = 3, FLOW = 4, PAINTS = 5;
    static final int THROUGH = 0, FAINT = 1, SEEN = 2;
    /** Names with a colour of their own there can be. */
    static final int MOST = 200;

    enum N {
        /** In percent of what is usual, as the size of a label is too. */
        WIDTH("width", 10, 600, 100),
        OPACITY("opacity", 5, 400, 100),
        FILL("fill", 0, 100, 0),
        TYPE("type", 0, TYPES - 1, WHOLE),
        SHAPE("shape", 0, SHAPES - 1, FULL),
        PAINT("paint", 0, PAINTS - 1, ONE),
        SPEED("speed", 0, 400, 100),
        /** Over the ground, in hundredths of a block. */
        HEIGHT("height", 0, 300, 6),
        /** In blocks. 0: all of it. */
        RANGE("range", 0, 200, 0),
        WALLS("walls", 0, 2, THROUGH),
        AMOUNT("amount", 0, 400, 100),
        GRAVITY("gravity", -200, 400, 100);

        final String id;
        final int least, most, plain;

        N(String id, int least, int most, int plain) {
            this.id = id;
            this.least = least;
            this.most = most;
            this.plain = plain;
        }
    }

    /** Colours besides its own. -1 for none. */
    enum C {
        SECOND, WALKED, JUMP, GOAL;

        final String id = name().toLowerCase(Locale.ROOT);
    }

    enum Slot {
        PICTURE, HALF, EMPTY;

        static final int MOST = 256;
        final String id = name().toLowerCase(Locale.ROOT);
    }

    /** What can have a colour by its name. */
    enum Of {
        PLAYER, KIND, BLOCK;

        final String id = name().toLowerCase(Locale.ROOT);
    }

    private static final int NS = N.values().length, CS = C.values().length, SS = Slot.values().length;
    static final Marks PLAIN = new Marks(plain(), none(), new String[Mark.values().length * SS], Collections.<String, Integer>emptyMap());
    /** The one of the theme in use. */
    static volatile Marks live = PLAIN;

    private final int[] numbers, colours;
    private final String[] images;
    /** "player/mads": its colour. */
    final Map<String, Integer> names;
    private final boolean[] own = new boolean[Mark.values().length];

    private Marks(int[] numbers, int[] colours, String[] images, Map<String, Integer> names) {
        this.numbers = numbers;
        this.colours = colours;
        this.images = images;
        this.names = names;
        for (Mark m : Mark.values()) {
            boolean o = false;
            for (N n : N.values()) {
                o |= get(m, n) != m.plain(n);
            }
            for (C c : C.values()) {
                o |= get(m, c) != -1;
            }
            for (Slot s : Slot.values()) {
                o |= image(m, s) != null;
            }
            own[m.ordinal()] = o;
        }
    }

    /** How large a label is, and all else that has no line. */
    static float size(Mark m) {
        return live.part(m, N.WIDTH);
    }

    /** What lies behind the words of a label. */
    static int plate(Mark m, int argb) {
        return Math.min(255, Math.round((argb >>> 24) * live.part(m, N.OPACITY))) << 24 | argb & 0xFFFFFF;
    }

    private static int[] plain() {
        int[] a = new int[Mark.values().length * N.values().length];
        for (Mark m : Mark.values()) {
            for (N n : N.values()) {
                a[m.ordinal() * N.values().length + n.ordinal()] = m.plain(n);
            }
        }
        return a;
    }

    private static int[] none() {
        int[] a = new int[Mark.values().length * C.values().length];
        Arrays.fill(a, -1);
        return a;
    }

    /** Whether it is drawn in another way than the mod's own. Another colour alone is not. */
    boolean own(Mark m) {
        return own[m.ordinal()];
    }

    int get(Mark m, N n) {
        return numbers[m.ordinal() * NS + n.ordinal()];
    }

    /** As a part of what is usual. */
    float part(Mark m, N n) {
        return get(m, n) / 100f;
    }

    int get(Mark m, C c) {
        return colours[m.ordinal() * CS + c.ordinal()];
    }

    String image(Mark m, Slot s) {
        return images[m.ordinal() * SS + s.ordinal()];
    }

    /** The picture there, as it is now, or null: none, or not read yet. */
    Img picture(Mark m, Slot s) {
        String name = image(m, s);
        Film f = name == null ? null : Pictures.get(name);
        return f == null ? null : f.at(Pictures.now(), 0);
    }

    /** What is filled in, when the mod itself would have filled this much. */
    float fill(Mark m, float usual) {
        int is = get(m, N.FILL);
        return is == m.plain(N.FILL) ? usual : is / 100f;
    }

    /** Whether this one has a colour by its name. */
    boolean called(Of of, String name) {
        return !names.isEmpty() && name != null && names.containsKey(id(of, name));
    }

    /** The colour this one has by its name, or the one it would have had. */
    int named(Of of, String name, int otherwise) {
        if (names.isEmpty() || name == null) {
            return otherwise;
        }
        Integer c = names.get(id(of, name));
        return c == null ? otherwise : c;
    }

    static String id(Of of, String name) {
        return of.id + "/" + name.trim().toLowerCase(Locale.ROOT);
    }

    Marks with(Mark m, N n, int v) {
        if (!m.has(n)) {
            return this;
        }
        int most = n == N.TYPE ? m.types() - 1 : n == N.PAINT ? m.paints() - 1 : n.most;
        int[] a = numbers.clone();
        a[m.ordinal() * NS + n.ordinal()] = Math.max(n.least, Math.min(most, v));
        return new Marks(a, colours, images, names);
    }

    /** @param rgb -1 for none */
    Marks with(Mark m, C c, int rgb) {
        if (!m.has(c)) {
            return this;
        }
        int[] a = colours.clone();
        a[m.ordinal() * CS + c.ordinal()] = rgb == -1 ? -1 : rgb & 0xFFFFFF;
        return new Marks(numbers, a, images, names);
    }

    /** @param image null for none */
    Marks with(Mark m, Slot s, String image) {
        if (!m.has(s)) {
            return this;
        }
        String[] a = images.clone();
        a[m.ordinal() * SS + s.ordinal()] = image;
        return new Marks(numbers, colours, a, names);
    }

    /** @param rgb -1 for the one it has by itself */
    Marks with(String id, int rgb) {
        Map<String, Integer> now = new TreeMap<String, Integer>(names);
        if (rgb == -1) {
            now.remove(id);
        } else if (now.size() < MOST || now.containsKey(id)) {
            now.put(id, rgb & 0xFFFFFF);
        }
        return new Marks(numbers, colours, images, now);
    }

    /** As the mod draws it. */
    Marks without(Mark m) {
        Marks r = this;
        for (N n : N.values()) {
            r = r.with(m, n, m.plain(n));
        }
        for (C c : C.values()) {
            r = r.with(m, c, -1);
        }
        for (Slot s : Slot.values()) {
            r = r.with(m, s, null);
        }
        return r;
    }

    /** To be sent to somebody else: who one plays with is not a part of the look. */
    Marks shared() {
        Marks r = this;
        for (String id : names.keySet()) {
            r = id.startsWith(Of.PLAYER.id + "/") ? r.with(id, -1) : r;
        }
        return r;
    }

    boolean isPlain() {
        return equals(PLAIN);
    }

    Set<String> images() {
        Set<String> all = new TreeSet<String>();
        for (String s : images) {
            if (s != null) {
                all.add(s);
            }
        }
        return all;
    }

    @Override
    public boolean equals(Object o) {
        return o == this || o instanceof Marks && Arrays.equals(numbers, ((Marks) o).numbers) && Arrays.equals(colours, ((Marks) o).colours)
                && Arrays.equals(images, ((Marks) o).images) && names.equals(((Marks) o).names);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(numbers) + 31 * (Arrays.hashCode(colours) + 31 * (Arrays.hashCode(images) + 31 * names.hashCode()));
    }

    // ---- the file --------------------------------------------------------------

    JsonObject toJson() {
        JsonObject all = new JsonObject(), by = new JsonObject();
        for (Mark m : Mark.values()) {
            if (!own(m)) {
                continue;
            }
            JsonObject o = new JsonObject();
            for (N n : N.values()) {
                if (get(m, n) != m.plain(n)) {
                    o.addProperty(n.id, get(m, n));
                }
            }
            for (C c : C.values()) {
                if (get(m, c) != -1) {
                    o.addProperty(c.id, String.format("#%06X", get(m, c)));
                }
            }
            for (Slot s : Slot.values()) {
                if (image(m, s) != null) {
                    o.addProperty(s.id, image(m, s));
                }
            }
            all.add(m.id, o);
        }
        for (Map.Entry<String, Integer> e : names.entrySet()) {
            by.addProperty(e.getKey(), String.format("#%06X", e.getValue()));
        }
        if (!names.isEmpty()) {
            all.add("names", by);
        }
        return all;
    }

    /** What can be understood of it. Never null. */
    static Marks fromJson(JsonElement e) {
        Marks r = PLAIN;
        if (e == null || !e.isJsonObject()) {
            return r;
        }
        for (Mark m : Mark.values()) {
            JsonElement one = e.getAsJsonObject().get(m.id);
            if (one == null || !one.isJsonObject()) {
                continue;
            }
            JsonObject o = one.getAsJsonObject();
            for (N n : N.values()) {
                r = o.has(n.id) ? r.with(m, n, Place.number(o, n.id, m.plain(n))) : r;
            }
            for (C c : C.values()) {
                r = r.with(m, c, rgb(o, c.id));
            }
            for (Slot s : Slot.values()) {
                String image = Place.string(o, s.id);
                r = Pictures.named(image) ? r.with(m, s, image) : r;
            }
        }
        JsonElement by = e.getAsJsonObject().get("names");
        if (by != null && by.isJsonObject()) {
            Map<String, Integer> names = new TreeMap<String, Integer>();
            for (Map.Entry<String, JsonElement> one : by.getAsJsonObject().entrySet()) {
                int c = rgb(by.getAsJsonObject(), one.getKey());
                if (c != -1 && names.size() < MOST && one.getKey().length() <= 80 && one.getKey().matches("(player|kind|block)/[^\\p{Cntrl}\u00a7]+")) {
                    names.put(one.getKey(), c);
                }
            }
            r = new Marks(r.numbers, r.colours, r.images, names);
        }
        return r;
    }

    private static int rgb(JsonObject o, String key) {
        String s = Place.string(o, key);
        return s != null && s.matches("#[0-9A-Fa-f]{6}") ? Integer.parseInt(s.substring(1), 16) : -1;
    }
}
