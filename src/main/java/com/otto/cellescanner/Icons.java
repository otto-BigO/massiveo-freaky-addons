package com.otto.cellescanner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * One icon for each feature, drawn by us in icons.txt, and those a theme has
 * put in their place. In the standard look none of them are shown, apart from
 * the gear and GitHub at the top.
 */
final class Icons {

    static final String GEAR = "tandhjul", GITHUB = "github", MOD = "mod";
    /** The most of its own a theme may have. */
    static final int MOST = 200;

    /** Ours: one colour, and half of it. What colour is up to the theme. */
    static final Map<String, Img> OURS = load();
    static volatile Map<String, Icon> live = Collections.emptyMap();
    private static final Map<String, String> TITLES = new HashMap<String, String>();

    private Icons() {
    }

    private static Map<String, Img> load() {
        Map<String, Img> all = new LinkedHashMap<String, Img>();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(Icons.class.getResourceAsStream("/assets/cellescanner/icons.txt"), "UTF-8"));
            try {
                for (String id = r.readLine(); id != null; id = r.readLine()) {
                    if (id.isEmpty() || id.charAt(0) == '/') {
                        continue;
                    }
                    int[] a = new int[144];
                    for (int y = 0; y < 12; y++) {
                        String row = r.readLine();
                        for (int x = 0; x < 12; x++) {
                            a[y * 12 + x] = row.charAt(x) == '#' ? -1 : row.charAt(x) == 'o' ? Style.fade(-1, 0.5f) : 0;
                        }
                    }
                    all.put(id, new Img(12, 12, a, false));
                }
            } finally {
                r.close();
            }
        } catch (Exception e) {
            System.err.println("[CelleScanner] No icons: " + e);
        }
        return all;
    }

    static boolean named(String id) {
        return id != null && id.matches("[a-z0-9-]{1,40}") && !ThemeStore.taken(id);
    }

    static String slug(String name) {
        return name.toLowerCase().replace("æ", "ae").replace("ø", "oe").replace("å", "aa").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    /** The one for a feature, by its name in either language, or for something else the mod says. */
    static synchronized String of(String title) {
        String id = TITLES.get(title);
        if (id == null) {
            id = MOD;
            for (Hub.Entry e : HubList.all()) {
                if (e.name.equalsIgnoreCase(title) || Lang.t(e.name).equalsIgnoreCase(title)) {
                    id = slug(e.name);
                }
            }
            if (TITLES.size() > 300) {
                TITLES.clear();
            }
            TITLES.put(title, id);
        }
        return id;
    }

    /** How far to the side what is next to an icon goes for it. */
    static int room(Part p) {
        Place at = p.place();
        return at.shown && at.side == Place.Side.LEFT ? at.w + 4 : 0;
    }

    static void draw(HubCanvas c, String id, Box b, Icon.State s, float fade) {
        Icon own = live.get(id);
        Img i = own != null ? own.img(s, Pictures.now()) : OURS.get(id);
        if (i != null) {
            int side = Math.min(b.w, b.h);
            c.image(i, 0, 0, i.w, i.h, b.x + (b.w - side) / 2, b.y + (b.h - side) / 2, side, side,
                    Style.fade(own != null ? -1 : colour(s), fade));
        }
    }

    /** What ours are drawn in. */
    static int colour(Icon.State s) {
        return s == Icon.State.ON ? Style.getAccentColor() : (s == Icon.State.OFF ? ThemeKey.ICON : ThemeKey.ICON_HOVER).get();
    }

    // ---- in the folder of a theme ----------------------------------------------------

    static JsonObject toJson(Map<String, Icon> icons) {
        JsonObject o = new JsonObject();
        for (Map.Entry<String, Icon> e : icons.entrySet()) {
            o.add(e.getKey(), e.getValue().toJson());
        }
        return o;
    }

    /** Those that can be read. One that is broken is left out, and ours is there again. */
    static Map<String, Icon> read(JsonElement e, File theme) {
        Map<String, Icon> all = new TreeMap<String, Icon>();
        if (e == null || !e.isJsonObject()) {
            return all;
        }
        for (Map.Entry<String, JsonElement> one : e.getAsJsonObject().entrySet()) {
            if (!named(one.getKey()) || !one.getValue().isJsonObject() || all.size() >= MOST) {
                continue;
            }
            try {
                all.put(one.getKey(), Icon.read(one.getValue().getAsJsonObject(), file(theme, one.getKey())));
            } catch (IOException | RuntimeException broken) {
                System.err.println("[CelleScanner] Icon not read: " + one.getKey() + ": " + broken);
            }
        }
        return all;
    }

    static File file(File theme, String id) {
        return new File(theme, "icons/" + id + ".png");
    }
}
