package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.network.play.client.C15PacketClientSettings;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who else on the server runs the mod, found without any server of ours.
 *
 * Every client tells the server which parts of its skin to show, and the
 * server passes that on to everybody near. This flips one outer skin layer
 * (the right trouser leg) off and on a few times, a short pattern nobody makes
 * by hand in the options menu, and watches everyone else's for the same
 * pattern. It is the setting that is read, not the picture: a skin with no
 * outer layer sends and is found just the same, it only shows nothing. One
 * with a layer there blinks it twice, low down, where it is least seen.
 *
 * Sending is on unless turned off. Anyone who reads this code can find those
 * who send it, so the player is told once, before the first signal goes out.
 *
 * Cheap: one byte per player near you, which the game has already received,
 * read once a tick.
 */
final class ModSignal {

    /** The part that blinks: a trouser leg, the outer layer least looked at. */
    static final int BIT = EnumPlayerModelParts.RIGHT_PANTS_LEG.getPartMask();
    /** Ticks between flips. The server sends a player's parts every other tick or so; this leaves room for lag. */
    static final int SPACING = 8;
    /** Flips in one signal. An even number, so it ends as it began. */
    static final int FLIPS = 4;
    /** Flips seen inside this long count as the signal; one of them may be lost on the way. */
    static final long WINDOW_MS = 3000;
    static final int NEEDED = 3;

    /** After joining, wait for the server to have sent everybody near. */
    private static final int JOIN_DELAY = 60;
    /** Not more often than this, however many come into sight. */
    private static final long RESEND_MS = 30000;

    private static final Map<UUID, Watch> WATCHED = new HashMap<UUID, Watch>();
    private static final Set<String> USERS = new LinkedHashSet<String>();
    private static final Set<UUID> USER_IDS = new HashSet<UUID>();

    private int sendAt = -1;       // tick of the next flip, -1 when not sending
    private int flipsLeft;
    private int ticks;
    private long lastSent;
    private int joinCountdown = -1;
    private Object world;

    /** What is known of one other player's parts. */
    static final class Watch {
        int last = -1;
        final List<Long> flips = new ArrayList<Long>();

        /**
         * One reading of their parts. True the moment the pattern is complete:
         * enough flips of the cape part, close together, and nothing else
         * changed in between, which a player in the skin menu would do.
         */
        boolean read(int parts, long now) {
            if (last < 0) {
                last = parts;
                return false;
            }
            int changed = parts ^ last;
            last = parts;
            if (changed == 0) {
                return false;
            }
            if (changed != BIT) {
                flips.clear(); // somebody in their skin settings
                return false;
            }
            flips.add(now);
            while (!flips.isEmpty() && now - flips.get(0) > WINDOW_MS) {
                flips.remove(0);
            }
            if (flips.size() >= NEEDED) {
                flips.clear();
                return true;
            }
            return false;
        }
    }

    /** Everyone the signal showed, in the order they were found. */
    static List<String> users() {
        synchronized (USERS) {
            return new ArrayList<String>(USERS);
        }
    }

