package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.List;

/**
 * The Lite window: one window, a list down the left, the chosen thing's
 * settings on the right, and a line at the bottom that says what the mouse is
 * over. That is all of it. There are no screens behind screens: everything
 * the edition can do is at most two clicks from here.
 *
 * The look is three things at once, on purpose:
 *
 *  - Windows 7 for the bones: a glass title bar with its three buttons, a
 *    status bar with its grip, buttons that stand off the page.
 *  - Flipnote Studio for the hand: paper, three pens, shade made by dotting,
 *    and a line that is never drawn the same way twice (LiteSketch).
 *  - A PlayStation for the pictures: every feature has a model of a few flat
 *    triangles turning on a turntable (LiteModel), and the list has the red
 *    arrow of an old game menu.
 *
 * Auto Mine is the first thing in the list and the page the window opens on.
 * It is the only feature with more settings than fit on a page, so it is the
 * only one with tabs, and the only one that says what it is doing.
 *
 * This class only works out where things go and calls a LiteCanvas, so the
 * same code draws the window in the game and in the preview pictures.
 */
public final class LiteUi {

    public static final int W = 384, H = 226;
    private static final int TITLE_H = 18, EDGE = 4, STATUS_H = 13;
    private static final int LIST_W = 118, ROW_H = 22;
    /** The 3D picture in the corner of a page, and the big one on a page with nothing to set. */
    private static final int VIEW_W = 72, VIEW_H = 56, BIG_W = 118, BIG_H = 92;

    private static final int PAPER = LiteCanvas.PAPER, INK = LiteCanvas.INK,
            BLUE = LiteCanvas.BLUE, RED = LiteCanvas.RED;
    private static final int QUARTER = LiteCanvas.QUARTER, HALF = LiteCanvas.HALF, SOLID = LiteCanvas.SOLID;

    /** What a click did, for the screen that owns the window. */
    public enum Result {
        NOTHING, CHANGED, CLOSE
    }

    private static final int CLOSE = 0, ROW = 1, ROW_BOX = 2, POWER = 3, CHECK = 4, LESS = 5, MORE = 6, PUSH = 7,
            TAB = 8, KEY = 9;

    /** Somewhere that can be clicked. Worked out afresh each frame, then drawn and hit-tested from the same list. */
    private static final class Spot {
        final int kind, x, y, w, h, index;
        final LiteFeatures.Control control;
        final String hint;

        Spot(int kind, int x, int y, int w, int h, int index, LiteFeatures.Control control, String hint) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.index = index;
            this.control = control;
            this.hint = hint;
        }

