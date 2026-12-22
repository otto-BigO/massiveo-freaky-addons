package com.otto.cellescanner;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every colour is in the theme, every one of them does something, and a theme
 * comes back from its file as it was.
 *
 *     ./gradlew themeTest
 */
public class ThemeTest {

    /** Not a picture, only what was asked for: which colours, and whether anything is different. */
    private static final class Listener implements HubCanvas {
        private final LitePreview.Picture letters;
        final Set<Integer> colours = new TreeSet<Integer>();
        long all = 17;

        Listener() throws Exception {
            letters = new LitePreview.Picture(400, 8);
        }

        public void image(Img i, float fromX, float fromY, float fromW, float fromH, int x, int y, int w, int h, int argb) {
            all = all * 31 + Arrays.hashCode(new int[] {x, y, w, h, argb, i.w, i.h});
        }

        public void rect(int x, int y, int w, int h, int argb) {
            if (argb >>> 24 != 0 && w > 0 && h > 0) {
                colours.add(argb);
                all = all * 31 + Arrays.hashCode(new int[] {x, y, w, h, argb});
            }
        }

        public void text(String s, int x, int y, int argb) {
            colours.add(argb);
            all = all * 31 + Arrays.hashCode(new int[] {s.hashCode(), x, y, argb});
        }

        public void shadow(String s, int x, int y, int argb) {
            text(s, x, y, argb);
        }

        public void scaled(float x, float y, float k, Runnable drawing) {
            all = all * 31 + Float.floatToIntBits(k);
            drawing.run();
        }

        public int textWidth(String s) {
            return letters.textWidth(s);
        }

        public void turned(float x, float y, float degrees, Runnable drawing) {
            drawing.run();
        }

        public void fade(float k) {
        }

        public void clip(int x, int y, int w, int h) {
        }

        public void unclip() {
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
        System.out.println("ok  " + what);
    }

    /** Everything that is drawn on a HubCanvas, on every page, with the mouse in a few places. */
    private static Listener drawAll(CelleConfig c) throws Exception {
        Listener l = new Listener();
        HubUi ui = new HubUi(() -> { });
        long time = 1000;
        c.riskSeen = false;
        for (int i = 0; i < 6; i++) {
            ui.draw(l, 427, 240, 0, 0, time += 100);
        }
        c.riskSeen = true;
        for (Hub.Entry e : HubList.all()) {
            for (int t = 0; t < Math.max(1, e.tabs.size()); t++) {
                ui.open(e.name, e.tabs.isEmpty() ? "" : e.tabs.get(t).name);
                for (int[] at : new int[][] {{0, 0}, {40, 60}, {380, 78}, {380, 96}, {200, 114}, {395, 18}}) {
                    for (int i = 0; i < 3; i++) {
                        ui.draw(l, 427, 240, at[0], at[1], time += 100);
                    }
                }
            }
        }
        ui.open("Bot-HUD", null);
        ui.draw(l, 384, 202, 0, 0, time += 100);
        ui.open("Celle Scanner", "Liste");
        ui.draw(l, 384, 202, 0, 0, time += 100);
        // A field that is being written in, and a button that has just been pressed.
        ui.open("Auto Mine", "Mine");
        ui.draw(l, 427, 240, 0, 0, time += 100);
        ui.click(13 + 400 - 30, 6 + 25 + 25 + 16 + 18 + 6);
        for (int i = 0; i < 4; i++) {
            ui.draw(l, 427, 240, 0, 0, time += 100);
        }
        ui.open("Udseende", null);
        ui.draw(l, 427, 240, 0, 0, time += 100);
        try {
            ui.wheel(300, 150, -9);
            for (int i = 0; i < 9; i++) {
                ui.draw(l, 427, 240, 0, 0, time += 100);
            }
            ui.click(13 + 400 - 34, 6 + 228 - 15 - 9); // Nulstil, the last one
        } catch (Throwable noGame) {
            // what it does needs the game, that it was pressed does not
        }
        for (int i = 0; i < 4; i++) {
            ui.draw(l, 427, 240, 0, 0, time += 30);
        }
        // Wide enough for the list of what is switched on, with the mouse on it and away.
        for (int i = 0; i < 6; i++) {
            ui.draw(l, 700, 240, i < 3 ? 590 : 0, i < 3 ? 34 : 0, time += 100);
        }
        Bubbles b = new Bubbles();
        b.show("Titel", Arrays.asList("en", "to"), false, null, time);
        b.say("\u00a7cAuto Mine: slukket.", time);
        for (int i = 0; i < 8; i++) {
            b.draw(l, 427, 240, 232, time += 60);
        }
        List<BotHud.Row> rows = Arrays.asList(new BotHud.Row("Auto Mine", "42 min", "graver"));
        BotHud.draw(l, rows, 100, 8);
        for (int step = 0; step < 4; step++) {
            MineGuide.draw(l, 427, 240, step, new MineProfile("Ny"), false);
        }
        return l;
    }

