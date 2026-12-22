package com.otto.cellescanner;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * Everything can be moved, can still be pressed where it has been moved to, and
 * never ends up off its surface. The boxes on the screen are where they were
 * before there were layouts.
 *
 *     ./gradlew layoutTest        also draws a few made up themes into build/layout-test
 */
public class LayoutTest {

    /** Writes down what is drawn. Letters are 6 wide. */
    private static final class Log implements HubCanvas {
        final List<String> all = new ArrayList<String>();

        public void rect(int x, int y, int w, int h, int argb) {
            all.add(String.format("rect %d,%d %dx%d %08X", x, y, w, h, argb));
        }

        public void image(Img i, float fromX, float fromY, float fromW, float fromH, int x, int y, int w, int h, int argb) {
            all.add(String.format("image %dx%d %.1f,%.1f %.1fx%.1f to %d,%d %dx%d %08X", i.w, i.h, fromX, fromY, fromW, fromH, x, y, w, h, argb));
        }

        public void text(String s, int x, int y, int argb) {
            all.add(String.format("text %s %d,%d %08X", s, x, y, argb));
        }

        public void shadow(String s, int x, int y, int argb) {
            all.add(String.format("shadow %s %d,%d %08X", s, x, y, argb));
        }

        public int textWidth(String s) {
            return 6 * s.replaceAll("\u00a7.", "").length();
        }

        public void scaled(float x, float y, float k, Runnable drawing) {
            all.add("times " + k);
            drawing.run();
        }

        public void turned(float x, float y, float degrees, Runnable drawing) {
            drawing.run();
        }

        public void fade(float k) { }

        public void clip(int x, int y, int w, int h) { }

        public void unclip() { }

        /** The square with its corners left out that the boxes had. */
        Log back(int x, int y, int w, int h, int argb) {
            rect(x + 1, y, w - 2, 1, argb);
            rect(x, y + 1, w, h - 2, argb);
            rect(x + 1, y + h - 1, w - 2, 1, argb);
            return this;
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
        System.out.println("ok  " + what);
    }

    private static void same(Log is, Log was, String what) {
        check(is.all.equals(was.all), what + (is.all.equals(was.all) ? "" : "\n is  " + is.all + "\n was " + was.all));
    }

    private static int solid(ThemeKey k) {
        return 0xFF000000 | k.get();
    }

