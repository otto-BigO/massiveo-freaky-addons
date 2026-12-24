package com.otto.cellescanner;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.zip.CRC32;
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
import static com.otto.cellescanner.StudioTest.type;

/** A theme as a file: from one computer to another, only some of it, and files made to do harm. Run by StudioTest. */
final class ShareTest {

    private static final int GREEN = 0xFF00FF00, PALE = 0xFFFFEEDD;
    private static File root, mine, friend, file;

    private ShareTest() {
    }

    static void all() throws Exception {
        root = Files.createTempDirectory("deling").toFile();
        mine = new File(root, "mac/config");
        friend = new File(root, "pc/config");
        mine.mkdirs();
        friend.mkdirs();
        thereAndBack();
        some();
        nasty();
        names();
        studio();
        menu();
        ThemeStore.init(Files.createTempDirectory("massiveo").toFile());
    }

    private static Img colours(int w, int h, int seed) {
        int[] a = new int[w * h];
        Random r = new Random(seed);
        for (int i = 0; i < a.length; i++) {
            a[i] = r.nextInt(9) == 0 ? r.nextInt() : 0xFF000000 | (i % w * 255 / w) << 16 | (i / w * 255 / h) << 8 | seed * 40 & 255;
        }
        return new Img(w, h, a, true);
    }

    /** Some of everything there can be in one. */
    private static Theme full(String name) {
        Theme t = new Theme(name);
        t.author = "Otto";
        t.set(ThemeKey.ACCENT, 0xE0B050);
        t.set(ThemeKey.WINDOW, 0x1C2438);
        t.set(ThemeKey.OPACITY, 70);
        Place p = t.layout.get(Part.BUBBLE_TITLE);
        p.x = 30;
        p.text = "{titel} \u00e6\u00f8\u00e5";
        t.layout.put(Part.BUBBLE_TITLE, p);
        p = t.layout.get(Part.BUBBLES);
        p.y = 90;
        t.layout.put(Part.BUBBLES, p);
        p = t.layout.get(Part.LIST_ICON);
        p.shown = true;
        t.layout.put(Part.LIST_ICON, p);
        t.layout.put(Size.WINDOW_W, 420);
        Place at = new Place(Place.Side.LEFT, 5, Place.Edge.TOP, 5, 20, 20);
        t.layout.add(new Layout.Own(Surface.BUBBLE, Part.Kind.BOX, at));
        t.layout.add(new Layout.Own(Surface.PAGE, Part.Kind.ICON, at, null, "egen-1"));
        t.layout.add(new Layout.Own(Surface.PAGE, Part.Kind.PICTURE, at, new Cover(Pictures.add(new Film(new Img[] {colours(40, 30, 1), colours(40, 30, 2), colours(40, 30, 3)}, 80))), null));
        t.layout.put(Part.WINDOW_CARD, new Cover(Pictures.add(new Film(new Img[] {colours(320, 200, 4)}, 1000))).with(Cover.BLUR, 3).with(Cover.DIM, 40));
        Icon i = Icon.of(16, colours(16, 16, 5).argb).more(0).with(Icon.State.HOVER, 1, colours(16, 16, 6).argb).accent(0x112233).speed(90);
        t.icon("auto-mine", i);
        t.set(ThemeKey.ROUTE, 0x334455);
        t.marks = Marks.PLAIN.with(Mark.ROUTE_WALK, Marks.N.TYPE, Marks.DOTS).with(Marks.id(Marks.Of.KIND, "creeper"), 0x00FF00).with(Marks.id(Marks.Of.PLAYER, "Mads"), 0xFF0000);
        t.sky = Sky.PLAIN.with(Sky.Kind.PHOTO).with(Sky.Slot.DAY, Pictures.add(new Film(new Img[] {colours(300, 150, 8)}, 1000))).with(Sky.N.STARS, 0)
                .with(Sky.Colour.FOG, 1234);
        t.game = Game.PLAIN.image("blocks/stone", t.sky.images().iterator().next()).tint(Game.Slot.HEART.key, 0x40C0FF).with(Game.N.SWING, 60);
        t.icon("egen-1", Icon.of(32, colours(32, 32, 7).argb));
        t.feel = Feel.PLAIN.with(Feel.Font.RUBIK).with(Feel.Use.ALARM, new Feel.Sound("note.harp", 120, 100)).with(Feel.Style.SPRINGY).with(Feel.Falls.SNOW);
        return t;
    }

