package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** What falls while playing, under everything else on the screen. Only when a theme says so. */
public final class FallingGl {

    private final HubGl canvas = new HubGl();

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Pre e) {
        Feel f = Feel.live;
        Minecraft mc = Minecraft.getMinecraft();
        if (e.type != RenderGameOverlayEvent.ElementType.ALL || !f.ownFalls() || f.get(Feel.N.ALWAYS) == 0 || mc.currentScreen != null
                || !MassiveOsFreakyAddons.config.hubMotion) {
            return;
        }
        mc.entityRenderer.setupOverlayRendering(); // the game does so itself, but not until right after this
        canvas.begin(mc.fontRendererObj, e.resolution.getScaleFactor());
        Falling.draw(canvas, f, 0, 0, e.resolution.getScaledWidth(), e.resolution.getScaledHeight(), Minecraft.getSystemTime(), 1f);
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
    }
}
