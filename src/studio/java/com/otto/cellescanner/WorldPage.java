package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Lines, boxes and labels in the Studio: a small world to click in, and what can be changed about each on the right. */
final class WorldPage {

    private static final String[] TYPES = {"Hel", "Stiplet", "Prikker", "Pile", "Fodspor", "Billede"};
    private static final String[] SHAPES = {"Begge", "Kanter", "Hjørner", "Top", "Flad"};
    private static final String[] PAINTS = {"Én farve", "Afstand", "Puls", "Overgang", "Løber"};
    private static final String[] WALLS = {"Synlig", "Svag", "Skjult"};
    private static final List<String> KINDS = Arrays.asList("Creeper", "Zombie", "Skeleton", "Spider", "CaveSpider", "Enderman", "Blaze", "PigZombie",
            "Slime", "Witch", "Pig", "Cow", "Sheep", "Chicken", "Wolf", "EntityHorse", "Villager", "VillagerGolem", "minecraft:diamond", "minecraft:emerald",
            "minecraft:gold_ingot", "minecraft:iron_ingot", "minecraft:golden_apple", "minecraft:ender_pearl", "minecraft:diamond_sword");

    private final StudioUi ui;
    final WorldView view = new WorldView();
    final Turn turn = new Turn(0f, 34f, 5f, 85f, 19.5f, 5f, 34f);
    /** Finds what the mouse is on, where the graphics card draws the rest. Half as large is enough for that. */
    private final WorldView finder = new WorldView();
    private boolean turning;
    /** What is being changed, or null for all of it. */
    Mark chosen;
    /** What a new colour by name is for, or null. */
    private Marks.Of adding;

    WorldPage(StudioUi ui) {
        this.ui = ui;
    }

    private Marks marks() {
        return ui.theme().marks;
    }

    private void put(String step, Marks m) {
        ui.step(step);
        ui.theme().marks = m;
        ui.save();
    }

    void choose(Mark m) {
        chosen = m;
        adding = null;
    }

    /** The way back to all of it. */
    Runnable up() {
        return chosen == null && adding == null ? null : () -> choose(null);
    }

    // ---- what is seen

    /** @param x where the mouse is, and y */
    void draw(HubCanvas c, Box v, int x0, int y0) {
        turn.step(ui.clock(), turning, ui.soft());
        view.yaw = turn.atYaw;
        view.pitch = turn.atPitch;
        view.far = turn.atFar;
        if (ui.scene() != null) {
            ui.scene().world(v, view, ui.theme(), chosen);
        } else {
            Img i = view.get(ui.theme(), Math.max(1, v.w), Math.max(1, v.h), 2, chosen);
            c.image(i, 0, 0, i.w, i.h, v.x, v.y, v.w, v.h, -1);
        }
        Mark over = !ui.busy() && turn.still() && v.has(x0, y0) ? at(v, x0, y0) : null;
        if (over != null && over != chosen) {
            around(c, v, over, 0x90FFFFFF);
        }
        if (chosen != null) {
            around(c, v, chosen, -1);
        }
        Marks m = marks();
        for (WorldView.Label l : view.labels) {
            float k = 0.7f * m.part(l.mark, Marks.N.WIDTH);
            if (l.mark == Mark.HEARTS) {
                hearts(c, l, v, k * 0.8f);
                continue;
            }
            int wide = c.textWidth(l.text), a = Math.min(255, Math.round((l.plate >>> 24) * m.part(l.mark, Marks.N.OPACITY)));
            int x = Math.round(v.x + l.x * v.w), y = Math.round(v.y + l.y * v.h);
            c.scaled(x, y, k, () -> {
                c.rect(x - wide / 2 - 2, y - 2, wide + 4, 11, a << 24 | l.plate & 0xFFFFFF);
                c.text(l.text, x - wide / 2, y, l.colour);
            });
        }
        arrow(c, v);
        ui.chip(v, chosen == null ? null : StudioNames.of(chosen), over == null ? null : StudioNames.of(over));
    }