    private static List<String> tree(File f, String at) {
        List<String> l = new ArrayList<String>();
        for (File k : new TreeSet<File>(Arrays.asList(f.listFiles() == null ? new File[0] : f.listFiles()))) {
            l.add(at + k.getName() + (k.isFile() ? " " + k.length() + " " + k.lastModified() : ""));
            l.addAll(tree(k, at + k.getName() + "/"));
        }
        return l;
    }

    private static void thereAndBack() throws Exception {
        ThemeStore.init(mine);
        ThemeStore.make("Nat", full("Nat"));
        ThemeStore.author("Otto");
        Pictures.settle();
        Theme was = ThemeStore.now();
        String image = was.layout.cover(Part.WINDOW_CARD).image;
        // What a phone or a program may have written in a picture.
        File png = new File(ThemeStore.folder(), "images/" + image + ".png");
        Files.write(png.toPath(), with(Files.readAllBytes(png.toPath()), "tEXt", "GPS\0 55.6761 N 12.5683 E".getBytes("UTF-8")));
        file = ThemeStore.outbox();
        ThemeFile.write(was, EnumSet.allOf(ThemeFile.Piece.class), file);
        check(file.getName().equals("nat.freaky") && file.getParentFile().list().length == 1, "shared as nat.freaky, " + ThemeFile.size(file.length()));
        String all = "";
        ZipInputStream z = new ZipInputStream(Files.newInputStream(file.toPath()));
        for (ZipEntry e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
            all += e.getName() + "\n" + new String(rest(z), "ISO-8859-1");
        }
        check(!all.contains("GPS") && !all.contains(System.getProperty("user.name")) && !all.contains(root.getName()), "nothing about where a photo was taken, or who has the computer");

        check(!all.contains("mads") && was.marks.names.size() == 2, "nor who one plays with");
        was = was.copy("Nat");
        was.marks = was.marks.shared();

        ThemeStore.init(friend);
        need(ThemeStore.ids().size() == 1, "another computer");
        ThemeStore.make("Nat", new Theme("Nat"));
        ThemeStore.set(ThemeKey.ACCENT, GREEN);
        String own = ThemeStore.current();
        ThemeOpen.got(ThemeFile.read(file, ThemeStore.inbox()));
        need(ThemeStore.current().equals(own) && ThemeStore.now().get(ThemeKey.ACCENT) == GREEN, "nothing is changed by looking");
        need(ThemeOpen.look().sameLook(was) && !ThemeOpen.partial() && ThemeOpen.moves(), "it is shown as it is");
        check(ThemeOpen.about().subList(0, 12).equals(Arrays.asList("Nat", "af Otto", "5 farver", "6 ting flyttet", "2 ikoner", "3 billeder", "egen himmel", "egne streger", "2 ting i Minecraft", "egen skrift", "1 lyd", "egen bev\u00e6gelse")), "it says what is in it: " + ThemeOpen.about());
        ThemeOpen.take();
        check(ThemeStore.ids().size() == 3 && ThemeStore.current().equals("nat-2") && ThemeStore.nameOf("nat-2").equals("Nat 2"), "one with the same name is not written over");
        check(!ThemeStore.inbox().exists() && !ThemeOpen.waiting(), "nothing is left lying about");
        Pictures.settle();
        ThemeStore.init(friend); // the game is started again
        need(ThemeStore.now().sameLook(was) && ThemeStore.now().author.equals("Otto"), "the same after a restart");
        for (String s : was.images()) {
            Film a = Pictures.read(new File(mine, "massiveo_themes/nat/images/" + s + ".png"), s), b = Pictures.read(new File(ThemeStore.folder(), "images/" + s + ".png"), s);
            need(a.frames.length == b.frames.length && a.ms == b.ms, "as many frames");
            for (int i = 0; i < a.frames.length; i++) {
                need(Arrays.equals(a.frames[i].argb, b.frames[i].argb), "every pixel");
            }
        }
        ThemeStore.use("nat");
        need(ThemeStore.now().get(ThemeKey.ACCENT) == GREEN && ThemeStore.now().layout.isStandard(), "the one that was there is as it was");
        check(true, "it looks the same on another computer, to the pixel, also after a restart");
        // From there to a third, and it is still the same file.
        ThemeStore.use("nat-2");
        File again = new File(root, "igen.freaky");
        Theme t = ThemeStore.now().copy("Nat");
        t.author = "Otto";
        ThemeFile.write(t, EnumSet.allOf(ThemeFile.Piece.class), again);
        check(Arrays.equals(Files.readAllBytes(file.toPath()), Files.readAllBytes(again.toPath())), "shared again it is the very same file");
    }

