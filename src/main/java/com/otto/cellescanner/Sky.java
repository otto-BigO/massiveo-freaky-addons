package com.otto.cellescanner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;

/**
 * The sky and the air of a theme. Only how it looks on this screen: the time and
 * the rain the rest of the mod sees are the server's. Never changed, only made anew.
 */
final class Sky {

    /** What it is made of. */
    enum Kind {
        NORMAL, COLOURS, PHOTO, AROUND, SIDES;

        final String id = name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Where a picture can be. */
    enum Slot {
        DAY(4096), NIGHT(4096), NORTH(1024), EAST(1024), SOUTH(1024), WEST(1024), UP(1024), DOWN(1024), SUN(512), MOON(512), CLOUDS(1024);

        final String id = name().toLowerCase(java.util.Locale.ROOT);
        /** No use for more pixels than this along a side. */
        final int most;

        Slot(int most) {
            this.most = most;
        }

        boolean side() {
            return ordinal() >= NORTH.ordinal() && ordinal() <= DOWN.ordinal();
        }
    }

    /** What can be measured. */
    enum N {
        TURN("turn", 0, 360, 0),
        /** Tenths of a degree in a second. */
        SPIN("spin", 0, 100, 0),
        /** How many times a photo goes round, half of them mirrored. 0: what suits its shape. */
        TIMES("times", 0, 12, 0),
        DARK("dark", 0, 100, 70),
        SUN("sun", 0, 400, 100),
        MOON("moon", 0, 400, 100),
        STARS("stars", 0, 400, 100),
        CLOUDS("clouds", 0, 100, 100),
        HEIGHT("cloud-height", 40, 250, 128),
        SPEED("cloud-speed", 0, 1000, 100),
        /** How far away the fog is, against what is usual. */
        FOG("fog", 10, 200, 100),
        /** A place in HOURS. */
        TIME("time", 0, 4, 0),
        DRY("dry", 0, 1, 0);

        final String id;
        final int least, most, plain;

        N(String id, int least, int most, int plain) {
            this.id = id;
            this.least = least;
            this.most = most;
            this.plain = plain;
        }
    }

    /** What time it always is. The first is the server's own. */
    static final int[] HOURS = {-1, 23300, 3000, 12700, 18000};

    enum Colour {
        TOP, EDGE, UNDER, NIGHT_TOP, NIGHT_EDGE, TINT, STARS, CLOUDS, FOG;

        final String id = name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }

    static final Sky PLAIN = new Sky(Kind.NORMAL, new String[Slot.values().length], plain(), none());
    /** The one of the theme in use. */
    static volatile Sky live = PLAIN;

    final Kind kind;
    private final String[] images;
    private final int[] numbers, colours;

    private Sky(Kind kind, String[] images, int[] numbers, int[] colours) {
        this.kind = kind;
        this.images = images;
        this.numbers = numbers;
        this.colours = colours;
    }

    private static int[] plain() {
        int[] a = new int[N.values().length];
        for (N n : N.values()) {
            a[n.ordinal()] = n.plain;
        }
        return a;
    }

    private static int[] none() {
        int[] a = new int[Colour.values().length];
        Arrays.fill(a, -1);
        return a;
    }

    String image(Slot s) {
        return images[s.ordinal()];
    }

    int get(N n) {
        return numbers[n.ordinal()];
    }

    /** -1 when it has none of its own. */
    int get(Colour c) {
        return colours[c.ordinal()];
    }

    Sky with(Kind k) {
        return new Sky(k, images, numbers, colours);
    }

    /** @param image null for none */
    Sky with(Slot s, String image) {
        String[] a = images.clone();
        a[s.ordinal()] = image;
        return new Sky(kind, a, numbers, colours);
    }

    Sky with(N n, int v) {
        int[] a = numbers.clone();
        a[n.ordinal()] = Math.max(n.least, Math.min(n.most, v));
        return new Sky(kind, images, a, colours);
    }

    /** @param rgb -1 for none */
    Sky with(Colour c, int rgb) {
        int[] a = colours.clone();
        a[c.ordinal()] = rgb == -1 ? -1 : rgb & 0xFFFFFF;
        return new Sky(kind, images, numbers, a);
    }

    boolean isPlain() {
        return equals(PLAIN);
    }

    /** Whether the sky itself has to be drawn by us. */
    boolean own() {
        return kind != Kind.NORMAL || image(Slot.SUN) != null || image(Slot.MOON) != null || get(N.SUN) != 100 || get(N.MOON) != 100
                || get(N.STARS) != 100 || get(Colour.STARS) != -1;
    }

    /** The same for the clouds. */
    boolean ownClouds() {
        return image(Slot.CLOUDS) != null || get(N.CLOUDS) != 100 || get(N.HEIGHT) != 128 || get(N.SPEED) != 100 || get(Colour.CLOUDS) != -1;
    }

    /** Every picture that is put in, also those that are not shown with this kind. */
    Set<String> images() {
        Set<String> all = new TreeSet<String>();
        for (String s : images) {
            if (s != null) {
                all.add(s);
            }
        }
        return all;
    }

    /** The film in there, or null: none, or not read yet. */
    Film film(Slot s) {
        String name = image(s);
        return name == null ? null : Pictures.get(name);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Sky && kind == ((Sky) o).kind && Arrays.equals(images, ((Sky) o).images)
                && Arrays.equals(numbers, ((Sky) o).numbers) && Arrays.equals(colours, ((Sky) o).colours);
    }

    @Override
    public int hashCode() {
        return kind.hashCode() + 31 * (Arrays.hashCode(images) + 31 * (Arrays.hashCode(numbers) + 31 * Arrays.hashCode(colours)));
    }

    // ---- the file --------------------------------------------------------------

    JsonObject toJson() {
        JsonObject o = new JsonObject(), pictures = new JsonObject(), tints = new JsonObject();
        o.addProperty("kind", kind.id);
        for (Slot s : Slot.values()) {
            if (image(s) != null) {
                pictures.addProperty(s.id, image(s));
            }
        }
        for (N n : N.values()) {
            if (get(n) != n.plain) {
                o.addProperty(n.id, get(n));
            }
        }
        for (Colour c : Colour.values()) {
            if (get(c) != -1) {
                tints.addProperty(c.id, String.format("#%06X", get(c)));
            }
        }
        o.add("pictures", pictures);
        o.add("colours", tints);
        return o;
    }

    /** What can be understood of it. Never null. */
    static Sky fromJson(JsonElement e) {
        Sky s = PLAIN;
        if (e == null || !e.isJsonObject()) {
            return s;
        }
        JsonObject o = e.getAsJsonObject();
        for (Kind k : Kind.values()) {
            if (k.id.equals(Place.string(o, "kind"))) {
                s = s.with(k);
            }
        }
        for (N n : N.values()) {
            s = s.with(n, Place.number(o, n.id, n.plain));
        }
        JsonObject pictures = object(o, "pictures"), tints = object(o, "colours");
        for (Slot at : Slot.values()) {
            String image = Place.string(pictures, at.id);
            if (Pictures.named(image)) {
                s = s.with(at, image);
            }
        }
        for (Colour c : Colour.values()) {
            String rgb = Place.string(tints, c.id);
            if (rgb != null && rgb.matches("#[0-9A-Fa-f]{6}")) {
                s = s.with(c, Integer.parseInt(rgb.substring(1), 16));
            }
        }
        return s;
    }

    private static JsonObject object(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }
}
