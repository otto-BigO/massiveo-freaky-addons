package com.otto.cellescanner;

import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The window: groups at the top, the features of one group down the left, and
 * the settings of one feature on the right. Drawing it also notes down where
 * everything that can be clicked is, so a click only has to look there.
 */
final class HubUi {

    static final int MIN_W = 372, MIN_H = 190;
    static final int MAX_W = 400, MAX_H = 228;
    private static final int HEAD = 24, LIST_W = 112, ROW = 18, ITEM = 14, PAD = 10;

    private static final int GEAR_SIZE = 9;

    private final Motion motion = new Motion();
    /** When the window came up, and when the page in it was turned. */
    private long openedAt, turnedAt;
    private boolean opening, turning;
    /** Which way the page came from: 0 for a new feature, else the side the tab is on. */
    private int turnedFrom;
    private float shown = 1f;

    private static final class Spot {
        int x, y, w, h;
        Runnable click;
        Hub.Field field;
    }

    private final List<Spot> spots = new ArrayList<Spot>();
    private final Map<Hub.Entry, Integer> tabs = new HashMap<Hub.Entry, Integer>();
    private final Runnable close;

    private int group;
    private Hub.Entry entry;
    private final Hub.Entry[] lastIn = new Hub.Entry[Hub.GROUPS.length];
    private String search = "";
    private boolean searching;
    private Hub.Field typing;
    private String typed = "";

    private int listScroll, listMax, pageScroll, pageMax;
    private int listRight;
    private int mouseX, mouseY;
    private int clipTop, clipBottom;
    private String hint;
    private long now;

    /** @param close takes the window away */
    HubUi(Runnable close) {
        this.close = close;
        group(0);
    }

    // ------------------------------------------------------------ where it is

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    private void group(int g) {
        group = g;
        listScroll = 0;
        Hub.Entry e = lastIn[g];
        for (Hub.Entry other : HubList.all()) {
            if (e == null && other.group == g) {
                e = other;
            }
        }
        open(e);
    }

    private void open(Hub.Entry e) {
        blur();
        turning |= entry != e;
        turnedFrom = 0;
        entry = e;
        group = e.group;
        lastIn[group] = e;
        pageScroll = 0;
    }

    /** Opens on a feature by its name, and on one of its tabs if that is given too. */
    void open(String name, String tab) {
        for (Hub.Entry e : HubList.all()) {
            if (!e.name.equalsIgnoreCase(name)) {
                continue;
            }
            search = "";
            open(e);
            for (int i = 0; i < e.tabs.size(); i++) {
                if (tab != null && e.tabs.get(i).name.equalsIgnoreCase(tab)) {
                    tabs.put(e, i);
                }
            }
        }
    }

    /** The window has been opened: as it was left, but with nothing half written. */
    void opened() {
        search = "";
        searching = false;
        typing = null;
        opening = true;
    }

    private int tab() {
        Integer t = tabs.get(entry);
        return t == null ? 0 : Math.min(t, Math.max(0, entry.tabs.size() - 1));
    }

    private void tab(int i) {
        blur();
        if (i != tab()) {
            turning = true;
            turnedFrom = i > tab() ? 1 : -1;
        }
        tabs.put(entry, i);
        pageScroll = 0;
    }

    private List<Hub.Entry> listed() {
        List<Hub.Entry> l = new ArrayList<Hub.Entry>();
        boolean all = !search.trim().isEmpty();
        for (Hub.Entry e : HubList.all()) {
            if (all ? e.matches(search) : e.group == group) {
                l.add(e);
            }
        }
        return l;
    }

    // ------------------------------------------------------------ drawing

    void draw(HubCanvas c, int sw, int sh, int mx, int my, long time) {
        now = time;
        motion.frame(time, cfg().hubMotion);
        if (opening) {
            openedAt = now;
            turnedAt = 0;
        } else if (turning) {
            turnedAt = now;
        }
        opening = turning = false;
        shown = motion.since(openedAt, 160f) * (1f - away);
        spots.clear();
        hint = null;
        boolean asking = !cfg().riskSeen;
        mouseX = asking ? -1 : mx;
        mouseY = asking ? -1 : my;
        clipTop = 0;
        clipBottom = sh;

        int w = Math.min(MAX_W, sw - 12), h = Math.min(MAX_H, sh - 12);
        int x = (sw - w) / 2, y = (sh - h) / 2 + Math.round(8 * (1f - shown) + 18 * away);
        c.fade(shown);
        int bg = Style.background();
        int line = (bg & 0xFF000000) | ThemeKey.LINE.get();
        c.rect(0, 0, sw, sh, ThemeKey.SHADE.get());
        c.rect(x, y, w, h, bg);
        frame(c, x, y, w, h, line);

        head(c, x, y, w);
        c.rect(x + 1, y + HEAD, w - 2, 1, line);
        c.rect(x + LIST_W, y + HEAD + 1, 1, h - HEAD - 2, line);
        listRight = x + LIST_W;
        list(c, x, y + HEAD + 1, h - HEAD - 2);
        if (entry != null) {
            page(c, x + LIST_W + PAD + 1, y + HEAD + 1, w - LIST_W - PAD * 2 - 1, h - HEAD - 2);
        }
        winX = x;
        winY = y;
        winW = w;
        winH = h;
        if (cfg().hubShowActive && !asking) {
            active(c, x + w + 6, y, sw);
        }
        if (asking) {
            risk(c, x, y, w, h, mx, my);
        }
        c.fade(1f);
    }

