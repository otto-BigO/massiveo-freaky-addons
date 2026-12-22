package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Puts what {@link Strokes} works out on the screen. All of it is gathered
 * first and drawn in one go, so a crowd costs no more calls than one player.
 *
 * Only used for what a theme wants drawn in a way of its own. The rest is drawn
 * as it always was.
 */
final class StrokesGl implements Strokes.Sink {

    /** Corners in a row: three numbers for where, and one colour. */
    private static final class Row {
        double[] at = new double[3 * 4 * 64];
        int[] argb = new int[4 * 64];
        int n;

        void add(double[] p, int[] c, float part) {
            if (n + 4 > argb.length) {
                at = java.util.Arrays.copyOf(at, at.length * 2);
                argb = java.util.Arrays.copyOf(argb, argb.length * 2);
            }
            System.arraycopy(p, 0, at, n * 3, 12);
            for (int i = 0; i < 4; i++) {
                argb[n + i] = part == 1f ? c[i] : Style.fade(c[i], part);
            }
            n += 4;
        }
    }

    private static final class Picture {
        Img img;
        final double[] at = new double[12];
        int argb;
        boolean through;
    }

    private static final FloatBuffer PROJECTION = BufferUtils.createFloatBuffer(16);
    /** Used again from frame to frame. The first is seen through walls. */
    private static final Row THROUGH = new Row(), SEEN = new Row();

    private final List<Picture> pictures = new ArrayList<Picture>();
    private int walls;
    final Strokes pen;

    /** Everything it is given is as far from the viewer as the game's own drawing in the world is. */
    StrokesGl() {
        THROUGH.n = SEEN.n = 0;
        PROJECTION.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION);
        Vec3 eye = ActiveRenderInfo.getPosition();
        pen = new Strokes(this, Marks.live, eye.xCoord, eye.yCoord, eye.zCoord,
                2.0 / (PROJECTION.get(5) * Math.max(1, Minecraft.getMinecraft().displayHeight)), Pictures.now());
    }

    @Override
    public void next(Mark m, int walls) {
        this.walls = walls;
    }

    @Override
    public void quad(double[] at, int[] argb) {
        if (walls == Marks.THROUGH) {
            THROUGH.add(at, argb, 1f);
            return;
        }
        if (walls == Marks.FAINT) {
            THROUGH.add(at, argb, 0.3f);
        }
        SEEN.add(at, argb, 1f);
    }

    @Override
    public void picture(Img i, double[] at, int argb) {
        for (int pass = walls == Marks.SEEN ? 1 : 0; pass < (walls == Marks.THROUGH ? 1 : 2); pass++) {
            Picture p = new Picture();
            p.img = i;
            System.arraycopy(at, 0, p.at, 0, 12);
            p.through = pass == 0;
            p.argb = pass == 0 && walls == Marks.FAINT ? Style.fade(argb, 0.3f) : argb;
            pictures.add(p);
        }
    }

    /** Draws it, and leaves everything as {@link Esp#end} does. */
    void flush() {
        if (THROUGH.n == 0 && SEEN.n == 0 && pictures.isEmpty()) {
            return;
        }
        Esp.begin();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        row(THROUGH);
        pictures(true);
        GlStateManager.enableDepth();
        row(SEEN);
        pictures(false);
        Esp.end();
        THROUGH.n = SEEN.n = 0;
        pictures.clear();
    }

    private static void row(Row r) {
        if (r.n == 0) {
            return;
        }
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        for (int i = 0; i < r.n; i++) {
            int c = r.argb[i];
            wr.pos(r.at[i * 3], r.at[i * 3 + 1], r.at[i * 3 + 2]).color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex();
        }
        Tessellator.getInstance().draw();
    }

    private void pictures(boolean through) {
        GlStateManager.enableTexture2D();
        for (Picture p : pictures) {
            if (p.through != through) {
                continue;
            }
            HubGl.bind(p.img);
            Style.gl(p.argb);
            WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
            for (int i = 0; i < 4; i++) {
                wr.pos(p.at[i * 3], p.at[i * 3 + 1], p.at[i * 3 + 2]).tex(i == 1 || i == 2 ? 1 : 0, i < 2 ? 1 : 0).endVertex();
            }
            Tessellator.getInstance().draw();
        }
        GlStateManager.disableTexture2D();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** One picture facing the eye, from its left, top, right and bottom, where the drawing is now. */
    static void flat(Img i, float x, float y, float w, float h, int argb) {
        flat(i, x, y, w, h, 1f, argb);
    }

    /** @param part how much of it, from its left side */
    static void flat(Img i, float x, float y, float w, float h, float part, int argb) {
        w *= part;
        HubGl.bind(i);
        Style.gl(argb);
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        wr.pos(x, y + h, 0).tex(0, 1).endVertex();
        wr.pos(x + w, y + h, 0).tex(part, 1).endVertex();
        wr.pos(x + w, y, 0).tex(part, 0).endVertex();
        wr.pos(x, y, 0).tex(0, 0).endVertex();
        Tessellator.getInstance().draw();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }
}
