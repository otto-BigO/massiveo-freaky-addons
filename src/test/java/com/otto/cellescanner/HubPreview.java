package com.otto.cellescanner;

import org.lwjgl.input.Keyboard;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.Random;

/**
 * Draws every page of the window into picture files, without the game, and
 * clicks through it on the way. The window is written against HubCanvas, so
 * this is the same code the game runs, with the game's own font.
 *
 *     ./gradlew hubPreview        writes build/hub-preview/*.png
 */
public class HubPreview {

    /** A HubCanvas that paints into an image, a pixel per GUI pixel. */
    static final class Picture implements HubCanvas {
        final BufferedImage img;
        private final LitePreview.Picture letters;
        private int cx0, cy0, cx1, cy1;
        private float fade = 1f;

        Picture(int w, int h) throws Exception {
            img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            dots = ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
            wide = w;
            letters = new LitePreview.Picture(400, 8);
            unclip();
        }

        /** The picture itself. Going through BufferedImage for every dot is most of the time a test takes. */
        private final int[] dots;
        private final int wide;

        private void mix(int i, int j, int rgb, float a) {
            int at = j * wide + i;
            dots[at] = Style.mix(dots[at] | 0xFF000000, rgb, a) & 0xFFFFFF;
        }

        public void rect(int x, int y, int w, int h, int argb) {
            if (k != 1f || px != 0 || py != 0) {
                int x1 = Math.round(px + (x + w) * k), y1 = Math.round(py + (y + h) * k);
                x = Math.round(px + x * k);
                y = Math.round(py + y * k);
                w = x1 - x;
                h = y1 - y;
            }
            float a = (argb >>> 24) / 255f * fade;
            for (int j = Math.max(y, cy0); j < Math.min(y + h, cy1); j++) {
                for (int i = Math.max(x, cx0); i < Math.min(x + w, cx1); i++) {
                    mix(i, j, argb | 0xFF000000, a);
                }
            }
        }

        public void image(Img im, float fromX, float fromY, float fromW, float fromH, int x, int y, int w, int h, int argb) {
            int x1 = Math.round(px + (x + w) * k), y1 = Math.round(py + (y + h) * k);
            x = Math.round(px + x * k);
            y = Math.round(py + y * k);
            w = x1 - x;
            h = y1 - y;
            for (int j = Math.max(y, cy0); j < Math.min(y + h, cy1); j++) {
                for (int i = Math.max(x, cx0); i < Math.min(x + w, cx1); i++) {
                    int p = Img.times(im.at(fromX + fromW * (i - x + 0.5f) / w, fromY + fromH * (j - y + 0.5f) / h), argb);
                    mix(i, j, p | 0xFF000000, (p >>> 24) / 255f * fade);
                }
            }
        }

        /** The letters of the theme, the way FontGl puts them down. */
        private boolean own(String s, int x, int y, int argb) {
            Letters l = Letters.of(Feel.live);
            if (l == null) {
                return false;
            }
            float high = k;
            l.write(s, argb & 0xFFFFFF, c -> letters.textWidth("" + c), new Letters.Pen() {
                public void letter(char c, float at, float wide, boolean own, boolean bold, boolean slanted, int rgb) {
                    if (!own) {
                        game("" + c, Math.round(x + at), y, argb & 0xFF000000 | rgb);
                        return;
                    }
                    Ttf.Pixels p = l.draw(c, high);
                    int left = p == null ? 0 : Math.round(px + (x + at) * k) + p.left, top = p == null ? 0 : Math.round(py + (y + l.base()) * k) - p.top;
                    for (int n = 0; p != null && n < p.w * p.h; n++) {
                        int i = left + n % p.w, j = top + n / p.w;
                        if (i >= cx0 && i < cx1 && j >= cy0 && j < cy1) {
                            mix(i, j, 0xFF000000 | rgb, (p.much[n] & 255) / 255f * (argb >>> 24) / 255f * fade);
                        }
                    }
                }

                public void line(float at, float wide, boolean under, int rgb) { }
            });
            return true;
        }

        public void text(String s, int x, int y, int argb) {
            if (!own(s, x, y, argb)) {
                game(s, x, y, argb);
            }
        }

