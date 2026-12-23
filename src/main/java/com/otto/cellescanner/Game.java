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
import java.util.regex.Pattern;

/**
 * What a theme has instead of Minecraft's own pictures: blocks, items, the bar
 * at the bottom, windows, armour, and how the hand is held. Only what is drawn
 * on this screen. Never changed, only made anew.
 */
final class Game {

    /** One picture of the game's that is another one now, or has another colour, or both. */
    static final class Swap {
        /** Null for the game's own. */
        final String image;
        /** -1 for none. */
        final int tint;

        Swap(String image, int tint) {
            this.image = image;
            this.tint = tint == -1 ? -1 : tint & 0xFFFFFF;
        }

        boolean isNothing() {
            return image == null && tint == -1;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Swap && tint == ((Swap) o).tint && (image == null ? ((Swap) o).image == null : image.equals(((Swap) o).image));
        }

        @Override
        public int hashCode() {
            return tint * 31 + (image == null ? 0 : image.hashCode());
        }
    }

    static final Swap NONE = new Swap(null, -1);

    /** What is on the screen while playing, and the menus. */
    enum Slot {
        HOTBAR, CHOSEN, XP_FULL, XP, HEART, HEART_HALF, HEART_EMPTY, FOOD, FOOD_HALF, FOOD_EMPTY, ARMOUR, ARMOUR_HALF, ARMOUR_EMPTY, AIR, AIR_POP,
        CROSSHAIR, BUTTON, BUTTON_OVER, BUTTON_OFF, WINDOWS, BEHIND, MENU, LOGO;

        final String key = "gui/" + name().toLowerCase(Locale.ROOT).replace('_', '-');

        /** Small enough to be drawn a pixel at a time. */
        boolean drawn() {
            return this == CHOSEN || this == CROSSHAIR || ordinal() >= HEART.ordinal() && ordinal() <= AIR_POP.ordinal();
        }

        /** Whether it is a photo that fills the screen or a window. */
        int most() {
            return this == MENU ? 2048 : this == WINDOWS || this == LOGO || this == HOTBAR ? 1024 : drawn() ? 64 : 512;
        }
    }

    enum N {
        HAND_X("hand-x", -100, 100, 0), HAND_Y("hand-y", -100, 100, 0), HAND_Z("hand-z", -100, 100, 0),
        HAND_SIZE("hand-size", 20, 250, 100),
        /** Only how it looks: what is hit, and when, is the same. */
        SWING("swing", 25, 300, 100),
        GLINT("glint", 0, 200, 100),
        CROSSHAIR("crosshair", 25, 400, 100),
        /** How much paler the photo in windows is, so what is written on it can be read. */
        PALE("pale", 0, 90, 40),
        /** A place in SIDES: the most pixels along the side of a block. */
        FINE("fine", 0, 4, 2),
        /** Thin arms on one's own skin. */
        SLIM("slim", 0, 1, 0);

        final String id;
        final int least, most, plain;

        N(String id, int least, int most, int plain) {
            this.id = id;
            this.least = least;
            this.most = most;
            this.plain = plain;
        }
    }

    static final int[] SIDES = {16, 32, 64, 128, 256};
    static final int MOST = 200;
    static final String SKIN = "own/skin", CAPE = "own/cape";
    static final String[] PIECES = {"helmet", "chestplate", "leggings", "boots"};
    /** Every set of armour that can have a look of its own: what it is made of, and its Protection. 0 is without. */
    static final String[] SETS = {"diamond-0", "diamond-1", "diamond-2", "diamond-3", "diamond-4", "iron-0", "iron-2", "iron-3", "iron-4",
            "gold-0", "chainmail-0"};
    private static final Pattern KEY = Pattern.compile("(?:blocks|items)/[a-z0-9_]{1,64}"), WORN = Pattern.compile("worn/([a-z]+-\\d)-[12]"),
            ICON = Pattern.compile("icon/([a-z]+-\\d)-(?:helmet|chestplate|leggings|boots)");

    static final Game PLAIN = new Game(Collections.<String, Swap>emptyMap(), plain(), -1);
    /** The one of the theme in use. */
    static volatile Game live = PLAIN;

    /** By what it is: "blocks/stone", "items/apple", "gui/heart", "worn/diamond-4-1", "icon/iron-2-boots", "own/skin". */
    final Map<String, Swap> swaps;
    private final int[] numbers;
    /** The shine on enchanted things. -1 for the game's own. */
    final int glint;