    private static void some() throws Exception {
        ThemeStore.init(mine);
        ThemeStore.use("nat");
        Theme all = ThemeStore.now();
        Theme base = new Theme("Mit");
        base.set(ThemeKey.TEXT, PALE);
        base.icon("fast-mine", Icon.of(12, new int[144]));
        base.layout.put(Size.ROW, 22);
        ThemeStore.init(friend);
        for (ThemeFile.Piece p : ThemeFile.Piece.values()) {
            File f = new File(root, p + ".freaky");
            ThemeStore.init(mine);
            ThemeFile.write(all, EnumSet.of(p), f);
            ThemeStore.init(friend);
            ThemeStore.make("Mit", base);
            ThemeOpen.got(ThemeFile.read(f, ThemeStore.inbox()));
            need(ThemeOpen.partial() && ThemeOpen.over(), "it is only some of one");
            Theme t = ThemeOpen.look();
            boolean colours = p == ThemeFile.Piece.COLOURS, places = p == ThemeFile.Piece.PLACES, icons = p == ThemeFile.Piece.ICONS;
            need(t.get(ThemeKey.ACCENT) == (colours ? all : base).get(ThemeKey.ACCENT) && t.get(ThemeKey.TEXT) == (colours ? all : base).get(ThemeKey.TEXT), p + ": colours");
            need(t.layout.get(Size.ROW) == (places ? 18 : 22) && t.layout.get(Part.BUBBLE_TITLE).x == (places ? 30 : 8), p + ": places");
            need(t.icons.containsKey("fast-mine") && t.icons.containsKey("auto-mine") == icons && t.icons.containsKey("egen-1") == (icons || places), p + ": icons " + t.icons.keySet());
            need(t.layout.get(Part.LIST_ICON).shown == icons, p + ": the icons are shown");
            need(t.layout.images().size() == (p == ThemeFile.Piece.PICTURES ? 2 : 0), p + ": pictures");
            need(p == ThemeFile.Piece.SKY ? t.sky.equals(all.sky) && t.images().size() == 1 : t.sky.isPlain(), p + ": sky");
            need(p == ThemeFile.Piece.GAME ? t.game.equals(all.game) && t.images().equals(all.game.images()) : t.game.isPlain(), p + ": the game");
            need(t.feel.ownFont() == (p == ThemeFile.Piece.FONT) && t.feel.ownSounds() == (p == ThemeFile.Piece.SOUNDS) && t.feel.ownMoves() == (p == ThemeFile.Piece.MOVES)
                    && t.feel.ownFalls() == (p == ThemeFile.Piece.MOVES), p + ": how it feels");
            need(p == ThemeFile.Piece.WORLD ? t.marks.equals(all.marks.shared()) && t.get(ThemeKey.ROUTE) == 0xFF334455 : t.marks.isPlain() && !t.has(ThemeKey.ROUTE), p + ": the world");
            ThemeOpen.flipOver();
            need(ThemeOpen.look().get(ThemeKey.TEXT) != PALE && !ThemeOpen.look().icons.containsKey("fast-mine"), p + ": by itself");
            ThemeOpen.flipOver();
            String before = ThemeStore.current();
            int n = ThemeStore.ids().size();
            ThemeOpen.take();
            need(ThemeStore.ids().size() == n + 1 && !ThemeStore.current().equals(before) && ThemeStore.now().sameLook(t), p + ": a theme of its own");
        }
        check(true, "only the colours, places, icons or pictures, on top of what somebody has");
        ThemeOpen.got(ThemeFile.read(file, ThemeStore.inbox()));
        ThemeOpen.flipScreen();
        need(ThemeOpen.look().layout.get(Part.BUBBLES).equals(ThemeStore.now().layout.get(Part.BUBBLES)) && ThemeOpen.look().layout.get(Part.BUBBLE_TITLE).x == 30, "own places on the screen");
        ThemeOpen.drop();
        check(!ThemeStore.inbox().exists() && ThemeOpen.look() == null, "somebody can keep their own places, or say no");
    }