    /** With the numbers that were written in the drawing code in 5.x. */
    private static void boxes() {
        List<String> none = Collections.emptyList(), names = Arrays.asList("C1 (solgt) - Otto", "C2"), times = Arrays.asList("0h 10m", "1h 02m");
        for (int i = 0; i < 4; i++) {
            boolean empty = i % 2 == 0;
            String finder = i > 1 ? "C99 20m mod nord" : null;
            int tw = 6 * 17, lines = 2 + (empty ? 0 : 4) + (finder == null ? 0 : 1);
            Log was = new Log(), is = new Log();
            int w = Math.max(90, tw + 6) + 8, h = lines * 11 + 14, x = 30, y = 50;
            was.back(x, y, w, h, Style.hudBack());
            was.shadow("Celle Scanner", x + 4, y + 4, ThemeKey.TEXT.get());
            was.shadow("Snart ledige", x + 4, y + 17, ThemeKey.TEXT_DIM.get());
            int at = y + 28;
            for (int n = 0; !empty && n < 2; n++) {
                was.shadow(names.get(n), x + 4, at, solid(ThemeKey.HUD_TEXT));
                was.shadow(times.get(n), x + 4, at + 11, solid(ThemeKey.HUD_DIM));
                at += 22;
            }
            if (finder != null) {
                was.shadow(finder, x + 4, at, ThemeKey.TEXT.get());
            } else if (empty) {
                was.shadow("(ingen lige nu)", x + 4, at, solid(ThemeKey.HUD_DIM));
            }
            Sheet s = CelleHud.sheet(is, empty ? none : names, empty ? none : times, finder, tw);
            s.draw(new Box(x, y, s.needW(Size.CELLE_W.get()), s.needH(0)));
            same(is, was, "the list of celler is where it was, " + (empty ? "empty" : "two") + (finder == null ? "" : " and one to find"));
        }

        Log was = new Log(), is = new Log();
        List<ItemPickupNotify.Entry> got = Arrays.asList(ItemPickupNotify.Entry.sample("Iron Ore", 64, ThemeKey.ITEM_GOOD),
                ItemPickupNotify.Entry.sample("Kul", -3, ThemeKey.ITEM_LOST));
        was.back(10, 20, 72 + 8, 25, Style.hudBack());
        was.shadow("-3 Kul", 14, 23, solid(ThemeKey.ITEM_LOST));
        was.shadow("+64 Iron Ore", 14, 33, solid(ThemeKey.ITEM_GOOD));
        Sheet s = ItemPickupNotify.sheet(is, got, got.get(0).time);
        s.draw(new Box(10, 20, s.needW(0), s.needH(0)));
        same(is, was, "the item log is where it was");

        was = new Log();
        is = new Log();
        was.back(10, 20, 6 * 13 + 6, 45, Style.hudBack());
        was.shadow("PvP Mine", 13, 23, solid(ThemeKey.HUD_TEXT));
        was.shadow("", 13, 33, solid(ThemeKey.HUD_TEXT));
        was.shadow("Drop om: ", 13, 33, solid(ThemeKey.HUD_DIM));
        was.shadow("4:20", 13 + 54, 33, solid(ThemeKey.HUD_TEXT));
        was.shadow("", 13, 43, solid(ThemeKey.HUD_TEXT));
        was.shadow("1 i minen:", 13, 43, solid(ThemeKey.HUD_ALARM));
        was.shadow("", 13, 53, solid(ThemeKey.HUD_TEXT));
        was.shadow(" Mads", 13, 53, solid(ThemeKey.HUD_TEXT));
        s = PvpMine.sheet(is, "\u00a77Drop om: \u00a7f4:20", Arrays.asList("Mads"));
        s.draw(new Box(10, 20, s.needW(0), s.needH(0)));
        same(is, was, "PvP Mine is where it was");

        was = new Log();
        is = new Log();
        was.back(6, 6, 175, 52, Style.hudBack());
        was.shadow("Debug (F12)", 12, 11, ThemeKey.TEXT.get());
        was.shadow("FPS: 60", 12, 23, ThemeKey.TEXT.get());
        was.shadow("a", 12, 34, ThemeKey.TEXT_DIM.get());
        was.shadow("b", 12, 45, ThemeKey.TEXT_DIM.get());
        s = CelleHud.debug(is, "FPS: 60", "a", "b");
        s.draw(new Box(6, 6, s.needW(Size.DEBUG_W.get()), s.needH(0)));
        same(is, was, "the debug box is where it was");
    }

    // ---- everything at once ----------------------------------------------------

    private static long time = 1000;

    private static void frames(HubUi ui, HubCanvas c, int w, int h, int mx, int my) {
        for (int i = 0; i < 5; i++) {
            if (Sheet.watch != null) {
                Sheet.watch.clear();
            }
            ui.draw(c, w, h, mx, my, time += 200);
        }
    }

    private static final Bubbles.Figure NOBODY = (x, y, w, h) -> { };