    static String note(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != null && mc.theWorld.getPlayerEntityByName(name) != null) {
            return "her nu";
        }
        return "set i dag";
    }

    static boolean isUser(EntityPlayer p) {
        synchronized (USERS) {
            return USER_IDS.contains(p.getUniqueID());
        }
    }

    static boolean hasAny() {
        synchronized (USERS) {
            return !USER_IDS.isEmpty();
        }
    }

    static void forget(String name) {
        synchronized (USERS) {
            USERS.remove(name);
            Minecraft mc = Minecraft.getMinecraft();
            EntityPlayer p = mc.theWorld == null ? null : mc.theWorld.getPlayerEntityByName(name);
            if (p != null) {
                USER_IDS.remove(p.getUniqueID());
            }
        }
    }

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig c = cfg();
        if (mc.thePlayer == null || mc.theWorld == null || c == null) {
            world = null;
            return;
        }
        ticks++;
        long now = System.currentTimeMillis();

        if (mc.theWorld != world) {
            // A new world or server: everybody here is new, and nobody has seen us yet.
            world = mc.theWorld;
            WATCHED.clear();
            joinCountdown = JOIN_DELAY;
            sendAt = -1;
        }
        if (joinCountdown > 0 && --joinCountdown == 0) {
            startSignal(now);
        }

        boolean someoneNew = false;
        for (EntityPlayer p : mc.theWorld.playerEntities) {
            if (p == mc.thePlayer || !PlayerEsp.realPlayer(p)) {
                continue;
            }
            Watch w = WATCHED.get(p.getUniqueID());
            if (w == null) {
                w = new Watch();
                WATCHED.put(p.getUniqueID(), w);
                someoneNew = true;
            }
            if (c.modSignalFind && w.read(p.getDataWatcher().getWatchableObjectByte(10) & 0x7F, now)) {
                found(p);
            }
        }
        if (WATCHED.size() > 512) {
            WATCHED.clear(); // a lobby full of strangers: start over rather than grow
        }
        // Somebody came into sight: they did not see the last one.
        if (someoneNew && joinCountdown <= 0) {
            startSignal(now);
        }

        if (sendAt >= 0 && ticks >= sendAt) {
            flip(mc);
        }
    }

    private void startSignal(long now) {
        CelleConfig c = cfg();
        if (c == null || !c.modSignalSend || sendAt >= 0 || now - lastSent < RESEND_MS) {
            return;
        }
        if (!c.modSignalTold) {
            c.modSignalTold = true;
            c.save();
            Toasts.show("Mod-brugere", "Andre med modden kan nu se, at du også har den.",
                    "Slå det fra under Spillere, Mod-brugere.");
        }
        lastSent = now;
        flipsLeft = FLIPS;
        sendAt = ticks;
    }

    private void flip(Minecraft mc) {
        flipsLeft--;
        int parts = ownParts(mc.gameSettings);
        // Odd flips send the layer the other way, the last one puts it back.
        if (flipsLeft % 2 == 1) {
            parts ^= BIT;
        }
        send(mc, parts);
        sendAt = flipsLeft > 0 ? ticks + SPACING : -1;
    }

    /** What the player has chosen in the skin menu, which this never changes. */
    private static int ownParts(GameSettings gs) {
        int parts = 0;
        for (EnumPlayerModelParts p : gs.getModelParts()) {
            parts |= p.getPartMask();
        }
        return parts;
    }

    private static void send(Minecraft mc, int parts) {
        GameSettings gs = mc.gameSettings;
        mc.thePlayer.sendQueue.addToSendQueue(new C15PacketClientSettings(gs.language, gs.renderDistanceChunks,
                gs.chatVisibility, gs.chatColours, parts));
    }

    private static void found(EntityPlayer p) {
        String name = p.getName();
        boolean fresh;
        synchronized (USERS) {
            USER_IDS.add(p.getUniqueID());
            fresh = USERS.add(name);
        }
        if (fresh) {
            Toasts.show("Mod-brugere", Lang.t("{0} bruger også modden.").replace("{0}", name));
        }
    }

    // ------------------------------------------------------------ the mark over their head

    @SubscribeEvent
    public void onRender(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig c = cfg();
        if (c == null || !c.modSignalFind || !c.modSignalTag || mc.theWorld == null || mc.gameSettings.hideGUI) {
            return;
        }
        if (!hasAny()) {
            return;
        }
        Entity view = MassiveOsFreakyAddons.renderViewer();
        float pt = e.partialTicks;
        double cx = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double cy = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double cz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;
        for (EntityPlayer p : mc.theWorld.playerEntities) {
            if (p == mc.thePlayer || p.isInvisible() || !isUser(p) || p.getDistanceToEntity(view) > 48) {
                continue;
            }
            // Over the name, and over the hearts when they are there, so nothing covers anything.
            boolean hearts = c.heartsEnabled && p.getDistanceToEntity(view) <= c.heartsRange;
            tag(mc, p.lastTickPosX + (p.posX - p.lastTickPosX) * pt - cx,
                    PlayerEsp.nameTop(p, pt) - cy + over(hearts),
                    p.lastTickPosZ + (p.posZ - p.lastTickPosZ) * pt - cz);
        }
    }

    /** Whether this player has the mark over their name. */
    static boolean marked(EntityPlayer p, Entity view) {
        CelleConfig c = cfg();
        return c != null && c.modSignalFind && c.modSignalTag && hasAny() && !p.isInvisible() && isUser(p)
                && p.getDistanceToEntity(view) <= 48;
    }

    /** A small mark in the accent colour just above the name tag, drawn like one. */
    private static void tag(Minecraft mc, double x, double y, double z) {
        FontRenderer fr = mc.fontRendererObj;
        String s = "Freaky";
        float scale = 0.016666668f * 0.8f;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x, y, z);
            GL11.glNormal3f(0f, 1f, 0f);
            GlStateManager.rotate(-mc.getRenderManager().playerViewY, 0f, 1f, 0f);
            GlStateManager.rotate(mc.getRenderManager().playerViewX, 1f, 0f, 0f);
            GlStateManager.scale(-scale, -scale, scale);
            GlStateManager.disableLighting();
            GlStateManager.depthMask(false);
            GlStateManager.disableDepth();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            int w = fr.getStringWidth(s) / 2;
            GlStateManager.disableTexture2D();
            GL11.glBegin(GL11.GL_QUADS);
            int plate = ThemeKey.SIGNAL_LABEL.get();
            GL11.glColor4ub((byte) (plate >> 16), (byte) (plate >> 8), (byte) plate, (byte) (plate >>> 24));
            GL11.glVertex3d(-w - 2, -1, 0);
            GL11.glVertex3d(-w - 2, 8, 0);
            GL11.glVertex3d(w + 2, 8, 0);
            GL11.glVertex3d(w + 2, -1, 0);
            GL11.glEnd();
            GlStateManager.enableTexture2D();
            fr.drawString(s, -w, 0, 0xFF000000 | Style.getAccentColor());
        } finally {
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.color(1f, 1f, 1f, 1f);
            GlStateManager.popMatrix();
        }
    }

    /** How far over the name the mark stands: over the hearts, however large the theme has them. */
    static double over(boolean hearts) {
        return hearts ? 0.12 + 0.3 * Marks.size(Mark.HEARTS) : 0.12;
    }
}