        private void game(String s, int x, int y, int argb) {
            int w = Math.min(400, letters.textWidth(s));
            letters.rect(0, 0, 400, 8, 0, LiteCanvas.SOLID);
            letters.text(s, 0, 0, 0xFFFFFF, 1);
            for (int j = 0; j < 8; j++) {
                for (int i = 0; i < w; i++) {
                    if ((letters.img.getRGB(i, j) & 0xFFFFFF) != 0) {
                        rect(x + i, y + j, 1, 1, argb);
                    }
                }
            }
        }

        public void shadow(String s, int x, int y, int argb) {
            text(s, x + 1, y + 1, argb & 0xFF000000 | (argb & 0xFCFCFC) >> 2);
            text(s, x, y, argb);
        }

        private float px, py, k = 1f;

        public void scaled(float x, float y, float times, Runnable drawing) {
            float px0 = px, py0 = py, k0 = k;
            px += x * k * (1f - times);
            py += y * k * (1f - times);
            k *= times;
            drawing.run();
            px = px0;
            py = py0;
            k = k0;
        }

        public int textWidth(String s) {
            Letters l = Letters.of(Feel.live);
            return l == null ? letters.textWidth(s) : l.width(s, c -> letters.textWidth("" + c));
        }

        public void turned(float x, float y, float degrees, Runnable drawing) {
            drawing.run(); // a still picture: the gear looks the same a quarter turn round
        }

        public void fade(float k) {
            fade = k;
        }

        public void clip(int x, int y, int w, int h) {
            cx0 = Math.max(0, x);
            cy0 = Math.max(0, y);
            cx1 = Math.min(img.getWidth(), x + w);
            cy1 = Math.min(img.getHeight(), y + h);
        }

        public void unclip() {
            cx0 = cy0 = 0;
            cx1 = img.getWidth();
            cy1 = img.getHeight();
        }

        void world() {
            Random rng = new Random(4);
            for (int y = 0; y < img.getHeight(); y += 16) {
                for (int x = 0; x < img.getWidth(); x += 16) {
                    int v = rng.nextInt(28) - 14;
                    int rgb = y < 96 ? 0x7FA8E0 : 0x777777 + v * 0x10101;
                    rect(x, y, 16, 16, 0xFF000000 | rgb);
                }
            }
        }

        void save(File out, int zoom) throws Exception {
            BufferedImage big = new BufferedImage(img.getWidth() * zoom, img.getHeight() * zoom, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < big.getHeight(); y++) {
                for (int x = 0; x < big.getWidth(); x++) {
                    big.setRGB(x, y, img.getRGB(x / zoom, y / zoom));
                }
            }
            ImageIO.write(big, "png", out);
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
        System.out.println("ok  " + what);
    }

    private static long time = 1000;

    /** A frame with the mouse here. Drawn twice, half a second apart, so nothing is caught half way. */
    private static Picture frame(HubUi ui, int w, int h, int mx, int my) throws Exception {
        Picture p = new Picture(w, h);
        for (int i = 0; i < 8; i++) {
            p.world();
            ui.draw(p, w, h, mx, my, time += 60);
        }
        return p;
    }

    private static int[] pixels(Picture p) {
        return p.img.getRGB(0, 0, p.img.getWidth(), p.img.getHeight(), null, 0, p.img.getWidth());
    }

    /** Four frames, 30 ms apart, beside each other. */
    private static void film(HubUi ui, int w, int h, int mx, int my, File out) throws Exception {
        BufferedImage all = new BufferedImage(w * 2, h * 2, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 4; i++) {
            Picture p = new Picture(w, h);
            p.world();
            ui.draw(p, w, h, mx, my, time += i == 0 ? 10 : 40);
            all.getGraphics().drawImage(p.img, i % 2 * w, i / 2 * h, null);
        }
        ImageIO.write(all, "png", out);
    }

    private static void type(HubUi ui, String s) {
        for (char c : s.toCharArray()) {
            ui.key(c, 0, null);
        }
    }