    /** Every surface but the armour, whose items only the game can draw. */
    private static List<Sheet.Seen> everything(HubCanvas c, int w, int h) {
        List<Sheet.Seen> all = new ArrayList<Sheet.Seen>();
        Sheet.watch = new ArrayList<Sheet.Seen>();
        HubUi ui = new HubUi(() -> { });
        Hub.Entry mine = HubList.all().get(0);
        java.util.function.Supplier<String> said = mine.status;
        java.util.function.Supplier<Float> part = mine.progress;
        mine.status = () -> "graver"; // as when it runs
        mine.progress = () -> 0.4f;
        for (String[] page : new String[][] {{"Auto Mine", "Mine"}, {"Auto Mine", "Gravning"}, {"ESP", "Venner"}, {"Udseende", null}}) {
            ui.open(page[0], page[1]);
            frames(ui, c, w, h, w / 2 + 60, h / 2);
            all.addAll(Sheet.watch);
        }
        mine.status = said;
        mine.progress = part;
        Sheet.watch.clear();
        Bubbles b = new Bubbles();
        b.show("Spiller Info", Arrays.asList("en linje", "og en til"), false, NOBODY, time);
        b.say("\u00a7cAuto Mine: slukket, for der er ikke mere plads i tasken til jern.", time);
        for (int i = 0; i < 8; i++) {
            Sheet.watch.clear();
            b.draw(c, w, h, h - 8, time += 60);
        }
        BotHud.draw(c, Arrays.asList(new BotHud.Row("Auto Mine", "42 min", "graver"), new BotHud.Row("Farm Bot", "2 min", "86")), 100, 8);
        MineGuide.draw(c, w, h, 1, new MineProfile("Ny"), false);
        Sheet s = CelleHud.sheet(c, Arrays.asList("C1"), Arrays.asList("0h 10m"), null, 40);
        s.draw(new Box(10, 10, s.needW(Size.CELLE_W.get()), s.needH(0)));
        s = CelleHud.debug(c, "FPS: 60", "a", "b");
        s.draw(new Box(10, 10, s.needW(Size.DEBUG_W.get()), s.needH(0)));
        s = PvpMine.sheet(c, "4:20", Arrays.asList("Mads"));
        s.draw(new Box(10, 10, s.needW(0), s.needH(0)));
        s = ItemPickupNotify.sheet(c, Arrays.asList(ItemPickupNotify.Entry.sample("Kul", 3, ThemeKey.ITEM_GOOD)), System.currentTimeMillis());
        s.draw(new Box(10, 10, s.needW(0), s.needH(0)));
        all.addAll(Sheet.watch);
        Sheet.watch = null;
        return all;
    }

    /** With the parts that are not there in the standard look. */
    private static Layout shown() {
        Layout l = new Layout();
        for (Part p : Part.values()) {
            Place at = l.get(p);
            at.shown = true;
            l.put(p, at);
        }
        return l;
    }

    private static void use(Layout l) {
        Theme t = new Theme("Flyttet");
        t.layout = l;
        t.use();
    }

    private static final Set<Part> GAME = EnumSet.of(Part.ARMOR_ICON, Part.ARMOR_TEXT);

    private static void parts() {
        long before = time;
        use(shown());
        Log standard = new Log();
        List<Sheet.Seen> seen = everything(standard, 700, 240);
        Set<Part> met = EnumSet.copyOf(GAME);
        met.addAll(EnumSet.of(Part.BUBBLES, Part.GUIDE)); // where a whole box goes
        for (Sheet.Seen s : seen) {
            if (s.part != null) {
                met.add(s.part);
            }
        }
        check(met.equals(EnumSet.allOf(Part.class)), "every part is drawn from its place, but " + EnumSet.complementOf(EnumSet.copyOf(met)));

        Set<String> dead = new TreeSet<String>();
        for (Part p : Part.values()) {
            if (GAME.contains(p)) {
                continue;
            }
            Layout l = shown();
            Place at = l.get(p);
            l.put(p, at.moved(at.side == Place.Side.RIGHT ? -5 : 5, at.edge == Place.Edge.BOTTOM ? -3 : 3));
            use(l);
            time = before;
            Log now = new Log();
            List<Sheet.Seen> after = everything(now, 700, 240);
            if (now.all.equals(standard.all)) {
                dead.add(p.id);
            }
            inside(after, p.id);
        }
        check(dead.isEmpty(), "moving any one of them moves something" + (dead.isEmpty() ? "" : ", but not " + dead));

        for (Size s : Size.values()) {
            if (s == Size.ARMOR_W || s == Size.ARMOR_ROW) {
                continue;
            }
            Layout l = new Layout();
            l.put(s, s == Size.LIST_COLUMN ? s.min : s.max);
            if (s == Size.LIST_COLUMN) {
                Place wide = l.get(Part.LIST);
                wide.w = 210;
                l.put(Part.LIST, wide);
            }
            use(l);
            time = before;
            Log now = new Log();
            everything(now, 700, 300);
            use(new Layout());
            time = before;
            Log was = new Log();
            everything(was, 700, 300);
            if (now.all.equals(was.all)) {
                dead.add(s.id);
            }
        }
        check(dead.isEmpty(), "every size changes something" + (dead.isEmpty() ? "" : ", but not " + dead));

        for (Part p : Part.values()) {
            Layout l = new Layout();
            Place at = l.get(p);
            at.shown = false;
            l.put(p, at);
            if (l.get(p).shown == p.kind.canHide()) {
                dead.add(p.id);
            }
        }
        check(dead.isEmpty(), "what has to be there to use the mod cannot be hidden, the rest can");
    }

