package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.util.MathHelper;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * The cape on the ESP's figure. It goes away when you hit the player and is
 * back a moment after the last hit, on the game's own drawing of them too while
 * the figure is on: otherwise it would still hang there on anyone in the open.
 */
public class EspCape {

    /** How long after your last hit the cape stays away. */
    static final long AWAY_MS = 3000;
    /** The byte with the parts of the skin a player has chosen to show. */
    private static final int PARTS = 10;

    /** When you last hit somebody, by entity id. */
    private static final Map<Integer, Long> HIT = new HashMap<Integer, Long>();

    private EntityPlayer changed;
    private byte was;

    @SubscribeEvent
    public void onAttack(AttackEntityEvent e) {
        if (e.entityPlayer != Minecraft.getMinecraft().thePlayer || !(e.target instanceof EntityPlayer)) {
            return;
        }
        if (HIT.size() > 64) {
            HIT.clear();
        }
        HIT.put(e.target.getEntityId(), System.currentTimeMillis());
    }

    private static boolean hit(EntityPlayer p) {
        Long at = HIT.get(p.getEntityId());
        return at != null && System.currentTimeMillis() - at < AWAY_MS;
    }

    /** Whether the figure of this player gets a cape right now: the game's own rules, and not just hit. */
    static boolean shown(EntityPlayer p) {
        return p instanceof AbstractClientPlayer && !hit(p) && !p.isInvisible()
                && p.isWearing(EnumPlayerModelParts.CAPE) && ((AbstractClientPlayer) p).hasPlayerInfo()
                && ((AbstractClientPlayer) p).getLocationCape() != null;
    }

    /** Hangs on the body as the game's own cape layer does. Leaves the skin bound. */
    static void draw(ModelBiped m, AbstractClientPlayer p, float pt) {
        if (!(m instanceof ModelPlayer)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        float[] hang = hang(p, pt);
        mc.getTextureManager().bindTexture(p.getLocationCape());
        GlStateManager.pushMatrix();
        GlStateManager.translate(0f, 0f, 0.125f);
        GlStateManager.rotate(hang[0], 1f, 0f, 0f);
        GlStateManager.rotate(hang[1], 0f, 0f, 1f);
        GlStateManager.rotate(-hang[1], 0f, 1f, 0f);
        GlStateManager.rotate(180f, 0f, 1f, 0f);
        ((ModelPlayer) m).renderCape(0.0625f);
        GlStateManager.popMatrix();
        mc.getTextureManager().bindTexture(p.getLocationSkin());
    }

    /** How far the cape is lifted, and how far it leans, in degrees. */
    static float[] hang(EntityPlayer p, float pt) {
        double dx = between(p.prevChasingPosX, p.chasingPosX, pt) - between(p.prevPosX, p.posX, pt);
        double dy = between(p.prevChasingPosY, p.chasingPosY, pt) - between(p.prevPosY, p.posY, pt);
        double dz = between(p.prevChasingPosZ, p.chasingPosZ, pt) - between(p.prevPosZ, p.posZ, pt);
        float yaw = (float) Math.toRadians(between(p.prevRenderYawOffset, p.renderYawOffset, pt));
        double sin = MathHelper.sin(yaw), cos = -MathHelper.cos(yaw);
        float lift = MathHelper.clamp_float((float) dy * 10f, -6f, 32f);
        float back = Math.max(0f, (float) (dx * sin + dz * cos) * 100f);
        float side = (float) (dx * cos - dz * sin) * 100f;
        lift += MathHelper.sin((float) between(p.prevDistanceWalkedModified, p.distanceWalkedModified, pt) * 6f)
                * 32f * (float) between(p.prevCameraYaw, p.cameraYaw, pt);
        if (p.isSneaking()) {
            lift += 25f;
        }
        return new float[] {6f + back / 2f + lift, side / 2f};
    }

    private static double between(double from, double to, float pt) {
        return from + (to - from) * pt;
    }

    // ------------------------------------------------------------- the game's own drawing

    /** For as long as the game draws somebody you just hit, they have their cape switched off. Nothing is sent. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBody(RenderPlayerEvent.Pre e) {
        giveBack();
        EntityPlayer p = e.entityPlayer;
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null || p == Minecraft.getMinecraft().thePlayer || !hit(p) || !Esp.figures(c)
                || Esp.colorOf(c, p) < 0) {
            return;
        }
        was = p.getDataWatcher().getWatchableObjectByte(PARTS);
        changed = p;
        p.getDataWatcher().updateObject(PARTS, (byte) (was & ~EnumPlayerModelParts.CAPE.getPartMask()));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onBodyDone(RenderPlayerEvent.Post e) {
        giveBack();
    }

    private void giveBack() {
        if (changed != null) {
            changed.getDataWatcher().updateObject(PARTS, was);
            changed = null;
        }
    }
}
