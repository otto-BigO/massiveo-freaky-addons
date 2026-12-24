package com.otto.cellescanner;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The letters, the sounds, how things move and what falls: the four surfaces of a {@link Feel} in the Studio. */
final class FeelPage {

    /** All the letters there are in Danish, in things one could say. */
    static final String[] SAMPLE = {"Massiveo's Freaky Addons", "Rødgrød med fløde på", "Æblerne ØDE ÅRE æ ø å", "abcdefghijklmnopqrstuvwxyz",
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ", "0123456789 +-%.,:;!?()[]"};
    static final String LARGE = "Æblegrød";
    private static final int LOOP = 2600;

    private final StudioUi ui;
    private final Motion motion = new Motion();
    Feel.Use use = Feel.Use.CLICK;
    private long began;
    private long looked;
    private String lookedIn = "";
    private List<File> loose = Collections.emptyList();

    FeelPage(StudioUi ui) {
        this.ui = ui;
    }

    private Feel feel() {
        return ui.theme().feel;
    }

    private void put(String step, Feel f) {
        ui.step(step);
        ui.theme().feel = f;
        ui.save();
    }

    static String named(Feel.Font f) {
        return StudioNames.named("font:" + f.id);
    }

    static String named(Feel.Use u) {
        return StudioNames.named("sound:" + u.id);
    }

    static String named(Feel.Open o) {
        return StudioNames.named("open:" + o.id);
    }

    static String named(Feel.Falls f) {
        return StudioNames.named("falls:" + f.id);
    }

    /** What is heard now, in words. */
    String heard(Feel.Use u) {
        Feel.Sound s = feel().sound(u);
        return s == null && u == Feel.Use.BUBBLE ? Lang.t("Ingen lyd") : s == null || s.from == null ? Lang.t("Som før")
                : s.own() ? Lang.t("Din egen") : StudioNames.named("tone:" + s.from);
    }

    // ---- the list to the left

    void list(Surface s, GamePage.Row row) {
        if (s == Surface.FONT) {
            for (Feel.Font f : Feel.Font.values()) {
                row.add(named(f), feel().font == f, false, () -> font(f));
            }
        } else if (s == Surface.SOUNDS) {
            for (Feel.Use u : Feel.Use.values()) {
                row.add(named(u), use == u, feel().sound(u) != null, () -> use = u);
            }
        } else if (s == Surface.MOVES) {
            for (Feel.Open o : Feel.Open.values()) {
                row.add(named(o), feel().open == o, false, () -> {
                    put(null, feel().with(o));
                    again();
                });
            }
        } else {
            for (Feel.Falls f : Feel.Falls.values()) {
                row.add(named(f), feel().falls == f, false, () -> falls(f));
            }
        }
    }

    String title(Surface s) {
        return s == Surface.FONT ? "Skrifter" : s == Surface.SOUNDS ? "Lyde" : s == Surface.MOVES ? "Menuen åbner" : "Det falder";
    }

    String hint(Surface s) {
        return s == Surface.FONT ? "Bruges til alt, hvad modden skriver." : s == Surface.SOUNDS ? "Klik på en lyd for at høre den."
                : !MassiveOsFreakyAddons.config.hubMotion ? "Animationer er slået fra i menuen."
                : s == Surface.MOVES ? "Sådan åbner menuen." : "Falder bag menuen, når den er åben.";
    }

    private void font(Feel.Font f) {
        if (f == Feel.Font.OWN && feel().file == null) {
            pick(Extras.Kind.FONT);
        } else {
            put(null, feel().with(f));
        }
    }

    private void falls(Feel.Falls f) {
        if (f == Feel.Falls.OWN && feel().picture == null) {
            ui.want(256, this::picture);
        } else {
            put(null, feel().with(f));
        }
    }

    private void picture(Film f) {
        put(null, feel().picture(Pictures.add(f)));
    }

    /** Ctrl+V. */
    boolean pasted(Surface s, Film f) {
        if (s != Surface.FALLS) {
            return false;
        }
        picture(f);
        return true;
    }

    void again() {
        began = 0;
    }

    // ---- files

    private void pick(Extras.Kind k) {
        Feel.Use u = use;
        ui.extra(() -> ui.file(k), k, name -> take(k, u, name));
    }

    private void take(Extras.Kind k, Feel.Use u, String name) {
        if (k == Extras.Kind.FONT) {
            put(null, feel().letters(name));
        } else {
            sound(u, name);
        }
    }

    /** Those of this kind that have been put in the theme's folder. */
    private void loose(Extras.Kind k) {
        File dir = ThemeStore.folder();
        String in = k + " " + dir;
        long now = System.currentTimeMillis();
        if (now - looked > 2000 || !in.equals(lookedIn)) {
            looked = now;
            lookedIn = in;
            File[] all = dir == null ? null : dir.listFiles((d, n) -> n.toLowerCase().endsWith(k.end));
            loose = new ArrayList<File>();
            Collections.addAll(loose, all == null ? new File[0] : all);
        }
        Feel.Use u = use;
        for (File f : loose) {
            ui.line(f.getName(), false, () -> ui.extra(() -> f, k, name -> take(k, u, name)));
        }
    }

    private void sound(Feel.Use u, String from) {
        Feel.Sound s = feel().sound(u);
        put(null, feel().with(u, new Feel.Sound(from, s == null ? Feel.Sound.LOUD : s.volume, s == null ? Feel.Sound.LOUD : s.pitch)));
        ui.play(u);
    }

    // ---- the settings to the right

    void settings(Surface s) {
        if (s == Surface.FONT) {
            fontSettings();
        } else if (s == Surface.SOUNDS) {
            soundSettings();
        } else if (s == Surface.MOVES) {
            moveSettings();
        } else {
            fallSettings();
        }
    }

    private void number(String danish, Feel.N n) {
        int is = feel().get(n);
        ui.number(Lang.t(danish), "feel-" + n.id, is, n.least, n.most, is != n.plain, v -> put("feel-" + n.id, feel().with(n, v)), () -> put(null, feel().with(n, n.plain)));
    }

    private void fontSettings() {
        ui.heading(StudioNames.of(Surface.FONT));
        if (feel().font != Feel.Font.GAME) {
            number("Størrelse %", Feel.N.FONT_SIZE);
        }
        ui.wide("Vælg en .ttf-fil", () -> pick(Extras.Kind.FONT));
        loose(Extras.Kind.FONT);
        Ttf own = feel().font == Feel.Font.OWN ? Extras.font(feel().file) : null;
        if (own != null && !danish(own)) {
            ui.small("Den mangler æ, ø eller å.");
            ui.small("Spillets bruges til dem.");
        }
        if (feel().ownFont() || feel().file != null) {
            ui.gap(4);
            ui.wide("Nulstil skriften", () -> put(null, feel().letters(null).with(Feel.Font.GAME).with(Feel.N.FONT_SIZE, Feel.N.FONT_SIZE.plain)));
        }
    }

    static boolean danish(Ttf t) {
        for (char c : Ttf.DANISH.toCharArray()) {
            if (!t.has(c)) {
                return false;
            }
        }
        return true;
    }

    private void soundSettings() {
        Feel.Use u = use;
        Feel.Sound s = feel().sound(u);
        ui.heading(named(u));
        ui.wide("Hør den", () -> ui.play(u));
        if (s != null || u != Feel.Use.BUBBLE) {
            int volume = s == null ? Feel.Sound.LOUD : s.volume, pitch = s == null ? Feel.Sound.LOUD : s.pitch;
            String from = s == null ? null : s.from;
            ui.number(Lang.t("Lydstyrke %"), "volume", volume, Feel.Sound.LEAST, Feel.Sound.MOST, volume != Feel.Sound.LOUD,
                    v -> put("volume", feel().with(u, new Feel.Sound(from, v, pitch))), () -> put(null, feel().with(u, new Feel.Sound(from, Feel.Sound.LOUD, pitch))));
            ui.number(Lang.t("Tone %"), "pitch", pitch, Feel.Sound.LOW, Feel.Sound.HIGH, pitch != Feel.Sound.LOUD,
                    v -> put("pitch", feel().with(u, new Feel.Sound(from, volume, v))), () -> put(null, feel().with(u, new Feel.Sound(from, volume, Feel.Sound.LOUD))));
        }
        if (u == Feel.Use.KILL && !MassiveOsFreakyAddons.config.killFxSound) {
            ui.small("Lyd er slået fra i menuen.");
        }
        ui.wide("Vælg en .ogg-fil", () -> pick(Extras.Kind.SOUND));
        loose(Extras.Kind.SOUND);
        ui.gap(3);
        ui.line(u == Feel.Use.BUBBLE ? "Ingen lyd" : "Som før", s == null || s.from == null, () -> put(null, feel().with(u, (Feel.Sound) null)));
        if (s != null && s.own()) {
            ui.line("Din egen", true, () -> ui.play(u));
        }
        for (String one : Feel.SOUNDS) {
            ui.line(StudioNames.named("tone:" + one), s != null && one.equals(s.from), () -> sound(u, one));
        }
    }

    private void moveSettings() {
        ui.heading(StudioNames.of(Surface.MOVES));
        Feel.Style s = feel().style;
        ui.choice(Lang.t("Stil"), StudioNames.named("style:" + s.id), s != Feel.Style.SOFT, () -> {
            put(null, feel().with(Feel.Style.values()[(feel().style.ordinal() + 1) % Feel.Style.values().length]));
            again();
        }, () -> put(null, feel().with(Feel.Style.SOFT)));
        if (s != Feel.Style.NONE) {
            number("Fart %", Feel.N.SPEED);
        }
        ui.wide("Vis igen", this::again);
        if (feel().ownMoves()) {
            ui.gap(4);
            ui.wide("Nulstil bevægelse", () -> put(null, feel().with(Feel.Style.SOFT).with(Feel.Open.RISE).with(Feel.N.SPEED, Feel.N.SPEED.plain)));
        }
    }

    private void fallSettings() {
        ui.heading(StudioNames.of(Surface.FALLS));
        if (!feel().ownFalls()) {
            ui.small("Vælg det i listen.");
            return;
        }
        if (feel().falls == Feel.Falls.OWN) {
            Film f = Pictures.get(feel().picture);
            ui.slot(Lang.t("Billede"), f == null ? null : f.frames[0], true, () -> ui.want(256, this::picture), () -> put(null, feel().picture(null)));
            ui.loose(256, this::picture);
        } else {
            int is = feel().colour;
            Runnable reset = () -> put(null, feel().colour(-1));
            ui.swatch(Lang.t("Farve"), 0xFF000000 | feel().colour(), is != -1, () -> ui.choose(Lang.t("Farve"), () -> feel().colour(),
                    v -> ui.theme().feel = feel().colour(v), reset, false, false, 0xFF000000 | feel().falls.colour), reset);
        }
        number("Antal %", Feel.N.AMOUNT);
        number("Størrelse %", Feel.N.SIZE);
        number("Fart %", Feel.N.FALL);
        number("Vind", Feel.N.WIND);
        number("Synlig %", Feel.N.SEEN);
        boolean always = feel().get(Feel.N.ALWAYS) == 1;
        ui.toggle(Lang.t("Også i spillet"), always, always, () -> put(null, feel().with(Feel.N.ALWAYS, 1 - feel().get(Feel.N.ALWAYS))),
                () -> put(null, feel().with(Feel.N.ALWAYS, 0)));
        ui.gap(4);
        ui.wide("Nulstil det, der falder", () -> {
            Feel f = feel().picture(null).with(Feel.Falls.NOTHING).colour(-1);
            for (Feel.N n : new Feel.N[] {Feel.N.AMOUNT, Feel.N.SIZE, Feel.N.FALL, Feel.N.WIND, Feel.N.SEEN, Feel.N.ALWAYS}) {
                f = f.with(n, n.plain);
            }
            put(null, f);
        });
    }

    // ---- the middle

    void draw(HubCanvas c, Surface s, Box v) {
        long time = ui.time();
        motion.frame(time, MassiveOsFreakyAddons.config.hubMotion);
        if (s == Surface.FONT) {
            letters(c, v);
        } else if (s == Surface.SOUNDS) {
            sounds(c, v);
        } else if (s == Surface.MOVES) {
            if (began == 0 || time - began > LOOP) {
                began = time;
            }
            window(c, v, motion.swing(began, 160f), motion.since(began, 160f), (time - began) / (LOOP / 4) % 4);
        } else {
            Falling.draw(c, feel(), v.x, v.y, v.w, v.h, time, 1f);
            window(c, v, 1f, 1f, 1);
        }
    }

    private static void card(HubCanvas c, Box b) {
        c.rect(b.x, b.y, b.w, b.h, 0xFF000000 | ThemeKey.WINDOW.get());
        Sheet.frame(c, b.x, b.y, b.w, b.h, ThemeKey.LINE.get());
    }

    /** The same words small, as they are most of the time, and large, to see what they are like. */
    private void letters(HubCanvas c, Box v) {
        int wide = 0;
        for (String s : SAMPLE) {
            wide = Math.max(wide, c.textWidth(s));
        }
        boolean room = v.h > 150;
        int w = Math.min(v.w - 12, Math.max(wide, 2 * c.textWidth(LARGE)) + 24), h = SAMPLE.length * 13 + (room ? 46 : 18);
        Box b = new Box(v.x + (v.w - w) / 2, v.y + (v.h - h) / 2, w, h);
        card(c, b);
        int y = b.y + 10;
        for (int i = 0; i < SAMPLE.length; i++) {
            c.text(SAMPLE[i], b.x + 12, y, i == 0 ? 0xFF000000 | ThemeKey.ACCENT.get() : i < 3 ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
            y += 13;
        }
        if (room) {
            int at = y + 4;
            c.scaled(b.x + 12, at, 2f, () -> c.text(LARGE, b.x + 12, at, ThemeKey.TEXT.get()));
        }
    }

    private void sounds(HubCanvas c, Box v) {
        int w = Math.min(v.w - 12, 240), high = 22, h = Feel.Use.values().length * high + 8;
        Box b = new Box(v.x + (v.w - w) / 2, v.y + (v.h - h) / 2, w, h);
        card(c, b);
        int y = b.y + 4;
        for (Feel.Use u : Feel.Use.values()) {
            Box row = new Box(b.x + 1, y, b.w - 2, high);
            boolean over = ui.over(row);
            if (over || u == use) {
                c.rect(row.x, row.y, row.w, row.h, Style.fade(ThemeKey.BUTTON.get(), u == use ? 1f : 0.5f));
            }
            c.text(named(u), b.x + 10, y + 7, ThemeKey.TEXT.get());
            String is = heard(u);
            c.text(is, b.x + b.w - 10 - c.textWidth(is), y + 7, feel().sound(u) != null ? 0xFF000000 | ThemeKey.ACCENT.get() : ThemeKey.TEXT_DIM.get());
            ui.spot(row, (x, at) -> {
                use = u;
                ui.closePicker();
                ui.play(u);
            });
            y += high;
        }
    }

    /**
     * Something that looks like the window, on its way up.
     *
     * @param here how far it has come, which can be a little too far
     * @param on   which of its rows is switched on
     */
    private void window(HubCanvas c, Box v, float here, float shown, long on) {
        int w = Math.min(v.w - 30, 210), h = Math.min(v.h - 30, 116);
        float off = 1f - here;
        Feel.Open o = feel().open;
        int x = v.x + (v.w - w) / 2 + Math.round(o == Feel.Open.SIDE ? -40 * off : 0);
        int y = v.y + (v.h - h) / 2 + Math.round((o == Feel.Open.RISE ? 8 : o == Feel.Open.DROP ? -24 : 0) * off);
        Runnable all = () -> {
            card(c, new Box(x, y, w, h));
            c.text("Massiveo's Freaky Addons", x + 10, y + 9, ThemeKey.TEXT.get());
            c.rect(x, y + 24, w, 1, ThemeKey.LINE.get());
            for (int i = 0; i < 4 && 32 + i * 20 + 10 < h; i++) {
                int at = y + 32 + i * 20;
                float t = motion.to("feel-row" + i, i == on, 110f);
                c.rect(x + 10, at + 2, 60 + 14 * (i * 3 % 4), 4, Style.mix(ThemeKey.TEXT_DIM.get(), ThemeKey.TEXT.get(), t));
                c.rect(x + w - 28, at, 18, 9, Style.mix(ThemeKey.SWITCH_OFF.get(), 0xFF000000 | ThemeKey.ACCENT.get(), t));
                c.rect(x + w - 27 + Math.round(9 * t), at + 1, 7, 7, t > 0.5f ? ThemeKey.SWITCH_DOT_ON.get() : ThemeKey.SWITCH_DOT.get());
            }
        };
        c.fade(shown);
        if (o == Feel.Open.GROW && Math.abs(off) > 0.001f) {
            c.scaled(x + w / 2f, y + h / 2f, 1f - 0.08f * off, all);
        } else {
            all.run();
        }
        c.fade(1f);
    }
}
