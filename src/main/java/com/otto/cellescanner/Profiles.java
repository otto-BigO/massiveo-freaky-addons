package com.otto.cellescanner;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Settings saved under a name, "Mine" or "PvP", and switched between with one key.
 *
 * A profile is every setting that is a single value: switches, colours, sizes.
 * Lists (your celler, the bande, staff) are the same in every profile, and so is
 * where things stand on the screen. The bots that move the player are never
 * switched by a profile: a key press is not a good reason for Auto Mine to start.
 */
final class Profiles {

    /** Never in a profile. */
    private static final Pattern KEEP = Pattern.compile("^(firstRun|mineProfileIndex|riskSeen|language"
            + "|majesticaSelectedWeaponId|profile|gridPeriodMs|gridPhaseMs|ironPerDbRatio|timingLogEnabled"
            + "|chestAlarmKeyword|autoMineLeaveCommand|freecamEnabled|autoMineEnabled|fastMineEnabled|autoFishEnabled"
            + "|autoCrateEnabled|farmBotEnabled|antiAfkEnabled|autoTrashEnabled|celleBuyerEnabled|myCelleWarn"
            + "|modSignalSend|modSignalTold|themeAccentColor|themeBgAlpha|espColorBande|espColorVagt|espColorOther"
            + "|espGlowColor|autoMineOutlineTheme)$"
            + "|^(mineArea|autoUpdate|debug)|[XY]$");

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static File file;
    private static final Map<String, JsonObject> SAVED = new LinkedHashMap<String, JsonObject>();

    private Profiles() {
    }

    static void init(File dir) {
        file = new File(dir, "cellescanner_profiles.json");
        SAVED.clear();
        if (!file.exists()) {
            return;
        }
        FileReader r = null;
        try {
            r = new FileReader(file);
            JsonElement root = new JsonParser().parse(r);
            if (root != null && root.isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject().entrySet()) {
                    if (e.getValue().isJsonObject()) {
                        SAVED.put(e.getKey(), e.getValue().getAsJsonObject());
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[CelleScanner] Profiles not read: " + e);
        } finally {
            close(r);
        }
    }

    /** Profiles from before there were themes have colours of their own. Each becomes a theme. */
    static void giveThemes() {
        boolean any = false;
        for (Map.Entry<String, JsonObject> e : SAVED.entrySet()) {
            if (!e.getValue().has("theme")) {
                e.getValue().addProperty("theme", ThemeStore.fromOldSettings(e.getValue(), e.getKey()));
                any = true;
            }
        }
        if (any) {
            write();
        }
    }

    static List<String> names() {
        return new ArrayList<String>(SAVED.keySet());
    }

    /** The settings that go in a profile, as they are now. */
    static JsonObject take(CelleConfig cfg) {
        JsonObject all = GSON.toJsonTree(cfg).getAsJsonObject(), out = new JsonObject();
        for (Map.Entry<String, JsonElement> e : all.entrySet()) {
            if (e.getValue().isJsonPrimitive() && !KEEP.matcher(e.getKey()).find()) {
                out.add(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    /** Puts these settings in. Anything the profile does not have stays as it is. */
    static void put(CelleConfig cfg, JsonObject profile) {
        for (Map.Entry<String, JsonElement> e : profile.entrySet()) {
            if (KEEP.matcher(e.getKey()).find() || !e.getValue().isJsonPrimitive()) {
                continue;
            }
            try {
                Field f = CelleConfig.class.getField(e.getKey());
                if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) {
                    continue;
                }
                JsonPrimitive p = e.getValue().getAsJsonPrimitive();
                Class<?> t = f.getType();
                if (t == boolean.class || t == Boolean.class) {
                    f.set(cfg, Boolean.valueOf(p.getAsBoolean()));
                } else if (t == int.class || t == Integer.class) {
                    f.set(cfg, Integer.valueOf(p.getAsInt()));
                } else if (t == long.class) {
                    f.setLong(cfg, p.getAsLong());
                } else if (t == float.class) {
                    f.setFloat(cfg, p.getAsFloat());
                } else if (t == double.class) {
                    f.setDouble(cfg, p.getAsDouble());
                } else if (t == String.class) {
                    f.set(cfg, p.getAsString());
                }
            } catch (Exception ignored) {
                // a setting that is gone since the profile was saved
            }
        }
    }

    static void save(String name) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            return;
        }
        SAVED.put(n, take(cfg));
        cfg.profile = n;
        cfg.save();
        write();
        Toasts.show("Profil", "Gemt: " + n);
    }

    static void use(String name) {
        JsonObject p = SAVED.get(name);
        if (p == null) {
            return;
        }
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        put(cfg, p);
        cfg.profile = name;
        cfg.save();
        ThemeStore.sync();
        Toasts.show("Profil", name);
    }

    /** The next one after the one in use. */
    static void next() {
        List<String> all = names();
        if (all.isEmpty()) {
            Toasts.show("Profil", "Ingen profiler endnu. Gem en under tandhjulet.");
            return;
        }
        use(all.get((all.indexOf(MassiveOsFreakyAddons.config.profile) + 1) % all.size()));
    }

    static void delete(String name) {
        if (SAVED.remove(name) != null) {
            if (name.equals(MassiveOsFreakyAddons.config.profile)) {
                MassiveOsFreakyAddons.config.profile = "";
                MassiveOsFreakyAddons.config.save();
            }
            write();
        }
    }

    private static void write() {
        if (file == null) {
            return;
        }
        try {
            File tmp = new File(file.getPath() + ".tmp");
            FileWriter w = new FileWriter(tmp);
            try {
                JsonObject root = new JsonObject();
                for (Map.Entry<String, JsonObject> e : SAVED.entrySet()) {
                    root.add(e.getKey(), e.getValue());
                }
                GSON.toJson(root, w);
            } finally {
                w.close();
            }
            java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.err.println("[CelleScanner] Profiles not saved: " + e);
        }
    }

    private static void close(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Exception ignored) {
            }
        }
    }
}
