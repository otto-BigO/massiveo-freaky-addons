package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Works out the pictures the game is given in place of its own. Only pixels, so
 * the Studio shows the very same, and it can be tested without the game.
 */
final class GameLook {

    /** On the sheet, which is 256 on each side however fine it is. */
    private static final int SHEET = 256;
    private static final Map<Game.Slot, int[][]> AT = new EnumMap<Game.Slot, int[][]>(Game.Slot.class);
    static final String WIDGETS = "textures/gui/widgets.png", ICONS = "textures/gui/icons.png", BEHIND = "textures/gui/options_background.png",
            GLINT = "textures/misc/enchanted_item_glint.png";
    private static final String IN = "textures/gui/container/";
    static final String[] WINDOWS = {IN + "generic_54.png", IN + "inventory.png", IN + "crafting_table.png", IN + "furnace.png", IN + "dispenser.png",
            IN + "hopper.png", IN + "anvil.png", IN + "enchanting_table.png", IN + "brewing_stand.png", IN + "beacon.png", IN + "villager.png",
            IN + "horse.png", IN + "creative_inventory/tab_inventory.png", IN + "creative_inventory/tab_items.png",
            IN + "creative_inventory/tab_item_search.png"};

    static {
        AT.put(Game.Slot.HOTBAR, new int[][] {{0, 0, 182, 22}});
        AT.put(Game.Slot.CHOSEN, new int[][] {{0, 22, 24, 24}});
        AT.put(Game.Slot.BUTTON_OFF, new int[][] {{0, 46, 200, 20}});
        AT.put(Game.Slot.BUTTON, new int[][] {{0, 66, 200, 20}});
        AT.put(Game.Slot.BUTTON_OVER, new int[][] {{0, 86, 200, 20}});
        // The second one is while it flashes.
        AT.put(Game.Slot.HEART, new int[][] {{52, 0, 9, 9}, {70, 0, 9, 9}});
        AT.put(Game.Slot.HEART_HALF, new int[][] {{61, 0, 9, 9}, {79, 0, 9, 9}});
        AT.put(Game.Slot.HEART_EMPTY, new int[][] {{16, 0, 9, 9}, {25, 0, 9, 9}});
        AT.put(Game.Slot.FOOD, new int[][] {{52, 27, 9, 9}});
        AT.put(Game.Slot.FOOD_HALF, new int[][] {{61, 27, 9, 9}});
        AT.put(Game.Slot.FOOD_EMPTY, new int[][] {{16, 27, 9, 9}});
        AT.put(Game.Slot.ARMOUR, new int[][] {{34, 9, 9, 9}});
        AT.put(Game.Slot.ARMOUR_HALF, new int[][] {{25, 9, 9, 9}});
        AT.put(Game.Slot.ARMOUR_EMPTY, new int[][] {{16, 9, 9, 9}});
        AT.put(Game.Slot.AIR, new int[][] {{16, 18, 9, 9}});
        AT.put(Game.Slot.AIR_POP, new int[][] {{25, 18, 9, 9}});
        AT.put(Game.Slot.XP, new int[][] {{0, 64, 182, 5}});
        AT.put(Game.Slot.XP_FULL, new int[][] {{0, 69, 182, 5}});
        AT.put(Game.Slot.CROSSHAIR, new int[][] {{0, 0, 16, 16}});
    }

    private GameLook() {
    }

    /** Where on its sheet it is, of 256 on each side. Null when it is not on one. */
    static int[] at(Game.Slot s) {
        return AT.containsKey(s) ? AT.get(s)[0] : null;
    }

    static String sheet(Game.Slot s) {
        return s.ordinal() <= Game.Slot.CHOSEN.ordinal() || s.ordinal() >= Game.Slot.BUTTON.ordinal() && s.ordinal() <= Game.Slot.BUTTON_OFF.ordinal()
                ? WIDGETS : ICONS;
    }

    // ---- pixels ------------------------------------------------------------------