    private static void inside(List<Sheet.Seen> seen, String when) {
        for (Sheet.Seen s : seen) {
            Box b = s.box, on = s.on;
            if (b.w > 0 && b.h > 0 && (b.x < on.x || b.y < on.y || b.x + b.w > on.x + on.w + 34 || b.y + b.h > on.y + on.h)) {
                throw new AssertionError((s.part == null ? "own" : s.part.id) + " is at " + b + ", outside " + on + ", with " + when);
            }
        }
    }

    // ---- pressing --------------------------------------------------------------

    private static Box find(Part p) {
        for (Sheet.Seen s : Sheet.watch) {
            if (s.part == p) {
                return s.box;
            }
        }
        throw new AssertionError("not drawn: " + p);
    }

    private static void press(HubUi ui, Part p) {
        Box b = find(p);
        // The search gives up its left end when the groups need the room.
        int x = p == Part.HEAD_SEARCH ? b.x + b.w - 6 : b.x + b.w / 2;
        if (!ui.click(x, b.y + b.h / 2)) {
            throw new AssertionError("nothing to press at " + p.id + " " + b + " " + p.place().toJson(p.standard()));
        }
    }

    private static void clicks(CelleConfig c) {
        Random r = new Random(3);
        Part[] pressed = {Part.HEAD_GEAR, Part.HEAD_SEARCH, Part.HEAD_TABS, Part.LIST_SWITCH, Part.PAGE_SWITCH, Part.PAGE_TABS,
                Part.ROW_SWITCH, Part.ROW_CHOICE, Part.ROW_FIELD};
        for (int i = 0; i < 900; i++) {
            Part p = pressed[i % pressed.length];
            Layout l = new Layout();
            Place at = l.get(p);
            if (at.side != Place.Side.FILL) {
                at.side = Place.Side.values()[r.nextInt(3)];
                at.x = r.nextInt(120) - (at.side == Place.Side.MIDDLE ? 60 : 0);
            }
            at.edge = Place.Edge.values()[r.nextInt(3)];
            at.y = r.nextInt(30) - (at.edge == Place.Edge.MIDDLE ? 15 : 0);
            at.layer = 1; // over whatever it has been put on
            l.put(p, at);
            if (r.nextBoolean()) { // the list on the other side
                l.put(Part.LIST, new Place(Place.Side.RIGHT, 0, Place.Edge.FILL, 25, 112, 1));
                l.put(Part.LIST_LINE, new Place(Place.Side.RIGHT, 112, Place.Edge.FILL, 25, 1, 1));
                l.put(Part.PAGE, new Place(Place.Side.FILL, 10, Place.Edge.FILL, 25, 123, 1));
            }
            use(l);
            HubUi ui = new HubUi(() -> { });
            Sheet.watch = new ArrayList<Sheet.Seen>();
            Log log = new Log();
            boolean ok;
            if (p == Part.HEAD_GEAR) {
                frames(ui, log, 427, 240, 0, 0);
                press(ui, p);
                ok = ui.openName().equals(first(Hub.GEAR));
            } else if (p == Part.HEAD_SEARCH || p == Part.ROW_FIELD) {
                ui.open("Auto Mine", "Mine");
                frames(ui, log, 427, 240, 0, 0);
                press(ui, p);
                ok = ui.writing();
            } else if (p == Part.HEAD_TABS) {
                ui.open("Udseende", null);
                frames(ui, log, 427, 240, 0, 0);
                Box b = find(p);
                ui.click(b.x + 3, b.y + 4);
                ok = ui.openName().equals(first(0));
            } else if (p == Part.LIST_SWITCH) {
                ui.open("Auto Mine", "Mine");
                frames(ui, log, 427, 240, 0, 0);
                boolean was = c.fastMineEnabled;
                Box b = null; // the second one: the first needs the game
                for (Sheet.Seen one : Sheet.watch) {
                    if (one.part == p && one.on.y > find(p).y) {
                        b = one.box;
                        break;
                    }
                }
                ui.click(b.x + b.w / 2, b.y + b.h / 2);
                ok = c.fastMineEnabled != was && ui.openName().equals("Auto Mine");
            } else if (p == Part.PAGE_SWITCH) {
                ui.open("Fast Mine", null);
                frames(ui, log, 427, 240, 0, 0);
                boolean was = c.fastMineEnabled;
                press(ui, p);
                ok = c.fastMineEnabled != was;
            } else if (p == Part.PAGE_TABS) {
                ui.open("Auto Mine", "Gravning");
                frames(ui, log, 427, 240, 0, 0);
                Box b = find(p);
                ui.click(b.x + 3, b.y + 4);
                Sheet.watch.clear();
                ui.draw(log, 427, 240, 0, 0, time += 500);
                ok = Sheet.watch.stream().anyMatch(s -> s.part == Part.ROW_FIELD); // the name of the mine is on the first
            } else {
                ui.open("Auto Mine", "Gravning");
                frames(ui, log, 427, 240, 0, 0);
                String was = new com.google.gson.Gson().toJson(c);
                press(ui, p);
                ok = !was.equals(new com.google.gson.Gson().toJson(c));
            }
            if (!ok) {
                throw new AssertionError("pressing " + p.id + " did nothing at " + find(p) + " with " + l.toJson());
            }
        }
        Sheet.watch = null;
        check(true, "900 times moved and pressed, and every time it did what it says");
    }

