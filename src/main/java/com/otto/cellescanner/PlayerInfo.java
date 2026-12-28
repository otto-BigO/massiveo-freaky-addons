package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.EntityInteractEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Player Info addon: shift + right-click a player (or search by name) opens a
 * menu (GuiPlayerInfo), or with "Kun boble" only the bubble. On open it runs "/ce find &lt;name&gt;" to list/count
 * the player's celler; clicking a celle in the side panel runs "/ce info
 * &lt;id&gt;" to show that celle's details. Both replies are read from chat and
 * hidden; the first is shown as one bubble.
 */
public class PlayerInfo {

    private static final Pattern HEADER = Pattern.compile("\\{\\s*([A-Za-z]{1,5}[0-9]{1,5})\\s*\\}");
    private static final long WINDOW_MS = 4000L;
    /** The lines of an answer come together: this long without one and it is over. */
    private static final long QUIET_MS = 350L;
    private static final String NOT_HERE = "Hey! Sorry, but you can't";

    /** Parsed "/ce info" block for a single celle. */
    public static final class Celle {
        public String id;
        public String gang;    // Lokation
        public String owner;   // Ejer
        public String block;   // Blok
        public String tid;     // raw Tid text
        public final List<String> members = new ArrayList<>();
    }

    // "/ce find <player>": the player's celler (count + list).
    private static final Set<String> celleIds = new LinkedHashSet<String>();
    private static volatile boolean findActive = false;
    private static volatile long findDeadline = 0L;
    private static FindReply reply = new FindReply();
    private static String findName = "";
    private static boolean findMine = false;
    private static Bubbles.Figure figure;
    private static long lastLine = 0L;
    private static long clickedAt = 0L;

    // "/ce info <celleId>": the celle clicked in the side panel.
    private static volatile Celle selected = null;
    private static volatile String selectedId = null;
    private static volatile boolean infoActive = false;
    private static volatile long infoDeadline = 0L;

    /** Runs "/ce find <name>" for the player's celler list + count. */
    static void lookup(String username, Bubbles.Figure who) {
        figure = who;
        find(username, false);
    }

    /** The same for yourself, and what comes back is kept as your celler. */
    static void lookupMine(String username) {
        find(username, true);
    }