        boolean holds(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final String title;
    private final String version;
    private int selected = 0;
    /** The tab each feature is on. Handed in, so whoever owns the window can keep it between openings. */
    private final int[] tabs;

    public LiteUi(String title, String version, int[] tabs) {
        this.title = title;
        this.version = version;
        this.tabs = tabs != null && tabs.length >= LiteFeatures.all().size() ? tabs
                : new int[LiteFeatures.all().size()];
    }

    public int selected() {
        return selected;
    }

    public void select(int index) {
        int n = LiteFeatures.all().size();
        selected = ((index % n) + n) % n;
    }

    public void toggleSelected() {
        LiteFeatures.all().get(selected).power.flip();
    }

    /** The next or the previous tab of the page that is open, round and round. */
    public void stepTab(int dir) {
        int n = LiteFeatures.all().get(selected).tabs.size();
        if (n > 1) {
            tabs[selected] = ((tab() + dir) % n + n) % n;
        }
    }

    private int tab() {
        int n = LiteFeatures.all().get(selected).tabs.size();
        return n == 0 ? 0 : Math.max(0, Math.min(n - 1, tabs[selected]));
    }

    // ---- where everything is -------------------------------------------------

    private List<Spot> layout(LiteCanvas c, int x0, int y0) {
        List<Spot> spots = new ArrayList<Spot>();
        List<LiteFeatures.Feature> all = LiteFeatures.all();

        spots.add(new Spot(CLOSE, x0 + W - 29, y0 + 2, 24, 12, 0, null, "Luk vinduet. B og Esc gør det samme."));

        int ly = y0 + TITLE_H + 5;
        for (int i = 0; i < all.size(); i++) {
            LiteFeatures.Feature f = all.get(i);
            int ry = ly + i * ROW_H;
            spots.add(new Spot(ROW_BOX, x0 + EDGE + LIST_W - 17, ry + 5, 13, 12, i, null,
                    (f.power.on() ? "Slå " + f.name + " fra." : "Slå " + f.name + " til.")));
            spots.add(new Spot(ROW, x0 + EDGE + 3, ry, LIST_W - 4, ROW_H - 1, i, null, f.name + ": " + f.blurb));
        }

        LiteFeatures.Feature f = all.get(selected);
        int px = pageX(x0), pw = pageW();
        int py = y0 + TITLE_H + 5;
        int powerW = Math.max(c.textWidth(f.onLabel), c.textWidth(f.offLabel)) + 18;
        spots.add(new Spot(POWER, px, py + (f.status != null ? 27 : 46), powerW, 15, selected, null,
                f.power.on() ? "Slå " + f.name + " fra." : "Slå " + f.name + " til."));

        int cy = py + 68;
        if (f.tabs.size() > 1) {
            int tx = px;
            for (int i = 0; i < f.tabs.size(); i++) {
                int tw = c.textWidth(f.tabs.get(i).name) + 12;
                spots.add(new Spot(TAB, tx, py + 75, tw, 13, i, null,
                        f.tabs.get(i).name + ". Pil til højre og venstre skifter side."));
                tx += tw + 2;
            }
            cy = py + 93;
        }

        int half = (pw - 4) / 2;
        boolean left = true;
        for (LiteFeatures.Control ctl : f.controls(tab())) {
            if (ctl instanceof LiteFeatures.Push) {
                // Buttons sit two to a row.
                spots.add(new Spot(PUSH, left ? px : px + half + 4, cy, half, 13, 0, ctl, ctl.hint));
                if (!left) {
                    cy += 15;
                }
                left = !left;
                continue;
            }
            if (!left) { // a button was left on its own: finish its row
                cy += 15;
                left = true;
            }
            if (ctl instanceof LiteFeatures.Key) {
                // Three to a row.
                int rows = (((LiteFeatures.Key) ctl).words.length + 2) / 3;
                spots.add(new Spot(KEY, px, cy + 3, pw, rows * 15, 0, ctl, ctl.hint));
                cy += rows * 15 + 4;
                continue;
            }
            if (ctl instanceof LiteFeatures.Check) {
                spots.add(new Spot(CHECK, px, cy, pw, 12, 0, ctl, ctl.hint));
            } else {
                spots.add(new Spot(LESS, px + pw - 116, cy, 12, 12, 0, ctl, ctl.hint));
                spots.add(new Spot(MORE, px + pw - 12, cy, 12, 12, 0, ctl, ctl.hint));
            }
            cy += 14;
        }
        return spots;
    }

    private static int pageX(int x0) {
        return x0 + EDGE + LIST_W + 10;
    }

    private static int pageW() {
        return W - EDGE - LIST_W - 10 - EDGE - 6;
    }

    // ---- drawing -------------------------------------------------------------

    /** @param now the time in milliseconds: the pen and the models both move by it */
    public void draw(LiteCanvas c, int screenW, int screenH, int mx, int my, long now) {
        int frame = LiteSketch.frame(now);
        int x0 = (screenW - W) / 2, y0 = (screenH - H) / 2;
        List<Spot> spots = layout(c, x0, y0);
        Spot over = null;
        for (Spot s : spots) {
            if (s.holds(mx, my)) {
                over = s;
                break;
            }
        }

        frameAndGlass(c, x0, y0, frame, over);
        list(c, x0, y0, frame, spots, over);
        page(c, x0, y0, frame, now, spots, over);
        statusBar(c, x0, y0, frame, over);
    }

    /** The window itself: its shadow, the glass border, the title bar and its buttons, the paper inside. */
    private void frameAndGlass(LiteCanvas c, int x0, int y0, int frame, Spot over) {
        // A dotted shadow, down and to the right.
        c.rect(x0 + 4, y0 + 5, W, H, INK, HALF);

        // The glass: paper underneath so the dots show, then a light wash all round.
        c.rect(x0 + 1, y0 + 1, W - 2, H - 2, PAPER, SOLID);
        c.rect(x0 + 1, y0 + 1, W - 2, H - 2, BLUE, QUARTER);

        // The title bar in flat facets, lighter along the top the way the real
        // glass has its sheen there.
        int top = y0 + 1, bottom = y0 + TITLE_H;
        int step = 24;
        for (int i = -1; i * step < W; i++) {
            int a = x0 + i * step + (LiteSketch.hash(i, 3) % 7);
            int b = x0 + (i + 1) * step + (LiteSketch.hash(i + 1, 3) % 7);
            int m = x0 + i * step + step / 2 + (LiteSketch.hash(i, 11) % 9);
            int n = x0 + (i + 1) * step + step / 2 + (LiteSketch.hash(i + 1, 11) % 9);
            facet(c, a, top, b, top, m, bottom, BLUE, 1 + LiteSketch.hash(i, 5) % 2, x0);
            facet(c, m, bottom, b, top, n, bottom, BLUE, 2 + LiteSketch.hash(i, 7) % 2, x0);
        }

        // The inside of the window.
        int ix = x0 + EDGE, iy = y0 + TITLE_H, iw = W - 2 * EDGE, ih = H - TITLE_H - EDGE;
        c.rect(ix, iy, iw, ih, PAPER, SOLID);
        LiteSketch.box(c, ix - 1, iy - 1, iw + 2, ih + 2, INK, 40, frame);
        LiteSketch.roundBox(c, x0, y0, W, H, INK, 20, frame);

        LiteSketch.plate(c, title, x0 + 10, y0 + 5, INK);

        // Minimise and maximise are there because a window has them. Only the
        // red one does anything.
        int bx = x0 + W - 29;
        c.rect(bx - 28, y0 + 2, 28, 12, PAPER, SOLID);
        c.rect(bx - 28, y0 + 2, 28, 12, BLUE, QUARTER);
        LiteSketch.box(c, bx - 28, y0 + 2, 15, 12, INK, 60, frame);
        LiteSketch.box(c, bx - 14, y0 + 2, 15, 12, INK, 64, frame);
        c.rect(bx - 24, y0 + 10, 6, 1, INK, SOLID);
        LiteSketch.box(c, bx - 10, y0 + 5, 7, 6, INK, 68, frame);
        boolean hot = over != null && over.kind == CLOSE;
        c.rect(bx, y0 + 2, 24, 12, RED, SOLID);
        if (hot) {
            c.rect(bx, y0 + 2, 24, 12, PAPER, QUARTER);
        }
        LiteSketch.box(c, bx, y0 + 2, 24, 12, INK, 72, frame);
        LiteSketch.line(c, bx + 9, y0 + 5, bx + 14, y0 + 10, PAPER, 76, frame);
        LiteSketch.line(c, bx + 10, y0 + 5, bx + 15, y0 + 10, PAPER, 76, frame);
        LiteSketch.line(c, bx + 14, y0 + 5, bx + 9, y0 + 10, PAPER, 77, frame);
        LiteSketch.line(c, bx + 15, y0 + 5, bx + 10, y0 + 10, PAPER, 77, frame);
    }

    /** One facet of the glass, kept inside the window's width. */
    private void facet(LiteCanvas c, int ax, int ay, int bx, int by, int cx, int cy, int rgb, int tone, int x0) {
        int lo = x0 + 1, hi = x0 + W - 1;
        c.tri(clamp(ax, lo, hi), ay, clamp(bx, lo, hi), by, clamp(cx, lo, hi), cy, rgb, tone);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private void list(LiteCanvas c, int x0, int y0, int frame, List<Spot> spots, Spot over) {
        List<LiteFeatures.Feature> all = LiteFeatures.all();
        for (Spot s : spots) {
            if (s.kind != ROW) {
                continue;
            }
            LiteFeatures.Feature f = all.get(s.index);
            boolean chosen = s.index == selected;
            boolean hot = over != null && over.index == s.index && (over.kind == ROW || over.kind == ROW_BOX);
            if (chosen) {
                // Two facets, not a flat tint: the half of the row towards the page is the lighter one.
                c.tri(s.x, s.y, s.x + s.w, s.y, s.x, s.y + s.h, BLUE, HALF);
                c.tri(s.x + s.w, s.y, s.x + s.w, s.y + s.h, s.x, s.y + s.h, BLUE, QUARTER);
                LiteSketch.box(c, s.x, s.y, s.w, s.h, BLUE, 100 + s.index * 4, frame);
            } else if (hot) {
                LiteSketch.box(c, s.x, s.y, s.w, s.h, BLUE, 100 + s.index * 4, frame);
            }
            if (chosen) {
                c.rect(s.x + 2, s.y + 2, 19, s.h - 4, PAPER, SOLID); // a clean patch for the picture
                LiteSketch.plate(c, f.name, s.x + 25, s.y + 7, INK);
                // The cursor of an old game menu: a red arrow that nudges from side to side.
                int nudge = frame == 1 ? 1 : 0;
                c.tri(s.x - 3 + nudge, s.y + 6, s.x - 3 + nudge, s.y + 15, s.x + 2 + nudge, s.y + 10.5f, RED, SOLID);
            } else {
                c.text(f.name, s.x + 25, s.y + 7, INK, 1);
            }
            LiteIcons.draw(c, f.icon, s.x + 3, s.y + 2, 1, frame);
            tick(c, s.x + s.w - 14, s.y + 5, f.power.on(), 200 + s.index * 8, frame);
        }
        // The line between the list and the page.
        int sx = x0 + EDGE + LIST_W + 3;
        LiteSketch.line(c, sx, y0 + TITLE_H + 4, sx, y0 + H - EDGE - STATUS_H - 4, INK, 90, frame);
    }

    /** A tick box, and when it is on, a tick that does not quite stay inside it. */
    private void tick(LiteCanvas c, int x, int y, boolean on, int seed, int frame) {
        c.rect(x, y, 11, 11, PAPER, SOLID);
        LiteSketch.box(c, x, y, 11, 11, INK, seed, frame);
        if (on) {
            LiteSketch.line(c, x + 2, y + 5, x + 4, y + 8, BLUE, seed + 4, frame);
            LiteSketch.line(c, x + 3, y + 5, x + 5, y + 8, BLUE, seed + 4, frame);
            LiteSketch.line(c, x + 4, y + 8, x + 11, y - 1, BLUE, seed + 5, frame);
            LiteSketch.line(c, x + 5, y + 8, x + 12, y - 1, BLUE, seed + 5, frame);
        }
    }

    /** A model on its turntable, in a frame that stands a little off the paper. */
    private void screen(LiteCanvas c, LiteFeatures.Feature f, int x, int y, int w, int h, long now, int seed, int frame) {
        c.rect(x + 2, y + h + 1, w + 1, 2, INK, HALF);
        c.rect(x + w + 1, y + 2, 2, h, INK, HALF);
        LiteModel.draw(c, f.icon, x, y, w, h, now, f.power.on());
        LiteSketch.box(c, x - 1, y - 1, w + 2, h + 2, INK, seed, frame);
    }

    private void page(LiteCanvas c, int x0, int y0, int frame, long now, List<Spot> spots, Spot over) {
        LiteFeatures.Feature f = LiteFeatures.all().get(selected);
        int px = pageX(x0), pw = pageW();
        int py = y0 + TITLE_H + 5;
        boolean plain = f.plain();
        int textW = plain ? pw : pw - VIEW_W - 10;

        if (!plain) {
            screen(c, f, px + pw - VIEW_W - 2, py, VIEW_W, VIEW_H, now, 300, frame);
        }

        c.text(f.name, px, py + 1, INK, 2);
        LiteSketch.squiggle(c, px, py + 20, Math.min(textW, c.textWidth(f.name) * 2), RED, 310, frame);

        if (f.status == null) {
            int ty = py + 26;
            for (String line : wrap(c, f.blurb, textW)) {
                c.text(line, px, ty, INK, 1);
                ty += 9;
            }
        }

        if (f.progress != null) {
            // How far through the job it is: the chunky bar of a Windows 7 file copy.
            int bx = px, by = py + 47, bw = textW - 2, bh = 9;
            c.rect(bx + 2, by + bh, bw - 1, 1, INK, HALF);
            c.rect(bx, by, bw, bh, PAPER, SOLID);
            int done = Math.round((bw - 4) * Math.max(0f, Math.min(1f, f.progress.get())));
            for (int i = 0; i < done; i++) {
                if (i % 7 != 6) { // a gap after every sixth pixel makes the chunks
                    c.rect(bx + 2 + i, by + 2, 1, bh - 4, BLUE, i >= done - 6 ? SOLID : LiteCanvas.MOST);
                }
            }
            LiteSketch.box(c, bx, by, bw, bh, INK, 330, frame);
        }

        if (f.stats != null) {
            // The numbers, in a row: what each is in ink, how much in blue.
            String[] stats = f.stats.get();
            int sx = px;
            for (int i = 0; i + 1 < stats.length; i += 2) {
                int need = c.textWidth(stats[i]) + 4 + c.textWidth(stats[i + 1]);
                if (sx + need > px + pw) {
                    break;
                }
                c.text(stats[i], sx, py + 62, INK, 1);
                c.text(stats[i + 1], sx + c.textWidth(stats[i]) + 4, py + 62, BLUE, 1);
                sx += need + 10;
            }
        }

        if (f.tabs.size() > 1) {
            tabs(c, f, px, pw, py + 75, frame, spots, over);
        }

        for (Spot s : spots) {
            boolean hot = over == s;
            if (s.kind == POWER) {
                boolean on = f.power.on();
                button(c, s, on ? f.offLabel : f.onLabel, hot, 320, frame);
                String state = f.status != null ? f.status.get() : (on ? "er slået til" : "er slået fra");
                state = fit(c, state, px + textW - (s.x + s.w + 7));
                c.text(state, s.x + s.w + 7, s.y + 4, on ? BLUE : INK, 1);
                if (on) {
                    LiteSketch.squiggle(c, s.x + s.w + 7, s.y + 13, c.textWidth(state), BLUE, 326, frame);
                }
            } else if (s.kind == CHECK) {
                LiteFeatures.Check k = (LiteFeatures.Check) s.control;
                tick(c, s.x, s.y, k.on(), 400 + s.y, frame);
                c.text(k.label, s.x + 16, s.y + 2, hot ? BLUE : INK, 1);
            } else if (s.kind == LESS) {
                LiteFeatures.Step st = (LiteFeatures.Step) s.control;
                c.text(st.label, px, s.y + 2, INK, 1);
                arrow(c, s, false, hot, 500 + s.y, frame);
                String v = fit(c, st.value(), 88);
                c.text(v, s.x + 13 + (91 - c.textWidth(v)) / 2, s.y + 2, BLUE, 1);
            } else if (s.kind == MORE) {
                arrow(c, s, true, hot, 520 + s.y, frame);
            } else if (s.kind == KEY) {
                // Each colour as it is in the world: a line on a block, with its edge under it.
                LiteFeatures.Key k = (LiteFeatures.Key) s.control;
                int[] rgb = k.colours();
                for (int i = 0; i < k.words.length; i++) {
                    int kx = s.x + (i % 3) * (s.w / 3), ky = s.y + (i / 3) * 15;
                    c.rect(kx, ky, 12, 12, 0x7A7A7A, SOLID);
                    c.rect(kx + 3, ky + 3, 4, 3, 0x8E8E8E, SOLID);
                    c.rect(kx + 6, ky + 7, 4, 3, 0x666666, SOLID);
                    edge(c, kx, ky, 12, 12, rgb[0]);
                    edge(c, kx + 1, ky + 1, 10, 10, rgb[i + 1]);
                    edge(c, kx + 2, ky + 2, 8, 8, rgb[0]);
                    c.text(k.words[i], kx + 16, ky + 2, INK, 1);
                }
            } else if (s.kind == PUSH) {
                LiteFeatures.Push p = (LiteFeatures.Push) s.control;
                button(c, s, p.label, hot, 600 + s.x + s.y, frame);
                if (p.tracksDone()) {
                    if (p.done()) {
                        LiteSketch.line(c, s.x + s.w - 11, s.y + 6, s.x + s.w - 9, s.y + 9, BLUE, 640 + s.y, frame);
                        LiteSketch.line(c, s.x + s.w - 9, s.y + 9, s.x + s.w - 4, s.y + 3, BLUE, 641 + s.y, frame);
                    } else {
                        c.rect(s.x + s.w - 8, s.y + 3, 2, 5, RED, SOLID);
                        c.rect(s.x + s.w - 8, s.y + 9, 2, 2, RED, SOLID);
                    }
                }
            }
        }

        if (plain) {
            // Nothing to set. Say so, and give the room to the picture instead of
            // leaving half a window empty.
            int tw = pw - BIG_W - 12;
            int ty2 = py + 72;
            for (String line : wrap(c, "Ingen indstillinger. Slå den til, så kører den.", tw)) {
                c.text(line, px, ty2, BLUE, 1);
                ty2 += 10;
            }
            LiteSketch.squiggle(c, px, ty2 + 3, tw - 8, INK, 700, frame);
            ty2 += 11;
            for (String line : wrap(c, "Automatik sker på eget ansvar.", tw)) {
                c.text(line, px, ty2, INK, 1);
                ty2 += 10;
            }
            screen(c, f, px + pw - BIG_W - 2, py + 68, BIG_W, BIG_H, now, 300, frame);
        }
    }

    /**
     * The tabs of a page with more settings than fit on it: folder tabs along
     * a line, the open one standing on the line with nothing under it.
     */
    private void tabs(LiteCanvas c, LiteFeatures.Feature f, int px, int pw, int ty, int frame, List<Spot> spots,
            Spot over) {
        int base = ty + 13;
        LiteSketch.line(c, px, base, px + pw - 1, base, INK, 730, frame);
        for (Spot s : spots) {
            if (s.kind != TAB) {
                continue;
            }
            boolean open = s.index == tab();
            boolean hot = over == s;
            String name = f.tabs.get(s.index).name;
            int top = open ? s.y : s.y + 3;
            // Paper over the line under the open tab (and a pixel more, for where the line wanders).
            c.rect(s.x, top, s.w, base - top + (open ? 2 : 0), PAPER, SOLID);
            LiteSketch.line(c, s.x, base - (open ? 0 : 1), s.x, top + 1, INK, 740 + s.index * 3, frame);
            LiteSketch.line(c, s.x + 1, top, s.x + s.w - 2, top, INK, 741 + s.index * 3, frame);
            LiteSketch.line(c, s.x + s.w - 1, top + 1, s.x + s.w - 1, base - (open ? 0 : 1), INK,
                    742 + s.index * 3, frame);
            int tx = s.x + (s.w - c.textWidth(name)) / 2;
            if (open) {
                c.rect(s.x + 1, top + 1, s.w - 2, 1, BLUE, SOLID); // the open one has a blue edge along its top
                c.text(name, tx, s.y + 4, INK, 1);
            } else {
                c.text(name, tx, s.y + 5, hot ? BLUE : INK, 1);
            }
        }
    }

    /** A Windows 7 button: a box that stands off the paper on a dotted shadow, and turns blue under the mouse. */
    private void button(LiteCanvas c, Spot s, String label, boolean hot, int seed, int frame) {
        c.rect(s.x + 2, s.y + s.h, s.w - 1, 1, INK, HALF);
        c.rect(s.x + s.w, s.y + 2, 1, s.h - 1, INK, HALF);
        c.rect(s.x, s.y, s.w, s.h, PAPER, SOLID);
        if (hot) {
            c.rect(s.x + 1, s.y + 1, s.w - 2, s.h - 2, BLUE, QUARTER);
        }
        LiteSketch.box(c, s.x, s.y, s.w, s.h, INK, seed, frame);
        int tw = c.textWidth(label);
        int tx = s.x + (s.w - tw) / 2, ty = s.y + (s.h - 8) / 2;
        if (hot) {
            LiteSketch.label(c, label, tx, ty, INK, 1);
        } else {
            c.text(label, tx, ty, INK, 1);
        }
    }

    /** The outline of a rectangle, one pixel wide, drawn with a ruler. */
    private static void edge(LiteCanvas c, int x, int y, int w, int h, int rgb) {
        c.rect(x, y, w, 1, rgb, SOLID);
        c.rect(x, y + h - 1, w, 1, rgb, SOLID);
        c.rect(x, y + 1, 1, h - 2, rgb, SOLID);
        c.rect(x + w - 1, y + 1, 1, h - 2, rgb, SOLID);
    }

    private void arrow(LiteCanvas c, Spot s, boolean right, boolean hot, int seed, int frame) {
        c.rect(s.x, s.y, s.w, s.h, PAPER, SOLID);
        if (hot) {
            c.rect(s.x + 1, s.y + 1, s.w - 2, s.h - 2, BLUE, QUARTER);
        }
        LiteSketch.box(c, s.x, s.y, s.w, s.h, INK, seed, frame);
        int mx = s.x + s.w / 2, my = s.y + s.h / 2;
        for (int i = 0; i < 3; i++) { // a small solid triangle
            int col = right ? mx - 1 + i : mx + 1 - i;
            c.rect(col, my - (2 - i), 1, (2 - i) * 2 + 1, INK, SOLID);
        }
    }

    private void statusBar(LiteCanvas c, int x0, int y0, int frame, Spot over) {
        int sy = y0 + H - EDGE - STATUS_H;
        int sx = x0 + EDGE, sw = W - 2 * EDGE;
        LiteSketch.line(c, sx, sy, sx + sw - 1, sy, INK, 800, frame);
        String text = over != null ? over.hint : "Vælg til venstre. Mellemrum slår til og fra.";
        c.text(fit(c, text, sw - 48), sx + 4, sy + 3, INK, 1);
        // The grip in the corner, three rows of dots.
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j <= i; j++) {
                c.rect(sx + sw - 4 - j * 3, sy + STATUS_H - 4 - (i - j) * 3, 2, 2, INK, SOLID);
            }
        }
        String v = "v" + version;
        c.text(v, sx + sw - 16 - c.textWidth(v), sy + 3, BLUE, 1);
    }

