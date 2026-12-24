package com.otto.cellescanner;

import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static com.otto.cellescanner.StudioTest.check;
import static com.otto.cellescanner.StudioTest.find;
import static com.otto.cellescanner.StudioTest.frame;
import static com.otto.cellescanner.StudioTest.fresh;
import static com.otto.cellescanner.StudioTest.need;
import static com.otto.cellescanner.StudioTest.picture;
import static com.otto.cellescanner.StudioTest.press;
import static com.otto.cellescanner.StudioTest.ui;

/** Letters, sounds, movement and what falls: the file, files that are broken on purpose, sharing, and the four pages. Run by StudioTest. */
final class FeelTest {

    private static final Letters.Spare SIX = c -> 6;

    private FeelTest() {
    }

    static void all() throws Exception {
        ThemeStore.init(Files.createTempDirectory("feel").toFile());
        file();
        moving();
        letters();
        broken();
        sounds();
        shared();
        falling();
        pages();
        drawn();
    }

    static byte[] resource(String at) throws IOException {
        InputStream in = FeelTest.class.getResourceAsStream(at);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n = in.read(b); n >= 0; n = in.read(b)) {
            o.write(b, 0, n);
        }
        in.close();
        return o.toByteArray();
    }

    private static byte[] ttf(Feel.Font f) throws IOException {
        return resource("/assets/cellescanner/fonts/" + f.id + ".ttf");
    }

    private static final Feel.Font[] OURS = {Feel.Font.INTER, Feel.Font.RUBIK, Feel.Font.ARCADE};

    static Feel any(Random r) {
        Feel f = Feel.PLAIN;
        String hash = String.format("%016x", r.nextLong());
        f = r.nextBoolean() ? f.with(OURS[r.nextInt(3)]) : r.nextBoolean() ? f.letters(hash) : f;
        for (Feel.Use u : Feel.Use.values()) {
            String from = r.nextInt(3) == 0 ? null : r.nextInt(3) == 0 ? hash : Feel.SOUNDS[r.nextInt(Feel.SOUNDS.length)];
            f = r.nextBoolean() ? f : f.with(u, new Feel.Sound(from, r.nextInt(600) - 50, r.nextInt(400) - 50));
        }
        for (Feel.N n : Feel.N.values()) {
            f = r.nextBoolean() ? f : f.with(n, r.nextInt(900) - 400);
        }
        f = f.with(Feel.Style.values()[r.nextInt(3)]).with(Feel.Open.values()[r.nextInt(5)]).with(Feel.Falls.values()[r.nextInt(7)]);
        f = r.nextInt(4) == 0 ? f.picture(hash) : f;
        return r.nextBoolean() ? f : f.colour(r.nextInt(0xFFFFFF));
    }

    private static void file() {
        Random r = new Random(9);
        for (int i = 0; i < 3000; i++) {
            Feel f = any(r), back = Feel.fromJson(new JsonParser().parse(f.toJson().toString()));
            need(f.equals(back) && f.hashCode() == back.hashCode(), "the same from its file: " + f.toJson());
            for (Feel.N n : Feel.N.values()) {
                need(f.get(n) >= n.least && f.get(n) <= n.most, n + " is within what it can be");
            }
        }
        check(Feel.PLAIN.toJson().entrySet().isEmpty() && Feel.fromJson(null) == Feel.PLAIN, "the same from its file, and nothing for the standard one");
        Feel odd = Feel.fromJson(new JsonParser().parse("{\"font\":\"own\",\"font-file\":\"../../x\",\"falls\":\"own\",\"picture\":7,\"speed\":99999,\"wind\":\"nej\",\"colour\":\"red\","
                + "\"sounds\":{\"alarm\":{\"from\":\"../evil\",\"volume\":-5},\"click\":[],\"kill\":{\"from\":\"mob.ghast.scream\"}},\"style\":{},\"open\":null}"));
        need(odd.font == Feel.Font.GAME && odd.file == null && !odd.ownFalls() && odd.get(Feel.N.SPEED) == 300 && odd.get(Feel.N.WIND) == 0 && odd.colour == -1, "nonsense");
        check(odd.sound(Feel.Use.ALARM).from == null && odd.sound(Feel.Use.ALARM).volume == Feel.Sound.LEAST && odd.sounds() == 1, "nonsense is left out, and an alarm cannot be made silent");
    }

    private static void moving() {
        Random r = new Random(3);
        Motion m = new Motion();
        float at = 0;
        long now = 5000, start = now;
        m.frame(now, true);
        m.to("x", 0, 110);
        for (int i = 0; i < 2000; i++) {
            long was = now;
            now += r.nextInt(130);
            m.frame(now, true);
            float target = i / 25 % 2 * 40;
            if (now != was) {
                at += (target - at) * (1f - (float) Math.exp(-Math.min(100, now - was) * 3f / 110f));
                at = Math.abs(target - at) < 0.02f ? target : at;
            }
            need(m.to("x", target, 110f) == at, "without a theme it moves as it always has");
            need(m.since(start, 160f) == EaseUtils.easeOutCubic(Math.max(0f, Math.min(1f, (now - start) / 160f))) && m.swing(start, 160f) == m.since(start, 160f), "and comes up as it always has");
            start = i % 40 == 0 ? now : start;
        }
        check(true, "without a theme every movement is just as it was");
        for (int step : new int[] {1, 7, 16, 33, 100, 900}) {
            for (int speed : new int[] {25, 100, 300}) {
                for (Feel.Style s : Feel.Style.values()) {
                    Feel.live = Feel.PLAIN.with(s).with(Feel.N.SPEED, speed);
                    Motion a = new Motion();
                    float most = 0;
                    a.frame(1000, true);
                    a.to("k", 0f, 110f);
                    for (long t = 1000 + step; t < 1000 + 40L * Math.max(step, 60); t += step) {
                        a.frame(t, true);
                        float v = a.to("k", 100f, 110f), w = a.swing(1000, 160f);
                        need(v > -40 && v < 160 && w > -0.5f && w < 1.5f, s + " flies off: " + v + " " + w);
                        need(s != Feel.Style.NONE || v == 100f && w == 1f, "straight there");
                        most = Math.max(most, v);
                    }
                    need(Math.abs(a.to("k", 100f, 110f) - 100f) < 0.5f && Math.abs(a.swing(1000, 160f) - 1f) < 0.01f, s + " never arrives, " + step + " " + speed);
                    need(s != Feel.Style.SPRINGY || step > 16 || most > 101f, "springy goes a little past");
                }
            }
        }
        Feel.live = Feel.PLAIN;
        check(true, "soft, springy and straight there, at every speed, also when the game is slow");
    }

    private static void letters() throws Exception {
        Set<Integer> looks = new TreeSet<Integer>();
        for (Feel.Font f : OURS) {
            Ttf t = new Ttf(ttf(f));
            need(FeelPage.danish(t), f + " has all of Danish");
            Letters l = Letters.of(Feel.PLAIN.with(f));
            for (float scale : new float[] {1, 1.5f, 2, 3, 4, 8}) {
                Ttf.Pixels h = l.draw('H', scale);
                need(h.top == l.pixels(scale), f + ": a capital letter is a whole number of pixels: " + h.top + " " + l.pixels(scale));
                for (char c : (Ttf.DANISH + "aAoOeE0").toCharArray()) {
                    Ttf.Pixels p = l.draw(c, scale);
                    int ink = 0;
                    for (byte b : p.much) {
                        ink += b & 255;
                    }
                    need(ink > 255 && p.w <= 20 * scale + 4 && p.h <= 20 * scale + 4, f + ": " + c + " can be seen");
                }
                // The ring goes on top, the line goes through, and two letters are wider than one.
                if (scale >= 2) {
                    need(l.draw('\u00c5', scale).top >= l.draw('A', scale).top && !Arrays.equals(l.draw('\u00c5', scale).much, l.draw('A', scale).much) && l.draw('\u00e5', scale).top > l.draw('a', scale).top, f + ": the ring on \u00e5");
                    need(!Arrays.equals(l.draw('\u00d8', scale).much, l.draw('O', scale).much) && !Arrays.equals(l.draw('\u00f8', scale).much, l.draw('o', scale).much), f + ": the line in \u00f8");
                    need(l.wide('\u00c6', SIX) >= l.wide('E', SIX), f + ": \u00e6 is wide");
                }
            }
            looks.add(Arrays.hashCode(l.draw('\u00e6', 4).much));
            need(l.width("", SIX) == 0 && l.width("\u00a7a\u00a7lab\u00a7r", SIX) == l.width("ab", SIX) + 2 || l.width("\u00a7lab", SIX) > l.width("ab", SIX), "codes take up no room");
            need(l.width("Hej\u00a7", SIX) == l.width("Hej", SIX), "a code that was cut off");
            int wide = l.width("abcdefghijklmnopqrstuvwxyz", SIX);
            need(wide <= 146, f + " takes up no more room than the game's own: " + wide);
        }
        check(looks.size() == 3, "\u00e6, \u00f8, \u00e5, \u00c6, \u00d8 and \u00c5 are right in all three, and each has its own");
    }

    private static void broken() throws Exception {
        Random r = new Random(4);
        int read = 0, not = 0;
        long at = System.currentTimeMillis();
        for (Feel.Font f : OURS) {
            byte[] whole = ttf(f);
            for (int i = 0; i < 250; i++) {
                byte[] b = i % 5 == 0 ? Arrays.copyOf(whole, r.nextInt(whole.length)) : whole.clone();
                for (int n = r.nextInt(30) + 1; n > 0 && b.length > 0; n--) {
                    b[i % 2 == 0 ? r.nextInt(Math.min(400, b.length)) : r.nextInt(b.length)] = (byte) r.nextInt(256);
                }
                try {
                    Ttf t = new Ttf(b);
                    for (char c = 32; c < 400; c += 1 + r.nextInt(5)) {
                        t.advance(c);
                        t.draw(c, 20, 20);
                    }
                    read++;
                } catch (ThemeFile.Bad e) {
                    not++;
                }
            }
        }
        need(read > 20 && not > 20, "some of each: " + read + " " + not);
        need(System.currentTimeMillis() - at < 60000, "it takes too long");
        for (byte[] b : new byte[][] {new byte[0], "OTTO".getBytes(), "nej".getBytes(), new byte[5000]}) {
            try {
                new Ttf(b);
                need(false, "read as letters");
            } catch (ThemeFile.Bad e) {
                need(e.getMessage().equals(Ttf.OTHER) || e.getMessage().equals(Ttf.BROKEN), e.getMessage());
            }
        }
        check(true, "750 broken fonts: " + not + " turned down, and nothing worse from the rest");
    }

    private static void refused(String why, byte[] b) throws Exception {
        try {
            Ogg.read(b);
            need(false, "it was read, and not: " + why);
        } catch (ThemeFile.Bad e) {
            need(e.getMessage().equals(why), e.getMessage() + ", and not: " + why);
        }
    }

    private static void sounds() throws Exception {
        byte[] small = resource("/lyd/kort.ogg"), two = resource("/lyd/stereo.ogg");
        Ogg o = Ogg.read(small);
        need(o.ms > 350 && o.ms < 480 && Ogg.read(two).ms > 350, "how long it is: " + o.ms);
        need(new String(small, "ISO-8859-1").contains("Lav") && !new String(o.bytes, "ISO-8859-1").contains("Lav"), "nothing about what made it");
        check(Arrays.equals(Ogg.read(o.bytes).bytes, o.bytes), "a sound is read, and comes out the same the next time");
        refused(Ogg.LONG, resource("/lyd/lang.ogg"));
        refused(Ogg.OTHER, "RIFF....WAVEfmt nothing at all in here".getBytes());
        refused(Ogg.OTHER, new byte[0]);
        ByteArrayOutputStream twice = new ByteArrayOutputStream();
        twice.write(small);
        twice.write(two);
        refused(Ogg.BROKEN, twice.toByteArray());
        Random r = new Random(8);
        for (int i = 0; i < 1500; i++) {
            byte[] b = r.nextInt(4) == 0 ? Arrays.copyOf(small, r.nextInt(small.length)) : small.clone();
            for (int n = r.nextInt(4); n > 0 && b.length > 0; n--) {
                b[r.nextInt(b.length)] ^= 1 << r.nextInt(8);
            }
            try {
                Ogg.read(b);
            } catch (ThemeFile.Bad fine) {
                // turned down in words, and not with a crash
            }
        }
        // The same with sums that are right, so it is the sound itself that is wrong.
        int read = 0, not = 0;
        for (int i = 0; i < 1500; i++) {
            byte[] b = o.bytes.clone();
            for (int n = r.nextInt(6) + 1; n > 0; n--) {
                b[r.nextInt(b.length)] = (byte) r.nextInt(256);
            }
            try {
                Ogg.read(summed(b));
                read++;
            } catch (ThemeFile.Bad e) {
                not++;
            }
        }
        check(read > 20 && not > 20, "3,000 broken sounds: " + not + " turned down, and nothing worse from the rest");
    }

    /** With the sums put right on every page there still is. */
    private static byte[] summed(byte[] b) {
        for (int at = 0; at + 27 < b.length && b[at] == 'O' && b[at + 1] == 'g'; ) {
            int n = 27 + (b[at + 26] & 255);
            for (int i = 0; i < (b[at + 26] & 255) && at + 27 + i < b.length; i++) {
                n += b[at + 27 + i] & 255;
            }
            if (at + n > b.length) {
                break;
            }
            int sum = 0;
            for (int i = 0; i < n; i++) {
                sum ^= (i >= 22 && i < 26 ? 0 : b[at + i] & 255) << 24;
                for (int k = 0; k < 8; k++) {
                    sum = sum < 0 ? sum << 1 ^ 0x04c11db7 : sum << 1;
                }
            }
            for (int i = 0; i < 4; i++) {
                b[at + 22 + i] = (byte) (sum >>> 8 * i);
            }
            at += n;
        }
        return b;
    }

    private static Feel some() throws Exception {
        String sound = Extras.add(Extras.Kind.SOUND, resource("/lyd/kort.ogg")), font = Extras.add(Extras.Kind.FONT, ttf(Feel.Font.RUBIK));
        int[] a = new int[256];
        Arrays.fill(a, 30, 220, 0xFFCC8833);
        return Feel.PLAIN.letters(font).with(Feel.N.FONT_SIZE, 110).with(Feel.Use.ALARM, new Feel.Sound(sound, 150, 80))
                .with(Feel.Use.CLICK, new Feel.Sound("random.pop", 100, 100)).with(Feel.Style.SPRINGY).with(Feel.Open.GROW)
                .picture(Pictures.add(new Film(new Img[] {new Img(16, 16, a, false)}, 1000)));
    }

    private static int many(File in, String folder) {
        String[] all = new File(in, folder).list();
        return all == null ? 0 : all.length;
    }

    private static void shared() throws Exception {
        File one = Files.createTempDirectory("en").toFile(), other = Files.createTempDirectory("anden").toFile(), f = new File(one, "x.freaky");
        ThemeStore.init(one);
        Theme t = new Theme("Lyd");
        t.feel = some();
        ThemeStore.make("Lyd", t);
        Pictures.settle();
        File dir = ThemeStore.folder();
        need(many(dir, "sounds") == 1 && many(dir, "fonts") == 1, "it has its own in its own folder");
        ThemeFile.write(t, EnumSet.allOf(ThemeFile.Piece.class), f);
        ThemeStore.init(other);
        ThemeOpen.got(ThemeFile.read(f, ThemeStore.inbox()));
        need(ThemeOpen.about().contains("egen skrift") && ThemeOpen.about().contains("2 lyde") && ThemeOpen.about().contains("egen bev\u00e6gelse"), "it says so: " + ThemeOpen.about());
        ThemeOpen.take();
        Pictures.settle();
        ThemeStore.init(other);
        need(ThemeStore.now().sameLook(t), "the same after a restart");
        String sound = t.feel.sound(Feel.Use.ALARM).from;
        check(Arrays.equals(Files.readAllBytes(Extras.file(Extras.Kind.SOUND, dir, sound).toPath()),
                Files.readAllBytes(Extras.file(Extras.Kind.SOUND, ThemeStore.folder(), sound).toPath())), "letters and sounds go with a theme to another computer");
        for (ThemeFile.Piece p : ThemeFile.Piece.values()) {
            File some = new File(one, p + ".freaky");
            ThemeFile.write(t, EnumSet.of(p), some);
            ThemeOpen.got(ThemeFile.read(some, ThemeStore.inbox()));
            ThemeOpen.flipOver();
            Feel got = ThemeOpen.look().feel;
            need(got.ownFont() == (p == ThemeFile.Piece.FONT) && got.ownSounds() == (p == ThemeFile.Piece.SOUNDS)
                    && got.ownMoves() == (p == ThemeFile.Piece.MOVES) && got.ownFalls() == (p == ThemeFile.Piece.MOVES), p + " by itself");
            need(many(ThemeStore.inbox(), "fonts") == (p == ThemeFile.Piece.FONT ? 1 : 0)
                    && many(ThemeStore.inbox(), "sounds") == (p == ThemeFile.Piece.SOUNDS ? 1 : 0), p + ": only the files it needs");
            ThemeOpen.drop();
        }
        check(true, "each of the three by itself, with no other files in it");
        // One that is not what it is called, one that is missing, and one that is not used.
        String hash = t.feel.file;
        for (String how : new String[] {"other", "gone", "spare", "nonsense"}) {
            File bad = new File(one, how + ".freaky");
            ZipInputStream in = new ZipInputStream(Files.newInputStream(f.toPath()));
            ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(bad.toPath()));
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] some = new byte[8192];
                for (int n = in.read(some); n >= 0; n = in.read(some)) {
                    b.write(some, 0, n);
                }
                boolean font = e.getName().contains(hash);
                if (font && how.equals("gone")) {
                    continue;
                }
                out.putNextEntry(new ZipEntry(e.getName()));
                out.write(font && how.equals("other") ? ttf(Feel.Font.ARCADE) : font && how.equals("nonsense") ? new byte[900] : b.toByteArray());
                out.closeEntry();
            }
            if (how.equals("spare")) {
                byte[] extra = ttf(Feel.Font.ARCADE);
                out.putNextEntry(new ZipEntry("fonts/" + Extras.name(extra) + ".ttf"));
                out.write(extra);
                out.closeEntry();
            }
            out.close();
            in.close();
            String said = null;
            try {
                ThemeFile.read(bad, ThemeStore.inbox());
            } catch (ThemeFile.Bad e) {
                said = e.getMessage();
            }
            need((said == null) == how.equals("spare"), how + ": " + said);
            need(said != null || many(ThemeStore.inbox(), "fonts") == 1, "what is not used is not kept");
            ThemeFile.clear(ThemeStore.inbox());
        }
        check(true, "files that are not what they say are turned down");
        t.feel = t.feel.letters(null).with(Feel.Use.ALARM, (Feel.Sound) null);
        ThemeStore.init(one);
        ThemeStore.put(t, true);
        Pictures.settle();
        ThemeStore.init(one);
        Pictures.settle();
        need(many(ThemeStore.folder(), "sounds") == 0 && many(ThemeStore.folder(), "fonts") == 0, "they are tidied up");
        check(true, "what is no longer used is gone the next time");
    }

    private static int ink(Feel f, long time, int w, int h) throws Exception {
        HubPreview.Picture p = new HubPreview.Picture(w, h);
        Falling.draw(p, f, 0, 0, w, h, time, 1f);
        int n = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                n += (p.img.getRGB(x, y) & 0xFFFFFF) != 0 ? 1 : 0;
            }
        }
        return n;
    }

    private static void falling() throws Exception {
        need(ink(Feel.PLAIN, 5000, 320, 180) == 0, "nothing falls without a theme");
        for (Feel.Falls k : Feel.Falls.values()) {
            Feel f = k == Feel.Falls.OWN ? some() : Feel.PLAIN.with(k);
            need(k == Feel.Falls.NOTHING || ink(f, 5000, 320, 180) > 60 && ink(f, 1700000000000L, 320, 180) > 60, k + " is seen");
            for (Feel.N n : Feel.N.values()) {
                for (int v : new int[] {n.least, n.most}) {
                    need(Falling.count(f.with(n, v), 4000, 2000) <= 260, "never more than there is time for");
                }
            }
        }
        check(true, "snow, petals, embers, stars, bubbles, rain and a picture fall, and nothing without a theme");
    }

    private static Feel now() {
        return ui.theme().feel;
    }

    private static void fetched() throws Exception {
        for (int i = 0; i < 400 && ui.fetching(); i++) {
            Thread.sleep(10);
            frame(0, 0);
        }
        frame(0, 0);
    }

    private static File save(byte[] b, String name) throws IOException {
        File f = new File(Files.createTempDirectory("filer").toFile(), name);
        Files.write(f.toPath(), b);
        return f;
    }

    private static void pages() throws Exception {
        MassiveOsFreakyAddons.config.language = "da";
        StudioTest.w = 640;
        StudioTest.h = 900;
        fresh();
        press("Skrift");
        press("Inter");
        need(now().font == Feel.Font.INTER && !ThemeStore.current().equals(ThemeStore.STANDARD), "a font");
        press("+");
        need(now().get(Feel.N.FONT_SIZE) == 101, "a little larger");
        StudioTest.chosen = save(ttf(Feel.Font.RUBIK), "min.ttf");
        press("V\u00e6lg en .ttf-fil");
        fetched();
        need(now().font == Feel.Font.OWN && now().file != null, "one's own");
        press("Nulstil skriften");
        need(now().isPlain(), "and back");
        ui.undo();
        need(now().font == Feel.Font.OWN, "and back again");
        StudioTest.chosen = save(new byte[3000], "slem.ttf");
        press("V\u00e6lg en .ttf-fil");
        fetched();
        need(find(Ttf.OTHER) != null && now().font == Feel.Font.OWN, "a bad one is turned down in words");
        press("Nulstil skriften");
        check(true, "a font is chosen, made larger, and put back");

        press("Lyde");
        press("Alarm");
        int heard = StudioTest.heard.size();
        press("Klaver");
        need(now().sound(Feel.Use.ALARM).from.equals("note.harp") && StudioTest.heard.size() == heard + 1, "chosen and heard");
        press("+");
        need(now().sound(Feel.Use.ALARM).volume == 101 || now().sound(Feel.Use.ALARM).pitch == 101, "louder, or higher");
        StudioTest.chosen = save(resource("/lyd/kort.ogg"), "min.ogg");
        press("V\u00e6lg en .ogg-fil");
        fetched();
        need(now().sound(Feel.Use.ALARM).own(), "one's own");
        StudioTest.chosen = save(resource("/lyd/lang.ogg"), "lang.ogg");
        press("V\u00e6lg en .ogg-fil");
        fetched();
        need(find(Ogg.LONG) != null, "one that is too long");
        press("Som f\u00f8r");
        need(now().sound(Feel.Use.ALARM) == null, "as before");
        press("Boble");
        press("Plop");
        need(now().sound(Feel.Use.BUBBLE) != null, "a bubble can have one");
        check(true, "sounds are chosen, heard, and put back");

        press("Bev\u00e6gelse");
        press("Vokser");
        press("Bl\u00f8d");
        need(now().open == Feel.Open.GROW && now().style == Feel.Style.SPRINGY, "springy, and it grows");
        press("Nulstil bev\u00e6gelse");
        need(!now().ownMoves(), "and back");
        press("Det der falder");
        press("Sne");
        need(now().falls == Feel.Falls.SNOW, "snow");
        press("Ogs\u00e5 i spillet");
        need(now().get(Feel.N.ALWAYS) == 1, "in the game too");
        press("Nulstil det, der falder");
        need(!now().ownFalls() && now().get(Feel.N.ALWAYS) == 0, "and back");
        check(true, "movement and what falls are chosen and put back");
    }

    /** Everything on the four pages, in both languages and three sizes, and nothing cut off. */
    private static void drawn() throws Exception {
        Set<String> cut = new TreeSet<String>();
        Feel full = some();
        for (String lang : new String[] {"da", "en"}) {
            MassiveOsFreakyAddons.config.language = lang;
            for (int[] size : new int[][] {{427, 240}, {640, 360}, {640, 900}}) {
                StudioTest.w = size[0];
                StudioTest.h = size[1];
                fresh();
                String start = "feel-" + lang + "-" + size[0] + "x" + size[1] + "-";
                for (Feel.Font f : Feel.Font.values()) {
                    ui.theme().feel = f == Feel.Font.OWN ? full : Feel.PLAIN.with(f);
                    ui.save();
                    ui.go(Surface.FONT);
                    words(start + "skrift-" + f.id, cut);
                }
                for (Feel.Use u : Feel.Use.values()) {
                    ui.go(Surface.SOUNDS);
                    ui.feel.use = u;
                    words(start + "lyd-" + u.id, cut);
                }
                for (Feel.Open o : Feel.Open.values()) {
                    ui.theme().feel = full.with(o);
                    ui.save();
                    ui.go(Surface.MOVES);
                    words(start + "bev-" + o.id, cut);
                }
                for (Feel.Falls f : Feel.Falls.values()) {
                    ui.theme().feel = f == Feel.Falls.OWN ? full : Feel.PLAIN.with(f);
                    ui.save();
                    ui.go(Surface.FALLS);
                    words(start + "falder-" + f.id, cut);
                }
                ui.theme().feel = full;
                ui.save();
                ui.share();
                words(start + "del", cut);
            }
        }
        MassiveOsFreakyAddons.config.language = "da";
        Set<Integer> looks = new TreeSet<Integer>();
        for (Feel.Font f : Feel.Font.values()) {
            looks.add(middle("feel-da-640x360-skrift-" + f.id));
        }
        need(looks.size() >= Feel.Font.values().length - 1, "each font is shown with its own letters: " + looks.size()); // one's own may be one of the three
        ui.theme().feel = Feel.PLAIN;
        ui.save();
        ui.go(Surface.MOVES);
        looks.clear();
        for (int i = 0; i < 4; i++) {
            picture("feel-bev-" + i, 0, 0);
            looks.add(middle("feel-bev-" + i));
        }
        need(looks.size() > 1, "the window is seen to open");
        check(true, "each font and the movement are shown in the middle");
        check(cut.isEmpty(), "every word on the four pages can be read" + (cut.isEmpty() ? "" : ", but not " + cut));
    }

    /** What is in the middle of a picture, as one number. */
    private static int middle(String name) throws IOException {
        java.awt.image.BufferedImage m = javax.imageio.ImageIO.read(new File(StudioTest.out, name + ".png"));
        int w = m.getWidth(), h = m.getHeight();
        return Arrays.hashCode(m.getRGB(w * 3 / 10, h / 4, w * 4 / 10, h / 2, null, 0, w * 4 / 10));
    }

    private static void words(String name, Set<String> cut) throws Exception {
        picture(name, 0, 0);
        for (String s : StudioTest.look.words) {
            need(!Lang.english() || Arrays.asList(FeelPage.SAMPLE).contains(s) || !s.matches("(?s).*[\u00e6\u00f8\u00e5\u00c6\u00d8\u00c5].*"), "not in English: " + s);
            if (s.endsWith("...")) {
                cut.add(name + ": " + s);
            }
            need(!s.contains(":") || !s.matches("(font|sound|tone|open|falls|style|surface):.*"), "it has no name: " + s);
        }
    }
}
