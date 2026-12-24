package com.otto.cellescanner;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Minecraft's own pictures in the Studio, on four surfaces: blocks and items,
 * what is on the screen while playing, what is worn, and the hand.
 */
final class GamePage {

    private static final String[] FINE = {"16", "32", "64", "128", "256"};
    /** Grey in the file: the game makes them green. */
    private static final String GREEN = "blocks/(grass_top|leaves_.*|tallgrass|fern|double_plant_(grass|fern)_.*|vine|waterlily)";
    private static final int GRASS = 0xFF7DB455;
    private static final String[] SETS = {"diamond-4", "diamond-3", "diamond-2", "diamond-1", "diamond-0", "iron-4", "iron-3", "iron-2", "iron-0", "gold-0",
            "chainmail-0"};

    private final StudioUi ui;
    /** "blocks/stone": what is being changed, or null. */
    String block;
    /** The others on the same block. */
    private List<String> sides = new ArrayList<String>();
    private String search = "";
    Game.Slot slot = Game.Slot.HOTBAR;
    /** One of the sets, or "skin" or "cape". */
    String worn = "diamond-4";
    final Turn turn = new Turn(35f, 28f, 80f);
    private boolean turning;
    private boolean behind;
    private final CubeView cube = new CubeView();
    /** Where everything is on the canvas, to be clicked. */
    private final Map<Game.Slot, Box> places = new LinkedHashMap<Game.Slot, Box>();

    GamePage(StudioUi ui) {
        this.ui = ui;
    }

    /** The game's own to begin drawing from. */
    static Img own(String key) {
        for (Game.Slot s : Game.Slot.values()) {
            if (s.key.equals(key)) {
                Img sheet = GameLook.at(s) == null ? null : GameArt.get(GameLook.sheet(s));
                // The crosshair has its middle in the middle of 15.
                return sheet == null ? null : GameLook.crop(sheet, s == Game.Slot.CROSSHAIR ? new int[] {0, 0, 15, 15} : GameLook.at(s));
            }
        }
        Img i = GameArt.tile("minecraft:" + key);
        return i != null && key.matches(GREEN) ? green(i) : i;
    }

    private static Img green(Img own) {
        int[] a = new int[own.argb.length];
        for (int n = 0; n < a.length; n++) {
            a[n] = Img.times(own.argb[n], GRASS);
        }
        return new Img(own.w, own.h, a, false);
    }

    static String title(String key) {
        for (Game.Slot s : Game.Slot.values()) {
            if (s.key.equals(key)) {
                return StudioNames.of(s);
            }
        }
        return name(key);
    }

    private Game game() {
        return ui.theme().game;
    }

    private void put(String step, Game g) {
        ui.step(step);
        ui.theme().game = g;
        ui.save();
    }

    /** Whether this can be put in: there are only so many. */
    private boolean room(String key) {
        if (game().swaps.size() < Game.MOST || game().swaps.containsKey(key)) {
            return true;
        }
        ui.say("Der er ikke plads til flere i temaet.");
        return false;
    }

    // ---- what things look like now

    /** Made anew only when what it is made of is another. */
    private final Map<String, Object[]> made = new HashMap<String, Object[]>();

    private Img made(String id, Object of, java.util.function.Supplier<Img> make) {
        Object[] was = made.get(id);
        if (was == null || !was[0].equals(of)) {
            if (was != null) {
                HubGl.forget((Img) was[1]);
            }
            Img i = make.get();
            made.put(id, was = new Object[] {of, i});
        }
        return (Img) was[1];
    }

    private static Img still(String image) {
        Film f = Pictures.get(image);
        return f == null ? null : f.frames[0];
    }

    /** A block or an item as it is with the theme. Null when there is no such one. */
    Img look(String key) {
        Img own = GameArt.tile("minecraft:" + key);
        Game.Swap s = game().get(key);
        Img picture = game().picture(key);
        if (own == null) {
            return null;
        }
        if (s.isNothing()) {
            return key.matches(GREEN) ? made(key, own, () -> green(own)) : own;
        }
        return made(key, Arrays.asList(own, s, picture == null ? "" : picture, game().fine()),
                () -> GameLook.tile(own, picture, s.tint, GameLook.side(own, picture, game().fine())));
    }

