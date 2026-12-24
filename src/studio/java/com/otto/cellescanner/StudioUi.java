package com.otto.cellescanner;

import org.lwjgl.input.Keyboard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Theme Studio: surfaces and layers on the left, the canvas in the middle and
 * what can be changed on the right. It knows nothing of the game, so the tests
 * can press everything in it. The Studio itself is always drawn in the standard
 * look, so a theme that has gone wrong can be put right in here.
 */
final class StudioUi {

    /** What needs the game. */
    /** Draws what has depth, as fast as the game draws the rest. */
    interface Scene {
        void world(Box v, WorldView w, Theme t, Mark chosen);

        void sky(Box v, Sky s, int time, float yaw, float pitch);

        void cube(Box v, Img[] faces, float yaw, float pitch, int behind);
    }

    interface Host {
        void close();

        /** Null where there is no graphics card. Then it is worked out a pixel at a time. */
        default Scene scene() {
            return null;
        }


        /** Shows the theme for real. */
        void tryOut(Surface s);

        /** What there is in the game that is called something with this in it. */
        List<Thing> things(String search);

        /** A file somebody chooses, or null. It waits, and is not called on the game's own thread. */
        java.io.File file() throws Exception;

        /** What has been copied, if it is a picture. The same goes for this one. */
        Film copied() throws Exception;

        /** Shows a folder, or a file where it is. */
        void folder(java.io.File f);

        /** Blocks and items by what they are called, each with its key. */
        default List<Thing> textures(String search) {
            return Collections.emptyList();
        }

        /** Lets somebody click a block in the world, and comes back with what its sides are called. */
        default void point(Consumer<List<String>> then) {
        }

        /** Lets somebody click anything in the game, and comes back on that. */
        default void point() {
        }

        /** How many blocks are shown coarser than their picture. */
        default int coarse() {
            return 0;
        }

        default void sharpen() {
        }

        /** The same as file(), for a sound or for letters. */
        default java.io.File file(Extras.Kind k) throws Exception {
            return null;
        }

        /** Lets somebody hear what the theme in use has for this. */
        default void play(Feel.Use u) {
        }
    }

    /** Something from the game, as it looks in a slot. */
    static final class Thing {
        final String name;
        final Img look;
        /** "blocks/stone", for one that is asked for by that. */
        final String key;

        Thing(String name, Img look, String key) {
            this.name = name;
            this.look = look;
            this.key = key;
        }

        Thing(String name, Img look) {
            this(name, look, null);
        }
    }

    /** One of the mod's parts, or one of the user's own by its number on the surface. */
    static final class Pick {
        final Surface on;
        final Part part;
        final int own;

        Pick(Part part) {
            this(part.surface, part, -1);
        }

        Pick(Surface on, int own) {
            this(on, null, own);
        }

        private Pick(Surface on, Part part, int own) {
            this.on = on;
            this.part = part;
            this.own = own;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Pick && on == ((Pick) o).on && part == ((Pick) o).part && own == ((Pick) o).own;
        }

        @Override
        public int hashCode() {
            return on.hashCode() * 31 + (part == null ? own : part.hashCode());
        }
    }

    /** The mouse button is down on something. */
    abstract static class Hold {
        /** The canvas must not find a new size while this goes on. */
        boolean canvas;
        /** Follows the mouse in every picture, and not only when the game looks at it, 20 times a second. */
        boolean smooth = true;

        abstract void move(int mx, int my);

        void drop() { }
    }

    interface Press {
        void at(int mx, int my);
    }

    private static final class Spot {
        final Box box;
        final Press press;

        Spot(Box box, Press press) {
            this.box = box;
            this.press = press;
        }
    }

    /** What is being written. */
    private static final class Typing {
        String id, text;
        int caret, max;
        Consumer<String> live;
        Runnable done, undo;
    }

    /** A colour being chosen. */
    static final class Picker {
        String title;
        java.util.function.IntSupplier get;
        IntConsumer set;
        Runnable reset;
        boolean alpha, none;
        /** It is not in the theme, so there is nothing to save or undo. */
        boolean quiet;
        /** What it looks like when none is chosen. */
        int without;
        float hue, sat, val;
        int last = 1;
    }

    private static final Theme PLAIN = new Theme("Standard");
    /** From this width there is room for a panel on each side. */
    static final int WIDE = 560;
    static final int LINE = 15;
    private static final int TOP = 20, FOOT = 16, LEFT_W = 122, RIGHT_W = 158, STEPS = 100;
    private static final String[] SIDES = {"Venstre", "Midten", "Højre", "Fyld"}, EDGES = {"Toppen", "Midten", "Bunden", "Fyld"};
    private static final ThemeKey[] SIMPLE = {ThemeKey.ACCENT, ThemeKey.WINDOW, ThemeKey.TEXT};
    private static final String[] TABS = {"Flader", "Lag", "Ret"};

    private final Host host;
    private final StudioScenes scenes;
    private final Motion motion = new Motion();
    private final List<Spot> spots = new ArrayList<Spot>();

    /** What is on the canvas. The store has the same, or is about to. */
    private Theme work = new Theme("Standard");
    private final Deque<Theme> undo = new ArrayDeque<Theme>(), redo = new ArrayDeque<Theme>();
    private String lastStep;
    private long lastStepAt;

    Surface surface = Surface.BUBBLE;
    Pick picked;
    /** Which of the rows that look the same was clicked. */
    private int instance;
    private Pick over;
    private final Set<Pick> locked = new HashSet<Pick>();
    private final Map<Part, Integer> order = new EnumMap<Part, Integer>(Part.class);

    private HubCanvas c;
    private int w, h, mx, my;
    private long now;
    private float pixel = 1f;
    private Box clip;
    private Hold hold;
    private boolean free;
    private Typing typing;
    private Picker picker;
    private boolean menu, all;
    private long sureUntil;
    private final Set<String> openGroups = new HashSet<String>();
    private int tab;

    final SkyPage sky = new SkyPage(this);
    final WorldPage world = new WorldPage(this);
    final GamePage game = new GamePage(this);
    final FeelPage feel = new FeelPage(this);
    /** The icon that is being drawn, in place of the canvas. */
    IconEditor editor;
    /** All the icons, to choose one to draw. */
    private boolean gallery;
    /** The page the theme is shared from, what is left out, and the file when there is one. */
    private boolean sharing;
    /** The six to start from are shown. */
    private boolean choosing;
    /** How it is done. */
    private boolean helping;
    private final Set<ThemeFile.Piece> without = java.util.EnumSet.noneOf(ThemeFile.Piece.class);
    private java.io.File shared;
    private volatile boolean packing;
    /** What has been fetched outside the game, to be taken in on its own thread. */
    private final Queue<Runnable> inbox = new ConcurrentLinkedQueue<Runnable>();
    /** Said at the bottom for a while. */
    private String note;
    private long noteUntil;
    private volatile boolean fetching;

    private int mode, zoomBy, panX, panY;
    private ZoomCanvas zoom;
    Box view = new Box(0, 0, 1, 1);
    private Box stage = new Box(0, 0, 1, 1);
    private List<Sheet.Seen> seen = Collections.emptyList();
    private Layout.Own[][] seenOwn = new Layout.Own[Surface.values().length][0];
    /** The lines something being moved has caught on to, on the canvas. */
    private Integer lineX, lineY;

    private final Map<String, Integer> scroll = new HashMap<String, Integer>(), tall = new HashMap<String, Integer>();
    private final Map<String, int[]> topWords = new HashMap<String, int[]>();
    private final Map<String, Box> panels = new HashMap<String, Box>();
    private int px, py, pw;

    StudioUi(Host host, StudioScenes.Armour armour) {
        this.host = host;
        this.scenes = new StudioScenes(armour);
    }

    /** Takes the theme that is in use. */
    void opened() {
        work = ThemeStore.now().copy(ThemeStore.now().name);
        undo.clear();
        redo.clear();
        lastStep = null;
        hold = null;
        typing = null;
        picker = null;
        menu = false;
        editor = null;
        gallery = false;
        sharing = false;
        choosing = false;
        helping = false;
        shared = null;
        locked.removeIf(p -> p.part == null);
        keepPick();
    }

    /** Before it goes away: what was being written is kept. */
    void closed() {
        stopTyping(true);
        if (hold != null) {
            hold.drop();
            hold = null;
        }
        ThemeStore.now().use();
    }

    Theme theme() {
        return work;
    }

    // ------------------------------------------------------------ changing the theme

    /** Before a change. Changes of the same kind right after each other are one step. */
    void step(String what) {
        if (what == null || !what.equals(lastStep) || now - lastStepAt > 900) {
            undo.push(work.copy(""));
            if (undo.size() > STEPS) {
                undo.removeLast();
            }
        }
        redo.clear();
        lastStep = what;
        lastStepAt = now;
    }

    private void show() {
        ThemeStore.put(work, false);
    }

    void save() {
        ThemeStore.put(work, true);
    }

    boolean undo() {
        return back(undo, redo);
    }

    boolean redo() {
        return back(redo, undo);
    }

    private boolean back(Deque<Theme> from, Deque<Theme> to) {
        stopTyping(true);
        if (from.isEmpty()) {
            return false;
        }
        to.push(work.copy(""));
        work.become(from.pop());
        lastStep = null;
        save();
        keepPick();
        if (editor != null && editor.id.startsWith(IconEditor.OWN) && !work.icons.containsKey(editor.id)) {
            editor = null;
        }
        return true;
    }

    /** Shows this and nothing else: a part of a surface, or something of the user's own on it, or a block, or only the surface. */
    void at(Surface s, Part part, int own, String key) {
        pick(null);
        picker = null;
        go(s);
        if (part != null) {
            pick(new Pick(part));
        } else if (own >= 0) {
            pick(new Pick(s, own));
        } else if (s == Surface.PLAYING) {
            game.part(key);
        } else if (key != null) {
            game.choose(key);
        }
        keepPick();
        tab = 2;
    }

    private void keepPick() {
        if (picked != null && picked.part == null && picked.own >= work.layout.on(picked.on).size()) {
            picked = null;
            picker = null;
        }
    }

    private Place place(Pick p) {
        return p.part != null ? work.layout.get(p.part) : work.layout.on(p.on).get(p.own).place.copy();
    }

    private Part.Kind kind(Pick p) {
        return p.part != null ? p.part.kind : work.layout.on(p.on).get(p.own).kind;
    }

    private void put(Pick p, Place at) {
        if (p.part != null) {
            work.layout.put(p.part, at);
        } else {
            work.layout.put(work.layout.on(p.on).get(p.own), at);
        }
    }

    private String name(Pick p) {
        if (p.part != null) {
            return StudioNames.of(p.part);
        }
        Place at = place(p);
        Part.Kind k = kind(p);
        if (k == Part.Kind.ICON) {
            return IconEditor.title(own(p).icon);
        }
        return k == Part.Kind.PICTURE ? Lang.t("Eget billede") : k == Part.Kind.BOX ? Lang.t("Egen boks") : at.text == null || at.text.trim().isEmpty() ? Lang.t("Egen tekst") : at.text;
    }

    private Layout.Own own(Pick p) {
        return work.layout.on(p.on).get(p.own);
    }

    void pick(Pick p) {
        gallery = false;
        sharing = false;
        choosing = false;
        helping = false;
        if (p == null ? picked == null : p.equals(picked)) {
            return;
        }
        stopTyping(true);
        picked = p;
        picker = null;
        instance = 0;
        if (p != null) {
            go(p.on);
            tab = 2;
        }
    }

    /** What is chosen is to be changed: that is what is shown, where there is only room for one thing. */
    void settingsTab() {
        tab = 2;
    }

    void go(Surface s) {
        if (StudioScenes.stage(s) != StudioScenes.stage(surface)) {
            zoomBy = panX = panY = 0;
        }
        if (s != surface) {
            surface = s;
            order.clear();
        }
        if (picked != null && picked.on != s) {
            stopTyping(true);
            picked = null;
            picker = null;
        }
    }

    private void add(Part.Kind kind) {
        stopTyping(true);
        Box on = canvasBox();
        Place p = new Place(Place.Side.LEFT, Math.max(0, on.w / 2 - 15), Place.Edge.TOP, Math.max(0, on.h / 2 - 4),
                kind == Part.Kind.BOX ? 30 : 0, kind == Part.Kind.BOX ? 6 : 0);
        p.text = kind == Part.Kind.TEXT ? Lang.t("Ny tekst") : null;
        addOwn(new Layout.Own(surface, kind, p));
        if (picked != null && kind == Part.Kind.TEXT) {
            typeText();
        }
    }

    /** What is being looked at, that something new is put in the middle of. */
    private Box canvasBox() {
        for (Sheet.Seen s : seen) {
            if (surface(s) == surface) {
                return s.on;
            }
        }
        return stage;
    }

    // ------------------------------------------------------------ pictures and icons

    /** Somebody chooses a picture, and this is what is done with it. */
    void want(Consumer<Film> then) {
        want(2048, then);
    }

    /** @param side no use for more pixels than this along a side */
    void want(int side, Consumer<Film> then) {
        fetch(() -> {
            java.io.File f = host.file();
            return f == null ? null : Photo.read(f, side);
        }, null, then);
    }

    java.io.File file(Extras.Kind k) throws Exception {
        return host.file(k);
    }

    void play(Feel.Use u) {
        host.play(u);
    }

    /** A sound or letters from a file: looked through, kept, and handed over by the name it got. */
    void extra(java.util.concurrent.Callable<java.io.File> from, Extras.Kind k, Consumer<String> then) {
        fetch(() -> {
            java.io.File f = from.call();
            return f == null ? null : Extras.add(k, f);
        }, null, then, "Kan ikke læse filen.");
    }

    private void fetch(java.util.concurrent.Callable<Film> from, String none, Consumer<Film> then) {
        fetch(from, none, then, "Kan ikke læse billedet.");
    }

    private <T> void fetch(java.util.concurrent.Callable<T> from, String none, Consumer<T> then, String wrong) {
        stopTyping(true);
        if (fetching) {
            return;
        }
        fetching = true;
        String theme = ThemeStore.current();
        IconEditor drawing = editor;
        Thread t = new Thread(() -> {
            try {
                T f = from.call();
                inbox.add(() -> {
                    if (f == null) {
                        say(none);
                    } else if (theme.equals(ThemeStore.current()) && drawing == editor) { // else it was meant for something else
                        then.accept(f);
                    }
                });
            } catch (Throwable e) { // also when there is no memory for it
                System.err.println("[Theme Studio] Picture not read: " + e);
                String why = e.getMessage();
                inbox.add(() -> say("Filen er for stor.".equals(why) || e instanceof OutOfMemoryError ? "Filen er for stor." : e instanceof ThemeFile.Bad ? why : wrong));
            } finally {
                fetching = false;
            }
        }, "Massiveo-Photo");
        t.setDaemon(true);
        t.start();
    }

