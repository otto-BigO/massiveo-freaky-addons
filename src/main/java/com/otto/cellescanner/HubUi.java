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
    private static final int PAD = 10;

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
    /** Where the next letter goes, and whether all of it is marked. */
    private int caret;
    private boolean marked;

    private int listScroll, listMax, pageScroll, pageMax;
    /** Where the list was last drawn, for the wheel. */
    private Box listAt = new Box(0, 0, 0, 0);
    private int columns = 1;
    /** Where the page is, for the line at the bottom of it. Null when there is none. */
    private Box hintAt;
    private int mouseX, mouseY;
    private int clipTop, clipBottom;
    /** Where the page or the list that is being drawn is cut off. */
    private Box clipped = new Box(0, 0, 0, 0);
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

        int w = Math.min(Size.WINDOW_W.get(), sw - 12), h = Math.min(Size.WINDOW_H.get(), sh - 12);
        Feel f = Feel.live;
        float here = motion.swing(openedAt, 160f) * (1f - away), off = 1f - here;
        int x = (sw - w) / 2 + Math.round(f.open == Feel.Open.SIDE ? -40 * off : 0);
        int y = (sh - h) / 2 + Math.round((f.open == Feel.Open.RISE ? 8 : f.open == Feel.Open.DROP ? -24 : 0) * off + 18 * away);
        c.fade(shown);
        c.rect(0, 0, sw, sh, ThemeKey.SHADE.get());
        if (cfg().hubMotion && f.ownFalls()) {
            Falling.draw(c, f, 0, 0, sw, sh, time, shown);
        }
        Box at = new Box(x, y, w, h);
        if (f.open == Feel.Open.GROW && Math.abs(off) > 0.001f) {
            c.scaled(x + w / 2f, y + h / 2f, 1f - 0.08f * off, () -> window(c, at));
        } else {
            window(c, at);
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

    /** Drawn as an example, for the Studio: nothing in it reacts, and what it says is made up. */
    private boolean sample;

    /** The window with this page in it, and nothing round it. */
    void sample(HubCanvas c, Hub.Entry page, Box at, long time) {
        still(time);
        entry = page;
        hint = "Mens menuen er åben.";
        window(c, at);
    }

    /** The card beside the window. Says how large it came out. */
    Box sampleCard(HubCanvas c, int x, int y, long time) {
        still(time);
        active(c, x, y, Integer.MAX_VALUE);
        return new Box(cardX, cardY, cardW, cardH);
    }

    private void still(long time) {
        sample = true;
        now = time;
        motion.frame(time, false);
        shown = 1f;
        spots.clear();
        mouseX = mouseY = -1;
        clipTop = 0;
        clipBottom = Integer.MAX_VALUE;
    }

    private void window(HubCanvas c, Box at) {
        int bg = Style.background();
        int line = (bg & 0xFF000000) | ThemeKey.LINE.get();
        hintAt = null;
        Sheet s = new Sheet(c, Surface.WINDOW)
                .box(Part.WINDOW_CARD, bg)
                .edge(Part.WINDOW_EDGE, line)
                .add(Part.HEAD, 0, 0, b -> head(c, b))
                .box(Part.HEAD_LINE, line)
                .box(Part.LIST_LINE, line)
                .add(Part.LIST, 0, 0, b -> list(c, b));
        if (entry != null) {
            s.add(Part.PAGE, 0, 0, b -> page(c, b.x, b.y, b.w, b.h));
        }
        s.draw(at);
        if (hintAt != null && hint != null && !hint.isEmpty()) {
            // Last, for whatever has something to say to have said it.
            new Sheet(c, Surface.PAGE).only().text(Part.PAGE_HINT, Lang.t(hint), ThemeKey.TEXT_DIM.get()).draw(hintAt);
        }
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
            if (e.group != Hub.GEAR && e.power != null && (sample ? on.size() < 3 : e.power.on.getAsBoolean())) {
                on.add(e);
            }
        }
        String title = Lang.t("Slået til");
        String n = String.valueOf(on.size());
        int bg = Style.background(), line = (bg & 0xFF000000) | ThemeKey.LINE.get(), high = Size.CARD_ROW.get();
        int widest = 0, aside = Part.LIST_ICON.place().shown ? 7 : 0; // it goes with the list: a dot, or an icon
        for (Hub.Entry e : on) {
            widest = Math.max(widest, c.textWidth(Lang.t(e.name)) + 26 + aside);
        }
        Sheet s = new Sheet(c, Surface.CARD).name("titel", title).name("antal", n)
                .box(Part.CARD_CARD, bg)
                .edge(Part.CARD_EDGE, line)
                .text(Part.CARD_TITLE, title, ThemeKey.TEXT_DIM.get())
                .text(Part.CARD_COUNT, n, ThemeKey.TEXT_FAINT.get())
                .box(Part.CARD_LINE, line)
                .add(Part.CARD_LIST, widest, Math.max(1, on.size()) * high + 4, b -> activeList(c, on, b, high));
        int w = s.needW(0);
        if (x + w > sw - 4) {
            return;
        }
        // Comes in a moment after the window, from a little to the left.
        float in = motion.since(openedAt + 60, 180f) * (1f - away);
        x -= Math.round(6 * (1f - in));
        int h = s.needH(0);
        // How tall it is follows what is switched on, rather than jumping.
        h = Math.round(motion.to("activeH", h, 140f));
        cardX = x;
        cardY = y;
        cardW = w;
        cardH = h;
        c.fade(shown * in);
        s.draw(new Box(x, y, w, h));
        c.fade(shown);
    }

    private void activeList(HubCanvas c, List<Hub.Entry> on, Box b, int high) {
        int x = b.x + 2, w = b.w - 4, ty = b.y + 3, mid = (high - 8) / 2;
        if (on.isEmpty()) {
            c.text(Lang.t("Intet"), x + 5, ty + mid, ThemeKey.TEXT_FAINT.get());
        }
        int accent = 0xFF000000 | Style.getAccentColor();
        clip(c, b.x, b.y, b.w, b.h);
        for (final Hub.Entry e : on) {
            boolean over = over(x, ty, w, high), here = e == entry;
            float lit = motion.to("act" + e.name, over, 110f);
            if (lit > 0.01f || here) {
                c.rect(x, ty, w, high, Style.fade(ThemeKey.BUTTON.get(), here ? 0.9f : 0.6f * lit));
            }
            int nudge = Math.round(2 * lit);
            int dot = here ? accent : Style.mix(ThemeKey.GROUP_DOT.get(), accent, lit);
            int aside = 0;
            if (Part.LIST_ICON.place().shown) {
                aside = 7;
                Icons.draw(c, Icons.of(e.name), new Box(x + 3 + nudge, ty + (high - 12) / 2, 12, 12), here ? Icon.State.ON
                        : over ? Icon.State.HOVER : Icon.State.OFF, 1f);
            } else {
                c.rect(x + 5 + nudge, ty + mid + 2, 3, 3, dot);
            }
            c.text(Lang.t(e.name), x + 12 + aside + nudge, ty + mid, here || over ? ThemeKey.TEXT.get() : ThemeKey.TEXT_LIST.get());
            spot(x, ty, w, high, () -> {
                search = "";
                searching = false;
                pick(e);
                motion.kick("act" + e.name, 1);
            });
            ty += high;
        }
        unclip(c);
    }

    /** True over the window or the card beside it. */
    boolean insideAny(int x, int y) {
        return inside(x, y) || cardW > 0 && x >= cardX && x < cardX + cardW && y >= cardY && y < cardY + cardH;
    }

    private void head(HubCanvas c, Box head) {
        int gap = Size.HEAD_GAP.get(), wide = 0;
        for (int i = 0; i < Hub.GROUPS.length; i++) {
            wide += i == Hub.GEAR ? 0 : c.textWidth(Lang.t(Hub.GROUPS[i])) + gap;
        }
        Box groups = Part.HEAD_TABS.on(head, wide, 8);
        new Sheet(c, Surface.HEAD)
                .add(Part.HEAD_TABS, wide, 8, b -> groups(c, b, gap))
                .add(Part.HEAD_GEAR, 0, 0, b -> gearSpot(c, b)).as(Icons.GEAR)
                .add(Part.HEAD_GITHUB, 0, 0, b -> githubSpot(c, b)).as(Icons.GITHUB)
                .add(Part.HEAD_SEARCH, 0, 0, b -> {
                    // The groups need the room, unless it has been put right on top of them.
                    int right = b.x + b.w, room = right - 2 - groups.x - groups.w;
                    boolean beside = b.y < groups.y + groups.h && groups.y < b.y + b.h && room >= 30;
                    int bw = beside ? Math.min(b.w, room) : b.w;
                    box(c, "search", right - bw, b.y, bw, b.h, search, Lang.t("Søg"), searching);
                    spot(right - bw, b.y, bw, b.h, this::find);
                })
                .draw(head);
    }

    private void groups(HubCanvas c, Box b, int gap) {
        int tx = b.x, y = b.y - 8, x = b.x;
        boolean all = !search.trim().isEmpty();
        for (int i = 0; i < Hub.GROUPS.length; i++) {
            final int g = i;
            if (i == Hub.GEAR) {
                continue;
            }
            int tw = c.textWidth(Lang.t(Hub.GROUPS[i]));
            boolean on = !all && group == i;
            float lit = motion.to("group" + i, on ? 1f : over(tx - 5, y, tw + 10, 24) ? 0.75f : 0f, 130f);
            c.text(Lang.t(Hub.GROUPS[i]), tx, y + 8, Style.mix(ThemeKey.TEXT_DIM.get(), ThemeKey.TEXT.get(), lit));
            if (on) {
                underline(c, "group", x, tx - x, tw, y + 23);
            }
            spot(tx - 5, y, tw + 10, 24, () -> {
                search = "";
                group(g);
            });
            tx += tw + gap;
        }
    }

    private void gearSpot(HubCanvas c, Box b) {
        boolean on = search.trim().isEmpty() && group == Hub.GEAR, over = over(b.x - 5, b.y - 8, b.w + 11, b.h + 15);
        if (Icons.live.containsKey(Icons.GEAR)) {
            // Its teeth are outside the box, so one that is drawn may be too.
            Icons.draw(c, Icons.GEAR, new Box(b.x - 2, b.y - 2, b.w + 4, b.h + 4), on ? Icon.State.ON : over ? Icon.State.HOVER : Icon.State.NORMAL, 1f);
        } else {
            gear(c, b.x, b.y, Math.min(b.w, b.h), on || over ? ThemeKey.ICON_HOVER.get() : ThemeKey.ICON.get(), over);
        }
        if (over) {
            hint = Lang.t(Hub.GROUPS[Hub.GEAR]);
        }
        spot(b.x - 5, b.y - 8, b.w + 11, b.h + 15, () -> {
            search = "";
            group(Hub.GEAR);
        });
    }

    private void githubSpot(HubCanvas c, Box b) {
        boolean overHub = over(b.x - 4, b.y - 7, b.w + 8, b.h + 13);
        if (Icons.live.containsKey(Icons.GITHUB)) {
            Icons.draw(c, Icons.GITHUB, b, overHub ? Icon.State.HOVER : Icon.State.NORMAL, 1f);
        } else {
            github(c, b.x, b.y, overHub);
        }
        if (overHub) {
            hint = Lang.t("Åbn modden på GitHub");
        }
        spot(b.x - 4, b.y - 7, b.w + 8, b.h + 13, () -> {
            motion.kick("github", 1);
            Links.open(Links.REPO);
        });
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

    private void list(HubCanvas c, Box b) {
        listAt = b;
        int x = b.x, y = b.y, h = b.h, high = Size.LIST_ROW.get();
        List<Hub.Entry> l = listed();
        columns = Math.max(1, (b.w - 8) / Size.LIST_COLUMN.get());
        int cw = (b.w - 8) / columns;
        listMax = Math.max(0, (l.size() + columns - 1) / columns * high + 8 - h);
        listScroll = Math.max(0, Math.min(listMax, listScroll));
        String where = search.trim().isEmpty() ? "list" + group : "list";
        int scrolled = Math.round(motion.to(where, listScroll, 150f));
        clip(c, x + 1, y, b.w - 1, h);
        int top = y + 4 - scrolled;
        int at = sample ? 0 : l.indexOf(entry);
        if (at >= 0) {
            c.rect(x + 4 + Math.round(motion.to(where + "atx", at % columns * cw, 140f)),
                    top + Math.round(motion.to(where + "at", at / columns * high, 140f)), cw, high - 1, ThemeKey.BUTTON.get());
        }
        for (int i = 0; i < l.size(); i++) {
            final Hub.Entry e = l.get(i);
            final int rx = x + 4 + i % columns * cw, ry = top + i / columns * high;
            boolean here = i == at, over = over(rx, ry, cw, high);
            float lit = motion.to(e, over && !here, 120f);
            c.rect(rx, ry, cw, high - 1, Style.fade(ThemeKey.BUTTON.get(), 0.55f * lit));
            boolean on = e.power != null && e.power.on.getAsBoolean();
            int nudge = Math.round(2 * lit);
            if (here) {
                // A short flash when the search has just opened it.
                float flash = Math.abs(motion.kicked("jump"));
                if (flash > 0f) {
                    c.rect(rx, ry, cw, high - 1, Style.fade(0xFF000000 | Style.getAccentColor(), 0.35f * flash));
                }
            }
            spot(rx, ry, cw, high - 1, () -> pick(e));
            Sheet s = new Sheet(c, Surface.LIST_ROW).name("navn", Lang.t(e.name))
                    .icon(Part.LIST_ICON, Icons.of(e.name), on ? Icon.State.ON : over || here ? Icon.State.HOVER : e.power == null ? Icon.State.NORMAL : Icon.State.OFF, nudge)
                    .text(Part.LIST_NAME, Lang.t(e.name),
                    here || on || e.power == null ? ThemeKey.TEXT.get() : ThemeKey.TEXT_LIST.get(), nudge, Icons.room(Part.LIST_ICON));
            if (e.power != null) {
                s.add(Part.LIST_SWITCH, 0, 0, k -> {
                    knob(c, e.power, k);
                    spot(k.x - 4, k.y - 4, k.w + 9, k.h + 8, () -> {
                        e.power.flip.run();
                    });
                });
            }
            s.draw(new Box(rx, ry, cw, high - 1));
        }
        if (l.isEmpty()) {
            c.text(Lang.t("Intet fundet"), x + PAD, y + 8, ThemeKey.TEXT_FAINT.get());
        }
        unclip(c);
        bar(c, x + b.w - 2, y, h, scrolled, listMax);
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
        int bottom = y + h - Size.PAGE_FOOT.get();
        Box whole = new Box(x, y, w, h);
        float in = motion.since(turnedAt, 150f), there = shown * (0.3f + 0.7f * in);
        if (turnedFrom == 0) {
            c.fade(there);
            y += Math.round(4 * (1f - in));
        }
        String said = entry.status == null ? "" : Lang.t(entry.status.get());
        String status = said.isEmpty() ? "" : Character.toUpperCase(said.charAt(0)) + said.substring(1);
        Sheet top = new Sheet(c, Surface.PAGE).name("navn", Lang.t(entry.name)).name("status", status)
                .icon(Part.PAGE_ICON, Icons.of(entry.name), Icon.State.NORMAL, 0)
                .text(Part.PAGE_TITLE, Lang.t(entry.name), ThemeKey.TEXT.get(), 0, Icons.room(Part.PAGE_ICON));
        if (entry.power != null) {
            boolean on = entry.power.on.getAsBoolean();
            top.add(Part.PAGE_SWITCH, 0, 0, b -> {
                knob(c, entry.power, b);
                spot(b.x - 26, b.y - 4, b.w + 26, b.h + 8, entry.power.flip);
            });
            top.text(Part.PAGE_STATE, Lang.t(on ? "Til" : "Fra"), on ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
        }
        top.draw(new Box(x, y, w, h));
        y += Size.PAGE_HEAD.get();
        if (!status.isEmpty()) {
            new Sheet(c, Surface.PAGE).only().name("navn", Lang.t(entry.name)).name("status", status)
                    .text(Part.PAGE_STATUS, status, ThemeKey.TEXT_DIM.get()).draw(new Box(x, y, w, 13));
            y += 13;
            float part = entry.progress == null ? 0f : entry.progress.get();
            if (part > 0f) {
                new Sheet(c, Surface.PAGE).only().add(Part.PAGE_PROGRESS, 0, 0, b -> {
                    c.rect(b.x, b.y, b.w, b.h, ThemeKey.BUTTON.get());
                    c.rect(b.x, b.y, Math.round(b.w * part), b.h, Style.getAccentColor());
                }).draw(new Box(x, y, w, 7));
                y += 7;
            }
        }
        if (entry.tabs.size() > 1) {
            int wide = -12;
            for (Hub.Tab t : entry.tabs) {
                wide += c.textWidth(Lang.t(t.name)) + 12;
            }
            new Sheet(c, Surface.PAGE).only().add(Part.PAGE_TABS, wide, 8, b -> tabs(c, b)).draw(new Box(x, y, w, 16));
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
        hintAt = whole;
    }

    private void tabs(HubCanvas c, Box b) {
        int tx = b.x;
        for (int i = 0; i < entry.tabs.size(); i++) {
            final int t = i;
            String name = Lang.t(entry.tabs.get(i).name);
            int tw = c.textWidth(name);
            boolean here = i == tab();
            float lit = motion.to(entry.tabs.get(i), here ? 1f : over(tx - 4, b.y - 4, tw + 8, 15) ? 0.75f : 0f, 130f);
            c.text(name, tx, b.y, Style.mix(ThemeKey.TEXT_DIM.get(), ThemeKey.TEXT.get(), lit));
            if (here) {
                underline(c, "tab " + entry.name, b.x, tx - b.x, tw, b.y + 10);
            }
            spot(tx - 4, b.y - 4, tw + 8, 15, () -> tab(t));
            tx += tw + 12;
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
        if (r instanceof Hub.Look) {
            return look(c, (Hub.Look) r, x, y, w);
        }
        if (r instanceof Hub.Items) {
            return items(c, (Hub.Items) r, x, y, w);
        }
        final int high = Size.ROW.get();
        boolean over = over(x - 4, y, w + 8, high);
        c.rect(x - 4, y, w + 8, high - 1, Style.fade(ThemeKey.BUTTON.get(), 0.45f * motion.to(r, over, 120f)));
        if (over) {
            hint = r.hint;
        }
        Sheet s = new Sheet(c, Surface.ROW).name("navn", Lang.t(r.label))
                .box(Part.ROW_LINE, Style.fade(ThemeKey.BUTTON.get(), 0.5f)) // leads the eye from the label to what belongs to it
                .text(Part.ROW_NAME, Lang.t(r.label), ThemeKey.TEXT.get());
        if (r instanceof Hub.Toggle) {
            Hub.Toggle t = (Hub.Toggle) r;
            s.add(Part.ROW_SWITCH, 0, 0, b -> knob(c, t, b));
            spot(x - 4, y, w + 8, high - 1, t.flip);
        } else if (r instanceof Hub.Choice) {
            s.add(Part.ROW_CHOICE, 0, 0, b -> choice(c, (Hub.Choice) r, b));
        } else if (r instanceof Hub.Button) {
            String text = trim(c, Lang.t(((Hub.Button) r).text.get()), 110);
            s.add(Part.ROW_BUTTON, Math.max(48, c.textWidth(text) + 14), 0, b -> button(c, (Hub.Button) r, text, b));
        } else if (r instanceof Hub.Field) {
            final Hub.Field f = (Hub.Field) r;
            s.add(Part.ROW_FIELD, 0, 0, b -> {
                boolean mine = typing == f;
                box(c, f.enter, b.x, b.y, b.w, b.h, mine ? typed : f.value == null ? "" : f.value.get(),
                        f.value == null ? Lang.t("Skriv og tryk Enter") : "", mine);
                spot(b.x, b.y - 2, b.w, b.h + 4, () -> {
                    if (typing != f) {
                        typing = f;
                        typed = f.value == null ? "" : f.value.get();
                        caret = typed.length();
                        marked = false;
                    }
                }).field = f;
            });
        }
        s.draw(new Box(x, y, w, high));
        return high;
    }

    /** The top of writing that is in the middle of something this high. */
    private static int middle(Box b) {
        return b.y + (b.h - 7) / 2;
    }

    private void choice(HubCanvas c, final Hub.Choice ch, Box b) {
        int bx = b.x, bw = b.w, y = b.y - 1, high = b.h + 3, ty = middle(b);
        c.rect(bx, b.y, bw, b.h, ThemeKey.BUTTON.get());
        boolean left = over(bx, y, 16, high), right = over(bx + bw - 16, y, 16, high);
        c.text("<", bx + 6, ty, left ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
        c.text(">", bx + bw - 10, ty, right ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
        String s = trim(c, ch.own ? ch.value.get() : Lang.t(ch.value.get()), bw - 32);
        float kick = motion.kicked(ch);
        int left0 = bx + (bw - c.textWidth(s)) / 2 + Math.round(5 * kick), rgb = ch.swatch == null ? -1 : ch.swatch.getAsInt();
        if (rgb >= 0) {
            left0 += 6;
            c.rect(left0 - 12, ty - 1, 9, 9, 0xFF000000 | rgb);
        }
        c.text(s, left0, ty, Style.fade(ThemeKey.TEXT.get(), 1f - 0.6f * Math.abs(kick)));
        spot(bx, y, bw / 2, high, () -> {
            motion.kick(ch, -1);
            ch.move.accept(-1);
        });
        spot(bx + bw / 2, y, bw / 2, high, () -> {
            motion.kick(ch, 1);
            ch.move.accept(1);
        });
    }

    private void button(HubCanvas c, final Hub.Button b, String s, Box at) {
        int bx = at.x, bw = at.w, y = at.y - 1, high = at.h + 3;
        float kick = motion.kicked(b);
        int fill = Style.mix(ThemeKey.BUTTON.get(), ThemeKey.BUTTON_HOVER.get(), motion.to(b.text, over(bx, y, bw, high), 120f));
        c.rect(bx, at.y, bw, at.h, Style.mix(fill, ThemeKey.BUTTON_PRESS.get(), kick));
        c.text(s, bx + (bw - c.textWidth(s)) / 2, middle(at) + (kick > 0.4f ? 1 : 0), ThemeKey.TEXT.get());
        spot(bx, y, bw, high, () -> {
            motion.kick(b, 1);
            if (b.closes) {
                close.run();
            }
            b.press.run();
        });
        if (b.clear != null && b.canClear.getAsBoolean()) {
            // Beside the button, on the side there is room.
            int xx = Part.ROW_BUTTON.place().side == Place.Side.LEFT ? bx + bw + 4 : bx - 19;
            boolean overX = over(xx, y, 15, high);
            c.rect(xx, at.y, 15, at.h, Style.mix(ThemeKey.BUTTON.get(), ThemeKey.BUTTON_HOVER.get(), motion.to(b.clear, overX, 120f)));
            c.text("x", xx + (15 - c.textWidth("x")) / 2, middle(at) - 1, overX ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
            if (overX) {
                hint = Lang.t("Fjern det valgte");
            }
            spot(xx, y, 15, high, b.clear);
        }
    }

    private int items(HubCanvas c, final Hub.Items r, int x, int y, int w) {
        List<String> l = new ArrayList<String>(r.items.get());
        if (l.isEmpty()) {
            c.text(Lang.t(r.label), x, y + 5, ThemeKey.TEXT_FAINT.get());
            return Size.ROW.get();
        }
        int ry = y + 3, high = Size.ITEM.get(), ty = (high - 7) / 2;
        for (final String s : l) {
            boolean over = over(x - 4, ry, w + 8, high);
            if (over) {
                c.rect(x - 4, ry, w + 8, high, Style.fade(ThemeKey.BUTTON.get(), 0.45f));
                String verb = Lang.t(r.verb);
                c.text(verb, x + w - c.textWidth(verb), ry + ty, ThemeKey.TEXT.get());
            }
            String name = trim(c, s, w / 2);
            c.text(name, x, ry + ty, over ? ThemeKey.TEXT.get() : ThemeKey.TEXT_ITEM.get());
            c.text(Lang.t(r.note.apply(s)), x + c.textWidth(name) + 8, ry + ty, ThemeKey.TEXT_FAINT.get());
            spot(x - 4, ry, w + 8, high, () -> r.click.accept(s));
            ry += high;
        }
        return ry - y + 3;
    }

    private static final int LOOK_H = 88;
    /** The window in the picture of a theme. */
    private HubUi small;
    private final SkyView sky = new SkyView();

    private int look(HubCanvas c, Hub.Look r, int x, int y, int w) {
        Theme t = r.theme.get();
        if (t == null) {
            return 0;
        }
        int ww = t.layout.get(Size.WINDOW_W), wh = t.layout.get(Size.WINDOW_H), top = y + 4;
        boolean outside = !t.sky.isPlain();
        int pw, ph = LOOK_H;
        float k = Math.min(LOOK_H / (float) wh, w * 0.62f / ww);
        if (outside) { // the sky fills it, and the window is in front
            pw = Math.min(156, Math.round(w * 0.62f));
            k = Math.min(ph * 0.62f / wh, pw * 0.8f / ww);
        } else {
            pw = Math.round(ww * k);
            ph = Math.round(wh * k);
        }
        float scale = k;
        int wx = outside ? x + (pw - Math.round(ww * k)) / 2 : x, wy = outside ? top + ph - Math.round(wh * k) : top;
        Box page = clipped;
        int y0 = Math.max(top, page.y), y1 = Math.min(top + ph, page.y + page.h);
        if (y1 > y0) {
            if (small == null) {
                small = new HubUi(() -> { });
            }
            t.during(() -> {
                if (outside) {
                    Img i = sky.get(t.sky, pw * 2, LOOK_H * 2, 0f, 24f, 3000);
                    clip(c, x, y0, pw, y1 - y0);
                    c.image(i, 0, 0, i.w, i.h, x, top, pw, LOOK_H, -1);
                }
                ZoomCanvas z = new ZoomCanvas(c, new Box(x, y0, pw, y1 - y0), Math.round(wx / scale), Math.round(wy / scale), scale);
                z.run(() -> small.sample(z, HubList.all().get(0), new Box(0, 0, ww, wh), now));
            });
            c.fade(shown);
            clip(c, page.x, page.y, page.w, page.h);
        }
        int ty = top + 1;
        for (String s : r.lines.get()) {
            c.text(trim(c, s, w - pw - 12), x + pw + 12, ty, ty == top + 1 ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
            ty += 12;
        }
        return Math.max(ph, ty - top) + 10;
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
        Sheet.frame(c, cx, cy, cw, ch, 0xFF000000 | ThemeKey.LINE.get());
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

    private void knob(HubCanvas c, Hub.Toggle t, Box b) {
        int x = b.x, y = b.y, w = b.w, h = b.h;
        float at = motion.to(t.on, t.on.getAsBoolean(), 135f);
        int fill = Style.mix(ThemeKey.SWITCH_OFF.get(), Style.getAccentColor(), at);
        c.rect(x + 1, y, w - 2, h, fill);
        c.rect(x, y + 1, w, h - 2, fill);
        int k = h - 4;
        c.rect(x + 2 + Math.round((w - 4 - k) * at), y + 2, k, k, Style.mix(ThemeKey.SWITCH_DOT.get(), ThemeKey.SWITCH_DOT_ON.get(), at));
    }

    private void box(HubCanvas c, Object key, int x, int y, int w, int h, String s, String empty, boolean focused) {
        int ty = y + (h - 7) / 2;
        c.rect(x, y, w, h, ThemeKey.FIELD.get());
        Sheet.frame(c, x, y, w, h, Style.mix(0xFF000000 | ThemeKey.LINE.get(), ThemeKey.FIELD_EDGE.get(), motion.to(key, focused, 130f)));
        boolean blink = focused && now / 500 % 2 == 0;
        if (s.isEmpty() && !focused) {
            c.text(trim(c, empty, w - 10), x + 5, ty, ThemeKey.TEXT_FAINT.get());
            return;
        }
        // What is in view ends at the caret when the whole of it does not fit.
        int at = focused ? Math.max(0, Math.min(caret, s.length())) : s.length();
        int from = 0;
        while (from < at && c.textWidth(s.substring(from, at)) > w - 12) {
            from++;
        }
        int to = s.length();
        while (to > at && c.textWidth(s.substring(from, to)) > w - 12) {
            to--;
        }
        String seen = s.substring(from, to);
        if (focused && marked && !seen.isEmpty()) {
            c.rect(x + 4, ty - 1, c.textWidth(seen) + 2, 10, Style.fade(Style.getAccentColor(), 0.45f));
        }
        c.text(seen, x + 5, ty, ThemeKey.TEXT.get());
        if (blink && !marked) {
            c.rect(x + 5 + c.textWidth(s.substring(from, at)), ty, 1, 8, ThemeKey.TEXT.get());
        }
    }

    /** The line under the tab that is open. It slides over when another one is picked. */
    private void underline(HubCanvas c, Object key, int x, int at, int w, int y) {
        int from = Math.round(motion.to(key + "x", at, 150f)), to = Math.round(motion.to(key + "end", at + w, 150f));
        c.rect(x + from, y, to - from, 1, ThemeKey.TEXT.get());
    }

    /** The gear: a block with a tooth on each side and a hole in the middle, a quarter turn round when pointed at. */
    private void gear(HubCanvas c, int x, int y, int s, int argb, boolean over) {
        float gearTurn = 90f * motion.to("gear", over, 220f);
        int cx = x + s / 2, cy = y + s / 2;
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
        clipped = new Box(x, y, w, h);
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

    static String trim(HubCanvas c, String s, int w) {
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

    void wheel(int x, int y, int notches) {
        if (listAt.has(x, y)) {
            listScroll = Math.max(0, Math.min(listMax, listScroll - notches * Size.LIST_ROW.get()));
        } else {
            pageScroll = Math.max(0, Math.min(pageMax, pageScroll - notches * Size.ROW.get()));
        }
    }

    /** Into the search field, with the caret at the end of what is there. */
    void find() {
        if (!cfg().riskSeen) {
            return;
        }
        blur();
        searching = true;
        caret = search.length();
        marked = false;
    }

    /** A letter written with no field open goes to the search. */
    boolean typeToFind(char ch, int key) {
        if (writing() || !cfg().riskSeen || !Character.isLetter(ch)) {
            return false;
        }
        search = "";
        find();
        write(ch, key, null);
        return true;
    }

    /** Cmd or Ctrl + A: the next thing written takes the place of it all. */
    void markAll() {
        marked = writing();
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
            int top = l.indexOf(entry) / columns * Size.LIST_ROW.get();
            listScroll = Math.max(top - Math.max(0, Math.min(120, listAt.h - 2 * Size.LIST_ROW.get())), Math.min(top, listScroll));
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
                int top = l.indexOf(entry) / columns * Size.LIST_ROW.get();
                listScroll = Math.max(top - Math.max(0, Math.min(120, listAt.h - 2 * Size.LIST_ROW.get())), Math.min(top, listScroll));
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
                caret = 0;
                f.enter.accept(s.trim());
            }
            return;
        }
        caret = Math.max(0, Math.min(caret, s.length()));
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_HOME || key == Keyboard.KEY_END) {
            caret = key == Keyboard.KEY_HOME ? 0 : key == Keyboard.KEY_END ? s.length()
                    : marked ? (key == Keyboard.KEY_LEFT ? 0 : s.length())
                    : Math.max(0, Math.min(s.length(), caret + (key == Keyboard.KEY_LEFT ? -1 : 1)));
            marked = false;
            return;
        }
        boolean erase = key == Keyboard.KEY_BACK || key == Keyboard.KEY_DELETE;
        boolean some = paste != null || ch >= ' ' && ch != 127;
        if (marked && (erase || some)) {
            s = "";
            caret = 0;
            marked = false;
            if (erase) {
                some = false;
            }
        } else if (key == Keyboard.KEY_BACK && caret > 0) {
            s = s.substring(0, caret - 1) + s.substring(caret);
            caret--;
        } else if (key == Keyboard.KEY_DELETE && caret < s.length()) {
            s = s.substring(0, caret) + s.substring(caret + 1);
        }
        if (some && !erase) {
            for (char one : (paste != null ? paste : String.valueOf(ch)).toCharArray()) {
                if (one >= ' ' && one != 127 && one != '§' && s.length() < max) {
                    s = s.substring(0, caret) + one + s.substring(caret);
                    caret++;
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
