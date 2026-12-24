package com.otto.cellescanner;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.lwjgl.input.Keyboard;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Theme Studio without the game: every part of every surface is taken hold of,
 * moved, tied to another side and put back, the way somebody with a mouse does.
 *
 *     ./gradlew studioTest        also draws build/studio-test/*.png
 */
public class StudioTest {

    /** A picture that remembers where each word was written. */
    static final class Look implements HubCanvas {
        final HubPreview.Picture to;
        final List<String> words = new ArrayList<String>();
        final List<int[]> at = new ArrayList<int[]>();
        private boolean inside;

        Look(int w, int h) throws Exception {
            to = new HubPreview.Picture(w, h);
        }

        public void image(Img i, float fromX, float fromY, float fromW, float fromH, int x, int y, int w, int h, int argb) {
            to.image(i, fromX, fromY, fromW, fromH, x, y, w, h, argb);
        }

        public void rect(int x, int y, int w, int h, int argb) {
            to.rect(x, y, w, h, argb);
        }

        public void text(String s, int x, int y, int argb) {
            if (!inside) {
                words.add(s);
                at.add(new int[] {x, y});
            }
            to.text(s, x, y, argb);
        }

        public void shadow(String s, int x, int y, int argb) {
            to.shadow(s, x, y, argb);
        }

        public int textWidth(String s) {
            return to.textWidth(s);
        }

        public void scaled(float x, float y, float k, Runnable drawing) {
            inside = true;
            to.scaled(x, y, k, drawing);
            inside = false;
        }

        public void turned(float x, float y, float degrees, Runnable drawing) {
            to.turned(x, y, degrees, drawing);
        }

        public void fade(float k) {
            to.fade(k);
        }

        public void clip(int x, int y, int w, int h) {
            to.clip(x, y, w, h);
        }

        public void unclip() {
            to.unclip();
        }
    }

    static int w = 640, h = 360;
    private static long time = 1000;
    static StudioUi ui;
    static Look look;
    private static int closed, tried;
    static File out, chosen, opened;
    static java.awt.Image onClipboard;
    /** What the block that is clicked in the world is made of, how many could be finer, and how often they were made so. */
    static List<String> pointed = new ArrayList<String>();
    static int rough, sharpened;
    /** Which sounds were asked for. */
    static final List<Feel.Use> heard = new ArrayList<Feel.Use>();

