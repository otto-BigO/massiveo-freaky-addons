package com.otto.cellescanner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a theme does besides its looks: the letters, the sounds, how things move
 * and what falls behind the window. Never changed, only made anew. The standard
 * one is how the mod is without a theme, so nothing falls and nothing is heard
 * that was not there before.
 */
final class Feel {

    enum Font {
        /** The game's own. */
        GAME, INTER, RUBIK, ARCADE, OWN;

        final String id = name().toLowerCase(Locale.ROOT);
    }

    /** What makes a sound. */
    enum Use {
        CLICK, ALARM,
        /** There is none for it until a theme has one. */
        BUBBLE,
        KILL, STOPPED;

        final String id = name().toLowerCase(Locale.ROOT);
    }

    enum Style {
        SOFT, SPRINGY, NONE;

        final String id = name().toLowerCase(Locale.ROOT);
    }

    /** How the window comes up. */
    enum Open {
        RISE, DROP, SIDE, GROW, FADE;

        final String id = name().toLowerCase(Locale.ROOT);
    }

    enum Falls {
        NOTHING(255, 255, 255), SNOW(255, 255, 255), PETALS(242, 184, 198), EMBERS(232, 137, 74), STARS(243, 231, 181), BUBBLES(191, 227, 242), RAIN(157, 185, 214),
        OWN(255, 255, 255);

        final String id = name().toLowerCase(Locale.ROOT);
        /** What they are when nobody has chosen a colour. */
        final int colour;

        Falls(int r, int g, int b) {
            colour = r << 16 | g << 8 | b;
        }
    }

    enum N {
        FONT_SIZE("font-size", 80, 120, 100),
        SPEED("speed", 25, 300, 100),
        AMOUNT("amount", 10, 300, 100),
        SIZE("size", 30, 400, 100),
        FALL("fall", 10, 400, 100),
        /** To the right, or to the left when it is under 0. */
        WIND("wind", -100, 100, 0),
        SEEN("seen", 10, 100, 70),
        /** 1: over the game too, and not only behind the window. */
        ALWAYS("always", 0, 1, 0);

        final String id;
        final int least, most, plain;

        N(String id, int least, int most, int plain) {
            this.id = id;
            this.least = least;
            this.most = most;
            this.plain = plain;
        }
    }

    /** The game's own that can be chosen. Nothing else is played, whatever a file says. */
    static final String[] SOUNDS = {"gui.button.press", "random.click", "random.wood_click", "random.pop", "random.orb", "random.levelup",
            "random.successful_hit", "random.bowhit", "random.anvil_land", "random.glass", "note.pling", "note.harp", "note.bass", "note.bd", "note.hat", "note.snare",
            "fireworks.blast", "fireworks.twinkle", "mob.cat.meow", "mob.chicken.plop", "mob.villager.yes", "mob.endermen.portal", "mob.wolf.bark"};

    /** What is heard, in place of what the mod would have played. */
    static final class Sound {
        static final int LOUD = 100, MOST = 400, LEAST = 10, LOW = 50, HIGH = 200;
        /** One of SOUNDS, the name of a file, or null for the same as before. */
        final String from;
        final int volume, pitch;

        Sound(String from, int volume, int pitch) {
            this.from = from;
            this.volume = Math.max(LEAST, Math.min(MOST, volume));
            this.pitch = Math.max(LOW, Math.min(HIGH, pitch));
        }

        boolean isNothing() {
            return from == null && volume == LOUD && pitch == LOUD;
        }

        boolean own() {
            return Extras.named(from);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Sound && Objects.equals(from, ((Sound) o).from) && volume == ((Sound) o).volume && pitch == ((Sound) o).pitch;
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(from) * 31 + volume * 401 + pitch;
        }
    }

    static final Feel PLAIN = new Feel(Font.GAME, null, Collections.<Use, Sound>emptyMap(), Style.SOFT, Open.RISE, Falls.NOTHING, -1, null, plain());
    /** The one of the theme in use. */
    static volatile Feel live = PLAIN;

    final Font font;
    /** The file with the letters, when they are somebody's own. It is kept while another is tried. */
    final String file;
    private final Map<Use, Sound> sounds;
    final Style style;
    final Open open;
    final Falls falls;
    /** -1 for what it is by itself. */
    final int colour;
    /** What falls, when it is somebody's own. */
    final String picture;
    private final int[] numbers;