    private static CelleConfig config(File dir) throws Exception {
        File file = new File(dir, "cellescanner.cfg");
        file.delete(); // the same start every time, whatever was clicked before
        CelleConfig c = new CelleConfig(file);
        c.load();
        c.migrateMineProfiles();
        c.applyFirstRun();
        MassiveOsFreakyAddons.config = c;
        c.activeMineProfile().areaSet = true;
        c.antiAfkEnabled = true;
        c.espAddonEnabled = true;
        c.playerEspEnabled = true;
        c.bandeMembers.addAll(Arrays.asList("Mads", "Freja_01"));
        return c;
    }

    private static Theme random(Random r) {
        Theme t = new Theme("Tilf\u00e6ldig");
        for (ThemeKey k : ThemeKey.values()) {
            if (r.nextInt(3) > 0) {
                t.set(k, r.nextInt(8) == 0 ? -1 : r.nextInt());
            }
        }
        return t;
    }

    private static JsonObject json(String s) {
        return new JsonParser().parse(s).getAsJsonObject();
    }

    private static void file() {
        Random r = new Random(6);
        for (int i = 0; i < 2000; i++) {
            Theme a = random(r), b = Theme.fromJson(json(a.toJson().toString()));
            if (!a.sameLook(b) || !a.name.equals(b.name)) {
                throw new AssertionError("not the same after a trip through the file: " + a.toJson());
            }
        }
        check(true, "2000 themes are the same after a trip through the file");
        check(new Theme("x").toJson().getAsJsonObject("values").entrySet().isEmpty(), "the standard look is an empty file");

        String[] broken = {"{}", "{\"format\":2,\"values\":{}}", "{\"format\":\"a\",\"values\":{}}", "{\"format\":1}",
                "{\"format\":1,\"values\":[]}", "{\"format\":null,\"values\":{}}"};
        for (String s : broken) {
            if (Theme.fromJson(json(s)) != null) {
                throw new AssertionError("taken for a theme: " + s);
            }
        }
        check(true, "what is not a theme, or is from a newer mod, is not read");
        Theme odd = Theme.fromJson(json("{\"format\":1,\"name\":\"\u00a7cA\\nB\",\"author\":[1],\"values\":{\"accent\":\"red\","
                + "\"text.main\":\"#12345\",\"text.dim\":7,\"warning\":null,\"button.normal\":{},\"window.opacity\":900,"
                + "\"hvad\":\"#FFFFFF\",\"window.line\":\"#ABCDEF\"}}"));
        check(odd != null && odd.get(ThemeKey.LINE) == 0xABCDEF && odd.get(ThemeKey.OPACITY) == 100
                && odd.get(ThemeKey.ACCENT) == ThemeKey.ACCENT.standard() && odd.get(ThemeKey.TEXT_DIM) == ThemeKey.TEXT_DIM.standard()
                && odd.name.equals("cAB"), "lines that make no sense are left out, the rest is used");
        char[] full = random(r).toJson().toString().toCharArray();
        for (int i = 0; i < 10000; i++) {
            char[] s = full.clone();
            for (int n = 1 + r.nextInt(6); n > 0; n--) {
                s[r.nextInt(s.length)] = "{}[]\",:#0aZ-".charAt(r.nextInt(12));
            }
            try {
                Theme t = Theme.fromJson(json(new String(s, 0, r.nextInt(4) == 0 ? r.nextInt(s.length) : s.length)));
                if (t != null) {
                    for (ThemeKey k : ThemeKey.values()) {
                        if (t.get(k) != k.fit(t.get(k))) {
                            throw new AssertionError("out of range: " + k);
                        }
                    }
                }
            } catch (com.google.gson.JsonParseException e) {
                // not JSON any more: ThemeStore catches it
            } catch (IllegalStateException e) {
                // JSON, but not an object
            }
        }
        check(true, "10000 spoiled files do no harm");
    }

