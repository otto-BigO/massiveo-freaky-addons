package com.otto.cellescanner;

import java.util.Random;

/**
 * Six themes to start from. Each has a layout of its own and not only colours,
 * and every picture is drawn by the code in here, so all of it may be passed on.
 */
enum Presets {

    STANDARD {
        @Override
        void into(Theme t) {
        }
    },

    /** Navy and stars, with the messages at the top and an icon for everything. */
    NAT {
        @Override
        void into(Theme t) {
            colours(t, 0x101728, 0xEEF2FB, 0x8FA8D6);
            t.set(ThemeKey.OPACITY, 90);
            back(t, night());
            icons(t.layout);
            t.layout.put(Size.LIST_ROW, 20);
            t.layout.put(Size.WINDOW_W, 420);
            t.layout.put(Size.WINDOW_H, 244);
            t.layout.put(Part.LIST, new Place(Place.Side.LEFT, 0, Place.Edge.FILL, 25, 124, 1));
            t.layout.put(Part.LIST_LINE, new Place(Place.Side.LEFT, 124, Place.Edge.FILL, 25, 1, 1));
            t.layout.put(Part.PAGE, new Place(Place.Side.FILL, 135, Place.Edge.FILL, 25, 10, 1));
            t.layout.put(Part.BUBBLES, new Place(Place.Side.RIGHT, 8, Place.Edge.TOP, 8, 0, 0));
            t.sky = t.sky.with(Sky.Kind.COLOURS).with(Sky.Colour.TOP, 0x24407A).with(Sky.Colour.EDGE, 0x8AA3C8)
                    .with(Sky.Colour.NIGHT_TOP, 0x070B18).with(Sky.Colour.NIGHT_EDGE, 0x1B2947).with(Sky.N.STARS, 220).with(Sky.N.MOON, 150);
            t.marks = routes(t.marks, Marks.DOTS, Marks.ONE);
            t.feel = t.feel.with(Feel.Font.INTER).with(Feel.Open.FADE).with(Feel.Falls.STARS).with(Feel.N.AMOUNT, 50);
        }
    },

    /** Dark writing on paper, with the list to the right. */
    PAPIR {
        @Override
        void into(Theme t) {
            colours(t, 0xF3ECDC, 0x2B2A28, 0x3F5F82);
            t.set(ThemeKey.OPACITY, 100);
            t.set(ThemeKey.SHADE, 0x40000000);
            back(t, paper());
            listRight(t.layout);
            middle(t.layout, Part.HEAD_TABS, 8);
            t.layout.put(Part.HEAD_SEARCH, new Place(Place.Side.LEFT, 8, Place.Edge.TOP, 5, 84, 14));
            t.layout.put(Size.ROW, 20);
            t.layout.put(Size.BUBBLE_GAP, 8);
            t.layout.put(Part.BUBBLE_STRIPE, new Place(Place.Side.FILL, 0, Place.Edge.TOP, 0, 0, 2));
            t.layout.put(Part.BOT_STRIPE, new Place(Place.Side.FILL, 0, Place.Edge.BOTTOM, 0, 0, 1));
            for (Part p : Part.values()) { // a shadow under dark writing only smears it
                Place at = p.standard();
                if (at.shadow && p.surface != Surface.ARMOR) {
                    at.shadow = false;
                    t.layout.put(p, at);
                }
            }
            t.marks = routes(t.marks, Marks.DASHED, Marks.ONE);
            t.feel = t.feel.with(Feel.Font.RUBIK).with(Feel.Open.DROP);
        }
    },

    /** Plum and old rose under a branch, with petals coming down. */
    SAKURA {
        @Override
        void into(Theme t) {
            colours(t, 0x2A1C26, 0xFBF1F4, 0xD79AAE);
            t.set(ThemeKey.OPACITY, 90);
            back(t, calm(branch(), 0x2A1C26, 42));
            middle(t.layout, Part.HEAD_TABS, 8);
            t.layout.put(Part.HEAD_SEARCH, new Place(Place.Side.LEFT, 8, Place.Edge.TOP, 5, 84, 14));
            t.layout.put(Part.BUBBLE_STRIPE, new Place(Place.Side.FILL, 0, Place.Edge.BOTTOM, 0, 0, 2));
            t.layout.put(Part.BUBBLES, new Place(Place.Side.RIGHT, 8, Place.Edge.BOTTOM, 48, 0, 0));
            t.layout.put(Size.BUBBLE_GAP, 6);
            t.sky = t.sky.with(Sky.Kind.COLOURS).with(Sky.Colour.TOP, 0x8C7BB0).with(Sky.Colour.EDGE, 0xF2C4C8).with(Sky.Colour.CLOUDS, 0xFFE3E6)
                    .with(Sky.Colour.NIGHT_TOP, 0x1D1428).with(Sky.Colour.NIGHT_EDGE, 0x4C2F48);
            t.marks = routes(t.marks, Marks.FEET, Marks.ONE);
            t.feel = t.feel.with(Feel.Open.RISE).with(Feel.Falls.PETALS).with(Feel.N.AMOUNT, 60).with(Feel.N.WIND, 25);
        }
    },

