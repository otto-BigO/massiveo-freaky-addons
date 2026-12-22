package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;

/** The window, in the game. */
final class HubGl implements HubCanvas {

    private FontRenderer font;
    private float scale = 1f;
    private float fade = 1f;

    /** @param scale how many pixels on the monitor one of the window's is */
    void begin(FontRenderer font, float scale) {
        this.font = font;
        this.scale = scale;
        this.fade = 1f;
    }

    @Override
    public void fade(float k) {
        fade = k;
    }

    @Override
    public void rect(int x, int y, int w, int h, int argb) {
        argb = Style.fade(argb, fade);
        if (w > 0 && h > 0 && (argb >>> 24) != 0) {
            Gui.drawRect(x, y, x + w, y + h, argb);
        }
    }

    @Override
    public void text(String s, int x, int y, int argb) {
        argb = Style.fade(argb, fade);
        if (argb >>> 24 < 8) {
            return; // the font draws text this faint as if it were solid
        }
        GlStateManager.enableBlend();
        font.drawString(s, x, y, argb, false);
    }

    @Override
    public void shadow(String s, int x, int y, int argb) {
        argb = Style.fade(argb, fade);
        if (argb >>> 24 < 8) {
            return;
        }
        if (argb >>> 24 < 255) {
            GlStateManager.enableBlend(); // whoever draws faint text switches it off again after
        }
        font.drawStringWithShadow(s, x, y, argb);
    }

    @Override
    public void scaled(float x, float y, float k, Runnable drawing) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0f);
        GlStateManager.scale(k, k, 1f);
        GlStateManager.translate(-x, -y, 0f);
        drawing.run();
        GlStateManager.popMatrix();
    }

    @Override
    public int textWidth(String s) {
        return font.getStringWidth(s);
    }

    @Override
    public void turned(float x, float y, float degrees, Runnable drawing) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0f);
        GlStateManager.rotate(degrees, 0f, 0f, 1f);
        GlStateManager.translate(-x, -y, 0f);
        drawing.run();
        GlStateManager.popMatrix();
    }

    @Override
    public void clip(int x, int y, int w, int h) {
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(Math.round(x * scale),
                Math.round(Minecraft.getMinecraft().displayHeight - (y + h) * scale),
                Math.max(0, Math.round(w * scale)), Math.max(0, Math.round(h * scale)));
    }

    @Override
    public void unclip() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }
}
