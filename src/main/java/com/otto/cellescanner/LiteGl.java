package com.otto.cellescanner;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

import java.awt.image.BufferedImage;

/**
 * LiteCanvas in OpenGL. Everything is a textured quad: the four tones are
 * four 2x2 textures, tiled a texel to a GUI pixel, so a dithered patch of
 * any size is still one quad. Quads are collected and sent in one go, and
 * only when the tone changes or text has to go on top.
 */
final class LiteGl implements LiteCanvas {
    private static int[] tones; // texture ids, by tone
    private FontRenderer font;
    private WorldRenderer wr;
    private int tone = -1;
    private boolean open;

    boolean ready() {
        return font != null;
    }

    void begin(FontRenderer font) {
        this.font = font;
        if (tones == null) {
            tones = new int[SOLID + 1];
            boolean[][] on = {null, {true, false, false, false}, {true, false, false, true},
                    {true, true, true, false}, {true, true, true, true}};
            for (int t = QUARTER; t <= SOLID; t++) {
                BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
                for (int i = 0; i < 4; i++) {
                    img.setRGB(i % 2, i / 2, on[t][i] ? 0xFFFFFFFF : 0x00FFFFFF);
                }
                tones[t] = new DynamicTexture(img).getGlTextureId();
            }
        }
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.enableAlpha();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1f, 1f, 1f, 1f);
        wr = Tessellator.getInstance().getWorldRenderer();
        tone = -1;
        open = false;
    }

    void end() {
        flush();
        GlStateManager.enableCull();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private void flush() {
        if (open) {
            Tessellator.getInstance().draw();
            open = false;
        }
    }

    private void use(int t) {
        if (t != tone || !open) {
            flush();
            GlStateManager.color(1f, 1f, 1f, 1f);
            GlStateManager.bindTexture(tones[t]);
            // Nearest and repeating: a texel is a pixel, and the pattern tiles.
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            tone = t;
            open = true;
        }
    }

    private void vertex(float x, float y, int rgb) {
        wr.pos(x, y, 0.0).tex(x / 2.0, y / 2.0)
                .color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255).endVertex();
    }

    public void rect(int x, int y, int w, int h, int rgb, int t) {
        use(t);
        vertex(x, y + h, rgb);
        vertex(x + w, y + h, rgb);
        vertex(x + w, y, rgb);
        vertex(x, y, rgb);
    }

    public void tri(float ax, float ay, float bx, float by, float cx, float cy, int rgb, int t) {
        use(t);
        vertex(ax, ay, rgb);
        vertex(bx, by, rgb);
        vertex(cx, cy, rgb);
        vertex(cx, cy, rgb);
    }

    public void text(String s, int x, int y, int rgb, int scale) {
        flush();
        if (scale == 1) {
            font.drawString(s, x, y, rgb);
        } else {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, 0f);
            GlStateManager.scale(scale, scale, 1f);
            font.drawString(s, 0, 0, rgb);
            GlStateManager.popMatrix();
        }
        // The font leaves its own texture and colour behind.
        tone = -1;
        GlStateManager.enableBlend();
        GlStateManager.disableLighting();
    }

    public int textWidth(String s) {
        return font.getStringWidth(s);
    }
}