    private static String first(int group) {
        for (Hub.Entry e : HubList.all()) {
            if (e.group == group) {
                return e.name;
            }
        }
        return null;
    }

    // ---- the file --------------------------------------------------------------

    private static <E> E any(Random r, E[] all) {
        return all[r.nextInt(all.length)];
    }

    private static Place place(Random r) {
        int far = r.nextInt(6) == 0 ? 100000 : 150;
        Place p = new Place(any(r, Place.Side.values()), r.nextInt(far * 2) - far, any(r, Place.Edge.values()), r.nextInt(far * 2) - far,
                r.nextInt(far), r.nextInt(far));
        p.size = r.nextInt(3) == 0 ? r.nextInt(900) - 100 : 100;
        p.rgb = r.nextInt(3) == 0 ? r.nextInt() : -1;
        p.shadow = r.nextBoolean();
        p.shown = r.nextInt(5) > 0;
        p.layer = r.nextInt(4) == 0 ? r.nextInt(400) - 200 : 0;
        p.text = r.nextInt(4) == 0 ? any(r, new String[] {"", "{titel} | {kl}", "\u00a7cHej\n", "{ukendt} {", "\u00e6\u00f8\u00e5 {navn}{tid}"}) : null;
        return p;
    }

    private static Layout random(Random r) {
        Layout l = new Layout();
        for (Part p : Part.values()) {
            if (r.nextInt(3) == 0) {
                l.put(p, place(r));
            }
        }
        for (Size s : Size.values()) {
            if (r.nextInt(3) == 0) {
                l.put(s, r.nextInt(500) - 50);
            }
        }
        for (int i = r.nextInt(6); i > 0; i--) {
            Surface on = any(r, Surface.values()); // nothing can be put on the sky
            l.add(new Layout.Own(on == Surface.SKY ? Surface.SCREEN : on, r.nextBoolean() ? Part.Kind.TEXT : Part.Kind.BOX, place(r)));
        }
        return l;
    }