    /** Cold and small: everything is a little closer. */
    IS {
        @Override
        void into(Theme t) {
            colours(t, 0x12242E, 0xF0F9FC, 0x8CC3D6);
            t.set(ThemeKey.OPACITY, 90);
            back(t, calm(ice(), 0x12242E, 45));
            t.layout.put(Size.WINDOW_W, 384);
            t.layout.put(Part.LIST, new Place(Place.Side.LEFT, 0, Place.Edge.FILL, 25, 102, 1));
            t.layout.put(Part.LIST_LINE, new Place(Place.Side.LEFT, 102, Place.Edge.FILL, 25, 1, 1));
            t.layout.put(Part.PAGE, new Place(Place.Side.FILL, 113, Place.Edge.FILL, 25, 10, 1));
            t.layout.put(Size.WINDOW_H, 214);
            t.layout.put(Size.LIST_ROW, 16);
            t.layout.put(Size.ROW, 17);
            t.layout.put(Size.BUBBLE_GAP, 2);
            t.layout.put(Part.BUBBLE_STRIPE, new Place(Place.Side.RIGHT, 0, Place.Edge.FILL, 0, 3, 0));
            t.layout.put(Part.BOT_STRIPE, new Place(Place.Side.LEFT, 0, Place.Edge.TOP, 0, 4, 18));
            t.sky = t.sky.with(Sky.Kind.COLOURS).with(Sky.Colour.TOP, 0x5E94B4).with(Sky.Colour.EDGE, 0xDCEDF3).with(Sky.Colour.NIGHT_TOP, 0x08131C)
                    .with(Sky.Colour.NIGHT_EDGE, 0x1E3E4E).with(Sky.N.FOG, 80);
            t.marks = routes(t.marks, Marks.WHOLE, Marks.FADE).with(Mark.ROUTE_WALK, Marks.N.WIDTH, 180);
            t.game = t.game.tint(Game.Slot.HOTBAR.key, 0xBFE0EC);
            t.feel = t.feel.with(Feel.Font.INTER).with(Feel.Open.GROW).with(Feel.Falls.SNOW).with(Feel.N.AMOUNT, 60);
        }
    },

    /** An old arcade, with the tabs at the bottom and square letters. */
    NEON {
        @Override
        void into(Theme t) {
            colours(t, 0x140F22, 0xF3EFFC, 0xC77BD8);
            t.set(ThemeKey.OPACITY, 95);
            t.set(ThemeKey.HUD_ALARM, 0xF07A8E);
            t.set(ThemeKey.ROUTE, 0x5FC4CF);
            back(t, calm(arcade(), 0x140F22, 45));
            t.layout.put(Size.WINDOW_W, 440);
            t.layout.put(Size.LIST_ROW, 19);
            t.layout.put(Part.HEAD, new Place(Place.Side.FILL, 0, Place.Edge.BOTTOM, 0, 0, 24));
            t.layout.put(Part.HEAD_LINE, new Place(Place.Side.FILL, 1, Place.Edge.BOTTOM, 24, 1, 1));
            t.layout.put(Part.LIST, new Place(Place.Side.LEFT, 0, Place.Edge.FILL, 1, 124, 25));
            t.layout.put(Part.LIST_LINE, new Place(Place.Side.LEFT, 124, Place.Edge.FILL, 1, 1, 25));
            t.layout.put(Part.PAGE, new Place(Place.Side.FILL, 135, Place.Edge.FILL, 1, 10, 25));
            for (Part p : new Part[] {Part.HEAD_TABS, Part.HEAD_SEARCH, Part.HEAD_GEAR, Part.HEAD_GITHUB}) {
                Place at = p.standard();
                at.y -= 3; // the line under the tabs is inside the window here too
                t.layout.put(p, at);
            }
            t.layout.put(Part.BUBBLES, new Place(Place.Side.MIDDLE, 0, Place.Edge.TOP, 8, 0, 0));
            t.layout.put(Part.GUIDE, new Place(Place.Side.MIDDLE, 0, Place.Edge.BOTTOM, 64, 0, 0));
            t.sky = t.sky.with(Sky.Kind.COLOURS).with(Sky.Colour.TOP, 0x3A2A6B).with(Sky.Colour.EDGE, 0xC77B9C).with(Sky.Colour.NIGHT_TOP, 0x0B0718)
                    .with(Sky.Colour.NIGHT_EDGE, 0x43265C);
            t.marks = routes(t.marks, Marks.ARROWS, Marks.FLOW).with(Mark.ROUTE_WALK, Marks.C.SECOND, 0xC77BD8);
            t.feel = t.feel.with(Feel.Font.ARCADE).with(Feel.Style.SPRINGY).with(Feel.Open.SIDE);
        }
    };

