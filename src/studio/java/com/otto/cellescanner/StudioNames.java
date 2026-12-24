package com.otto.cellescanner;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What everything that can be changed is called, in both languages, and what belongs together. Read from names.txt. */
final class StudioNames {

    private static final Map<String, String[]> NAMES = new HashMap<String, String[]>();
    /** The colours in the order they are shown, by the id of their group. */
    static final Map<String, List<ThemeKey>> GROUPS = new LinkedHashMap<String, List<ThemeKey>>();

    /** What the mod writes by itself, as somebody would have written it. Only for texts that can be rewritten. */
    private static final Map<Part, String> TEMPLATES = new EnumMap<Part, String>(Part.class);

    /** The colours a surface is mostly made of. */
    private static final Map<Surface, ThemeKey[]> USED = new EnumMap<Surface, ThemeKey[]>(Surface.class);

    static {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    StudioNames.class.getResourceAsStream("/assets/freakythemestudio/names.txt"), "UTF-8"));
            try {
                List<ThemeKey> group = null;
                for (String line = r.readLine(); line != null; line = r.readLine()) {
                    String[] p = line.split(" = ");
                    if (line.startsWith("#") || p.length != 3) {
                        continue;
                    }
                    NAMES.put(p[0], new String[] {p[1], p[2]});
                    if (p[0].startsWith("group:")) {
                        GROUPS.put(p[0], group = new ArrayList<ThemeKey>());
                    } else if (p[0].startsWith("key:")) {
                        ThemeKey k = ThemeKey.byId(p[0].substring(4));
                        if (k != null && group != null) {
                            group.add(k);
                        }
                    }
                }
            } finally {
                r.close();
            }
        } catch (IOException e) {
            System.err.println("[Theme Studio] No names: " + e);
        }

        for (Part p : new Part[] {Part.LIST_NAME, Part.PAGE_TITLE, Part.ROW_NAME, Part.BOT_NAME}) {
            TEMPLATES.put(p, "{navn}");
        }
        for (Part p : new Part[] {Part.CARD_TITLE, Part.BUBBLE_TITLE, Part.CELLE_TITLE, Part.PVP_TITLE, Part.DEBUG_TITLE}) {
            TEMPLATES.put(p, "{titel}");
        }
        TEMPLATES.put(Part.PAGE_STATUS, "{status}");
        TEMPLATES.put(Part.CARD_COUNT, "{antal}");
        TEMPLATES.put(Part.BOT_TIME, "{tid}");
        TEMPLATES.put(Part.BOT_STATUS, "{status}");
        TEMPLATES.put(Part.GUIDE_STEP, "{trin}");
        TEMPLATES.put(Part.GUIDE_TELL, "{besked}");
        TEMPLATES.put(Part.GUIDE_KEYS, "{taster}");
        TEMPLATES.put(Part.CELLE_HEADING, "{overskrift}");
        TEMPLATES.put(Part.ARMOR_TEXT, "{tilbage}/{max}");
        TEMPLATES.put(Part.PVP_TIMER, "{timer}");
        TEMPLATES.put(Part.DEBUG_FPS, "{fps}");
        TEMPLATES.put(Part.DEBUG_MEMORY, "{hukommelse}");
        TEMPLATES.put(Part.DEBUG_THINGS, "{ting}");

        ThemeKey a = ThemeKey.ACCENT, w = ThemeKey.WINDOW, o = ThemeKey.OPACITY, l = ThemeKey.LINE, t = ThemeKey.TEXT, d = ThemeKey.TEXT_DIM;
        used(Surface.SCREEN, a, w, t, d);
        used(Surface.SKY);
        used(Surface.WORLD);
        used(Surface.BLOCKS);
        used(Surface.PLAYING);
        used(Surface.WORN);
        used(Surface.HAND);
        used(Surface.FONT);
        used(Surface.SOUNDS);
        used(Surface.MOVES);
        used(Surface.FALLS);
        used(Surface.WINDOW, a, w, o, l, ThemeKey.SHADE, t, d);
        used(Surface.HEAD, t, d, ThemeKey.ICON, ThemeKey.ICON_HOVER, ThemeKey.FIELD, ThemeKey.FIELD_EDGE);
        used(Surface.LIST_ROW, t, ThemeKey.TEXT_LIST, ThemeKey.BUTTON, a, ThemeKey.SWITCH_OFF, ThemeKey.SWITCH_DOT, ThemeKey.SWITCH_DOT_ON);
        used(Surface.PAGE, t, d, a, ThemeKey.SWITCH_OFF, ThemeKey.SCROLL);
        used(Surface.ROW, t, d, ThemeKey.BUTTON, ThemeKey.BUTTON_HOVER, ThemeKey.BUTTON_PRESS, ThemeKey.FIELD, a, ThemeKey.SWITCH_OFF,
                ThemeKey.TEXT_ITEM, ThemeKey.TEXT_FAINT);
        used(Surface.CARD, w, o, l, d, ThemeKey.TEXT_FAINT, ThemeKey.TEXT_LIST, ThemeKey.GROUP_DOT);
        used(Surface.BUBBLE, a, ThemeKey.WARN, w, t, d);
        used(Surface.BOT, a, w, t, d);
        used(Surface.GUIDE, a, w, t, d, ThemeKey.STEP);
        used(Surface.CELLE, w, o, t, d, ThemeKey.HUD_TEXT, ThemeKey.HUD_DIM);
        used(Surface.ARMOR, ThemeKey.ARMOR_OK, ThemeKey.ARMOR_LOW, ThemeKey.ARMOR_WARN);
        used(Surface.ITEMS, w, o, ThemeKey.ITEM_BEST, ThemeKey.ITEM_RARE, ThemeKey.ITEM_GOOD, ThemeKey.ITEM_PLAIN, ThemeKey.ITEM_LOST);
        used(Surface.PVP, w, o, ThemeKey.HUD_TEXT, ThemeKey.HUD_DIM, ThemeKey.HUD_ALARM);
        used(Surface.DEBUG, w, o, t, d);
    }

    private StudioNames() {
    }

    private static void used(Surface s, ThemeKey... keys) {
        USED.put(s, keys);
    }

    static List<ThemeKey> colours(Surface s) {
        return Arrays.asList(USED.get(s));
    }

    /** The measurements that belong to a surface: those whose id starts with its. */
    static List<Size> sizes(Surface s) {
        String start = s == Surface.LIST_ROW ? "list." : s.id + ".";
        List<Size> l = new ArrayList<Size>();
        for (Size z : Size.values()) {
            if (z.id.startsWith(start) || s == Surface.ROW && z == Size.ITEM) {
                l.add(z);
            }
        }
        return l;
    }

    static String template(Part p) {
        return TEMPLATES.get(p);
    }

    static String of(Surface s) {
        return named("surface:" + s.id);
    }

    static String of(Game.Slot s) {
        return named("slot:" + s.key.substring(4));
    }

    static String of(Mark m) {
        return named("mark:" + m.id);
    }

    static String of(Part p) {
        return named("part:" + p.id);
    }

    static String of(Size s) {
        return named("size:" + s.id);
    }

    static String of(ThemeKey k) {
        return named("key:" + k.id);
    }

    static String named(String id) {
        String[] n = NAMES.get(id);
        return n == null ? id : n[Lang.english() ? 1 : 0];
    }

    static boolean has(String id) {
        return NAMES.containsKey(id);
    }
}