    /** From a folder with settings and profiles as 5.x left them. */
    private static void before(File dir) throws Exception {
        Files.write(new File(dir, "cellescanner.cfg").toPath(), ("{\"themeAccentColor\":13017966,\"themeBgAlpha\":0.7,"
                + "\"lookV2\":true,\"espColorBande\":1193046,\"espGlowColor\":16777215,\"autoMineOutlineTheme\":2,"
                + "\"firstRun\":false}").getBytes("UTF-8"));
        Files.write(new File(dir, "cellescanner_profiles.json").toPath(), ("{\"PvP\":{\"themeAccentColor\":8826256,"
                + "\"aimAssistFov\":90},\"Mine\":{\"aimAssistFov\":60},\"Samme\":{\"themeAccentColor\":13017966,\"themeBgAlpha\":0.7,"
                + "\"espColorBande\":1193046,\"espGlowColor\":16777215,\"autoMineOutlineTheme\":2}}").getBytes("UTF-8"));
        CelleConfig c = new CelleConfig(new File(dir, "cellescanner.cfg"));
        MassiveOsFreakyAddons.config = c;
        c.load();
        Profiles.init(dir);
        ThemeStore.init(dir);
        check("mit-look".equals(c.theme) && "Mit look".equals(ThemeStore.nameOf(c.theme)), "the old look became Mit look");
        check(ThemeKey.ACCENT.get() == 0xFFC6A36E && ThemeKey.OPACITY.get() == 70 && ThemeKey.ESP_FRIEND.get() == 0x123456
                && ThemeKey.ESP_GLOW.get() == 0xFFFFFF && ThemeKey.ESP_STAFF.get() == 0x00FF88 && MineOverlay.inTheme() == 2
                && ThemeKey.ROUTE.get() == 0xFFC6A36E, "with the colours that had been chosen, and the route follows");
        check(ThemeStore.ids().equals(Arrays.asList("standard", "mit-look", "pvp")), "a profile with a look of its own got one, "
                + "and one with the same look did not: " + ThemeStore.ids());
        Profiles.use("PvP");
        check("pvp".equals(ThemeStore.current()) && ThemeKey.ACCENT.get() == 0xFF86AD90 && c.aimAssistFov == 90, "a profile brings its theme");
        Profiles.use("Mine");
        check("standard".equals(ThemeStore.current()) && ThemeKey.ACCENT.get() == ThemeKey.ACCENT.standard(), "and a plain one the standard look");
        ThemeStore.set(ThemeKey.ACCENT, 0x112233);
        check("mit-look-2".equals(c.theme) && new Theme("x").get(ThemeKey.ACCENT) == ThemeKey.ACCENT.standard(),
                "changing the standard look makes a new theme instead");
        ThemeStore.init(dir);
        check(ThemeKey.ACCENT.get() == 0xFF112233 && ThemeStore.ids().size() == 4, "and it is there after a restart");
        c.theme = "slettet";
        ThemeStore.sync();
        check(ThemeKey.ACCENT.get() == ThemeKey.ACCENT.standard(), "a theme that is gone gives the standard look");
        ThemeStore.use("../x");
        check("standard".equals(c.theme), "a name that is no theme is not used");
        JsonObject p = Profiles.take(c);
        check(p.has("theme") && !p.has("themeAccentColor") && !p.has("espColorVagt"), "a new profile has the theme and not the old colours");
    }