    private Game(Map<String, Swap> swaps, int[] numbers, int glint) {
        this.swaps = swaps;
        this.numbers = numbers;
        this.glint = glint;
    }

    private static int[] plain() {
        int[] a = new int[N.values().length];
        for (N n : N.values()) {
            a[n.ordinal()] = n.plain;
        }
        return a;
    }

    static boolean known(String key) {
        if (key == null) {
            return false;
        }
        for (Slot s : Slot.values()) {
            if (s.key.equals(key)) {
                return true;
            }
        }
        java.util.regex.Matcher worn = WORN.matcher(key), icon = ICON.matcher(key);
        String set = worn.matches() ? worn.group(1) : icon.matches() ? icon.group(1) : null;
        return set != null ? Arrays.asList(SETS).contains(set) : key.equals(SKIN) || key.equals(CAPE) || KEY.matcher(key).matches();
    }

    static String worn(String set, int layer) {
        return "worn/" + set + "-" + layer;
    }

    static String icon(String set, String piece) {
        return "icon/" + set + "-" + piece;
    }

    /** Never null. */
    Swap get(String key) {
        Swap s = swaps.get(key);
        return s == null ? NONE : s;
    }

    Swap get(Slot s) {
        return get(s.key);
    }

    int get(N n) {
        return numbers[n.ordinal()];
    }

    float part(N n) {
        return get(n) / 100f;
    }

    /** The most pixels along the side of a block. */
    int fine() {
        return SIDES[get(N.FINE)];
    }

    Game with(String key, Swap s) {
        if (!known(key)) {
            return this;
        }
        Map<String, Swap> now = new TreeMap<String, Swap>(swaps);
        if (s == null || s.isNothing()) {
            now.remove(key);
        } else if (now.size() < MOST || now.containsKey(key)) {
            now.put(key, s);
        }
        return new Game(now, numbers, glint);
    }

    /** @param image null for the game's own */
    Game image(String key, String image) {
        return with(key, new Swap(image, get(key).tint));
    }

    /** @param rgb -1 for none */
    Game tint(String key, int rgb) {
        return with(key, new Swap(get(key).image, rgb));
    }

    Game with(N n, int v) {
        int[] a = numbers.clone();
        a[n.ordinal()] = Math.max(n.least, Math.min(n.most, v));
        return new Game(swaps, a, glint);
    }

    /** @param rgb -1 for the game's own */
    Game glint(int rgb) {
        return new Game(swaps, numbers, rgb == -1 ? -1 : rgb & 0xFFFFFF);
    }

    /** Without anything that begins with one of these. */
    Game without(String... starts) {
        Map<String, Swap> now = new TreeMap<String, Swap>(swaps);
        for (String s : starts) {
            now.keySet().removeIf(k -> k.startsWith(s));
        }
        return new Game(now, numbers, glint);
    }

    boolean isPlain() {
        return equals(PLAIN);
    }

    boolean ownHand() {
        return get(N.HAND_X) != 0 || get(N.HAND_Y) != 0 || get(N.HAND_Z) != 0 || get(N.HAND_SIZE) != 100 || get(N.SWING) != 100;
    }

    boolean ownCrosshair() {
        return !get(Slot.CROSSHAIR).isNothing() || get(N.CROSSHAIR) != 100;
    }

    boolean ownGlint() {
        return glint != -1 || get(N.GLINT) != 100;
    }

    /** Whether anything beginning with this is another one now. */
    boolean any(String start) {
        for (String k : swaps.keySet()) {
            if (k.startsWith(start)) {
                return true;
            }
        }
        return false;
    }

    Set<String> images() {
        Set<String> all = new TreeSet<String>();
        for (Swap s : swaps.values()) {
            if (s.image != null) {
                all.add(s.image);
            }
        }
        return all;
    }

    /** The picture there, as it is now, or null: none, or not read yet. */
    Img picture(String key) {
        Film f = film(get(key));
        return f == null ? null : f.at(Pictures.now(), 0);
    }

    static Film film(Swap s) {
        return s.image == null ? null : Pictures.get(s.image);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Game && glint == ((Game) o).glint && Arrays.equals(numbers, ((Game) o).numbers) && swaps.equals(((Game) o).swaps);
    }

