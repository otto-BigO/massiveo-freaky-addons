package com.otto.cellescanner;

import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A theme somebody has been sent, from the file is chosen until it is taken or
 * turned down. It is shown on the page Udseende first, and nothing about how
 * the mod looks changes before the button is pressed.
 */
final class ThemeOpen {

    /** The one that has been read and is waiting for an answer. */
    private static volatile ThemeFile got;
    private static volatile boolean busy;
    /** Its places on the screen too, and only what is in the file on top of what is on now. */
    private static boolean screen, over;
    /** What it will look like with those choices. */
    private static Theme look;
    private static Theme on;

    private ThemeOpen() {
    }

    static boolean waiting() {
        return got != null;
    }

    static boolean busy() {
        return busy;
    }

    // ---- choosing ------------------------------------------------------------------

    static void ask() {
        go(null);
    }

    /** One that somebody has put in the folder with the themes. */
    static void loose(String name) {
        for (File f : files()) {
            if (f.getName().equals(name)) {
                go(f);
            }
        }
    }

    private static void go(File file) {
        if (busy) {
            return;
        }
        busy = true;
        Thread t = new Thread(() -> {
            try {
                File f = file != null ? file : FileAsk.choose("Vælg et tema", null, "*" + ThemeFile.END);
                if (f != null) {
                    ThemeFile read = ThemeFile.read(f, ThemeStore.inbox());
                    Minecraft.getMinecraft().addScheduledTask(() -> {
                        got(read);
                        CelleActions.themeArrived(read.theme.name);
                    });
                }
            } catch (ThemeFile.Bad e) {
                Toasts.say(e.getMessage());
            } catch (Throwable e) {
                System.err.println("[CelleScanner] No file chosen: " + e);
                Toasts.say("Vinduet til filer kom ikke frem. Læg filen i mappen config/massiveo_themes.");
            } finally {
                busy = false;
            }
        }, "Massiveo-Theme");
        t.setDaemon(true);
        got = null; // its folder is about to be used for another
        t.start();
    }

    private static long looked;
    private static List<File> there = Collections.emptyList();

    private static List<File> files() {
        long now = System.currentTimeMillis();
        if (now - looked > 2000) {
            looked = now;
            File dir = ThemeStore.home();
            File[] all = dir == null ? null : dir.listFiles((d, n) -> n.toLowerCase().endsWith(ThemeFile.END));
            there = all == null ? Collections.<File>emptyList() : Arrays.asList(all);
        }
        return there;
    }

    static List<String> loose() {
        List<String> l = new ArrayList<String>();
        for (File f : files()) {
            l.add(f.getName());
        }
        return l;
    }

    // ---- looking at it ---------------------------------------------------------------

    static void got(ThemeFile f) {
        got = f;
        look = null;
        screen = true;
        over = f != null && !f.whole();
    }

    /** What it will look like. Null when there is none. */
    static Theme look() {
        ThemeFile f = got;
        if (f == null) {
            return null;
        }
        if (look == null || on != ThemeStore.now()) {
            on = ThemeStore.now();
            Theme t = new Theme(f.theme.name);
            if (over) {
                t.become(on);
            }
            t.take(f.theme, over ? f.pieces : java.util.EnumSet.allOf(ThemeFile.Piece.class));
            if (!screen) {
                t.layout.screen(on.layout);
            }
            t.author = f.theme.author;
            look = t;
        }
        return look;
    }

    /** Who made it and what is in it, a line for each. */
    static List<String> about() {
        List<String> l = new ArrayList<String>();
        ThemeFile f = got;
        if (f == null) {
            return l;
        }
        Theme t = f.theme;
        l.add(t.name);
        if (!t.author.isEmpty()) {
            l.add(Lang.t("af") + " " + t.author);
        }
        many(l, t.colours(), "farve", "farver");
        many(l, t.layout.moved(), "ting flyttet", "ting flyttet");
        many(l, t.icons.size(), "ikon", "ikoner");
        many(l, t.images().size(), "billede", "billeder");
        if (!t.sky.isPlain()) {
            l.add(Lang.t("egen himmel"));
        }
        if (!t.marks.isPlain()) {
            l.add(Lang.t("egne streger"));
        }
        many(l, t.game.swaps.size(), "ting i Minecraft", "ting i Minecraft");
        if (t.feel.ownFont()) {
            l.add(Lang.t("egen skrift"));
        }
        many(l, t.feel.sounds(), "lyd", "lyde");
        if (t.feel.ownMoves() || t.feel.ownFalls()) {
            l.add(Lang.t("egen bevægelse"));
        }
        l.add(ThemeFile.size(f.size));
        return l;
    }

    private static void many(List<String> l, int n, String one, String more) {
        if (n > 0) {
            l.add(n + " " + Lang.t(n == 1 ? one : more));
        }
    }

    static boolean partial() {
        return got != null && !got.whole();
    }

    /** Whether it moves the boxes on the screen. */
    static boolean moves() {
        return got != null && got.theme.layout.onScreen();
    }

    static boolean screen() {
        return screen;
    }

    static void flipScreen() {
        screen = !screen;
        look = null;
    }

    static boolean over() {
        return over;
    }

    static void flipOver() {
        over = !over;
        look = null;
    }

    // ---- the answer --------------------------------------------------------------------

    static void take() {
        Theme t = look();
        if (t == null) {
            return;
        }
        try {
            ThemeStore.take(t.copy(t.name));
            got(null);
        } catch (IOException e) {
            System.err.println("[CelleScanner] Theme not taken: " + e);
            Toasts.say("Temaet kunne ikke gemmes.");
        }
    }

    static void drop() {
        got(null);
        ThemeFile.clear(ThemeStore.inbox());
    }
}
