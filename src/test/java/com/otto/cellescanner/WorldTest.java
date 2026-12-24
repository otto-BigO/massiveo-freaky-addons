package com.otto.cellescanner;

import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import static com.otto.cellescanner.StudioTest.check;
import static com.otto.cellescanner.StudioTest.drag;
import static com.otto.cellescanner.StudioTest.find;
import static com.otto.cellescanner.StudioTest.frame;
import static com.otto.cellescanner.StudioTest.fresh;
import static com.otto.cellescanner.StudioTest.need;
import static com.otto.cellescanner.StudioTest.picture;
import static com.otto.cellescanner.StudioTest.press;

/** The lines and boxes in the world: what the file says, what they are made of, the small world and the page for it. Run by StudioTest. */
final class WorldTest {

    private WorldTest() {
    }

    static void all() throws Exception {
        ThemeStore.init(java.nio.file.Files.createTempDirectory("verden").toFile());
        file();
        pieces();
        sets();
        seen();
        drawn();
        page();
    }

    static Marks any(Random r) {
        Marks m = Marks.PLAIN;
        for (Mark k : Mark.values()) {
            for (Marks.N n : Marks.N.values()) {
                m = r.nextInt(3) > 0 ? m : m.with(k, n, r.nextInt(1000) - 300);
            }
            for (Marks.C c : Marks.C.values()) {
                m = r.nextInt(3) > 0 ? m : m.with(k, c, r.nextInt());
            }
            for (Marks.Slot s : Marks.Slot.values()) {
                m = r.nextInt(3) > 0 ? m : m.with(k, s, String.format("%016x", r.nextLong()));
            }
        }
        for (int i = r.nextInt(5); i > 0; i--) {
            m = m.with(Marks.id(Marks.Of.values()[r.nextInt(3)], "Navn_" + r.nextInt(9)), r.nextInt() & 0xFFFFFF);
        }
        return m;
    }

    private static void file() {
        Random r = new Random(4);
        for (int i = 0; i < 1500; i++) {
            Marks m = any(r);
            String json = m.toJson().toString();
            need(Marks.fromJson(new JsonParser().parse(json)).equals(m), json);
            char[] a = json.toCharArray();
            for (int n = 0; n < 3; n++) {
                a[r.nextInt(a.length)] = "{}[]\",:0129-e.#xn".charAt(r.nextInt(17));
            }
            try {
                Marks odd = Marks.fromJson(new JsonParser().parse(new String(a)));
                for (Mark k : Mark.values()) {
                    for (Marks.N n : Marks.N.values()) {
                        need(odd.get(k, n) >= n.least && odd.get(k, n) <= n.most || odd.get(k, n) == k.plain(n), "out of range: " + k + " " + n);
                    }
                    need(odd.get(k, Marks.N.TYPE) < k.types() && odd.get(k, Marks.N.PAINT) < Math.max(1, k.paints()), "a type it does not have: " + k);
                }
            } catch (com.google.gson.JsonParseException notJson) {
                // it does not get as far as this
            }
        }
        for (Mark k : Mark.values()) {
            need(!Marks.PLAIN.own(k), "the mod draws it as it always has: " + k);
        }
        Theme t = new Theme("x");
        need(t.isStandard() && !t.toJson().has("world"), "nothing is written when nothing is changed");
        t.marks = Marks.PLAIN.with(Marks.id(Marks.Of.PLAYER, "Mads"), 0xFF0000).with(Marks.id(Marks.Of.KIND, "Creeper"), 0x00FF00).with(Mark.ROUTE_WALK, Marks.N.WIDTH, 200);
        need(Theme.fromJson(t.toJson()).sameLook(t) && !t.isStandard(), "it is a part of the theme");
        Theme sent = t.only(java.util.EnumSet.allOf(ThemeFile.Piece.class));
        check(sent.marks.names.size() == 1 && sent.marks.named(Marks.Of.KIND, "CREEPER", 0) == 0x00FF00 && t.marks.names.size() == 2,
                "1,500 of them written and read again, and who one plays with is not sent along");
    }

