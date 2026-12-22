package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * One surface while it is being drawn. The drawing code says what is on it and
 * how large that is; where it goes, and whether it is there at all, is the
 * theme's. First everything is put on, then it can be asked how much room it
 * needs, and then it is drawn, from the back to the front.
 */
final class Sheet {

    interface Draw {
        void at(Box b);
    }

    /** What has been drawn, for the Studio: what the mouse is over, and what it is on. */
    static final class Seen {
        final Part part;
        final Layout.Own own;
        final Box box, on;
        /** How large it is by itself, where its place does not say. */
        int w, h;
        /** Its number on the sheet before the layers were looked at. */
        int order;
        /** What it says right now. Null for what is not writing. */
        String text;
        /** The colour it is drawn in. */
        int argb;
        /** How far it has been moved aside for something else. */
        int dx;
        /** Which icon it is, for what is one. */
        String icon;

        Seen(Part part, Layout.Own own, Box box, Box on) {
            this.part = part;
            this.own = own;
            this.box = box;
            this.on = on;
        }
    }

    /** Set while somebody wants to know. Null in the game. */
    static List<Seen> watch;

    private static final class Item {
        Part part;
        Layout.Own own;
        Place place;
        int cw, ch, dx, less, argb, full, order;
        String text, icon;
        Draw draw;
    }

    /** Between two texts on the same line, one from each side. */
    private static final int APART = 14;

    private final HubCanvas c;
    private final Surface surface;
    private final List<Item> items = new ArrayList<Item>();
    private final List<String> names = new ArrayList<String>();
    private float fade = 1f;
    private boolean finished, only;

    Sheet(HubCanvas c, Surface surface) {
        this.c = c;
        this.surface = surface;
    }

    /** One more go at a surface that has been drawn, so without what the user has put on it. */
    Sheet only() {
        only = true;
        return this;
    }

    /** What {name} in a text on this is right now. */
    Sheet name(String name, String is) {
        names.add(name);
        names.add(is);
        return this;
    }

    /** How much of it is there, where the canvas is not faded as a whole. */
    Sheet fade(float k) {
        fade = k;
        return this;
    }

    Sheet text(Part p, String s, int argb) {
        return text(p, s, argb, 0);
    }

    /** @param dx drawn this much further to the right, if it is tied to the left */
    Sheet text(Part p, String s, int argb, int dx) {
        Item i = item(p);
        i.text = i.place.text == null ? s : fill(i.place.text);
        i.argb = argb;
        i.dx = i.place.side == Place.Side.LEFT || i.place.side == Place.Side.FILL ? dx : 0;
        measure(i);
        return this;
    }

    /** The same beside an icon, that takes this much of its room. */
    Sheet text(Part p, String s, int argb, int dx, int icon) {
        text(p, s, argb, dx + icon);
        Item i = items.get(items.size() - 1);
        i.less = i.dx == 0 ? 0 : icon;
        return this;
    }

    /** One of the icons, ours or the theme's. */
    Sheet icon(Part p, String id, Icon.State state, int dx) {
        return add(p, 0, 0, dx, b -> Icons.draw(c, id, b, state, fade)).as(id);
    }

    /** What was put on last is this icon. */
    Sheet as(String id) {
        items.get(items.size() - 1).icon = id;
        return this;
    }

    /** A plain rectangle. */
    Sheet box(Part p, int argb) {
        Item i = item(p);
        i.argb = argb;
        i.draw = b -> {
            c.rect(b.x, b.y, b.w, b.h, colour(i));
            cover(p, b, false);
        };
        return this;
    }

    /** A rectangle without its four corner pixels: what is behind the others. */
    Sheet card(Part p, int argb) {
        Item i = item(p);
        i.argb = argb;
        i.draw = b -> {
            int col = colour(i);
            c.rect(b.x + 1, b.y, b.w - 2, 1, col);
            c.rect(b.x, b.y + 1, b.w, b.h - 2, col);
            c.rect(b.x + 1, b.y + b.h - 1, b.w - 2, 1, col);
            cover(p, b, true);
        };
        return this;
    }