    /** Every page there is, as a picture, and no text on it longer than there is room for. */
    private static void pages(HubUi ui, CelleConfig c, File out, int w, int h, int x0, int y0) throws Exception {
        out.mkdirs();
        int n = 0;
        for (Hub.Entry e : HubList.all()) {
            for (int t = 0; t < Math.max(1, e.tabs.size()); t++) {
                String tab = e.tabs.isEmpty() ? "" : e.tabs.get(t).name;
                ui.open(e.name, tab);
                Picture p = frame(ui, w, h, x0 + 200, y0 + 100 + (n * 17) % 60);
                p.save(new File(out, String.format("%02d-%s%s.png", ++n, e.name.toLowerCase().replace(' ', '-'),
                        tab.isEmpty() ? "" : "-" + tab.toLowerCase())), 3);
                fits(p, e.name, 112 - 38);
                int tabs = -12;
                for (Hub.Tab one : e.tabs) {
                    tabs += p.textWidth(read(one.name)) + 12;
                }
                if (tabs > 267) {
                    throw new AssertionError("tabs too long: " + e.name);
                }
                for (Hub.Row r : e.tabs.isEmpty() ? new java.util.ArrayList<Hub.Row>() : e.tabs.get(t).rows) {
                    if (!(r instanceof Hub.Items)) {
                        fits(p, r.label, 400 - 112 - 21 - (r instanceof Hub.Field ? 136 : r instanceof Hub.Choice ? 102
                                : r instanceof Hub.Button ? 54 : 25));
                    }
                    fits(p, r.hint, 267);
                    if (r instanceof Hub.Choice && !((Hub.Choice) r).own) {
                        fits(p, ((Hub.Choice) r).value.get(), 64);
                    }
                }
            }
        }
        System.out.println(n + " pages, " + c.language);
    }

    private static void fits(Picture p, String s, int room) {
        if (p.textWidth(read(s)) > room) {
            throw new AssertionError("too long: " + read(s));
        }
    }

    /** What it says in the language that is on. In English nothing may still be Danish. */
    private static String read(String s) {
        String shown = Lang.t(s);
        if (Lang.english() && shown.matches("(?s).*[\u00e6\u00f8\u00e5\u00c6\u00d8\u00c5].*")) {
            throw new AssertionError("not translated: " + s);
        }
        return shown;
    }

    private static void english(HubUi ui, CelleConfig c, File out, int w, int h, int x0, int y0) throws Exception {
        check("Auto Mine".equals(Lang.t("Auto Mine")) && "Skærm".equals(Lang.t("Skærm")), "Danish is left as it is");
        c.language = "en";
        pages(ui, c, out, w, h, x0, y0);
        String[][] said = {
                {"Skærm", "Screen"},
                {" (til salg)", " (for sale)"},
                {"\u00a76[Auto Mine] Hjørne 1: 4, 5, 6. Højreklik det 2. hjørne.",
                        "\u00a76[Auto Mine] Corner 1: 4, 5, 6. Right-click the 2nd corner."},
                {"ESP er nu til.", "ESP is now on."},
                {"Finder: A-12 - ikke set endnu", "Finder: A-12 - not seen yet"},
                {"Konfiguration genindlæst. minHours=1 maxHours=5", "Settings reloaded. minHours=1 maxHours=5"},
                {"Item værdi: \u00a7f[ TIL ]", "Item value: \u00a7f[ ON ]"},
                {"Brug: /celler min <timer>", "Use: /celler min <hours>"},
                {"miner lag 3 af 5", "mining layer 3 of 5"},
                {"1 time", "1 hour"}, {"12 timer", "12 hours"},
                {"KongenAfB", "KongenAfB"}, {"A-12", "A-12"}, {"$0 {1} \\", "$0 {1} \\"}};
        for (String[] pair : said) {
            check(pair[1].equals(Lang.t(pair[0])), "in English: " + pair[1] + (pair[1].equals(Lang.t(pair[0])) ? "" : " but got " + Lang.t(pair[0])));
        }
        frame(ui, w, h, 0, 0);
        ui.click(x0 + 400 - 60, y0 + 12);
        type(ui, "chests");
        frame(ui, w, h, 0, 0).save(new File(out, "91-search.png"), 3);
        ui.key('\r', Keyboard.KEY_RETURN, null);
        frame(ui, w, h, 0, 0).save(new File(out, "92-found.png"), 3);
        ui.key((char) 27, Keyboard.KEY_ESCAPE, null);
        c.riskSeen = false;
        frame(ui, w, h, 0, 0).save(new File(out, "00-risk.png"), 3);
        c.riskSeen = true;
        c.language = "da";
    }