    abstract void into(Theme t);

    String title() {
        return StudioNames.named("preset:" + name().toLowerCase(java.util.Locale.ROOT));
    }

    /** A new one, called what this is. Its pictures are drawn now. */
    Theme theme() {
        Theme t = new Theme(title());
        into(t);
        return t;
    }

    /** The one that is only looked at. */
    private Theme seen;

    Theme look() {
        if (seen == null) {
            seen = theme();
        }
        return seen;
    }

    // ---- what they are put together from

    /** Every colour of the boxes and the pages, worked out from three. */
    private static void colours(Theme t, int window, int text, int accent) {
        boolean light = Palette.contrast(window, 0) > Palette.contrast(window, 0xFFFFFF);
        t.set(ThemeKey.WINDOW, window);
        t.set(ThemeKey.TEXT, text);
        t.set(ThemeKey.ACCENT, accent);
        Object[] between = {ThemeKey.TEXT_ITEM, 92, ThemeKey.TEXT_LIST, 87, ThemeKey.TEXT_DIM, 80, ThemeKey.TEXT_FAINT, 70, ThemeKey.ICON, 74, ThemeKey.ICON_HOVER, 100,
                ThemeKey.LINE, 17, ThemeKey.BUTTON, 11, ThemeKey.BUTTON_HOVER, 18, ThemeKey.BUTTON_PRESS, 32, ThemeKey.BUTTON_OFF, 4, ThemeKey.SWITCH_OFF, 19,
                ThemeKey.SWITCH_DOT, 58, ThemeKey.FIELD_EDGE, 36, ThemeKey.GROUP_DOT, 44, ThemeKey.SCROLL, 28, ThemeKey.ICON_HOLE, 0, ThemeKey.SWATCH, 0,
                ThemeKey.CARD_TEXT, 100, ThemeKey.CARD_ITEM, 90, ThemeKey.CARD_DIM, 76, ThemeKey.CARD_NOTE, 66, ThemeKey.CARD_SLOT, 60, ThemeKey.CARD_FAINT, 46,
                ThemeKey.HUD_TEXT, 100, ThemeKey.HUD_DIM, 78, ThemeKey.HUD_FAINT, 52, ThemeKey.ITEM_GOOD, 85, ThemeKey.ITEM_PLAIN, 68};
        for (int i = 0; i < between.length; i += 2) {
            t.set((ThemeKey) between[i], mix(window, text, (Integer) between[i + 1]));
        }
        t.set(ThemeKey.SWITCH_DOT_ON, light ? 0xFFFFFF : text);
        t.set(ThemeKey.FIELD, light ? mix(window, 0xFFFFFF, 55) : mix(window, 0, 35));
        t.set(ThemeKey.GUIDE_LABEL, 0xE0000000 | window);
        t.set(ThemeKey.CARD_HEAD, Palette.readable(accent, window, 4.5));
        if (light) { // what is bright enough on black is not on paper
            ThemeKey[] all = {ThemeKey.WARN, ThemeKey.CARD_DONE, ThemeKey.CARD_UNKNOWN, ThemeKey.HUD_ALARM, ThemeKey.ITEM_BEST, ThemeKey.ITEM_RARE, ThemeKey.ITEM_LOST};
            for (ThemeKey k : all) {
                t.set(k, Palette.readable(t.get(k) & 0xFFFFFF, window, 4.5));
            }
        }
    }

    private static int mix(int a, int b, int percent) {
        return Style.mix(0xFF000000 | a, 0xFF000000 | b, percent / 100f) & 0xFFFFFF;
    }