    /** Four corners round each of these, so there is no doubt which it is. */
    private void around(HubCanvas c, Box v, Mark m, int argb) {
        List<float[]> all = view.around(m);
        for (WorldView.Label l : view.labels) {
            if (l.mark == m) {
                float wide = (m == Mark.HEARTS ? 74 : c.textWidth(l.text) + 4) * 0.35f * marks().part(m, Marks.N.WIDTH) / v.w;
                all.add(new float[] {l.x - wide, l.y - 2f / v.h, l.x + wide, l.y + 6f / v.h});
            }
        }
        if (m == Mark.PLAYER_ARROW) {
            Box b = arrowBox(v);
            all.add(new float[] {(b.x - v.x) / (float) v.w, (b.y - v.y) / (float) v.h, (b.x + b.w - v.x) / (float) v.w, (b.y + b.h - v.y) / (float) v.h});
        }
        for (float[] b : all) {
            int x0 = v.x + Math.round(b[0] * v.w) - 3, y0 = v.y + Math.round(b[1] * v.h) - 3, x1 = v.x + Math.round(b[2] * v.w) + 3, y1 = v.y + Math.round(b[3] * v.h) + 3;
            int a = Math.min(8, Math.max(3, Math.min(x1 - x0, y1 - y0) / 4));
            for (int i = 0; i < 4; i++) {
                boolean right = i % 2 == 1, low = i > 1;
                c.rect(right ? x1 - a : x0, low ? y1 - 1 : y0, a, 1, argb);
                c.rect(right ? x1 - 1 : x0, low ? y1 - a : y0 + 1, 1, a - 1, argb);
            }
        }
    }

    private void hearts(HubCanvas c, WorldView.Label l, Box v, float k) {
        Img full = marks().picture(Mark.HEARTS, Marks.Slot.PICTURE), half = marks().picture(Mark.HEARTS, Marks.Slot.HALF), empty = marks().picture(Mark.HEARTS, Marks.Slot.EMPTY);
        int hp = Integer.parseInt(l.text), number = c.textWidth(l.text);
        int x0 = Math.round(v.x + l.x * v.w), y = Math.round(v.y + l.y * v.h);
        c.scaled(x0, y, k, () -> {
            int left = x0 - (80 + number + 3) / 2;
            for (int i = 0; i < 10; i++) {
                int x = left + i * 8, is = hp - i * 2;
                if (full == null) {
                    heart(c, x, y, 0xFF2A2A2A, 7);
                    heart(c, x, y, 0xFFE02828, is >= 2 ? 7 : is == 1 ? 4 : 0);
                    continue;
                }
                if (is < 2) {
                    Img e = empty == null ? full : empty;
                    c.image(e, 0, 0, e.w, e.h, x, y, 9, 9, empty == null ? 0x99333333 : -1);
                }
                if (is >= 2 || is == 1 && half != null) {
                    Img f = is == 1 ? half : full;
                    c.image(f, 0, 0, f.w, f.h, x, y, 9, 9, -1);
                } else if (is == 1) {
                    c.image(full, 0, 0, full.w / 2f, full.h, x, y, 4, 9, -1);
                }
            }
            c.text(l.text, left + 83, y, l.colour);
        });
    }

    private static final String[] HEART = {" ## ## ", "#######", "#######", " ##### ", "  ###  ", "   #   "};

    private static void heart(HubCanvas c, int x, int top, int argb, int wide) {
        for (int y = 0; y < HEART.length; y++) {
            for (int i = 0; i < wide; i++) {
                if (HEART[y].charAt(i) == '#') {
                    c.rect(x + i, top + y + 1, 1, 1, argb);
                }
            }
        }
    }

    /** The one that points at somebody who is not in the picture. */
    private void arrow(HubCanvas c, Box v) {
        int is = ui.theme().get(ThemeKey.ESP_ARROW), rgb = is == -1 ? ui.theme().get(ThemeKey.ESP_OTHER) : is;
        int argb = Style.fade(0xFF000000 | rgb, Math.min(1f, marks().part(Mark.PLAYER_ARROW, Marks.N.OPACITY)));
        Box b = arrowBox(v);
        c.scaled(b.x, b.y, marks().part(Mark.PLAYER_ARROW, Marks.N.WIDTH), () -> {
            for (int i = 0; i < 6; i++) {
                c.rect(b.x + i * 2, b.y + 6 - i, 2, 1 + i * 2, argb);
            }
        });
        String d = "24m";
        c.text(d, b.x + b.w + 3, b.y + b.h / 2 - 4, 0xFF000000 | ui.theme().get(ThemeKey.ESP_DISTANCE));
    }

    private Box arrowBox(Box v) {
        float k = marks().part(Mark.PLAYER_ARROW, Marks.N.WIDTH);
        return new Box(v.x + 8, v.y + v.h / 2 - Math.round(6 * k), Math.max(4, Math.round(12 * k)), Math.max(4, Math.round(13 * k)));
    }