    /** The bubbles in the corner, with what used to fill the chat. */
    private static void bubbles(File out, boolean english) throws Exception {
        Bubbles b = new Bubbles();
        FindReply r = new FindReply();
        for (String s : new String[]{"[FVcells] Celler spilleren har add til", "---={ C61 }=---", "Ejer: MassivePerk",
                "---={ C1348 }=---", "Ejer: Asjiff"}) {
            r.line(s);
        }
        java.util.List<String> lines = new java.util.ArrayList<String>();
        for (String s : r.lines("Busk2dk")) {
            lines.add(Lang.t(s));
            check(!english || !Lang.t(s).equals(s) , "in English: " + Lang.t(s));
        }
        final Picture[] on = new Picture[1];
        // The game draws the player here. This is only the room it has.
        b.show(Lang.t("Spiller Info"), lines, false, (x, y, w, h) -> {
            int c = x + w / 2, top = y + 4;
            on[0].rect(c - 6, top, 12, 12, 0xFFB98A6A);
            on[0].rect(c - 6, top, 12, 4, 0xFF4A3222);
            on[0].rect(c - 12, top + 12, 24, 18, 0xFFB98A6A);
            on[0].rect(c - 6, top + 12, 12, 18, 0xFF3F8C8C);
            on[0].rect(c - 6, top + 30, 12, 20, 0xFF3A3F7A);
        }, time);
        for (String s : new String[]{"§cAuto Mine: kunne ikke købe en ny hakke - slukket.",
                "§c[Auto Mine] Skiltet ved 23 62 -688 svarer ikke.", "§b[Massiveo's addons] §rRustnings-skins er nu til."}) {
            b.say(Lang.t(s), time);
            check(!english || !Lang.t(s).equals(s), "in English: " + Lang.t(s));
        }
        Picture p = null;
        for (int i = 0; i < 12; i++) {
            p = new Picture(427, 240);
            p.world();
            on[0] = p;
            b.draw(p, 427, 240, 232, time += 60);
        }
        p.save(new File(out, "95-bobler.png"), 3);
        Picture hud = new Picture(427, 240);
        hud.world();
        java.util.List<BotHud.Row> rows = java.util.Arrays.asList(
                new BotHud.Row("Auto Mine", "42 min", Lang.t("henter ny hakke") + ", 128 " + Lang.t("jern") + ", " + Lang.t("hakke") + " 37%"),
                new BotHud.Row("Farm Bot", "12 min", "86 " + Lang.t("høstet")),
                new BotHud.Row(Lang.t("Auto Følg"), "3 min", Lang.t("følger") + " Freja_01"));
        int[] hs = BotHud.size(hud, rows);
        BotHud.draw(hud, rows, 427 - hs[0] - 8, 8);
        hud.save(new File(out, "97-bot-hud.png"), 3);
    }