    private int winX, winY, winW, winH;
    /** How far the window has faded out of the way while a box is moved: 0 is there, 1 is gone. */
    float away;

    /** True over the window itself, in the units it is drawn in. */
    boolean inside(int x, int y) {
        return x >= winX && x < winX + winW && y >= winY && y < winY + winH;
    }

    private int cardX, cardY, cardW, cardH;

    /** What is switched on, in a small card to the right of the window. Left out when there is no room. */
    private void active(HubCanvas c, int x, int y, int sw) {
        cardW = 0;
        List<Hub.Entry> on = new ArrayList<Hub.Entry>();
        for (Hub.Entry e : HubList.all()) {
            if (e.group != Hub.GEAR && e.power != null && e.power.on.getAsBoolean()) {
                on.add(e);
            }
        }
        String title = Lang.t("Slået til");
        int w = c.textWidth(title);
        for (Hub.Entry e : on) {
            w = Math.max(w, c.textWidth(Lang.t(e.name)) + 10);
        }
        w += PAD * 2 - 2;
        if (x + w > sw - 4) {
            return;
        }
        // Comes in a moment after the window, from a little to the left.
        float in = motion.since(openedAt + 60, 180f) * (1f - away);
        x -= Math.round(6 * (1f - in));
        int h = 22 + Math.max(1, on.size()) * 12 + 4;
        // How tall it is follows what is switched on, rather than jumping.
        h = Math.round(motion.to("activeH", h, 140f));
        cardX = x;
        cardY = y;
        cardW = w;
        cardH = h;
        c.fade(shown * in);
        int bg = Style.background();
        c.rect(x, y, w, h, bg);
        frame(c, x, y, w, h, (bg & 0xFF000000) | ThemeKey.LINE.get());
        c.text(title, x + 8, y + 8, ThemeKey.TEXT_DIM.get());
        String n = String.valueOf(on.size());
        c.text(n, x + w - 8 - c.textWidth(n), y + 8, ThemeKey.TEXT_FAINT.get());
        c.rect(x + 1, y + 20, w - 2, 1, (bg & 0xFF000000) | ThemeKey.LINE.get());
        int ty = y + 24;
        if (on.isEmpty()) {
            c.text(Lang.t("Intet"), x + 8, ty + 2, ThemeKey.TEXT_FAINT.get());
        }
        int accent = 0xFF000000 | Style.getAccentColor();
        clip(c, x + 1, y + 21, w - 2, h - 22);
        for (final Hub.Entry e : on) {
            boolean over = over(x + 3, ty, w - 6, 12), here = e == entry;
            float lit = motion.to("act" + e.name, over, 110f);
            if (lit > 0.01f || here) {
                c.rect(x + 3, ty, w - 6, 12, Style.fade(ThemeKey.BUTTON.get(), here ? 0.9f : 0.6f * lit));
            }
            int nudge = Math.round(2 * lit);
            int dot = here ? accent : Style.mix(ThemeKey.GROUP_DOT.get(), accent, lit);
            c.rect(x + 8 + nudge, ty + 4, 3, 3, dot);
            c.text(Lang.t(e.name), x + 15 + nudge, ty + 2, here || over ? ThemeKey.TEXT.get() : ThemeKey.TEXT_LIST.get());
            spot(x + 3, ty, w - 6, 12, () -> {
                search = "";
                searching = false;
                pick(e);
                motion.kick("act" + e.name, 1);
            });
            ty += 12;
        }
        unclip(c);
        c.fade(shown);
    }

    /** True over the window or the card beside it. */
    boolean insideAny(int x, int y) {
        return inside(x, y) || cardW > 0 && x >= cardX && x < cardX + cardW && y >= cardY && y < cardY + cardH;
    }

