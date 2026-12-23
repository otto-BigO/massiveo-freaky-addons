package com.otto.cellescanner;

import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Icon Studio: one icon in large squares, with the tools on the left and
 * colours, states and frames on the right. Every stroke goes straight into the
 * theme, so undo is the Studio's own. Nothing is written before the first one.
 */
final class IconEditor {

    enum Tool {
        PENCIL("Blyant", Keyboard.KEY_B), ERASER("Viskelæder", Keyboard.KEY_E), FILL("Fyld ud", Keyboard.KEY_G), LINE("Streg", Keyboard.KEY_L),
        BOX("Firkant", Keyboard.KEY_R), CIRCLE("Cirkel", Keyboard.KEY_C), PICK("Tag farve", Keyboard.KEY_I), MOVE("Flyt", Keyboard.KEY_V);

        final String danish;
        final int key;

        Tool(String danish, int key) {
            this.danish = danish;
            this.key = key;
        }
    }

    /** What icons somebody has put in themselves are called, with a number after. */
    static final String OWN = "egen-";
    static final String[] STATES = {"Normal", "Mus over", "Til", "Fra"};
    /** The largest a tool may be put outside the icon and still count. */
    private static final int LINE = StudioUi.LINE;

    final String id;
    private final StudioUi ui;
    Tool tool = Tool.PENCIL;
    Icon.State state = Icon.State.NORMAL;
    int frame;
    int colour = -1;
    boolean mirror, filled;
    /** Choosing what to start from. */
    boolean starting;
    String search = "";
    /** While the mouse is held: what it will be when it is let go of. */
    private int[] live;
    private final StudioUi.Picker picker = new StudioUi.Picker();
    private Box grid = new Box(0, 0, 1, 1);

    /** Whether it is one of the game's own pictures. Those have no states, and are one picture. */
    private final boolean game;

    IconEditor(StudioUi ui, String id, boolean game) {
        this.ui = ui;
        this.id = id;
        this.game = game;
        picker.get = () -> colour;
        picker.set = v -> {
            colour = 255 << 24 | v;
            if (tool == Tool.ERASER || tool == Tool.PICK || tool == Tool.MOVE) {
                tool = Tool.PENCIL;
            }
        };
        picker.quiet = true;
        int[] a = icon().get(state, 0);
        for (int p : a) {
            if (p >>> 24 == 255) {
                colour = p;
                break;
            }
        }
    }

    // ---- the icon ----------------------------------------------------------------------

    /** The theme's, or ours in the colours it has now, which is not in the theme before something is changed. */
    Icon icon() {
        if (game) {
            return picture();
        }
        Icon own = ui.theme().icons.get(id);
        return own != null ? own : ours(id);
    }

    private Icon drawn;
    private Object drawnOf;

    /** What is there now, or the game's own as long as nothing is. */
    private Icon picture() {
        String name = ui.theme().game.get(id).image;
        Film f = name == null ? null : Pictures.get(name);
        Object of = Arrays.asList(name, f != null);
        if (!of.equals(drawnOf)) {
            drawnOf = of;
            Img i = f != null ? f.frames[0] : GamePage.own(id);
            drawn = i == null ? Icon.of(16, new int[256]) : square(i, Math.min(64, Math.min(i.w, i.h)));
        }
        return drawn;
    }

    private static Icon square(Img i, int size) {
        return Icon.of(size, GameLook.cover(i, size, size).argb);
    }

    /** Another one to go on with. */
    void photo(Img i) {
        start(game ? square(i, Math.min(64, Math.min(i.w, i.h))) : from(i, 32));
    }

    private boolean own() {
        return game ? ui.theme().game.get(id).image != null : ui.theme().icons.containsKey(id);
    }

    private Icon ours;
    private int oursFor;

    private Icon ours(String id) {
        int accent = ui.theme().get(ThemeKey.ACCENT) & 0xFFFFFF;
        if (ours == null || oursFor != accent) {
            oursFor = accent;
            ours = from(id, ui.theme());
        }
        return ours;
    }