    /** What is at this spot, or null. */
    Mark at(Box v, int x, int y) {
        if (arrowBox(v).has(x, y)) {
            return Mark.PLAYER_ARROW;
        }
        for (int i = view.labels.size() - 1; i >= 0; i--) {
            WorldView.Label l = view.labels.get(i);
            float k = 0.7f * marks().part(l.mark, Marks.N.WIDTH), wide = (l.mark == Mark.HEARTS ? 74 : l.text.length() * 6 + 4) * k / 2;
            float dx = x - v.x - l.x * v.w, dy = y - v.y - l.y * v.h;
            if (Math.abs(dx) <= wide && dy >= -2 * k && dy <= 9 * k) {
                return l.mark;
            }
        }
        finder.yaw = turn.atYaw;
        finder.pitch = turn.atPitch;
        finder.far = turn.atFar;
        finder.find(ui.theme(), Math.max(1, v.w), Math.max(1, v.h));
        return finder.at((x - v.x + 0.5) / v.w, (y - v.y + 0.5) / v.h);
    }

    StudioUi.Hold around(Box v, int x, int y) {
        float yaw0 = turn.atYaw, pitch0 = turn.atPitch;
        turning = true;
        return new StudioUi.Hold() {
            private boolean turned;

            @Override
            void move(int mx, int my) {
                turned |= Math.abs(mx - x) + Math.abs(my - y) > 3;
                if (turned) {
                    turn.to(yaw0 - (mx - x) * 0.6f, pitch0 + (my - y) * 0.5f);
                }
            }

            @Override
            void drop() {
                turning = false;
                if (!turned) {
                    choose(at(v, x, y));
                    ui.settingsTab();
                }
            }
        };
    }

    void zoom(int n) {
        turn.zoom(n);
    }

    // ---- what can be changed

    void settings() {
        if (chosen != null) {
            one(chosen);
        } else if (adding != null) {
            names();
        } else {
            all();
        }
    }

    private void all() {
        ui.heading(StudioNames.of(Surface.WORLD));
        ui.wide("Samme farve til alle", () -> {
            Runnable back = () -> {
                ui.step(null);
                for (Mark m : Mark.values()) {
                    if (line(m)) {
                        ui.theme().reset(m.key);
                    }
                }
                ui.save();
            };
            ui.choose(Lang.t("Samme farve til alle"), () -> ui.theme().get(ThemeKey.ROUTE), v -> {
                for (Mark m : Mark.values()) {
                    if (line(m)) {
                        ui.theme().set(m.key, m.key.kind == ThemeKey.Kind.ARGB ? ui.theme().get(m.key) & 0xFF000000 | v & 0xFFFFFF : v & 0xFFFFFF);
                    }
                }
            }, back, false, false, 0xFFFFFFFF);
        });
        int set = -1;
        for (int i = 0; i < MineOverlay.THEMES.length; i++) {
            Theme t = ui.theme().copy("");
            MineOverlay.THEMES[i].into(t);
            set = t.sameLook(ui.theme()) ? i : set;
        }
        int at = set;
        ui.choice("Auto Mine", at < 0 ? "Egne" : MineOverlay.THEMES[at].name, at != 0, () -> mine((at + 1) % MineOverlay.THEMES.length), () -> mine(0));

        ui.small("Egen farve til");
        Marks m = marks();
        for (Map.Entry<String, Integer> e : m.names.entrySet()) {
            Runnable off = () -> put(null, marks().with(e.getKey(), -1));
            ui.swatch(called(e.getKey()), 0xFF000000 | e.getValue(), true, () -> pick(e.getKey()), off);
        }
        ui.wide("+ En spiller", () -> adding = Marks.Of.PLAYER);
        ui.wide("+ Et mob eller en ting", () -> adding = Marks.Of.KIND);
        ui.wide("+ En blok", () -> adding = Marks.Of.BLOCK);
        if (!m.isPlain()) {
            ui.gap(4);
            ui.wide("Nulstil alle streger", () -> put(null, Marks.PLAIN));
        }
    }

    /** Whether it is a line or a box with one colour. */
    private static boolean line(Mark m) {
        return m.key != null && m.key.kind != ThemeKey.Kind.MAYBE && m.kind != Mark.Kind.SIGN && m.kind != Mark.Kind.HEARTS;
    }