    void say(String danish) {
        note = danish;
        noteUntil = now + 5000;
    }

    boolean fetching() {
        return fetching || !inbox.isEmpty();
    }

    String note() {
        return now < noteUntil ? note : null;
    }

    /** Ctrl+V with a picture: into what is chosen, if it can have one, and otherwise as something new. */
    private void paste() {
        Pick p = picked;
        fetch(host::copied, "Du har ikke kopieret et billede.", f -> {
            if (editor != null) {
                editor.photo(f.frames[0]);
            } else if (gamePage()) {
                if (!game.pasted(surface, f)) {
                    say("Vælg først noget, der kan have et billede.");
                }
            } else if (feelPage()) {
                if (!feel.pasted(surface, f)) {
                    say("Vælg først noget, der kan have et billede.");
                }
            } else if (surface == Surface.SKY) {
                sky.pasted(f);
            } else if (surface == Surface.WORLD) {
                if (!world.pasted(f)) {
                    say("Vælg først noget, der kan have et billede.");
                }
            } else if (p != null && p.part != null && p.part.canCover()) {
                cover(p.part, f);
            } else if (p != null && p.equals(picked) && kind(p) == Part.Kind.PICTURE) {
                replace(p, f);
            } else {
                addPicture(f);
            }
        });
    }

    void cover(Part p, Film f) {
        step(null);
        Cover was = work.layout.cover(p);
        String name = Pictures.add(f);
        work.layout.put(p, was == null ? new Cover(name).with(Cover.DIM, 40) : was.with(name));
        save();
    }

    private void replace(Pick p, Film f) {
        step(null);
        Layout.Own o = own(p);
        work.layout.put(o, new Layout.Own(o.on, o.kind, o.place, o.cover.with(Pictures.add(f)), null));
        save();
    }

    private void addPicture(Film f) {
        if (!onIt()) {
            return;
        }
        Box on = canvasBox();
        Img i = f.frames[0];
        float k = Math.min(1f, Math.min(on.w * 0.5f / i.w, on.h * 0.6f / i.h));
        int wide = Math.max(8, Math.round(i.w * k)), high = Math.max(8, Math.round(i.h * k));
        addOwn(new Layout.Own(surface, Part.Kind.PICTURE, new Place(Place.Side.LEFT, Math.max(0, (on.w - wide) / 2), Place.Edge.TOP,
                Math.max(0, (on.h - high) / 2), wide, high), new Cover(Pictures.add(f)), null));
    }

    /** Whether something can be put on it. */
    private boolean onIt() {
        return surface != Surface.SCREEN && surface.holds();
    }

    /** One more icon of somebody's own, to be drawn right away. */
    private void addIcon() {
        stopTyping(true);
        int n = 1;
        while (work.icons.containsKey(IconEditor.OWN + n)) {
            n++;
        }
        String id = IconEditor.OWN + n;
        Box on = canvasBox();
        Theme before = work.copy("");
        Layout.Own o = new Layout.Own(surface, Part.Kind.ICON, new Place(Place.Side.LEFT, Math.max(0, on.w / 2 - 8), Place.Edge.TOP,
                Math.max(0, on.h / 2 - 8), 16, 16), null, id);
        work.icon(id, IconEditor.from("hjerter", work));
        if (work.icons.containsKey(id) && work.layout.add(o)) {
            undo.push(before);
            redo.clear();
            lastStep = null;
            save();
            pick(new Pick(o.on, work.layout.on(o.on).size() - 1));
            edit(id);
            editor.starting = true;
        } else {
            work.become(before);
        }
    }

    void deleteIcon(String id) {
        step(null);
        work.icon(id, null);
        for (Layout.Own o : work.layout.own()) {
            if (id.equals(o.icon)) {
                work.layout.remove(o);
            }
        }
        locked.removeIf(p -> p.part == null);
        picked = null;
        picker = null;
        save();
        edit(null);
    }

    /** @param id null to go back to the canvas */
    void edit(String id) {
        stopTyping(true);
        menu = false;
        editor = id == null ? null : new IconEditor(this, id, false);
        tab = 2;
    }

    /** One of the game's own pictures. */
    void draw(String key) {
        stopTyping(true);
        menu = false;
        editor = new IconEditor(this, key, true);
        tab = 2;
    }

    /** Whether it is one of those that are the game's own. */
    private boolean gamePage() {
        return surface.ordinal() >= Surface.BLOCKS.ordinal() && surface.ordinal() <= Surface.HAND.ordinal();
    }

    /** Or one of those of how it feels. */
    private boolean feelPage() {
        return surface.ordinal() >= Surface.FONT.ordinal() && surface.ordinal() <= Surface.FALLS.ordinal();
    }

    long time() {
        return MassiveOsFreakyAddons.config.hubMotion ? now : 0L;
    }

    void closePicker() {
        picker = null;
    }

    List<Thing> textures(String search) {
        if (!search.equals(texturesFor)) {
            texturesFor = search;
            textures = host.textures(search.trim().toLowerCase());
        }
        return textures;
    }

    private String texturesFor;
    private List<Thing> textures = Collections.emptyList();

    void point() {
        stopTyping(true);
        host.point(game::aimed);
    }

    int coarse() {
        return host.coarse();
    }

    void sharpen() {
        save();
        host.sharpen();
    }

    void folder(java.io.File f) {
        host.folder(f);
    }

    /** The parts that are icons for the features. They come and go together. */
    private static final Part[] ICONS = {Part.LIST_ICON, Part.PAGE_ICON, Part.BUBBLE_ICON, Part.BOT_ICON};
    /** How much wider the list is made for them, and the window with it. */
    private static final int ASIDE = 16;

    private boolean iconsOn() {
        return work.layout.get(Part.LIST_ICON).shown;
    }

    private void iconsOn(boolean on) {
        step(null);
        for (Part p : ICONS) {
            Place at = work.layout.get(p);
            at.shown = on;
            work.layout.put(p, at);
        }
        Part[] beside = {Part.LIST, Part.LIST_LINE, Part.PAGE};
        boolean as = true; // only where nobody has moved it
        for (Part p : beside) {
            as &= work.layout.get(p).equals(on ? p.standard() : wider(p));
        }
        int wide = Size.WINDOW_W.standard + (on ? 0 : ASIDE);
        if (as && work.layout.get(Size.WINDOW_W) == wide) {
            for (Part p : beside) {
                work.layout.put(p, on ? wider(p) : p.standard());
            }
            work.layout.put(Size.WINDOW_W, Size.WINDOW_W.standard + (on ? ASIDE : 0));
        }
        save();
    }

    private static Place wider(Part p) {
        Place at = p.standard();
        if (p == Part.LIST) {
            at.w += ASIDE;
        } else {
            at.x += ASIDE;
        }
        return at;
    }

    private void themeFrom(Film f) {
        step(null);
        Palette.into(work, f);
        save();
        go(Surface.WINDOW);
    }

    private long looked;
    private String lookedIn;
    private List<java.io.File> loose = Collections.emptyList();

    /** Pictures somebody has put in the folder of the theme themselves. */
    private List<java.io.File> loose() {
        java.io.File dir = ThemeStore.folder();
        String in = String.valueOf(dir);
        if (now - looked > 2000 || !in.equals(lookedIn)) {
            looked = now;
            lookedIn = in;
            java.io.File[] all = dir == null ? null : dir.listFiles((d, n) -> n.toLowerCase().matches(".+\\.(png|jpe?g|gif|bmp|heic|webp)"));
            loose = all == null ? Collections.<java.io.File>emptyList() : java.util.Arrays.asList(all);
        }
        return loose;
    }

    private void addOwn(Layout.Own o) {
        Theme before = work.copy("");
        if (work.layout.add(o)) {
            undo.push(before);
            redo.clear();
            lastStep = null;
            save();
            pick(new Pick(o.on, work.layout.on(o.on).size() - 1));
        }
    }

    private void copyOwn() {
        if (picked != null && picked.part == null) {
            addOwn(own(picked).at(place(picked).moved(6, 6)));
        }
    }

    /** One of the user's own goes away. One of the mod's is hidden, if it can be. */
    private void delete() {
        if (picked == null || picked.part != null && !picked.part.kind.canHide()) {
            return;
        }
        step(null);
        if (picked.part != null) {
            Place p = place(picked);
            p.shown = false;
            put(picked, p);
        } else {
            Layout.Own gone = work.layout.on(picked.on).get(picked.own);
            List<Layout.Own> all = work.layout.own();
            for (Layout.Own o : all) {
                work.layout.remove(o);
            }
            for (Layout.Own o : all) {
                if (o != gone) {
                    work.layout.add(o);
                }
            }
            Surface on = picked.on;
            locked.removeIf(p -> p.part == null && p.on == on);
            pick(null);
        }
        save();
    }

    /** A place that puts it exactly here, tied to what it was tied to. @param sized the box has a new size too */
    static Place placed(Place was, Part.Kind kind, Box b, Box on, int dx, boolean sized) {
        Place p = was.copy();
        int left = b.x - on.x, right = on.w - left - b.w, over = b.y - on.y, under = on.h - over - b.h;
        if (sized && kind != Part.Kind.TEXT) {
            p.w = b.w;
            p.h = b.h;
        }
        switch (p.side) {
            case LEFT: p.x = left - dx; break;
            case RIGHT: p.x = right; break;
            case MIDDLE: p.x = left - (on.w - b.w) / 2; break;
            default: p.x = left - dx; p.w = right + dx;
        }
        switch (p.edge) {
            case TOP: p.y = over; break;
            case BOTTOM: p.y = under; break;
            case MIDDLE: p.y = over - (on.h - b.h) / 2; break;
            default: p.y = over; p.h = under;
        }
        return p.fit(kind);
    }

    /** Tied to another side, and still where it was. */
    private void tie(Place.Side side, Place.Edge edge) {
        Sheet.Seen s = seenPick();
        Place p = place(picked);
        if (s != null) {
            if (p.side == Place.Side.FILL && side != p.side) {
                p.w = s.box.w;
            }
            if (p.edge == Place.Edge.FILL && edge != p.edge) {
                p.h = s.box.h;
            }
        }
        p.side = side;
        p.edge = edge;
        step(null);
        put(picked, s == null ? p : placed(p, kind(picked), s.box, s.on, s.dx, false));
        save();
    }

    private void nudge(int dx, int dy) {
        Sheet.Seen s = seenPick();
        if (s == null || locked.contains(picked)) {
            return;
        }
        step("nudge" + picked.hashCode());
        Box b = inside(s, s.box.x + dx, s.box.y + dy);
        put(picked, placed(place(picked), kind(picked), b, s.on, s.dx, false));
        save();
    }

    /** Within its surface. A box that grows with what is on it has no end to the right and downward. */
    private Box inside(Sheet.Seen s, int x, int y) {
        Place p = place(picked);
        int maxX = StudioScenes.growsX(picked.on) && p.side == Place.Side.LEFT ? s.on.x + Place.FAR : s.on.x + s.on.w - s.box.w;
        int maxY = StudioScenes.growsY(picked.on) && p.edge == Place.Edge.TOP ? s.on.y + Place.FAR : s.on.y + s.on.h - s.box.h;
        return new Box(Math.max(s.on.x, Math.min(maxX, x)), Math.max(s.on.y, Math.min(maxY, y)), s.box.w, s.box.h);
    }

    // ------------------------------------------------------------ the layers

    private int natural(Pick p) {
        return p.part == null ? 1000 + p.own : order.containsKey(p.part) ? order.get(p.part) : 500;
    }

    private int compare(Pick a, Pick b) {
        int n = Integer.compare(natural(a), natural(b));
        return n != 0 || a.part == null || b.part == null ? n : Integer.compare(a.part.ordinal(), b.part.ordinal());
    }

    /** Everything on this surface, the one in front first. */
    List<Pick> layers() {
        List<Pick> l = new ArrayList<Pick>();
        for (Part p : Part.values()) {
            if (p.surface == surface) {
                l.add(new Pick(p));
            }
        }
        for (int i = 0; i < work.layout.on(surface).size(); i++) {
            l.add(new Pick(surface, i));
        }
        l.sort((a, b) -> {
            int n = Integer.compare(place(b).layer, place(a).layer);
            return n != 0 ? n : compare(b, a);
        });
        return l;
    }

    /** Puts one in front of or behind others: its place in the list {@link #layers()} gives. */
    void moveLayer(Pick p, int to) {
        List<Pick> l = layers();
        int from = l.indexOf(p);
        to = Math.max(0, Math.min(l.size() - 1, to));
        if (from < 0 || from == to) {
            return;
        }
        l.remove(from);
        l.add(to, p);
        step(null);
        Collections.reverse(l);
        int layer = 0;
        Pick before = null;
        for (Pick one : l) { // numbers only where the order is not what it would have been
            if (before != null && compare(one, before) < 0) {
                layer++;
            }
            Place at = place(one);
            if (at.layer != layer) {
                at.layer = layer;
                put(one, at);
            }
            before = one;
        }
        save();
    }

    // ------------------------------------------------------------ for the tests

    Pick at(int x, int y) {
        Sheet.Seen s = hit(x, y);
        return s == null ? null : pickOf(s);
    }

    private Sheet.Seen first(Pick p) {
        for (Sheet.Seen s : seen) {
            if (p.equals(pickOf(s))) {
                return s;
            }
        }
        return null;
    }

    Box boxOf(Pick p) {
        Sheet.Seen s = first(p);
        return s == null ? null : s.box;
    }

    Box onOf(Pick p) {
        return first(p).on;
    }

    /** Where it is on the screen. */
    Box outOf(Pick p) {
        return zoom.out(first(p).box);
    }

    /** Where this word at the top was drawn. */
    int[] word(String s) {
        return topWords.get(s);
    }

    float zoomed() {
        return zoom.k;
    }

    List<Sheet.Seen> seenNow() {
        return seen;
    }

