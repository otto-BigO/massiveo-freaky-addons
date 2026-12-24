package com.otto.cellescanner;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The themes on this computer, a folder each in config/massiveo_themes, and
 * which of them is in use. The standard look is not a file and cannot be
 * changed: changing something while it is on makes a theme called "Mit look".
 */
final class ThemeStore {

    static final String STANDARD = "standard";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Map<String, Theme> ALL = new TreeMap<String, Theme>();
    /** The icons that are in the folder of each, so only those that are new are written. */
    private static final Map<String, Map<String, Icon>> SAVED = new HashMap<String, Map<String, Icon>>();
    private static File dir;
    private static String id = STANDARD;
    private static Theme now = new Theme("Standard");

    private ThemeStore() {
    }

    static void init(File configDir) {
        dir = new File(configDir, "massiveo_themes");
        Pictures.init(dir);
        ThemeFile.clear(inbox()); // one nobody answered before the game was closed
        load(true);
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (cfg.theme == null) {
            // The first start with themes: what was chosen until now becomes one.
            cfg.theme = fromOldSettings(GSON.toJsonTree(cfg).getAsJsonObject(), "Mit look");
            cfg.save();
        }
        Profiles.giveThemes();
        sync();
    }

    /** @param tidy pictures no theme uses any more are thrown out. Not while somebody can still undo */
    private static void load(boolean tidy) {
        ALL.clear();
        SAVED.clear();
        File[] folders = dir.listFiles();
        if (folders == null) {
            return;
        }
        for (File f : folders) {
            File file = new File(f, "theme.json");
            if (!file.isFile() || f.getName().startsWith(".")) {
                continue;
            }
            Theme t = null;
            try {
                InputStreamReader r = new InputStreamReader(new FileInputStream(file), "UTF-8");
                try {
                    JsonElement e = new JsonParser().parse(r);
                    t = e.isJsonObject() ? Theme.fromJson(e.getAsJsonObject(), f) : null;
                    if (tidy && t != null) {
                        Pictures.tidy(f, e.toString());
                        Extras.tidy(f, e.toString());
                    }
                } finally {
                    r.close();
                }
            } catch (Exception e) {
                System.err.println("[CelleScanner] Theme not read: " + file + ": " + e);
            }
            if (t != null) {
                ALL.put(f.getName(), t);
                SAVED.put(f.getName(), t.icons);
            }
        }
    }

    /** Reads the folder again, for somebody who has put a theme in it by hand. */
    static void reload() {
        if (dir != null) {
            load(false);
            sync();
        }
    }

    /** Puts on the theme the settings name. One that is gone gives the standard look. */
    static void sync() {
        String want = MassiveOsFreakyAddons.config.theme;
        Theme t = want == null ? null : ALL.get(want);
        id = t == null ? STANDARD : want;
        now = t == null ? new Theme("Standard") : t;
        now.use();
        for (String sound : now.feel.files(Extras.Kind.SOUND)) {
            Extras.sound(sound); // ready before it is needed
        }
    }

    static List<String> ids() {
        List<String> out = new ArrayList<String>();
        out.add(STANDARD);
        out.addAll(ALL.keySet());
        return out;
    }

    static String nameOf(String id) {
        Theme t = ALL.get(id);
        return t == null ? "Standard" : t.name;
    }

    static String current() {
        return id;
    }

    static void use(String id) {
        MassiveOsFreakyAddons.config.theme = ALL.containsKey(id) ? id : STANDARD;
        MassiveOsFreakyAddons.config.save();
        sync();
    }

    static void set(ThemeKey k, int v) {
        own().set(k, v);
        changed();
    }

    /** The theme in use, to be changed. Call {@link #changed()} after. */
    static Theme own() {
        if (id.equals(STANDARD)) {
            id = add(now.copy("Mit look"));
            now = ALL.get(id);
            MassiveOsFreakyAddons.config.theme = id;
            MassiveOsFreakyAddons.config.save();
        }
        return now;
    }

    /** The one in use. Only to look at: {@link #own()} is for changing it. */
    static Theme now() {
        return now;
    }

    /** The theme in use looks like this from now on. @param save false while something is being dragged */
    static void put(Theme look, boolean save) {
        own().become(look);
        if (save) {
            changed();
        } else {
            now.use();
        }
    }

    /** A new theme that starts out like this one, and is put on. */
    static void make(String name, Theme like) {
        use(add(like.copy(name)));
    }

    static void rename(String name) {
        name = Place.clean(name).trim();
        if (!id.equals(STANDARD) && !name.isEmpty()) {
            now.name = name.substring(0, Math.min(32, name.length()));
            write(id);
        }
    }

    /** Takes it out of the list. The folder is kept in ".slettet", in case it was a mistake. */
    static void remove(String id) {
        if (ALL.remove(id) == null) {
            return;
        }
        SAVED.remove(id);
        if (dir != null) {
            try {
                File bin = new File(dir, ".slettet");
                Files.createDirectories(bin.toPath());
                Files.move(new File(dir, id).toPath(), new File(bin, id + "-" + System.currentTimeMillis()).toPath());
            } catch (Exception e) {
                System.err.println("[CelleScanner] Theme not removed: " + e);
            }
        }
        if (id.equals(ThemeStore.id)) {
            use(STANDARD);
        }
    }

