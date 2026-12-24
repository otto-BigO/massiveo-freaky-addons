package com.otto.cellescanner;

import com.google.gson.JsonParser;

import java.io.File;
import java.util.Arrays;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import static com.otto.cellescanner.StudioTest.allBack;
import static com.otto.cellescanner.StudioTest.check;
import static com.otto.cellescanner.StudioTest.find;
import static com.otto.cellescanner.StudioTest.frame;
import static com.otto.cellescanner.StudioTest.fresh;
import static com.otto.cellescanner.StudioTest.need;
import static com.otto.cellescanner.StudioTest.picture;
import static com.otto.cellescanner.StudioTest.press;
import static com.otto.cellescanner.StudioTest.ui;

/** Minecraft's own pictures: what the file says, what they come to, and the four pages for them. Run by StudioTest. */
final class GameTest {

    private static final int RED = 0xFFFF0000, CLEAR = 0;

    private GameTest() {
    }

    static void all() throws Exception {
        ThemeStore.init(java.nio.file.Files.createTempDirectory("spil").toFile());
        file();
        pixels();
        swing();
        blocks();
        others();
        drawn();
    }

    private static Img plain(int w, int h, int argb) {
        int[] a = new int[w * h];
        Arrays.fill(a, argb);
        return new Img(w, h, a, false);
    }

    private static String add(Img i) {
        return Pictures.add(new Film(new Img[] {i}, 1000));
    }

    static Game any(Random r) {
        String[] keys = {"blocks/stone", "blocks/grass_side", "items/apple", "worn/diamond-4-1", "worn/iron-0-2", "icon/iron-2-boots", Game.SKIN, Game.CAPE};
        Game g = Game.PLAIN;
        for (Game.N n : Game.N.values()) {
            g = r.nextBoolean() ? g : g.with(n, r.nextInt(900) - 400);
        }
        for (String k : keys) {
            g = r.nextBoolean() ? g : g.with(k, new Game.Swap(r.nextBoolean() ? null : String.format("%016x", r.nextLong()), r.nextBoolean() ? -1 : r.nextInt()));
        }
        for (Game.Slot s : Game.Slot.values()) {
            g = r.nextInt(4) > 0 ? g : g.tint(s.key, r.nextInt(0xFFFFFF));
        }
        return r.nextBoolean() ? g : g.glint(r.nextInt(0xFFFFFF));
    }

    private static void file() {
        Random r = new Random(8);
        for (int i = 0; i < 3000; i++) {
            Game g = any(r);
            String json = g.toJson().toString();
            need(Game.fromJson(new JsonParser().parse(json)).equals(g), json);
            char[] a = json.toCharArray();
            for (int n = 0; n < 3; n++) {
                a[r.nextInt(a.length)] = "{}[]\",:0129-e.#xn/".charAt(r.nextInt(18));
            }
            try {
                Game odd = Game.fromJson(new JsonParser().parse(new String(a)));
                for (Game.N n : Game.N.values()) {
                    need(odd.get(n) >= n.least && odd.get(n) <= n.most, "out of range: " + n);
                }
                for (String k : odd.swaps.keySet()) {
                    need(Game.known(k), "not one of the game's: " + k);
                }
                odd.sprites();
            } catch (com.google.gson.JsonParseException notJson) {
                // it does not get as far as this
            }
        }
        for (String bad : new String[] {"blocks/../x", "blocks/", "blocks/a/b", "gui/x", "worn/diamond-9-1", "icon/iron-2-hat", "own/x", "", "textures/x", "blocks/A"}) {
            need(!Game.known(bad), "should not be known: " + bad);
        }
        Game full = Game.PLAIN;
        for (int i = 0; i < 300; i++) {
            full = full.tint("blocks/b" + i, i);
        }
        need(full.swaps.size() == Game.MOST, "no more than there is room for");
        Theme t = new Theme("x");
        need(t.isStandard() && !t.toJson().has("game"), "nothing is written when nothing is changed");
        t.game = Game.PLAIN.with(Game.N.SWING, 50);
        check(!t.isStandard() && Theme.fromJson(t.toJson()).sameLook(t) && !Theme.fromJson(t.toJson()).sameLook(new Theme("x")),
                "3,000 looks of the game written and read again, and nonsense stays within bounds");
    }