    private static Theme read(String s) {
        return Theme.fromJson(new JsonParser().parse(s).getAsJsonObject());
    }

    private static void file() {
        Random r = new Random(9);
        for (int i = 0; i < 2000; i++) {
            Theme t = new Theme("x");
            t.layout = random(r);
            Theme back = read(t.toJson().toString());
            if (!t.sameLook(back) || !t.sameLook(t.copy("y"))) {
                throw new AssertionError("not the same after the file: " + t.toJson());
            }
        }
        check(true, "2000 layouts are the same after a trip through the file");
        check(!new Theme("x").toJson().has("layout"), "and one where nothing is moved takes up no room in it");
        Theme odd = read("{\"format\":1,\"values\":{},\"layout\":{\"parts\":{\"bubble.title\":{\"x\":\"a\",\"y\":9,\"side\":7,\"edge\":\"skaev\","
                + "\"color\":\"red\",\"shown\":3},\"head.gear\":{\"shown\":false,\"w\":1},\"nope\":{},\"page.title\":4},\"sizes\":{\"window.w\":99999,"
                + "\"row.h\":\"x\"},\"own\":[1,{\"on\":\"moon\",\"kind\":\"text\"},{\"on\":\"bubble\",\"kind\":\"control\"},{\"on\":\"bubble\",\"kind\":\"text\",\"text\":\"hej\"}]}}");
        Place title = odd.layout.get(Part.BUBBLE_TITLE);
        check(title.x == 8 && title.y == 9 && title.side == Place.Side.LEFT && title.rgb == -1 && title.shown
                && odd.layout.get(Part.HEAD_GEAR).shown && odd.layout.get(Size.WINDOW_W) == Size.WINDOW_W.max
                && odd.layout.get(Size.ROW) == 18 && odd.layout.own().size() == 1, "lines that make no sense are left out here too");
        StringBuilder many = new StringBuilder("{\"format\":1,\"values\":{},\"layout\":{\"own\":[");
        for (int i = 0; i < 5000; i++) {
            many.append(i == 0 ? "" : ",").append("{\"on\":\"bubble\",\"kind\":\"text\",\"text\":\"").append(i).append("\"}");
        }
        check(read(many.append("]}}").toString()).layout.own().size() == Layout.MOST, "no more than " + Layout.MOST + " own parts on one surface");
        char[] full = null;
        int used = 0;
        for (int i = 0; i < 10000; i++) {
            if (i % 50 == 0) {
                Theme t = new Theme("x");
                t.layout = random(r);
                full = t.toJson().toString().toCharArray();
            }
            char[] s = full.clone();
            for (int n = 1 + r.nextInt(5); n > 0; n--) {
                s[r.nextInt(s.length)] = "{}[]\",:#0a9-.".charAt(r.nextInt(13));
            }
            try {
                Theme t = read(new String(s));
                if (t != null) {
                    used++;
                    for (Layout.Own o : t.layout.own()) {
                        if (o.place.text != null && o.place.text.length() > Place.MAX_TEXT) {
                            throw new AssertionError("too long");
                        }
                    }
                }
            } catch (com.google.gson.JsonParseException notJson) {
                // ThemeStore catches it
            } catch (IllegalStateException notAnObject) {
                // the same
            }
        }
        check(used > 1000, "10000 spoiled files do no harm, " + used + " of them could still be used");
    }