    private static void window(File dir) throws Exception {
        config(dir);
        new Theme("Standard").use();
        long standard = drawAll(config(dir)).all;
        check(standard == drawAll(config(dir)).all, "drawing the same twice is the same");

        Theme loud = new Theme("Skrig");
        for (ThemeKey k : ThemeKey.values()) {
            if (k != ThemeKey.OPACITY) {
                loud.set(k, k.kind == ThemeKey.Kind.ARGB ? 0x80FF00FF : 0xFFFF00FF);
            }
        }
        loud.use();
        Set<String> left = new TreeSet<String>();
        for (int argb : drawAll(config(dir)).colours) {
            if ((argb & 0xFFFFFF) != 0xFF00FF) {
                left.add(String.format("%08X", argb));
            }
        }
        check(left.isEmpty(), "with everything pink there is only pink" + (left.isEmpty() ? "" : ", but also " + left));

        Set<ThemeKey> dead = EnumSet.noneOf(ThemeKey.class);
        for (ThemeKey k : ThemeKey.values()) {
            Theme t = new Theme("En");
            t.set(k, k == ThemeKey.OPACITY ? 55 : k.standard() ^ 0x2B5D71);
            t.use();
            if (drawAll(config(dir)).all == standard) {
                dead.add(k);
            }
        }
        new Theme("Standard").use();
        Set<ThemeKey> window = EnumSet.range(ThemeKey.ACCENT, ThemeKey.RISK_SHADE);
        window.remove(ThemeKey.BUTTON_OFF); // the buttons of the other screens
        window.add(ThemeKey.STEP);
        window.addAll(EnumSet.range(ThemeKey.MINE_AREA, ThemeKey.MINE_GIVEN_UP));
        window.retainAll(dead);
        check(window.isEmpty(), "every colour of the window changes the window" + (window.isEmpty() ? "" : ", but not " + window));
    }

    /** What is drawn in the game cannot be looked at here, so the code is: no colours but the theme's. */
    private static void source(File dir) throws Exception {
        // These have a look of their own, or numbers that are not colours.
        Pattern skip = Pattern.compile("(Lite|GuiLite|ThemeKey|Fx\\.|EspCrowd|CelleGrid|CelleConfig|Pathfinder).*");
        Pattern colour = Pattern.compile("0x([0-9A-Fa-f]{2})?([0-9A-Fa-f]{6})\\b|\\b(?:color|glColor4f)\\(([^;]*)\\);");
        // Black counts too, when it is drawn and not just a mask.
        Pattern black = Pattern.compile("color\\((0(\\.0*)?[fF]?, ){3}(?!0\\))|(?<!& )0x([0-9A-Fa-f]{2})?000000(?! \\||[0-9A-Fa-f])");
        List<String> fixed = new ArrayList<String>();
        StringBuilder all = new StringBuilder();
        for (File f : new File(dir, "com/otto/cellescanner").listFiles()) {
            String s = new String(Files.readAllBytes(f.toPath()), "UTF-8");
            if (!f.getName().startsWith("Theme")) {
                all.append(s);
            }
            if (skip.matcher(f.getName()).matches()) {
                continue;
            }
            int n = 0;
            for (String line : s.split("\n")) {
                n++;
                if (black.matcher(line).find() && !line.contains("Style.mix(col, 0xFF000000, 0.3f)")
                        && !line.contains("Style.mix(0xFF000000 | rgb, 0xFF000000, 0.7f)")) { // those make a darker shade
                    fixed.add(f.getName() + ":" + n + " " + line.trim());
                }
                Matcher m = colour.matcher(line);
                while (m.find()) {
                    boolean plain = m.group(3) != null ? !m.group(3).matches(".*0?\\.[1-9]\\d*[fF]?.*")
                            : m.group(2).equals("000000") || line.contains("& 0xFFFFFF") || line.contains("0xFFFFFFFFL");
                    // The sets that can be picked from.
                    boolean choice = line.contains("new Colours(") || line.contains("PRESETS = ") || line.contains("GLOWS = ")
                            || line.contains("0xA86BFF, 0xFF6BC8");
                    if (!plain && !choice) {
                        fixed.add(f.getName() + ":" + n + " " + line.trim());
                    }
                }
            }
        }
        check(fixed.isEmpty(), "no fixed colours in the code" + (fixed.isEmpty() ? "" : ", but\n" + String.join("\n", fixed)));
        List<String> unused = new ArrayList<String>();
        for (ThemeKey k : ThemeKey.values()) {
            if (!Pattern.compile("ThemeKey\\." + k + "\\b").matcher(all).find()) {
                unused.add(k.name());
            }
        }
        check(unused.isEmpty(), "every key is used" + (unused.isEmpty() ? "" : ", but not " + unused));
    }

    public static void main(String[] args) throws Exception {
        file();
        before(Files.createTempDirectory("themes").toFile());
        window(Files.createTempDirectory("themes").toFile());
        source(new File(args[0]));
        System.out.println("themes: all good");
    }
}