    private static void pixels() {
        Img stone = GameArt.tile("minecraft:blocks/stone"), glass = GameArt.tile("minecraft:blocks/glass");
        need(stone != null && glass != null && GameLook.solid(stone) && !GameLook.solid(glass), "the game's own pictures are there");
        Img half = plain(32, 32, CLEAR);
        Arrays.fill(half.argb, 0, 512, RED);
        Img a = GameLook.tile(stone, half, -1, 32), b = GameLook.tile(glass, half, -1, 32);
        need(a.argb[0] == RED && a.argb[1000] >>> 24 == 255 && a.argb[1000] == stone.sized(32, 32).argb[1000], "stone is not seen through");
        need(b.argb[0] == RED && b.argb[1000] == 0, "glass is");
        need(GameLook.side(stone, plain(300, 300, RED), 256) == 256 && GameLook.side(stone, plain(300, 300, RED), 64) == 64
                && GameLook.side(stone, plain(20, 20, RED), 256) == 32 && GameLook.side(stone, plain(5, 5, RED), 256) == 16, "as fine as it needs, and no finer than asked");
        Game grass = Game.PLAIN.image("blocks/grass_side", add(plain(16, 16, RED)));
        need(grass.sprites().get("minecraft:blocks/grass_side_overlay") == Game.GONE, "the green edge goes when the side is somebody's own");

        Img icons = GameArt.get(GameLook.ICONS), widgets = GameArt.get(GameLook.WIDGETS);
        need(Arrays.equals(GameLook.sheet(GameLook.ICONS, icons, Game.PLAIN, n -> null).argb, icons.argb), "nothing changed is the game's own");
        String red = add(plain(64, 64, RED));
        for (Game.Slot s : Game.Slot.values()) {
            int[] at = GameLook.at(s);
            if (at == null || s == Game.Slot.CROSSHAIR) {
                continue;
            }
            Img own = GameLook.sheet(s) == GameLook.ICONS ? icons : widgets;
            Img now = GameLook.sheet(GameLook.sheet(s), own, Game.PLAIN.image(s.key, red), n -> Pictures.get(n).frames[0]);
            float k = now.w / 256f;
            int mid = now.argb[(int) ((at[1] + at[3] / 2f) * k) * now.w + (int) ((at[0] + at[2] / 2f) * k)];
            need((mid >> 16 & 255) > 100 && (mid >> 8 & 255) < 10, s + " is not the picture: " + Integer.toHexString(mid));
            // Everything that does not follow from it is as it was.
            for (Game.Slot o : Game.Slot.values()) {
                if (GameLook.at(o) != null && o != Game.Slot.CROSSHAIR && o != s && !o.name().startsWith(s.name()) && GameLook.sheet(o).equals(GameLook.sheet(s))) {
                    Img was = GameLook.crop(own, GameLook.at(o)), is = GameLook.crop(now, GameLook.at(o));
                    need(Arrays.equals(was.sized(is.w, is.h).argb, is.argb), s + " also changes " + o);
                }
            }
        }
        for (String w : GameLook.WINDOWS) {
            Img own = GameArt.get(w);
            need(own != null, "no " + w);
            int[] size = GameLook.window(own);
            need(size[0] > 100 && size[1] > 100, w + " is " + size[0] + " x " + size[1]);
            Img now = GameLook.window(own, plain(50, 50, RED), -1, 0);
            int reds = 0;
            for (int p : now.argb) {
                reds += p == RED ? 1 : 0;
            }
            need(reds > now.argb.length / 20, w + " has nothing of the photo: " + reds);
        }
        for (String set : Game.SETS) {
            for (int layer = 1; layer < 3; layer++) {
                for (String pack : new String[] {"mesterholm", "hypixel"}) {
                    Img own = GameArt.worn(set, layer, pack);
                    need(own != null, "no " + set + " " + layer + " in " + pack);
                    Img now = GameLook.worn(own, plain(80, 80, RED), -1);
                    for (int i = 0; i < own.argb.length; i++) {
                        int k = now.w / own.w, p = now.argb[i / own.w * k * now.w + i % own.w * k];
                        need((p >>> 24 == 0) == (own.argb[i] >>> 24 == 0) && (p >> 8 & 255) == 0, "a pattern stays on the armour");
                    }
                }
            }
            for (String piece : Game.PIECES) {
                for (String at : Game.bag(set, piece)) {
                    need(GameArt.sprite(at) != null, "no such thing in the bag: " + at);
                }
            }
        }
        need(!GameLook.isSkin(plain(100, 100, RED)) && GameLook.skin(plain(64, 32, RED)).h == 64 && GameLook.skin(plain(128, 128, RED)).w == 128, "skins, old and new");
        need(GameLook.cape(plain(300, 200, RED)).at(5, 5) == RED, "a photo on the back");
        float[] mid = GameLook.crosshair(Game.PLAIN, null, 200, 100), own = GameLook.crosshair(Game.PLAIN, plain(15, 15, RED), 200, 100);
        need(mid[0] == 193 && own[0] == 193 && own[2] == 15, "the middle is the middle");
        check(true, "every picture of the game's can be another one, and nothing beside it changes");
    }

