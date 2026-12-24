package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;

/**
 * Name tags for a crowd in one go. The game draws a name letter by letter, each
 * with a call of its own, and the card behind it with another. Here letters and
 * cards are put in one long row, the furthest first as before, and drawn at once.
 *
 * The card needs a spot of plain white in the picture with the letters, and the
 * solid block among them is that. A resource pack without it, a name with
 * letters from elsewhere, or one in italics is drawn the game's way.
 */
final class TagBatch {

    private static final String MORE = "ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜø£Ø"; // from 128 on in the picture
    private static final float BLOCK_U = 92f / 128f, BLOCK_V = 108f / 128f;

    private static boolean broken;
    private static Field picture;
    private static int checked = -1;
    private static boolean white;

    private static boolean open;
    // What is right and what is up for somebody looking, in the world.
    private static double rx, rz, ux, uy, uz;

    private TagBatch() {
    }

    /** Which way tags face this frame. */
    static void face(RenderManager rm) {
        double a = Math.toRadians(-rm.playerViewY), b = Math.toRadians(rm.playerViewX);
        rx = Math.cos(a);
        rz = -Math.sin(a);
        ux = Math.sin(b) * Math.sin(a);
        uy = Math.cos(b);
        uz = Math.sin(b) * Math.cos(a);
    }

    /** A spot on a tag at x y z, with px to the right and py down, in tag pixels of this size. */
    static WorldRenderer at(WorldRenderer wr, double x, double y, double z, float size, double px, double py) {
        double r = -size * px, u = -size * py;
        return wr.pos(x + rx * r + ux * u, y + uy * u, z + rz * r + uz * u);
    }

    /** Whether this name can go in the row. */
    static boolean takes(FontRenderer fr, String s) {
        FontGl own = FontGl.own();
        if (own != null) {
            return own.takes(s);
        }
        if (broken || fr.getUnicodeFlag()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\u00a7') {
                if (++i >= s.length() || "0123456789abcdefABCDEFlLrR".indexOf(s.charAt(i)) < 0) {
                    return false;
                }
            } else if (cell(ch) < 0) {
                return false;
            }
        }
        return true;
    }

    private static int cell(char ch) {
        if (ch >= 32 && ch < 127) {
            return ch;
        }
        int i = MORE.indexOf(ch);
        return i < 0 ? -1 : 128 + i;
    }

    /** Puts the card and the name in the row. False when this client's letters will not do. */
    static boolean add(Minecraft mc, double x, double y, double z, float size, String s, int left, int right,
                       int from, int colour, float card) {
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        FontGl own = FontGl.own();
        if (!open) {
            if (own != null) {
                own.begin();
            } else if (!bind(mc)) {
                return false;
            }
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            open = true;
        }
        int dark = (int) (card * 255);
        if (own != null) {
            FontGl.Corner to = (px, py) -> at(wr, x, y, z, size, px, py);
            own.card(to, left, -1, right - left, 9, ThemeKey.NAME_PLATE.get(), dark);
            own.name(to, s, from, colour);
            return true;
        }
        int plate = ThemeKey.NAME_PLATE.get(), pr = plate >> 16 & 255, pg = plate >> 8 & 255, pb = plate & 255;
        at(wr, x, y, z, size, left, -1).tex(BLOCK_U, BLOCK_V).color(pr, pg, pb, dark).endVertex();
        at(wr, x, y, z, size, left, 8).tex(BLOCK_U, BLOCK_V).color(pr, pg, pb, dark).endVertex();
        at(wr, x, y, z, size, right, 8).tex(BLOCK_U, BLOCK_V).color(pr, pg, pb, dark).endVertex();
        at(wr, x, y, z, size, right, -1).tex(BLOCK_U, BLOCK_V).color(pr, pg, pb, dark).endVertex();

        FontRenderer fr = mc.fontRendererObj;
        int now = colour;
        boolean bold = false;
        float px = from;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\u00a7') {
                char code = Character.toLowerCase(s.charAt(++i));
                if (code == 'l') {
                    bold = true;
                } else {
                    bold = false;
                    now = code == 'r' ? colour : fr.getColorCode(code);
                }
                continue;
            }
            int w = fr.getCharWidth(ch);
            if (ch != ' ') {
                letter(wr, x, y, z, size, px, cell(ch), w, now);
                if (bold) {
                    letter(wr, x, y, z, size, px + 1, cell(ch), w, now);
                }
            }
            px += w + (bold ? 1 : 0);
        }
        return true;
    }

    private static void letter(WorldRenderer wr, double x, double y, double z, float size, float px, int cell, int w, int c) {
        float u = cell % 16 * 8, v = cell / 16 * 8, wide = w - 1.01f;
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        at(wr, x, y, z, size, px, 0).tex(u / 128f, v / 128f).color(r, g, b, 255).endVertex();
        at(wr, x, y, z, size, px, 7.99f).tex(u / 128f, (v + 7.99f) / 128f).color(r, g, b, 255).endVertex();
        at(wr, x, y, z, size, px + wide, 7.99f).tex((u + wide) / 128f, (v + 7.99f) / 128f).color(r, g, b, 255).endVertex();
        at(wr, x, y, z, size, px + wide, 0).tex((u + wide) / 128f, v / 128f).color(r, g, b, 255).endVertex();
    }

    /** Draws the row so far. Goes before anything else that is to lie on top of it. */
    static void flush() {
        if (open) {
            open = false;
            Tessellator.getInstance().draw();
        }
    }

    /** The picture the game's own letters come from, if it has the white this needs. */
    private static boolean bind(Minecraft mc) {
        try {
            if (picture == null) {
                for (Field f : FontRenderer.class.getDeclaredFields()) {
                    if (f.getType() == ResourceLocation.class && !Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        picture = f;
                        break;
                    }
                }
            }
            mc.getTextureManager().bindTexture((ResourceLocation) picture.get(mc.fontRendererObj));
            int id = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            if (id != checked) {
                checked = id;
                int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
                int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
                ByteBuffer all = BufferUtils.createByteBuffer(w * h * 4);
                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, all);
                int at = ((int) (h * BLOCK_V) * w + (int) (w * BLOCK_U)) * 4;
                white = (all.get(at + 3) & 255) > 250;
            }
            return white;
        } catch (Throwable t) {
            broken = true;
            System.err.println("[CelleScanner] Name tags are drawn one by one: " + t);
            return false;
        }
    }
}
