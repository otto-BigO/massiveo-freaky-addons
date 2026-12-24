package com.otto.cellescanner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.File;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * A look: what differs from the standard one, and nothing else. A theme that
 * changes two colours is two lines, and gets whatever a later version of the mod
 * adds without being touched.
 *
 * Only ever how things look. Nothing in here can switch a feature on.
 */
final class Theme {

    /** What a file says it is written in. A higher number is from a newer mod. */
    static final int FORMAT = 1;

    /** What the drawing code reads: every key of the theme in use, worked out once. */
    private static volatile int[] live = new Theme("Standard").all();

    String name;
    String author = "";
    /** Where everything sits, and what has been put in. */
    Layout layout = new Layout();
    /** Icons of its own, by what they are for. Never changed, only made anew, so a copy can have the same. */
    Map<String, Icon> icons = Collections.emptyMap();
    Sky sky = Sky.PLAIN;
    /** How what is in the world is drawn. */
    Marks marks = Marks.PLAIN;
    /** What it has in place of the game's own pictures. */
    Game game = Game.PLAIN;
    /** Its letters, its sounds, and how it moves. */
    Feel feel = Feel.PLAIN;
    private final Map<ThemeKey, Integer> own = new EnumMap<ThemeKey, Integer>(ThemeKey.class);

    Theme(String name) {
        this.name = name;
    }

    static int value(ThemeKey k) {
        return live[k.ordinal()];
    }

    /** This one is what everything is drawn with from now on. */
    void use() {
        live = all();
        Layout.live = layout.live();
        Icons.live = icons;
        Sky.live = sky;
        Marks.live = marks;
        Game.live = game;
        Feel.live = feel;
    }

    /** What is drawn in here is drawn with this one, and what comes after with the one that was on. */
    void during(Runnable drawing) {
        int[] colours = live;
        Layout.Live places = Layout.live;
        Map<String, Icon> pictures = Icons.live;
        Sky over = Sky.live;
        Marks world = Marks.live;
        Game pack = Game.live;
        Feel ways = Feel.live;
        use();
        try {
            drawing.run();
        } finally {
            live = colours;
            Layout.live = places;
            Icons.live = pictures;
            Sky.live = over;
            Marks.live = world;
            Game.live = pack;
            Feel.live = ways;
        }
    }

    private int[] all() {
        int[] out = new int[ThemeKey.values().length];
        for (ThemeKey k : ThemeKey.values()) {
            out[k.ordinal()] = get(k);
        }
        return out;
    }

    int get(ThemeKey k) {
        Integer v = own.get(k);
        if (v != null) {
            return v;
        }
        ThemeKey other = k.follows();
        return other == null ? k.standard() : k.fit(get(other));
    }

    void set(ThemeKey k, int v) {
        int fits = k.fit(v);
        if (k.follows() == null && fits == k.standard()) {
            own.remove(k);
        } else {
            own.put(k, fits);
        }
    }

    /** Back to what it is in the standard look. */
    void reset(ThemeKey k) {
        own.remove(k);
    }

    boolean isStandard() {
        return own.isEmpty() && layout.isStandard() && icons.isEmpty() && sky.isPlain() && marks.isPlain() && game.isPlain() && feel.isPlain();
    }

    boolean sameLook(Theme t) {
        return own.equals(t.own) && layout.same(t.layout) && (icons == t.icons || icons.equals(t.icons)) && sky.equals(t.sky) && marks.equals(t.marks)
                && game.equals(t.game) && feel.equals(t.feel);
    }

    /** Looks like the other one from now on. The name stays. */
    void become(Theme t) {
        own.clear();
        own.putAll(t.own);
        layout = t.layout.copy();
        icons = t.icons;
        sky = t.sky;
        marks = t.marks;
        game = t.game;
        feel = t.feel;
    }

    /** Those pieces of the other one, in place of what this has of them. */
    void take(Theme t, java.util.Set<ThemeFile.Piece> what) {
        for (ThemeKey k : ThemeKey.values()) {
            if (what.contains(k.world() ? ThemeFile.Piece.WORLD : ThemeFile.Piece.COLOURS)) {
                own.remove(k);
                if (t.has(k)) {
                    own.put(k, t.get(k));
                }
            }
        }
        if (what.contains(ThemeFile.Piece.WORLD)) {
            marks = t.marks;
        }
        if (what.contains(ThemeFile.Piece.SKY)) {
            sky = t.sky;
        }
        if (what.contains(ThemeFile.Piece.GAME)) {
            game = t.game;
        }
        feel = feel.take(t.feel, what);
        layout.take(t.layout, what);
        java.util.Set<String> mine = layout.icons();
        boolean all = what.contains(ThemeFile.Piece.ICONS), places = what.contains(ThemeFile.Piece.PLACES);
        if (all && places) {
            icons = t.icons;
            return;
        }
        for (Map.Entry<String, Icon> e : t.icons.entrySet()) {
            // An icon that has been put somewhere goes with the places.
            if (mine.contains(e.getKey()) ? places || !icons.containsKey(e.getKey()) : all) {
                icon(e.getKey(), e.getValue());
            }
        }
    }

    /** Only some of it, to be shared. */
    Theme only(java.util.Set<ThemeFile.Piece> what) {
        Theme t = new Theme(name);
        t.author = author;
        t.take(this, what);
        t.marks = t.marks.shared();
        t.feel = t.feel.shared();
        return t;
    }

    /** Every picture it needs. */
    java.util.Set<String> images() {
        java.util.Set<String> all = layout.images();
        all.addAll(sky.images());
        all.addAll(marks.images());
        all.addAll(game.images());
        all.addAll(feel.images());
        return all;
    }

    /** How many it has of its own. */
    int colours() {
        return own.size() + marks.names.size();
    }