    /** Any layout at all, on small and large screens: nothing breaks, and nothing leaves its surface. */
    private static void wild() {
        Random r = new Random(12);
        for (int i = 0; i < 400; i++) {
            Layout l = random(r);
            use(l);
            int[] screen = any(r, new int[][] {{384, 202}, {427, 240}, {700, 380}});
            inside(everything(new Log(), screen[0], screen[1]), l.toJson().toString());
        }
        check(true, "400 wild layouts are drawn, and all of it stays on its surface");
    }

    /** In the standard look no writing is on top of other writing or something to press. */
    private static void apart(CelleConfig c) throws Exception {
        use(new Layout());
        for (String lang : new String[] {"da", "en"}) {
            c.language = lang;
            for (int[] screen : new int[][] {{384, 202}, {427, 240}, {700, 380}}) {
                Sheet.watch = new ArrayList<Sheet.Seen>();
                HubUi ui = new HubUi(() -> { });
                HubPreview.Picture real = new HubPreview.Picture(screen[0], screen[1]); // the game's own letters
                for (Hub.Entry e : HubList.all()) {
                    for (int t = 0; t < Math.max(1, e.tabs.size()); t++) {
                        ui.open(e.name, e.tabs.isEmpty() ? null : e.tabs.get(t).name);
                        Sheet.watch.clear();
                        ui.draw(real, screen[0], screen[1], 0, 0, time += 500);
                        List<Sheet.Seen> l = Sheet.watch;
                        for (Sheet.Seen a : l) {
                            for (Sheet.Seen b : l) {
                                boolean both = a != b && a.on == b.on && a.part != null && b.part != null && a.part.kind == Part.Kind.TEXT
                                        && (b.part.kind == Part.Kind.TEXT || b.part.kind == Part.Kind.CONTROL);
                                if (both && a.box.x < b.box.x + b.box.w && b.box.x < a.box.x + a.box.w && a.box.y < b.box.y + b.box.h
                                        && b.box.y < a.box.y + a.box.h) {
                                    throw new AssertionError(a.part.id + " " + a.box + " is over " + b.part.id + " " + b.box + " on "
                                            + e.name + " in " + lang + " at " + screen[0]);
                                }
                            }
                        }
                    }
                }
            }
        }
        c.language = "da";
        Sheet.watch = null;
        check(true, "in the standard look nothing is on top of anything else, in both languages, on three sizes of screen");
    }

    private static void words() {
        Layout l = new Layout();
        Place title = l.get(Part.BOT_NAME);
        title.text = "{tid} | {navn} {hvad}";
        title.size = 200;
        l.put(Part.BOT_NAME, title);
        Place own = new Place(Place.Side.RIGHT, 8, Place.Edge.TOP, 10, 0, 0);
        own.text = "laver: {status}";
        own.rgb = 0x123456;
        l.add(new Layout.Own(Surface.BOT, Part.Kind.TEXT, own));
        use(l);
        Log log = new Log();
        List<BotHud.Row> rows = Arrays.asList(new BotHud.Row("Auto Mine", "42 min", "graver"));
        int w = BotHud.size(log, rows)[0];
        BotHud.draw(log, rows, 0, 0);
        check(log.all.contains("times 2.0") && log.all.stream().anyMatch(s -> s.startsWith("text 42 min | Auto Mine {hvad} 8,5 "))
                && log.all.stream().anyMatch(s -> s.startsWith("text laver: graver " + (w - 8 - 13 * 6) + ",15 FF123456")),
                "a text can be written anew, made larger, and one of your own put in: " + log.all);
        check(w >= 8 + 25 * 12 + 14 + 36 + 8, "and the box makes room for it");
        l = new Layout();
        l.put(Part.BUBBLES, new Place(Place.Side.LEFT, 8, Place.Edge.TOP, 8, 0, 0));
        use(l);
        Bubbles b = new Bubbles();
        b.say("Auto Mine: til.", time);
        log = new Log();
        for (int i = 0; i < 8; i++) {
            log.all.clear();
            b.draw(log, 427, 240, 232, time += 60);
        }
        check(log.all.stream().anyMatch(s -> s.startsWith("text Auto Mine 16,13 ")), "the bubbles can be in the other corner: " + log.all);
        check(b.click(20, 15, time) == b.click(20, 15, time), "and a click there is no trouble");
    }