    private void head(HubCanvas c, int x, int y, int w) {
        int tx = x + PAD;
        boolean all = !search.trim().isEmpty();
        for (int i = 0; i < Hub.GROUPS.length; i++) {
            final int g = i;
            if (i == Hub.GEAR) {
                int gx = x + w - PAD - 27, gy = y + 8;
                boolean on = !all && group == g, over = over(gx - 5, y, 20, HEAD);
                gear(c, gx, gy, on || over ? ThemeKey.ICON_HOVER.get() : ThemeKey.ICON.get(), over);
                if (over) {
                    hint = Lang.t(Hub.GROUPS[g]);
                }
                spot(gx - 5, y, 20, HEAD, () -> {
                    search = "";
                    group(g);
                });
                continue;
            }
            int tw = c.textWidth(Lang.t(Hub.GROUPS[i]));
            boolean on = !all && group == i;
            float lit = motion.to("group" + i, on ? 1f : over(tx - 5, y, tw + 10, HEAD) ? 0.75f : 0f, 130f);
            c.text(Lang.t(Hub.GROUPS[i]), tx, y + 8, Style.mix(ThemeKey.TEXT_DIM.get(), ThemeKey.TEXT.get(), lit));
            if (on) {
                underline(c, "group", x, tx - x, tw, y + HEAD - 1);
            }
            spot(tx - 5, y, tw + 10, HEAD, () -> {
                search = "";
                group(g);
            });
            tx += tw + 14;
        }
        int hx = x + w - PAD - 12, hy = y + 7;
        boolean overHub = over(hx - 4, y, 19, HEAD);
        github(c, hx, hy, overHub);
        if (overHub) {
            hint = Lang.t("Åbn modden på GitHub");
        }
        spot(hx - 4, y, 19, HEAD, () -> {
            motion.kick("github", 1);
            Links.open(Links.REPO);
        });
        int bw = Math.min(94, x + w - PAD - 38 - tx), bx = x + w - PAD - 36 - bw;
        box(c, "search", bx, y + 5, bw, search, Lang.t("Søg"), searching);
        spot(bx, y + 5, bw, 14, () -> searching = true);
    }

    /** GitHub's cat in a circle, drawn from a mask: # is the disc, o the cat cut out of it. */
    private static final String[] GITHUB = {
            "...#####...",
            ".#########.",
            ".##o###o##.",
            "##oo###oo##",
            "##ooooooo##",
            "##ooooooo##",
            "##ooooooo##",
            "###ooooo###",
            ".#o##ooo##.",
            ".##oooo###.",
            "...#ooo#...",
    };

    /** The GitHub mark, lifting a pixel and going white when pointed at. */
    private void github(HubCanvas c, int x, int y, boolean over) {
        float lit = motion.to("githubLit", over ? 1f : 0f, 140f);
        int argb = Style.mix(ThemeKey.ICON.get(), ThemeKey.ICON_HOVER.get(), lit);
        int lift = Math.round(lit);
        for (int r = 0; r < GITHUB.length; r++) {
            String row = GITHUB[r];
            int run = -1;
            for (int col = 0; col <= row.length(); col++) {
                boolean disc = col < row.length() && row.charAt(col) == '#';
                if (disc && run < 0) {
                    run = col;
                } else if (!disc && run >= 0) {
                    c.rect(x + run, y + r - lift, col - run, 1, argb);
                    run = -1;
                }
            }
        }
    }

    private void list(HubCanvas c, int x, int y, int h) {
        List<Hub.Entry> l = listed();
        listMax = Math.max(0, l.size() * ROW + 8 - h);
        listScroll = Math.max(0, Math.min(listMax, listScroll));
        String where = search.trim().isEmpty() ? "list" + group : "list";
        int scrolled = Math.round(motion.to(where, listScroll, 150f));
        clip(c, x + 1, y, LIST_W - 1, h);
        int ry = y + 4 - scrolled;
        int at = l.indexOf(entry);
        if (at >= 0) {
            c.rect(x + 4, ry + Math.round(motion.to(where + "at", at * ROW, 140f)), LIST_W - 8, ROW - 1, ThemeKey.BUTTON.get());
        }
        for (final Hub.Entry e : l) {
            boolean here = e == entry, over = over(x + 4, ry, LIST_W - 8, ROW);
            float lit = motion.to(e, over && !here, 120f);
            c.rect(x + 4, ry, LIST_W - 8, ROW - 1, Style.fade(ThemeKey.BUTTON.get(), 0.55f * lit));
            boolean on = e.power != null && e.power.on.getAsBoolean();
            int nudge = Math.round(2 * lit);
            if (here) {
                // A short flash when the search has just opened it.
                float flash = Math.abs(motion.kicked("jump"));
                if (flash > 0f) {
                    c.rect(x + 4, ry, LIST_W - 8, ROW - 1, Style.fade(0xFF000000 | Style.getAccentColor(), 0.35f * flash));
                }
            }
            c.text(trim(c, Lang.t(e.name), LIST_W - 38), x + PAD + nudge, ry + 5, here || on || e.power == null ? ThemeKey.TEXT.get() : ThemeKey.TEXT_LIST.get());
            spot(x + 4, ry, LIST_W - 8, ROW - 1, () -> pick(e));
            if (e.power != null) {
                knob(c, e.power, x + LIST_W - 25, ry + 4, 16, 9);
                spot(x + LIST_W - 29, ry, 25, ROW - 1, () -> {
                    e.power.flip.run();
                });
            }
            ry += ROW;
        }
        if (l.isEmpty()) {
            c.text(Lang.t("Intet fundet"), x + PAD, y + 8, ThemeKey.TEXT_FAINT.get());
        }
        unclip(c);
        bar(c, x + LIST_W - 2, y, h, scrolled, listMax);
    }

