package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Private messages. The server writes one as "[name -> mig]: text", and an
 * answer as "[mig -> name]: text", with a rank in brackets in front of the
 * name now and then. One that comes in pops up as a bubble, and a click on it
 * opens a small window with what has been said and a line to answer on.
 */
public final class PrivateMessages {

    /** "[[C] name -> mig]: text", "[name -> me] text": from someone. */
    static final Pattern IN = Pattern.compile(
            "^\\[(?:\\[[^\\]]{0,16}\\]\\s*)*([A-Za-z0-9_]{1,16}) -> (?:mig|me)\\]:?\\s*(.*)$");
    /** "[mig -> [C] name]: text": from you. */
    static final Pattern OUT = Pattern.compile(
            "^\\[(?:mig|me) -> (?:\\[[^\\]]{0,16}\\]\\s*)*([A-Za-z0-9_]{1,16})\\]:?\\s*(.*)$");

    static final class Line {
        final boolean mine;
        final String text;
        final long at;

        Line(boolean mine, String text, long at) {
            this.mine = mine;
            this.text = text;
            this.at = at;
        }
    }

    private static final int KEEP_PEOPLE = 20, KEEP_LINES = 40;
    /** Who has written, the latest last, with what was said both ways. */
    private static final Map<String, List<Line>> TALKS = new LinkedHashMap<String, List<Line>>();

    static synchronized List<Line> talk(String name) {
        List<Line> l = TALKS.get(name.toLowerCase());
        return l == null ? new ArrayList<Line>() : new ArrayList<Line>(l);
    }

    private static synchronized void keep(String name, boolean mine, String text) {
        String key = name.toLowerCase();
        List<Line> l = TALKS.remove(key);
        if (l == null) {
            l = new ArrayList<Line>();
        }
        l.add(new Line(mine, text, System.currentTimeMillis()));
        while (l.size() > KEEP_LINES) {
            l.remove(0);
        }
        TALKS.put(key, l);
        while (TALKS.size() > KEEP_PEOPLE) {
            TALKS.remove(TALKS.keySet().iterator().next());
        }
    }

    /** The name as it was written, from the key it is kept under. */
    private static final Map<String, String> NAMES = new LinkedHashMap<String, String>();

    static synchronized String name(String any) {
        String n = NAMES.get(any.toLowerCase());
        return n == null ? any : n;
    }

    /** Read a line of chat. Returns {name, text, "in" or "out"}, or null for anything else. */
    static String[] read(String plain) {
        if (plain == null) {
            return null;
        }
        String s = plain.trim();
        Matcher m = IN.matcher(s);
        if (m.matches()) {
            return new String[]{m.group(1), m.group(2).trim(), "in"};
        }
        m = OUT.matcher(s);
        if (m.matches()) {
            return new String[]{m.group(1), m.group(2).trim(), "out"};
        }
        return null;
    }

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent e) {
        if (e.type == 2 || e.message == null) {
            return; // the line over the hotbar
        }
        String[] pm = read(EnumChatFormatting.getTextWithoutFormattingCodes(e.message.getUnformattedText()));
        if (pm == null) {
            return;
        }
        synchronized (PrivateMessages.class) {
            NAMES.put(pm[0].toLowerCase(), pm[0]);
        }
        if ("out".equals(pm[2])) {
            keep(pm[0], true, pm[1]);
            GuiReply.refresh();
            return;
        }
        keep(pm[0], false, pm[1]);
        GuiReply.refresh();
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null || !c.privateMessages) {
            return;
        }
        net.minecraft.client.gui.GuiScreen open = Minecraft.getMinecraft().currentScreen;
        if (open instanceof GuiReply && ((GuiReply) open).isWith(pm[0])) {
            return; // that talk is already open in front of you
        }
        bubble(pm[0], pm[1]);
        MassiveOsFreakyAddons.playAlert(0.6f, 1.4f);
    }

    /** Shows one as if it had come in. Also what the settings' test button does. */
    static void received(String name, String text) {
        synchronized (PrivateMessages.class) {
            NAMES.put(name.toLowerCase(), name);
        }
        keep(name, false, text);
        bubble(name, text);
    }

    private static void bubble(final String name, String text) {
        Toasts.message(Lang.t("Besked fra") + " " + name, (x, y, w, h) -> {
            int size = Math.min(24, Math.min(w, h));
            Heads.draw(name, x + (w - size) / 2, y + (h - size) / 2, size);
        }, text, () -> open(name));
    }

    static void open(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.displayGuiScreen(new GuiReply(name(name)));
    }

    /** Sends an answer the way the server takes it. */
    static void send(String name, String text) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null && !text.trim().isEmpty()) {
            mc.thePlayer.sendChatMessage("/msg " + name + " " + text.trim());
        }
    }
}