    /** One of ours, as somebody would have drawn it. A blank one when there is none. */
    static Icon from(String id, Theme t) {
        Img i = Icons.OURS.get(id);
        if (i == null) {
            return Icon.of(16, new int[256]);
        }
        int accent = 255 << 24 | t.get(ThemeKey.ACCENT), plain = 255 << 24 | t.get(ThemeKey.ICON_HOVER);
        int[] a = new int[i.argb.length], on = new int[a.length];
        for (int n = 0; n < a.length; n++) {
            a[n] = i.argb[n] == 0 ? 0 : Img.times(i.argb[n], plain);
            on[n] = i.argb[n] == 0 ? 0 : Img.times(i.argb[n], accent);
        }
        return Icon.of(i.w, a).with(Icon.State.ON, 0, on).accent(accent);
    }

    /** A picture as an icon this large: the middle of it, as a square. */
    static Icon from(Img i, int size) {
        int side = Math.min(i.w, i.h), x0 = (i.w - side) / 2, y0 = (i.h - side) / 2;
        int[] a = new int[side * side];
        for (int y = 0; y < side; y++) {
            System.arraycopy(i.argb, (y + y0) * i.w + x0, a, y * side, side);
        }
        a = new Img(side, side, a, false).sized(size, size).argb.clone();
        for (int n = 0; n < a.length; n++) {
            a[n] = a[n] >>> 24 < 40 ? 0 : a[n];
        }
        return Icon.of(size, a);
    }

    void put(Icon now) {
        if (game) {
            if (!now.equals(icon()) || !own()) {
                ui.step(null);
                String name = Pictures.add(new Film(new Img[] {new Img(now.size, now.size, now.get(Icon.State.NORMAL, 0), false)}, 1000));
                ui.theme().game = ui.theme().game.image(id, name);
                ui.save();
            }
            return;
        }
        if (!now.equals(icon()) || !ui.theme().icons.containsKey(id)) {
            ui.step(null);
            ui.theme().icon(id, now);
            ui.save();
        }
        frame = Math.min(frame, icon().frames - 1);
    }

    private int[] shown() {
        return live != null ? live : icon().get(state, frame);
    }

    private void apply(int[] a) {
        if (!Arrays.equals(a, icon().get(state, frame))) {
            put(icon().with(state, frame, a));
        }
    }

    /** The mouse on a square. Those outside the icon have numbers too. */
    int[] cell(int mx, int my) {
        float k = grid.w / (float) icon().size;
        return new int[] {(int) Math.floor((mx - grid.x) / k), (int) Math.floor((my - grid.y) / k)};
    }

    /** Where on the screen the middle of a square is. */
    int[] middle(int x, int y) {
        float k = grid.w / (float) icon().size;
        return new int[] {(int) (grid.x + (x + 0.5f) * k), (int) (grid.y + (y + 0.5f) * k)};
    }

    private void press(int mx, int my) {
        ui.stopTyping(true);
        int size = icon().size;
        int[] at = cell(mx, my), from = icon().get(state, frame);
        if (tool == Tool.PICK) {
            if (at[0] >= 0 && at[1] >= 0 && at[0] < size && at[1] < size && from[at[1] * size + at[0]] >>> 24 != 0) {
                colour = from[at[1] * size + at[0]];
                tool = Tool.PENCIL;
            }
            return;
        }
        if (tool == Tool.FILL) {
            apply(Pixels.fill(from, size, at[0], at[1], colour, mirror));
            return;
        }
        live = from.clone();
        ui.hold(new StudioUi.Hold() {
            int[] last = at;

            @Override
            void move(int mx, int my) {
                int[] now = cell(mx, my);
                switch (tool) {
                    case PENCIL:
                    case ERASER:
                        live = Pixels.line(live, size, last[0], last[1], now[0], now[1], tool == Tool.ERASER ? 0 : colour, mirror);
                        last = now;
                        break;
                    case LINE: live = Pixels.line(from, size, at[0], at[1], now[0], now[1], colour, mirror); break;
                    case BOX: live = Pixels.box(from, size, at[0], at[1], now[0], now[1], colour, filled, mirror); break;
                    case CIRCLE: live = Pixels.circle(from, size, at[0], at[1], now[0], now[1], colour, filled, mirror); break;
                    default: live = Pixels.moved(from, size, now[0] - at[0], now[1] - at[1]);
                }
            }

            @Override
            void drop() {
                int[] a = live;
                live = null;
                apply(a);
            }
        });
        ui.drag(mx, my, false);
    }

