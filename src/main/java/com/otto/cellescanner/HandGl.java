package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.lang.reflect.Field;

/** The game's own drawing of what is in the hand, moved and made larger or smaller as a theme says. */
final class HandGl extends ItemRenderer {

    /** Where the hand is, seen from the eye. It grows from there. */
    private static final float X = 0.56f, Y = -0.52f, Z = -0.72f;
    private static boolean failed;

    private final Swing swing = new Swing();

    private HandGl(Minecraft mc) {
        super(mc);
    }

    /** Not before a theme has changed something about it. After that it stays, and does nothing when nothing is changed. */
    static void tick(Minecraft mc) {
        if (failed || !Game.live.ownHand() || mc.entityRenderer == null || mc.entityRenderer.itemRenderer instanceof HandGl) {
            return;
        }
        try {
            HandGl own = new HandGl(mc);
            Field drawn = ReflectionHelper.findField(EntityRenderer.class, "itemRenderer", "field_78516_c");
            drawn.set(mc.entityRenderer, own);
            ReflectionHelper.findField(Minecraft.class, "itemRenderer", "field_175620_Y").set(mc, own);
        } catch (Exception e) {
            failed = true;
            System.err.println("[CelleScanner] The hand stays as it is: " + e);
        }
    }

    @Override
    public void renderItemInFirstPerson(float pt) {
        Game g = Game.live;
        EntityPlayerSP p = Minecraft.getMinecraft().thePlayer;
        if (!g.ownHand() || p == null) {
            super.renderItemInFirstPerson(pt);
            return;
        }
        float size = g.part(Game.N.HAND_SIZE), now = p.swingProgress, before = p.prevSwingProgress;
        GlStateManager.pushMatrix();
        GlStateManager.translate(X + g.get(Game.N.HAND_X) / 100f, Y + g.get(Game.N.HAND_Y) / 100f, Z + g.get(Game.N.HAND_Z) / 100f);
        GlStateManager.scale(size, size, size);
        GlStateManager.translate(-X, -Y, -Z);
        if (g.get(Game.N.SWING) != 100) {
            p.swingProgress = p.prevSwingProgress = swing.at(p.isSwingInProgress, p.swingProgressInt, g.part(Game.N.SWING), System.currentTimeMillis());
        }
        try {
            super.renderItemInFirstPerson(pt);
        } finally {
            p.swingProgress = now;
            p.prevSwingProgress = before;
            GlStateManager.popMatrix();
        }
    }
}