    private void mine(int set) {
        ui.step(null);
        MineOverlay.THEMES[set].into(ui.theme());
        ui.save();
    }

    /** "block/minecraft:diamond_ore": Diamond ore. */
    private static String called(String id) {
        String s = id.substring(id.indexOf('/') + 1);
        if (id.startsWith(Marks.Of.PLAYER.id)) {
            return s;
        }
        s = s.replaceFirst("^minecraft:", "").replaceFirst("^entity", "").replace('_', ' ');
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void pick(String id) {
        adding = null;
        ui.choose(called(id), () -> marks().names.containsKey(id) ? marks().names.get(id) : 0xFFFFFF, v -> ui.theme().marks = marks().with(id, v & 0xFFFFFF),
                () -> put(null, marks().with(id, -1)), false, false, 0xFFFFFFFF);
    }

    private void names() {
        Marks.Of of = adding;
        ui.heading(Lang.t(of == Marks.Of.PLAYER ? "En spiller" : of == Marks.Of.BLOCK ? "En blok" : "Et mob eller en ting"));
        ui.ask("world-name", Lang.t("Skriv navnet"), of == Marks.Of.PLAYER ? 16 : 60, s -> {
            if (!s.trim().isEmpty()) {
                pick(Marks.id(of, of == Marks.Of.BLOCK && s.indexOf(':') < 0 ? "minecraft:" + s.trim().replace(' ', '_') : s));
            }
        });
        if (of == Marks.Of.PLAYER) {
            ui.small("Følger ikke med, når du deler");
            return;
        }
        List<String> l = new ArrayList<String>(of == Marks.Of.BLOCK ? BlockEsp.COMMON : KINDS);
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (of == Marks.Of.BLOCK && cfg != null && cfg.blockEspBlocks != null) {
            for (String b : cfg.blockEspBlocks) {
                if (!l.contains(b)) {
                    l.add(0, b);
                }
            }
        }
        for (String s : l) {
            ui.line(called(Marks.id(of, s)), false, () -> pick(Marks.id(of, s)));
        }
    }

    // ---- one of them

    private void one(Mark m) {
        ui.heading(StudioNames.of(m));
        for (ThemeKey k : keys(m)) {
            ui.key(k);
        }
        if (m.has(Marks.C.WALKED)) {
            colour("Gået", m, Marks.C.WALKED);
            colour("Hop og stiger", m, Marks.C.JUMP);
            colour("Målet", m, Marks.C.GOAL);
        }
        Marks is = marks();
        boolean label = m.kind == Mark.Kind.SIGN || m.kind == Mark.Kind.HEARTS || m.kind == Mark.Kind.KILL;
        ui.small("Stil");
        choice("Type", m, Marks.N.TYPE, TYPES, m.types());
        if (is.get(m, Marks.N.TYPE) == Marks.PICTURES) {
            slot("Billede", m, Marks.Slot.PICTURE);
        }
        choice("Form", m, Marks.N.SHAPE, SHAPES, SHAPES.length);
        choice("Farvetype", m, Marks.N.PAINT, PAINTS, m.paints());
        int paint = is.get(m, Marks.N.PAINT);
        if (paint != Marks.ONE && m.has(Marks.N.PAINT)) {
            colour("Anden farve", m, Marks.C.SECOND);
        }
        if (m.kind == Mark.Kind.KILL || paint == Marks.PULSE || paint == Marks.FLOW) {
            number("Fart %", m, Marks.N.SPEED);
        }
        number(label ? "Størrelse %" : m.kind == Mark.Kind.OUTLINE && is.image(m, Marks.Slot.PICTURE) != null ? "Størrelse %" : "Tykkelse %", m, Marks.N.WIDTH);
        number(m.kind == Mark.Kind.SIGN && m != Mark.PLAYER_ARROW ? "Baggrund %" : "Synlig %", m, Marks.N.OPACITY);
        number("Fyld %", m, Marks.N.FILL);
        number("Antal %", m, Marks.N.AMOUNT);
        number("Tyngde %", m, Marks.N.GRAVITY);
        choice("Bag vægge", m, Marks.N.WALLS, WALLS, WALLS.length);
        number("Over jorden", m, Marks.N.HEIGHT);
        number("Rækkevidde", m, Marks.N.RANGE);
        if (m.kind == Mark.Kind.HEARTS) {
            slot("Helt hjerte", m, Marks.Slot.PICTURE);
            if (is.image(m, Marks.Slot.PICTURE) != null) {
                slot("Halvt hjerte", m, Marks.Slot.HALF);
                slot("Tomt hjerte", m, Marks.Slot.EMPTY);
            }
        } else if (m.kind == Mark.Kind.KILL || m.kind == Mark.Kind.OUTLINE) {
            slot("Eget billede", m, Marks.Slot.PICTURE);
        }
        if (m.kind == Mark.Kind.PLAYER) {
            ui.small("Formen vælges i ESP");
        }
        if (is.own(m)) {
            ui.gap(4);
            ui.wide("Nulstil stilen", () -> put(null, marks().without(m)));
        }
    }

    /** Every colour that has to do with it. */
    static List<ThemeKey> keys(Mark m) {
        List<ThemeKey> l = new ArrayList<ThemeKey>();
        if (m.key != null) {
            l.add(m.key);
        }
        switch (m) {
            case FRIEND: case STAFF: case OTHER:
                l.addAll(Arrays.asList(ThemeKey.ESP_FILL, ThemeKey.ESP_HIT, ThemeKey.ESP_GLOW, ThemeKey.ESP_EDGE));
                break;
            case PLAYER_ARROW: l.add(ThemeKey.ESP_DISTANCE); break;
            case NAME: l.addAll(Arrays.asList(ThemeKey.NAME_PLATE, ThemeKey.SIGNAL_LABEL)); break;
            case BLOCK_LABEL: l.add(ThemeKey.BLOCK_DISTANCE); break;
            case AIM_RING: l.add(ThemeKey.AIM_LOCKED); break;
            case AIM_MARK: l.add(ThemeKey.AIM_BLINK); break;
            case BLOCKS: case BLOCK_LINE:
                for (int i = ThemeKey.BLOCK_CHEST.ordinal(); i <= ThemeKey.BLOCK_ITEM.ordinal(); i++) {
                    l.add(ThemeKey.values()[i]);
                }
                break;
            case KILL:
                for (ThemeKey k : ThemeKey.values()) {
                    if (k.id.startsWith("kill.")) {
                        l.add(k);
                    }
                }
                break;
            default:
        }
        return l;
    }

    private void number(String danish, Mark m, Marks.N n) {
        if (m.has(n)) {
            String id = "world-" + m.id + n.id;
            ui.number(Lang.t(danish), id, marks().get(m, n), n.least, n.most, marks().get(m, n) != m.plain(n), v -> put(id, marks().with(m, n, v)),
                    () -> put(null, marks().with(m, n, m.plain(n))));
        }
    }

    private void choice(String danish, Mark m, Marks.N n, String[] names, int count) {
        if (m.has(n)) {
            int is = marks().get(m, n);
            ui.choice(Lang.t(danish), names[is], is != m.plain(n), () -> put(null, marks().with(m, n, (marks().get(m, n) + 1) % count)),
                    () -> put(null, marks().with(m, n, m.plain(n))));
        }
    }

    private void colour(String danish, Mark m, Marks.C k) {
        int is = marks().get(m, k), without = m.key == null ? 0xFFFFFF : ui.theme().get(m.key);
        Runnable reset = () -> put(null, marks().with(m, k, -1));
        ui.swatch(Lang.t(danish), is == -1 ? 0 : 0xFF000000 | is, is != -1,
                () -> ui.choose(Lang.t(danish), () -> marks().get(m, k), v -> ui.theme().marks = marks().with(m, k, v), reset, false, true, 0xFF000000 | without), reset);
    }

    private void slot(String danish, Mark m, Marks.Slot s) {
        ui.slot(Lang.t(danish), marks().picture(m, s), marks().image(m, s) != null, () -> ui.want(Marks.Slot.MOST, f -> picture(m, s, f)), () -> put(null, marks().with(m, s, null)));
    }

    void picture(Mark m, Marks.Slot s, Film f) {
        Marks to = marks().with(m, s, Pictures.add(f));
        put(null, m.kind == Mark.Kind.ROUTE ? to.with(m, Marks.N.TYPE, Marks.PICTURES) : to);
    }

    /** One that is copied: for what is chosen, if that can have one. */
    boolean pasted(Film f) {
        if (chosen == null || !chosen.has(Marks.Slot.PICTURE)) {
            return false;
        }
        picture(chosen, Marks.Slot.PICTURE, f);
        return true;
    }
}