    private static void find(String username, boolean mine) {
        if (username == null || username.isEmpty()) {
            return;
        }
        celleIds.clear();
        selected = null;
        selectedId = null;
        infoActive = false;
        reply = new FindReply();
        findName = username;
        findMine = mine;
        findActive = true;
        findDeadline = System.currentTimeMillis() + WINDOW_MS;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) {
            mc.thePlayer.sendChatMessage("/ce find " + username);
        }
    }

    static void forget() {
        celleIds.clear();
        selected = null;
        selectedId = null;
    }

    /** Runs "/ce info <celleId>" for one celle's details (from clicking it in the panel). */
    public static void selectCelle(String celleId) {
        if (celleId == null || celleId.isEmpty()) {
            return;
        }
        selected = null;
        selectedId = celleId;
        infoActive = true;
        infoDeadline = System.currentTimeMillis() + WINDOW_MS;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) {
            mc.thePlayer.sendChatMessage("/ce info " + celleId);
        }
    }

    public static int getCelleCount() {
        return celleIds.size();
    }

    public static List<String> getCellerList() {
        return new ArrayList<String>(celleIds);
    }

    /** The block of each celle that has been looked up, for as long as the game runs. */
    private static final java.util.Map<String, String> BLOCKS = new java.util.concurrent.ConcurrentHashMap<String, String>();

    /** What there is to say about where a celle is: its block, else its corridor. */
    static String whereIs(String id) {
        String block = BLOCKS.get(id.toUpperCase(Locale.ROOT));
        if (block != null && !block.isEmpty()) {
            return Lang.t("Blok") + " " + block;
        }
        for (FindReply.Found f : reply.found) {
            if (f.id.equalsIgnoreCase(id)) {
                return f.gang;
            }
        }
        return "";
    }

    public static Celle getSelectedCelle() {
        return selected;
    }

    public static boolean isFindLoading() {
        return findActive && System.currentTimeMillis() <= findDeadline && celleIds.isEmpty();
    }

    public static boolean isSelectedLoading() {
        return infoActive && System.currentTimeMillis() <= infoDeadline && selected == null;
    }

    @SubscribeEvent
    public void onEntityInteract(EntityInteractEvent event) {
        if (!MassiveOsFreakyAddons.config.playerInfoEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (event.entityPlayer != mc.thePlayer || !event.entityPlayer.isSneaking()) {
            return;
        }
        if (!(event.target instanceof EntityPlayer) || event.target == mc.thePlayer) {
            return;
        }
        event.setCanceled(true);
        long now = System.currentTimeMillis();
        boolean held = now - clickedAt < HELD_MS; // the game clicks again and again while the button is down
        clickedAt = now;
        if (!held) {
            open(new GuiPlayerInfo((EntityPlayer) event.target));
        }
    }

    /** The same for the figure of somebody who logged out. */
    static void openGone(PlayerLogger.LogoutMarker who) {
        long now = System.currentTimeMillis();
        boolean held = now - clickedAt < HELD_MS;
        clickedAt = now;
        if (!held) {
            open(GuiPlayerInfo.of(who));
        }
    }

    private static final long HELD_MS = 400L;

    static boolean bubbleOnly(CelleConfig cfg) {
        return cfg.playerInfoBubble && cfg.toastsEnabled; // without bubbles there is only the window
    }

    /** The window, or only the bubble, as it is set. */
    /** The window behind the bubble, so a click on the bubble can open it. */
    private static GuiPlayerInfo last;

    static void open(GuiPlayerInfo who) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!bubbleOnly(MassiveOsFreakyAddons.config)) {
            mc.displayGuiScreen(who);
            return;
        }
        if (mc.currentScreen != null) {
            mc.displayGuiScreen(null);
        }
        who.lookup();
        last = who;
        Toasts.show("Spiller Info", figure, findName, "Henter celler...");
    }

    /** The whole answer, in one bubble. */
    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        long now = System.currentTimeMillis();
        if (event.phase != TickEvent.Phase.END || !findActive
                || !(reply.started && now - lastLine > QUIET_MS) && now <= findDeadline) {
            return;
        }
        findActive = false;
        for (FindReply.Found f : reply.found) {
            if (!f.gang.isEmpty()) {
                CellePositions.recordInfo(f.id, f.gang);
            }
        }
        if (findMine) {
            MineCeller.add(reply.found);
        }
        if (findMine) {
            Toasts.show("Mine celler", reply.lines(findName));
        } else if (!(Minecraft.getMinecraft().currentScreen instanceof GuiPlayerInfo)) { // the window shows it itself
            final GuiPlayerInfo who = last;
            if (who == null) {
                Toasts.show("Spiller Info", figure, reply.lines(findName), reply.allLines(findName));
            } else {
                Toasts.act("Spiller Info", figure, reply.lines(findName), "Klik for at udvide",
                        () -> Minecraft.getMinecraft().displayGuiScreen(who.reopened()));
            }
        }
    }

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent event) {
        if (event.message == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean info = infoActive && now <= infoDeadline;
        boolean find = findActive && now <= findDeadline;
        boolean clicked = now - clickedAt < 1500L;
        if (!info && !find && !clicked) {
            return;
        }
        String text = EnumChatFormatting.getTextWithoutFormattingCodes(event.message.getUnformattedText());
        if (text == null || text.isEmpty()) {
            return;
        }

        // The click on the player also reaches the server, which minds in some areas.
        if (clicked && text.startsWith(NOT_HERE)) {
            event.setCanceled(true);
            return;
        }

        if (find && reply.line(text)) {
            lastLine = now;
            celleIds.clear();
            for (FindReply.Found f : reply.found) {
                celleIds.add(f.id);
            }
            event.setCanceled(true);
            return;
        }

        // The selected celle's /ce info block.
        if (info) {
            Matcher h = HEADER.matcher(text);
            if (h.find()) {
                selected = new Celle();
                selected.id = h.group(1);
                event.setCanceled(true);
                return;
            }
            if (selected != null) {
                String tr = text.trim();
                String lo = tr.toLowerCase(Locale.ROOT);
                if (lo.startsWith("lokation:")) {
                    selected.gang = value(tr);
                    CellePositions.recordInfo(selected.id, selected.gang);
                    CelleActions.checkPendingWalk(selected.id);
                    event.setCanceled(true);
                    return;
                }
                if (lo.startsWith("ejer:")) {
                    selected.owner = value(tr);
                    event.setCanceled(true);
                    return;
                }
                if (lo.startsWith("blok:")) {
                    selected.block = value(tr).toUpperCase(Locale.ROOT);
                    BLOCKS.put(selected.id.toUpperCase(Locale.ROOT), selected.block);
                    event.setCanceled(true);
                    return;
                }
                if (lo.startsWith("tid:")) {
                    selected.tid = value(tr);
                    event.setCanceled(true);
                    return;
                }
                if (lo.startsWith("medlemmer:")) {
                    String v = value(tr);
                    selected.members.clear();
                    if (!v.isEmpty()) {
                        for (String m : v.split("\\s+")) {
                            if (!m.isEmpty()) {
                                selected.members.add(m);
                            }
                        }
                    }
                    event.setCanceled(true);
                    return;
                }
            }
        }
    }

    private static String value(String line) {
        int c = line.indexOf(':');
        return c >= 0 ? line.substring(c + 1).trim() : line.trim();
    }
}