    private static int channel(double c, double light) {
        double v = light < 0.5 ? c * 2 * light : c + (1 - c) * (2 * light - 1);
        return (int) Math.round(255 * Math.max(0, Math.min(1, v)));
    }

    /** The same picture in this colour: what is light in it is a light one, and what is dark a dark one. */
    static Img tinted(Img i, int rgb) {
        if (rgb == -1) {
            return i;
        }
        int[] to = new int[256];
        for (int n = 0; n < 256; n++) {
            double light = n / 255.0;
            to[n] = channel((rgb >> 16 & 255) / 255.0, light) << 16 | channel((rgb >> 8 & 255) / 255.0, light) << 8 | channel((rgb & 255) / 255.0, light);
        }
        int[] a = new int[i.argb.length];
        for (int n = 0; n < a.length; n++) {
            int p = i.argb[n];
            // Halfway between its lightest and its darkest, so what is pure red becomes pure too.
            int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
            a[n] = p & 255 << 24 | to[(Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) / 2];
        }
        return new Img(i.w, i.h, a, i.smooth);
    }

    private static int light(int p) {
        return ((p >> 16 & 255) * 54 + (p >> 8 & 255) * 183 + (p & 255) * 19) >> 8;
    }

    /** The middle of it, as large as can be, in this shape. */
    static Img cover(Img i, int w, int h) {
        int fw = i.w, fh = i.h;
        if ((long) i.w * h > (long) i.h * w) {
            fw = Math.max(1, (int) ((long) i.h * w / h));
        } else {
            fh = Math.max(1, (int) ((long) i.w * h / w));
        }
        Img cut = i;
        if (fw != i.w || fh != i.h) {
            int[] a = new int[fw * fh];
            int x0 = (i.w - fw) / 2, y0 = (i.h - fh) / 2;
            for (int y = 0; y < fh; y++) {
                System.arraycopy(i.argb, (y + y0) * i.w + x0, a, y * fw, fw);
            }
            cut = new Img(fw, fh, a, i.smooth);
        }
        return cut.sized(w, h);
    }

    static int over(int top, int under) {
        int a = top >>> 24, b = (under >>> 24) * (255 - a) / 255, all = a + b;
        if (a == 255 || all == 0) {
            return top;
        }
        int out = all << 24;
        for (int s = 0; s < 24; s += 8) {
            out |= ((top >> s & 255) * a + (under >> s & 255) * b) / all << s;
        }
        return out;
    }

    /** @param k 0 for the first, 1 for the other */
    static int mix(int p, int to, double k) {
        int out = p & 255 << 24;
        for (int s = 0; s < 24; s += 8) {
            out |= (int) Math.round((p >> s & 255) * (1 - k) + (to >> s & 255) * k) << s;
        }
        return out;
    }

    private static Img map(Img i, java.util.function.IntUnaryOperator f) {
        int[] a = new int[i.argb.length];
        for (int n = 0; n < a.length; n++) {
            a[n] = f.applyAsInt(i.argb[n]);
        }
        return new Img(i.w, i.h, a, i.smooth);
    }

    // ---- blocks and items ------------------------------------------------------------

    /** How large this one should be on the sheet: as fine as the picture is, and no finer than somebody has asked for. */
    static int side(Img own, Img picture, int fine) {
        int least = own == null ? 16 : Math.min(own.w, own.h);
        if (picture == null) {
            return least;
        }
        int most = Math.min(fine, Math.min(picture.w, picture.h)), side = 16;
        while (side < most) {
            side *= 2;
        }
        return Math.max(least, Math.min(side, fine));
    }

    /**
     * One block or item. What can be seen through in a picture for a block that
     * cannot is filled with the block's own, since the game does not look behind it.
     *
     * @param own     the game's, null when there is none
     * @param picture null for the game's own
     */
    static Img tile(Img own, Img picture, int tint, int side) {
        if (picture == null) {
            return own == null ? new Img(side, side, new int[side * side], false) : tinted(own.sized(side, side), tint);
        }
        int[] a = tinted(cover(picture, side, side), tint).argb.clone();
        if (own != null && solid(own)) {
            Img under = own.sized(side, side);
            for (int n = 0; n < a.length; n++) {
                a[n] = 255 << 24 | over(a[n], under.argb[n]);
            }
        }
        return new Img(side, side, a, false);
    }