    void tieTo(Place.Side side, Place.Edge edge) {
        tie(side, edge);
    }

    void lock(Pick p) {
        locked.add(p);
    }

    void mode(int mode) {
        this.mode = mode;
    }

    // ------------------------------------------------------------ mouse and keys

    boolean click(int x, int y, boolean twice) {
        mx = x;
        my = y;
        if (hold != null) {
            return false;
        }
        for (int i = spots.size() - 1; i >= 0; i--) {
            Spot s = spots.get(i);
            if (s.box.has(x, y)) {
                s.press.at(x, y);
                if (twice && s.box == view && picked != null) {
                    Sheet.Seen here = seenPick();
                    if (kind(picked) == Part.Kind.TEXT) {
                        hold = null;
                        typeText();
                    } else if (here != null && here.icon != null) {
                        hold = null;
                        edit(here.icon);
                    }
                }
                return s.box != view;
            }
        }
        stopTyping(true);
        menu = false;
        return false;
    }

    /** @param free do not catch on to anything */
    void drag(int x, int y, boolean free) {
        mx = x;
        my = y;
        this.free = free;
        if (hold != null) {
            hold.move(x, y);
        }
    }

    /** Where the mouse is right now, for each picture while the button is down. */
    void follow(int x, int y, boolean free) {
        if (hold != null && hold.smooth) {
            drag(x, y, free);
        }
    }

    /** Whether things move softly, and the time they go by. */
    boolean soft() {
        return MassiveOsFreakyAddons.config.hubMotion;
    }

    long clock() {
        return now;
    }

    Scene scene() {
        return host.scene();
    }

    void release(int x, int y) {
        if (hold != null) {
            Hold h = hold;
            hold = null;
            h.drop();
            lineX = lineY = null;
        }
    }

    boolean busy() {
        return hold != null;
    }

    void wheel(int x, int y, int n) {
        if (hold != null) {
            return;
        }
        for (Map.Entry<String, Box> e : panels.entrySet()) {
            if (e.getValue().has(x, y)) {
                scroll.put(e.getKey(), of(scroll, e.getKey()) - n * LINE * 2);
                return;
            }
        }
        if (editor == null && surface == Surface.WORLD && view.has(x, y)) {
            world.zoom(n);
        } else if (editor == null && surface.holds() && view.has(x, y)) {
            zoomBy = Math.max(-8, Math.min(12, zoomBy + n));
        }
    }

    boolean key(char ch, int key, boolean ctrl, boolean shift, String paste) {
        if (hold != null) {
            return true;
        }
        if (ctrl && (key == Keyboard.KEY_Z || key == Keyboard.KEY_Y)) {
            if (key == Keyboard.KEY_Y || shift) {
                redo();
            } else {
                undo();
            }
            return true;
        }
        if (typing != null) {
            write(ch, key, paste);
            return true;
        }
        if (paste != null) {
            paste();
            return true;
        }
        if (editor != null) {
            return editor.key(ch, key, ctrl);
        }
        if (key == Keyboard.KEY_ESCAPE) {
            Runnable up = up();
            if (menu) {
                menu = false;
            } else if (up != null) {
                up.run();
            } else {
                return false;
            }
            return true;
        }
        if (picked == null) {
            return false;
        }
        int far = shift ? 10 : 1;
        switch (key) {
            case Keyboard.KEY_LEFT: nudge(-far, 0); return true;
            case Keyboard.KEY_RIGHT: nudge(far, 0); return true;
            case Keyboard.KEY_UP: nudge(0, -far); return true;
            case Keyboard.KEY_DOWN: nudge(0, far); return true;
            case Keyboard.KEY_DELETE:
            case Keyboard.KEY_BACK: delete(); return true;
            case Keyboard.KEY_D:
                if (ctrl) {
                    copyOwn();
                }
                return ctrl;
            case Keyboard.KEY_RETURN:
                if (kind(picked) == Part.Kind.TEXT) {
                    typeText();
                }
                return true;
            default: return false;
        }
    }

    private void type(String id, String text, int max, Consumer<String> live, Runnable done, Runnable undo) {
        stopTyping(true);
        typing = new Typing();
        typing.id = id;
        typing.text = text;
        typing.caret = text.length();
        typing.max = max;
        typing.live = live;
        typing.done = done;
        typing.undo = undo;
    }

    void stopTyping(boolean keep) {
        Typing t = typing;
        typing = null;
        if (t != null) {
            (keep ? t.done : t.undo).run();
        }
    }

    private void write(char ch, int key, String paste) {
        Typing t = typing;
        String was = t.text;
        switch (key) {
            case Keyboard.KEY_ESCAPE: stopTyping(false); return;
            case Keyboard.KEY_RETURN:
            case Keyboard.KEY_NUMPADENTER: stopTyping(true); return;
            case Keyboard.KEY_LEFT: t.caret = Math.max(0, t.caret - 1); return;
            case Keyboard.KEY_RIGHT: t.caret = Math.min(t.text.length(), t.caret + 1); return;
            case Keyboard.KEY_HOME: t.caret = 0; return;
            case Keyboard.KEY_END: t.caret = t.text.length(); return;
            case Keyboard.KEY_BACK:
                if (t.caret > 0) {
                    t.text = was.substring(0, t.caret - 1) + was.substring(t.caret);
                    t.caret--;
                }
                break;
            case Keyboard.KEY_DELETE:
                if (t.caret < was.length()) {
                    t.text = was.substring(0, t.caret) + was.substring(t.caret + 1);
                }
                break;
            default:
                insert(paste != null ? paste : ch >= ' ' && ch != 127 ? String.valueOf(ch) : "");
        }
        if (!t.text.equals(was)) {
            t.live.accept(t.text);
        }
    }

    private void insert(String s) {
        Typing t = typing;
        s = Place.clean(s);
        s = s.substring(0, Math.max(0, Math.min(s.length(), t.max - t.text.length())));
        t.text = t.text.substring(0, t.caret) + s + t.text.substring(t.caret);
        t.caret += s.length();
    }

    /** Writes in the chosen text itself. Empty gives the mod's own back. */
    private void typeText() {
        Pick p = picked;
        Theme before = work.copy("");
        String template = p.part == null ? "" : StudioNames.template(p.part);
        if (template == null) {
            return;
        }
        Place was = place(p);
        type("text", was.text == null ? template : was.text, Place.MAX_TEXT, s -> {
            Place at = place(p);
            at.text = p.part != null && (s.trim().isEmpty() || s.equals(template)) ? null : s;
            put(p, at);
            show();
        }, () -> {
            if (!work.sameLook(before)) {
                undo.push(before);
                redo.clear();
                lastStep = null;
                save();
            }
        }, () -> {
            put(p, was);
            show();
        });
    }

    // ------------------------------------------------------------ drawing

    void draw(HubCanvas c, int w, int h, int mx, int my, long time, float pixel) {
        this.c = c;
        this.w = w;
        this.h = h;
        this.mx = mx;
        this.my = my;
        this.now = time;
        this.pixel = pixel;
        for (Runnable r = inbox.poll(); r != null; r = inbox.poll()) {
            r.run();
        }
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        spots.clear();
        panels.clear();
        Pick wasOver = over;
        over = null;
        clip = new Box(0, 0, w, h);
        try {
            PLAIN.use();
            motion.frame(time, cfg.hubMotion);
            boolean wide = w >= WIDE;
            int side = Math.min(RIGHT_W, w * 2 / 5);
            Box v = new Box(wide ? LEFT_W : 0, TOP, w - (wide ? LEFT_W : 0) - side, h - TOP - FOOT);
            if (editor != null) {
                drawing(v);
            } else if (surface == Surface.SKY) {
                outside(v);
            } else if (surface == Surface.WORLD) {
                world(v);
            } else if (feelPage()) {
                view = v;
                seen = Collections.emptyList();
                c.rect(v.x, v.y, v.w, v.h, behind());
                c.clip(v.x, v.y, v.w, v.h);
                clip = v;
                work.during(() -> feel.draw(c, surface, v));
                clip = new Box(0, 0, w, h);
                c.unclip();
            } else if (gamePage()) {
                view = v;
                seen = Collections.emptyList();
                c.clip(v.x, v.y, v.w, v.h);
                clip = v;
                game.draw(surface, v);
                clip = new Box(0, 0, w, h);
                c.unclip();
            } else {
                canvas(v, wasOver);
            }
            foot(new Box(v.x, h - FOOT, v.w, FOOT));
            back(0, 0, w, TOP);
            c.rect(0, TOP - 1, w, 1, line());
            if (wide) {
                back(0, TOP, LEFT_W - 1, h - TOP);
                c.rect(LEFT_W - 1, TOP, 1, h - TOP, line());
                if (editor != null) {
                    Box tools = titled("Værktøj", new Box(0, TOP, LEFT_W - 1, h - TOP), true);
                    begin("tools", tools);
                    editor.tools(false);
                    end("tools", tools);
                }
                int half = Math.min(TOP + 14 + Surface.values().length * 12 + 4, TOP + (h - TOP) * 11 / 20);
                if (editor == null) {
                    surfaces(new Box(0, TOP, LEFT_W - 1, half - TOP), true);
                    c.rect(0, half, LEFT_W - 1, 1, line());
                    layerList(new Box(0, half + 1, LEFT_W - 1, h - half - 1), true);
                }
            }
            Box right = new Box(w - side, TOP, side, h - TOP);
            back(right.x, right.y, right.w, right.h);
            c.rect(right.x, TOP, 1, right.h, line());
            right = new Box(right.x + 1, right.y, right.w - 1, right.h);
            if (!wide && editor == null) {
                int x = right.x + 7;
                for (int i = 0; i < TABS.length; i++) {
                    int n = i;
                    int wide1 = word(TABS[i], x, TOP + 5, tab == i ? text() : dim(), () -> tab = n);
                    if (tab == i) {
                        c.rect(x, TOP + 15, wide1, 1, accent());
                    }
                    x += wide1 + 10;
                }
                right = new Box(right.x, right.y + 16, right.w, right.h - 16);
            }
            Runnable up = wide || editor != null || tab == 2 ? up() : null;
            if (up != null) {
                right = goBack(right, up);
            }
            if (editor != null) {
                begin("icon", right);
                if (!wide && !editor.starting) {
                    editor.tools(true);
                }
                if (editor != null) {
                    editor.settings();
                }
                end("icon", right);
            } else if (!wide && tab == 0) {
                surfaces(right, false);
            } else if (!wide && tab == 1) {
                layerList(right, false);
            } else {
                properties(right);
            }
            top();
        } finally {
            Sheet.watch = null;
            ThemeStore.now().use(); // what is drawn after this is the game again
        }
    }

    /** One step back from what is on the right, or null when there is nowhere to go. Escape does the same. */
    private Runnable up() {
        return editor != null ? editor::up : picker != null ? () -> picker = null : picked != null ? () -> pick(null) : sharing ? () -> sharing = false
                : gallery ? () -> gallery = false : helping ? () -> helping = false : choosing ? () -> choosing = false : surface == Surface.WORLD ? world.up() : surface == Surface.BLOCKS ? game.up() : null;
    }