    /** The same for only those out in the world, or only the others. */
    int colours(boolean world) {
        int n = world ? marks.names.size() : 0;
        for (ThemeKey k : own.keySet()) {
            n += k.world() == world ? 1 : 0;
        }
        return n;
    }

    /** @param i null for the mod's own again */
    void icon(String id, Icon i) {
        Map<String, Icon> now = new TreeMap<String, Icon>(icons);
        if (i == null) {
            now.remove(id);
        } else if (now.size() < Icons.MOST || now.containsKey(id)) {
            now.put(id, i);
        }
        icons = now;
    }

    /** Whether it has been given one of its own. */
    boolean has(ThemeKey k) {
        return own.containsKey(k);
    }

    Theme copy(String name) {
        Theme t = new Theme(name);
        t.author = author;
        t.own.putAll(own);
        t.layout = layout.copy();
        t.icons = icons;
        t.sky = sky;
        t.marks = marks;
        t.game = game;
        t.feel = feel;
        return t;
    }

    // ---- the file --------------------------------------------------------------

    JsonObject toJson() {
        JsonObject values = new JsonObject();
        for (Map.Entry<ThemeKey, Integer> e : own.entrySet()) {
            values.add(e.getKey().id, write(e.getKey(), e.getValue()));
        }
        JsonObject o = new JsonObject();
        o.addProperty("format", FORMAT);
        o.addProperty("name", name);
        o.addProperty("author", author);
        o.add("values", values);
        if (!layout.isStandard()) {
            o.add("layout", layout.toJson());
        }
        if (!icons.isEmpty()) {
            o.add("icons", Icons.toJson(icons));
        }
        if (!sky.isPlain()) {
            o.add("sky", sky.toJson());
        }
        if (!marks.isPlain()) {
            o.add("world", marks.toJson());
        }
        if (!game.isPlain()) {
            o.add("game", game.toJson());
        }
        if (!feel.isPlain()) {
            o.add("feel", feel.toJson());
        }
        return o;
    }

    /** Null when it is not a theme, or one from a newer mod. A line that makes no sense is left out. */
    static Theme fromJson(JsonObject o) {
        return fromJson(o, null);
    }

    /** @param folder where its icons are. Null: it gets none */
    static Theme fromJson(JsonObject o, File folder) {
        try {
            if (o.get("format").getAsInt() > FORMAT) {
                return null;
            }
            Theme t = new Theme(text(o, "name", "Uden navn"));
            t.author = text(o, "author", "");
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("values").entrySet()) {
                ThemeKey k = ThemeKey.byId(e.getKey());
                Integer v = k == null ? null : read(k, e.getValue());
                if (v != null) {
                    t.set(k, v);
                }
            }
            t.layout = Layout.fromJson(o.get("layout"));
            t.sky = Sky.fromJson(o.get("sky"));
            t.marks = Marks.fromJson(o.get("world"));
            t.game = Game.fromJson(o.get("game"));
            t.feel = Feel.fromJson(o.get("feel"));
            if (folder != null) {
                t.icons = Icons.read(o.get("icons"), folder);
            }
            return t;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String text(JsonObject o, String key, String otherwise) {
        JsonElement e = o.get(key);
        String s = e == null || !e.isJsonPrimitive() ? "" : e.getAsString().replaceAll("[\\p{Cntrl}\u00a7]", "").trim();
        return s.isEmpty() ? otherwise : s.substring(0, Math.min(32, s.length()));
    }

    private static JsonPrimitive write(ThemeKey k, int v) {
        switch (k.kind) {
            case PERCENT: return new JsonPrimitive(v);
            case ARGB: return new JsonPrimitive(String.format("#%08X", v));
            case MAYBE: return new JsonPrimitive(v == -1 ? "none" : String.format("#%06X", v));
            default: return new JsonPrimitive(String.format("#%06X", v & 0xFFFFFF));
        }
    }

    private static Integer read(ThemeKey k, JsonElement e) {
        try {
            if (k.kind == ThemeKey.Kind.PERCENT) {
                return e.getAsInt();
            }
            String s = e.getAsString();
            if (k.kind == ThemeKey.Kind.MAYBE && s.equals("none")) {
                return -1;
            }
            if (!s.matches(k.kind == ThemeKey.Kind.ARGB ? "#[0-9A-Fa-f]{8}" : "#[0-9A-Fa-f]{6}")) {
                return null;
            }
            return (int) Long.parseLong(s.substring(1), 16);
        } catch (RuntimeException notThat) {
            return null;
        }
    }

    // ---- from before there were themes ---------------------------------------------

    /** The look somebody had chosen in the settings (or in a profile), as a theme. */
    static Theme fromOldSettings(JsonObject cfg, String name) {
        Theme t = new Theme(name);
        old(t, cfg, "themeAccentColor", ThemeKey.ACCENT);
        old(t, cfg, "espColorBande", ThemeKey.ESP_FRIEND);
        old(t, cfg, "espColorVagt", ThemeKey.ESP_STAFF);
        old(t, cfg, "espColorOther", ThemeKey.ESP_OTHER);
        old(t, cfg, "espGlowColor", ThemeKey.ESP_GLOW);
        if (cfg.has("themeBgAlpha")) {
            t.set(ThemeKey.OPACITY, Math.round(cfg.get("themeBgAlpha").getAsFloat() * 100));
        }
        if (cfg.has("autoMineOutlineTheme")) {
            MineOverlay.theme(cfg.get("autoMineOutlineTheme").getAsInt()).into(t);
        }
        return t;
    }

    private static void old(Theme t, JsonObject cfg, String field, ThemeKey k) {
        if (cfg.has(field)) {
            t.set(k, cfg.get(field).getAsInt());
        }
    }
}