    /**
     * While searching: opens what was meant at once, without a click. A name
     * that is what was written, or starts with it, wins; else, when only one
     * thing is found, that one.
     */
    /** The arrows or the search picked what is open, so Enter keeps it. */
    private boolean chosen;

    private void jump() {
        String s = search.trim().toLowerCase();
        if (s.length() < 2) {
            return;
        }
        Hub.Entry best = null;
        int score = 0;
        for (Hub.Entry e : HubList.all()) {
            String da = e.name.toLowerCase(), en = Lang.t(e.name).toLowerCase();
            int sc = da.equals(s) || en.equals(s) ? 3
                    : da.startsWith(s) || en.startsWith(s) ? 2
                    : da.contains(" " + s) || en.contains(" " + s) ? 1 : 0;
            if (sc > score) {
                score = sc;
                best = e;
            }
        }
        if (best == null) {
            List<Hub.Entry> l = listed();
            if (l.size() == 1) {
                best = l.get(0);
            }
        }
        if (best != null) {
            chosen = true;
        }
        if (best != null) {
            boolean moved = best != entry;
            pick(best); // again, too: the tab with what is written may have changed
            if (!moved) {
                return;
            }
            motion.kick("jump", 1);
        }
    }

    /** From the list. While searching, on the tab that has what was searched for. */
    private void pick(Hub.Entry e) {
        String s = search.trim().toLowerCase();
        open(e);
        if (s.isEmpty() || Lang.has(e.name, s)) {
            return;
        }
        for (int i = 0; i < e.tabs.size(); i++) {
            boolean here = Lang.has(e.tabs.get(i).name, s);
            for (Hub.Row r : e.tabs.get(i).rows) {
                here |= !(r instanceof Hub.Items) && Lang.has(r.label, s);
            }
            if (here) {
                tabs.put(e, i);
                return;
            }
        }
    }