    static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
        System.out.println("ok  " + what);
    }

    static void need(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    static void frame(int mx, int my) throws Exception {
        look = new Look(w, h);
        ui.draw(look, w, h, mx, my, time += 1000, 1f);
    }

    static void picture(String name, int mx, int my) throws Exception {
        frame(mx, my);
        look.to.save(new File(out, name + ".png"), 2);
    }

    static StudioUi studio() {
        StudioUi u = new StudioUi(new StudioUi.Host() {
            public void close() {
                closed++;
            }

            public void tryOut(Surface s) {
                tried++;
            }

            public List<StudioUi.Thing> things(String search) {
                int[] a = new int[256];
                Arrays.fill(a, 40, 200, 0xFF33CCDD);
                return "diamond".contains(search) ? Arrays.asList(new StudioUi.Thing("Diamond", new Img(16, 16, a, false)))
                        : new ArrayList<StudioUi.Thing>();
            }

            public List<StudioUi.Thing> textures(String search) {
                List<StudioUi.Thing> l = new ArrayList<StudioUi.Thing>();
                for (String s : new String[] {"blocks/stone", "blocks/dirt", "blocks/log_oak", "blocks/planks_oak", "blocks/glass", "items/apple", "items/diamond_sword"}) {
                    if (s.contains(search)) {
                        l.add(new StudioUi.Thing(GamePage.name(s), null, s));
                    }
                }
                return l;
            }

            public void point(java.util.function.Consumer<List<String>> then) {
                then.accept(pointed);
            }

            public int coarse() {
                return rough;
            }

            public void sharpen() {
                sharpened++;
            }

            public File file() {
                return chosen;
            }

            public Film copied() throws Exception {
                return onClipboard == null ? null : Photo.of(onClipboard);
            }

            public void folder(File f) {
                opened = f;
            }

            public File file(Extras.Kind k) {
                return chosen;
            }

            public void play(Feel.Use u) {
                heard.add(u);
            }
        }, (c, piece, at) -> new Sheet(c, Surface.ARMOR).name("tilbage", "300").name("max", "363").name("procent", "82")
                .add(Part.ARMOR_ICON, 0, 0, b -> c.rect(b.x + 2, b.y + 2, b.w - 4, b.h - 4, 0xFF5BC8C0))
                .text(Part.ARMOR_TEXT, "300/363", Sheet.solid(ThemeKey.ARMOR_OK.get())).draw(at));
        u.opened();
        return u;
    }

    static void fresh() throws Exception {
        for (String id : ThemeStore.ids()) {
            ThemeStore.remove(id);
        }
        ThemeStore.use(ThemeStore.STANDARD);
        ui = studio();
        frame(0, 0);
    }

    static int[] find(String word) {
        for (int i = look.words.size() - 1; i >= 0; i--) {
            if (look.words.get(i).equals(word)) {
                return look.at.get(i);
            }
        }
        throw new AssertionError("not there: " + word + " in " + look.words);
    }

    static void press(String word) throws Exception {
        int[] at = find(word);
        ui.click(at[0] + 2, at[1] + 3, false);
        ui.release(at[0] + 2, at[1] + 3);
        frame(0, 0);
    }

    static void drag(int x, int y, int dx, int dy, boolean free) throws Exception {
        ui.click(x, y, false);
        frame(x, y);
        ui.drag(x + dx / 2, y + dy / 2, free);
        frame(x + dx / 2, y + dy / 2);
        ui.drag(x + dx, y + dy, free);
        frame(x + dx, y + dy);
        ui.release(x + dx, y + dy);
        frame(0, 0);
    }

    static void type(String s) {
        for (char ch : s.toCharArray()) {
            ui.key(ch, 0, false, false, null);
        }
    }

    static void key(int key, boolean ctrl, boolean shift) throws Exception {
        ui.key((char) 0, key, ctrl, shift, null);
        frame(0, 0);
    }

    static Theme start() {
        return ui.theme().copy("");
    }

    static void allBack(Theme start, String what) throws Exception {
        for (int i = 0; i < 100 && ui.undo(); i++) { }
        frame(0, 0);
        need(ui.theme().sameLook(start), "undone all the way: " + what);
    }

    // ------------------------------------------------------------ the tests

    private static void names() {
        for (Surface s : Surface.values()) {
            need(StudioNames.has("surface:" + s.id), "no name for " + s);
        }
        for (Part p : Part.values()) {
            need(StudioNames.has("part:" + p.id), "no name for " + p);
        }
        for (Size s : Size.values()) {
            need(StudioNames.has("size:" + s.id), "no name for " + s);
        }
        Set<ThemeKey> grouped = new HashSet<ThemeKey>();
        for (List<ThemeKey> l : StudioNames.GROUPS.values()) {
            for (ThemeKey k : l) {
                need(grouped.add(k), "twice: " + k);
            }
        }
        for (ThemeKey k : ThemeKey.values()) {
            need(grouped.contains(k), "no name for " + k);
        }
        Set<Size> sizes = new HashSet<Size>();
        for (Surface s : Surface.values()) {
            sizes.addAll(StudioNames.sizes(s));
        }
        for (Size s : Size.values()) {
            need(sizes.contains(s), "belongs to no surface: " + s);
        }
        check(true, "everything that can be changed has a name, a colour group or a surface");
    }

    /** What the plan asks for: the title in a bubble is moved and given a colour, with nothing but the mouse. */
    private static void bubble() throws Exception {
        fresh();
        Bubbles up = new Bubbles();
        long real = 1798077600000L; // as large as the clock is in the game
        up.show("Auto Mine", "Slukket.", false, real);
        look = new Look(w, h);
        up.draw(look, w, h, h, real + 100);
        for (int ms = 200; ms < 12000; ms += 100) {
            up.draw(look, w, h, h, real + ms);
        }
        check(up.isEmpty(), "a bubble that has gone takes up no room");
        int[] t = titleAt();
        check(ThemeStore.current().equals(ThemeStore.STANDARD), "opening the Studio changes nothing");
        ui.click(t[0], t[1], false);
        ui.release(t[0], t[1]);
        frame(0, 0);
        check(new StudioUi.Pick(Part.BUBBLE_TITLE).equals(ui.picked) && ThemeStore.current().equals(ThemeStore.STANDARD),
                "a click on the title chooses it, and moves nothing");
        picture("1-valgt", 0, 0);
        Place was = Part.BUBBLE_TITLE.standard();
        drag(t[0], t[1], 40, 0, true);
        Place now = ui.theme().layout.get(Part.BUBBLE_TITLE);
        check(now.x > was.x && now.y == was.y && ThemeStore.nameOf(ThemeStore.current()).equals("Mit look")
                && ThemeStore.now().layout.get(Part.BUBBLE_TITLE).equals(now), "dragged to the right, in a theme of its own, and saved");
        press("Farve");
        picture("2-farve", 0, 0);
        int[] hex = find("#");
        ui.click(hex[0] + 20, hex[1], false);
        for (int i = 0; i < 6; i++) {
            ui.key((char) 8, Keyboard.KEY_BACK, false, false, null);
        }
        type("FF8800");
        key(Keyboard.KEY_RETURN, false, false);
        check(ThemeStore.now().layout.get(Part.BUBBLE_TITLE).rgb == 0xFF8800, "written as a number, it has the colour");
        drag(hex[0] + 60, hex[1] - 80, 20, 10, false);
        int picked = ThemeStore.now().layout.get(Part.BUBBLE_TITLE).rgb;
        check(picked != 0xFF8800 && picked != -1, "and another one from the square");
        press("Fortryd");
        check(ui.theme().layout.get(Part.BUBBLE_TITLE).rgb == 0xFF8800, "one undo takes the whole drag back");
        press("Fortryd");
        press("Fortryd");
        check(ui.theme().isStandard() && !ui.undo(), "and two more the rest");
        press("Gentag");
        press("Gentag");
        check(ui.theme().layout.get(Part.BUBBLE_TITLE).rgb == 0xFF8800 && ui.theme().layout.get(Part.BUBBLE_TITLE).equals(
                ThemeStore.now().layout.get(Part.BUBBLE_TITLE)), "redo brings it again");
        press("Tilbage");
        press("Nulstil den her");
        check(ui.theme().isStandard(), "the part can be put back");
    }

    /** A point on the title, found by its name lighting up. */
    private static int[] titleAt() throws Exception {
        for (int y = 40; y < h - 20; y += 3) {
            for (int x = 130; x < w - 160; x += 6) {
                if (new StudioUi.Pick(Part.BUBBLE_TITLE).equals(ui.at(x, y))) {
                    return new int[] {x + 2, y + 1};
                }
            }
        }
        throw new AssertionError("the title is not on the canvas");
    }

    private static void everyPart() throws Exception {
        int moved = 0, tied = 0, stretched = 0;
        for (Part p : Part.values()) {
            fresh();
            Theme start = start();
            StudioUi.Pick pick = new StudioUi.Pick(p);
            ui.pick(pick);
            frame(0, 0);
            Box b = ui.boxOf(pick);
            if (b == null) {
                continue; // of these rows not all are on the page at once
            }
            // What is tied to the middle pushes out both sides of a box that grows, so it goes twice as far from the top.
            int most = p.standard().edge == Place.Edge.MIDDLE || p.standard().side == Place.Side.MIDDLE ? 2 : 1;
            for (int[] d : new int[][] {{0, 3}, {3, 0}, {0, -2}, {-2, 0}}) {
                Box was = ui.boxOf(pick);
                key(d[0] > 0 ? Keyboard.KEY_RIGHT : d[0] < 0 ? Keyboard.KEY_LEFT : d[1] > 0 ? Keyboard.KEY_DOWN : Keyboard.KEY_UP, false, false);
                Box is = ui.boxOf(pick);
                need(is != null && is.w == was.w && is.h == was.h && Math.abs(is.x - was.x) <= most && Math.abs(is.y - was.y) <= most
                        && (is.x - was.x) * d[0] >= 0 && (is.y - was.y) * d[1] >= 0, "one step: " + p + " " + was + " to " + is);
                moved += is.x != was.x || is.y != was.y ? 1 : 0;
            }
            if (p.surface != Surface.SCREEN) {
                for (Place.Side side : Place.Side.values()) {
                    for (Place.Edge edge : Place.Edge.values()) {
                        if (p.kind == Part.Kind.TEXT && edge == Place.Edge.FILL) {
                            continue;
                        }
                        // The box does not move when it is tied to another side, unless the surface follows what is on it.
                        Box was = ui.boxOf(pick), on = ui.onOf(pick);
                        ui.tieTo(side, edge);
                        frame(0, 0);
                        Box is = ui.boxOf(pick), after = ui.onOf(pick);
                        if (on.w == after.w && on.h == after.h) {
                            int gone = Math.abs(is.x - was.x) + Math.abs(is.y - was.y);
                            boolean aside = p.surface == Surface.BUBBLE && gone <= Part.BUBBLE_FIGURE.standard().w * 2;
                            need(gone <= 1 || aside, "tied: " + p + " " + side + " " + edge + " " + was + " to " + is);
                            tied++;
                        }
                    }
                }
            }
            allBack(start, p.id);
            if (p.surface != Surface.SCREEN) {
                Box out = ui.outOf(pick), was = ui.boxOf(pick);
                int x = out.x + out.w, y = out.y + out.h;
                drag(x, y, -12, -8, true);
                Box is = ui.boxOf(pick);
                stretched += is != null && (is.w != was.w || is.h != was.h) ? 1 : 0;
                allBack(start, "stretched " + p.id);
            }
        }
        check(moved > 150 && tied > 400 && stretched > 40, "every part: " + moved + " steps, tied " + tied + " times, " + stretched + " stretched, all undone");
    }

    private static void snapping() throws Exception {
        fresh();
        StudioUi.Pick pick = new StudioUi.Pick(Part.BUBBLE_TEXT);
        ui.pick(pick);
        frame(0, 0);
        Box title = ui.boxOf(new StudioUi.Pick(Part.BUBBLE_TITLE)), out = ui.outOf(pick);
        float k = ui.zoomed();
        drag(out.x + 4, out.y + 4, Math.round(20 * k), 0, true);
        need(ui.boxOf(pick).x == title.x + 20, "20 to the right: " + ui.boxOf(pick) + " beside " + title);
        out = ui.outOf(pick);
        drag(out.x + 4, out.y + 4, Math.round(-19 * k), 0, false);
        check(ui.boxOf(pick).x == title.x, "it catches on to the side of the title");
        out = ui.outOf(pick);
        ui.click(out.x + 4, out.y + 4, false);
        ui.drag(out.x + 4 + Math.round(20 * k), out.y + 4, true);
        ui.drag(out.x + 5, out.y + 4, false);
        picture("3-linje", out.x + 5, out.y + 4);
        ui.release(out.x + 5, out.y + 4);
    }

    private static void own() throws Exception {
        fresh();
        press("+ Tekst");
        for (int i = 0; i < 12; i++) {
            ui.key((char) 8, Keyboard.KEY_BACK, false, false, null);
        }
        type("Hej ");
        frame(0, 0);
        press("{titel}");
        picture("4-egen-tekst", 0, 0);
        key(Keyboard.KEY_RETURN, false, false);
        List<Layout.Own> l = ThemeStore.now().layout.on(Surface.BUBBLE);
        check(l.size() == 1 && l.get(0).place.text.equals("Hej {titel}"), "a text of one's own, with a name in it");
        check(seen("Hej Auto Mine"), "and the name is filled in on the canvas");
        key(Keyboard.KEY_D, true, false);
        check(ui.theme().layout.on(Surface.BUBBLE).size() == 2 && ui.picked.own == 1, "copied, and the copy is chosen");
        key(Keyboard.KEY_DOWN, false, true);
        List<Layout.Own> two = ui.theme().layout.on(Surface.BUBBLE);
        check(two.get(1).place.y == two.get(0).place.y + 16, "Shift and an arrow is 10");
        key(Keyboard.KEY_DELETE, false, false);
        check(ui.theme().layout.on(Surface.BUBBLE).size() == 1 && ui.picked == null, "and deleted");
        press("+ Boks");
        check(ui.theme().layout.on(Surface.BUBBLE).get(1).kind == Part.Kind.BOX, "a box");
        StudioUi.Pick box = ui.picked;
        ui.moveLayer(box, ui.layers().size() - 1);
        frame(0, 0);
        check(ui.layers().indexOf(box) == ui.layers().size() - 1, "put behind everything");
        ui.pick(null);
        ui.theme();
        for (int i = 0; i < 60; i++) {
            frame(0, 0);
            press("+ Boks");
        }
        check(ui.theme().layout.on(Surface.BUBBLE).size() == Layout.MOST, "no more than there is room for");
    }

    private static boolean seen(String text) {
        for (Sheet.Seen s : ui.seenNow()) {
            if (text.equals(s.text)) {
                return true;
            }
        }
        return false;
    }

    /** After any move in the list, it is in the order it was put in, and the canvas draws it so. */
    private static void layers() throws Exception {
        Random rng = new Random(7);
        int n = 0;
        for (Surface s : Surface.values()) {
            if (s == Surface.SCREEN || !s.holds()) {
                continue;
            }
            fresh();
            ui.go(s);
            frame(0, 0);
            Theme start = start();
            for (int i = 0; i < 12; i++) {
                List<StudioUi.Pick> l = new ArrayList<StudioUi.Pick>(ui.layers());
                int from = rng.nextInt(l.size()), to = rng.nextInt(l.size());
                StudioUi.Pick p = l.remove(from);
                l.add(to, p);
                ui.moveLayer(p, to);
                frame(0, 0);
                need(ui.layers().equals(l), "layers of " + s);
                int before = Integer.MAX_VALUE;
                Box on = null;
                for (Sheet.Seen one : ui.seenNow()) { // the front one is drawn last
                    if (one.part == null || one.part.surface != s) {
                        continue;
                    }
                    int at = l.indexOf(new StudioUi.Pick(one.part));
                    need(on != one.on || at < before, "drawn in that order on " + s);
                    before = at;
                    on = one.on;
                }
                n++;
            }
            allBack(start, "layers of " + s);
        }
        check(true, n + " moves in the layers, each drawn in the new order");
        fresh();
        int[] a = find("Titel");
        drag(a[0] + 2, a[1] + 3, 0, 40, false);
        check(!ui.theme().isStandard(), "a layer can be dragged in the list");
        press("Fortryd");
        int row = 0; // the one in the list, and not what is said over the canvas or on the right
        while (!look.words.get(row).equals("Titel") || look.at.get(row)[0] > LEFT_EYE) {
            row++;
        }
        ui.click(LEFT_EYE, look.at.get(row)[1] + 3, false);
        frame(0, 0);
        check(!ui.theme().layout.get(Part.BUBBLE_TITLE).shown, "the eye hides");
    }

    private static final int LEFT_EYE = 121 - 14 + 3;

    private static void themes() throws Exception {
        fresh();
        press("Standard");
        press("Nyt tema");
        picture("5-start-fra", 0, 0);
        for (int en = 0; en < 2; en++) {
            MassiveOsFreakyAddons.config.language = en == 0 ? "da" : "en";
            frame(0, 0);
            press(Lang.t("Sådan gør du"));
            picture("6-guide-" + (en == 0 ? "da" : "en"), 0, 0);
            for (String said : look.words) {
                check2(!said.endsWith("..."), said);
            }
            ui.key((char) 27, Keyboard.KEY_ESCAPE, false, false, null);
            frame(0, 0);
        }
        MassiveOsFreakyAddons.config.language = "da";
        frame(0, 0);
        int[] tile = look.at.get(look.words.indexOf("Standard"));
        ui.click(tile[0] + 2, tile[1] - 10, false);
        frame(0, 0);
        for (int i = 0; i < 20; i++) {
            ui.key((char) 8, Keyboard.KEY_BACK, false, false, null);
        }
        type("Nat");
        key(Keyboard.KEY_RETURN, false, false);
        check(ThemeStore.nameOf(ThemeStore.current()).equals("Nat"), "a new theme with a name");
        press("+ Boks");
        press("Nat");
        picture("5-temaer", 0, 0);
        press("Lav en kopi");
        key(Keyboard.KEY_RETURN, false, false);
        check(ThemeStore.ids().size() == 3 && ThemeStore.now().layout.on(Surface.BUBBLE).size() == 1, "a copy looks the same");
        press(ThemeStore.nameOf(ThemeStore.current()));
        press("Slet");
        check(ThemeStore.ids().size() == 3, "one click does not delete");
        look = new Look(w, h);
        time -= 900;
        ui.draw(look, w, h, 0, 0, time, 1f);
        int[] at = find("Klik igen for at slette");
        ui.click(at[0], at[1], false);
        frame(0, 0);
        check(ThemeStore.ids().size() == 2 && ThemeStore.current().equals(ThemeStore.STANDARD), "two do, and the standard look is on");
        press("Luk");
        press("Prøv");
        check(closed == 1 && tried == 1, "the way out, and the way to try it");
    }

    private static void check2(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    /** The six that come with it: they can be read, they are whole, and no two are alike. */
    private static void presets() throws Exception {
        fresh();
        ThemeKey[] writing = {ThemeKey.TEXT, ThemeKey.TEXT_DIM, ThemeKey.TEXT_LIST, ThemeKey.TEXT_ITEM, ThemeKey.TEXT_FAINT, ThemeKey.ACCENT, ThemeKey.WARN, ThemeKey.CARD_TEXT,
                ThemeKey.CARD_DIM, ThemeKey.CARD_HEAD, ThemeKey.HUD_TEXT, ThemeKey.HUD_DIM, ThemeKey.ITEM_BEST, ThemeKey.ITEM_RARE, ThemeKey.ITEM_GOOD};
        java.util.Set<String> layouts = new java.util.HashSet<String>();
        for (Presets p : Presets.values()) {
            Theme t = p.theme();
            if (p == Presets.STANDARD) {
                check(t.isStandard(), "the first is the standard look");
                continue;
            }
            int window = t.get(ThemeKey.WINDOW);
            for (ThemeKey k : writing) {
                double c = Palette.contrast(t.get(k), window);
                if (c < 4) {
                    throw new AssertionError(p + ": " + k + " is hard to read: " + c);
                }
            }
            for (ThemeKey k : new ThemeKey[] {ThemeKey.BUTTON, ThemeKey.BUTTON_HOVER, ThemeKey.FIELD}) {
                if (Palette.contrast(t.get(ThemeKey.TEXT), t.get(k)) < 4.5) {
                    throw new AssertionError(p + ": writing on " + k);
                }
            }
            Img back = Pictures.get(t.layout.cover(Part.WINDOW_CARD).image).frames[0].sized(66, 38);
            int bad = 0;
            for (int px : back.argb) {
                bad += Palette.contrast(t.get(ThemeKey.TEXT_DIM), px) < 3.5 ? 1 : 0;
            }
            if (bad > back.argb.length / 50) {
                throw new AssertionError(p + ": writing cannot be read on " + bad + " places in the picture");
            }
            ThemeStore.make(p.title(), t);
            ui.opened();
            layouts.add(ui.theme().layout.toJson().toString());
            if (!ThemeStore.now().sameLook(p.theme())) {
                throw new AssertionError(p + " is not the same when it is made again");
            }
            for (Surface s : new Surface[] {Surface.WINDOW, Surface.BUBBLE, Surface.SCREEN, Surface.CARD, Surface.CELLE}) {
                ui.go(s);
                picture("tema-" + p.name().toLowerCase() + "-" + s.id, 0, 0);
            }
        }
        ui.go(Surface.WINDOW);
        ThemeStore.set(ThemeKey.TEXT, ThemeStore.now().get(ThemeKey.WINDOW));
        ThemeStore.set(ThemeKey.TEXT_DIM, ThemeStore.now().get(ThemeKey.WINDOW));
        ui.opened();
        ui.go(Surface.WINDOW);
        frame(0, 0);
        check(look.words.contains("Teksten er svær at læse."), "it says so when the writing cannot be read");
        press("Ret det");
        frame(0, 0);
        check(!look.words.contains("Teksten er svær at læse.") && Palette.contrast(ThemeStore.now().get(ThemeKey.TEXT), ThemeStore.now().get(ThemeKey.WINDOW)) >= 7,
                "and one press puts it right");
        check(layouts.size() == 5, "five more to start from, each with a layout of its own, and all of it can be read");
        ThemeStore.reload();
        check(ThemeStore.ids().size() == 6, "they are there after a restart");
    }

    /** A theme that has gone completely wrong does not touch the Studio. */
    private static void standsAlone() throws Exception {
        fresh();
        ui.go(Surface.SCREEN);
        frame(0, 0);
        frame(0, 0); // the list is where the chosen one can be seen
        int[] a = look.to.img.getRGB(0, 20, 121, h - 20, null, 0, 121);
        Theme bad = new Theme("Mit look");
        for (ThemeKey k : ThemeKey.values()) {
            bad.set(k, k.kind == ThemeKey.Kind.PERCENT ? 20 : 0xFF00FF);
        }
        for (Part p : Part.values()) {
            bad.layout.put(p, new Place(Place.Side.LEFT, 590, Place.Edge.TOP, 590, 1, 1));
        }
        ThemeStore.make("Standard", bad);
        ui.opened();
        frame(0, 0);
        check(Arrays.equals(a, look.to.img.getRGB(0, 20, 121, h - 20, null, 0, 121)), "the Studio looks the same with a broken theme");
        check(ThemeKey.TEXT.get() == bad.get(ThemeKey.TEXT) && Part.HEAD.place().x == 590, "and what is drawn after it has the theme");
    }

    private static void pictures(CelleConfig c) throws Exception {
        int[][] sizes = {{427, 240}, {640, 360}, {960, 540}};
        for (String lang : new String[] {"da", "en"}) {
            c.language = lang;
            for (int[] size : sizes) {
                w = size[0];
                h = size[1];
                fresh();
                for (Surface s : Surface.values()) {
                    ui.pick(null);
                    ui.go(s);
                    for (int m = 0; m < 4; m++) {
                        ui.mode(m);
                        frame(0, 0);
                    }
                    ui.mode(0);
                    if (size[0] != 640) {
                        picture(lang + "-" + w + "-" + s.id, 0, 0);
                    }
                    for (StudioUi.Pick p : ui.layers()) {
                        ui.pick(p);
                        frame(0, 0);
                        read(lang);
                    }
                    ui.pick(null);
                    frame(0, 0);
                    read(lang);
                }
                if (w >= StudioUi.WIDE) {
                    press(Lang.t("Vis alle"));
                    picture(lang + "-" + w + "-alle", 0, 0);
                    read(lang);
                }
            }
        }
        c.language = "da";
        w = 640;
        h = 360;
        check(true, "every surface and part in both languages, on three sizes of screen");
    }

    private static void read(String lang) {
        for (String s : look.words) {
            need(!lang.equals("en") || Arrays.asList(FeelPage.SAMPLE).contains(s) || !s.matches("(?s).*[\u00e6\u00f8\u00e5\u00c6\u00d8\u00c5].*"), "not in English: " + s);
        }
    }

    /** Somebody who clicks on everything. */
    private static void anything() throws Exception {
        ThemeStore.init(java.nio.file.Files.createTempDirectory("anything").toFile());
        fresh();
        Random rng = new Random(11);
        int[] keys = {Keyboard.KEY_LEFT, Keyboard.KEY_RIGHT, Keyboard.KEY_UP, Keyboard.KEY_DOWN, Keyboard.KEY_DELETE, Keyboard.KEY_BACK,
                Keyboard.KEY_RETURN, Keyboard.KEY_ESCAPE, Keyboard.KEY_Z, Keyboard.KEY_Y, Keyboard.KEY_D, Keyboard.KEY_HOME, 0, 0, 0};
        int[][] sizes = {{427, 240}, {640, 360}, {320, 200}};
        for (int i = 0; i < 6000; i++) {
            if (i % 200 == 0) {
                int[] s = sizes[rng.nextInt(3)];
                w = s[0];
                h = s[1];
            }
            if (i % 50 == 0) {
                ui.go(Surface.values()[rng.nextInt(Surface.values().length)]);
            }
            int x = rng.nextInt(w), y = rng.nextInt(h);
            ui.draw(new ZoomCanvas.Mute(look), w, h, x, y, time += rng.nextInt(400), 1f);
            int what = rng.nextInt(10);
            if (what < 6) {
                ui.click(x, y, rng.nextInt(6) == 0);
                for (int n = rng.nextInt(4); n > 0; n--) {
                    ui.drag(rng.nextInt(w), rng.nextInt(h), rng.nextBoolean());
                    ui.draw(new ZoomCanvas.Mute(look), w, h, x, y, time += 16, 1f);
                }
                ui.release(x, y);
            } else if (what < 8) {
                ui.key((char) (32 + rng.nextInt(90)), keys[rng.nextInt(keys.length)], rng.nextInt(4) == 0, rng.nextInt(4) == 0, null);
            } else {
                ui.wheel(x, y, rng.nextBoolean() ? 1 : -1);
            }
            need(!ui.busy(), "let go");
            if (i % 100 == 0) {
                JsonObject o = new JsonParser().parse(ui.theme().toJson().toString()).getAsJsonObject();
                Theme read = Theme.fromJson(o);
                read.icons = ui.theme().icons; // those are in files of their own
                need(read.sameLook(ui.theme()), "the file says the same");
            }
        }
        w = 640;
        h = 360;
        check(true, "6000 clicks, drags and keys anywhere");
    }

    private static void addon() {
        check(ThemeStudio.problem(true, StudioTest.class.getClassLoader()) == null, "the addon fits the main mod");
        check(ThemeStudio.problem(false, null).startsWith("Freaky Addons mangler"), "without the main mod it says so");
        check(ThemeStudio.problem(true, new ClassLoader(null) { }).startsWith("Opdater Freaky Addons"), "with one from before the Studio, that is what to update");
        check(!ThemeStudio.VERSION.contains("@") && ThemeStudio.VERSION.equals(MassiveOsFreakyAddons.VERSION), "the two have the same version");
        JsonObject r = new JsonParser().parse("{assets:[{name:'cellescanner-9.9.jar',browser_download_url:'a'},"
                + "{name:'freaky-theme-studio-9.9.jar',browser_download_url:'b'},{name:'freaky-theme-studio-9.9-sources.jar',browser_download_url:'c'}]}")
                .getAsJsonObject();
        check("b".equals(StudioAddon.find(r, "9.9").get("browser_download_url").getAsString()) && StudioAddon.find(r, "9.8") == null,
                "only the addon of the same version is downloaded");
        check(!AutoUpdater.isFullJar("freaky-theme-studio-9.9.jar"), "the updater does not take the addon for the main mod");
    }

    /** The download, from a server on this machine: the right file, a damaged one and one that is something else. */
    private static void download() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("mods").toFile();
        File good = new File(dir, "good.zip"), other = new File(dir, "other.zip");
        for (File f : new File[] {good, other}) {
            java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(f));
            z.putNextEntry(new java.util.zip.ZipEntry(f == good ? "com/otto/cellescanner/ThemeStudio.class" : "noget.class"));
            z.write(1);
            z.close();
        }
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", e -> {
            byte[] b = java.nio.file.Files.readAllBytes(new File(dir, e.getRequestURI().getPath().substring(1)).toPath());
            e.sendResponseHeaders(200, b.length);
            e.getResponseBody().write(b);
            e.close();
        });
        server.start();
        try {
            File mods = new File(dir, "mods"), old = new File(mods, "freaky-theme-studio-9.8.jar"), now = new File(mods, "freaky-theme-studio-9.9.jar");
            File main = new File(mods, "cellescanner-9.9.jar");
            mods.mkdirs();
            old.createNewFile();
            main.createNewFile();
            String from = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            for (String[] bad : new String[][] {{"good.zip", "00"}, {"other.zip", AutoUpdater.sha256(other)}}) {
                boolean refused = false;
                try {
                    StudioAddon.install(file(from + bad[0], bad[1]), mods, "9.9");
                } catch (Exception e) {
                    refused = true;
                }
                need(refused && old.exists() && mods.list().length == 2, "refused, and nothing changed: " + bad[0]);
            }
            check(StudioAddon.install(file(from + "good.zip", AutoUpdater.sha256(good)), mods, "9.9") && now.length() == good.length()
                    && !old.exists() && main.exists() && mods.list().length == 2, "downloaded, checked, and in place of the older one");
        } finally {
            server.stop(0);
        }
    }

    private static JsonObject file(String url, String sum) {
        JsonObject o = new JsonObject();
        o.addProperty("browser_download_url", url);
        o.addProperty("digest", "sha256:" + sum);
        return o;
    }

    public static void main(String[] args) throws Exception {
        out = new File(args[0]);
        out.mkdirs();
        CelleConfig c = new CelleConfig(File.createTempFile("studio", ".cfg"));
        MassiveOsFreakyAddons.config = c;
        c.riskSeen = true;
        Lang.also("/assets/freakythemestudio/en.txt");
        String only = args.length > 1 ? args[1] : ""; // one part of it, so they can run side by side
        if (only.isEmpty() || only.equals("window")) {
            addon();
            download();
            names();
            bubble();
            snapping();
            own();
            layers();
            themes();
            presets();
            standsAlone();
            everyPart();
        }
        if (only.isEmpty() || only.equals("languages")) {
            pictures(c);
        }
        if (only.isEmpty() || only.equals("pictures")) {
            PictureTest.all();
        }
        if (only.isEmpty() || only.equals("sky")) {
            SkyTest.all();
        }
        if (only.isEmpty() || only.equals("game")) {
            GameTest.all();
        }
        if (only.isEmpty() || only.equals("feel")) {
            FeelTest.all();
        }
        if (only.isEmpty() || only.equals("world")) {
            WorldTest.all();
        }
        if (only.isEmpty() || only.equals("share")) {
            ShareTest.all();
        }
        if (only.isEmpty() || only.equals("anything")) {
            anything();
        }
        System.out.println("all good");
    }
}