    private Feel(Font font, String file, Map<Use, Sound> sounds, Style style, Open open, Falls falls, int colour, String picture, int[] numbers) {
        this.font = font;
        this.file = file;
        this.sounds = sounds;
        this.style = style;
        this.open = open;
        this.falls = falls;
        this.colour = colour;
        this.picture = picture;
        this.numbers = numbers;
    }

    private static int[] plain() {
        int[] a = new int[N.values().length];
        for (N n : N.values()) {
            a[n.ordinal()] = n.plain;
        }
        return a;
    }

    int get(N n) {
        return numbers[n.ordinal()];
    }

    float part(N n) {
        return get(n) / 100f;
    }

    /** Null when it is as it was. */
    Sound sound(Use u) {
        return sounds.get(u);
    }

    /** The colour of what falls. */
    int colour() {
        return colour == -1 ? falls.colour : colour;
    }

    Feel with(Font f) {
        return new Feel(f, file, sounds, style, open, falls, colour, picture, numbers);
    }

    /** @param name null for none, and then it is the game's again */
    Feel letters(String name) {
        return new Feel(name != null ? Font.OWN : font == Font.OWN ? Font.GAME : font, name, sounds, style, open, falls, colour, picture, numbers);
    }

    /** @param s null for the same as before */
    Feel with(Use u, Sound s) {
        Map<Use, Sound> now = new EnumMap<Use, Sound>(Use.class);
        now.putAll(sounds);
        if (s == null || s.isNothing()) {
            now.remove(u);
        } else {
            now.put(u, s);
        }
        return new Feel(font, file, now, style, open, falls, colour, picture, numbers);
    }

    Feel with(Style s) {
        return new Feel(font, file, sounds, s, open, falls, colour, picture, numbers);
    }

    Feel with(Open o) {
        return new Feel(font, file, sounds, style, o, falls, colour, picture, numbers);
    }

    Feel with(Falls f) {
        return new Feel(font, file, sounds, style, open, f, colour, picture, numbers);
    }

    /** @param rgb -1 for what it is by itself */
    Feel colour(int rgb) {
        return new Feel(font, file, sounds, style, open, falls, rgb == -1 ? -1 : rgb & 0xFFFFFF, picture, numbers);
    }

    /** @param name null for none, and then nothing falls */
    Feel picture(String name) {
        return new Feel(font, file, sounds, style, open, name != null ? Falls.OWN : falls == Falls.OWN ? Falls.NOTHING : falls, colour, name, numbers);
    }

    Feel with(N n, int v) {
        int[] a = numbers.clone();
        a[n.ordinal()] = Math.max(n.least, Math.min(n.most, v));
        return new Feel(font, file, sounds, style, open, falls, colour, picture, a);
    }

    // ---- its three pieces, that can be shared one by one ---------------------------------

    private static final N[] MOVING = {N.SPEED, N.AMOUNT, N.SIZE, N.FALL, N.WIND, N.SEEN, N.ALWAYS};

    boolean ownFont() {
        return font != Font.GAME || get(N.FONT_SIZE) != N.FONT_SIZE.plain;
    }

    boolean ownSounds() {
        return !sounds.isEmpty();
    }

    int sounds() {
        return sounds.size();
    }

    boolean ownMoves() {
        return style != Style.SOFT || open != Open.RISE || get(N.SPEED) != N.SPEED.plain;
    }

    boolean ownFalls() {
        return falls != Falls.NOTHING;
    }

    /** Those pieces of the other one, in place of what this has of them. */
    Feel take(Feel f, Set<ThemeFile.Piece> what) {
        Feel now = this;
        if (what.contains(ThemeFile.Piece.FONT)) {
            now = new Feel(f.font, f.file, now.sounds, now.style, now.open, now.falls, now.colour, now.picture, now.numbers).with(N.FONT_SIZE, f.get(N.FONT_SIZE));
        }
        if (what.contains(ThemeFile.Piece.SOUNDS)) {
            now = new Feel(now.font, now.file, f.sounds, now.style, now.open, now.falls, now.colour, now.picture, now.numbers);
        }
        if (what.contains(ThemeFile.Piece.MOVES)) {
            now = new Feel(now.font, now.file, now.sounds, f.style, f.open, f.falls, f.colour, f.picture, now.numbers);
            for (N n : MOVING) {
                now = now.with(n, f.get(n));
            }
        }
        return now;
    }

    /** Without the files that have been put in and are not in use, so nobody is sent what cannot be seen. */
    Feel shared() {
        return new Feel(font, font == Font.OWN ? file : null, sounds, style, open, falls, colour, falls == Falls.OWN ? picture : null, numbers);
    }

