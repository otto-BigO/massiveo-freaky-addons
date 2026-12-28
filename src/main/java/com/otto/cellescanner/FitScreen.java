package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;

/**
 * A screen of the older kind, drawn as large as the mod's window. It is told it
 * has a smaller or larger screen than it does, so its own layout and clicks are
 * unchanged, and what it draws is scaled to fit.
 */
abstract class FitScreen extends GuiScreen {

    /** Room the tallest and widest of them needs. */
    private static final int LEAST_W = 340, LEAST_H = 240;

    private float k = 1f;

    @Override
    public void setWorldAndResolution(Minecraft mc, int width, int height) {
        int factor = new ScaledResolution(mc).getScaleFactor();
        int size = MassiveOsFreakyAddons.config.hubSize;
        float most = Math.min(mc.displayWidth / (float) LEAST_W, mc.displayHeight / (float) LEAST_H);
        int pixels = size == 0 ? factor : Math.max(factor, (int) (size == 1 ? most * 0.6f : most * 0.75f));
        k = Math.min(pixels / (float) factor, Math.min(width / (float) LEAST_W, height / (float) LEAST_H));
        super.setWorldAndResolution(mc, Math.round(width / k), Math.round(height / k));
    }

    @Override
    public final void drawScreen(int mouseX, int mouseY, float partialTicks) {
        GlStateManager.pushMatrix();
        GlStateManager.scale(k, k, 1f);
        try {
            drawFitted((int) (mouseX / k), (int) (mouseY / k), partialTicks);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    abstract void drawFitted(int mouseX, int mouseY, float partialTicks);

    /** The buttons, as the game draws them. */
    final void buttons(int mouseX, int mouseY, float partialTicks) {
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