    private static void swing() {
        for (float speed : new float[] {0.5f, 1f, 2f}) {
            Swing s = new Swing();
            float most = 0, last = 0;
            int began = 0;
            for (int ms = 0; ms < 2000; ms += 10) { // one hit, of six ticks
                float at = s.at(ms < 300, ms / 50, speed, 5000 + ms);
                began += at > 0 && last == 0 ? 1 : 0;
                need(at >= last || at == 0, "it goes one way");
                most = Math.max(most, at);
                last = at;
            }
            need(began == 1 && most > 0.9f && last == 0, "once and all of it at " + speed + ": " + began + ", " + most);
        }
        check(true, "one hit is one swing at any speed");
    }

    private static Game now() {
        return ThemeStore.now().game;
    }

    private static void fetched() throws Exception {
        SkyTest.fetched();
    }

    private static File save(Img i, String name) throws Exception {
        File f = new File(StudioTest.out, name);
        Pictures.write(new Img[] {i}, f);
        return f;
    }

    private static Img photo() {
        return SkyTest.photo(300, 300);
    }

    private static void blocks() throws Exception {
        StudioTest.w = 640;
        StudioTest.h = 900;
        fresh();
        press("Blokke og ting");
        need(ui.surface == Surface.BLOCKS && ThemeStore.current().equals(ThemeStore.STANDARD), "looking changes nothing");
        StudioTest.pointed = Arrays.asList("blocks/grass_side", "blocks/grass_side_overlay", "blocks/grass_top", "blocks/dirt");
        press("Peg på en blok");
        frame(0, 0);
        need("blocks/grass_side".equals(ui.game.block) && find("Grass top") != null, "the block that was clicked, and its other sides");
        Theme start = StudioTest.start();
        StudioTest.chosen = save(photo(), "blok.png");
        press("Billede");
        fetched();
        Img is = now().picture("blocks/grass_side");
        check(is != null && is.w == 256 && Game.live.equals(now()), "click a block, choose a picture, and it is on the block");
        press("Samme på alle sider");
        need(now().swaps.size() == 3, "the same all round: " + now().swaps.keySet());
        press("Tegn det");
        need(ui.editor != null && ui.editor.icon().size == 64, "a photo is drawn on in 64");
        String before = now().get("blocks/grass_side").image;
        ui.editor.colour = RED;
        int[] at = ui.editor.middle(3, 5);
        ui.click(at[0], at[1], false);
        ui.release(at[0], at[1]);
        frame(0, 0);
        is = now().picture("blocks/grass_side");
        check(!before.equals(now().get("blocks/grass_side").image) && is.w == 64 && is.argb[5 * 64 + 3] == RED, "one square drawn on it with the pencil");
        press("Størrelse");
        frame(0, 0);
        press("Tilbage");
        need(ui.editor == null && ui.surface == Surface.BLOCKS, "back again");
        StudioTest.rough = 3;
        frame(0, 0);
        press("Anvend");
        check(StudioTest.sharpened == 1, "Anvend is there when there is something to make finer, and does it");
        StudioTest.rough = 0;
        frame(0, 0);
        need(!StudioTest.look.words.contains("Anvend"), "and gone again");
        press("Tilbage");
        ui.game.choose("items/apple");
        frame(0, 0);
        press("Tegn det");
        need(ui.editor.icon().size == 16 && Arrays.equals(ui.editor.icon().get(Icon.State.NORMAL, 0), GameArt.tile("minecraft:items/apple").argb), "an apple to begin with");
        ui.key((char) 0, org.lwjgl.input.Keyboard.KEY_ESCAPE, false, false, null);
        frame(0, 0);
        need(ui.editor == null && !now().swaps.containsKey("items/apple"), "looking at it changed nothing");
        StudioTest.onClipboard = new java.awt.image.BufferedImage(600, 600, 2);
        ui.key((char) 22, 47, true, false, "");
        fetched();
        need(now().picture("items/apple").w == 256, "Ctrl+V, and no larger than there is use for");
        allBack(start, "blocks");
        need(Game.live.isPlain(), "and in the game too");
        for (int i = 0; i < 100 && ui.redo(); i++) { }
        frame(0, 0);
        String id = ThemeStore.current();
        Game all = now();
        Pictures.settle();
        ThemeStore.init(ThemeStore.home().getParentFile());
        ThemeStore.use(id);
        need(now().equals(all) && Game.live.equals(all) && Pictures.wait(all.images().iterator().next()) != null, "there after a restart, pictures too");
        ui.opened();
        ui.game.choose(null);
        frame(0, 0);
        press("Nulstil alle blokke");
        check(now().isPlain() && Game.live.isPlain(), "undone, done again, there after a restart, and all of it back");
        StudioTest.pointed = Arrays.<String>asList();
        press("Peg på en blok");
        frame(0, 0);
        need(find("Den blok kan ikke skiftes.") != null, "it says so when it cannot be changed");
    }