    private void page(HubCanvas c, int x, int y, int w, int h) {
        int bottom = y + h - 15;
        float in = motion.since(turnedAt, 150f), there = shown * (0.3f + 0.7f * in);
        if (turnedFrom == 0) {
            c.fade(there);
            y += Math.round(4 * (1f - in));
        }
        c.text(Lang.t(entry.name), x, y + 9, ThemeKey.TEXT.get());
        if (entry.power != null) {
            boolean on = entry.power.on.getAsBoolean();
            String s = Lang.t(on ? "Til" : "Fra");
            knob(c, entry.power, x + w - 24, y + 7, 24, 12);
            c.text(s, x + w - 30 - c.textWidth(s), y + 9, on ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
            spot(x + w - 50, y + 3, 50, 20, entry.power.flip);
        }
        y += 25;
        String status = entry.status == null ? "" : Lang.t(entry.status.get());
        if (!status.isEmpty()) {
            c.text(trim(c, Character.toUpperCase(status.charAt(0)) + status.substring(1), w), x, y, ThemeKey.TEXT_DIM.get());
            y += 13;
            float part = entry.progress == null ? 0f : entry.progress.get();
            if (part > 0f) {
                c.rect(x, y, w, 2, ThemeKey.BUTTON.get());
                c.rect(x, y, Math.round(w * part), 2, Style.getAccentColor());
                y += 7;
            }
        }
        if (entry.tabs.size() > 1) {
            int tx = x;
            for (int i = 0; i < entry.tabs.size(); i++) {
                final int t = i;
                String name = Lang.t(entry.tabs.get(i).name);
                int tw = c.textWidth(name);
                boolean here = i == tab();
                float lit = motion.to(entry.tabs.get(i), here ? 1f : over(tx - 4, y - 3, tw + 8, 15) ? 0.75f : 0f, 130f);
                c.text(name, tx, y + 1, Style.mix(ThemeKey.TEXT_DIM.get(), ThemeKey.TEXT.get(), lit));
                if (here) {
                    underline(c, "tab " + entry.name, x, tx - x, tw, y + 11);
                }
                spot(tx - 4, y - 3, tw + 8, 15, () -> tab(t));
                tx += tw + 12;
            }
            y += 16;
        }
        if (entry.tabs.isEmpty()) {
            for (String s : wrap(c, Lang.t(entry.about), w)) {
                c.text(s, x, y, ThemeKey.TEXT_DIM.get());
                y += 11;
            }
            return;
        }

        c.fade(there);
        clip(c, x - 4, y, w + 8, bottom - y);
        int scrolled = Math.round(motion.to(entry.tabs.get(tab()).rows, pageScroll, 150f));
        int ry = y - scrolled, all = 0, rx = x + Math.round(turnedFrom * 8 * (1f - in));
        for (Hub.Row r : entry.tabs.get(tab()).rows) {
            if (r.when.getAsBoolean()) {
                int rh = row(c, r, rx, ry, w);
                ry += rh;
                all += rh;
            }
        }
        unclip(c);
        c.fade(shown);
        pageMax = Math.max(0, all - (bottom - y));
        if (pageScroll > pageMax) {
            pageScroll = pageMax;
        }
        bar(c, x + w + 5, y, bottom - y, Math.min(scrolled, pageMax), pageMax);
        if (hint != null && !hint.isEmpty()) {
            c.text(trim(c, Lang.t(hint), w), x, bottom + 3, ThemeKey.TEXT_DIM.get());
        }
    }

    /** Draws one, and says how much room it took. */
    private int row(HubCanvas c, final Hub.Row r, int x, int y, int w) {
        if (r instanceof Hub.Note) {
            int ny = y;
            for (String s : wrap(c, Lang.t(((Hub.Note) r).text.get()), w)) {
                c.text(s, x, ny + 4, ThemeKey.TEXT_DIM.get());
                ny += 11;
            }
            return ny - y + 6;
        }
        if (r instanceof Hub.Colours) {
            return colours(c, (Hub.Colours) r, x, y, w);
        }
        if (r instanceof Hub.Items) {
            return items(c, (Hub.Items) r, x, y, w);
        }
        boolean over = over(x - 4, y, w + 8, ROW);
        c.rect(x - 4, y, w + 8, ROW - 1, Style.fade(ThemeKey.BUTTON.get(), 0.45f * motion.to(r, over, 120f)));
        if (over) {
            hint = r.hint;
        }
        c.rect(x, y + ROW - 1, w, 1, Style.fade(ThemeKey.BUTTON.get(), 0.5f)); // leads the eye from the label to what belongs to it
        c.text(Lang.t(r.label), x, y + 5, ThemeKey.TEXT.get());
        if (r instanceof Hub.Toggle) {
            Hub.Toggle t = (Hub.Toggle) r;
            knob(c, t, x + w - 20, y + 3, 20, 11);
            spot(x - 4, y, w + 8, ROW - 1, t.flip);
        } else if (r instanceof Hub.Choice) {
            final Hub.Choice ch = (Hub.Choice) r;
            int bw = 96, bx = x + w - bw;
            c.rect(bx, y + 1, bw, 15, ThemeKey.BUTTON.get());
            boolean left = over(bx, y, 16, ROW), right = over(bx + bw - 16, y, 16, ROW);
            c.text("<", bx + 6, y + 5, left ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
            c.text(">", bx + bw - 10, y + 5, right ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
            String s = trim(c, ch.own ? ch.value.get() : Lang.t(ch.value.get()), bw - 32);
            float kick = motion.kicked(ch);
            int left0 = bx + (bw - c.textWidth(s)) / 2 + Math.round(5 * kick), rgb = ch.swatch == null ? -1 : ch.swatch.getAsInt();
            if (rgb >= 0) {
                left0 += 6;
                c.rect(left0 - 12, y + 4, 9, 9, 0xFF000000 | rgb);
            }
            c.text(s, left0, y + 5, Style.fade(ThemeKey.TEXT.get(), 1f - 0.6f * Math.abs(kick)));
            spot(bx, y, bw / 2, ROW, () -> {
                motion.kick(ch, -1);
                ch.move.accept(-1);
            });
            spot(bx + bw / 2, y, bw / 2, ROW, () -> {
                motion.kick(ch, 1);
                ch.move.accept(1);
            });
        } else if (r instanceof Hub.Button) {
            final Hub.Button b = (Hub.Button) r;
            String s = trim(c, Lang.t(b.text.get()), 110);
            int bw = Math.max(48, c.textWidth(s) + 14), bx = x + w - bw;
            float kick = motion.kicked(b);
            int fill = Style.mix(ThemeKey.BUTTON.get(), ThemeKey.BUTTON_HOVER.get(), motion.to(b.text, over(bx, y, bw, ROW), 120f));
            c.rect(bx, y + 1, bw, 15, Style.mix(fill, ThemeKey.BUTTON_PRESS.get(), kick));
            c.text(s, bx + (bw - c.textWidth(s)) / 2, y + (kick > 0.4f ? 6 : 5), ThemeKey.TEXT.get());
            spot(bx, y, bw, ROW, () -> {
                motion.kick(b, 1);
                if (b.closes) {
                    close.run();
                }
                b.press.run();
            });
            if (b.clear != null && b.canClear.getAsBoolean()) {
                int xx = bx - 19;
                boolean overX = over(xx, y, 15, ROW);
                c.rect(xx, y + 1, 15, 15, Style.mix(ThemeKey.BUTTON.get(), ThemeKey.BUTTON_HOVER.get(), motion.to(b.clear, overX, 120f)));
                c.text("x", xx + (15 - c.textWidth("x")) / 2, y + 4, overX ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
                if (overX) {
                    hint = Lang.t("Fjern det valgte");
                }
                spot(xx, y, 15, ROW, b.clear);
            }
        } else if (r instanceof Hub.Field) {
            final Hub.Field f = (Hub.Field) r;
            int bw = 130, bx = x + w - bw;
            boolean mine = typing == f;
            box(c, f.enter, bx, y + 2, bw, mine ? typed : f.value == null ? "" : f.value.get(),
                    f.value == null ? Lang.t("Skriv og tryk Enter") : "", mine);
            spot(bx, y, bw, ROW, () -> {
                if (typing != f) {
                    typing = f;
                    typed = f.value == null ? "" : f.value.get();
                }
            }).field = f;
        }
        return ROW;
    }

    private int items(HubCanvas c, final Hub.Items r, int x, int y, int w) {
        List<String> l = new ArrayList<String>(r.items.get());
        if (l.isEmpty()) {
            c.text(Lang.t(r.label), x, y + 5, ThemeKey.TEXT_FAINT.get());
            return ROW;
        }
        int ry = y + 3;
        for (final String s : l) {
            boolean over = over(x - 4, ry, w + 8, ITEM);
            if (over) {
                c.rect(x - 4, ry, w + 8, ITEM, Style.fade(ThemeKey.BUTTON.get(), 0.45f));
                String verb = Lang.t(r.verb);
                c.text(verb, x + w - c.textWidth(verb), ry + 3, ThemeKey.TEXT.get());
            }
            String name = trim(c, s, w / 2);
            c.text(name, x, ry + 3, over ? ThemeKey.TEXT.get() : ThemeKey.TEXT_ITEM.get());
            c.text(Lang.t(r.note.apply(s)), x + c.textWidth(name) + 8, ry + 3, ThemeKey.TEXT_FAINT.get());
            spot(x - 4, ry, w + 8, ITEM, () -> r.click.accept(s));
            ry += ITEM;
        }
        return ry - y + 3;
    }

    private int colours(HubCanvas c, Hub.Colours r, int x, int y, int w) {
        int[] rgb = r.colours.get();
        int cols = 3, cw = w / cols;
        for (int i = 0; i < r.words.length; i++) {
            int cx = x + (i % cols) * cw, cy = y + 5 + (i / cols) * 14;
            c.rect(cx, cy, 9, 9, 0xFF000000 | rgb[0]);
            c.rect(cx + 1, cy + 1, 7, 7, 0xFF000000 | rgb[i + 1]);
            c.text(Lang.t(r.words[i]), cx + 14, cy + 1, ThemeKey.TEXT_DIM.get());
        }
        return 8 + (r.words.length + cols - 1) / cols * 14;
    }

    private void risk(HubCanvas c, int x, int y, int w, int h, int mx, int my) {
        spots.clear();
        c.rect(x, y, w, h, ThemeKey.RISK_SHADE.get());
        int cw = 230, ch = 78, cx = x + (w - cw) / 2, cy = y + (h - ch) / 2;
        c.rect(cx, cy, cw, ch, 0xFF000000 | ThemeKey.WINDOW.get());
        frame(c, cx, cy, cw, ch, 0xFF000000 | ThemeKey.LINE.get());
        int ty = cy + 11;
        for (String s : wrap(c, Lang.t("Noget her spiller for dig. Serveren kan give ban for det. Brug det på egen risiko."), cw - 24)) {
            c.text(s, cx + 12, ty, ThemeKey.TEXT.get());
            ty += 11;
        }
        int bw = 70, bx = cx + cw - bw - 12, by = cy + ch - 24;
        boolean over = mx >= bx && mx < bx + bw && my >= by && my < by + 15;
        c.rect(bx, by, bw, 15, over ? ThemeKey.BUTTON_HOVER.get() : ThemeKey.BUTTON.get());
        String ok = Lang.t("Forstået");
        c.text(ok, bx + (bw - c.textWidth(ok)) / 2, by + 4, ThemeKey.TEXT.get());
        spot(bx, by, bw, 15, () -> {
            cfg().riskSeen = true;
            cfg().save();
        });
    }

    // ------------------------------------------------------------ the small parts

    private void knob(HubCanvas c, Hub.Toggle t, int x, int y, int w, int h) {
        float at = motion.to(t.on, t.on.getAsBoolean(), 135f);
        int fill = Style.mix(ThemeKey.SWITCH_OFF.get(), Style.getAccentColor(), at);
        c.rect(x + 1, y, w - 2, h, fill);
        c.rect(x, y + 1, w, h - 2, fill);
        int k = h - 4;
        c.rect(x + 2 + Math.round((w - 4 - k) * at), y + 2, k, k, Style.mix(ThemeKey.SWITCH_DOT.get(), ThemeKey.SWITCH_DOT_ON.get(), at));
    }

    private void box(HubCanvas c, Object key, int x, int y, int w, String s, String empty, boolean focused) {
        c.rect(x, y, w, 14, ThemeKey.FIELD.get());
        frame(c, x, y, w, 14, Style.mix(0xFF000000 | ThemeKey.LINE.get(), ThemeKey.FIELD_EDGE.get(), motion.to(key, focused, 130f)));
        boolean caret = focused && now / 500 % 2 == 0;
        if (s.isEmpty() && !focused) {
            c.text(trim(c, empty, w - 10), x + 5, y + 3, ThemeKey.TEXT_FAINT.get());
            return;
        }
        // The end is what is being written, so that is the part that stays in view.
        while (c.textWidth(s) > w - 12 && s.length() > 1) {
            s = s.substring(1);
        }
        c.text(s, x + 5, y + 3, ThemeKey.TEXT.get());
        if (caret) {
            c.rect(x + 5 + c.textWidth(s), y + 3, 1, 8, ThemeKey.TEXT.get());
        }
    }

    /** The line under the tab that is open. It slides over when another one is picked. */
    private void underline(HubCanvas c, Object key, int x, int at, int w, int y) {
        int from = Math.round(motion.to(key + "x", at, 150f)), to = Math.round(motion.to(key + "end", at + w, 150f));
        c.rect(x + from, y, to - from, 1, ThemeKey.TEXT.get());
    }

    private static void frame(HubCanvas c, int x, int y, int w, int h, int argb) {
        c.rect(x, y, w, 1, argb);
        c.rect(x, y + h - 1, w, 1, argb);
        c.rect(x, y + 1, 1, h - 2, argb);
        c.rect(x + w - 1, y + 1, 1, h - 2, argb);
    }

    /** The gear: a block with a tooth on each side and a hole in the middle, a quarter turn round when pointed at. */
    private void gear(HubCanvas c, int x, int y, int argb, boolean over) {
        float gearTurn = 90f * motion.to("gear", over, 220f);
        int s = GEAR_SIZE, cx = x + s / 2, cy = y + s / 2;
        c.turned(x + s / 2f, y + s / 2f, gearTurn, () -> {
            c.rect(cx - 1, y - 2, 3, 2, argb);
            c.rect(cx - 1, y + s, 3, 2, argb);
            c.rect(x - 2, cy - 1, 2, 3, argb);
            c.rect(x + s, cy - 1, 2, 3, argb);
            c.rect(x + 1, y, s - 2, 1, argb);
            c.rect(x, y + 1, s, s - 2, argb);
            c.rect(x + 1, y + s - 1, s - 2, 1, argb);
            c.rect(cx - 1, cy - 1, 3, 3, ThemeKey.ICON_HOLE.get());
        });
    }

    private static void bar(HubCanvas c, int x, int y, int h, int at, int max) {
        if (max > 0) {
            int bh = Math.max(12, h * h / (h + max));
            c.rect(x, y + (h - bh) * at / max, 1, bh, ThemeKey.SCROLL.get());
        }
    }

    private void clip(HubCanvas c, int x, int y, int w, int h) {
        clipTop = y;
        clipBottom = y + h;
        c.clip(x, y, w, h);
    }

    private void unclip(HubCanvas c) {
        c.unclip();
        clipTop = 0;
        clipBottom = Integer.MAX_VALUE;
    }

    private boolean over(int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, clipTop) && mouseY < Math.min(y + h, clipBottom);
    }

    private Spot spot(int x, int y, int w, int h, Runnable click) {
        Spot s = new Spot();
        s.x = x;
        s.y = Math.max(y, clipTop);
        s.w = w;
        s.h = Math.min(y + h, clipBottom) - s.y;
        s.click = click;
        spots.add(s);
        return s;
    }

    private static String trim(HubCanvas c, String s, int w) {
        if (c.textWidth(s) <= w) {
            return s;
        }
        while (!s.isEmpty() && c.textWidth(s + "...") > w) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "...";
    }

    private static List<String> wrap(HubCanvas c, String s, int w) {
        List<String> out = new ArrayList<String>();
        String line = "";
        for (String word : s.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && c.textWidth(longer) > w) {
                out.add(line);
                line = word;
            } else {
                line = longer;
            }
        }
        out.add(line);
        return out;
    }

    // ------------------------------------------------------------ mouse and keys

    /** True when there was something there. */
    boolean click(int x, int y) {
        for (int i = spots.size() - 1; i >= 0; i--) {
            Spot s = spots.get(i);
            if (x >= s.x && x < s.x + s.w && y >= s.y && y < s.y + s.h) {
                searching = false;
                if (typing != s.field) {
                    blur(); // a click anywhere else finishes what was being written
                }
                s.click.run();
                return true;
            }
        }
        searching = false;
        blur();
        return false;
    }

    void wheel(int x, int notches) {
        if (x < listRight) {
            listScroll = Math.max(0, Math.min(listMax, listScroll - notches * ROW));
        } else {
            pageScroll = Math.max(0, Math.min(pageMax, pageScroll - notches * ROW));
        }
    }

    boolean writing() {
        return searching || typing != null;
    }

    /** Stops writing. A setting keeps what was written; something to send with Enter does not send it. */
    void blur() {
        Hub.Field f = typing;
        typing = null;
        if (f != null && f.value != null && !typed.trim().isEmpty() && !typed.equals(f.value.get())) {
            f.enter.accept(typed.trim());
        }
    }

    /** @param paste what is on the clipboard, if this was the key for that. False when the key means nothing here. */
    boolean key(char ch, int key, String paste) {
        if (!cfg().riskSeen) {
            return false;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            if (typing != null) {
                typing = null;
                return true;
            }
            boolean had = searching || !search.isEmpty();
            searching = false;
            search = "";
            return had;
        }
        if (writing()) {
            write(ch, key, paste);
            return true;
        }
        List<Hub.Entry> l = listed();
        if ((key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) && !l.isEmpty()) {
            int i = l.indexOf(entry) + (key == Keyboard.KEY_UP ? -1 : 1);
            open(l.get(Math.max(0, Math.min(l.size() - 1, i))));
            int top = l.indexOf(entry) * ROW;
            listScroll = Math.max(top - 120, Math.min(top, listScroll));
            return true;
        }
        if ((key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) && entry.tabs.size() > 1) {
            int n = entry.tabs.size();
            tab((tab() + (key == Keyboard.KEY_LEFT ? n - 1 : 1)) % n);
            return true;
        }
        if (key == Keyboard.KEY_RETURN && entry.power != null) {
            entry.power.flip.run();
            return true;
        }
        return false;
    }

    private void write(char ch, int key, String paste) {
        if (searching && (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN)) {
            // Through what was found, still writing: Enter or a click keeps it.
            List<Hub.Entry> l = listed();
            if (!l.isEmpty()) {
                int i = l.indexOf(entry) + (key == Keyboard.KEY_UP ? -1 : 1);
                pick(l.get(Math.max(0, Math.min(l.size() - 1, i))));
                chosen = true;
                int top = l.indexOf(entry) * ROW;
                listScroll = Math.max(top - 120, Math.min(top, listScroll));
            }
            return;
        }
        String s = searching ? search : typed;
        int max = searching ? 24 : typing.max;
        if (key == Keyboard.KEY_RETURN) {
            if (searching) {
                searching = false;
                List<Hub.Entry> l = listed();
                if (!l.isEmpty() && !search.trim().isEmpty()) {
                    // What the arrows or the search chose stays; picked again for the tab with the words on.
                    pick(chosen && l.contains(entry) ? entry : l.get(0));
                }
            } else if (typing.value != null) {
                blur();
            } else if (!s.trim().isEmpty()) {
                Hub.Field f = typing;
                typed = "";
                f.enter.accept(s.trim());
            }
            return;
        }
        if (key == Keyboard.KEY_BACK) {
            s = s.isEmpty() ? s : s.substring(0, s.length() - 1);
        } else {
            for (char one : (paste != null ? paste : String.valueOf(ch)).toCharArray()) {
                if (one >= ' ' && one != 127 && one != '§' && s.length() < max) {
                    s += one;
                }
            }
        }
        if (searching) {
            search = s;
            listScroll = 0;
            chosen = false;
            jump();
        } else {
            typed = s;
        }
    }

    // ------------------------------------------------------------ for the tests and the pictures

    /** The name of what is open, for the tests. */
    String openName() {
        return entry == null ? null : entry.name;
    }

    /** Presses the line with this label on the page that is open. False when there is none. */
    boolean press(String label) {
        for (Hub.Row r : entry.tabs.get(tab()).rows) {
            if (!r.label.equals(label) || !r.when.getAsBoolean()) {
                continue;
            }
            if (r instanceof Hub.Toggle) {
                ((Hub.Toggle) r).flip.run();
            } else if (r instanceof Hub.Choice) {
                ((Hub.Choice) r).move.accept(1);
            } else if (r instanceof Hub.Button) {
                ((Hub.Button) r).press.run();
            }
            return true;
        }
        return false;
    }
}
