package com.otto.cellescanner;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.util.Random;

import static com.otto.cellescanner.StudioTest.check;
import static com.otto.cellescanner.StudioTest.drag;
import static com.otto.cellescanner.StudioTest.find;
import static com.otto.cellescanner.StudioTest.frame;
import static com.otto.cellescanner.StudioTest.fresh;
import static com.otto.cellescanner.StudioTest.need;
import static com.otto.cellescanner.StudioTest.picture;
import static com.otto.cellescanner.StudioTest.press;

/** The sky: what is seen where, what the file says, and the page for it. Run by StudioTest. */
final class SkyTest {

    private SkyTest() {
    }

    static void all() throws Exception {
        ThemeStore.init(java.nio.file.Files.createTempDirectory("himmel").toFile());
        file();
        directions();
        light();
        page();
        drawn();
    }

    private static Img plain(int w, int h, int argb) {
        int[] a = new int[w * h];
        java.util.Arrays.fill(a, argb);
        return new Img(w, h, a, true);
    }

    private static String add(Img i) {
        return Pictures.add(new Film(new Img[] {i}, 1000));
    }

    static Sky any(Random r) {
        Sky s = Sky.PLAIN.with(Sky.Kind.values()[r.nextInt(5)]);
        for (Sky.N n : Sky.N.values()) {
            s = r.nextBoolean() ? s : s.with(n, r.nextInt(1200) - 300);
        }
        for (Sky.Colour c : Sky.Colour.values()) {
            s = r.nextBoolean() ? s : s.with(c, r.nextInt());
        }
        for (Sky.Slot at : Sky.Slot.values()) {
            s = r.nextBoolean() ? s : s.with(at, String.format("%016x", r.nextLong()));
        }
        return s;
    }

    private static void file() {
        Random r = new Random(3);
        for (int i = 0; i < 3000; i++) {
            Sky s = any(r);
            String json = s.toJson().toString();
            need(Sky.fromJson(new JsonParser().parse(json)).equals(s), json);
            char[] a = json.toCharArray();
            for (int n = 0; n < 3; n++) {
                a[r.nextInt(a.length)] = "{}[]\",:0129-e.#xn".charAt(r.nextInt(17));
            }
            try {
                Sky odd = Sky.fromJson(new JsonParser().parse(new String(a)));
                for (Sky.N n : Sky.N.values()) {
                    need(odd.get(n) >= n.least && odd.get(n) <= n.most, "out of range: " + n);
                }
            } catch (com.google.gson.JsonParseException notJson) {
                // it does not get as far as this
            }
        }
        Theme t = new Theme("x");
        need(t.isStandard() && !t.toJson().has("sky"), "nothing is written for the ordinary sky");
        t.sky = Sky.PLAIN.with(Sky.N.DRY, 1);
        JsonObject o = t.toJson();
        check(!t.isStandard() && Theme.fromJson(o).sameLook(t) && !Theme.fromJson(o).sameLook(new Theme("x")), "3,000 skies written and read again, and nonsense stays within bounds");
        need(!Sky.PLAIN.own() && !Sky.PLAIN.ownClouds() && !t.sky.own(), "the game draws its own sky when nothing is changed");
    }

    private static final int RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF, WHITE = 0xFFFFFFFF;

    private static boolean near(int a, int b) {
        for (int s = 0; s < 24; s += 8) {
            if (Math.abs((a >> s & 255) - (b >> s & 255)) > 12) {
                return false;
            }
        }
        return true;
    }