    private static void others() throws Exception {
        fresh();
        press("Spillets skærm");
        for (Game.Slot s : Game.Slot.values()) {
            ui.game.slot = s;
            Theme before = StudioTest.start();
            frame(0, 0);
            StudioTest.chosen = save(photo(), "slot.png");
            press("Billede");
            fetched();
            need(now().picture(s.key) != null && now().swaps.size() == 1, "no picture on " + s);
            ui.undo();
            frame(0, 0);
            need(ui.theme().sameLook(before), "undone: " + s);
        }
        ui.game.slot = Game.Slot.CROSSHAIR;
        frame(0, 0);
        press("Tegn det");
        need(ui.editor.icon().size == 15, "the crosshair has a middle");
        int[] at = ui.editor.middle(0, 0);
        ui.editor.colour = RED;
        ui.click(at[0], at[1], false);
        ui.release(at[0], at[1]);
        frame(0, 0);
        press("Tilbage");
        check(now().ownCrosshair() && now().picture(Game.Slot.CROSSHAIR.key).argb[0] == RED, "a crosshair drawn by hand, and a picture on every part of the screen");
        press("Nulstil skærmen");
        need(now().isPlain(), "back");

        press("Rustning og skin");
        press("Diamant, Prot 3");
        StudioTest.chosen = save(photo(), "rustning.png");
        press("Billede");
        fetched();
        need(now().picture("worn/diamond-3-1") != null && now().picture("worn/diamond-3-2") != null, "a pattern is on the trousers too");
        press("Gem skabelon");
        need(StudioTest.opened != null && new File(StudioTest.opened, "diamond-3.png").isFile() && new File(StudioTest.opened, "diamond-3-bukser.png").isFile(), "the template");
        press("Nulstil sættet");
        press("Dit skin");
        press("Billede");
        fetched();
        need(now().isPlain() && find("Et skin er 64 x 64. Det her er ikke et skin.") != null, "a photo is no skin");
        StudioTest.chosen = save(plain(64, 64, RED), "skin.png");
        press("Billede");
        fetched();
        press("Tynde arme");
        check(now().picture(Game.SKIN) != null && now().get(Game.N.SLIM) == 1, "armour with a picture, a template to paint on, and a skin");
        press("Din kappe");
        press("Billede");
        fetched();
        need(now().picture(Game.CAPE) != null, "a cape");

        press("Hånden");
        press("+");
        need(now().ownHand() || now().ownGlint(), "the hand");
        press("Nulstil hånden");
        need(!now().ownHand() && !now().ownGlint(), "and back");
        check(true, "the hand is moved and put back");
    }

