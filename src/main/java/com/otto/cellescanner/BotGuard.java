package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.entity.player.EntityPlayer;

/**
 * When Gå til celle and Auto Følg should let go of the keys for good.
 *
 * A menu: you opened it, so you want the controls back. A blow from another
 * player: walking on in a straight line while somebody hits you is the worst
 * thing it could do. Both can be turned off, and then a menu only pauses the
 * walk as it did before.
 */
final class BotGuard {

    /** How near the one who hit you has to be. Reach is 3, a little slack for lag. */
    private static final double ATTACKER_RANGE = 6.0;

    private static int lastHurt;
    private static long checkedTick = -1;
    private static boolean hit;
    /**
     * Set once no menu has been open since the walk began. Gå derhen and
     * Følg are started from inside the mod's own menu, and that menu must not
     * end the walk it just started.
     */
    private static boolean armed;

    private BotGuard() {
    }

    /** Call when a walk starts, so an old blow does not end the new walk. */
    static void reset(Minecraft mc) {
        lastHurt = mc.thePlayer == null ? 0 : mc.thePlayer.hurtTime;
        checkedTick = -1;
        hit = false;
        armed = !menuOpen(mc);
    }

    /** A menu is open that is not the chat. */
    static boolean menuOpen(Minecraft mc) {
        return mc.currentScreen != null && !(mc.currentScreen instanceof GuiChat);
    }

    /** Should the walk stop for the menu, rather than wait for it to close? */
    static boolean stopForMenu(Minecraft mc) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        boolean open = menuOpen(mc);
        if (!open) {
            armed = true;
            return false;
        }
        return armed && c != null && c.pathStopOnMenu;
    }

    /** Should the walk stop because another player just hit you? */
    static boolean stopForHit(Minecraft mc) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        return c != null && c.pathStopOnHit && justHitByPlayer(mc);
    }

    /**
     * Another player hit you this tick.
     *
     * The client is not told who dealt a blow, only that one landed: the hurt
     * timer jumps back up. A player close enough to have swung, and swinging,
     * is who did it. A fall or a fire has nobody swinging next to you.
     */
    static boolean justHitByPlayer(Minecraft mc) {
        EntityPlayerSP me = mc.thePlayer;
        if (me == null || mc.theWorld == null) {
            return false;
        }
        long tick = mc.theWorld.getTotalWorldTime();
        if (tick == checkedTick) {
            return hit;
        }
        checkedTick = tick;
        boolean rose = me.hurtTime > lastHurt;
        lastHurt = me.hurtTime;
        hit = rose && attackerNear(mc, me);
        return hit;
    }

    private static boolean attackerNear(Minecraft mc, EntityPlayerSP me) {
        for (EntityPlayer p : mc.theWorld.playerEntities) {
            if (p == me || p.isDead || p.isSpectator()) {
                continue;
            }
            if (p.getDistanceToEntity(me) <= ATTACKER_RANGE && (p.isSwingInProgress || p.swingProgressInt > 0)) {
                return true;
            }
        }
        return false;
    }
}