    /** The files of this kind that it needs. */
    Set<String> files(Extras.Kind k) {
        Set<String> all = new TreeSet<String>();
        if (k == Extras.Kind.FONT && file != null) {
            all.add(file);
        }
        for (Sound s : k == Extras.Kind.SOUND ? sounds.values() : Collections.<Sound>emptyList()) {
            if (s.own()) {
                all.add(s.from);
            }
        }
        return all;
    }

    Set<String> images() {
        return picture == null ? Collections.<String>emptySet() : Collections.singleton(picture);
    }

    boolean isPlain() {
        return equals(PLAIN);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Feel)) {
            return false;
        }
        Feel f = (Feel) o;
        return font == f.font && Objects.equals(file, f.file) && sounds.equals(f.sounds) && style == f.style && open == f.open && falls == f.falls
                && colour == f.colour && Objects.equals(picture, f.picture) && Arrays.equals(numbers, f.numbers);
    }

    @Override
    public int hashCode() {
        return Objects.hash(font, file, sounds, style, open, falls, colour, picture) * 31 + Arrays.hashCode(numbers);
    }

    // ---- the file --------------------------------------------------------------------------

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        if (font != Font.GAME) {
            o.addProperty("font", font.id);
        }
        if (file != null) {
            o.addProperty("font-file", file);
        }
        if (!sounds.isEmpty()) {
            JsonObject all = new JsonObject();
            for (Map.Entry<Use, Sound> e : sounds.entrySet()) {
                JsonObject one = new JsonObject();
                if (e.getValue().from != null) {
                    one.addProperty("from", e.getValue().from);
                }
                one.addProperty("volume", e.getValue().volume);
                one.addProperty("pitch", e.getValue().pitch);
                all.add(e.getKey().id, one);
            }
            o.add("sounds", all);
        }
        if (style != Style.SOFT) {
            o.addProperty("style", style.id);
        }
        if (open != Open.RISE) {
            o.addProperty("open", open.id);
        }
        if (falls != Falls.NOTHING) {
            o.addProperty("falls", falls.id);
        }
        if (colour != -1) {
            o.addProperty("colour", String.format("#%06X", colour));
        }
        if (picture != null) {
            o.addProperty("picture", picture);
        }
        for (N n : N.values()) {
            if (get(n) != n.plain) {
                o.addProperty(n.id, get(n));
            }
        }
        return o;
    }

    /** What can be understood of it. Never null. */
    static Feel fromJson(JsonElement e) {
        if (e == null || !e.isJsonObject()) {
            return PLAIN;
        }
        JsonObject o = e.getAsJsonObject();
        Feel f = PLAIN;
        for (N n : N.values()) {
            f = f.with(n, Place.number(o, n.id, n.plain));
        }
        String file = Place.string(o, "font-file"), picture = Place.string(o, "picture"), rgb = Place.string(o, "colour");
        file = Extras.named(file) ? file : null;
        picture = Pictures.named(picture) ? picture : null;
        Font font = Place.one(o, "font", Font.values(), Font.GAME);
        Falls falls = Place.one(o, "falls", Falls.values(), Falls.NOTHING);
        Map<Use, Sound> all = new EnumMap<Use, Sound>(Use.class);
        JsonElement sounds = o.get("sounds");
        for (Use u : sounds != null && sounds.isJsonObject() ? Use.values() : new Use[0]) {
            JsonElement one = sounds.getAsJsonObject().get(u.id);
            if (one != null && one.isJsonObject()) {
                String from = Place.string(one.getAsJsonObject(), "from");
                Sound s = new Sound(Extras.named(from) || Arrays.asList(SOUNDS).contains(from) ? from : null,
                        Place.number(one.getAsJsonObject(), "volume", Sound.LOUD), Place.number(one.getAsJsonObject(), "pitch", Sound.LOUD));
                if (!s.isNothing()) {
                    all.put(u, s);
                }
            }
        }
        return new Feel(font == Font.OWN && file == null ? Font.GAME : font, file, all, Place.one(o, "style", Style.values(), Style.SOFT),
                Place.one(o, "open", Open.values(), Open.RISE), falls == Falls.OWN && picture == null ? Falls.NOTHING : falls,
                rgb != null && rgb.matches("#[0-9A-Fa-f]{6}") ? Integer.parseInt(rgb.substring(1), 16) : -1, picture, f.numbers);
    }
}