    static boolean solid(Img i) {
        for (int p : i.argb) {
            if (p >>> 24 < 255) {
                return false;
            }
        }
        return true;
    }

    // ---- the bar at the bottom, hearts and buttons ------------------------------------

    /** What one of them is made of now: its own, what follows from the whole one, or the game's in a colour. Null for the game's. */
    private static Img piece(Game g, Game.Slot s, Img base, Function<String, Img> pictures, int w, int h) {
        Game.Swap is = g.get(s);
        Img picture = is.image == null ? null : pictures.apply(is.image);
        if (picture != null) {
            Img i = tinted(cover(picture, w, h), is.tint);
            return Math.abs(picture.w * h - picture.h * w) * 50L < (long) picture.h * w ? i : framed(s, i);
        }
        Game.Slot from = s == Game.Slot.HEART_HALF ? Game.Slot.HEART : s == Game.Slot.FOOD_HALF ? Game.Slot.FOOD
                : s == Game.Slot.ARMOUR_HALF ? Game.Slot.ARMOUR : s == Game.Slot.BUTTON_OVER || s == Game.Slot.BUTTON_OFF ? Game.Slot.BUTTON : null;
        if (from != null && is.isNothing() && !g.get(from).isNothing()) {
            Game.Swap of = g.get(from);
            if (of.image == null) {
                return tinted(crop(base, AT.get(s)[0]), of.tint).sized(w, h);
            }
            Img whole = piece(g, from, base, pictures, w, h);
            if (whole == null) {
                return null;
            }
            if (from == Game.Slot.BUTTON) {
                int to = s == Game.Slot.BUTTON_OVER ? -1 : 0;
                return framed(s, map(whole, p -> mix(p, to, to == 0 ? 0.5 : 0.25)));
            }
            return half(whole, crop(base, AT.get(s)[0]));
        }
        return is.tint == -1 ? null : tinted(crop(base, AT.get(s)[0]), is.tint).sized(w, h);
    }