    // ---- text ----------------------------------------------------------------

    private static List<String> wrap(LiteCanvas c, String text, int width) {
        List<String> lines = new ArrayList<String>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String tried = line.length() == 0 ? word : line + " " + word;
            if (c.textWidth(tried) > width && line.length() > 0) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(tried);
            }
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    /** The text, or as much of it as fits with two dots after. */
    private static String fit(LiteCanvas c, String text, int width) {
        if (c.textWidth(text) <= width) {
            return text;
        }
        String cut = text;
        while (cut.length() > 1 && c.textWidth(cut + "..") > width) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "..";
    }

    // ---- clicking ------------------------------------------------------------

    public Result click(LiteCanvas c, int screenW, int screenH, int mx, int my) {
        int x0 = (screenW - W) / 2, y0 = (screenH - H) / 2;
        for (Spot s : layout(c, x0, y0)) {
            if (!s.holds(mx, my)) {
                continue;
            }
            switch (s.kind) {
                case CLOSE:
                    return Result.CLOSE;
                case ROW:
                    selected = s.index;
                    return Result.CHANGED;
                case ROW_BOX:
                    selected = s.index;
                    LiteFeatures.all().get(s.index).power.flip();
                    return Result.CHANGED;
                case POWER:
                    LiteFeatures.all().get(selected).power.flip();
                    return Result.CHANGED;
                case TAB:
                    tabs[selected] = s.index;
                    return Result.CHANGED;
                case CHECK:
                    ((LiteFeatures.Check) s.control).flip();
                    return Result.CHANGED;
                case LESS:
                    ((LiteFeatures.Step) s.control).move(-1);
                    return Result.CHANGED;
                case MORE:
                    ((LiteFeatures.Step) s.control).move(1);
                    return Result.CHANGED;
                case PUSH:
                    LiteFeatures.Push p = (LiteFeatures.Push) s.control;
                    p.press();
                    return p.closes ? Result.CLOSE : Result.CHANGED;
                default: // a key to the colours is only there to be looked at
                    return Result.NOTHING;
            }
        }
        return Result.NOTHING;
    }