    static void changed() {
        now.use();
        write(id);
    }

    /** The folder with all of them. Null in a test without one. */
    static File home() {
        return dir;
    }

    /** Where a file that has been sent is unpacked. The pictures in it can be shown from here. */
    static File inbox() {
        return new File(dir, ".modtaget");
    }

    /** Where the file goes when the one in use is shared. */
    static File outbox() {
        return new File(new File(dir.getAbsoluteFile().getParentFile(), "massiveo_delte"), id + ThemeFile.END);
    }

    /** Who made it, for those it is sent to. */
    static void author(String name) {
        if (!id.equals(STANDARD)) {
            name = Place.clean(name).trim();
            now.author = name.substring(0, Math.min(32, name.length()));
            write(id);
        }
    }

    /** One that has been sent, from the inbox to a folder of its own, and on. Those that were there are left alone. */
    static void take(Theme t) throws IOException {
        String free = free(t);
        File from = new File(inbox(), "images"), to = new File(new File(dir, free), "images");
        for (String name : t.images()) {
            File f = new File(from, name + ".png");
            if (f.isFile()) { // else it is one of those that were here
                Files.createDirectories(to.toPath());
                Files.copy(f.toPath(), new File(to, f.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        for (Extras.Kind k : Extras.Kind.values()) {
            for (String name : t.feel.files(k)) {
                File f = Extras.file(k, inbox(), name), at = Extras.file(k, new File(dir, free), name);
                if (f.isFile()) {
                    Files.createDirectories(at.getParentFile().toPath());
                    Files.copy(f.toPath(), at.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        ALL.put(free, t);
        write(free);
        use(free);
        ThemeFile.clear(inbox());
    }

    /** What a file cannot be called on Windows, whatever comes after the dot. */
    static boolean taken(String name) {
        return name.matches("con|prn|aux|nul|com\\d|lpt\\d");
    }

    /** Gives it a folder of its own, never one that is there, and says what that is called. */
    private static String add(Theme t) {
        String free = free(t);
        ALL.put(free, t);
        write(free);
        return free;
    }

    private static String free(Theme t) {
        String base = t.name.toLowerCase().replace("\u00e6", "ae").replace("\u00f8", "oe").replace("\u00e5", "aa")
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (base.isEmpty() || base.equals(STANDARD) || taken(base)) {
            base = "tema";
        }
        String free = base;
        for (int i = 2; ALL.containsKey(free) || dir != null && new File(dir, free).exists(); i++) {
            free = base + "-" + i;
            t.name = t.name.replaceAll(" \\d+$", "") + " " + i;
        }
        return free;
    }

    /** The theme for these old settings: one that is there already if it looks the same. */
    static String fromOldSettings(JsonObject cfg, String name) {
        Theme t = Theme.fromOldSettings(cfg, name);
        if (t.isStandard()) {
            return STANDARD;
        }
        for (Map.Entry<String, Theme> e : ALL.entrySet()) {
            if (e.getValue().sameLook(t)) {
                return e.getKey();
            }
        }
        return add(t);
    }

    /** The folder of the one in use, for somebody who wants to look in it. Null for the standard look. */
    static File folder() {
        return dir == null || id.equals(STANDARD) ? null : new File(dir, id);
    }

    private static void icons(File folder, Map<String, Icon> now, Map<String, Icon> was) throws IOException {
        if (now == was || was == null && now.isEmpty()) {
            return;
        }
        Files.createDirectories(new File(folder, "icons").toPath());
        for (Map.Entry<String, Icon> e : now.entrySet()) {
            if (was == null || was.get(e.getKey()) != e.getValue()) {
                File file = Icons.file(folder, e.getKey()), tmp = new File(file.getPath() + ".tmp");
                e.getValue().write(tmp);
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        for (String gone : was == null ? now.keySet() : was.keySet()) {
            if (!now.containsKey(gone)) {
                Icons.file(folder, gone).delete();
            }
        }
    }

    private static void write(String id) {
        if (dir == null) {
            return; // a test without a game folder
        }
        try {
            File folder = new File(dir, id);
            Files.createDirectories(folder.toPath());
            Theme t = ALL.get(id);
            icons(folder, t.icons, SAVED.get(id));
            SAVED.put(id, t.icons);
            Pictures.keep(t.images(), folder);
            Extras.keep(t.feel, folder);
            File tmp = new File(folder, "theme.json.tmp");
            OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8");
            try {
                GSON.toJson(t.toJson(), w);
            } finally {
                w.close();
            }
            Files.move(tmp.toPath(), new File(folder, "theme.json").toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.err.println("[CelleScanner] Theme not saved: " + e);
        }
    }
}
