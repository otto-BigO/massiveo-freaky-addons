package com.otto.cellescanner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;

import java.io.File;

/**
 * What the main mod knows about Theme Studio, the addon themes are made in: a
 * jar of its own, from the same release and with the same version number. This
 * downloads it, keeps it in step with the main mod and opens it. The main mod
 * shows themes without it.
 */
final class StudioAddon {

    static final String MODID = "freakythemestudio", FILE = "freaky-theme-studio-";
    private static final String CLASS = "com/otto/cellescanner/ThemeStudio.class";
    private static final String RELEASE = "https://api.github.com/repos/otto-BigO/massiveo-freaky-addons/releases/tags/v";

    /** Raised when the addon would have to be changed to go on working with this. It asks through {@link #api()}. */
    private static final int API = 1;

    static int api() {
        return Edition.LITE ? -1 : API;
    }

    /** Opens the Studio. Set by the addon as the game starts, and only when it is for this version. */
    static volatile Runnable open;
    /** The same, by way of a click on something in the game. */
    static volatile Runnable point;

    private static volatile boolean getting, got;

    private StudioAddon() {
    }

    /** The version of the addon in the mods folder, or null. */
    private static String installed;

    static void init() {
        ModContainer mod = Loader.instance().getIndexedModList().get(MODID);
        installed = mod == null ? null : mod.getVersion();
    }

    /** What the button in the window says. */
    static String text() {
        return open != null ? "Åbn" : getting ? "Henter" : got ? "Genstart" : installed != null ? "Opdater" : "Hent";
    }

    static void press() {
        if (open != null) {
            open.run();
        } else if (!getting && !got) {
            getting = true;
            Thread t = new Thread(() -> get(MassiveOsFreakyAddons.VERSION), "Massiveo-Studio");
            t.setDaemon(true);
            t.start();
        }
    }

    /** After the main mod has looked for an update: the addon has to be the version the main mod will be. */
    static void follow(String version) {
        if (installed == null || got || getting || plain(version).equals(installed)) {
            return;
        }
        if (!MassiveOsFreakyAddons.config.autoUpdateEnabled) {
            if (open == null) {
                Toasts.say("Theme Studio passer ikke til denne version. Tryk Opdater under Udseende.");
            }
            return;
        }
        getting = true;
        get(version);
    }

    private static String plain(String version) {
        return version.startsWith("v") ? version.substring(1) : version;
    }

    private static void get(String version) {
        version = plain(version);
        try {
            File self = AutoUpdater.runningJar();
            if (self == null) {
                throw new Exception("dev");
            }
            JsonElement release = AutoUpdater.fetchJson(RELEASE + version);
            JsonObject file = release == null ? null : find(release.getAsJsonObject(), version);
            if (file == null) {
                Toasts.say("Theme Studio er ikke med i " + version + " endnu.");
                return;
            }
            boolean now = install(file, self.getParentFile(), version);
            got = true;
            Toasts.say(now ? "Theme Studio er hentet. Genstart spillet."
                    : "Theme Studio er hentet. Luk spillet helt og åbn det igen.");
        } catch (Exception e) {
            System.err.println("[CelleScanner] Theme Studio not downloaded: " + e);
            Toasts.say("Theme Studio kunne ikke hentes: " + e.getMessage());
        } finally {
            getting = false;
        }
    }

    /** The addon among the files of a release: the one for this version, and nothing that only looks like it. */
    static JsonObject find(JsonObject release, String version) {
        if (release.has("assets")) {
            for (JsonElement e : release.getAsJsonArray("assets")) {
                JsonObject a = e.getAsJsonObject();
                if (a.has("name") && a.has("browser_download_url") && a.get("name").getAsString().equals(FILE + version + ".jar")) {
                    return a;
                }
            }
        }
        return null;
    }

    /**
     * Puts it in the mods folder in place of any older one. False when an older
     * one is locked by the game (Windows), and the swap waits until it is closed.
     */
    static boolean install(JsonObject file, File mods, String version) throws Exception {
        File dest = new File(mods, FILE + version + ".jar"), tmp = new File(mods, dest.getName() + ".pending");
        try {
            AutoUpdater.download(file.get("browser_download_url").getAsString(), tmp);
            AutoUpdater.verifyJar(tmp, file, CLASS);
        } catch (Exception e) {
            tmp.delete();
            throw e;
        }
        File old = null;
        File[] all = mods.listFiles();
        for (File f : all == null ? new File[0] : all) {
            if (f.getName().startsWith(FILE) && f.getName().endsWith(".jar")) {
                old = f;
            }
        }
        if (old != null) {
            File aside = new File(mods, old.getName() + ".old");
            aside.delete();
            if (!old.renameTo(aside)) {
                if (AutoUpdater.scheduleSwapOnExit(old, tmp, dest)) {
                    return false;
                }
                tmp.delete();
                throw new Exception("den gamle fil er i brug");
            }
            if (!tmp.renameTo(dest)) {
                aside.renameTo(old);
                tmp.delete();
                throw new Exception("filen kunne ikke flyttes");
            }
            aside.delete();
            return true;
        }
        if (!tmp.renameTo(dest)) {
            tmp.delete();
            throw new Exception("filen kunne ikke flyttes");
        }
        return true;
    }
}