    /** Always in the same place, and it stays there when the rest is scrolled. What is left of the box comes back. */
    private Box goBack(Box b, Runnable up) {
        Box at = new Box(b.x, b.y, b.w, 18);
        c.rect(at.x, at.y, at.w, 17, over(at) ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
        for (int i = 0; i < 4; i++) {
            c.rect(at.x + 7 + i, at.y + 8 - i, 1, 1, text());
            c.rect(at.x + 7 + i, at.y + 8 + i, 1, 1, text());
        }
        c.text(Lang.t("Tilbage"), at.x + 16, at.y + 5, text());
        String key = "Esc";
        c.text(key, at.x + at.w - 7 - c.textWidth(key), at.y + 5, ThemeKey.TEXT_FAINT.get());
        button(at, up);
        return new Box(b.x, b.y + 18, b.w, b.h - 18);
    }

    private int text() {
        return ThemeKey.TEXT.get();
    }

    private int dim() {
        return ThemeKey.TEXT_DIM.get();
    }

    private int line() {
        return 0xFF000000 | ThemeKey.LINE.get();
    }

    private int accent() {
        return 0xFF000000 | Style.getAccentColor();
    }

    private void back(int x, int y, int w, int h) {
        c.rect(x, y, w, h, 0xFF000000 | ThemeKey.WINDOW.get());
    }

    private static int of(Map<String, Integer> m, String key) {
        Integer v = m.get(key);
        return v == null ? 0 : v;
    }

    boolean over(Box b) {
        return hold == null && b.has(mx, my) && clip.has(mx, my) && !(menu && menuBox().has(mx, my));
    }

    /** Something to press. What is scrolled out of sight cannot be. */
    void spot(Box b, Press press) {
        int x0 = Math.max(b.x, clip.x), y0 = Math.max(b.y, clip.y);
        int x1 = Math.min(b.x + b.w, clip.x + clip.w), y1 = Math.min(b.y + b.h, clip.y + clip.h);
        if (x1 > x0 && y1 > y0) {
            spots.add(new Spot(new Box(x0, y0, x1 - x0, y1 - y0), press));
        }
    }

    /** Something to press that ends what is being written first. */
    private void button(Box b, Runnable run) {
        spot(b, (x, y) -> {
            stopTyping(true);
            menu = false;
            run.run();
        });
    }

    /** A word to press. Says how wide it is. */
    private int word(String danish, int x, int y, int colour, Runnable run) {
        String s = Lang.t(danish);
        int wide = c.textWidth(s);
        if (run == null) {
            c.text(s, x, y, ThemeKey.TEXT_FAINT.get());
            return wide;
        }
        Box b = new Box(x - 4, y - 4, wide + 8, 15);
        c.text(s, x, y, Style.mix(colour, text(), motion.to("word" + danish, over(b), 90)));
        button(b, run);
        return wide;
    }

    private String cut(String s, int room) {
        return c.textWidth(s) > room ? HubUi.trim(c, s, room) : s;
    }

    // ---- the top

    private void top() {
        String name = cut(ThemeStore.nameOf(ThemeStore.current()), 110);
        int y = 6;
        if (typing != null && typing.id.equals("name")) {
            field(new Box(6, 3, 120, 13), "name", "", null);
        } else {
            int wide = c.textWidth(name);
            Box b = new Box(4, 2, wide + 16, 15);
            c.text(name, 8, y, text());
            for (int i = 0; i < 3; i++) {
                c.rect(12 + wide + i, y + 2 + i, 5 - 2 * i, 1, over(b) || menu ? text() : dim());
            }
            spot(b, (px, py) -> {
                stopTyping(true);
                menu = !menu;
            });
        }
        int x = w - 8;
        String[] words = {"Luk", "Prøv", "Peg", "Del", "Gentag", "Fortryd"};
        Runnable[] runs = {host::close, () -> host.tryOut(StudioScenes.stage(surface)), host::point, mine() ? this::share : null, redo.isEmpty() ? null : this::redo,
                undo.isEmpty() ? null : this::undo};
        for (int i = 0; i < words.length; i++) {
            x -= c.textWidth(Lang.t(words[i]));
            if (i == 0) {
                Box b = new Box(x - 6, 2, c.textWidth(Lang.t(words[i])) + 12, 15);
                c.rect(b.x, b.y, b.w, b.h, over(b) ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
            }
            word(words[i], x, y, i == 0 ? text() : dim(), runs[i]);
            topWords.put(Lang.t(words[i]), new int[] {x, y});
            x -= i == 0 || i == 3 ? 20 : 12;
        }
        if (menu) {
            menu();
        }
    }

    private Box menuBox() {
        return new Box(4, TOP, 134, 6 + 13 * (Math.min(12, ThemeStore.ids().size()) + (mine() ? 5 : 3)) + 5);
    }

    private static boolean mine() {
        return !ThemeStore.current().equals(ThemeStore.STANDARD);
    }

    /** The themes there are, and what can be done with the one that is on. */
    private void menu() {
        Box b = menuBox();
        back(b.x, b.y, b.w, b.h);
        Sheet.frame(c, b.x, b.y - 1, b.w, b.h + 1, line());
        spot(b, (x, y) -> { });
        int y = b.y + 4;
        List<String> ids = ThemeStore.ids();
        for (String id : ids.subList(0, Math.min(12, ids.size()))) {
            boolean on = id.equals(ThemeStore.current());
            row(null, id, new Box(b.x + 1, y - 2, b.w - 2, 13), on);
            menuLine(b, y, cut(ThemeStore.nameOf(id), b.w - 20), on ? text() : dim(), () -> {
                ThemeStore.use(id);
                opened();
            });
            y += 13;
        }
        c.rect(b.x + 1, y + 1, b.w - 2, 1, line());
        y += 5;
        menuLine(b, y, Lang.t("Nyt tema"), dim(), this::start);
        menuLine(b, y += 13, Lang.t("Lav en kopi"), dim(), () -> make(ThemeStore.nameOf(ThemeStore.current()), work));
        menuLine(b, y += 13, Lang.t("Sådan gør du"), dim(), () -> {
            start();
            choosing = false;
            helping = true;
        });
        if (mine()) {
            menuLine(b, y += 13, Lang.t("Omdøb"), dim(), this::rename);
            boolean sure = now < sureUntil;
            menuLine(b, y + 13, Lang.t(sure ? "Klik igen for at slette" : "Slet"), sure ? ThemeKey.WARN.get() | 0xFF000000 : dim(), () -> {
                if (sure) {
                    sureUntil = 0;
                    ThemeStore.remove(ThemeStore.current());
                    opened();
                } else {
                    sureUntil = now + 3000;
                    menu = true;
                }
            });
        }
    }

    private void menuLine(Box b, int y, String s, int colour, Runnable run) {
        Box at = new Box(b.x + 1, y - 2, b.w - 2, 13);
        boolean over = hold == null && at.has(mx, my);
        c.text(s, b.x + 12, y + 1, over ? text() : colour);
        button(at, run);
    }

    private void make(String name, Theme like) {
        ThemeStore.make(name, like);
        opened();
        rename();
    }

    private void rename() {
        String[] name = {ThemeStore.nameOf(ThemeStore.current())};
        type("name", name[0], 32, s -> name[0] = s, () -> {
            ThemeStore.rename(name[0]);
            work.name = ThemeStore.nameOf(ThemeStore.current());
        }, () -> { });
    }

    // ---- the canvas

    private Surface surface(Sheet.Seen s) {
        return s.part != null ? s.part.surface : s.own.on;
    }

    private Pick pickOf(Sheet.Seen s) {
        if (s.part != null) {
            return new Pick(s.part);
        }
        Layout.Own[] all = seenOwn[s.own.on.ordinal()];
        for (int i = 0; i < all.length; i++) {
            if (all[i] == s.own) {
                return new Pick(s.own.on, i);
            }
        }
        return null;
    }

    /** Where the chosen part was drawn: the one of them that was clicked. Null when it is hidden. */
    private Sheet.Seen seenPick() {
        Sheet.Seen last = null;
        int n = 0;
        for (Sheet.Seen s : seen) {
            if (picked != null && picked.equals(pickOf(s))) {
                last = s;
                if (n++ == instance) {
                    break;
                }
            }
        }
        return last;
    }

    /** What is in front of the rest here: the smallest, since a large one is what the small ones are on. */
    private Sheet.Seen hit(int x, int y) {
        Sheet.Seen best = null;
        long least = Long.MAX_VALUE;
        for (Sheet.Seen s : seen) {
            Box b = zoom.out(s.box);
            int gx = Math.max(0, 6 - b.w) / 2, gy = Math.max(0, 6 - b.h) / 2; // a thin line is hard to hit
            if (x < b.x - gx || x >= b.x + b.w + gx || y < b.y - gy || y >= b.y + b.h + gy) {
                continue;
            }
            Pick p = pickOf(s);
            long area = (long) s.box.w * s.box.h;
            if (p == null || locked.contains(p) || s.part == Part.WINDOW_EDGE || s.part == Part.CARD_EDGE || area > least) {
                continue;
            }
            best = s;
            least = area;
        }
        return best;
    }

    private void measure() {
        work.use();
        ZoomCanvas.Mute mute = new ZoomCanvas.Mute(c);
        if (order.isEmpty()) { // the order the mod itself draws them in, all of them shown
            PLAIN.use();
            List<Sheet.Seen> l = new ArrayList<Sheet.Seen>();
            Sheet.watch = l;
            scenes.draw(mute, surface, mode, now);
            Sheet.watch = null;
            for (Sheet.Seen s : l) {
                order.put(s.part, s.order);
            }
            work.use();
        }
        Sheet.watch = null;
        stage = scenes.draw(mute, surface, mode, now);
    }

    int behind() {
        return Style.mix(0xFF000000 | ThemeKey.WINDOW.get(), 0xFFFFFFFF, 0.14f);
    }

    private void drawing(Box v) {
        view = new Box(0, 0, 0, 0); // there is nothing to choose or zoom in on
        seen = Collections.emptyList();
        c.clip(v.x, v.y, v.w, v.h);
        editor.canvas(v);
        c.unclip();
    }

    private void outside(Box v) {
        view = v;
        seen = Collections.emptyList();
        sky.draw(c, v, hold != null);
        spots.add(new Spot(view, (x, y) -> {
            stopTyping(true);
            menu = false;
            hold = sky.around(x, y, view.h);
        }));
    }

    private void world(Box v) {
        view = v;
        seen = Collections.emptyList();
        c.clip(v.x, v.y, v.w, v.h);
        world.draw(c, v, mx, my);
        c.unclip();
        spots.add(new Spot(view, (x, y) -> {
            stopTyping(true);
            menu = false;
            if (picker != null) {
                picker = null;
            }
            hold = world.around(view, x, y);
        }));
    }

    /** Everything there is out there, in place of the parts a box has. */
    private void worldList(Box b, boolean title) {
        b = titled("I verden", b, title);
        begin("world", b);
        for (Mark m : Mark.values()) {
            Box at = new Box(b.x, py - 2, b.w, 12);
            boolean here = m == world.chosen;
            row("world", m, at, here);
            c.text(cut(StudioNames.of(m), pw), px, py, here || over(at) ? text() : work.marks.own(m) ? accent() : dim());
            button(at, () -> {
                picker = null;
                sharing = gallery = choosing = helping = false;
                world.choose(m);
                tab = 2;
            });
            py += 12;
        }
        end("world", b);
    }

    private void gameList(Box b, boolean title) {
        if (surface == Surface.HAND) {
            return;
        }
        Box in = titled(feelPage() ? feel.title(surface) : surface == Surface.BLOCKS ? "Skiftet" : "Dele", b, title);
        begin("game-" + surface.id, in);
        GamePage.Row row = (name, here, changed, choose) -> {
            Box at = new Box(in.x, py - 2, in.w, 12);
            row("game-" + surface.id, name, at, here);
            c.text(cut(name, pw), px, py, here || over(at) ? text() : changed ? accent() : dim());
            button(at, () -> {
                picker = null;
                sharing = gallery = choosing = helping = false;
                choose.run();
                tab = 2;
            });
            py += 12;
        };
        if (feelPage()) {
            feel.list(surface, row);
        } else {
            game.list(surface, row);
        }
        end("game-" + surface.id, in);
    }

    private void canvas(Box v, Pick wasOver) {
        view = v;
        c.rect(v.x, v.y, v.w, v.h, behind());
        if (hold == null || !hold.canvas || zoom == null) {
            measure();
            float fits = Math.min(4f, Math.min((v.w - 24f) / Math.max(1, stage.w), (v.h - 24f) / Math.max(1, stage.h)));
            float k = fits * pixel >= 1f ? (float) Math.floor(fits * pixel) / pixel : fits; // whole pixels, or the letters go uneven
            if (zoomBy != 0) {
                k = Math.max(1f / pixel, Math.min(8f, (float) Math.floor(k * pixel) / pixel + zoomBy / pixel));
            }
            zoom = new ZoomCanvas(c, v, Math.round((v.x + v.w / 2f + panX) / k - stage.w / 2f),
                    Math.round((v.y + v.h / 2f + panY) / k - stage.h / 2f), k);
        } else {
            zoom = new ZoomCanvas(c, v, zoom.dx, zoom.dy, zoom.k);
        }
        work.use();
        List<Sheet.Seen> l = new ArrayList<Sheet.Seen>();
        Sheet.watch = l;
        seenOwn = Layout.live.own;
        zoom.run(() -> stage = scenes.draw(zoom, surface, mode, now));
        Sheet.watch = null;
        PLAIN.use();
        c.fade(1f);
        seen = l;

        spots.add(new Spot(view, this::pressCanvas));
        if (hold == null && v.has(mx, my) && !(menu && menuBox().has(mx, my))) {
            Sheet.Seen s = hit(mx, my);
            over = s == null ? null : pickOf(s);
        } else {
            over = null;
        }
        c.clip(v.x, v.y, v.w, v.h);
        Pick faint = over != null ? over : listOver(wasOver);
        for (Sheet.Seen s : seen) {
            Pick p = pickOf(s);
            if (p != null && (p.equals(faint) || p.equals(picked)) && s != seenPick()) {
                outline(zoom.out(s.box), 0x60FFFFFF);
            }
        }
        Sheet.Seen s = seenPick();
        if (s != null) {
            Box b = zoom.out(s.box);
            Sheet.frame(c, b.x - 2, b.y - 2, b.w + 4, b.h + 4, 0x70000000); // so it is seen on a bright theme too
            outline(b, accent());
            for (int i = 0; i < 4 && corners(); i++) {
                Box k = corner(b, i);
                c.rect(k.x, k.y, k.w, k.h, accent());
                c.rect(k.x + 1, k.y + 1, k.w - 2, k.h - 2, 0xFF000000 | ThemeKey.WINDOW.get());
            }
        }
        int guide = 0xB0000000 | ThemeKey.GUIDE.get() & 0xFFFFFF;
        if (hold == null) {
            chip(v, picked == null ? null : name(picked), over == null || over.equals(picked) ? null : name(over));
        }
        if (lineX != null) {
            c.rect(Math.round((lineX + zoom.dx) * zoom.k), v.y, 1, v.h, guide);
        }
        if (lineY != null) {
            c.rect(v.x, Math.round((lineY + zoom.dy) * zoom.k), v.w, 1, guide);
        }
        c.unclip();
    }

    /** Set by the list of layers, which is drawn after the canvas: used in the next frame. */
    private Pick inList;

    private Pick listOver(Pick was) {
        Pick p = inList;
        inList = null;
        return p;
    }

    /** What is chosen, said in the corner of the canvas, and what the mouse is on when that is something else. */
    void chip(Box v, String chosen, String over) {
        int y = v.y + 6;
        for (int i = 0; i < 2; i++) {
            String s = i == 0 ? chosen : over;
            if (s == null || i == 1 && s.equals(chosen)) {
                continue;
            }
            s = cut(s, v.w - 30);
            c.rect(v.x + 6, y, c.textWidth(s) + 13, 14, 0xD8000000 | ThemeKey.WINDOW.get() & 0xFFFFFF);
            c.rect(v.x + 6, y, 2, 14, i == 0 ? accent() : dim());
            c.text(s, v.x + 13, y + 3, i == 0 ? text() : dim());
            y += 16;
        }
    }

    private void outline(Box b, int argb) {
        Sheet.frame(c, b.x - 1, b.y - 1, b.w + 2, b.h + 2, argb);
    }

    /** Whether it can be made larger and smaller. */
    private boolean corners() {
        return picked.on != Surface.SCREEN && !locked.contains(picked);
    }

    /** 0 and 1 at the top, 2 and 3 at the bottom. */
    private static Box corner(Box b, int i) {
        return new Box((i % 2 == 0 ? b.x : b.x + b.w) - 3, (i < 2 ? b.y : b.y + b.h) - 3, 5, 5);
    }

    private void pressCanvas(int x, int y) {
        stopTyping(true);
        menu = false;
        Sheet.Seen s = seenPick();
        if (s != null && corners()) {
            for (int i = 3; i >= 0; i--) {
                // Mostly outside of it, so there is something left of a small text to move it by.
                Box b = zoom.out(s.box);
                if (new Box(i % 2 == 0 ? b.x - 6 : b.x + b.w - 1, i < 2 ? b.y - 6 : b.y + b.h - 1, 7, 7).has(x, y)) {
                    hold = new Stretch(s, i, x, y);
                    return;
                }
            }
        }
        s = hit(x, y);
        if (s == null) {
            pick(null);
            int px0 = panX - x, py0 = panY - y;
            hold = new Hold() {
                @Override
                void move(int mx, int my) {
                    panX = Math.max(-2000, Math.min(2000, px0 + mx));
                    panY = Math.max(-2000, Math.min(2000, py0 + my));
                }
            };
            return;
        }
        Pick p = pickOf(s);
        boolean large = s.part != null && (s.part.kind == Part.Kind.REGION || s.part == Part.HEAD);
        boolean was = p.equals(picked);
        pick(p);
        instance = 0;
        for (Sheet.Seen o : seen) {
            if (o == s) {
                break;
            }
            instance += p.equals(pickOf(o)) ? 1 : 0;
        }
        boolean whole = s.box.w >= s.on.w && s.box.h >= s.on.h;
        Cover cover = p.part == null ? null : work.layout.cover(p.part);
        if (whole && cover != null && !locked.contains(p)) {
            hold = new Pan(p.part, cover, s.box, x, y);
        }
        if (!whole && (was || !large)) { // what the others are on is not dragged along by mistake
            hold = new Move(s, x, y);
        }
    }

    /** Holding on to a picture in the background: another piece of it comes into view. */
    private final class Pan extends Hold {
        final Part p;
        final Cover was;
        final Box box;
        final int x0, y0;
        final Theme before = work.copy("");

        Pan(Part p, Cover was, Box box, int x0, int y0) {
            this.p = p;
            this.was = was;
            this.box = box;
            this.x0 = x0;
            this.y0 = y0;
        }

        @Override
        void move(int mx, int my) {
            Film f = Pictures.get(was.image);
            if (f == null || Math.abs(mx - x0) < 3 && Math.abs(my - y0) < 3) {
                return;
            }
            Img i = f.frames[0];
            float[] seen = was.piece(i.w, i.h, box.w, box.h);
            // As far as the mouse has gone, in the picture's own pixels, out of all there is to go.
            float dx = (mx - x0) / zoom.k * seen[2] / box.w, dy = (my - y0) / zoom.k * seen[3] / box.h;
            float roomX = i.w - seen[2], roomY = i.h - seen[3];
            work.layout.put(p, was.with(Cover.X, roomX < 1 ? was.get(Cover.X) : Math.round(was.get(Cover.X) - 100 * dx / roomX))
                    .with(Cover.Y, roomY < 1 ? was.get(Cover.Y) : Math.round(was.get(Cover.Y) - 100 * dy / roomY)));
            show();
        }

        @Override
        void drop() {
            if (!work.sameLook(before)) {
                undo.push(before);
                redo.clear();
                lastStep = null;
                save();
            }
        }
    }

    /** The nearest of these a line can catch on to, or null. */
    private Integer near(List<Integer> to, int... lines) {
        int best = free ? 0 : Math.max(2, Math.round(5 / zoom.k)) + 1;
        Integer by = null;
        for (int line : lines) {
            for (int t : to) {
                if (Math.abs(t - line) < best) {
                    best = Math.abs(t - line);
                    by = t - line;
                }
            }
        }
        return by;
    }

    private static Integer caught(List<Integer> to, int... lines) {
        for (int line : lines) {
            if (to.contains(line)) {
                return line;
            }
        }
        return null;
    }

    /** Holding on to a part. */
    private abstract class PartHold extends Hold {
        final Pick p = picked;
        final Sheet.Seen from;
        final Place was = place(picked);
        final int x0, y0;
        final Theme before = work.copy("");
        final List<Integer> xs = new ArrayList<Integer>(), ys = new ArrayList<Integer>();
        boolean moved;

        PartHold(Sheet.Seen from, int x0, int y0) {
            this.canvas = true;
            this.from = from;
            this.x0 = x0;
            this.y0 = y0;
            mark(from.on);
            for (Sheet.Seen s : seen) {
                if (s != from && s.on.x == from.on.x && s.on.y == from.on.y && surface(s) == p.on) {
                    mark(s.box);
                }
            }
        }

        private void mark(Box b) {
            Collections.addAll(xs, b.x, b.x + b.w / 2, b.x + b.w);
            Collections.addAll(ys, b.y, b.y + b.h / 2, b.y + b.h);
        }

        @Override
        void move(int mx, int my) {
            if (!moved && Math.abs(mx - x0) < 3 && Math.abs(my - y0) < 3) {
                return; // a click, not a move
            }
            moved = true;
            lineX = lineY = null;
            to(Math.round((mx - x0) / zoom.k), Math.round((my - y0) / zoom.k));
            show();
        }

        abstract void to(int dx, int dy);

        @Override
        void drop() {
            if (moved && !work.sameLook(before)) {
                undo.push(before);
                redo.clear();
                lastStep = null;
                save();
            }
        }
    }

    private final class Move extends PartHold {
        Move(Sheet.Seen from, int x0, int y0) {
            super(from, x0, y0);
        }

        @Override
        void to(int dx, int dy) {
            Box b = inside(from, from.box.x + dx, from.box.y + dy);
            Integer bx = near(xs, b.x, b.x + b.w / 2, b.x + b.w), by = near(ys, b.y, b.y + b.h / 2, b.y + b.h);
            b = inside(from, b.x + (bx == null ? 0 : bx), b.y + (by == null ? 0 : by));
            if (!free) {
                lineX = caught(xs, b.x, b.x + b.w / 2, b.x + b.w);
                lineY = caught(ys, b.y, b.y + b.h / 2, b.y + b.h);
            }
            put(p, placed(was, kind(p), b, from.on, from.dx, false));
        }
    }

    private final class Stretch extends PartHold {
        final boolean right, down;

        Stretch(Sheet.Seen from, int corner, int x0, int y0) {
            super(from, x0, y0);
            right = corner % 2 == 1;
            down = corner > 1;
        }

        @Override
        void to(int dx, int dy) {
            Box o = from.box;
            Part.Kind kind = kind(p);
            int wide = o.w + (right ? dx : -dx), high = o.h + (down ? dy : -dy);
            if (kind == Part.Kind.TEXT) { // writing is made larger, and stays in shape
                float times = Math.max(wide / (float) Math.max(1, o.w), high / (float) Math.max(1, o.h));
                Place at = was.copy();
                at.size = Math.max(50, Math.min(400, Math.round(was.size * times / 5f) * 5));
                wide = Math.round(o.w * at.size / (float) was.size);
                high = Math.round(8 * at.size / 100f);
                put(p, placed(at, kind, new Box(right ? o.x : Math.max(from.on.x, o.x + o.w - wide),
                        down ? o.y : Math.max(from.on.y, o.y + o.h - high), wide, high), from.on, from.dx, true));
                return;
            }
            int x = right ? o.x + wide : o.x + o.w - wide, y = down ? o.y + high : o.y + o.h - high;
            Integer bx = near(xs, x), by = near(ys, y);
            x += bx == null ? 0 : bx;
            y += by == null ? 0 : by;
            int least = kind.least;
            x = right ? Math.max(o.x + least, Math.min(from.on.x + from.on.w, x)) : Math.max(from.on.x, Math.min(o.x + o.w - least, x));
            y = down ? Math.max(o.y + least, Math.min(from.on.y + from.on.h, y)) : Math.max(from.on.y, Math.min(o.y + o.h - least, y));
            lineX = free ? null : caught(xs, x);
            lineY = free ? null : caught(ys, y);
            Box b = new Box(right ? o.x : x, down ? o.y : y, right ? x - o.x : o.x + o.w - x, down ? y - o.y : o.y + o.h - y);
            put(p, placed(was, kind, b, from.on, from.dx, true));
        }
    }

    /** What is under the canvas: what it is tried with, and how large it is shown. */
    private void foot(Box b) {
        back(b.x, b.y, b.w, b.h);
        c.rect(b.x, b.y, b.w, 1, line());
        int y = b.y + 5, x = b.x + b.w - 8;
        String told = fetching ? feelPage() ? "Henter filen." : "Henter billedet." : packing ? "Gemmer filen." : note();
        if (editor != null) {
            int[] at = editor.cell(mx, my);
            c.text(cut(Lang.t(told != null ? told : "Hver streg gemmes med det samme."), b.w - 60), b.x + 8, y, told != null ? text() : ThemeKey.TEXT_FAINT.get());
            String where = at[0] + 1 + ", " + (at[1] + 1);
            if (at[0] >= 0 && at[1] >= 0 && at[0] < editor.icon().size && at[1] < editor.icon().size) {
                c.text(where, x - c.textWidth(where), y, dim());
            }
            return;
        }
        if (surface == Surface.SKY) {
            x -= c.textWidth(Lang.t(sky.time()));
            word(sky.time(), x, y, dim(), work.sky.get(Sky.N.TIME) > 0 ? null : sky::nextTime);
            c.text(cut(Lang.t(told != null ? told : "Træk for at se dig omkring."), x - b.x - 18), b.x + 8, y, told != null ? text() : ThemeKey.TEXT_FAINT.get());
            return;
        }
        if (surface == Surface.WORLD) {
            c.text(cut(Lang.t(told != null ? told : "Klik på det, du vil rette. Træk for at dreje."), b.w - 16), b.x + 8, y, told != null ? text() : ThemeKey.TEXT_FAINT.get());
            return;
        }
        if (gamePage() || feelPage()) {
            c.text(cut(Lang.t(told != null ? told : feelPage() ? feel.hint(surface) : game.hint(surface)), b.w - 16), b.x + 8, y, told != null ? text() : ThemeKey.TEXT_FAINT.get());
            return;
        }
        String much = Math.round(zoom.k * 100) + "%";
        x -= 6;
        word("+", x, y, dim(), () -> zoomBy = Math.min(12, zoomBy + 1));
        x -= c.textWidth(much) + 8;
        c.text(much, x, y, dim());
        button(new Box(x - 2, b.y + 1, c.textWidth(much) + 4, 14), () -> zoomBy = panX = panY = 0);
        x -= 12;
        word("-", x, y, dim(), () -> zoomBy = Math.max(-8, zoomBy - 1));
        String like = Lang.t(StudioScenes.MODES[mode]);
        x -= c.textWidth(like) + 14;
        word(StudioScenes.MODES[mode], x, y, dim(), () -> mode = (mode + 1) % StudioScenes.MODES.length);
        String say = picked == null ? "Klik på det, du vil rette." : locked.contains(picked) ? "Låst."
                : seenPick() == null ? "Skjult lige nu." : seenPick().icon != null ? "Dobbeltklik for at tegne det om." : "Træk for at flytte. Alt: frit.";
        c.text(cut(Lang.t(told != null ? told : say), x - b.x - 18), b.x + 8, y, told != null ? text() : ThemeKey.TEXT_FAINT.get());
    }

    // ---- the lists on the left

    /** Starts a panel that can be scrolled. End it with {@link #end}. */
    private void begin(String id, Box b) {
        panels.put(id, b);
        int most = Math.max(0, of(tall, id) - b.h);
        Integer want = bring.remove(id);
        int at = Math.max(0, Math.min(most, want == null ? of(scroll, id) : want));
        scroll.put(id, at);
        clip = b;
        c.clip(b.x, b.y, b.w, b.h);
        px = b.x + 7;
        pw = b.w - 14;
        py = b.y + 4 - at;
        if (most > 0) {
            int bar = Math.max(10, b.h * b.h / of(tall, id));
            c.rect(b.x + b.w - 2, b.y + (b.h - bar) * at / most, 1, bar, 0xFF000000 | ThemeKey.SCROLL.get());
        }
    }

    private void end(String id, Box b) {
        tall.put(id, py + of(scroll, id) - b.y + 6);
        c.unclip();
        clip = new Box(0, 0, w, h);
    }

    private Box titled(String title, Box b, boolean show) {
        if (!show) {
            return b;
        }
        c.text(Lang.t(title), b.x + 7, b.y + 4, ThemeKey.TEXT_FAINT.get());
        return new Box(b.x, b.y + 13, b.w, b.h - 13);
    }

    private final Map<String, Object> lastRow = new HashMap<String, Object>();
    /** Where a list goes the next time it is drawn. */
    private final Map<String, Integer> bring = new HashMap<String, Integer>();

    /** What is behind a line in a list: a bar all the way across under the one that is chosen, and a faint one under the mouse. */
    private void row(String list, Object is, Box at, boolean here) {
        if (here) {
            c.rect(at.x, at.y, at.w, at.h, ThemeKey.BUTTON.get());
            c.rect(at.x, at.y, 2, at.h, accent());
            Box in = list == null ? null : panels.get(list);
            if (in != null && !is.equals(lastRow.put(list, is)) && (at.y < in.y || at.y + at.h > in.y + in.h)) {
                bring.put(list, Math.max(0, of(scroll, list) + at.y - in.y - in.h / 2) / at.h * at.h + 2); // chosen somewhere else: it comes into sight
            }
        } else if (over(at)) {
            c.rect(at.x, at.y, at.w, at.h, Style.fade(ThemeKey.BUTTON.get(), 0.45f));
        }
    }

    private void surfaces(Box b, boolean title) {
        b = titled("Flader", b, title);
        begin("surfaces", b);
        for (Surface s : Surface.values()) {
            Box at = new Box(b.x, py - 2, b.w, 12);
            row("surfaces", s, at, s == surface);
            c.text(cut(StudioNames.of(s), pw), px, py, s == surface || over(at) ? text() : dim());
            button(at, () -> {
                go(s);
                pick(null);
            });
            py += 12;
        }
        end("surfaces", b);
    }

    private void layerList(Box b, boolean title) {
        if (surface == Surface.WORLD) {
            worldList(b, title);
            return;
        }
        if (gamePage() || feelPage()) {
            gameList(b, title);
            return;
        }
        b = titled("Lag", b, title);
        boolean can = onIt();
        if (can) {
            Box foot = new Box(b.x, b.y + b.h - 28, b.w, 28);
            c.rect(foot.x, foot.y, foot.w, 1, line());
            int x = foot.x + 7;
            x += word("+ Tekst", x, foot.y + 5, dim(), () -> add(Part.Kind.TEXT)) + 12;
            word("+ Boks", x, foot.y + 5, dim(), () -> add(Part.Kind.BOX));
            x = foot.x + 7;
            x += word("+ Billede", x, foot.y + 17, dim(), () -> want(this::addPicture)) + 12;
            word("+ Ikon", x, foot.y + 17, dim(), this::addIcon);
            b = new Box(b.x, b.y, b.w, b.h - 28);
        }
        begin("layers", b);
        List<Pick> l = layers();
        int first = py;
        LayerHold moving = hold instanceof LayerHold ? (LayerHold) hold : null;
        for (Pick p : l) {
            Place at = place(p);
            Box row = new Box(b.x, py - 2, b.w, 12);
            boolean here = p.equals(picked), over = over(row);
            if (over) {
                inList = p;
            }
            row("layers", p, row, here);
            int colour = !at.shown ? ThemeKey.TEXT_FAINT.get() : here || over || p.equals(this.over) ? text() : dim();
            c.text(cut(name(p), pw - 26), px, py, moving != null && moving.p.equals(p) ? accent() : colour);
            spot(row, (x, y) -> {
                stopTyping(true);
                menu = false;
                pick(p);
                if (can) {
                    hold = new LayerHold(p, first, l.size(), y);
                }
            });
            int ix = b.x + b.w - 14;
            if (p.part == null || p.part.kind.canHide()) {
                eye(ix, py, at.shown, over);
                button(new Box(ix - 2, py - 2, 13, 12), () -> {
                    step(null);
                    at.shown = !at.shown;
                    put(p, at);
                    save();
                });
            }
            boolean shut = locked.contains(p);
            if (shut || over) {
                lock(ix - 11, py, shut);
            }
            button(new Box(ix - 13, py - 2, 11, 12), () -> {
                if (!locked.remove(p)) {
                    locked.add(p);
                }
            });
            py += 12;
        }
        if (moving != null && moving.moved) {
            c.rect(b.x + 4, first + moving.gap() * 12 - 3, b.w - 8, 1, accent());
        }
        end("layers", b);
    }

    private final class LayerHold extends Hold {
        final Pick p;
        final int first, count, y0;
        boolean moved;
        int y;

        LayerHold(Pick p, int first, int count, int y0) {
            this.p = p;
            this.first = first;
            this.count = count;
            this.y0 = this.y = y0;
        }

        /** Between which two it is. */
        int gap() {
            return Math.max(0, Math.min(count, Math.round((y - first) / 12f)));
        }

        @Override
        void move(int mx, int my) {
            y = my;
            moved |= Math.abs(my - y0) > 3;
        }

        @Override
        void drop() {
            if (moved) {
                int from = layers().indexOf(p), to = gap();
                moveLayer(p, to > from ? to - 1 : to);
            }
        }
    }

    private void eye(int x, int y, boolean open, boolean over) {
        int col = open ? over ? text() : dim() : ThemeKey.TEXT_FAINT.get();
        if (open) {
            c.rect(x + 2, y + 1, 5, 1, col);
            c.rect(x + 1, y + 2, 1, 1, col);
            c.rect(x + 7, y + 2, 1, 1, col);
            c.rect(x, y + 3, 1, 1, col);
            c.rect(x + 8, y + 3, 1, 1, col);
            c.rect(x + 1, y + 4, 1, 1, col);
            c.rect(x + 7, y + 4, 1, 1, col);
            c.rect(x + 4, y + 2, 1, 3, col);
            c.rect(x + 3, y + 3, 3, 1, col);
        }
        c.rect(x + 2, y + 5, 5, 1, col);
    }

    private void lock(int x, int y, boolean shut) {
        int col = shut ? text() : ThemeKey.TEXT_FAINT.get();
        c.rect(x, y + 3, 7, 4, col);
        c.rect(x + 2, y, 3, 1, col);
        c.rect(x + 1, y + 1, 1, 2, col);
        if (shut) {
            c.rect(x + 5, y + 1, 1, 2, col);
        }
    }

    // ---- what can be changed, on the right

    private void properties(Box b) {
        String id = picker != null ? "colour" : picked != null ? "part" : sharing ? "share" : gallery ? "gallery" : helping ? "help" : choosing ? "start" : "surface";
        begin(id, b);
        if (picker != null) {
            colour(picker, true);
        } else if (picked != null) {
            part();
        } else if (sharing) {
            sharing();
        } else if (gallery) {
            gallery();
        } else if (helping) {
            help();
        } else if (choosing) {
            choosing();
        } else {
            surfaceSettings();
        }
        end(id, b);
    }

    void heading(String s) {
        c.text(cut(s, pw), px, py + 2, text());
        py += LINE;
    }

    void small(String danish) {
        py += 4;
        c.text(cut(Lang.t(danish), pw), px, py + 2, ThemeKey.TEXT_FAINT.get());
        py += LINE - 1;
    }

    /** The name of a setting, and an x that puts it back when it has been changed. The control goes to the left of that. */
    private int setting(String name, int control, boolean changed, Runnable reset) {
        int right = px + pw - 10;
        c.text(cut(name, right - control - px - 4), px, py + 3, dim());
        if (changed) {
            Box x = new Box(px + pw - 8, py, 10, LINE);
            int col = over(x) ? text() : ThemeKey.TEXT_FAINT.get();
            for (int i = 0; i < 5; i++) {
                c.rect(px + pw - 6 + i, py + 4 + i, 1, 1, col);
                c.rect(px + pw - 6 + i, py + 8 - i, 1, 1, col);
            }
            button(x, reset);
        }
        return right - control;
    }

    void number(String name, String id, int is, int least, int most, boolean changed, IntConsumer set, Runnable reset) {
        int x = setting(name, 54, changed, reset);
        step(new Box(x, py + 1, 11, 13), "-", () -> set.accept(Math.max(least, is - 1)));
        step(new Box(x + 43, py + 1, 11, 13), "+", () -> set.accept(Math.min(most, is + 1)));
        field(new Box(x + 12, py + 1, 30, 13), id, is == 0 && (id.equals("sky-times") || (id.equals("w") || id.equals("h")) && !name.equals(Lang.t("Luft til højre")) && !name.equals(Lang.t("Luft i bunden")))
                ? "Auto" : "" + is, () -> {
            String[] now = {"" + is};
            type(id, now[0], 4, s -> now[0] = s, () -> {
                try {
                    int v = Integer.parseInt(now[0].trim());
                    if (v != is) {
                        set.accept(Math.max(least, Math.min(most, v)));
                    }
                } catch (NumberFormatException notOne) {
                    // it stays what it was
                }
            }, () -> { });
        });
        py += LINE;
    }

    private void step(Box b, String sign, Runnable run) {
        c.rect(b.x, b.y, b.w, b.h, over(b) ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
        c.text(sign, b.x + 3, b.y + 3, text());
        button(b, run);
    }

    /** A box to write in. */
    /** Room to write something in, that is used when it is done. */
    void ask(String id, String empty, int max, Consumer<String> done) {
        field(new Box(px, py + 1, pw, 13), id, empty, () -> {
            String[] said = {""};
            type(id, "", max, s -> said[0] = s, () -> done.accept(said[0]), () -> { });
        });
        py += LINE;
    }

    private void field(Box b, String id, String is, Runnable start) {
        boolean here = typing != null && typing.id.equals(id);
        c.rect(b.x, b.y, b.w, b.h, ThemeKey.FIELD.get());
        String s = here ? typing.text : is;
        int from = 0;
        if (here) {
            Sheet.frame(c, b.x, b.y, b.w, b.h, accent());
            while (c.textWidth(s.substring(from, typing.caret)) > b.w - 8) {
                from++;
            }
            String shown = s.substring(from);
            while (c.textWidth(shown) > b.w - 6) {
                shown = shown.substring(0, shown.length() - 1);
            }
            c.text(shown, b.x + 3, b.y + 3, text());
            if (now / 500 % 2 == 0) {
                c.rect(b.x + 3 + c.textWidth(s.substring(from, typing.caret)), b.y + 2, 1, 9, text());
            }
            spot(b, (x, y) -> { });
        } else {
            c.text(cut(s, b.w - 6), b.x + 3, b.y + 3, text());
            button(b, start);
        }
    }

    void choice(String name, String is, boolean changed, Runnable next, Runnable reset) {
        int x = setting(name, 64, changed, reset);
        Box b = new Box(x, py + 1, 64, 13);
        c.rect(b.x, b.y, b.w, b.h, over(b) ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
        String s = cut(Lang.t(is), 58);
        c.text(s, b.x + (64 - c.textWidth(s)) / 2, b.y + 3, text());
        button(b, next);
        py += LINE;
    }

    void toggle(String name, boolean on, boolean changed, Runnable flip, Runnable reset) {
        int x = setting(name, 18, changed, reset);
        float t = motion.to("toggle" + name, on, 90);
        c.rect(x, py + 3, 18, 9, Style.mix(ThemeKey.SWITCH_OFF.get(), accent(), t));
        c.rect(x + 1 + Math.round(9 * t), py + 4, 7, 7, on ? ThemeKey.SWITCH_DOT_ON.get() : ThemeKey.SWITCH_DOT.get());
        button(new Box(px, py, x + 20 - px, LINE), flip);
        py += LINE;
    }

    void wide(String danish, Runnable run) {
        Box b = new Box(px, py + 2, pw, 13);
        c.rect(b.x, b.y, b.w, b.h, over(b) ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
        String s = Lang.t(danish);
        c.text(s, b.x + (b.w - c.textWidth(s)) / 2, b.y + 3, text());
        button(b, run);
        py += LINE + 1;
    }

    /** A picture that can be there: how it looks, or a plus. */
    void slot(String name, Img is, boolean there, Runnable choose, Runnable remove) {
        int x = setting(name, 24, there, remove);
        Box b = new Box(x, py + 1, 24, 13), all = new Box(px, py, x + 24 - px, LINE);
        c.rect(b.x, b.y, b.w, b.h, over(all) ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
        if (is != null) {
            float k = Math.min(b.w / (float) is.w, b.h / (float) is.h);
            int w = Math.max(1, Math.round(is.w * k)), h = Math.max(1, Math.round(is.h * k));
            c.image(is, 0, 0, is.w, is.h, b.x + (b.w - w) / 2, b.y + (b.h - h) / 2, w, h, -1);
        } else if (!there) {
            c.text("+", b.x + 10, b.y + 3, text());
        }
        button(all, choose);
        py += LINE;
    }

    void swatch(String name, int argb, boolean changed, Runnable open, Runnable reset) {
        int x = setting(name, 24, changed, reset);
        Box b = new Box(x, py + 2, 24, 11);
        Sheet.frame(c, b.x, b.y, b.w, b.h, over(b) ? text() : line());
        sample(new Box(b.x + 1, b.y + 1, b.w - 2, b.h - 2), argb);
        button(new Box(px, py, x + 24 - px, LINE), open);
        py += LINE;
    }

    /** A colour, with squares behind it when it can be seen through. */
    private void sample(Box b, int argb) {
        if (argb >>> 24 < 255) {
            for (int y = 0; y < b.h; y += 4) {
                for (int x = 0; x < b.w; x += 4) {
                    c.rect(b.x + x, b.y + y, Math.min(4, b.w - x), Math.min(4, b.h - y), (x + y) / 4 % 2 == 0 ? 0xFF8A8A8A : 0xFF5A5A5A);
                }
            }
        }
        c.rect(b.x, b.y, b.w, b.h, argb);
    }

    void key(ThemeKey k) {
        int is = work.get(k);
        String name = StudioNames.of(k);
        Runnable reset = () -> {
            step(null);
            work.reset(k);
            save();
        };
        if (k.kind == ThemeKey.Kind.PERCENT) {
            number(name, "key" + k.id, is, 20, 100, work.has(k), v -> {
                step("key" + k.id);
                work.set(k, v);
                save();
            }, reset);
            return;
        }
        boolean none = k.kind == ThemeKey.Kind.MAYBE;
        swatch(name, none && is == -1 ? 0 : k.kind == ThemeKey.Kind.ARGB ? is : 0xFF000000 | is, work.has(k),
                () -> choose(name, () -> work.get(k), v -> work.set(k, v), reset, k.kind == ThemeKey.Kind.ARGB, none, 0xFFFFFFFF), reset);
    }

    /** Says so when the writing cannot be read on what it is on, with a way to put it right. */
    private void hard() {
        int window = work.get(ThemeKey.WINDOW), text = work.get(ThemeKey.TEXT), low = work.get(ThemeKey.TEXT_DIM);
        if (Palette.contrast(text, window) >= 4.5 && Palette.contrast(low, window) >= 3) {
            return;
        }
        small("Teksten er svær at læse.");
        wide("Ret det", () -> {
            step(null);
            work.set(ThemeKey.TEXT, Palette.readable(text, window, 7));
            work.set(ThemeKey.TEXT_DIM, Palette.readable(low, window, 4.5));
            save();
        });
    }

    private void surfaceSettings() {
        if (surface == Surface.SKY) {
            sky.settings();
            return;
        }
        if (surface == Surface.WORLD) {
            world.settings();
            return;
        }
        if (gamePage()) {
            game.settings(surface);
            return;
        }
        if (feelPage()) {
            feel.settings(surface);
            return;
        }
        heading(StudioNames.of(surface));
        List<Size> sizes = StudioNames.sizes(surface);
        if (!all) {
            small("Farver");
            for (ThemeKey k : SIMPLE) {
                key(k);
            }
            hard();
            wide("Vis alle", () -> all = true);
            pictures();
            return;
        }
        pictures();
        small("Farver her");
        for (ThemeKey k : StudioNames.colours(surface)) {
            key(k);
        }
        if (!sizes.isEmpty()) {
            small("Mål");
            for (Size s : sizes) {
                number(StudioNames.of(s), "size" + s.id, work.layout.get(s), s.min, s.max, work.layout.has(s), v -> {
                    step("size" + s.id);
                    work.layout.put(s, v);
                    save();
                }, () -> {
                    step(null);
                    work.layout.reset(s);
                    save();
                });
            }
        }
        small("Alle farver");
        for (Map.Entry<String, List<ThemeKey>> g : StudioNames.GROUPS.entrySet()) {
            boolean open = openGroups.contains(g.getKey());
            Box b = new Box(px, py, pw, LINE);
            c.text((open ? "- " : "+ ") + StudioNames.named(g.getKey()), px, py + 3, over(b) ? text() : dim());
            button(b, () -> {
                if (!openGroups.remove(g.getKey())) {
                    openGroups.add(g.getKey());
                }
            });
            py += LINE;
            for (ThemeKey k : open ? g.getValue() : Collections.<ThemeKey>emptyList()) {
                key(k);
            }
        }
        py += 4;
        wide("Vis kun det vigtigste", () -> all = false);
        wide("Nulstil fladen", () -> {
            step(null);
            for (Part p : Part.values()) {
                if (p.surface == surface) {
                    work.layout.reset(p);
                    work.layout.put(p, (Cover) null);
                }
            }
            for (Size s : sizes) {
                work.layout.reset(s);
            }
            save();
        });
    }

    /** A photo or an icon, without having to know which part it belongs to. */
    private void pictures() {
        Part back = null;
        for (Part p : Part.values()) {
            back = p.surface == StudioScenes.stage(surface) && p.canCover() ? p : back;
        }
        Part to = back;
        small("Billeder");
        if (to != null) {
            if (work.layout.cover(to) == null) {
                wide("Billede i baggrunden", () -> want(f -> cover(to, f)));
            } else {
                wide("Ret billedet", () -> pick(new Pick(to)));
            }
        }
        wide("Tema ud fra et foto", () -> want(this::themeFrom));
        loose(f -> {
            if (to == null) {
                addPicture(f);
            } else {
                cover(to, f);
            }
        });
        small("Ikoner");
        toggle(Lang.t("Vis ikoner"), iconsOn(), false, () -> iconsOn(!iconsOn()), () -> { });
        wide("Tegn ikoner", () -> gallery = true);
    }

    private void loose(Consumer<Film> then) {
        loose(2048, then);
    }

    void loose(int side, Consumer<Film> then) {
        for (java.io.File f : loose()) {
            line(f.getName(), false, () -> fetch(() -> Photo.read(f, side), null, then));
        }
        wide("Åbn mappe", () -> {
            if (!mine()) {
                save(); // the standard look has none, so now there is a theme
            }
            host.folder(ThemeStore.folder());
        });
    }

    // ---- sharing it

    void share() {
        edit(null);
        pick(null);
        picker = null;
        sharing = true;
        tab = 2;
    }

    private static final String[] PIECES = {"Farver", "Pladser og tekst", "Ikoner", "Billeder", "Himmel", "Verden", "Minecraft", "Skrift", "Lyde", "Bevægelse"};

    private boolean has(ThemeFile.Piece p) {
        switch (p) {
            case COLOURS: return work.colours(false) > 0;
            case WORLD: return work.colours(true) > 0 || !work.marks.isPlain();
            case PLACES: return work.layout.moved() > 0;
            case ICONS: return !work.icons.isEmpty();
            case SKY: return !work.sky.isPlain();
            case GAME: return !work.game.isPlain();
            case FONT: return work.feel.ownFont();
            case SOUNDS: return work.feel.ownSounds();
            case MOVES: return work.feel.ownMoves() || work.feel.ownFalls();
            default: return !work.layout.images().isEmpty();
        }
    }

    private void sharing() {
        heading(Lang.t("Del temaet"));
        c.text(cut(Lang.t("Lavet af"), 48), px, py + 4, dim());
        String by = ThemeStore.now().author;
        field(new Box(px + 52, py + 1, pw - 52, 13), "author", by.isEmpty() ? Lang.t("Valgfrit") : by, () -> {
            String[] name = {by};
            type("author", by, 32, s -> name[0] = s, () -> {
                ThemeStore.author(name[0]);
                work.author = ThemeStore.now().author;
                shared = null;
            }, () -> { });
        });
        py += LINE;
        small("Tag med");
        boolean some = false;
        for (ThemeFile.Piece p : ThemeFile.Piece.values()) {
            if (has(p)) {
                boolean on = !without.contains(p);
                some |= on;
                toggle(Lang.t(PIECES[p.ordinal()]), on, false, () -> {
                    if (!without.remove(p)) {
                        without.add(p);
                    }
                    shared = null;
                }, () -> { });
            }
        }
        if (work.feel.font == Feel.Font.OWN && !without.contains(ThemeFile.Piece.FONT)) {
            small("Din skrift følger med.");
            small("Må den deles videre?");
        }
        gap(4);
        if (some) {
            wide("Gem som fil", this::pack);
        } else {
            small("Der er ikke noget at dele.");
        }
        java.io.File f = shared;
        if (f != null) {
            gap(4);
            c.text(cut(f.getName(), pw), px, py + 2, text());
            py += 11;
            small(ThemeFile.size(f.length()));
            if (f.length() > 10L << 20) {
                small("For stor til gratis Discord.");
            }
            wide("Vis filen", () -> host.folder(f));
        }
    }

    /** In the background, and after the pictures that are being saved are there. */
    private void pack() {
        if (packing) {
            return;
        }
        packing = true;
        shared = null;
        save();
        Theme t = work.copy(ThemeStore.nameOf(ThemeStore.current()));
        t.author = ThemeStore.now().author;
        Set<ThemeFile.Piece> what = java.util.EnumSet.allOf(ThemeFile.Piece.class);
        for (ThemeFile.Piece p : without) {
            if (has(p)) {
                what.remove(p);
            }
        }
        String theme = ThemeStore.current();
        java.io.File to = ThemeStore.outbox();
        Pictures.later(() -> {
            try {
                ThemeFile.write(t, what, to);
                inbox.add(() -> {
                    if (theme.equals(ThemeStore.current())) {
                        shared = to;
                        host.folder(to);
                    }
                });
            } catch (Throwable e) { // also when there is no memory for it
                System.err.println("[Theme Studio] Theme not shared: " + e);
                inbox.add(() -> say(e instanceof ThemeFile.Bad ? e.getMessage() : "Filen kunne ikke gemmes."));
            } finally {
                packing = false;
            }
        });
    }

    boolean packing() {
        return packing || !inbox.isEmpty();
    }

    java.io.File shared() {
        return shared;
    }

    /** Shows the six to start from. */
    void start() {
        edit(null);
        pick(null);
        picker = null;
        helping = false;
        choosing = true;
        tab = 2;
    }

    private static final String[][] HELP = {{"1. Vælg et tema", "Tryk på navnet øverst."}, {"2. Peg på det", "Tryk Peg, og klik i spillet."},
            {"3. Lav det om", "Træk i det, eller ret her."}, {"4. Fortryd med Ctrl+Z", "Det gemmer af sig selv."}, {"5. Del det", "Tryk Del. Du får en fil."},
            {"Gik det galt?", "Shift+B: standard-menuen."}};

    private void help() {
        heading(Lang.t("Sådan gør du"));
        for (String[] s : HELP) {
            gap(2);
            c.text(cut(Lang.t(s[0]), pw), px, py + 2, text());
            py += 11;
            c.text(cut(Lang.t(s[1]), pw), px, py + 2, dim());
            py += 13;
        }
    }

    /** The six there are to start from, each as the window looks with it. */
    private void choosing() {
        heading(Lang.t("Start fra"));
        int wide = (pw - 7) / 2, high = wide * 9 / 16;
        for (Presets p : Presets.values()) {
            int i = p.ordinal();
            Box b = new Box(px + i % 2 * (wide + 7), py + i / 2 * (high + 18), wide, high), all = new Box(b.x, b.y, b.w, b.h + 14);
            Sheet.frame(c, b.x - 1, b.y - 1, b.w + 2, b.h + 2, over(all) ? text() : line());
            p.look().during(() -> small(b));
            PLAIN.use();
            c.text(p.title(), b.x, b.y + b.h + 3, over(all) ? text() : dim());
            button(all, () -> make(p == Presets.STANDARD ? Lang.t("Mit tema") : p.title(), p.theme()));
        }
        py += 3 * (high + 18) + 2;
        small("Alt i dem kan ændres.");
        gap(4);
        wide("Sådan gør du", () -> helping = true);
    }

    /** The window, far too small to read: where things are, and in which colours. */
    private void small(Box b) {
        int window = 0xFF000000 | ThemeKey.WINDOW.get(), text = ThemeKey.TEXT_DIM.get(), button = ThemeKey.BUTTON.get(), accent = accent();
        c.rect(b.x, b.y, b.w, b.h, window);
        Cover back = Layout.live.covers[Part.WINDOW_CARD.ordinal()];
        if (back != null) {
            back.draw(c, b, false, 1f);
        }
        Box all = new Box(0, 0, Size.WINDOW_W.get(), Size.WINDOW_H.get());
        float kx = b.w / (float) all.w, ky = b.h / (float) all.h;
        Box[] at = new Box[3];
        Part[] parts = {Part.HEAD, Part.LIST, Part.PAGE};
        for (int i = 0; i < 3; i++) {
            Box is = parts[i].on(all, 0, 0);
            at[i] = new Box(b.x + Math.round(is.x * kx), b.y + Math.round(is.y * ky), Math.round(is.w * kx), Math.round(is.h * ky));
        }
        boolean under = at[0].y > b.y + b.h / 2;
        c.rect(b.x, under ? at[0].y : at[0].y + at[0].h, b.w, 1, line());
        c.rect(at[1].x > b.x + b.w / 2 ? at[1].x : at[1].x + at[1].w, at[1].y, 1, at[1].h, line());
        int tabs = Part.HEAD_TABS.place().side == Place.Side.MIDDLE ? b.x + b.w / 2 - 13 : b.x + 4;
        for (int i = 0; i < 3; i++) {
            c.rect(tabs + i * 9, at[0].y + at[0].h / 2 - 1, 6, 1, i == 0 ? accent : text);
        }
        for (int y = at[1].y + 3, i = 0; y < at[1].y + at[1].h - 2; y += 5, i++) {
            if (i == 1) {
                c.rect(at[1].x + 1, y - 2, at[1].w - 2, 5, button);
            }
            c.rect(at[1].x + 3, y, 7 + i * 5 % 4, 1, i == 1 ? accent : text);
        }
        for (int y = at[2].y + 4, i = 0; y < at[2].y + at[2].h - 2; y += 6, i++) {
            c.rect(at[2].x + 2, y, 12 + i * 7 % 9, 1, text);
            c.rect(at[2].x + at[2].w - 7, y - 1, 5, 3, i % 3 == 0 ? accent : button);
        }
    }

    private void gallery() {
        heading(Lang.t("Ikoner"));
        List<String> ids = new ArrayList<String>(Icons.OURS.keySet());
        for (String own : work.icons.keySet()) {
            if (!ids.contains(own)) {
                ids.add(own);
            }
        }
        icons(ids, null, this::edit);
    }

    // ---- shared with the icon editor

    HubCanvas canvas() {
        return c;
    }

    int mouseX() {
        return mx;
    }

    int mouseY() {
        return my;
    }

    void hold(Hold h) {
        hold = h;
    }

    void gap(int n) {
        py += n;
    }

    /** A line to press, with a mark when it is the one. */
    void line(String danish, boolean here, Runnable run) {
        Box b = new Box(px - 7, py, pw + 14, 12);
        row(null, danish, b, here);
        c.text(cut(Lang.t(danish), pw), px, py + 2, here || over(b) ? text() : dim());
        button(b, run);
        py += 12;
    }

    private static final int CELL = 20;

    /** Icons as they are in the theme, in rows. */
    void icons(List<String> ids, String here, Consumer<String> run) {
        String said = null;
        int across = Math.max(1, pw / CELL), top = py;
        for (int i = 0; i < ids.size(); i++) {
            Box b = new Box(px + i % across * CELL, top + i / across * CELL, CELL - 2, CELL - 2);
            boolean over = over(b);
            c.rect(b.x, b.y, b.w, b.h, over ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
            if (ids.get(i).equals(here)) {
                Sheet.frame(c, b.x, b.y, b.w, b.h, accent());
            }
            said = over ? IconEditor.title(ids.get(i)) : said;
            String id = ids.get(i);
            button(b, () -> run.accept(id));
        }
        work.use();
        for (int i = 0; i < ids.size(); i++) {
            Icons.draw(c, ids.get(i), new Box(px + i % across * CELL + 3, top + i / across * CELL + 3, 12, 12), Icon.State.NORMAL, 1f);
        }
        PLAIN.use();
        py += (ids.size() + across - 1) / across * CELL;
        c.text(cut(said == null ? "" : said, pw), px, py + 2, dim());
        py += 12;
    }

    void things(List<Thing> all, Consumer<Thing> run) {
        String said = null;
        int across = Math.max(1, pw / CELL), top = py;
        for (int i = 0; i < all.size(); i++) {
            Thing t = all.get(i);
            Box b = new Box(px + i % across * CELL, top + i / across * CELL, CELL - 2, CELL - 2);
            boolean over = over(b);
            c.rect(b.x, b.y, b.w, b.h, over ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
            c.image(t.look, 0, 0, t.look.w, t.look.h, b.x + 1, b.y + 1, 16, 16, -1);
            said = over ? t.name : said;
            button(b, () -> run.accept(t));
        }
        py += (all.size() + across - 1) / across * CELL;
        c.text(cut(said == null ? "" : said, pw), px, py + 2, dim());
        py += 12;
    }

    private String askedFor;
    private List<Thing> answer = Collections.emptyList();

    List<Thing> things(String search) {
        if (!search.equals(askedFor)) {
            askedFor = search;
            answer = search.trim().length() < 2 ? Collections.<Thing>emptyList() : host.things(search.trim().toLowerCase());
        }
        return answer;
    }

    void search(String id, String is, Consumer<String> live) {
        field(new Box(px, py + 1, pw, 13), id, is.isEmpty() ? Lang.t("Søg") : is, () -> type(id, is, 24, live, () -> { }, () -> { }));
        py += LINE + 3;
    }

    /** At the size it has in the game, on dark and on light, and then twice as large. */
    void preview(Icon icon, Icon.State state) {
        work.use();
        Img i = icon.img(state, now);
        PLAIN.use();
        int half = pw / 2;
        for (int n = 0; n < 2; n++) {
            Box b = new Box(px + n * half, py, half, 30);
            c.rect(b.x, b.y, b.w, b.h, n == 0 ? 0xFF000000 | ThemeKey.WINDOW.get() : ThemeKey.TEXT.get());
            c.image(i, 0, 0, i.w, i.h, b.x + 10, b.y + 9, 12, 12, -1);
            c.image(i, 0, 0, i.w, i.h, b.x + 34, b.y + 3, 24, 24, -1);
        }
        py += 35;
    }

    void swatches(List<Integer> colours, IntConsumer run) {
        int x = px;
        for (int p : colours) {
            if (x + 13 > px + pw) {
                x = px;
                py += 16;
            }
            Box b = new Box(x, py + 2, 13, 13);
            c.rect(b.x, b.y, b.w, b.h, 0xFF000000 | p);
            if (over(b)) {
                Sheet.frame(c, b.x, b.y, b.w, b.h, text());
            }
            button(b, () -> run.accept(p));
            x += 16;
        }
        py += colours.isEmpty() ? 0 : 19;
    }

    /** How a picture is seen: what piece of it, how sharp and how bright. */
    private void seen(Cover is, Consumer<Cover> put) {
        String[] names = {"Zoom %", "Til siden %", "Op og ned %", "Sløret", "Mørkere %", "Synlig %"};
        for (int i = 0; i < names.length; i++) {
            int n = i;
            number(Lang.t(names[i]), "cover" + i, is.get(i), Cover.LEAST[i], Cover.MOST[i], is.get(i) != Cover.PLAIN[i], v -> {
                step("cover" + n);
                put.accept(is.with(n, v));
                save();
            }, () -> {
                step(null);
                put.accept(is.with(n, Cover.PLAIN[n]));
                save();
            });
        }
    }

    /** One value of the chosen part. */
    private void change(String what, Consumer<Place> how) {
        step(what);
        Place p = place(picked);
        how.accept(p);
        put(picked, p);
        save();
    }

    private void part() {
        Pick p = picked;
        Place at = place(p);
        Part.Kind kind = kind(p);
        Place std = p.part != null ? p.part.standard() : at;
        heading(name(p));
        if (!at.shown || p.part == null || kind.canHide()) {
            toggle(Lang.t("Vist"), at.shown, at.shown != std.shown, () -> change(null, q -> q.shown = !q.shown),
                    () -> change(null, q -> q.shown = std.shown));
        }
        String template = p.part == null ? "" : StudioNames.template(p.part);
        if (kind == Part.Kind.TEXT && template != null) {
            Box b = new Box(px, py + 1, pw - (at.text != null && p.part != null ? 12 : 0), 13);
            field(b, "text", at.text == null ? template : at.text, this::typeText);
            if (b.w < pw) {
                setting("", 0, true, () -> change(null, q -> q.text = null));
            }
            py += LINE + 1;
            if (typing != null && typing.id.equals("text")) {
                names(p.on);
            }
        }
        Sheet.Seen here = seenPick();
        String icon = p.part == null ? own(p).icon : here == null ? null : here.icon;
        if (icon != null) {
            wide("Tegn det om", () -> edit(icon));
        }
        if (kind == Part.Kind.PICTURE) {
            seen(own(p).cover, v -> {
                Layout.Own o = own(p);
                work.layout.put(o, new Layout.Own(o.on, o.kind, o.place, v, null));
            });
            wide("Skift billede", () -> want(f -> replace(p, f)));
        }
        if (p.part != null && p.part.canCover()) {
            Cover cover = work.layout.cover(p.part);
            small("Billede");
            if (cover != null) {
                seen(cover, v -> work.layout.put(p.part, v));
                wide("Skift billede", () -> want(f -> cover(p.part, f)));
                wide("Fjern billedet", () -> {
                    step(null);
                    work.layout.put(p.part, (Cover) null);
                    save();
                });
            } else {
                wide("Vælg et billede", () -> want(f -> cover(p.part, f)));
            }
            loose(f -> cover(p.part, f));
            small("Boksen");
        }
        boolean screen = p.on == Surface.SCREEN;
        number("X", "x", at.x, at.side == Place.Side.MIDDLE ? -Place.FAR : 0, Place.FAR, at.x != std.x,
                v -> change("x", q -> q.x = v), () -> change(null, q -> q.x = std.x));
        number("Y", "y", at.y, at.edge == Place.Edge.MIDDLE ? -Place.FAR : 0, Place.FAR, at.y != std.y,
                v -> change("y", q -> q.y = v), () -> change(null, q -> q.y = std.y));
        if (kind == Part.Kind.TEXT) {
            number(Lang.t("Størrelse %"), "size", at.size, 50, 400, at.size != std.size, v -> change("size", q -> q.size = v),
                    () -> change(null, q -> q.size = std.size));
        }
        if (!screen) {
            boolean fillX = at.side == Place.Side.FILL, fillY = at.edge == Place.Edge.FILL;
            number(Lang.t(fillX ? "Luft til højre" : kind == Part.Kind.TEXT ? "Højst bred" : "Bredde"), "w", at.w, 0, Place.FAR, at.w != std.w,
                    v -> change("w", q -> q.w = v), () -> change(null, q -> q.w = std.w));
            if (kind != Part.Kind.TEXT) {
                number(Lang.t(fillY ? "Luft i bunden" : "Højde"), "h", at.h, 0, Place.FAR, at.h != std.h, v -> change("h", q -> q.h = v),
                        () -> change(null, q -> q.h = std.h));
            }
        }
        if (kind == Part.Kind.TEXT || kind == Part.Kind.BOX) {
            Sheet.Seen s = seenPick();
            int without = s == null ? text() : 0xFF000000 | s.argb;
            Runnable reset = () -> change(null, q -> q.rgb = std.rgb);
            swatch(Lang.t("Farve"), at.rgb < 0 ? without : 0xFF000000 | at.rgb, p.part != null && at.rgb != std.rgb, () ->
                    choose(name(p), () -> place(p).rgb, v -> {
                        Place q = place(p);
                        q.rgb = v == -1 ? -1 : v & 0xFFFFFF;
                        put(p, q);
                    }, reset, false, true, without), reset);
        }
        if (kind == Part.Kind.TEXT) {
            toggle(Lang.t("Skygge"), at.shadow, at.shadow != std.shadow, () -> change(null, q -> q.shadow = !q.shadow),
                    () -> change(null, q -> q.shadow = std.shadow));
        }
        small("Sidder fast i");
        choice(Lang.t("Til siden"), SIDES[at.side.ordinal()], at.side != std.side,
                () -> tie(Place.Side.values()[(at.side.ordinal() + 1) % (screen ? 3 : 4)], at.edge), () -> tie(std.side, at.edge));
        choice(Lang.t("Op og ned"), EDGES[at.edge.ordinal()], at.edge != std.edge, () -> {
            int n = (at.edge.ordinal() + 1) % (screen || kind == Part.Kind.TEXT ? 3 : 4);
            tie(at.side, Place.Edge.values()[p.part == Part.BUBBLES && n == 1 ? 2 : n]); // bubbles are at the top or the bottom
        }, () -> tie(at.side, std.edge));
        if (!screen) {
            number(Lang.t("Lag"), "layer", at.layer, -99, 99, at.layer != std.layer, v -> change("layer", q -> q.layer = v),
                    () -> change(null, q -> q.layer = std.layer));
        }
        py += 3;
        if (p.part == null) {
            wide("Lav en kopi", this::copyOwn);
            wide("Slet", this::delete);
        } else if (work.layout.has(p.part)) {
            wide("Nulstil den her", () -> {
                step(null);
                work.layout.reset(p.part);
                save();
            });
        }
    }

    /** What can be put in a text, to be clicked. */
    private void names(Surface s) {
        List<String> all = new ArrayList<String>(java.util.Arrays.asList(s.names));
        all.add("kl");
        int x = px;
        for (String n : all) {
            String shown = "{" + n + "}";
            int wide = c.textWidth(shown);
            if (x + wide > px + pw) {
                x = px;
                py += 12;
            }
            Box b = new Box(x - 2, py, wide + 4, 12);
            c.text(shown, x, py + 2, over(b) ? text() : ThemeKey.TEXT_FAINT.get());
            spot(b, (mx, my) -> {
                insert(shown);
                typing.live.accept(typing.text);
            });
            x += wide + 8;
        }
        py += LINE;
    }

    // ---- choosing a colour

    void choose(String title, java.util.function.IntSupplier get, IntConsumer set, Runnable reset, boolean alpha, boolean none, int without) {
        picker = new Picker();
        picker.title = title;
        picker.get = get;
        picker.set = set;
        picker.reset = reset;
        picker.alpha = alpha;
        picker.none = none;
        picker.without = without;
    }

    static int rgb(float hue, float sat, float val) {
        float s = hue * 6f;
        int part = (int) s % 6;
        float f = s - (int) s, p = val * (1 - sat), q = val * (1 - sat * f), t = val * (1 - sat * (1 - f));
        float r = part == 0 || part == 5 ? val : part == 1 ? q : part == 4 ? t : p;
        float g = part == 1 || part == 2 ? val : part == 3 ? q : part == 0 ? t : p;
        float b = part == 3 || part == 4 ? val : part == 5 ? q : part == 2 ? t : p;
        return Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    private static void split(Picker k, int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float d = max - min;
        k.val = max / 255f;
        if (max > 0) {
            k.sat = d / max;
        }
        if (d > 0) { // grey has no hue: the one from before is kept
            float hue = max == r ? (g - b) / d : max == g ? 2 + (b - r) / d : 4 + (r - g) / d;
            k.hue = (hue / 6f + 1f) % 1f;
        }
    }

    /** @param head with the way back, and what is only for a colour of the theme */
    void colour(Picker k, boolean head) {
        int is = k.get.getAsInt(), shown = k.none && is == -1 ? k.without : k.alpha ? is : 0xFF000000 | is;
        if (shown != k.last) {
            if (rgb(k.hue, k.sat, k.val) != (shown & 0xFFFFFF)) {
                split(k, shown);
            }
            k.last = shown;
        }
        if (head) {
            heading(k.title);
        }

        int cell = 4, across = pw / cell, down = head ? 18 : 11;
        Box sq = new Box(px, py, across * cell, down * cell);
        for (int y = 0; y < down; y++) {
            for (int x = 0; x < across; x++) {
                c.rect(px + x * cell, py + y * cell, cell, cell,
                        0xFF000000 | rgb(k.hue, x / (across - 1f), 1f - y / (down - 1f)));
            }
        }
        int dx = px + Math.round(k.sat * (sq.w - 1)), dy = py + Math.round((1f - k.val) * (sq.h - 1));
        Sheet.frame(c, dx - 3, dy - 3, 7, 7, 0xFF000000);
        Sheet.frame(c, dx - 2, dy - 2, 5, 5, 0xFFFFFFFF);
        slide(k, sq, (x, y) -> {
            k.sat = part(x - sq.x, sq.w);
            k.val = 1f - part(y - sq.y, sq.h);
        });
        py += sq.h + 5;
        Box hue = new Box(px, py, sq.w, 9);
        for (int x = 0; x < hue.w; x += 2) {
            c.rect(px + x, py, 2, 9, 0xFF000000 | rgb(Math.min(0.999f, x / (float) hue.w), 1f, 1f));
        }
        mark(hue, k.hue);
        slide(k, hue, (x, y) -> k.hue = Math.min(0.999f, part(x - hue.x, hue.w)));
        py += 14;
        if (k.alpha) {
            Box a = new Box(px, py, sq.w, 9);
            sample(a, 0);
            for (int x = 0; x < a.w; x += 4) {
                c.rect(px + x, py, Math.min(4, a.w - x), 9, Math.round(255f * x / a.w) << 24 | shown & 0xFFFFFF);
            }
            mark(a, (shown >>> 24) / 255f);
            int[] alpha = {shown >>> 24};
            slideTo(k, a, (x, y) -> alpha[0] = Math.round(255 * part(x - a.x, a.w)), () -> alpha[0]);
            py += 14;
        }
        String hex = k.alpha ? String.format("%08X", shown) : String.format("%06X", shown & 0xFFFFFF);
        c.text("#", px, py + 4, dim());
        field(new Box(px + 8, py + 1, 60, 13), "hex", hex, () -> {
            String[] now = {hex};
            type("hex", hex, 9, s -> now[0] = s, () -> {
                String s = now[0].trim().replaceFirst("^#", "");
                if (!s.equalsIgnoreCase(hex) && s.matches(k.alpha ? "[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8}" : "[0-9A-Fa-f]{6}")) {
                    int v = (int) Long.parseLong(s, 16);
                    set(k, s.length() == 8 ? v : shown & 0xFF000000 | v);
                }
            }, () -> { });
        });
        sample(new Box(px + 74, py + 1, sq.w - 74, 13), shown);
        py += LINE + 5;
        py -= 2;
        swatches(recent(), preset -> set(k, shown & 0xFF000000 | preset & 0xFFFFFF));
        py++;
        if (!head) {
            return;
        }
        if (k.none) {
            wide("Uden egen farve", () -> set(k, -1));
        }
        wide("Nulstil", k.reset);
    }

    private void mark(Box b, float at) {
        int x = b.x + Math.round(at * (b.w - 1));
        c.rect(x - 1, b.y - 1, 3, b.h + 2, 0xFF000000);
        c.rect(x, b.y - 1, 1, b.h + 2, 0xFFFFFFFF);
    }

    private static float part(int at, int of) {
        return Math.max(0f, Math.min(1f, at / (float) Math.max(1, of - 1)));
    }

    private void set(Picker k, int v) {
        if (k.quiet) {
            k.set.accept(v);
            return;
        }
        step(null);
        k.set.accept(v);
        save();
    }

    /** The ready-made ones, and those that are in the theme already. */
    private List<Integer> recent() {
        List<Integer> l = new ArrayList<Integer>();
        for (int p : Style.PRESETS) {
            l.add(p);
        }
        l.add(0xFFFFFF);
        l.add(0);
        for (ThemeKey k : ThemeKey.values()) {
            int v = work.get(k) & 0xFFFFFF;
            if (work.has(k) && k.kind != ThemeKey.Kind.PERCENT && work.get(k) != -1 && !l.contains(v) && l.size() < 16) {
                l.add(v);
            }
        }
        return l;
    }

    private void slide(Picker k, Box b, Press move) {
        slideTo(k, b, (x, y) -> move.at(x, y), () -> k.last >>> 24);
    }

    /** Follows the mouse while it is held, and is one step to undo. */
    private void slideTo(Picker k, Box b, Press move, java.util.function.IntSupplier alpha) {
        spot(b, (x, y) -> {
            stopTyping(true);
            menu = false;
            if (!k.quiet) {
                step(null);
            }
            hold = new Hold() {
                @Override
                void move(int mx, int my) {
                    move.at(mx, my);
                    int v = alpha.getAsInt() << 24 | rgb(k.hue, k.sat, k.val);
                    k.last = k.alpha ? v : 0xFF000000 | v;
                    k.set.accept(k.last);
                    if (!k.quiet) {
                        show();
                    }
                }

                @Override
                void drop() {
                    if (!k.quiet) {
                        save();
                    }
                }
            };
            hold.move(x, y);
        });
    }
}