    // ---- files made to do harm ------------------------------------------------------------

    private static byte[] rest(ZipInputStream z) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        for (int n = z.read(b); n >= 0; n = z.read(b)) {
            o.write(b, 0, n);
        }
        return o.toByteArray();
    }

    private static byte[] piece(String kind, byte[] b) throws Exception {
        CRC32 c = new CRC32();
        c.update(kind.getBytes("ISO-8859-1"));
        c.update(b);
        return ByteBuffer.allocate(b.length + 12).putInt(b.length).put(kind.getBytes("ISO-8859-1")).put(b).putInt((int) c.getValue()).array();
    }

    /** With one more piece, right after the first. */
    private static byte[] with(byte[] png, String kind, byte[] b) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(png, 0, 33);
        o.write(piece(kind, b));
        o.write(png, 33, png.length - 33);
        return o.toByteArray();
    }

    /** One that says it is this large, and has next to nothing in it. */
    private static byte[] claims(int w, int h) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(ByteBuffer.allocate(8).putLong(0x89504E470D0A1A0AL).array());
        o.write(piece("IHDR", ByteBuffer.allocate(13).putInt(w).putInt(h).put(new byte[] {8, 6, 0, 0, 0}).array()));
        o.write(piece("IDAT", new byte[] {0x78, (byte) 0x9C, 3, 0, 0, 0, 0, 1}));
        o.write(piece("IEND", new byte[0]));
        return o.toByteArray();
    }

    private static File zip(Object... all) throws Exception {
        File f = new File(root, "slem.freaky");
        ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(f.toPath()));
        for (int i = 0; i < all.length; i += 2) {
            z.putNextEntry(new ZipEntry((String) all[i]));
            if (all[i + 1] instanceof Integer) { // so many megabytes of nothing
                for (int n = 0; n < (Integer) all[i + 1]; n++) {
                    z.write(new byte[1 << 20]);
                }
            } else {
                z.write(all[i + 1] instanceof byte[] ? (byte[]) all[i + 1] : ((String) all[i + 1]).getBytes("UTF-8"));
            }
            z.closeEntry();
        }
        z.close();
        return f;
    }

    /** What it says about it. Null when it was read. */
    private static String said(File f) throws Exception {
        long at = System.currentTimeMillis();
        String s = null;
        try {
            ThemeFile.read(f, ThemeStore.inbox());
        } catch (ThemeFile.Bad e) {
            s = e.getMessage();
            need(!ThemeStore.inbox().exists(), "nothing is left of it");
        }
        need(System.currentTimeMillis() - at < 8000, "it takes too long: " + (System.currentTimeMillis() - at));
        return s;
    }

    private static final String OK = "{\"format\":1,\"name\":\"X\",\"values\":{\"accent\":\"#112233\"}}";

    private static void refused(String why, File f, String what) throws Exception {
        String s = said(f);
        need(why.equals(s), what + ": " + s);
        System.out.println("ok  " + what + ": " + s);
    }

    private static void nasty() throws Exception {
        ThemeStore.init(friend);
        Pictures.settle();
        ThemeFile.clear(ThemeStore.inbox());
        List<String> before = tree(friend.getParentFile(), "");
        int top = root.list().length;

        need(said(zip("theme.json", OK)) == null, "the plain one can be read");
        String[] out = {"../evil.png", "icons/../../evil.png", "/tmp/evil.png", "images/..\\..\\evil.png", "C:\\evil.png", "icons/a/b.png", "mods/evil.jar", "evil.class", "icons/con.png",
                "icons/A.png", "icons/\u00e6.png", "theme.json/", "icons/.png", ".png", "images/.png"};
        for (String name : out) {
            need(said(zip("theme.json", OK, name, "ondt")) == null, name + " is passed over");
            need(tree(ThemeStore.inbox(), "").size() == 2, name + " was unpacked: " + tree(ThemeStore.inbox(), ""));
        }
        check(!new File(root, "evil.png").exists() && !new File("/tmp/evil.png").exists(), out.length + " names that lead somewhere else are passed over");
        refused(ThemeFile.LARGE, zip("theme.json", 200), "a bomb in the theme");
        refused(ThemeFile.LARGE, zip("theme.json", OK, "readme.txt", 200), "a bomb in something else");
        refused(ThemeFile.LARGE, zip("images/0123456789abcdef.png", claims(50000, 50000), "theme.json", OK), "a small picture that says it is 50,000 wide");
        refused(ThemeFile.LARGE, zip("icons/a.png", claims(1 << 30, 1 << 30)), "an icon that says it is a billion wide");
        Object[] many = new Object[1002];
        for (int i = 0; i < many.length; i += 2) {
            many[i] = "f" + i;
            many[i + 1] = "";
        }
        refused(ThemeFile.LARGE, zip(many), "501 files");
        Object[] large = new Object[20];
        for (int i = 0; i < 10; i++) { // each may be this large, but not all of them
            large[2 * i] = "images/" + new Film(new Img[] {new Img(2048, 2048, fill(2048 * 2048, i), true)}, 1).name + ".png";
            File tmp = new File(root, "stor.png");
            Pictures.write(new Img[] {new Img(2048, 2048, fill(2048 * 2048, i), true)}, tmp);
            large[2 * i + 1] = Files.readAllBytes(tmp.toPath());
            tmp.delete();
        }
        refused(ThemeFile.LARGE, zip(large), "ten pictures that are too much together");
        File huge = new File(root, "slem.freaky");
        java.io.RandomAccessFile r = new java.io.RandomAccessFile(huge, "rw");
        r.setLength(ThemeFile.PACKED + 1);
        r.close();
        refused(ThemeFile.LARGE, huge, "more than 40 MB");
        refused(ThemeFile.OTHER, root, "a folder");
        Files.write(huge.toPath(), new byte[0]);
        refused(ThemeFile.OTHER, huge, "an empty file");
        Files.write(huge.toPath(), claims(5, 5));
        refused(ThemeFile.OTHER, huge, "a picture");
        refused(ThemeFile.OTHER, zip("a.txt", "hej"), "some other zip");
        refused(ThemeFile.OTHER, zip("theme.json", "{\"a\":1}"), "some other json");
        refused(ThemeFile.BROKEN, zip("theme.json", "{\"format\":1,\"values\":"), "half a theme");
        refused(ThemeFile.NEWER, zip("theme.json", OK.replace("\"format\":1", "\"format\":2")), "one from a newer version");
        refused(ThemeFile.BROKEN, zip("theme.json", OK.replace("\"#112233\"", "1e999999999")), "a number that takes all day");
        StringBuilder deep = new StringBuilder(OK.substring(0, OK.length() - 1) + ",\"layout\":");
        for (int i = 0; i < 400000; i++) {
            deep.append('[');
        }
        refused(ThemeFile.BROKEN, zip("theme.json", deep.toString()), "400,000 lists inside each other");
        String cover = ",\"layout\":{\"pictures\":{\"window.back\":{\"image\":\"0123456789abcdef\"}}}}";
        refused(ThemeFile.BROKEN, zip("theme.json", OK.substring(0, OK.length() - 1) + cover), "a picture that is not in the file");
        refused(ThemeFile.BROKEN, zip("theme.json", OK.substring(0, OK.length() - 1) + ",\"icons\":{\"a\":{\"size\":16,\"states\":[\"normal\"]}}}"), "an icon that is not in the file");
        File p = new File(root, "p.png");
        Pictures.write(new Img[] {colours(9, 9, 1)}, p);
        byte[] small = Files.readAllBytes(p.toPath());
        p.delete();
        refused(ThemeFile.BROKEN, zip("theme.json", OK.substring(0, OK.length() - 1) + cover, "images/0123456789abcdef.png", small), "a picture that goes by the name of another");

        // What it is called and what it says can only be text.
        need(said(zip("theme.json", OK.replace("\"X\"", "\"\\u00a7k../../<b>\\n" + new String(new char[5000]).replace('\0', 'W') + "\""))) == null, "a silly name");
        ThemeOpen.got(ThemeFile.read(new File(root, "slem.freaky"), ThemeStore.inbox()));
        String called = ThemeOpen.look().name;
        need(called.length() == 32 && !called.contains("\u00a7") && !called.contains("\n"), called);
        ThemeOpen.drop();

        // Cut off anywhere, and with anything changed.
        byte[] good = Files.readAllBytes(file.toPath());
        Random rng = new Random(5);
        int read = 0, no = 0;
        for (int i = 0; i < 4000; i++) {
            byte[] b = i % 4 == 0 ? Arrays.copyOf(good, rng.nextInt(good.length)) : good.clone();
            for (int n = i % 4 == 0 ? 0 : 1 + rng.nextInt(i % 4 == 1 ? 2 : 60); n > 0; n--) {
                b[rng.nextInt(i % 3 == 0 ? Math.min(b.length, 600) : b.length)] = (byte) rng.nextInt();
            }
            Files.write(huge.toPath(), b);
            if (said(huge) == null) {
                read++;
            } else {
                no++;
            }
        }
        check(no > 2000, "4,000 damaged files: " + no + " are refused, " + read + " could be read all the same");
        // Well packed, but with nonsense in the text.
        String text = null;
        ZipInputStream z = new ZipInputStream(Files.newInputStream(file.toPath()));
        z.getNextEntry();
        text = new String(rest(z), "UTF-8");
        for (int i = 0; i < 6000; i++) {
            char[] a = text.toCharArray();
            for (int n = 1 + rng.nextInt(4); n > 0; n--) {
                a[rng.nextInt(a.length)] = "{}[]\",:0123456789-e.#xntf".charAt(rng.nextInt(25));
            }
            if (said(zip("theme.json", new String(a))) == null) {
                read++;
            }
        }
        check(true, "6,000 with nonsense in the text");
        huge.delete();
        ThemeFile.clear(ThemeStore.inbox());
        check(tree(friend.getParentFile(), "").equals(before) && root.list().length == top, "after all of that, not one file is changed or added");
    }

    private static int[] fill(int n, int v) {
        int[] a = new int[n];
        Arrays.fill(a, 0xFF000000 | v);
        return a;
    }

    private static void names() throws Exception {
        for (String s : new String[] {"Con", "NUL", "com1"}) {
            ThemeStore.make(s, new Theme(""));
            need(!ThemeStore.taken(ThemeStore.current()), s);
            ThemeStore.remove(ThemeStore.current());
        }
        check(true, "a theme can be called Con, also on Windows");
    }

    // ---- with the mouse -----------------------------------------------------------------------

    private static void studio() throws Exception {
        ThemeStore.init(new File(root, "studio"));
        fresh();
        int words = StudioTest.look.words.size();
        press("Del");
        check(StudioTest.look.words.size() == words, "the standard look is not shared");
        ThemeStore.make("Nat", full("Nat"));
        ThemeStore.author("");
        StudioTest.ui.opened();
        frame(0, 0);
        press("Del");
        press("Valgfrit");
        type("Otto");
        press("Billeder");
        check(ThemeStore.now().author.equals("Otto"), "who made it");
        StudioTest.opened = null;
        press("Gem som fil");
        for (int i = 0; i < 400 && StudioTest.ui.packing(); i++) {
            Thread.sleep(20);
            frame(0, 0);
        }
        File f = StudioTest.ui.shared();
        need(f != null && f.equals(StudioTest.opened) && f.isFile(), "it is made and shown: " + StudioTest.ui.note());
        ThemeFile t = ThemeFile.read(f, ThemeStore.inbox());
        check(t.pieces.equals(EnumSet.complementOf(EnumSet.of(ThemeFile.Piece.PICTURES))) && t.theme.layout.images().isEmpty() && t.theme.author.equals("Otto"), "without the pictures, as was asked");
        ThemeFile.clear(ThemeStore.inbox());
        for (String lang : new String[] {"da", "en"}) {
            MassiveOsFreakyAddons.config.language = lang;
            picture("del-" + lang, 0, 0);
            for (String s : StudioTest.look.words) {
                need(lang.equals("da") || !s.matches(".*[\u00e6\u00f8\u00e5\u00c6\u00d8\u00c5].*"), "not in English: " + s);
            }
        }
        MassiveOsFreakyAddons.config.language = "da";
        frame(0, 0);
        find("nat.freaky");
        // One of its pictures is gone: that is said, and no file is made.
        Pictures.settle();
        press("Billeder");
        for (File p : new File(ThemeStore.folder(), "images").listFiles()) {
            p.delete();
        }
        f.delete();
        press("Gem som fil");
        for (int i = 0; i < 400 && StudioTest.ui.packing(); i++) {
            Thread.sleep(20);
            frame(0, 0);
        }
        check(!f.exists() && ThemeFile.GONE.equals(StudioTest.ui.note()) && f.getParentFile().list().length == 0, "a picture that is missing is said, and no half file is left");
    }

    private static void menu() throws Exception {
        ThemeStore.init(friend);
        ThemeStore.use(ThemeStore.STANDARD);
        long time = 1000;
        for (String lang : new String[] {"da", "en"}) {
            MassiveOsFreakyAddons.config.language = lang;
            for (File f : new File[] {file, new File(root, "COLOURS.freaky")}) {
                ThemeOpen.got(ThemeFile.read(f, ThemeStore.inbox()));
                HubUi ui = new HubUi(() -> { });
                ui.open("Udseende", null);
                HubPreview.Picture p = new HubPreview.Picture(427, 240);
                for (int i = 0; i < 12; i++) {
                    p.world();
                    ui.draw(p, 427, 240, 0, 0, time += 100);
                    Pictures.settle();
                }
                p.save(new File(StudioTest.out, "aabn-" + f.getName().replace(".freaky", "") + "-" + lang + ".png"), 3);
                need(Style.getAccentColor() == new Theme("").get(ThemeKey.ACCENT) && Size.WINDOW_W.get() == 400, "only the small picture has the new look");
                for (String s : new String[] {"Behold resten af mit", "Flyt også mine bokse", "Tag temaet i brug", "Vil ikke have det", "Tema fra en ven"}) {
                    need(p.textWidth(Lang.t(s)) < 210 && (lang.equals("da") || !Lang.t(s).equals(s)), s);
                }
                for (String s : ThemeOpen.about()) {
                    need(p.textWidth(s) < 267 - 160, "too long: " + s);
                }
                if (lang.equals("en")) {
                    int n = ThemeStore.ids().size();
                    need(ui.press("Tag temaet i brug") && ThemeStore.ids().size() == n + 1, "taken with the button");
                    ThemeStore.use(ThemeStore.STANDARD);
                } else {
                    need(ui.press("Vil ikke have det") && !ThemeOpen.waiting(), "turned down with the button");
                }
            }
        }
        MassiveOsFreakyAddons.config.language = "da";
        Files.copy(file.toPath(), new File(ThemeStore.home(), "fra-mads.freaky").toPath());
        Thread.sleep(2100);
        check(ThemeOpen.loose().equals(Arrays.asList("fra-mads.freaky")), "one that is put in the folder is listed");
        check(true, "looked at in the menu, taken and turned down, in both languages");
    }
}