    private static void back(Theme t, Img i) {
        t.layout.put(Part.WINDOW_CARD, new Cover(Pictures.add(new Film(new Img[] {i}, 1000))));
    }

    /** Closer to the colour behind it, so what is written on it comes first. */
    private static Img calm(Img i, int window, int percent) {
        int[] a = new int[i.argb.length];
        for (int n = 0; n < a.length; n++) {
            a[n] = 0xFF000000 | mix(i.argb[n] & 0xFFFFFF, window, percent);
        }
        return new Img(i.w, i.h, a, i.smooth);
    }

    private static void icons(Layout l) {
        for (Part p : new Part[] {Part.LIST_ICON, Part.PAGE_ICON, Part.BUBBLE_ICON, Part.BOT_ICON}) {
            Place at = l.get(p);
            at.shown = true;
            l.put(p, at);
        }
    }

    private static void listRight(Layout l) {
        l.put(Part.LIST, new Place(Place.Side.RIGHT, 0, Place.Edge.FILL, 25, 112, 1));
        l.put(Part.LIST_LINE, new Place(Place.Side.RIGHT, 112, Place.Edge.FILL, 25, 1, 1));
        l.put(Part.PAGE, new Place(Place.Side.FILL, 10, Place.Edge.FILL, 25, 123, 1));
    }

    private static void middle(Layout l, Part p, int y) {
        l.put(p, new Place(Place.Side.MIDDLE, 0, Place.Edge.TOP, y, 0, 0));
    }

    private static Marks routes(Marks m, int type, int paint) {
        for (Mark r : new Mark[] {Mark.ROUTE_WALK, Mark.ROUTE_FOLLOW}) {
            m = m.with(r, Marks.N.TYPE, type).with(r, Marks.N.PAINT, paint);
        }
        return m;
    }

    // ---- the pictures

    private static final int W = 264, H = 150;

    private static final class Paint {
        final int[] a = new int[W * H];
        final Random r;

        Paint(long seed) {
            r = new Random(seed);
        }

        void dot(int x, int y, int rgb, int percent) {
            if (x >= 0 && y >= 0 && x < W && y < H) {
                a[y * W + x] = 0xFF000000 | mix(a[y * W + x] & 0xFFFFFF, rgb, percent);
            }
        }

        void down(int top, int bottom) {
            for (int i = 0; i < a.length; i++) {
                a[i] = 0xFF000000 | mix(top, bottom, 100 * (i / W) / (H - 1));
            }
        }

        void disc(double cx, double cy, double radius, int rgb, int percent) {
            for (int y = (int) (cy - radius); y <= cy + radius; y++) {
                for (int x = (int) (cx - radius); x <= cx + radius; x++) {
                    if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= radius * radius) {
                        dot(x, y, rgb, percent);
                    }
                }
            }
        }