    /** What lies there on the sheet. */
    static Img crop(Img sheet, int[] at) {
        float k = sheet.w / (float) SHEET;
        int x0 = Math.round(at[0] * k), y0 = Math.round(at[1] * k), w = Math.max(1, Math.round(at[2] * k)), h = Math.max(1, Math.round(at[3] * k));
        int[] a = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                a[y * w + x] = sheet.at(x0 + x, y0 + y);
            }
        }
        return new Img(w, h, a, false);
    }

    /** The side of it that the game's own half has. */
    private static Img half(Img whole, Img own) {
        int left = 0;
        for (int n = 0; n < own.argb.length; n++) {
            left += own.argb[n] >>> 24 == 0 ? 0 : (n % own.w + 0.5) * 2 < own.w ? 1 : -1;
        }
        int[] a = whole.argb.clone();
        for (int n = 0; n < a.length; n++) {
            if ((n % whole.w + 0.5) * 2 < whole.w != left > 0) {
                a[n] = 0;
            }
        }
        return new Img(whole.w, whole.h, a, whole.smooth);
    }

    /** A photo has no edge of its own, so it can be seen where one slot or button ends. */
    private static Img framed(Game.Slot s, Img i) {
        boolean bar = s == Game.Slot.HOTBAR, button = s.name().startsWith("BUTTON");
        if (!bar && !button) {
            return i;
        }
        double k = bar ? i.w / 182.0 : i.w / 200.0;
        int[] a = i.argb.clone();
        int to = s == Game.Slot.BUTTON_OVER ? -1 : 0;
        for (int y = 0; y < i.h; y++) {
            for (int x = 0; x < i.w; x++) {
                int px = (int) (x / k), py = (int) (y / k), wide = bar ? 182 : 200, high = bar ? 22 : 20;
                boolean edge = px == 0 || py == 0 || px == wide - 1 || py == high - 1, between = bar && px % 20 == 0;
                if (edge || between) {
                    a[y * i.w + x] = mix(a[y * i.w + x], to, edge ? to == 0 ? 0.6 : 0.85 : 0.35);
                }
            }
        }
        return new Img(i.w, i.h, a, i.smooth);
    }

    /** What on the sheet is not the game's. */
    static List<Game.Slot> on(String sheet) {
        List<Game.Slot> l = new ArrayList<Game.Slot>();
        for (Game.Slot s : AT.keySet()) {
            if (s != Game.Slot.CROSSHAIR && sheet(s).equals(sheet)) {
                l.add(s);
            }
        }
        return l;
    }

    /** The whole sheet with somebody's own in it. @param pictures a picture by its name, null when it is not read yet */
    static Img sheet(String which, Img base, Game g, Function<String, Img> pictures) {
        boolean photo = false;
        for (Game.Slot s : on(which)) {
            photo |= g.get(s).image != null;
        }
        int side = photo ? Math.max(base.w, 1024) : base.w;
        Img out = base.sized(side, side * base.h / base.w);
        int[] a = out == base ? base.argb.clone() : out.argb;
        float k = side / (float) SHEET;
        for (Game.Slot s : on(which)) {
            int[][] all = AT.get(s);
            Img i = piece(g, s, base, pictures, Math.round(all[0][2] * k), Math.round(all[0][3] * k));
            for (int n = 0; i != null && n < all.length; n++) {
                int x0 = Math.round(all[n][0] * k), y0 = Math.round(all[n][1] * k);
                for (int y = 0; y < i.h; y++) {
                    for (int x = 0; x < i.w; x++) {
                        int p = i.argb[y * i.w + x];
                        a[(y0 + y) * side + x0 + x] = n == 1 ? mix(p, -1, 0.55) : p;
                    }
                }
            }
        }
        return new Img(side, out.h, a, false);
    }

    /** How large the window drawn on this sheet is, in the sheet's own pixels. */
    static int[] window(Img base) {
        int in = Math.max(1, base.w / 64), w = 0, h = 0;
        while (w < base.w && base.argb[in * base.w + w] >>> 24 > 0) {
            w++;
        }
        while (h < base.h && base.argb[h * base.w + in] >>> 24 > 0) {
            h++;
        }
        return new int[] {w, h};
    }

    /** The colour there is most of along the edge, where there are no slots. */
    private static int most(Img i, int[] size) {
        Map<Integer, Integer> n = new HashMap<Integer, Integer>();
        int best = 0, most = 0;
        int edge = Math.max(1, i.w * 7 / SHEET);
        for (int y = 0; y < size[1]; y++) {
            for (int x = 0; x < size[0]; x++) {
                if (x >= edge && y >= edge && x < size[0] - edge && y < size[1] - edge) {
                    continue;
                }
                int p = i.argb[y * i.w + x], many = n.merge(p, 1, Integer::sum);
                if (many > most && p >>> 24 == 255) {
                    most = many;
                    best = p;
                }
            }
        }
        return best;
    }

    /** A chest, the bag and all the others: the photo is where there is nothing, and the slots stay where they are. */
    static Img window(Img base, Img picture, int tint, int pale) {
        if (picture == null) {
            return tinted(base, tint);
        }
        int[] size = window(base);
        if (size[0] < 8 || size[1] < 8) {
            return base;
        }
        int panel = most(base, size), up = Math.max(1, 512 / base.w);
        Img out = base.sized(base.w * up, base.h * up), photo = tinted(cover(picture, size[0] * up, size[1] * up), tint);
        int[] a = out == base ? base.argb.clone() : out.argb;
        for (int y = 0; y < photo.h; y++) {
            for (int x = 0; x < photo.w; x++) {
                int at = y * out.w + x;
                if (near(a[at], panel)) {
                    a[at] = 255 << 24 | mix(over(photo.argb[y * photo.w + x], panel), -1, pale / 100.0);
                }
            }
        }
        return new Img(out.w, out.h, a, false);
    }

    private static boolean near(int a, int b) {
        for (int s = 0; s < 32; s += 8) {
            if (Math.abs((a >>> s & 255) - (b >>> s & 255)) > 4) {
                return false;
            }
        }
        return true;
    }

    /** What the middle of the screen has. The game turns the colours behind its own around; one with a colour is that colour. */
    static Img crosshair(Game g, Img icons, Function<String, Img> pictures) {
        Game.Swap is = g.get(Game.Slot.CROSSHAIR);
        Img own = is.image == null ? null : pictures.apply(is.image);
        if (own != null) {
            return tinted(own, is.tint);
        }
        Img i = crop(icons, AT.get(Game.Slot.CROSSHAIR)[0]);
        return is.tint == -1 ? i : map(i, p -> p & 255 << 24 | is.tint);
    }

    /** Where it is and how large, with this as the middle of the screen. @param own null for the game's */
    static float[] crosshair(Game g, Img own, int x, int y) {
        float k = g.part(Game.N.CROSSHAIR);
        if (own == null) { // its middle is half a square to the left of the middle of its picture
            return new float[] {x + 0.5f - 7.5f * k, y + 0.5f - 7.5f * k, 16 * k, 16 * k};
        }
        float up = 16f / Math.max(own.w, own.h);
        up = up > 1 && up < 2 ? 1 : up; // one that is only a little smaller keeps its squares even
        float w = own.w * up * k, h = own.h * up * k;
        return new float[] {x + (Math.round(w) % 2 == 1 ? 0.5f : 0) - w / 2, y + (Math.round(h) % 2 == 1 ? 0.5f : 0) - h / 2, w, h};
    }

    /** The game's own black is faint. A colour somebody has chosen is there to be seen. */
    static double clear(int rgb) {
        return (rgb & 0xFFFFFF) == 0 ? 0.4 : 0.9;
    }

    /** Whether the game's own first screen is the one that is used. LabyMod has another. */
    static boolean firstScreen() {
        try {
            Class.forName("net.labymod.api.Laby", false, GameLook.class.getClassLoader());
            return false;
        } catch (ClassNotFoundException | LinkageError none) {
            return true;
        }
    }

    // ---- the shine on enchanted things ---------------------------------------------------

    /** What the game multiplies it with before it is put on: red, green, blue. */
    private static final float[] SHINE = {0.5f, 0.25f, 0.8f};

    /**
     * Four numbers for each pixel. They can be above one, since the game takes
     * most of the green out of whatever it is given.
     *
     * @param rgb -1 for the game's own colour
     */
    static float[] glint(Img base, int rgb, float much) {
        float[] out = new float[base.argb.length * 4];
        for (int n = 0; n < base.argb.length; n++) {
            int p = base.argb[n];
            float light = Math.max(p >> 16 & 255, Math.max(p >> 8 & 255, p & 255)) / 255f;
            for (int c = 0; c < 3; c++) {
                // It is multiplied with itself on its way to the screen, so this is the root of what is wanted.
                double v = rgb == -1 ? (p >> 16 - 8 * c & 255) / 255.0 * Math.sqrt(much)
                        : light * SHINE[2] * Math.sqrt((rgb >> 16 - 8 * c & 255) / 255.0 * much) / SHINE[c];
                out[n * 4 + c] = (float) v;
            }
            out[n * 4 + 3] = 1f;
        }
        return out;
    }

    // ---- what is worn ----------------------------------------------------------------

    /** Armour: a picture in the shape of the game's own is used as it is, and any other is what the armour is made of. */
    static Img worn(Img base, Img picture, int tint) {
        if (picture == null) {
            return base == null ? null : tinted(base, tint);
        }
        if (picture.w == 2 * picture.h && picture.w % 64 == 0 || base == null) {
            return tinted(picture, tint);
        }
        int up = Math.max(1, 256 / base.w);
        Img out = base.sized(base.w * up, base.h * up), photo = tinted(cover(picture, out.h, out.h), tint);
        int all = 0, n = 0;
        for (int p : base.argb) {
            all += p >>> 24 == 0 ? 0 : light(p);
            n += p >>> 24 == 0 ? 0 : 1;
        }
        double usual = Math.max(1, all / (double) Math.max(1, n));
        int[] a = new int[out.argb.length];
        for (int i = 0; i < a.length; i++) {
            int under = out.argb[i], p = photo.argb[i / out.w * photo.w + i % out.w % photo.w];
            double k = 0.35 + 0.65 * light(under) / usual;
            int c = under & 255 << 24;
            for (int s = 0; s < 24; s += 8) {
                c |= Math.min(255, (int) ((p >> s & 255) * k)) << s;
            }
            a[i] = under >>> 24 == 0 ? 0 : c;
        }
        return new Img(out.w, out.h, a, false);
    }

    /** Whether it has the shape of one. */
    static boolean isSkin(Img i) {
        return i.w % 64 == 0 && (i.h == i.w || i.h * 2 == i.w);
    }

    /** As the game has them now: one from before 2014 has one arm and one leg, and gets the others. Null when it is no skin. */
    static Img skin(Img i) {
        if (!isSkin(i)) {
            return null;
        }
        int k = i.w / 64;
        int[] a = Arrays.copyOf(i.argb, i.w * i.w);
        if (i.h != i.w) {
            int[][] parts = {{4, 16, 4, 4, 20, 48}, {8, 16, 4, 4, 24, 48}, {8, 20, 4, 12, 16, 52}, {4, 20, 4, 12, 20, 52}, {0, 20, 4, 12, 24, 52},
                    {12, 20, 4, 12, 28, 52}, {44, 16, 4, 4, 36, 48}, {48, 16, 4, 4, 40, 48}, {48, 20, 4, 12, 32, 52}, {44, 20, 4, 12, 36, 52},
                    {40, 20, 4, 12, 40, 52}, {52, 20, 4, 12, 44, 52}};
            for (int[] p : parts) { // each of them the other way round
                for (int y = 0; y < p[3] * k; y++) {
                    for (int x = 0; x < p[2] * k; x++) {
                        a[(p[5] * k + y) * i.w + p[4] * k + x] = i.argb[(p[1] * k + y) * i.w + (p[0] + p[2]) * k - 1 - x];
                    }
                }
            }
        }
        // The inner layer cannot be seen through in the game.
        int[][] inner = {{0, 0, 32, 16}, {0, 16, 56, 16}, {16, 48, 32, 16}};
        for (int[] p : inner) {
            for (int y = p[1] * k; y < (p[1] + p[3]) * k; y++) {
                for (int x = p[0] * k; x < (p[0] + p[2]) * k; x++) {
                    a[y * i.w + x] |= 255 << 24;
                }
            }
        }
        return new Img(i.w, i.w, a, false);
    }

    /** A cape in the game's shape is used as it is. Any other picture is put on the back of one. */
    static Img cape(Img i) {
        if (i.w == 2 * i.h && i.w % 64 == 0) {
            return i;
        }
        int k = 8, w = 64 * k;
        Img back = cover(i, 10 * k, 16 * k);
        long r = 0, g = 0, b = 0;
        for (int p : back.argb) {
            r += p >> 16 & 255;
            g += p >> 8 & 255;
            b += p & 255;
        }
        int n = back.argb.length, edge = 255 << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        int[] a = new int[w * w / 2];
        for (int y = 0; y < 17 * k; y++) {
            Arrays.fill(a, y * w, y * w + 22 * k, edge);
        }
        for (int y = 0; y < back.h; y++) {
            for (int x = 0; x < back.w; x++) {
                int p = over(back.argb[y * back.w + x], edge);
                a[(y + k) * w + k + x] = p;
                a[(y + k) * w + 12 * k + x] = p;
            }
        }
        return new Img(w, w / 2, a, false);
    }
}