    private static void drawn() throws Exception {
        String p = add(photo()), skin = add(plain(64, 64, 0xFF3060A0));
        Game full = Game.PLAIN.image("blocks/stone", p).image("blocks/grass_top", p).tint("items/apple", 0x3060FF).image("worn/diamond-4-1", p).image("worn/diamond-4-2", p)
                .image(Game.SKIN, skin).image(Game.CAPE, p).glint(0xFF8000).with(Game.N.HAND_SIZE, 150);
        for (Game.Slot s : Game.Slot.values()) {
            full = s == Game.Slot.LOGO || s.drawn() ? full.tint(s.key, 0x40C0FF) : full.image(s.key, p);
        }
        Set<String> cut = new TreeSet<String>();
        for (String lang : new String[] {"da", "en"}) {
            MassiveOsFreakyAddons.config.language = lang;
            for (int[] size : new int[][] {{427, 240}, {640, 360}, {640, 900}}) {
                StudioTest.w = size[0];
                StudioTest.h = size[1];
                fresh();
                StudioTest.rough = 2;
                for (int with = 0; with < 2; with++) {
                    ui.theme().game = with == 1 ? full : Game.PLAIN;
                    ui.save();
                    String start = "spil-" + lang + "-" + size[0] + "x" + size[1] + "-" + with + "-";
                    ui.go(Surface.BLOCKS);
                    for (String b : new String[] {null, "blocks/stone", "blocks/grass_top", "blocks/furnace_front_off", "items/apple"}) {
                        ui.game.choose(b);
                        words(start + "blok-" + (b == null ? "alle" : GamePage.name(b).replace(' ', '-')), cut);
                    }
                    ui.draw("blocks/stone");
                    words(start + "tegn", cut);
                    ui.editor.starting = true;
                    words(start + "tegn-fra", cut);
                    ui.edit(null);
                    ui.go(Surface.PLAYING);
                    for (Game.Slot s : new Game.Slot[] {Game.Slot.HOTBAR, Game.Slot.HEART, Game.Slot.CROSSHAIR, Game.Slot.WINDOWS, Game.Slot.BUTTON, Game.Slot.MENU}) {
                        ui.game.slot = s;
                        words(start + "skaerm-" + s, cut);
                    }
                    ui.go(Surface.WORN);
                    for (String s : new String[] {"diamond-4", "iron-0", "skin", "cape"}) {
                        ui.game.worn = s;
                        words(start + "paa-" + s, cut);
                    }
                    ui.go(Surface.HAND);
                    words(start + "haand", cut);
                }
            }
        }
        StudioTest.rough = 0;
        MassiveOsFreakyAddons.config.language = "da";
        need(cut.isEmpty(), "too long: " + cut);
        long at = System.nanoTime();
        CubeView v = new CubeView();
        Img[] six = new Img[6];
        Arrays.fill(six, photo());
        for (int i = 0; i < 20; i++) {
            v.get(six, 300, i * 3, 20);
        }
        long ms = (System.nanoTime() - at) / 20000000;
        check(ms < 25, "every page in both languages at three sizes, and " + ms + " ms for the block while it is turned");
        StudioTest.w = 640;
        StudioTest.h = 360;
    }

    private static void words(String name, Set<String> cut) throws Exception {
        picture(name, 0, 0);
        for (String s : StudioTest.look.words) {
            need(!Lang.english() || !s.matches("(?s).*[\u00e6\u00f8\u00e5\u00c6\u00d8\u00c5].*"), "not in English: " + s);
            if (s.endsWith("...")) {
                cut.add(name + ": " + s);
            }
        }
    }
}
