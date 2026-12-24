package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The bubbles in the corner: which are up, what is in them and how they are
 * drawn. Nothing from the game in here, so they can be tested and drawn into
 * pictures (HubPreview). Toasts shows them in the game.
 */
final class Bubbles {

    private static final int MAX = 5, MAX_LINES = 7, MAX_TEXTS = 6;
    private static final long IN_MS = 220, OUT_MS = 220;
    /** What comes this soon after under the same title belongs to the same bubble. */
    private static final long TOGETHER_MS = 1200;
    private static final String NAME = "Freaky Addons";

    private static final Pattern CODES = Pattern.compile("(?i)§[0-9a-fk-or]");
    private static final Pattern START = Pattern.compile("^(?:§.|\\[[^\\]]*\\]|\\s)*");
    private static final List<String> OWN = Arrays.asList("Massiveo's addons", "Freaky Lite");
    private static final Pattern BRACKET = Pattern.compile("^\\[([^\\]]{1,30})\\]\\s*(.*)$", Pattern.DOTALL);
    private static final Pattern SUBJECT = Pattern.compile("^([^:/\"]{2,26}): +(.+)$", Pattern.DOTALL);
    /** Ends in what something was changed to. */
    private static final Pattern STATE = Pattern.compile(
            "(?i)^(.*?)(?:til|fra|on|off|aktiveret|deaktiveret|enabled|disabled|[0-9][0-9.,]*[a-z%]?)\\.?$", Pattern.DOTALL);

    /** Something drawn at the left in a bubble. */
    interface Figure {
        void draw(int x, int y, int w, int h);
    }

    /** A message taken apart. */
    static final class Message {
        String title, text;
        boolean warn;
    }

    private static final class Bubble {
        String title;
        final List<String> texts = new ArrayList<String>();
        long from, until, added;
        boolean warn;
        Figure figure;
        float y = -1;
        int x;
        List<String> lines;
        int w, h;
        /** What it says when clicked open, or null when there is no more. */
        List<String> more;
        boolean open;
        /** Run when it is clicked, in place of opening: answering a message. */
        Runnable action;
        /** What the last line says it does, when clickable. Null: answer. */
        String actionHint;
    }

    /** Lines in a bubble that has been clicked open. */
    private static final int OPEN_LINES = 24;
    /** How long an opened bubble stays, so there is time to read it. */
    private static final long OPEN_MS = 30000;

    /** Set while the mouse is free (a menu is open): a bubble with more says it can be clicked. */
    private boolean clickable;
    /** The hint's words, in the language the game is in. */
    String hintMore = "Klik for mere", hintLess = "Klik for mindre";
    String hintAnswer = "Klik for at svare", hintChat = "Tryk T og klik for at svare";

    private final List<Bubble> up = new ArrayList<Bubble>();
    private long lastFrame;
    private Letters letters;
    /** How many there have been. */
    volatile int born;

    /** What used to be a line in the chat: "§c[Auto Mine] Staff nearby" is a warning from Auto Mine. */
    static Message read(String line) {
        Message m = new Message();
        Matcher start = START.matcher(line.toLowerCase());
        m.warn = start.find() && (start.group().contains("§c") || start.group().contains("§4"));
        String s = CODES.matcher(line).replaceAll("").trim();
        Matcher b = BRACKET.matcher(s);
        if (b.matches()) {
            m.title = OWN.contains(b.group(1)) ? null : b.group(1);
            s = b.group(2);
        }
        if (m.title == null) {
            Matcher subject = SUBJECT.matcher(s);
            if (subject.matches()) {
                m.title = subject.group(1);
                s = subject.group(2);
            }
        }
        m.title = capital(m.title == null ? NAME : m.title);
        m.text = capital(s.trim());
        return m;
    }