        void line(double x0, double y0, double x1, double y1, double wide, int rgb, int percent) {
            int n = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))) + 1;
            for (int i = 0; i < n; i++) {
                double k = i / (double) n;
                disc(x0 + (x1 - x0) * k, y0 + (y1 - y0) * k, wide / 2, rgb, percent);
            }
        }

        Img done() {
            return new Img(W, H, a, false);
        }
    }

    private static Img night() {
        Paint p = new Paint(3);
        p.down(0x0C1222, 0x1C2947);
        for (int i = 0; i < 130; i++) {
            p.dot(p.r.nextInt(W), p.r.nextInt(H * 3 / 4), 0xC9D6F2, 15 + p.r.nextInt(40));
        }
        p.disc(214, 34, 13, 0x5D6E95, 100);
        p.disc(210, 31, 3, 0x4F5F85, 100);
        p.disc(218, 38, 2, 0x4F5F85, 100);
        p.disc(217, 29, 1.5, 0x4F5F85, 100);
        for (int hill = 0; hill < 3; hill++) {
            int rgb = new int[] {0x1A2743, 0x141E36, 0x0E1628}[hill];
            for (int x = 0; x < W; x++) {
                double top = 104 + hill * 14 + 9 * Math.sin(x / (31.0 - hill * 5) + hill * 2) + 5 * Math.sin(x / 13.0 + hill);
                for (int y = (int) top; y < H; y++) {
                    p.dot(x, y, rgb, 100);
                }
                if (hill > 0 && x % 9 == hill * 2) { // a tree
                    int tall = 6 + p.r.nextInt(7);
                    for (int y = 0; y < tall; y++) {
                        for (int s = -y / 3; s <= y / 3; s++) {
                            p.dot(x + s, (int) top - tall + y, rgb, 100);
                        }
                    }
                }
            }
        }
        return p.done();
    }

    private static Img paper() {
        Paint p = new Paint(5);
        p.down(0xF5EFE1, 0xF0E8D6);
        for (int i = 0; i < 900; i++) { // what paper is made of
            int x = p.r.nextInt(W), y = p.r.nextInt(H), n = 1 + p.r.nextInt(4);
            for (int j = 0; j < n; j++) {
                p.dot(x + j, y, p.r.nextBoolean() ? 0xFFFFFF : 0xD9CDB2, 22);
            }
        }
        for (int y = 27; y < H; y += 12) {
            for (int x = 0; x < W; x++) {
                p.dot(x, y, 0xA9BFD0, 26);
            }
        }
        return p.done();
    }

    private static Img branch() {
        Paint p = new Paint(11);
        p.down(0x23161F, 0x432A38);
        grow(p, -4, 22, 0.28, 62, 4.5);
        grow(p, W + 4, 118, Math.PI + 0.35, 44, 3.5);
        for (int i = 0; i < 26; i++) {
            p.dot(p.r.nextInt(W), p.r.nextInt(H), 0xD79AAE, 45);
        }
        return p.done();
    }

    private static void grow(Paint p, double x, double y, double way, double far, double wide) {
        double x1 = x + Math.cos(way) * far, y1 = y + Math.sin(way) * far;
        p.line(x, y, x1, y1, wide, 0x140B11, 100);
        if (far < 15) {
            flower(p, (int) x1, (int) y1);
            return;
        }
        for (int i = 0; i < 3; i++) {
            grow(p, x + (x1 - x) * (0.5 + 0.25 * i), y + (y1 - y) * (0.5 + 0.25 * i), way + (i - 1) * 0.55 + (p.r.nextDouble() - 0.5) * 0.4,
                    far * (0.5 + 0.14 * p.r.nextDouble()), wide * 0.6);
        }
    }

    private static void flower(Paint p, int x, int y) {
        int rgb = p.r.nextBoolean() ? 0x9C6478 : 0x84536A;
        for (int[] at : new int[][] {{0, -2}, {2, 0}, {1, 2}, {-1, 2}, {-2, 0}}) {
            p.disc(x + at[0], y + at[1], 1.2, rgb, 100);
        }
        p.dot(x, y, 0xD9B98A, 80);
    }

    private static Img ice() {
        Paint p = new Paint(21);
        double[] cx = new double[44], cy = new double[44];
        int[] shade = new int[44];
        for (int i = 0; i < 44; i++) {
            cx[i] = p.r.nextInt(W);
            cy[i] = p.r.nextInt(H);
            shade[i] = p.r.nextInt(100);
        }
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                double one = 1e9, two = 1e9;
                int is = 0;
                for (int i = 0; i < 44; i++) {
                    double d = Math.hypot(x - cx[i], (y - cy[i]) * 1.5);
                    if (d < one) {
                        two = one;
                        one = d;
                        is = i;
                    } else {
                        two = Math.min(two, d);
                    }
                }
                int rgb = mix(0x0F1F29, 0x1F3F4F, shade[is]);
                p.a[y * W + x] = 0xFF000000 | (two - one < 1.3 ? mix(rgb, 0x8CC3D6, 34) : rgb);
            }
        }
        return p.done();
    }

    private static Img arcade() {
        Paint p = new Paint(31);
        p.down(0x110C1E, 0x25173A);
        int far = 92;
        for (int y = far - 42; y < far; y++) { // the sun, with slits
            int half = (int) Math.sqrt(42 * 42 - (far - y) * (far - y));
            for (int x = W / 2 - half; x <= W / 2 + half; x++) {
                if (y < far - 26 || (far - y) % 6 > 1) {
                    p.dot(x, y, mix(0x7A4A5E, 0x54305F, 100 * (y - far + 42) / 42), 100);
                }
            }
        }
        for (int y = far; y < H; y++) {
            for (int x = 0; x < W; x++) {
                p.a[y * W + x] = 0xFF140E24;
            }
        }
        for (int i = -16; i <= 16; i++) {
            p.line(W / 2 + i * 9, far, W / 2 + i * 40, H, 0.9, 0x6B3F7C, 60);
        }
        for (double y = far, step = 2; y < H; y += step, step *= 1.42) {
            for (int x = 0; x < W; x++) {
                p.dot(x, (int) y, 0x6B3F7C, 75);
            }
        }
        return p.done();
    }
}