    /** Remembers what it is given. */
    private static final class Pile implements Strokes.Sink {
        final List<double[]> quads = new ArrayList<double[]>();
        final List<int[]> colours = new ArrayList<int[]>();

        public void next(Mark m, int walls) {
        }

        public void quad(double[] at, int[] argb) {
            quads.add(at.clone());
            colours.add(argb.clone());
        }

        public void picture(Img i, double[] at, int argb) {
            quads.add(at.clone());
            colours.add(new int[] {argb});
        }
    }

    private static double off(double[] q, int a, int b) {
        double x = q[a * 3] - q[b * 3], y = q[a * 3 + 1] - q[b * 3 + 1], z = q[a * 3 + 2] - q[b * 3 + 2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static void pieces() {
        // 1000 pixels up a view that is 2 wide one block away: one pixel is 0.002 there.
        double pixel = 0.002;
        Pile p = new Pile();
        new Strokes(p, Marks.PLAIN, 0, 0, 0, pixel, 0).line(Mark.FRIEND, -1, 0, -10, 1, 0, -10, 0x123456, 1, 1, 4);
        need(p.quads.size() == 1 && Math.abs(off(p.quads.get(0), 0, 1) - 4 * pixel * Math.sqrt(101)) < 1e-9, "four pixels wide, ten blocks away");
        need(p.colours.get(0)[0] == 0xFF123456, "in its own colour");
        p = new Pile();
        new Strokes(p, Marks.PLAIN, 0, 1.6, 0, pixel, 0).line(Mark.FRIEND, 0, 0, 30, 0, 0, -30, 0, 1, 1, 4);
        need(p.quads.size() > 8, "something long that goes by close is cut up");
        for (int type = 1; type < 3; type++) {
            p = new Pile();
            Marks m = Marks.PLAIN.with(Mark.FRIEND, Marks.N.TYPE, type);
            new Strokes(p, m, 0, 0, 0, pixel, 0).line(Mark.FRIEND, -3, 0, -10, 3, 0, -10, 0, 1, 1, 2);
            double least = 9, most = -9;
            for (double[] q : p.quads) {
                for (int i = 0; i < 4; i++) {
                    least = Math.min(least, q[i * 3]);
                    most = Math.max(most, q[i * 3]);
                }
            }
            need(p.quads.size() > 6 && least < -2.8 && least > -3.1 && most > 2.8 && most < 3.1, "it goes from one end to the other: " + type);
        }
        for (Marks.N n : new Marks.N[] {Marks.N.TYPE, Marks.N.PAINT, Marks.N.SHAPE}) {
            for (Mark k : Mark.values()) {
                for (int v = 0; k.has(n) && v <= n.most; v++) {
                    Marks m = Marks.PLAIN.with(k, n, v).with(k, Marks.C.SECOND, 0xFF00FF).with(k, Marks.C.WALKED, 1).with(k, Marks.C.GOAL, 2).with(k, Marks.C.JUMP, 3);
                    p = new Pile();
                    Strokes s = new Strokes(p, m, 0, 2, 0, pixel, 123456);
                    s.box(k, -4, 0, -9, -1, 3, -6, 0x808080, 0.9, 2.5, 0.2);
                    s.box(k, 0, 0, 0, 0, 0, 0, 0x808080, 0.9, 2.5, 0.2);
                    s.box(k, -1, 1, -1, 1, 3, 1, 0x808080, 0.9, 2.5, 0.2);
                    s.ring(k, 0, 0, 0, 3, 0x80808080, 2);
                    if (k.kind == Mark.Kind.ROUTE) {
                        s.route(k, new double[] {0, 0, 0, 0, 0, 0, 3, 0, -3, 3, 1, -4, 3, 3, -4, 9, 3, -40}, 2, new boolean[6], 0x808080, 0.9, 3, true);
                    }
                    need(!p.quads.isEmpty() && p.quads.size() < 4000, k + " " + n + " " + v + ": " + p.quads.size());
                    for (double[] q : p.quads) {
                        for (double d : q) {
                            need(!Double.isNaN(d) && Math.abs(d) < 60, k + " " + n + " " + v + ": " + Arrays.toString(q));
                        }
                    }
                }
            }
        }
        Marks far = Marks.PLAIN.with(Mark.ROUTE_WALK, Marks.N.RANGE, 5);
        p = new Pile();
        new Strokes(p, far, 0, 2, 0, pixel, 0).route(Mark.ROUTE_WALK, new double[] {0, 0, 0, 0, 0, -30}, 0, null, 0, 1, 3, false);
        for (double[] q : p.quads) {
            need(q[2] > -5.1 && q[8] > -5.1, "no further than it is asked to");
        }
        need(Strokes.whole(Marks.PLAIN, Mark.FRIEND, 0x112233, 5, 77) == 0x112233, "one colour stays that");
        Set<Integer> pulse = new TreeSet<Integer>();
        Marks beat = Marks.PLAIN.with(Mark.FRIEND, Marks.N.PAINT, Marks.PULSE).with(Mark.FRIEND, Marks.C.SECOND, 0xFFFFFF);
        for (int ms = 0; ms < 4000; ms++) {
            pulse.add(Strokes.whole(beat, Mark.FRIEND, 0, 5, ms));
        }
        check(pulse.size() == 17, "lines as wide as they should be, dashes from end to end, and a figure changes in 17 steps");
    }

    private static void sets() {
        Theme t = new Theme("x");
        t.set(ThemeKey.MINE_BIN, 0x123456);
        t.set(ThemeKey.MINE_LAYER, 0x123456);
        MineOverlay.THEMES[2].into(t);
        need(t.get(ThemeKey.MINE_BIN) == MineOverlay.THEMES[2].warn && t.get(ThemeKey.MINE_LAYER) == MineOverlay.THEMES[2].area, "a set is all of it");
        MineOverlay.THEMES[0].into(t);
        need(t.isStandard(), "the first is what the mod has");
        t.set(ThemeKey.ROUTE, 0x445566);
        need(t.get(ThemeKey.ROUTE_FOLLOW) == 0xFF445566 && t.get(ThemeKey.CELLE_SOON) == t.get(ThemeKey.CELLE_SOLD), "what has no colour of its own is as the one it belongs to");
        for (ThemeKey k : ThemeKey.values()) {
            if (k.world()) {
                boolean there = false;
                for (Mark m : Mark.values()) {
                    there |= WorldPage.keys(m).contains(k);
                }
                need(there || k.id.startsWith("esp.health"), "cannot be reached from the world: " + k.id);
            }
        }
        check(true, "the four sets of Auto Mine, and every colour of the world has a place there");
    }

    private static int changed(Img a, Img b) {
        int n = 0;
        for (int i = 0; i < a.argb.length; i++) {
            n += a.argb[i] != b.argb[i] ? 1 : 0;
        }
        return n;
    }

    private static Img of(Theme t, Mark chosen) {
        return new WorldView().get(t, 300, 170, 2, chosen);
    }

    /** From low down on the other side, where there is more in the way. */
    private static Img behind(Theme t) {
        WorldView v = new WorldView();
        v.yaw = 200f;
        v.pitch = 12f;
        return v.get(t, 300, 170, 2, null);
    }

    /** Everything that can be changed is there to be seen in the small world. */
    private static void seen() {
        boolean moving = MassiveOsFreakyAddons.config.hubMotion;
        MassiveOsFreakyAddons.config.hubMotion = false; // so what is not changed is the same each time
        String star = Pictures.add(new Film(new Img[] {SkyTest.photo(64, 64)}, 1000));
        Theme plain = new Theme("x");
        for (Mark m : Mark.values()) {
            if (m.kind == Mark.Kind.SIGN || m.kind == Mark.Kind.HEARTS) {
                continue; // those are written on top by the page
            }
            Mark chosen = m == Mark.KILL ? m : null;
            Img was = of(plain, chosen);
            if (m.key != null) {
                Theme t = plain.copy("");
                t.set(m == Mark.PLAYER_LINE ? ThemeKey.ESP_LINE : m == Mark.AIM_RING ? ThemeKey.AIM_LOCKED : m.key, 0xFFFF00FF);
                need(changed(was, of(t, chosen)) > 20, "the colour of " + m);
            }
            for (Marks.N n : Marks.N.values()) {
                if (!m.has(n) || n == Marks.N.SPEED && m != Mark.KILL || m == Mark.KILL && n != Marks.N.WIDTH && n != Marks.N.AMOUNT) {
                    continue;
                }
                int to = n == Marks.N.PAINT || n == Marks.N.TYPE ? 1 : n == Marks.N.SHAPE ? (m.plain(n) + 1) % Marks.SHAPES : n == Marks.N.WALLS ? (m.plain(n) + 2) % 3
                        : n == Marks.N.RANGE ? 3 : n == Marks.N.HEIGHT ? 80 : n == Marks.N.FILL ? 60 : n == Marks.N.OPACITY ? 30 : 300;
                Theme t = plain.copy("");
                t.marks = t.marks.with(m, n, to);
                need(changed(was, of(t, chosen)) + (n == Marks.N.WALLS ? changed(behind(plain), behind(t)) : 0) > 8, n + " of " + m);
            }
            for (Marks.C c : Marks.C.values()) {
                if (m.has(c) && c != Marks.C.SECOND) {
                    Theme t = plain.copy("");
                    t.marks = t.marks.with(m, c, 0xFF00FF);
                    need(changed(was, of(t, chosen)) > 8, c + " of " + m);
                }
            }
            if (m.has(Marks.Slot.PICTURE)) {
                Theme t = plain.copy("");
                t.marks = t.marks.with(m, Marks.Slot.PICTURE, star);
                t.marks = m.kind == Mark.Kind.ROUTE ? t.marks.with(m, Marks.N.TYPE, Marks.PICTURES) : t.marks;
                need(changed(was, of(t, chosen)) > 8, "a picture for " + m);
            }
        }
        check(true, "every colour and every setting of all " + Mark.values().length + " can be seen in the small world");
        MassiveOsFreakyAddons.config.hubMotion = moving;
        // From somewhere or other, each can be taken hold of.
        Set<Mark> found = new java.util.HashSet<Mark>();
        WorldView v = new WorldView();
        for (int yaw = 0; yaw < 360; yaw += 45) {
            v.yaw = yaw;
            v.get(plain, 300, 170, 2, null);
            for (int y = 0; y < 170; y += 2) {
                for (int x = 0; x < 300; x += 2) {
                    found.add(v.at(x / 300.0, y / 170.0));
                }
            }
        }
        for (Mark m : Mark.values()) {
            need(found.contains(m) || m.kind == Mark.Kind.SIGN || m.kind == Mark.Kind.HEARTS || m == Mark.KILL, "cannot be clicked: " + m);
        }
        long turning = quickest(v, plain, 1), still = quickest(v, plain, 2);
        check(turning < 30, "and can be clicked, " + turning + " ms for a picture while it is turned and " + still + " ms for one that stands still");
    }

    /** The best of twenty, in ms: the others may have had to wait for something else on the computer. */
    private static long quickest(WorldView v, Theme t, int f) {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 20; i++) {
            v.yaw = i;
            long at = System.nanoTime();
            v.get(t, 380, 300, f, null);
            best = Math.min(best, System.nanoTime() - at);
        }
        return best / 1000000;
    }

    private static Marks now() {
        return ThemeStore.now().marks;
    }

    private static void page() throws Exception {
        StudioTest.w = 640;
        StudioTest.h = 720;
        fresh();
        press("Verden");
        need(find("Samme farve til alle") != null && find("Klik på det, du vil rette. Træk for at dreje.") != null, "the page is there");
        float yaw = StudioTest.ui.world.turn.yaw;
        drag(260, 300, 60, 10, false);
        need(StudioTest.ui.world.turn.yaw != yaw && StudioTest.ui.world.chosen == null, "it turns, and nothing is chosen by that");
        float far = StudioTest.ui.world.turn.far;
        StudioTest.ui.wheel(260, 300, 1);
        need(StudioTest.ui.world.turn.far < far, "the wheel goes closer");
        StudioTest.ui.world.turn.set(0, 34, far);
        frame(0, 0);
        Set<Mark> clicked = new TreeSet<Mark>();
        for (int y = 40; y < 690; y += 6) {
            for (int x = 124; x < 480; x += 6) {
                Mark m = StudioTest.ui.world.at(StudioTest.ui.view, x, y);
                if (m != null && clicked.add(m)) {
                    StudioTest.ui.click(x, y, false);
                    StudioTest.ui.release(x, y);
                    frame(0, 0);
                    need(StudioTest.ui.world.chosen == m, "clicked " + m + " at " + x + "," + y + " in " + StudioTest.ui.view.x + "," + StudioTest.ui.view.y + "," + StudioTest.ui.view.w + "," + StudioTest.ui.view.h + ", got " + StudioTest.ui.world.chosen);
                    find("Tilbage");
                }
            }
        }
        Set<Mark> not = new TreeSet<Mark>(Arrays.asList(Mark.values()));
        not.removeAll(clicked);
        need(clicked.size() > 28, "most can be clicked from where one starts, not " + not);

        StudioTest.ui.world.choose(null);
        StudioTest.ui.wheel(40, 600, 40); // the list has followed along to the last one that was clicked
        frame(0, 0);
        press("Rute: Gå til celle");
        press("Hel");
        press("Stiplet");
        press("Én farve");
        press("Svag");
        need(now().get(Mark.ROUTE_WALK, Marks.N.TYPE) == Marks.DOTS && now().get(Mark.ROUTE_WALK, Marks.N.PAINT) == Marks.DISTANCE
                && now().get(Mark.ROUTE_WALK, Marks.N.WALLS) == Marks.SEEN && Marks.live.equals(now()), "type, colour type and walls");
        press("Gået");
        press("Tilbage");
        StudioTest.ui.key((char) 26, 44, true, false, null);
        frame(0, 0);
        need(now().get(Mark.ROUTE_WALK, Marks.N.WALLS) == Marks.FAINT, "Ctrl+Z takes one step back");
        StudioTest.onClipboard = new java.awt.image.BufferedImage(200, 100, 2);
        StudioTest.ui.key((char) 22, 47, true, false, "");
        SkyTest.fetched();
        need(now().image(Mark.ROUTE_WALK, Marks.Slot.PICTURE) != null && now().get(Mark.ROUTE_WALK, Marks.N.TYPE) == Marks.PICTURES, "Ctrl+V puts a picture on the route");
        press("Nulstil stilen");
        check(now().isPlain(), "a route changed, pasted on and put back");

        press("Tilbage");
        press("Klar");
        need(ThemeStore.now().get(ThemeKey.MINE_AREA) == MineOverlay.THEMES[1].area, "the next set of Auto Mine");
        press("+ En spiller");
        press("Skriv navnet");
        for (char ch : "Mads".toCharArray()) {
            StudioTest.ui.key(ch, 0, false, false, null);
        }
        StudioTest.ui.key((char) 13, 28, false, false, null);
        frame(0, 0);
        StudioTest.ui.world.settings();
        need(find("mads") != null, "a colour for him is being chosen");
        press("Tilbage");
        press("+ En blok");
        press("Diamond ore");
        press("Tilbage");
        press("+ Et mob eller en ting");
        press("Creeper");
        need(now().names.isEmpty(), "nothing is changed before there is a colour");
        press("FFFFFF");
        for (int i = 0; i < 6; i++) {
            StudioTest.ui.key((char) 8, 14, false, false, null);
        }
        for (char ch : "12AB34".toCharArray()) {
            StudioTest.ui.key(ch, 0, false, false, null);
        }
        StudioTest.ui.key((char) 13, 28, false, false, null);
        frame(0, 0);
        need(now().named(Marks.Of.KIND, "creeper", 0) == 0x12AB34, "a colour for creepers: " + now().names);
        press("Tilbage");
        frame(0, 0);
        check(find("+ En blok") != null, "colours by name");
        press("Nulstil alle streger");
        need(now().isPlain(), "all of it back");
        StudioTest.h = 360;
    }

    private static void drawn() throws Exception {
        String star = Pictures.add(new Film(new Img[] {SkyTest.photo(64, 64)}, 1000));
        Set<String> cut = new TreeSet<String>();
        for (String lang : new String[] {"da", "en"}) {
            MassiveOsFreakyAddons.config.language = lang;
            for (int[] size : new int[][] {{427, 900}, {640, 900}}) {
                StudioTest.w = size[0];
                StudioTest.h = size[1];
                fresh();
                StudioTest.ui.go(Surface.WORLD);
                Marks all = Marks.PLAIN;
                for (Mark m : Mark.values()) {
                    all = all.with(m, Marks.N.PAINT, 3).with(m, Marks.Slot.PICTURE, star);
                }
                StudioTest.ui.theme().marks = all;
                StudioTest.ui.save();
                for (int i = -1; i < Mark.values().length; i++) {
                    StudioTest.ui.world.choose(i < 0 ? null : Mark.values()[i]);
                    frame(0, 0);
                    for (String s : StudioTest.look.words) {
                        need(lang.equals("da") || !s.matches("(?s).*[\u00e6\u00f8\u00e5\u00c6\u00d8\u00c5].*"), "not in English: " + s);
                        need(!s.contains("mark:") && !s.contains("key:"), "has no name: " + s);
                        if (s.endsWith("...")) {
                            cut.add(s);
                        }
                    }
                }
            }
        }
        MassiveOsFreakyAddons.config.language = "da";
        need(cut.isEmpty(), "too long: " + cut);
        StudioTest.w = 640;
        StudioTest.h = 360;
        fresh();
        StudioTest.ui.go(Surface.WORLD);
        picture("verden-0", 0, 0);
        Marks m = Marks.PLAIN.with(Mark.ROUTE_WALK, Marks.N.TYPE, Marks.ARROWS).with(Mark.ROUTE_WALK, Marks.C.JUMP, 0xFFC040).with(Mark.ROUTE_WALK, Marks.C.GOAL, 0x60FF60)
                .with(Mark.ROUTE_WALK, Marks.C.WALKED, 0x606060).with(Mark.ROUTE_FOLLOW, Marks.N.TYPE, Marks.FEET).with(Mark.ROUTE_MINE, Marks.N.TYPE, Marks.PICTURES)
                .with(Mark.ROUTE_MINE, Marks.Slot.PICTURE, star).with(Mark.MINE_AREA, Marks.N.TYPE, Marks.DASHED).with(Mark.MINE_AREA, Marks.N.SHAPE, Marks.FULL)
                .with(Mark.FRIEND, Marks.N.WIDTH, 250).with(Mark.OTHER, Marks.N.PAINT, Marks.FADE).with(Mark.OTHER, Marks.C.SECOND, 0x40FFFF).with(Mark.STAFF, Marks.N.WALLS, Marks.FAINT)
                .with(Mark.CELLE_FREE, Marks.N.SHAPE, Marks.CORNERS).with(Mark.CELLE_SOLD, Marks.N.TYPE, Marks.DOTS).with(Mark.CELLE_FOUND, Marks.N.FILL, 40)
                .with(Mark.AIM_RING, Marks.N.TYPE, Marks.DASHED).with(Mark.AIM_MARK, Marks.N.WIDTH, 200).with(Mark.HEARTS, Marks.Slot.PICTURE, star)
                .with(Mark.PLAYER_LINE, Marks.N.TYPE, Marks.DASHED).with(Mark.NAME, Marks.N.WIDTH, 150);
        StudioTest.ui.theme().marks = m;
        StudioTest.ui.save();
        picture("verden-1", 0, 0);
        StudioTest.ui.world.choose(Mark.KILL);
        picture("verden-2", 0, 0);
        StudioTest.w = 427;
        StudioTest.h = 240;
        StudioTest.ui.world.choose(Mark.ROUTE_WALK);
        picture("verden-3", 0, 0);
        StudioTest.w = 640;
        StudioTest.h = 360;
        check(true, "every page in both languages and two sizes");
    }
}