    private static int seen(Sky s, double yaw, double pitch, int time) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return SkyView.look(s, time).at(Math.sin(y) * Math.cos(p), Math.sin(p), -Math.cos(y) * Math.cos(p));
    }

    private static void directions() throws Exception {
        // Left to right: red, green, blue, white. The middle is to the north.
        int[] a = new int[400 * 200];
        for (int i = 0; i < a.length; i++) {
            a[i] = new int[] {RED, GREEN, BLUE, WHITE}[i % 400 / 100];
        }
        Sky s = Sky.PLAIN.with(Sky.Kind.AROUND).with(Sky.Slot.DAY, add(new Img(400, 200, a, true)));
        need(near(seen(s, -45, 5, 3000), GREEN) && near(seen(s, 45, 5, 3000), BLUE) && near(seen(s, 135, 5, 3000), WHITE) && near(seen(s, -135, 5, 3000), RED),
                "a 360 photo: what is to the left in it is to the left");
        need(near(seen(s.with(Sky.N.TURN, 90), 45, 5, 3000), GREEN), "turned to the right");
        Sky photo = s.with(Sky.Kind.PHOTO).with(Sky.N.TIMES, 2);
        need(near(seen(photo, -170, 20, 3000), RED) && near(seen(photo, -10, 20, 3000), WHITE) && near(seen(photo, 10, 20, 3000), WHITE) && near(seen(photo, 170, 20, 3000), RED),
                "one photo goes there and back again, so there is no edge");
        Sky box = Sky.PLAIN.with(Sky.Kind.SIDES);
        for (Sky.Slot at : Sky.Slot.values()) {
            if (at.side()) {
                // Dark to the left and at the bottom
                int[] b = new int[64 * 64];
                for (int i = 0; i < b.length; i++) {
                    b[i] = 0xFF000000 | (at.ordinal() * 20) << 16 | (i % 64 * 4) << 8 | 255 - i / 64 * 4;
                }
                box = box.with(at, add(new Img(64, 64, b, true)));
            }
        }
        for (int i = 0; i < 4; i++) {
            int left = seen(box, i * 90 - 40, 0, 3000), right = seen(box, i * 90 + 40, 0, 3000), high = seen(box, i * 90, 40, 3000), low = seen(box, i * 90, -40, 3000);
            need((left >> 16 & 255) == (Sky.Slot.NORTH.ordinal() + i) * 20 && (left >> 8 & 255) < 40 && (right >> 8 & 255) > 210 && (high & 255) > 210 && (low & 255) < 50,
                    "side " + i + " is the right way round");
        }
        // The top goes on from the north side at its bottom edge, and the bottom at its top edge.
        need((seen(box, 0, 50, 3000) & 255) < 50 && (seen(box, 0, -50, 3000) & 255) > 210 && (seen(box, 90, 50, 3000) >> 8 & 255) > 210, "up and down fit the sides");
        check(true, "pictures are the right way round in every direction");

        // Own sun: up is up both when it comes up and when it goes down.
        int[] c = new int[64 * 64];
        for (int i = 0; i < c.length; i++) {
            c[i] = i < c.length / 2 ? i % 64 < 32 ? RED : GREEN : i % 64 < 32 ? BLUE : WHITE;
        }
        Sky sun = Sky.PLAIN.with(Sky.Slot.SUN, add(new Img(64, 64, c, true))).with(Sky.Slot.MOON, add(new Img(64, 64, c, true)));
        for (int moon = 0; moon < 2; moon++) {
            for (float at : new float[] {0.25f, 0.75f}) {
                SkyLook l = new SkyLook(sun, (at + moon * 0.5f) % 1f, 0, WHITE, WHITE, null, 0);
                double[][] b = l.body(moon == 1);
                double east = at == 0.25f ? -1 : 1; // it goes down in the west
                need(Math.abs(b[0][0] - east) < 1e-6 && b[2][1] < -0.99 && b[1][2] * east > 0.99, "upright at " + at + (moon == 1 ? ", the moon" : ""));
                double k = Math.sqrt(1.005), d = 0.05;
                int upLeft = l.body(0xFF000000, moon == 1, east / k, d / k, -d * east / k, b, l.size(moon == 1), null);
                need(near(upLeft, RED), "red is up to the left: " + Integer.toHexString(upLeft));
            }
        }
        check(true, "the sun and the moon stand upright when they come up and go down");
    }

    private static void light() {
        Sky s = Sky.PLAIN.with(Sky.Kind.PHOTO).with(Sky.Slot.DAY, add(plain(300, 200, 0xFF6090C0)));
        need(near(seen(s, 0, 30, 6000), 0xFF6090C0), "as it is by day");
        int night = seen(s, 0, 30, 18000);
        need((night & 255) < 70 && (night & 255) > 40, "darker at night: " + Integer.toHexString(night));
        need(near(seen(s.with(Sky.N.DARK, 0), 0, 30, 18000), 0xFF6090C0), "or not, when that is chosen");
        Sky two = s.with(Sky.Slot.NIGHT, add(plain(300, 200, 0xFF301040)));
        need(near(seen(two, 0, 30, 18000), 0xFF301040) && near(seen(two, 0, 30, 6000), 0xFF6090C0), "one for the day and one for the night");
        SkyLook l = SkyView.look(s, 6000);
        need(near(l.fog, 0xFF6090C0) && near(l.top, 0xFF6090C0), "the fog is the colour of the photo at the horizon");
        need(near(SkyView.look(s.with(Sky.Colour.FOG, 0x102030), 6000).fog, 0xFF102030), "or its own");
        need(SkyView.look(Sky.PLAIN, 6000).starlight == 0 && SkyView.look(Sky.PLAIN, 18000).starlight > 0.6f, "stars at night");
        for (int t = 0; t < 24000; t += 100) { // nothing jumps while a day goes by
            int a = seen(two, 0, 30, t), b = seen(two, 0, 30, (t + 100) % 24000);
            need(near(a, b) || Math.abs((a >> 8 & 255) - (b >> 8 & 255)) < 20, "even at " + t);
        }
        check(true, "day, night and fog fit the picture");
    }

    private static void fetched() throws Exception {
        for (int i = 0; i < 500 && StudioTest.ui.fetching(); i++) {
            Thread.sleep(20);
            frame(0, 0);
        }
        frame(0, 0);
    }

    private static Sky now() {
        return ThemeStore.now().sky;
    }

    private static File save(Img i, String name) throws Exception {
        File f = new File(StudioTest.out, name);
        Pictures.write(new Img[] {i}, f);
        return f;
    }

    private static void page() throws Exception {
        StudioTest.w = 640;
        StudioTest.h = 900; // all of it at once
        fresh();
        press("Himmel");
        need(StudioTest.ui.surface == Surface.SKY && ThemeStore.current().equals(ThemeStore.STANDARD), "looking changes nothing");
        drag(300, 300, 60, 40, false);
        need(StudioTest.ui.sky.yaw != 0 && ThemeStore.current().equals(ThemeStore.STANDARD), "neither does looking around");
        StudioTest.chosen = save(photo(4000, 2000), "stor.png");
        press("Vælg et foto");
        fetched();
        Film f = now().film(Sky.Slot.DAY);
        check(now().kind == Sky.Kind.PHOTO && f != null && f.frames[0].w == 4000 && now().get(Sky.N.SUN) == 0 && now().get(Sky.N.STARS) == 0,
                "a photo as the sky, with nothing of the game's in front of it");
        StudioTest.ui.undo();
        frame(0, 0);
        check(now().isPlain(), "that is one step to undo");
        StudioTest.ui.redo();
        frame(0, 0);
        String[] kinds = {"Foto", "360-foto", "6 sider", "Minecraft", "Farver"};
        for (int i = 0; i < kinds.length; i++) {
            int[] at = null;
            for (int n = 0; n < StudioTest.look.words.size(); n++) { // the button and not the name of a row
                int[] p = StudioTest.look.at.get(n);
                at = StudioTest.look.words.get(n).equals(kinds[i]) && p[0] > StudioTest.w - 90 && at == null ? p : at;
            }
            need(at != null, "no " + kinds[i]);
            StudioTest.ui.click(at[0] + 2, at[1] + 2, false);
            StudioTest.ui.release(at[0] + 2, at[1] + 2);
            frame(0, 0);
        }
        need(now().kind == Sky.Kind.PHOTO && now().image(Sky.Slot.DAY) != null, "all the kinds and back, and the photo is still there");
        StudioTest.chosen = save(plain(900, 900, 0xFFFFCC33), "sol.png");
        press("Solens billede");
        fetched();
        check(now().image(Sky.Slot.SUN) != null && now().film(Sky.Slot.SUN).frames[0].w == 512 && now().get(Sky.N.SUN) == 100, "a sun of its own, and it is shown again");
        press("Skjul regn");
        press("Serverens");
        press("Morgen");
        press("Tågens farve");
        press("Tilbage");
        need(now().get(Sky.N.DRY) == 1 && now().get(Sky.N.TIME) == 2, "the rain and the time");
        need(find("Dag") != null, "that is the time that is shown");
        StudioTest.onClipboard = new java.awt.image.BufferedImage(200, 100, 2);
        String was = now().image(Sky.Slot.DAY);
        StudioTest.ui.key((char) 22, 47, true, false, "");
        fetched();
        need(!was.equals(now().image(Sky.Slot.DAY)), "Ctrl+V puts it on the sky");
        Pictures.settle();
        need(new File(ThemeStore.folder(), "images/" + now().image(Sky.Slot.SUN) + ".png").isFile(), "the pictures are in the folder of the theme");
        String id = ThemeStore.current();
        Sky before = now();
        ThemeStore.init(ThemeStore.home().getParentFile());
        ThemeStore.use(id);
        need(now().equals(before) && Sky.live.equals(before), "there after a restart");
        for (String s : now().images()) {
            Pictures.get(s);
        }
        Pictures.settle();
        need(now().film(Sky.Slot.SUN) != null, "and so are the pictures");
        StudioTest.ui.opened();
        frame(0, 0);
        press("Nulstil himlen");
        check(now().isPlain() && Sky.live.isPlain(), "and all of it back to the game's own");
        StudioTest.h = 360;
    }

    /** Something with hills and a bright side, so it can be seen whether it is turned. */
    static Img photo(int w, int h) {
        int[] a = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float up = 1f - y / (float) h, hill = 0.12f + 0.05f * (float) Math.sin(x * 9.0 / w) + 0.02f * (float) Math.sin(x * 31.0 / w);
                float dx = (x / (float) w - 0.7f) * w / h, dy = up - 0.35f, sun = Math.max(0f, 1f - (float) Math.sqrt(dx * dx + dy * dy) * 1.6f);
                a[y * w + x] = up < hill ? 0xFF2A2440 : Style.mix(Style.mix(0xFFF0A070, 0xFF30407A, up), 0xFFFFF0C0, sun * sun);
            }
        }
        return new Img(w, h, a, true);
    }

    private static void drawn() throws Exception {
        String day = add(photo(1200, 800)), night = add(photo(600, 400).blurred(3));
        Sky colours = Sky.PLAIN.with(Sky.Kind.COLOURS).with(Sky.Colour.TOP, 0x3B2A6B).with(Sky.Colour.EDGE, 0xF2A27C).with(Sky.N.FOG, 40);
        Sky[] all = {Sky.PLAIN, colours, Sky.PLAIN.with(Sky.Slot.DAY, day).with(Sky.Kind.PHOTO).with(Sky.N.SUN, 0),
                Sky.PLAIN.with(Sky.Slot.DAY, day).with(Sky.Slot.NIGHT, night).with(Sky.Kind.AROUND), Sky.PLAIN.with(Sky.Kind.SIDES).with(Sky.Slot.NORTH, day)};
        java.util.Set<String> cut = new java.util.TreeSet<String>();
        for (String lang : new String[] {"da", "en"}) {
            MassiveOsFreakyAddons.config.language = lang;
            for (int[] size : new int[][] {{427, 240}, {640, 360}}) {
                StudioTest.w = size[0];
                StudioTest.h = size[1];
                fresh();
                StudioTest.ui.go(Surface.SKY);
                for (int i = 0; i < all.length; i++) {
                    StudioTest.ui.theme().sky = all[i];
                    StudioTest.ui.save();
                    for (int t = 0; t < 3; t++) {
                        picture("himmel-" + lang + "-" + size[0] + "-" + i + t, 0, 0);
                        StudioTest.ui.sky.nextTime();
                        for (String s : StudioTest.look.words) {
                            need(lang.equals("da") || !s.matches("(?s).*[\u00e6\u00f8\u00e5\u00c6\u00d8\u00c5].*"), "not in English: " + s);
                            if (s.endsWith("...")) {
                                cut.add(s);
                            }
                        }
                    }
                }
            }
        }
        MassiveOsFreakyAddons.config.language = "da";
        need(cut.isEmpty(), "too long: " + cut);
        long at = System.nanoTime();
        SkyView v = new SkyView();
        for (int i = 0; i < 20; i++) {
            v.get(all[2], 180, 160, i, 10, 3000);
        }
        long ms = (System.nanoTime() - at) / 20000000;
        check(ms < 25, "every kind at every time in both languages, and " + ms + " ms for one while it is turned");
        StudioTest.w = 640;
        StudioTest.h = 360;
    }
}