    @Override
    public int hashCode() {
        return glint + 31 * (Arrays.hashCode(numbers) + 31 * swaps.hashCode());
    }

    // ---- what it comes to on the game's sheet of blocks and items -------------------

    /** Nothing at all, for a picture that lies on top of one that is somebody's own. */
    static final Swap GONE = new Swap(null, -1);

    /** Those on the sheet that are not as they were, by the name the game has for them. */
    Map<String, Swap> sprites() {
        Map<String, Swap> out = new TreeMap<String, Swap>();
        for (String set : SETS) {
            for (int i = 0; i < 4; i++) {
                Swap s = get(icon(set, PIECES[i]));
                if (s.isNothing()) { // one that is worn in another colour is that colour in the bag too
                    s = new Swap(null, get(worn(set, i == 2 ? 2 : 1)).tint);
                }
                if (!s.isNothing()) {
                    for (String at : bag(set, PIECES[i])) {
                        out.put(at, s);
                    }
                }
            }
        }
        for (Map.Entry<String, Swap> e : swaps.entrySet()) {
            if (KEY.matcher(e.getKey()).matches()) {
                out.put("minecraft:" + e.getKey(), e.getValue());
            }
        }
        // The green edge on the side of grass is a picture of its own, and would lie on top of the new one.
        if (get("blocks/grass_side").image != null && get("blocks/grass_side_overlay").isNothing()) {
            out.put("minecraft:blocks/grass_side_overlay", GONE);
        }
        return out;
    }

    /** What one piece of a set looks like in the bag, by the game's name for it. */
    static String[] bag(String set, String piece) {
        String of = set.substring(0, set.length() - 2);
        int level = set.charAt(set.length() - 1) - '0';
        if (level == 0) {
            return new String[] {"minecraft:items/" + (of.equals("gold") ? "gold" : of) + "_" + piece};
        }
        String end = "/" + of + "_p" + level + "_" + piece;
        return new String[] {"cellescanner:items/mesterholm" + end, "cellescanner:items/hypixel" + end};
    }

    // ---- the file --------------------------------------------------------------

    private static String rgb(int v) {
        return String.format("#%06X", v);
    }

    private static int rgb(JsonObject o, String key) {
        String s = Place.string(o, key);
        return s != null && s.matches("#[0-9A-Fa-f]{6}") ? Integer.parseInt(s.substring(1), 16) : -1;
    }

    JsonObject toJson() {
        JsonObject o = new JsonObject(), all = new JsonObject();
        for (N n : N.values()) {
            if (get(n) != n.plain) {
                o.addProperty(n.id, get(n));
            }
        }
        if (glint != -1) {
            o.addProperty("glint-colour", rgb(glint));
        }
        for (Map.Entry<String, Swap> e : swaps.entrySet()) {
            JsonObject one = new JsonObject();
            if (e.getValue().image != null) {
                one.addProperty("picture", e.getValue().image);
            }
            if (e.getValue().tint != -1) {
                one.addProperty("colour", rgb(e.getValue().tint));
            }
            all.add(e.getKey(), one);
        }
        o.add("swaps", all);
        return o;
    }

    /** What can be understood of it. Never null. */
    static Game fromJson(JsonElement e) {
        if (e == null || !e.isJsonObject()) {
            return PLAIN;
        }
        JsonObject o = e.getAsJsonObject();
        Game g = PLAIN;
        for (N n : N.values()) {
            g = g.with(n, Place.number(o, n.id, n.plain));
        }
        Map<String, Swap> all = new TreeMap<String, Swap>();
        JsonElement swaps = o.get("swaps");
        if (swaps != null && swaps.isJsonObject()) {
            for (Map.Entry<String, JsonElement> one : swaps.getAsJsonObject().entrySet()) {
                if (!known(one.getKey()) || !one.getValue().isJsonObject() || all.size() >= MOST) {
                    continue;
                }
                JsonObject is = one.getValue().getAsJsonObject();
                String image = Place.string(is, "picture");
                Swap s = new Swap(Pictures.named(image) ? image : null, rgb(is, "colour"));
                if (!s.isNothing()) {
                    all.put(one.getKey(), s);
                }
            }
        }
        return new Game(all, g.numbers, rgb(o, "glint-colour"));
    }
}