    private void cover(Part p, Box b, boolean card) {
        Cover over = Layout.live.covers[p.ordinal()];
        if (over != null) {
            over.draw(c, b, card, fade);
        }
    }

    /** One pixel all the way round. */
    Sheet edge(Part p, int argb) {
        Item i = item(p);
        i.argb = argb;
        i.draw = b -> frame(c, b.x, b.y, b.w, b.h, colour(i));
        return this;
    }

    /** Something that draws itself. @param w how large it is, where its place does not say */
    Sheet add(Part p, int w, int h, Draw draw) {
        return add(p, w, h, 0, draw);
    }

    Sheet add(Part p, int w, int h, int dx, Draw draw) {
        Item i = item(p);
        i.cw = w;
        i.ch = h;
        i.dx = i.place.side == Place.Side.LEFT || i.place.side == Place.Side.FILL ? dx : 0;
        i.draw = draw;
        return this;
    }

    private Item item(Part p) {
        Item i = new Item();
        i.part = p;
        i.place = p.place();
        i.order = items.size();
        items.add(i);
        return i;
    }

    private void measure(Item i) {
        i.full = i.cw = Math.round(c.textWidth(i.text) * i.place.size / 100f);
        if (i.place.w > 0 && i.place.side != Place.Side.FILL) {
            i.cw = Math.min(i.cw, i.place.w); // the most it may take, not what it is
            i.place = i.place.copy();
            i.place.w = 0;
        }
        i.ch = Math.round(8 * i.place.size / 100f);
    }

    /** What the user has put on it, and then all of it in the order it is drawn. */
    private void finish() {
        if (finished) {
            return;
        }
        finished = true;
        for (Layout.Own o : only ? new Layout.Own[0] : Layout.live.own[surface.ordinal()]) {
            Item i = new Item();
            i.own = o;
            i.order = items.size();
            i.place = o.place;
            if (o.kind == Part.Kind.TEXT) {
                i.text = o.place.text == null ? "" : fill(o.place.text);
                i.argb = solid(ThemeKey.TEXT.get());
                measure(i);
            } else if (o.kind == Part.Kind.PICTURE) {
                i.argb = -1;
                i.draw = b -> o.cover.draw(c, b, false, fade);
            } else if (o.kind == Part.Kind.ICON) {
                i.argb = -1;
                i.icon = o.icon;
                i.draw = b -> Icons.draw(c, o.icon, b, Icon.State.NORMAL, fade);
            } else {
                i.argb = Style.getAccentColor();
                i.draw = b -> c.rect(b.x, b.y, b.w, b.h, colour(i));
            }
            items.add(i);
        }
        for (int n = items.size() - 1; n >= 0; n--) {
            if (!items.get(n).place.shown) {
                items.remove(n);
            }
        }
        for (Item i : items) {
            if (i.place.layer != 0) {
                items.sort((a, b) -> Integer.compare(a.place.layer, b.place.layer));
                break;
            }
        }
    }

    /** How wide it has to be for all of it. */
    int needW(int least) {
        finish();
        int pad = surface.right;
        int w = least;
        for (Item i : items) {
            Place p = i.place;
            int own = (p.side != Place.Side.FILL && p.w > 0 ? p.w : i.cw) + i.less;
            w = Math.max(w, p.side == Place.Side.FILL ? p.x + own + p.w
                    : p.side == Place.Side.MIDDLE ? own + 2 * Math.abs(p.x) + 2 * pad : p.x + own + pad);
            if (i.text == null || p.side != Place.Side.LEFT) {
                continue;
            }
            for (Item o : items) { // a name on the left and a time on the right must not meet
                if (o.text != null && o.place.side == Place.Side.RIGHT && o.place.edge == p.edge
                        && o.place.y < p.y + i.ch && p.y < o.place.y + o.ch) {
                    w = Math.max(w, p.x + own + APART + o.cw + o.place.x);
                }
            }
        }
        return w;
    }