    /**
     * Where something is, by name: the point in the middle of it. For whatever
     * wants to click on the window without knowing how it is laid out, which
     * is the test that opens it in the game.
     *
     * "close", "power", "row:Fast Mine", "box:Fast Mine", "tab:Jern", and for
     * what is on the open page "check:", "less:", "more:" and "push:" with the
     * words written beside it. Null when there is no such thing on show.
     */
    public int[] where(LiteCanvas c, int screenW, int screenH, String what) {
        int x0 = (screenW - W) / 2, y0 = (screenH - H) / 2;
        int colon = what.indexOf(':');
        String kind = colon < 0 ? what : what.substring(0, colon);
        String name = colon < 0 ? "" : what.substring(colon + 1);
        List<LiteFeatures.Feature> all = LiteFeatures.all();
        for (Spot s : layout(c, x0, y0)) {
            boolean hit;
            switch (s.kind) {
                case CLOSE:
                    hit = kind.equals("close");
                    break;
                case POWER:
                    hit = kind.equals("power");
                    break;
                case ROW:
                    hit = kind.equals("row") && all.get(s.index).name.equals(name);
                    break;
                case ROW_BOX:
                    hit = kind.equals("box") && all.get(s.index).name.equals(name);
                    break;
                case TAB:
                    hit = kind.equals("tab") && all.get(selected).tabs.get(s.index).name.equals(name);
                    break;
                case CHECK:
                    hit = kind.equals("check") && s.control.label.equals(name);
                    break;
                case LESS:
                    hit = kind.equals("less") && s.control.label.equals(name);
                    break;
                case MORE:
                    hit = kind.equals("more") && s.control.label.equals(name);
                    break;
                case PUSH:
                    hit = kind.equals("push") && s.control.label.equals(name);
                    break;
                default:
                    hit = false;
            }
            if (hit) {
                // A tick box is at the left end of its row, not in the middle of it.
                return new int[] {s.kind == CHECK ? s.x + 5 : s.x + s.w / 2, s.y + s.h / 2};
            }
        }
        return null;
    }
}