    /** Something to look at. */
    private static void pictures(File out) throws Exception {
        out.mkdirs();
        // The list on the right, the top at the bottom, larger titles, a text of one's own.
        Layout l = new Layout();
        l.put(Part.HEAD, new Place(Place.Side.FILL, 0, Place.Edge.BOTTOM, 0, 0, 24));
        l.put(Part.HEAD_LINE, new Place(Place.Side.FILL, 1, Place.Edge.BOTTOM, 24, 1, 1));
        l.put(Part.LIST, new Place(Place.Side.RIGHT, 0, Place.Edge.FILL, 1, 112, 25));
        l.put(Part.LIST_LINE, new Place(Place.Side.RIGHT, 112, Place.Edge.FILL, 1, 1, 25));
        l.put(Part.PAGE, new Place(Place.Side.FILL, 10, Place.Edge.FILL, 1, 123, 25));
        Place t = l.get(Part.PAGE_TITLE);
        t.size = 150;
        t.y = 6;
        t.rgb = 0xE7B3C4;
        l.put(Part.PAGE_TITLE, t);
        l.put(Part.LIST_SWITCH, new Place(Place.Side.LEFT, 5, Place.Edge.TOP, 4, 16, 9));
        l.put(Part.LIST_NAME, new Place(Place.Side.FILL, 27, Place.Edge.TOP, 5, 4, 0));
        Place mine = new Place(Place.Side.MIDDLE, 0, Place.Edge.TOP, 9, 0, 0);
        mine.text = "Ottos menu";
        mine.rgb = 0xE7B3C4;
        l.add(new Layout.Own(Surface.PAGE, Part.Kind.TEXT, mine));
        save(l, new File(out, "1-omvendt.png"), "Auto Mine", "Gravning");
        // The list on top, in columns.
        l = new Layout();
        l.put(Size.WINDOW_H, 260);
        l.put(Part.LIST, new Place(Place.Side.FILL, 0, Place.Edge.TOP, 25, 0, 62));
        l.put(Part.LIST_LINE, new Place(Place.Side.FILL, 1, Place.Edge.TOP, 87, 1, 1));
        l.put(Part.PAGE, new Place(Place.Side.FILL, 14, Place.Edge.FILL, 88, 14, 1));
        save(l, new File(out, "2-liste-oeverst.png"), "Auto Mine", "Mine");
        use(new Layout());
    }

    private static void save(Layout l, File to, String name, String tab) throws Exception {
        use(l);
        HubUi ui = new HubUi(() -> { });
        ui.open(name, tab);
        HubPreview.Picture p = null;
        for (int i = 0; i < 6; i++) {
            p = new HubPreview.Picture(427, 280);
            p.world();
            ui.draw(p, 427, 280, 0, 0, time += 200);
        }
        Bubbles b = new Bubbles();
        b.say("Auto Mine: til.", time);
        p.save(to, 3);
    }

    public static void main(String[] args) throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("layout").toFile();
        CelleConfig c = new CelleConfig(new File(dir, "cellescanner.cfg"));
        c.migrateMineProfiles();
        c.applyFirstRun();
        c.riskSeen = true;
        c.antiAfkEnabled = true;
        c.bandeMembers.addAll(Arrays.asList("Mads", "Freja_01"));
        MassiveOsFreakyAddons.config = c;
        boxes();
        file();
        parts();
        clicks(c);
        words();
        apart(c);
        pictures(new File(args.length > 0 ? args[0] : "build/layout-test"));
        wild();
        use(new Layout());
        System.out.println("layout: all good");
    }
}
