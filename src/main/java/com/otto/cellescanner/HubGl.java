package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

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
        FontGl.of(font).drawString(s, x, y, argb, false);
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
        FontGl.of(font).drawStringWithShadow(s, x, y, argb);
    }

    // ---- pictures ---------------------------------------------------------------

    private static final class Texture {
        int id;
        long used;
    }

    /** On the graphics card. Shared by everything that draws, and only touched by the game's own thread. */
    private static final Map<Img, Texture> UP = new IdentityHashMap<Img, Texture>();
    /** One that has not been drawn for this long is thrown away. */
    private static final long KEEP = 10000;
    private static long swept;

    /** Every tick, also when nothing is drawn. */
    static void sweep() {
        long now = System.currentTimeMillis();
        if (UP.isEmpty() || now - swept < 1000) {
            return;
        }
        swept = now;
        for (Iterator<Texture> it = UP.values().iterator(); it.hasNext(); ) {
            Texture t = it.next();
            if (now - t.used > KEEP) {
                TextureUtil.deleteTexture(t.id);
                it.remove();
            }
        }
    }

    /** How many pixels are up there now, for the tests. */
    static long loaded() {
        long n = 0;
        for (Img i : UP.keySet()) {
            n += i.argb.length;
        }
        return n;
    }

    /** One that will not be drawn again. @param i null and those that are not up there are fine */
    static void forget(Img i) {
        Texture t = i == null ? null : UP.remove(i);
        if (t != null) {
            TextureUtil.deleteTexture(t.id);
        }
    }

    static void bind(Img i) {
        Texture t = UP.get(i);
        if (t == null) {
            t = new Texture();
            t.id = TextureUtil.glGenTextures();
            TextureUtil.allocateTexture(t.id, i.w, i.h);
            TextureUtil.uploadTexture(t.id, i.argb, i.w, i.h);
            int how = i.smooth ? GL11.GL_LINEAR : GL11.GL_NEAREST;
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, how);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, how);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            UP.put(i, t);
        }
        t.used = System.currentTimeMillis();
        GlStateManager.bindTexture(t.id);
    }

    @Override
    public void image(Img i, float fromX, float fromY, float fromW, float fromH, int x, int y, int w, int h, int argb) {
        argb = Style.fade(argb, fade);
        if (w <= 0 || h <= 0 || argb >>> 24 == 0) {
            return;
        }
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableAlpha();
        bind(i);
        Style.gl(argb);
        double u0 = fromX / i.w, v0 = fromY / i.h, u1 = (fromX + fromW) / i.w, v1 = (fromY + fromH) / i.h;
        Tessellator t = Tessellator.getInstance();
        WorldRenderer r = t.getWorldRenderer();
        r.begin(7, DefaultVertexFormats.POSITION_TEX);
        r.pos(x, y + h, 0).tex(u0, v1).endVertex();
        r.pos(x + w, y + h, 0).tex(u1, v1).endVertex();
        r.pos(x + w, y, 0).tex(u1, v0).endVertex();
        r.pos(x, y, 0).tex(u0, v0).endVertex();
        t.draw();
        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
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
        return FontGl.of(font).getStringWidth(s);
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