    boolean key(char ch, int key, boolean ctrl) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (starting && (game || own())) {
                starting = false;
            } else {
                ui.edit(null);
            }
            return true;
        }
        if (ctrl) {
            return false;
        }
        int size = icon().size;
        int[] a = icon().get(state, frame);
        switch (key) {
            case Keyboard.KEY_LEFT: apply(Pixels.moved(a, size, -1, 0)); return true;
            case Keyboard.KEY_RIGHT: apply(Pixels.moved(a, size, 1, 0)); return true;
            case Keyboard.KEY_UP: apply(Pixels.moved(a, size, 0, -1)); return true;
            case Keyboard.KEY_DOWN: apply(Pixels.moved(a, size, 0, 1)); return true;
            case Keyboard.KEY_COMMA: frame = Math.max(0, frame - 1); return true;
            case Keyboard.KEY_PERIOD: frame = Math.min(icon().frames - 1, frame + 1); return true;
            case Keyboard.KEY_M: mirror = !mirror; return true;
            case Keyboard.KEY_DELETE:
            case Keyboard.KEY_BACK: apply(new int[a.length]); return true;
            default:
                for (Tool t : Tool.values()) {
                    if (t.key == key) {
                        tool = t;
                        return true;
                    }
                }
                return false;
        }
    }

    // ---- drawing -----------------------------------------------------------------------

    private int[] madeOf, madeBefore;
    private Img made, before;
    private static final Map<Integer, Img> SQUARES = new HashMap<Integer, Img>();

    /** What cannot be seen, as it is shown everywhere: two greys. */
    private static Img squares(int size) {
        Img i = SQUARES.get(size);
        if (i == null) {
            int[] a = new int[size * size];
            for (int n = 0; n < a.length; n++) {
                a[n] = (n % size + n / size) % 2 == 0 ? 0xFF3A3F49 : 0xFF333842;
            }
            SQUARES.put(size, i = new Img(size, size, a, false));
        }
        return i;
    }

    void canvas(Box v) {
        HubCanvas c = ui.canvas();
        Icon icon = icon();
        int size = icon.size;
        frame = Math.min(frame, icon.frames - 1);
        int k = Math.max(1, (Math.min(v.w, v.h) - 24) / size);
        grid = new Box(v.x + (v.w - k * size) / 2, v.y + (v.h - k * size) / 2, k * size, k * size);
        c.rect(v.x, v.y, v.w, v.h, ui.behind());
        c.image(squares(size), 0, 0, size, size, grid.x, grid.y, grid.w, grid.h, -1);
        if (frame > 0) {
            int[] b = icon.get(state, frame - 1);
            if (before == null || !Arrays.equals(b, madeBefore)) {
                madeBefore = b;
                before = new Img(size, size, b, false);
            }
            c.image(before, 0, 0, size, size, grid.x, grid.y, grid.w, grid.h, 0x40FFFFFF);
        }
        int[] a = shown();
        if (made == null || !Arrays.equals(a, madeOf)) {
            madeOf = a;
            made = new Img(size, size, a, false);
        }
        c.image(made, 0, 0, size, size, grid.x, grid.y, grid.w, grid.h, -1);
        for (int i = 0; k > 3 && i <= size; i++) {
            int col = i % 4 == 0 ? 0x30FFFFFF : 0x14FFFFFF;
            c.rect(grid.x + i * k, grid.y, 1, grid.h, col);
            c.rect(grid.x, grid.y + i * k, grid.w, 1, col);
        }
        if (mirror) {
            c.rect(grid.x + grid.w / 2, grid.y - 4, 1, grid.h + 8, 0xFF000000 | Style.getAccentColor());
        }
        int[] at = cell(ui.mouseX(), ui.mouseY());
        if (!ui.busy() && v.has(ui.mouseX(), ui.mouseY()) && at[0] >= 0 && at[1] >= 0 && at[0] < size && at[1] < size) {
            Sheet.frame(c, grid.x + at[0] * k, grid.y + at[1] * k, k + 1, k + 1, 0xFFFFFFFF);
        }
        ui.spot(v, this::press);
    }

    /** @param narrow there is no panel on the left, so this goes above the rest */
    void tools(boolean narrow) {
        for (Tool t : Tool.values()) {
            ui.line(t.danish, tool == t, () -> tool = t);
        }
        ui.gap(3);
        ui.toggle(Lang.t("Spejl"), mirror, false, () -> mirror = !mirror, () -> { });
        if (tool == Tool.BOX || tool == Tool.CIRCLE) {
            ui.toggle(Lang.t("Fyldt"), filled, false, () -> filled = !filled, () -> { });
        }
        ui.gap(3);
        int size = icon().size;
        ui.line("Vend om", false, () -> apply(Pixels.flipped(icon().get(state, frame), size, false)));
        ui.line("Vend på hovedet", false, () -> apply(Pixels.flipped(icon().get(state, frame), size, true)));
        ui.line("Drej", false, () -> apply(Pixels.turned(icon().get(state, frame), size)));
        ui.line("Tøm", false, () -> apply(new int[size * size]));
        if (narrow) {
            ui.gap(4);
        }
    }

    void settings() {
        if (starting) {
            begin();
            return;
        }
        Icon icon = icon();
        ui.heading(game ? GamePage.title(id) : title(id));
        ui.preview(icon, state);
        if (game) {
            simple(icon);
            return;
        }

        String[] words = STATES;
        for (int i = 0; i < 4; i++) {
            Icon.State s = Icon.State.values()[i];
            ui.line(words[i] + (icon.has(s) ? "" : " (auto)"), state == s, () -> state = s);
        }
        if (state != Icon.State.NORMAL && icon.has(state)) {
            ui.wide("Lav den automatisk", () -> put(icon().without(state)));
        }
        ui.gap(4);

        ui.colour(picker, false);
        int rgb = colour & 0xFFFFFF;
        ui.toggle(Lang.t("Følger temaets farve"), icon.accent == rgb, false, () -> put(icon().accent(icon().accent == rgb ? -1 : rgb)), () -> { });
        ui.swatches(used(icon), p -> picker.set.accept(p));

        ui.small("Bevægelse");
        ui.number(Lang.t("Billede"), "frame", frame + 1, 1, icon.frames, false, v -> frame = v - 1, () -> { });
        if (icon.frames < Icon.FRAMES) {
            ui.wide("Et billede mere", () -> {
                put(icon().more(frame));
                frame = Math.min(icon().frames - 1, frame + 1);
            });
        }
        if (icon.frames > 1) {
            ui.wide("Fjern billedet", () -> put(icon().fewer(frame)));
            ui.number(Lang.t("Tid pr. billede"), "ms", icon.ms, 20, 5000, false, v -> put(icon().speed(v)), () -> { });
        }

        ui.small("Ikonet");
        ui.choice(Lang.t("Størrelse"), icon.size + " x " + icon.size, false, () -> {
            int n = Arrays.binarySearch(Icon.SIZES, icon().size);
            put(icon().sized(Icon.SIZES[(n + 1) % Icon.SIZES.length]));
        }, () -> { });
        ui.wide("Start fra noget andet", () -> starting = true);
        if (id.startsWith(OWN)) {
            ui.wide("Slet ikonet", () -> ui.deleteIcon(id));
        } else if (ui.theme().icons.containsKey(id)) {
            ui.wide("Moddens eget ikon", () -> {
                ui.step(null);
                ui.theme().icon(id, null);
                ui.save();
                state = Icon.State.NORMAL;
                frame = 0;
            });
        }
        ui.gap(3);
        ui.wide("Færdig", () -> ui.edit(null));
    }

    private void simple(Icon icon) {
        ui.colour(picker, false);
        ui.swatches(used(icon), p -> picker.set.accept(p));
        ui.small("Billedet");
        ui.choice(Lang.t("Størrelse"), icon.size + " x " + icon.size, false, () -> {
            int next = 16;
            for (int s : new int[] {64, 32, 16}) {
                next = s > icon().size ? s : next;
            }
            put(square(new Img(icon().size, icon().size, icon().get(state, 0), false), next));
        }, () -> { });
        ui.wide("Start fra noget andet", () -> starting = true);
        if (own()) {
            ui.wide("Minecrafts eget", () -> {
                ui.step(null);
                ui.theme().game = ui.theme().game.image(id, null);
                ui.save();
            });
        }
        ui.gap(3);
        ui.wide("Færdig", () -> ui.edit(null));
    }

    /** What to start from: one of ours, a thing from the game, or a photo. */
    private void begin() {
        ui.heading(Lang.t("Start fra"));
        ui.wide("Et foto", () -> ui.want(f -> photo(f.frames[0])));
        ui.wide(game ? "Et tomt billede" : "Et tomt ikon", () -> start(Icon.of(16, new int[256])));
        if (!game) {
            ui.small("Moddens ikoner");
            ui.icons(new ArrayList<String>(Icons.OURS.keySet()), id, one -> start(from(one, ui.theme())));
        }
        ui.small("Ting fra Minecraft");
        ui.search("things", search, s -> search = s);
        List<StudioUi.Thing> found = ui.things(search);
        ui.things(found, t -> start(game ? square(t.look, Math.min(64, t.look.w)) : from(t.look, 16)));
        ui.gap(4);
        ui.wide("Fortryd", () -> {
            starting = false;
            if (!ui.theme().icons.containsKey(id) && id.startsWith(OWN)) {
                ui.edit(null);
            }
        });
    }

    void start(Icon i) {
        state = Icon.State.NORMAL;
        frame = 0;
        starting = false;
        put(i);
    }

    static String title(String id) {
        if (id.equals(Icons.GEAR)) {
            return StudioNames.of(Part.HEAD_GEAR);
        }
        if (id.equals(Icons.GITHUB)) {
            return StudioNames.of(Part.HEAD_GITHUB);
        }
        if (id.equals(Icons.MOD)) {
            return Lang.t("Andre beskeder");
        }
        for (Hub.Entry e : HubList.all()) {
            if (Icons.slug(e.name).equals(id)) {
                return Lang.t(e.name);
            }
        }
        return id.startsWith(OWN) ? Lang.t("Eget ikon") + " " + id.substring(OWN.length()) : id;
    }

    /** The colours that are in it, those there are most of first. */
    private List<Integer> used(Icon icon) {
        Map<Integer, Integer> n = new HashMap<Integer, Integer>();
        for (int p : icon.get(state, frame)) {
            if (p >>> 24 != 0) {
                n.merge(255 << 24 | p, 1, Integer::sum);
            }
        }
        List<Integer> l = new ArrayList<Integer>(n.keySet());
        l.sort((a, b) -> n.get(b).equals(n.get(a)) ? Integer.compare(a, b) : n.get(b) - n.get(a));
        return l.subList(0, Math.min(16, l.size()));
    }
}