    /** The small decisions behind the new pages, and the guide's card. */
    private static void rules(CelleConfig c, File out) throws Exception {
        check(StopRules.step(StopRules.MINUTES, 0, 1) == 5 && StopRules.step(StopRules.MINUTES, 5, -1) == 0
                && StopRules.step(StopRules.MINUTES, 480, 1) == 0 && StopRules.step(StopRules.AMOUNTS, 100, 1) == 128,
                "stop rules step through their list, also from a number between two");
        check(StopRules.reached(299999, 9, 5, 10) == null && "time".equals(StopRules.reached(300000, 0, 5, 0))
                && "amount".equals(StopRules.reached(0, 10, 0, 10)) && StopRules.reached(1L << 40, 1 << 30, 0, 0) == null,
                "stop rules stop on time, on amount, and never when both are 0");
        long[] in = {3, 1, 0, 10, 0, -1, -1};
        String[] said = {"cmine1 vil blive resat om 3 sekunder.", "cmine1 vil blive resat om 1 sekunder.", "cmine1 resetter!",
                "b will be resetting in 10 seconds.", "Minen er genoprettet", "Otto: hej om 3 sekunder", null};
        for (int i = 0; i < in.length; i++) {
            check(AutoMine.resetIn(said[i]) == in[i], "reset in the chat: " + said[i]);
        }
        java.util.List<FarmSpot> some = new java.util.ArrayList<FarmSpot>();
        for (String name : new String[] {"C61", "C61 (2)", "Sted 1"}) {
            FarmSpot f = new FarmSpot();
            f.name = name;
            some.add(f);
        }
        check("C61 (3)".equals(FarmRound.free("C61", some)) && "Sted 2".equals(FarmRound.free("", some))
                && "C7".equals(FarmRound.free("C7", some)), "a farm place gets a name nobody has");
        com.google.gson.Gson g = new com.google.gson.Gson();
        c.farmSpots.addAll(some);
        check(g.fromJson(g.toJson(some), FarmSpot[].class)[1].name.equals("C61 (2)"), "farm places can be saved");
        for (String lang : new String[] {"da", "en"}) {
            c.language = lang;
            MineProfile p = new MineProfile("Ny");
            Picture all = new Picture(427, 240);
            all.world();
            for (int step = 0; step < 4; step++) {
                p.shopSet = step == 1;
                for (String line : MineGuide.lines(step, p, step == 0)) {
                    read(line);
                    fits(all, line, 300);
                }
                Picture one = new Picture(427, 240);
                one.world();
                MineGuide.draw(one, 427, 240, step, p, false);
                one.save(new File(out, "98-guide-" + lang + "-" + (step + 1) + ".png"), 2);
            }
        }
        c.language = "da";
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "build/hub-preview");
        out.mkdirs();
        File cfgFile = File.createTempFile("hub-preview", ".json");
        cfgFile.delete();
        CelleConfig c = new CelleConfig(cfgFile);
        c.migrateMineProfiles();
        c.applyFirstRun();
        MassiveOsFreakyAddons.config = c;
        c.activeMineProfile().areaSet = true;
        c.antiAfkEnabled = true;
        c.espAddonEnabled = true;
        c.playerEspEnabled = true;
        c.bandeMembers.addAll(Arrays.asList("Mads", "Freja_01", "KongenAfB"));
        c.celleBuyerWhitelist.addAll(Arrays.asList("A-12", "B-04"));
        java.util.Map<String, String> staff = new java.util.LinkedHashMap<String, String>();
        staff.put("Slyqnn", "Officer");
        staff.put("Tyenda", "A Vagt");
        staff.put("freakdk", "");
        File staffFile = new File(out, "staff.json");
        staffFile.delete();
        StaffList.INSTANCE.load(staffFile, staff);
        StaffList.INSTANCE.is("OGSword", "A Vagt", System.currentTimeMillis());
        StaffList.INSTANCE.is("KevinKrisV2", "A Vagt, Mod", System.currentTimeMillis() - 2 * 86400000L);
        StaffList.INSTANCE.add("Min_Egen");
        StaffList.INSTANCE.remove("Tyenda");

        boolean[] closed = new boolean[1];
        HubUi ui = new HubUi(() -> closed[0] = true);
        int w = 427, h = 240, x0 = (w - 400) / 2, y0 = (h - 228) / 2;

        // The question that comes up once.
        frame(ui, w, h, 0, 0).save(new File(out, "00-risiko.png"), 3);
        ui.click(x0 + 20, y0 + 40);
        check(!c.riskSeen, "nothing behind the question can be clicked");
        ui.click(x0 + 85 + 230 - 40, y0 + 75 + 78 - 16);
        check(c.riskSeen, "Forstaaet is remembered");

        pages(ui, c, out, w, h, x0, y0);
        english(ui, c, new File(out, "en"), w, h, x0, y0);

        rules(c, out);
        bubbles(out, false);
        c.language = "en";
        bubbles(new File(out, "en"), true);
        c.language = "da";