    int needH(int least) {
        finish();
        int pad = surface.under;
        int h = least;
        for (Item i : items) {
            Place p = i.place;
            int own = p.edge != Place.Edge.FILL && p.h > 0 ? p.h : i.ch;
            h = Math.max(h, p.edge == Place.Edge.FILL ? p.y + own + p.h
                    : p.edge == Place.Edge.MIDDLE ? own + 2 * Math.abs(p.y) + 6 : p.y + own + pad);
        }
        return h;
    }

    void draw(Box on) {
        finish();
        for (Item i : items) {
            Box b = i.place.on(on, i.cw, i.ch, i.part == null ? i.own.kind.least : i.part.kind.least);
            int from = b.x;
            if (i.dx != 0) {
                // Never pushed out of what it is on.
                b = new Box(Math.min(b.x + i.dx, Math.max(b.x, on.x + on.w - b.w)), b.y, i.place.side == Place.Side.FILL ? Math.max(1, b.w - i.less) : b.w, b.h);
            }
            if (watch != null) {
                Seen seen = new Seen(i.part, i.own, b, on);
                seen.w = i.cw;
                seen.h = i.ch;
                seen.order = i.order;
                seen.text = i.text;
                seen.argb = colour(i);
                seen.dx = b.x - from;
                seen.icon = i.icon;
                watch.add(seen);
            }
            if (i.text != null) {
                write(i, b);
            } else {
                i.draw.at(b);
            }
        }
    }

    private void write(Item i, Box b) {
        float k = b.h < i.ch ? b.h / 8f : i.place.size / 100f; // no higher than there is room for
        String s = i.full > b.w ? HubUi.trim(c, i.text, (int) (b.w / k)) : i.text;
        int col = colour(i);
        if (k == 1f) {
            letters(s, b.x, b.y, col, i.place.shadow);
        } else {
            c.scaled(b.x, b.y, k, () -> letters(s, b.x, b.y, col, i.place.shadow));
        }
    }

    private void letters(String s, int x, int y, int argb, boolean shadow) {
        if (surface == Surface.PVP) {
            Style.hudText(c, s, x, y, argb);
        } else if (shadow) {
            c.shadow(s, x, y, argb);
        } else {
            c.text(s, x, y, argb);
        }
    }

    /** The colour of its own if it has been given one, and as much there as the rest. */
    private int colour(Item i) {
        int argb = i.place.rgb < 0 ? i.argb : i.argb & 0xFF000000 | i.place.rgb;
        return fade == 1f ? argb : Style.fade(argb, fade);
    }

    static int solid(int rgb) {
        return 0xFF000000 | rgb;
    }

    static void frame(HubCanvas c, int x, int y, int w, int h, int argb) {
        c.rect(x, y, w, 1, argb);
        c.rect(x, y + h - 1, w, 1, argb);
        c.rect(x, y + 1, 1, h - 2, argb);
        c.rect(x + w - 1, y + 1, 1, h - 2, argb);
    }

    /** Only looks names up. A name it does not know stays as it is written. */
    private String fill(String s) {
        if (s.indexOf('{') < 0) {
            return s;
        }
        StringBuilder out = new StringBuilder();
        int at = 0;
        while (at < s.length()) {
            int from = s.indexOf('{', at), to = from < 0 ? -1 : s.indexOf('}', from);
            if (to < 0) {
                break;
            }
            String is = is(s.substring(from + 1, to));
            out.append(s, at, from).append(is == null ? s.substring(from, to + 1) : is);
            at = to + 1;
        }
        return out.append(s.substring(at)).toString();
    }

    private String is(String name) {
        for (int i = 0; i < names.size(); i += 2) {
            if (names.get(i).equalsIgnoreCase(name)) {
                return names.get(i + 1);
            }
        }
        if (name.equalsIgnoreCase("kl")) {
            Calendar now = Calendar.getInstance();
            return String.format("%02d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        }
        return null;
    }
}