    private static String capital(String s) {
        return s.isEmpty() || s.startsWith("/") ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    synchronized void say(String line, long now) {
        Message m = read(line);
        if (m.text.isEmpty()) {
            return;
        }
        for (Bubble b : up) {
            if (now >= b.until || !b.title.equals(m.title)) {
                continue;
            }
            int last = b.texts.size() - 1;
            if (b.texts.get(last).equals(m.text) || sameThing(b.texts.get(last), m.text)) {
                b.texts.set(last, m.text);
            } else if (now - b.added < TOGETHER_MS && b.texts.size() < MAX_TEXTS) {
                b.texts.add(m.text);
            } else {
                continue;
            }
            b.warn |= m.warn;
            keep(b, now);
            return;
        }
        Bubble b = add(m.title, now);
        b.texts.add(m.text);
        b.warn = m.warn;
        keep(b, now);
    }

    /** One bubble for this title: what it said before is gone. */
    synchronized void show(String title, List<String> texts, boolean warn, long now) {
        show(title, texts, warn, null, now);
    }

    synchronized void show(String title, List<String> texts, boolean warn, Figure figure, long now) {
        show(title, texts, warn, figure, null, now);
    }

    /** As above, and with more to show when it is clicked. */
    synchronized void show(String title, List<String> texts, boolean warn, Figure figure, List<String> more, long now) {
        Bubble b = null;
        for (Bubble other : up) {
            if (other.title.equals(title) && now < other.until) {
                b = other;
            }
        }
        if (b == null) {
            b = add(title, now);
        }
        b.texts.clear();
        b.texts.addAll(texts);
        b.figure = figure;
        b.warn = warn;
        b.more = more == null || more.isEmpty() ? null : new ArrayList<String>(more);
        b.open = false;
        b.action = null;
        b.lines = null;
        keep(b, now);
    }

    /** A bubble that does something when clicked, and stays up a while so there is time to. */
    synchronized void act(String title, List<String> texts, Runnable action, long stay, long now) {
        act(title, texts, null, action, null, stay, now);
    }

    synchronized void act(String title, List<String> texts, Figure figure, Runnable action, String hint, long stay, long now) {
        show(title, texts, false, figure, null, now);
        for (Bubble b : up) {
            if (b.title.equals(title) && now < b.until) {
                b.action = action;
                b.actionHint = hint;
                b.lines = null;
                b.until = Math.max(b.until, now + stay);
            }
        }
    }

    /**
     * A click at (mx, my), in the same units the bubbles are drawn in. A
     * bubble with more in it opens, and closes again on the next click.
     *
     * @return true when it hit a bubble, so the click goes no further
     */
    synchronized boolean click(int mx, int my, long now) {
        for (Bubble b : up) {
            if (now >= b.until || b.y < 0 || mx < b.x || mx >= b.x + b.w || my < b.y || my >= b.y + b.h) {
                continue;
            }
            if (b.action != null) {
                Runnable run = b.action;
                b.until = now; // answered: it goes
                run.run();
                return true;
            }
            if (b.more == null) {
                return false;
            }
            b.open = !b.open;
            b.lines = null;
            b.until = Math.max(b.until, now + (b.open ? OPEN_MS : 4000));
            return true;
        }
        return false;
    }

    synchronized void clickable(boolean on) {
        if (on != clickable) {
            clickable = on;
            for (Bubble b : up) {
                if (b.more != null || b.action != null) {
                    b.lines = null; // the hint comes and goes
                }
            }
        }
    }

    void show(String title, String text, boolean warn, long now) {
        show(title, Collections.singletonList(text), warn, now);
    }

    /** "ESP: Til" after "ESP: Fra" is news about the same thing, not one more message. */
    static boolean sameThing(String a, String b) {
        Matcher x = STATE.matcher(a), y = STATE.matcher(b);
        return x.matches() && y.matches() && x.group(1).equals(y.group(1));
    }

    private Bubble add(String title, long now) {
        Bubble b = new Bubble();
        b.title = title;
        b.from = now;
        up.add(b);
        born++;
        if (up.size() > MAX) {
            up.remove(0);
        }
        return b;
    }

    private static void keep(Bubble b, long now) {
        int letters = 0;
        for (String s : b.texts) {
            letters += s.length();
        }
        long stay = Math.min(12000, 2200 + 45L * letters);
        if (b.figure != null) {
            stay += 2500;
        }
        b.until = now + (b.warn ? Math.max(5000, stay * 3 / 2) : stay);
        b.added = now;
        b.lines = null;
    }

    /** What is up right now, for the tests. */
    synchronized List<String> texts(long now) {
        List<String> out = new ArrayList<String>();
        for (Bubble b : up) {
            if (now < b.until) {
                StringBuilder sb = new StringBuilder(b.title);
                for (String s : b.texts) {
                    sb.append(" | ").append(s);
                }
                out.add(sb.toString());
            }
        }
        return out;
    }

    /** @param bottom where the lowest one ends */
    synchronized void draw(HubCanvas c, int screenW, int screenH, int bottom, long now) {
        long away = now - lastFrame;
        if (lastFrame > 0 && away > 500) {
            // Nothing was drawn for a while: another server, or thrown off this one.
            // The reason should still be there to read afterwards.
            for (Bubble b : up) {
                long unseen = Math.min(away, now - b.from);
                b.from += unseen;
                b.until += unseen;
            }
        }
        if (letters != Letters.of(Feel.live)) { // others take up another room
            letters = Letters.of(Feel.live);
            for (Bubble b : up) {
                b.lines = null;
            }
        }
        Feel feel = Feel.live;
        float quick = feel.style == Feel.Style.NONE ? 1000f : feel.part(Feel.N.SPEED), dt = Math.min(0.1f, away / 1000f) * quick;
        lastFrame = now;
        Iterator<Bubble> it = up.iterator();
        while (it.hasNext()) {
            if (now - it.next().until > OUT_MS / quick) { // the clock itself is far too large a number for a float
                it.remove();
            }
        }
        int total = 0, gap = Size.BUBBLE_GAP.get();
        for (int i = up.size() - 1; i >= 0; i--) {
            Bubble b = up.get(i);
            layout(c, b);
            total += b.h + gap;
            if (total > screenH * 3 / 4 && i < up.size() - 1) {
                up.subList(0, i + 1).clear(); // the oldest make room
                break;
            }
        }
        Place at = Part.BUBBLES.place();
        boolean down = at.edge != Place.Edge.BOTTOM; // from the top they go downward
        float y = down ? at.y : bottom + Part.BUBBLES.standard().y - at.y;
        for (Bubble b : up) {
            float top = Math.max(0, Math.min(screenH - b.h, down ? y : y - b.h));
            b.y = b.y < 0 ? top : b.y + (top - b.y) * (1f - (float) Math.exp(-14f * dt));
            y += down ? b.h + gap : -b.h - gap;
            draw(c, b, screenW, now, quick);
        }
    }

    synchronized void drop(String title) {
        up.removeIf(b -> b.title.equals(title));
    }

    synchronized boolean isEmpty() {
        return up.isEmpty();
    }

    private void layout(HubCanvas c, Bubble b) {
        if (b.lines != null) {
            return;
        }
        int room = Size.BUBBLE_TEXT.get();
        List<String> lines = new ArrayList<String>();
        for (String s : b.open && b.more != null ? b.more : b.texts) {
            lines.addAll(wrap(c, s, room));
        }
        int most = b.open ? OPEN_LINES : MAX_LINES;
        if (b.more != null && clickable || b.action != null && (b.actionHint == null || clickable)) {
            most--;
        }
        if (lines.size() > most) {
            lines = new ArrayList<String>(lines.subList(0, most));
            String last = lines.get(most - 1);
            while (!last.isEmpty() && c.textWidth(last + "...") > room) {
                last = last.substring(0, last.length() - 1);
            }
            lines.set(most - 1, last.trim() + "...");
        }
        if (b.more != null && clickable) {
            lines.add(b.open ? hintLess : hintMore);
        } else if (b.action != null && b.actionHint != null) {
            if (clickable) {
                lines.add(b.actionHint);
            }
        } else if (b.action != null) {
            lines.add(clickable ? hintAnswer : hintChat);
        }
        b.lines = lines;
        Sheet s = sheet(c, b, 1f);
        b.w = s.needW(Size.BUBBLE_MIN.get());
        b.h = s.needH(0);
        if (b.figure != null && Part.BUBBLE_FIGURE.place().shown) {
            b.w += Part.BUBBLE_FIGURE.place().w;
        }
    }

    private static Sheet sheet(HubCanvas c, Bubble b, float k) {
        int widest = 0, line = Size.BUBBLE_LINE.get(), aside = 0;
        for (String s : b.lines) {
            widest = Math.max(widest, c.textWidth(s));
        }
        Sheet s = new Sheet(c, Surface.BUBBLE).fade(k).name("titel", b.title)
                .card(Part.BUBBLE_CARD, 0xF0000000 | ThemeKey.WINDOW.get())
                .box(Part.BUBBLE_STRIPE, b.warn ? ThemeKey.WARN.get() : Style.getAccentColor());
        if (b.figure != null) {
            Place at = Part.BUBBLE_FIGURE.place();
            aside = at.shown && at.side == Place.Side.LEFT ? at.w : 0; // the writing makes room for it
            s.add(Part.BUBBLE_FIGURE, 0, 0, at0 -> {
                if (k > 0.6f) { // a figure cannot be faded, so it comes last and goes first
                    b.figure.draw(at0.x, at0.y, at0.w, at0.h);
                }
            });
        }
        return s.icon(Part.BUBBLE_ICON, Icons.of(b.title), b.warn ? Icon.State.NORMAL : Icon.State.ON, aside)
                .text(Part.BUBBLE_TITLE, b.title, ThemeKey.TEXT.get(), aside, Icons.room(Part.BUBBLE_ICON))
                .add(Part.BUBBLE_TEXT, widest, line * b.lines.size() - 2, aside, in -> {
                    int ty = in.y;
                    for (String one : b.lines) {
                        c.text(one, in.x, ty, Style.fade(ThemeKey.TEXT_DIM.get(), k));
                        ty += line;
                    }
                });
    }

    /** One for the Studio, with its corner here. Says how large it came out. */
    static Box sample(HubCanvas c, int x, int y, String title, List<String> texts, Figure figure) {
        Bubble b = new Bubble();
        b.title = title;
        b.texts.addAll(texts);
        b.figure = figure;
        new Bubbles().layout(c, b);
        Box at = new Box(x, y, b.w, b.h);
        sheet(c, b, 1f).draw(at);
        return at;
    }

    private static List<String> wrap(HubCanvas c, String s, int w) {
        List<String> out = new ArrayList<String>();
        String line = "";
        for (String word : s.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (c.textWidth(longer) <= w) {
                line = longer;
                continue;
            }
            if (!line.isEmpty()) {
                out.add(line);
            }
            while (c.textWidth(word) > w) { // a word wider than the bubble
                int n = word.length() - 1;
                while (n > 1 && c.textWidth(word.substring(0, n)) > w) {
                    n--;
                }
                out.add(word.substring(0, n));
                word = word.substring(n);
            }
            line = word;
        }
        if (!line.isEmpty()) {
            out.add(line);
        }
        return out;
    }

    private static void draw(HubCanvas c, Bubble b, int screenW, long now, float quick) {
        float in = now > b.until ? 1f - (now - b.until) * quick / OUT_MS : (now - b.from) * quick / IN_MS;
        float k = EaseUtils.easeOutCubic(Math.max(0f, Math.min(1f, in)));
        if (k < 0.05f) {
            return; // the font draws text this faint as if it were solid
        }
        Place at = Part.BUBBLES.place();
        // In from the side they are at.
        float part = Feel.live.style == Feel.Style.SPRINGY && now <= b.until ? EaseUtils.easeOutBackSubtle(Math.max(0f, Math.min(1f, in))) : k;
        float in24 = at.side == Place.Side.RIGHT ? (1f - part) * 24 : at.side == Place.Side.LEFT ? (part - 1f) * 24 : 0f;
        int x = Math.round(at.on(new Box(0, 0, screenW, 1), b.w, 1, 1).x + in24), y = Math.round(b.y);
        b.x = x;
        sheet(c, b, k).draw(new Box(x, y, b.w, b.h));
    }
}