    /** "log_oak_top": Log oak top. */
    static String name(String key) {
        String s = key.substring(key.indexOf('/') + 1).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** The top, the bottom and the four sides of the block it is on, as far as the names say. */
    String[] faces(String key) {
        String on = key.replaceFirst("_(top|side|bottom|end|front.*|inside|normal|carved)$", "");
        String side = there(on + "_side", there(on + "_normal", there(on, key))), top = there(on + "_top", there(on + "_end", side)),
                bottom = there(on + "_bottom", on.equals("blocks/grass") ? "blocks/dirt" : top), front = side;
        for (String s : sides) {
            top = s.equals(on + "_top") ? s : top;
        }
        if (key.contains("_front")) {
            front = key;
        } else if (!key.equals(top) && !key.equals(bottom) && !key.equals(side)) {
            return new String[] {key, key, key, key, key, key};
        }
        return new String[] {top, bottom, side, front, side, side};
    }

    private static String there(String key, String otherwise) {
        return GameArt.tile("minecraft:" + key) == null ? otherwise : key;
    }

    /** What has been pointed at: one or more names of the game's. */
    void aimed(List<String> all) {
        sides = new ArrayList<String>();
        for (String s : all) {
            if (Game.known(s) && !s.endsWith("_overlay")) {
                sides.add(s);
            }
        }
        if (!sides.isEmpty()) {
            block = sides.get(0);
        } else {
            ui.say("Den blok kan ikke skiftes.");
        }
    }

    /** On this part of the game's own screen. */
    void part(String key) {
        for (Game.Slot s : Game.Slot.values()) {
            slot = s.key.equals(key) ? s : slot;
        }
    }

    void choose(String key) {
        block = key;
        if (key != null && !sides.contains(key)) {
            sides = new ArrayList<String>();
            if (key.startsWith("blocks/")) {
                for (String s : faces(key)) {
                    if (!sides.contains(s)) {
                        sides.add(s);
                    }
                }
            }
        }
    }

    /** The way back to all the blocks. */
    Runnable up() {
        return block == null ? null : () -> choose(null);
    }

    // ---- the canvas

    void draw(Surface on, Box v) {
        HubCanvas c = ui.canvas();
        c.rect(v.x, v.y, v.w, v.h, ui.behind());
        switch (on) {
            case BLOCKS: blocks(c, v); break;
            case PLAYING: playing(c, v); break;
            case WORN: worn(c, v); break;
            default: hand(c, v);
        }
    }

    private void blocks(HubCanvas c, Box v) {
        if (block == null) {
            int n = 0, side = 36, across = Math.max(1, (v.w - 20) / side);
            for (String key : game().swaps.keySet()) {
                Img i = key.startsWith("blocks/") || key.startsWith("items/") ? look(key) : null;
                Box b = new Box(v.x + 12 + n % across * side, v.y + 12 + n / across * side, 32, 32);
                if (i != null && b.y + b.h < v.y + v.h) {
                    c.image(i, 0, 0, i.w, i.h, b.x, b.y, b.w, b.h, -1);
                    if (ui.over(b)) {
                        Sheet.frame(c, b.x - 1, b.y - 1, b.w + 2, b.h + 2, text());
                    }
                    ui.spot(b, (x, y) -> choose(key));
                    n++;
                }
            }
            if (n == 0) {
                String s = Lang.t("Vælg en blok til højre.");
                c.text(s, v.x + (v.w - c.textWidth(s)) / 2, v.y + v.h / 2 - 4, ThemeKey.TEXT_FAINT.get());
            }
            return;
        }
        Img i = look(block);
        if (i == null) {
            return;
        }
        int half = v.w / 2, side = Math.max(16, Math.min(half - 20, v.h - 40));
        Box left = new Box(v.x + (half - side) / 2, v.y + (v.h - side) / 2, side, side), right = new Box(left.x + half, left.y, side, side);
        if (block.startsWith("blocks/")) {
            String[] of = faces(block);
            Img[] faces = new Img[6];
            for (int n = 0; n < 6; n++) {
                Img one = look(of[n]);
                faces[n] = one == null ? i : one;
            }
            turn.step(ui.clock(), turning, ui.soft());
            if (ui.scene() != null) {
                ui.scene().cube(left, faces, turn.atYaw, turn.atPitch, ui.behind());
            } else {
                Img seen = cube.get(faces, Math.min(300, side * 2), turn.atYaw, turn.atPitch);
                c.image(seen, 0, 0, seen.w, seen.h, left.x, left.y, left.w, left.h, -1);
            }
            int each = side / 3;
            for (int n = 0; n < 9; n++) { // a wall of it, since that is how most are seen
                c.image(i, 0, 0, i.w, i.h, right.x + n % 3 * each, right.y + n / 3 * each, each, each, -1);
            }
            ui.spot(new Box(v.x, v.y, half, v.h), (x, y) -> ui.hold(around(x, y)));
        } else {
            c.image(i, 0, 0, i.w, i.h, left.x, left.y, left.w, left.h, -1);
            Box at = new Box(right.x + side / 2 - 20, right.y + side / 2 - 20, 40, 40);
            c.rect(at.x, at.y, 40, 40, 0xFF8B8B8B);
            c.image(i, 0, 0, i.w, i.h, at.x + 4, at.y + 4, 32, 32, -1);
        }
    }

    private StudioUi.Hold around(int x, int y) {
        float yaw0 = turn.atYaw, pitch0 = turn.atPitch;
        turning = true;
        return new StudioUi.Hold() {
            @Override
            void move(int mx, int my) {
                turn.to(yaw0 - (mx - x), pitch0 + (my - y));
            }

            @Override
            void drop() {
                turning = false;
            }
        };
    }

    // ---- the game's screen, as large as there is room for

    /** As large as a screen, or only what is round the bar at the bottom. */
    private int W = 427, H = 240;
    private float k;
    private int x0, y0;

    private Box at(float x, float y, float w, float h) {
        int ax = Math.round(x0 + x * k), ay = Math.round(y0 + y * k);
        return new Box(ax, ay, Math.max(1, Math.round(x0 + (x + w) * k) - ax), Math.max(1, Math.round(y0 + (y + h) * k) - ay));
    }

    private Img sheet(String which) {
        Img own = GameArt.get(which);
        List<Object> of = new ArrayList<Object>();
        of.add(own);
        for (Game.Slot s : GameLook.on(which)) {
            of.add(game().get(s));
            of.add(game().get(s).image != null && still(game().get(s).image) != null);
        }
        return made(which, of, () -> GameLook.sheet(which, own, game(), GamePage::still));
    }

    /** A piece of one of the sheets, where the game would have it. */
    private void piece(HubCanvas c, Game.Slot s, int[] from, float x, float y) {
        Img i = sheet(GameLook.sheet(s));
        float u = i.w / 256f;
        Box b = at(x, y, from[2], from[3]);
        c.image(i, from[0] * u, from[1] * u, from[2] * u, from[3] * u, b.x, b.y, b.w, b.h, -1);
        Box was = places.get(s);
        places.put(s, was == null ? b : new Box(Math.min(was.x, b.x), Math.min(was.y, b.y),
                Math.max(was.x + was.w, b.x + b.w) - Math.min(was.x, b.x), Math.max(was.y + was.h, b.y + b.h) - Math.min(was.y, b.y)));
    }

    private void piece(HubCanvas c, Game.Slot s, float x, float y) {
        piece(c, s, GameLook.at(s), x, y);
    }

    /** What is seen: 0 while playing, 1 a chest, 2 the first screen. */
    private int scene() {
        return slot == Game.Slot.WINDOWS ? 1 : slot.ordinal() >= Game.Slot.BUTTON.ordinal() ? 2 : 0;
    }

    private void playing(HubCanvas c, Box v) {
        W = scene() == 0 ? 240 : 427;
        H = scene() == 0 ? 135 : 240;
        k = Math.min((v.w - 12) / (float) W, (v.h - 12) / (float) H);
        x0 = v.x + Math.round((v.w - W * k) / 2);
        y0 = v.y + Math.round((v.h - H * k) / 2);
        places.clear();
        Box all = at(0, 0, W, H);
        if (GameArt.get(GameLook.ICONS) == null || GameArt.get(GameLook.WIDGETS) == null) {
            return;
        }
        int scene = scene();
        if (scene == 2) {
            menu(c, all);
        } else {
            c.rect(all.x, all.y, all.w, all.h * 6 / 10, 0xFF9DBFE0);
            c.rect(all.x, all.y + all.h * 6 / 10, all.w, all.h - all.h * 6 / 10, 0xFF6F9A4E);
            if (scene == 1) {
                chest(c);
            } else {
                bars(c);
            }
        }
        Box over = null;
        for (Map.Entry<Game.Slot, Box> e : places.entrySet()) {
            Box b = e.getValue();
            if (ui.over(b) && (over == null || b.w * b.h < over.w * over.h)) {
                over = b;
            }
            ui.spot(b, (x, y) -> take(x, y));
        }
        Box here = places.get(slot);
        if (over != null && over != here) {
            Sheet.frame(c, over.x - 1, over.y - 1, over.w + 2, over.h + 2, text());
        }
        if (here != null) {
            Sheet.frame(c, here.x - 2, here.y - 2, here.w + 4, here.h + 4, 0x90000000);
            Sheet.frame(c, here.x - 1, here.y - 1, here.w + 2, here.h + 2, text());
        }
    }

    /** The smallest there. */
    private void take(int x, int y) {
        long small = Long.MAX_VALUE;
        for (Map.Entry<Game.Slot, Box> e : places.entrySet()) {
            Box b = e.getValue();
            if (b.has(x, y) && (long) b.w * b.h < small) {
                small = (long) b.w * b.h;
                slot = e.getKey();
            }
        }
        ui.closePicker();
    }

    private void bars(HubCanvas c) {
        float left = W / 2f - 91, low = H - 22;
        piece(c, Game.Slot.HOTBAR, left, low);
        piece(c, Game.Slot.CHOSEN, left - 1 + 2 * 20, low - 1);
        piece(c, Game.Slot.XP, left, H - 29);
        int[] xp = GameLook.at(Game.Slot.XP_FULL);
        piece(c, Game.Slot.XP_FULL, new int[] {xp[0], xp[1], 110, 5}, left, H - 29);
        for (int n = 0; n < 10; n++) {
            float x = left + n * 8, r = left + 182 - 9 - n * 8;
            piece(c, Game.Slot.HEART_EMPTY, x, H - 39);
            piece(c, Game.Slot.FOOD_EMPTY, r, H - 39);
            if (n < 6) {
                piece(c, Game.Slot.HEART, x, H - 39);
                piece(c, Game.Slot.FOOD, r, H - 39);
            } else if (n == 6) {
                piece(c, Game.Slot.HEART_HALF, x, H - 39);
                piece(c, Game.Slot.FOOD_HALF, r, H - 39);
            }
            piece(c, n < 5 ? Game.Slot.ARMOUR : n == 5 ? Game.Slot.ARMOUR_HALF : Game.Slot.ARMOUR_EMPTY, x, H - 49);
            if (n < 6) {
                piece(c, n < 5 ? Game.Slot.AIR : Game.Slot.AIR_POP, r, H - 49);
            }
        }
        Img own = game().picture(Game.Slot.CROSSHAIR.key), icons = GameArt.get(GameLook.ICONS);
        Img i = made("crosshair", Arrays.asList(game().get(Game.Slot.CROSSHAIR), own == null ? icons : own), () -> GameLook.crosshair(game(), icons, n -> own));
        float[] p = GameLook.crosshair(game(), own, W / 2, H / 2);
        Box b = at(p[0], p[1], p[2], p[3]);
        c.image(i, 0, 0, i.w, i.h, b.x, b.y, b.w, b.h, -1);
        places.put(Game.Slot.CROSSHAIR, b);
    }

    private void chest(HubCanvas c) {
        String at = GameLook.WINDOWS[0];
        Img own = GameArt.get(at), picture = game().get(Game.Slot.WINDOWS).image == null ? null : still(game().get(Game.Slot.WINDOWS).image);
        if (own == null) {
            return;
        }
        Img i = made(at, Arrays.asList(own, game().get(Game.Slot.WINDOWS), picture == null ? "" : picture, game().get(Game.N.PALE)),
                () -> GameLook.window(own, picture, game().get(Game.Slot.WINDOWS).tint, game().get(Game.N.PALE)));
        int[] size = GameLook.window(own);
        float u = i.w / 256f, w = size[0] * 256f / own.w, h = size[1] * 256f / own.w;
        Box b = at((W - w) / 2, (H - h) / 2, w, h);
        c.image(i, 0, 0, w * u, h * u, b.x, b.y, b.w, b.h, -1);
        places.put(Game.Slot.WINDOWS, b);
    }

    private void menu(HubCanvas c, Box all) {
        Img dirt = GameArt.get(GameLook.BEHIND), picture = game().get(Game.Slot.BEHIND).image == null ? null : still(game().get(Game.Slot.BEHIND).image);
        Img photo = game().picture(Game.Slot.MENU.key), logo = game().picture(Game.Slot.LOGO.key);
        boolean first = slot == Game.Slot.MENU || slot == Game.Slot.LOGO;
        if (first && photo != null) {
            Img i = photo;
            float s = Math.max(all.w / (float) i.w, all.h / (float) i.h), w = all.w / s, h = all.h / s;
            c.image(i, (i.w - w) / 2, (i.h - h) / 2, w, h, all.x, all.y, all.w, all.h, -1);
        } else if (first) {
            c.rect(all.x, all.y, all.w, all.h, logo == null ? 0xFF7A93A8 : 0xFF000000 | ThemeKey.WINDOW.get());
        } else if (dirt != null) {
            Img i = made("behind", Arrays.asList(dirt, game().get(Game.Slot.BEHIND), picture == null ? "" : picture),
                    () -> GameLook.tinted(picture == null ? dirt : picture, game().get(Game.Slot.BEHIND).tint));
            c.clip(all.x, all.y, all.w, all.h);
            for (int y = 0; y < H; y += 32) {
                for (int x = 0; x < W; x += 32) {
                    Box b = at(x, y, 32, 32);
                    c.image(i, 0, 0, i.w, i.h, b.x, b.y, b.w, b.h, 0xFF404040);
                }
            }
            c.unclip();
        }
        if (first) {
            places.put(Game.Slot.MENU, all);
            Box b = at(W / 2f - 137, 24, 274, 60);
            if (logo != null) {
                float s = Math.min(b.w / (float) logo.w, b.h / (float) logo.h);
                int w = Math.round(logo.w * s), h = Math.round(logo.h * s);
                c.image(logo, 0, 0, logo.w, logo.h, b.x + (b.w - w) / 2, b.y + (b.h - h) / 2, w, h, -1);
            } else {
                c.text("MINECRAFT", b.x + (b.w - c.textWidth("MINECRAFT")) / 2, b.y + b.h / 2 - 4, 0xFFFFFFFF);
            }
            places.put(Game.Slot.LOGO, b);
        } else {
            places.put(Game.Slot.BEHIND, all);
        }
        Game.Slot[] kinds = {Game.Slot.BUTTON, Game.Slot.BUTTON_OVER, Game.Slot.BUTTON_OFF};
        String[] words = {"Knap", "Mus over", "Slukket"};
        for (int n = 0; n < 3; n++) {
            piece(c, kinds[n], W / 2f - 100, 108 + n * 26);
            Box b = places.get(kinds[n]);
            String s = Lang.t(words[n]);
            c.text(s, b.x + (b.w - c.textWidth(s)) / 2, b.y + (b.h - 8) / 2, n == 2 ? 0xFFA0A0A0 : 0xFFFFFFFF);
        }
    }

    // ---- what is worn

    private void part(HubCanvas c, Img i, int u, int v, int w, int h, float x, float y, float more) {
        if (i == null) {
            return;
        }
        float s = i.w / 64f;
        Box b = at(x - more, y - more, w + 2 * more, h + 2 * more);
        c.image(i, u * s, v * s, w * s, h * s, b.x, b.y, b.w, b.h, -1);
    }

    private Img armour(int layer) {
        if (worn.equals("skin") || worn.equals("cape")) {
            return null;
        }
        Game.Swap s = game().get(Game.worn(worn, layer));
        Img own = GameArt.worn(worn, layer, pack()), picture = s.image == null ? null : still(s.image);
        return own == null && picture == null ? null : made("worn" + layer, Arrays.asList(own == null ? "" : own, s, picture == null ? "" : picture),
                () -> GameLook.worn(own, picture, s.tint));
    }

    private static String pack() {
        return "hypixel".equals(MassiveOsFreakyAddons.config.armorSkinPack) ? "hypixel" : "mesterholm";
    }

    private Img skin() {
        Img own = game().picture(Game.SKIN);
        Img is = own == null ? null : made(Game.SKIN, own, () -> GameLook.skin(own));
        return is != null ? is : GameArt.get("textures/entity/steve.png");
    }

    private void worn(HubCanvas c, Box v) {
        k = Math.min((v.w - 20) / 52f, (v.h - 20) / 36f);
        x0 = v.x + Math.round((v.w - 52 * k) / 2);
        y0 = v.y + Math.round((v.h - 34 * k) / 2);
        for (int n = 0; n < 2; n++) {
            person(c, n == 0 ? 4 : 32, n == 1);
        }
    }

    private void person(HubCanvas c, float x, boolean back) {
        Img s = skin(), one = armour(1), two = armour(2);
        int[][] parts = {{8, 8, 8, 8, 4, 0}, {20, 20, 8, 12, 4, 8}, {44, 20, 4, 12, 0, 8}, {44, 20, 4, 12, 12, 8}, {4, 20, 4, 12, 4, 20}, {4, 20, 4, 12, 8, 20}};
        int[] behind = {24, 32, 52, 52, 12, 12};
        for (int n = 0; n < 6; n++) {
            int[] p = parts[n];
            part(c, s, back ? behind[n] : p[0], p[1], p[2], p[3], x + p[4], p[5], 0);
        }
        part(c, s, back ? 56 : 40, 8, 8, 8, x + 4, 0, 0.4f);
        for (int n = 0; n < 6; n++) {
            int[] p = parts[n];
            int u = back ? behind[n] : p[0];
            if (n == 1 || n > 3) {
                part(c, two, u, p[1], p[2], p[3], x + p[4], p[5], 0.4f);
            }
            part(c, one, u, p[1], p[2], p[3], x + p[4], p[5], 0.8f);
        }
        Img cape = game().picture(Game.CAPE);
        if (back && cape != null) {
            Img i = made(Game.CAPE, cape, () -> GameLook.cape(cape));
            part(c, i, 1, 1, 10, 16, x + 3, 8, 0);
        }
    }

    // ---- the hand

    private void hand(HubCanvas c, Box v) {
        Game g = game();
        c.rect(v.x, v.y, v.w, v.h * 6 / 10, 0xFF9DBFE0);
        c.rect(v.x, v.y + v.h * 6 / 10, v.w, v.h - v.h * 6 / 10, 0xFF6F9A4E);
        Img own = look("items/diamond_sword");
        if (own == null) {
            return;
        }
        int shine = g.glint == -1 ? 0xFF8040CC : 0xFF000000 | g.glint;
        float much = Math.min(0.75f, 0.35f * g.part(Game.N.GLINT));
        int slide = (int) (ui.time() / 90 % 16);
        Img i = made("sword", Arrays.asList(own, shine, much, slide), () -> {
            int[] a = own.argb.clone();
            for (int n = 0; n < a.length; n++) {
                int band = ((n % own.w + n / own.w) * 16 / own.w + slide) % 16;
                a[n] = a[n] >>> 24 == 0 ? 0 : Style.mix(a[n], shine, much * (band < 6 ? 1f : 0.35f));
            }
            return new Img(own.w, own.h, a, false);
        });
        // Where the game would have it, seen with 70 degrees up and down.
        float x = 0.76f + g.get(Game.N.HAND_X) / 100f, y = -0.15f + g.get(Game.N.HAND_Y) / 100f, z = Math.min(-0.15f, -0.72f + g.get(Game.N.HAND_Z) / 100f);
        float unit = v.h / 2f / (0.7f * -z), size = 0.76f * unit * g.part(Game.N.HAND_SIZE);
        float p = (ui.time() % Math.max(300, (long) (900 / g.part(Game.N.SWING)))) * g.part(Game.N.SWING) / 300f;
        float cx = v.x + v.w / 2f + x * unit, cy = v.y + v.h / 2f - y * unit, turn = p < 1 ? (float) Math.sin(Math.PI * p) : 0;
        int side = Math.max(2, Math.round(size));
        c.turned(cx, cy, -70 * turn - 12, () -> c.image(i, 0, 0, i.w, i.h, Math.round(cx - side * 0.5f), Math.round(cy - side * 0.5f), side, side, -1));
    }

    // ---- the list on the left

    /** A name for each that can be chosen, and what is chosen by it. */
    void list(Surface on, Row row) {
        switch (on) {
            case BLOCKS:
                for (String s : game().swaps.keySet()) {
                    if (s.startsWith("blocks/") || s.startsWith("items/")) {
                        row.add(name(s), s.equals(block), true, () -> choose(s));
                    }
                }
                break;
            case PLAYING:
                for (Game.Slot s : Game.Slot.values()) {
                    if (s.ordinal() < Game.Slot.MENU.ordinal() || GameLook.firstScreen()) {
                        row.add(StudioNames.of(s), s == slot, !game().get(s).isNothing(), () -> slot = s);
                    }
                }
                break;
            case WORN:
                for (String s : SETS) {
                    row.add(StudioNames.named("set:" + s), s.equals(worn), game().any("worn/" + s) || game().any("icon/" + s), () -> worn = s);
                }
                row.add(StudioNames.named("set:skin"), worn.equals("skin"), game().any(Game.SKIN), () -> worn = "skin");
                row.add(StudioNames.named("set:cape"), worn.equals("cape"), game().any(Game.CAPE), () -> worn = "cape");
                break;
            default:
        }
    }

    interface Row {
        void add(String name, boolean here, boolean changed, Runnable choose);
    }

    /** What is said at the bottom. */
    String hint(Surface on) {
        return on == Surface.BLOCKS ? block == null ? "Vælg en blok, og giv den et billede." : "Træk for at dreje blokken."
                : on == Surface.PLAYING ? "Klik på det, du vil skifte." : on == Surface.WORN ? "Kun du kan se det." : "Tryk Prøv for at se den rigtige hånd.";
    }

    // ---- what can be changed

    void settings(Surface on) {
        switch (on) {
            case BLOCKS: blockSettings(); break;
            case PLAYING: slotSettings(); break;
            case WORN: wornSettings(); break;
            default: handSettings();
        }
    }

    private static int text() {
        return ThemeKey.TEXT.get();
    }

    private void number(String danish, Game.N n) {
        int is = game().get(n);
        ui.number(Lang.t(danish), "game-" + n.id, is, n.least, n.most, is != n.plain, v -> put("game-" + n.id, game().with(n, v)), () -> put(null, game().with(n, n.plain)));
    }

    /** Its picture, its colour, and drawing it. @param drawn whether it is small enough for that */
    private void swap(String key, int most, boolean drawn, Consumer<Film> in) {
        Game.Swap s = game().get(key);
        ui.slot(Lang.t("Billede"), game().picture(key), s.image != null, () -> ui.want(most, in), () -> put(null, game().image(key, null)));
        colour(key, "Farve");
        if (drawn) {
            ui.wide("Tegn det", () -> {
                if (room(key)) {
                    ui.draw(key);
                }
            });
        }
        ui.loose(most, in);
    }

    private void colour(String key, String danish) {
        int is = game().get(key).tint;
        Runnable reset = () -> put(null, game().tint(key, -1));
        ui.swatch(Lang.t(danish), 0xFF000000 | is, is != -1, () -> {
            if (room(key)) {
                ui.choose(Lang.t(danish), () -> game().get(key).tint, v -> ui.theme().game = game().tint(key, v), reset, false, true, 0xFFFFFFFF);
            }
        }, reset);
    }

    void picture(String key, Film f) {
        if (room(key)) {
            put(null, game().image(key, Pictures.add(f)));
        }
    }

    /** One that is copied. False when nothing is chosen that can have it. */
    boolean pasted(Surface on, Film f) {
        if (on == Surface.BLOCKS && block != null) {
            picture(block, small(f, 256));
        } else if (on == Surface.PLAYING) {
            picture(slot.key, small(f, slot.most()));
        } else if (on == Surface.WORN) {
            wear(f);
        } else {
            return false;
        }
        return true;
    }

    /** What is copied can be as large as a screen. */
    private static Film small(Film f, int most) {
        Img i = f.frames[0];
        if (f.frames.length > 1 || Math.max(i.w, i.h) <= most) {
            return f;
        }
        float k = most / (float) Math.max(i.w, i.h);
        return new Film(new Img[] {i.sized(Math.max(1, Math.round(i.w * k)), Math.max(1, Math.round(i.h * k)))}, f.ms);
    }

    private void blockSettings() {
        ui.heading(block == null ? StudioNames.of(Surface.BLOCKS) : name(block));
        if (ui.coarse() > 0) {
            ui.wide("Anvend", ui::sharpen);
            ui.small("Skarpe blokke, 3 sek.");
        }
        if (block != null) {
            if (sides.size() > 1) {
                for (String s : new ArrayList<String>(sides)) {
                    ui.line(name(s), s.equals(block), () -> block = s);
                }
                ui.gap(3);
            }
        }
        if (block != null) {
            String key = block;
            swap(key, 256, true, f -> picture(key, small(f, 256)));
            if (sides.size() > 1 && game().get(key).image != null) {
                ui.wide("Samme på alle sider", () -> {
                    Game g = game();
                    for (String s : sides) {
                        g = g.with(s, game().get(key));
                    }
                    put(null, g);
                });
            }
        } else {
            ui.wide("Peg på en blok", ui::point);
            ui.search("blocks", search, s -> search = s);
            List<StudioUi.Thing> found = new ArrayList<StudioUi.Thing>();
            for (StudioUi.Thing t : ui.textures(search)) {
                Img i = look(t.key);
                if (i != null) {
                    found.add(new StudioUi.Thing(t.name, i, t.key));
                }
            }
            ui.things(found, t -> choose(t.key));
        }
        ui.small("Alle blokke");
        int fine = game().get(Game.N.FINE);
        ui.choice(Lang.t("Finhed"), FINE[fine], fine != Game.N.FINE.plain, () -> put(null, game().with(Game.N.FINE, (game().get(Game.N.FINE) + 1) % FINE.length)),
                () -> put(null, game().with(Game.N.FINE, Game.N.FINE.plain)));
        if (block == null && (game().any("blocks/") || game().any("items/"))) {
            ui.wide("Nulstil alle blokke", () -> put(null, game().without("blocks/", "items/")));
        }
    }

    private void slotSettings() {
        ui.heading(StudioNames.of(slot));
        Game.Slot s = slot;
        if (s == Game.Slot.MENU || s == Game.Slot.LOGO) {
            ui.slot(Lang.t("Billede"), game().picture(s.key), game().get(s).image != null, () -> ui.want(s.most(), f -> picture(s.key, f)),
                    () -> put(null, game().image(s.key, null)));
            ui.loose(s.most(), f -> picture(s.key, f));
        } else {
            swap(s.key, s.most(), s.drawn(), f -> picture(s.key, small(f, s.most())));
        }
        if (s == Game.Slot.CROSSHAIR) {
            number("Størrelse %", Game.N.CROSSHAIR);
        } else if (s == Game.Slot.WINDOWS) {
            number("Lysere %", Game.N.PALE);
        } else if (s == Game.Slot.HEART || s == Game.Slot.FOOD || s == Game.Slot.ARMOUR) {
            ui.small("Den halve følger med.");
        } else if (s == Game.Slot.BUTTON) {
            ui.small("Andre knapper følger.");
        }
        if (game().any("gui/") || game().get(Game.N.CROSSHAIR) != 100) {
            ui.gap(4);
            ui.wide("Nulstil skærmen", () -> put(null, game().without("gui/").with(Game.N.CROSSHAIR, 100).with(Game.N.PALE, Game.N.PALE.plain)));
        }
    }

    private void wear(Film f) {
        Img i = f.frames[0];
        if (worn.equals("skin")) {
            if (!GameLook.isSkin(i)) {
                ui.say("Et skin er 64 x 64. Det her er ikke et skin.");
                return;
            }
            picture(Game.SKIN, f);
        } else if (worn.equals("cape")) {
            picture(Game.CAPE, small(f, 1024));
        } else {
            boolean whole = i.w == 2 * i.h && i.w % 64 == 0;
            Film is = whole ? f : small(f, 512);
            picture(Game.worn(worn, 1), is);
            if (!whole) { // what armour is made of is the same all over
                Game g = game().image(Game.worn(worn, 2), Pictures.add(is));
                ui.theme().game = g;
                ui.save();
            }
        }
    }

    private void wornSettings() {
        ui.heading(StudioNames.named("set:" + worn));
        if (worn.equals("skin") || worn.equals("cape")) {
            String key = worn.equals("skin") ? Game.SKIN : Game.CAPE;
            ui.slot(Lang.t("Billede"), game().picture(key), game().get(key).image != null, () -> ui.want(1024, this::wear), () -> put(null, game().image(key, null)));
            if (worn.equals("skin")) {
                boolean slim = game().get(Game.N.SLIM) == 1;
                ui.toggle(Lang.t("Tynde arme"), slim, slim, () -> put(null, game().with(Game.N.SLIM, 1 - game().get(Game.N.SLIM))), () -> put(null, game().with(Game.N.SLIM, 0)));
            }
            ui.loose(1024, this::wear);
            return;
        }
        String set = worn;
        ui.slot(Lang.t("Billede"), game().picture(Game.worn(set, 1)), game().get(Game.worn(set, 1)).image != null, () -> ui.want(1024, this::wear),
                () -> put(null, game().image(Game.worn(set, 1), null)));
        ui.slot(Lang.t("Bukser"), game().picture(Game.worn(set, 2)), game().get(Game.worn(set, 2)).image != null,
                () -> ui.want(1024, f -> picture(Game.worn(set, 2), f)), () -> put(null, game().image(Game.worn(set, 2), null)));
        int is = game().get(Game.worn(set, 1)).tint;
        Runnable reset = () -> put(null, game().tint(Game.worn(set, 1), -1).tint(Game.worn(set, 2), -1));
        ui.swatch(Lang.t("Farve"), 0xFF000000 | is, is != -1, () -> ui.choose(Lang.t("Farve"), () -> game().get(Game.worn(set, 1)).tint,
                v -> ui.theme().game = game().tint(Game.worn(set, 1), v).tint(Game.worn(set, 2), v), reset, false, true, 0xFFFFFFFF), reset);
        ui.wide("Gem skabelon", () -> template(set));
        ui.small("I tasken");
        for (int n = 0; n < 4; n++) {
            String key = Game.icon(set, Game.PIECES[n]);
            ui.slot(StudioNames.named("piece:" + Game.PIECES[n]), game().picture(key), game().get(key).image != null,
                    () -> ui.want(256, f -> picture(key, small(f, 256))), () -> put(null, game().with(key, null)));
        }
        if (!set.endsWith("-0") && !MassiveOsFreakyAddons.config.armorSkinsEnabled) {
            ui.small("Slå Armor Skins til i menuen.");
        }
        ui.loose(1024, this::wear);
        if (game().any("worn/" + set) || game().any("icon/" + set)) {
            ui.gap(4);
            ui.wide("Nulstil sættet", () -> put(null, game().without("worn/" + set, "icon/" + set)));
        }
    }

    /** The game's own as files, to be painted on in any program. */
    private void template(String set) {
        File to = new File(ThemeStore.home().getAbsoluteFile().getParentFile(), "massiveo_skabeloner");
        try {
            java.nio.file.Files.createDirectories(to.toPath());
            for (int layer = 1; layer < 3; layer++) {
                Img i = GameArt.worn(set, layer, pack());
                if (i != null) {
                    Pictures.write(new Img[] {i}, new File(to, set + (layer == 1 ? "" : "-bukser") + ".png"));
                }
            }
            ui.folder(to);
        } catch (java.io.IOException e) {
            System.err.println("[Theme Studio] No template: " + e);
            ui.say("Filen kunne ikke gemmes.");
        }
    }

    private void handSettings() {
        ui.heading(StudioNames.of(Surface.HAND));
        number("Til siden", Game.N.HAND_X);
        number("Op og ned", Game.N.HAND_Y);
        number("Frem", Game.N.HAND_Z);
        number("Størrelse %", Game.N.HAND_SIZE);
        ui.small("Sving");
        number("Fart %", Game.N.SWING);
        ui.small("Kun det, du ser.");
        ui.small("Fortryllet glød");
        int is = game().glint;
        Runnable reset = () -> put(null, game().glint(-1));
        ui.swatch(Lang.t("Farve"), is == -1 ? 0xFF8040CC : 0xFF000000 | is, is != -1,
                () -> ui.choose(Lang.t("Farve"), () -> game().glint, v -> ui.theme().game = game().glint(v), reset, false, true, 0xFF8040CC), reset);
        number("Styrke %", Game.N.GLINT);
        if (game().ownHand() || game().ownGlint()) {
            ui.gap(4);
            ui.wide("Nulstil hånden", () -> {
                Game g = game().glint(-1);
                for (Game.N n : new Game.N[] {Game.N.HAND_X, Game.N.HAND_Y, Game.N.HAND_Z, Game.N.HAND_SIZE, Game.N.SWING, Game.N.GLINT}) {
                    g = g.with(n, n.plain);
                }
                put(null, g);
            });
        }
    }
}