        // A switch says what it is set to, with the mouse on it and without.
        ui.open("Freecam", null);
        int sx = x0 + 400 - 10 - 4, sy = y0 + 25 + 25 + 18 * 2 + 8;
        int away = frame(ui, w, h, 0, 0).img.getRGB(sx, sy), on = frame(ui, w, h, sx, sy).img.getRGB(sx, sy);
        c.freecamFollowLook = false;
        int off = frame(ui, w, h, sx, sy).img.getRGB(sx, sy);
        c.freecamFollowLook = true;
        check(away == on && on != off, "a switch shows what it is set to, pointed at or not");

        // The movements, a frame at a time: coming up, a new feature, another tab.
        ui.open("Auto Mine", "Mine");
        frame(ui, w, h, 0, 0);
        ui.opened();
        film(ui, w, h, 0, 0, new File(out, "film-1-aabner.png"));
        ui.click(x0 + 30, y0 + 24 + 5 + 18 * 3 + 6);
        film(ui, w, h, x0 + 30, y0 + 24 + 5 + 18 * 3 + 6, new File(out, "film-2-liste.png"));
        ui.open("Auto Mine", "Mine");
        frame(ui, w, h, 0, 0);
        ui.key((char) 0, Keyboard.KEY_RIGHT, null);
        film(ui, w, h, 0, 0, new File(out, "film-3-fane.png"));
        c.hubMotion = false;
        ui.opened();
        Picture still = new Picture(w, h), after = new Picture(w, h);
        still.world();
        ui.draw(still, w, h, 0, 0, time += 16);
        after.world();
        ui.draw(after, w, h, 0, 0, time += 500);
        check(Arrays.equals(pixels(still), pixels(after)), "with Animationer off it is all there at once");
        c.hubMotion = true;

        // A switch in the list, without leaving the page that is open.
        ui.open("Auto Mine", "Mine");
        frame(ui, w, h, 0, 0);
        boolean was = c.fastMineEnabled;
        ui.click(x0 + 112 - 15, y0 + 24 + 5 + 18 + 6);
        check(c.fastMineEnabled != was, "the switch in the list turns Fast Mine on");

        // Arrows on a value.
        ui.open("Auto Mine", "Gravning");
        frame(ui, w, h, 0, 0);
        double d = c.autoMineApproachDist;
        check(ui.press("Afstand") && c.autoMineApproachDist > d, "Afstand steps up");
        check(ui.press("Saml jern"), "Saml jern is there");

        // Writing: a name that is kept, and one that is sent with Enter.
        ui.open("Auto Mine", "Mine");
        frame(ui, w, h, 0, 0);
        int right = x0 + 400 - 30;
        ui.click(right, y0 + 25 + 25 + 16 + 18 + 6);
        check(ui.writing(), "clicking Navn starts writing");
        for (int i = 0; i < 24; i++) {
            ui.key((char) 8, Keyboard.KEY_BACK, null);
        }
        type(ui, "B-minen");
        frame(ui, w, h, 0, 0).save(new File(out, "90-skriver.png"), 3);
        ui.click(x0 + 200, y0 + 12);
        check("B-minen".equals(c.activeMineProfile().displayName()), "the name is kept when you click away");
        c.espAllPlayers = true; // no status line, so the field is where the click is
        ui.open("Venner", null);
        frame(ui, w, h, 0, 0);
        ui.click(right, y0 + 25 + 25 + 16 + 6);
        ui.key((char) 22, Keyboard.KEY_V, "Sofus");
        ui.key('\r', Keyboard.KEY_RETURN, null);
        check(c.bandeMembers.contains("Sofus"), "a name that was pasted is added with Enter");
        ui.key((char) 27, Keyboard.KEY_ESCAPE, null);
        check(!ui.writing(), "Esc stops writing");

        // Searching finds things on pages too, and opens the page.
        frame(ui, w, h, 0, 0);
        ui.click(x0 + 400 - 60, y0 + 12);
        type(ui, "staff tæt");
        frame(ui, w, h, 0, 0).save(new File(out, "91-soeg.png"), 3);
        ui.key('\r', Keyboard.KEY_RETURN, null);
        Picture p = frame(ui, w, h, 0, 0);
        p.save(new File(out, "92-fundet.png"), 3);
        check(ui.press("Staff tæt på"), "searching for staff tæt opens Sikkerhed");
        ui.key((char) 27, Keyboard.KEY_ESCAPE, null);
        frame(ui, w, h, 0, 0);
        ui.click(x0 + 400 - 60, y0 + 12);
        type(ui, "esp");
        frame(ui, w, h, 0, 0).save(new File(out, "93-esp.png"), 3);
        check("ESP".equals(ui.openName()), "writing esp opens ESP without a click");
        check(ui.key((char) 27, Keyboard.KEY_ESCAPE, null), "Esc clears the search first");
        check(!ui.key((char) 27, Keyboard.KEY_ESCAPE, null), "and then leaves the rest to the window");

        // As small as it gets before everything is scaled down, with the longest page scrolled to its end.
        ui.open("Celle Scanner", "Liste");
        frame(ui, 384, 202, 0, 0);
        for (int i = 0; i < 20; i++) {
            ui.wheel(300, 100, -1);
        }
        frame(ui, 384, 202, 0, 0).save(new File(out, "93-lille.png"), 3);

        // Every colour there is.
        for (int i = 0; i < Style.PRESETS.length; i++) {
            ThemeStore.set(ThemeKey.ACCENT, Style.PRESETS[i]);
            ui.open("ESP", "Spillere");
            frame(ui, w, h, 0, 0).save(new File(out, "94-farve-" + i + ".png"), 3);
        }

        // The shape decides which settings there are under it.
        ui.open("ESP", "Spillere");
        for (int i = 0; i < 4; i++) {
            ui.press("Form");
        }
        check("Glow".equals(c.espMode), "the fifth shape is Glow");
        check(ui.press("Glow farve") && ThemeKey.ESP_GLOW.get() == 0xFFFFFF, "and then it has a colour to choose");
        ui.press("Glow farve");
        ui.press("Glow farve");
        frame(ui, w, h, 0, 0).save(new File(out, "95-glow.png"), 3);
        ui.open("Udseende", null);
        check(ui.press("Sprog / Language") && Lang.english(), "the language can be changed in the window");
        frame(ui, w, h, 0, 0).save(new File(out, "96-sprog.png"), 3);
        c.save();
        CelleConfig again = new CelleConfig(cfgFile);
        again.load();
        check("en".equals(again.language) && "Glow".equals(again.espMode) && "mit-look".equals(again.theme)
                && again.hubSize == c.hubSize, "and it is all kept in the file");
        ui.press("Sprog / Language");

        String me = "Otto";
        java.util.List<String> who = Arrays.asList("Mads", "Freja_01");
        check("Mads".equals(KillEffects.killedInChat("Mads blev dræbt af Otto", me, who)), "killed by me");
        check("Freja_01".equals(KillEffects.killedInChat("Du dræbte Freja_01!", me, who)), "du draebte");
        check(KillEffects.killedInChat("Otto blev dræbt af Mads", me, who) == null, "killed by them is not a kill");
        check(KillEffects.killedInChat("Du blev dræbt af Mads", me, who) == null, "nor is du blev draebt af");
        check(KillEffects.killedInChat("Mads: jeg dræbte Otto", me, who) == null, "nor is something a player writes");
        String[] pm = PrivateMessages.read("[[C] forrestfamilybif -> mig]: århh ja");
        check(pm != null && "forrestfamilybif".equals(pm[0]) && "århh ja".equals(pm[1]) && "in".equals(pm[2]),
                "a private message from someone");
        pm = PrivateMessages.read("[mig -> Mads] hej");
        check(pm != null && "Mads".equals(pm[0]) && "out".equals(pm[2]), "and one from you");
        check(PrivateMessages.read("[NN35][4][B+] manti2630: [[C] forrestfamilybif -> mig]: århh ja") == null,
                "a player quoting one in chat is not one");
        check(PrivateMessages.read("Double Drop -> Iron Ore") == null, "nor is Double Drop");

    }
}
