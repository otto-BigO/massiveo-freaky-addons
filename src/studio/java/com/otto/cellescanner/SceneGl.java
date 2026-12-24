package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What has depth in the Studio, drawn by the graphics card: the small world,
 * the sky and the block. It is drawn twice as large to the side and made
 * smaller after, so the edges are smooth, also while it is turned.
 */
final class SceneGl implements StudioUi.Scene, WorldView.Card {

    private static final int MOST = 2600000;

    /** How many pixels on the monitor one of the Studio's is. */
    int px = 1;
    private Framebuffer to;
    /** What is drawn on now: where, how large, and how many of its pixels there are to one on the monitor. */
    private int x, y, w, h, times;

    // ---- to the side, and back again ------------------------------------------------------

    private void into(Box v, int behind, Runnable drawing) {
        Minecraft mc = Minecraft.getMinecraft();
        boolean aside = OpenGlHelper.isFramebufferEnabled(), cut = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int vw = Math.max(1, v.w * px), vh = Math.max(1, v.h * px);
        times = aside && (long) vw * vh <= MOST ? 2 : 1;
        w = vw * times;
        h = vh * times;
        x = aside ? 0 : v.x * px;
        y = aside ? 0 : mc.displayHeight - (v.y + v.h) * px;
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        if (aside) {
            if (to == null || to.framebufferWidth != w || to.framebufferHeight != h) {
                free();
                to = new Framebuffer(w, h, true);
                to.setFramebufferFilter(GL11.GL_LINEAR);
            }
            to.bindFramebuffer(true);
        } else {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(x, y, w, h);
        }
        GlStateManager.viewport(x, y, w, h);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.depthMask(true);
        GlStateManager.clearDepth(1.0);
        GlStateManager.clearColor((behind >> 16 & 255) / 255f, (behind >> 8 & 255) / 255f, (behind & 255) / 255f, 1f);
        GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableFog();
        GlStateManager.disableCull();
        GlStateManager.disableAlpha();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        try {
            drawing.run();
        } finally {
            GlStateManager.disableFog(); // the sky leaves it on
            GlStateManager.shadeModel(GL11.GL_FLAT);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
            GlStateManager.depthMask(true);
            GlStateManager.enableDepth();
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            if (aside) {
                mc.getFramebuffer().bindFramebuffer(true);
            } else {
                GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
                GlStateManager.viewport(0, 0, mc.displayWidth, mc.displayHeight);
            }
            if (cut) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            } else {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
        }
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.color(1f, 1f, 1f, 1f);
        if (aside) {
            to.bindFramebufferTexture();
            WorldRenderer r = Tessellator.getInstance().getWorldRenderer();
            r.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
            r.pos(v.x, v.y + v.h, 0).tex(0, 0).endVertex();
            r.pos(v.x + v.w, v.y + v.h, 0).tex(1, 0).endVertex();
            r.pos(v.x + v.w, v.y, 0).tex(1, 1).endVertex();
            r.pos(v.x, v.y, 0).tex(0, 1).endVertex();
            Tessellator.getInstance().draw();
            to.unbindFramebufferTexture();
        }
        GlStateManager.enableAlpha();
        GlStateManager.enableCull();
    }

    /** When the Studio is closed. */
    void free() {
        if (to != null) {
            to.deleteFramebuffer();
            Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
            to = null;
        }
    }

    /** @param wide how much one of its pixels is, one away */
    private void lens(double wide, double near, double far) {
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GL11.glFrustum(-near * wide * w / 2, near * wide * w / 2, -near * wide * h / 2, near * wide * h / 2, near, far);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    }

    private static WorldRenderer coloured() {
        WorldRenderer r = Tessellator.getInstance().getWorldRenderer();
        r.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        return r;
    }

    private static void corner(WorldRenderer r, double x, double y, double z, int c) {
        r.pos(x, y, z).color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex();
    }

    // ---- the small world --------------------------------------------------------------------

    /** Pieces in a row that are drawn the same way. */
    private static final class Run {
        int kind, walls, from, to;
        Img img;
    }

    private static int solid = -1;
    private double[] at = new double[12 * 512];
    private int[] argb = new int[4 * 512];
    private int n;
    private final List<Run> runs = new ArrayList<Run>();
    private double[][] around;
    private double thick;
    private int line;

    @Override
    public boolean still() {
        return solid >= 0;
    }

    @Override
    public void put(int kind, int walls, double[] p, int[] c, Img i) {
        Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
        if (last == null || last.kind != kind || last.walls != walls || last.img != i) {
            last = new Run();
            last.kind = kind;
            last.walls = walls;
            last.img = i;
            last.from = n;
            runs.add(last);
        }
        if (n * 4 + 4 > argb.length) {
            at = Arrays.copyOf(at, at.length * 2);
            argb = Arrays.copyOf(argb, argb.length * 2);
        }
        System.arraycopy(p, 0, at, n * 12, 12);
        System.arraycopy(c, 0, argb, n * 4, 4);
        last.to = ++n;
    }

    @Override
    public void around(double[][] boxes, double wide, int argb) {
        around = boxes;
        thick = wide;
        line = argb;
    }

    @Override
    public void world(Box v, WorldView view, Theme t, Mark chosen) {
        into(v, 0, () -> {
            n = 0;
            runs.clear();
            around = null;
            view.give(t, w, h, px * times, chosen, Pictures.now(), this);
            GlStateManager.disableTexture2D();
            GlStateManager.shadeModel(GL11.GL_SMOOTH);
            air(view);
            lens(view.wide(), 0.15, 150);
            double[] eye = view.eye();
            GlStateManager.rotate(view.pitch, 1f, 0f, 0f);
            GlStateManager.rotate(-view.yaw, 0f, 1f, 0f);
            GlStateManager.translate(-eye[0], -eye[1], -eye[2]);
            GlStateManager.enableDepth();
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            if (solid < 0) {
                solid = GL11.glGenLists(2);
                for (int kind = SOLID; kind <= SHADE; kind++) {
                    GL11.glNewList(solid + kind, GL11.GL_COMPILE);
                    GL11.glBegin(GL11.GL_QUADS);
                    for (Run r : runs) {
                        for (int k = r.from * 4; k < r.to * 4 && r.kind == kind; k++) {
                            GL11.glColor4ub((byte) (argb[k] >> 16), (byte) (argb[k] >> 8), (byte) argb[k], (byte) (argb[k] >>> 24));
                            GL11.glVertex3d(at[k * 3], at[k * 3 + 1], at[k * 3 + 2]);
                        }
                    }
                    GL11.glEnd();
                    GL11.glEndList();
                }
            }
            GL11.glCallList(solid + SOLID);
            GlStateManager.depthMask(false);
            GlStateManager.enablePolygonOffset();
            GlStateManager.doPolygonOffset(-1f, -1f);
            GL11.glCallList(solid + SHADE);
            GlStateManager.resetColor(); // the lists have changed it behind its back
            for (Run r : runs) {
                if (r.kind != MARK) {
                    continue;
                }
                if (r.walls != Marks.SEEN) {
                    GlStateManager.disableDepth();
                    draw(r, r.walls == Marks.FAINT ? 0.3f : 1f);
                    GlStateManager.enableDepth();
                }
                if (r.walls != Marks.THROUGH) {
                    draw(r, 1f);
                }
            }
            GlStateManager.disablePolygonOffset();
            GlStateManager.depthMask(true);
            if (around != null) {
                edge();
            }
        });
    }

    private void draw(Run run, float part) {
        WorldRenderer r = Tessellator.getInstance().getWorldRenderer();
        if (run.img != null) {
            GlStateManager.enableTexture2D();
            HubGl.bind(run.img);
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
        r.begin(GL11.GL_QUADS, run.img != null ? DefaultVertexFormats.POSITION_TEX_COLOR : DefaultVertexFormats.POSITION_COLOR);
        for (int k = run.from * 4; k < run.to * 4; k++) {
            r.pos(at[k * 3], at[k * 3 + 1], at[k * 3 + 2]);
            if (run.img != null) {
                r.tex(k % 4 == 1 || k % 4 == 2 ? 1 : 0, k % 4 < 2 ? 1 : 0);
            }
            int c = argb[k];
            r.color(c >> 16 & 255, c >> 8 & 255, c & 255, Math.round((c >>> 24) * part)).endVertex();
        }
        Tessellator.getInstance().draw();
        if (run.img != null) {
            GlStateManager.disableTexture2D();
        }
    }

    /** The sky behind it, from the haze and up. */
    private void air(WorldView view) {
        WorldRenderer r = coloured();
        int rows = 24;
        for (int i = 0; i < rows; i++) {
            double y0 = i * 2.0 / rows - 1, y1 = (i + 1) * 2.0 / rows - 1;
            int a = WorldView.air(Math.toDegrees(Math.atan(y0 * h / 2 * view.wide())) - view.pitch), b = WorldView.air(Math.toDegrees(Math.atan(y1 * h / 2 * view.wide())) - view.pitch);
            corner(r, -1, y0, 0, a);
            corner(r, 1, y0, 0, a);
            corner(r, 1, y1, 0, b);
            corner(r, -1, y1, 0, b);
        }
        Tessellator.getInstance().draw();
    }

    /**
     * The line round somebody. First they are put in front of everything without
     * being seen, and then they are drawn a little to every side: what is left is
     * the line, and no pixel gets it twice.
     */
    private void edge() {
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.depthFunc(GL11.GL_LESS);
        GlStateManager.colorMask(false, false, false, false);
        GL11.glDepthRange(0, 0);
        boxes(line);
        GlStateManager.colorMask(true, true, true, true);
        GL11.glDepthRange(0.5, 0.5);
        double r = Math.max(times, thick);
        for (int i = 0; i < 24; i++) {
            GlStateManager.viewport(x + (int) Math.round(Math.cos(i * Math.PI / 12) * r), y + (int) Math.round(Math.sin(i * Math.PI / 12) * r), w, h);
            boxes(line);
        }
        GlStateManager.viewport(x, y, w, h);
        GL11.glDepthRange(0, 1);
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
    }

    private void boxes(int c) {
        WorldRenderer r = coloured();
        for (double[] b : around) {
            for (int side = 0; side < 6; side++) {
                int n = side / 2, u = (n + 1) % 3, v = (n + 2) % 3;
                for (int k = 0; k < 4; k++) {
                    double[] p = new double[3];
                    p[n] = b[n + side % 2 * 3];
                    p[u] = b[u + (k == 1 || k == 2 ? 3 : 0)];
                    p[v] = b[v + (k > 1 ? 3 : 0)];
                    corner(r, p[0], p[1], p[2], c);
                }
            }
        }
        Tessellator.getInstance().draw();
    }

    // ---- the sky ------------------------------------------------------------------------------

    private static final double GROUND = 12, FAR = 160;

    @Override
    public void sky(Box v, Sky s, int time, float yaw, float pitch) {
        SkyLook l = SkyView.look(s, time);
        into(v, l.fog, () -> {
            lens(Math.tan(Math.toRadians(35)) * 2 / h, 0.05, 1200);
            GlStateManager.rotate(-pitch, 1f, 0f, 0f);
            GlStateManager.rotate(yaw, 0f, 1f, 0f);
            SkyGl.paint(l, 1f, 0, Minecraft.getMinecraft(), true);
            GlStateManager.disableFog();
            GlStateManager.disableAlpha();
            GlStateManager.disableCull();
            GlStateManager.disableDepth();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.shadeModel(GL11.GL_SMOOTH);
            clouds(l);
            GlStateManager.disableTexture2D();
            ground(l);
        });
    }

    private void clouds(SkyLook l) {
        Sky s = l.sky;
        double high = s.get(Sky.N.HEIGHT) - SkyView.EYE;
        if (s.get(Sky.N.CLOUDS) == 0 || high == 0) {
            return;
        }
        double wide = SkyGl.cloth(s);
        if (wide == 0) {
            return;
        }
        double u = 300 / wide + SkyGl.gone(s, wide, Pictures.now()), v = 300 / wide;
        int c = SkyLook.times(s.get(Sky.Colour.CLOUDS) == -1 ? -1 : 255 << 24 | s.get(Sky.Colour.CLOUDS), 1f - l.night * 0.9f);
        float thick = s.get(Sky.N.CLOUDS) / 100f * 0.8f;
        WorldRenderer r = Tessellator.getInstance().getWorldRenderer();
        r.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        int each = 32;
        for (int i = -512; i < 512; i += each) {
            for (int j = -512; j < 512; j += each) {
                for (int k = 0; k < 4; k++) {
                    int px = i + (k == 1 || k == 2 ? each : 0), pz = j + (k < 2 ? each : 0);
                    float a = thick * SkyLook.clamp((float) (500 - Math.sqrt(px * px + pz * pz + high * high)) / 350f);
                    r.pos(px, high, pz).tex(u + px / wide, v + pz / wide).color(c >> 16 & 255, c >> 8 & 255, c & 255, Math.round(a * 255)).endVertex();
                }
            }
        }
        Tessellator.getInstance().draw();
    }

    /** The grass below, that is lost in the fog. */
    private void ground(SkyLook l) {
        int grass = SkyLook.times(SkyLook.rgb(98, 124, 74), 0.25f + 0.75f * (1f - l.night * 0.9f));
        double end = FAR * l.sky.get(Sky.N.FOG) / 100.0, start = end * SkyView.start(l.sky);
        int rings = 28, round = 64;
        WorldRenderer r = coloured();
        for (int i = 0; i < rings; i++) {
            double[] from = {ring(i, rings), ring(i + 1, rings)};
            int[] c = new int[2];
            for (int k = 0; k < 2; k++) {
                c[k] = Style.mix(grass, l.fog, (float) ((Math.sqrt(from[k] * from[k] + GROUND * GROUND) - start) / (end - start)));
            }
            for (int j = 0; j < round; j++) {
                for (int k = 0; k < 4; k++) {
                    int in = k == 0 || k == 3 ? 0 : 1;
                    double a = (j + (k > 1 ? 1 : 0)) * 2 * Math.PI / round;
                    corner(r, Math.cos(a) * from[in], -GROUND, Math.sin(a) * from[in], c[in]);
                }
            }
        }
        Tessellator.getInstance().draw();
    }

    private static double ring(int i, int of) {
        double k = i / (double) of;
        return FAR * k * k;
    }

    // ---- a block --------------------------------------------------------------------------------

    @Override
    public void cube(Box v, Img[] faces, float yaw, float pitch, int behind) {
        into(v, behind, () -> {
            double sy = Math.sin(Math.toRadians(yaw)), cy = Math.cos(Math.toRadians(yaw)), sp = Math.sin(Math.toRadians(pitch)), cp = Math.cos(Math.toRadians(pitch));
            double[] way = {-cp * sy, -sp, -cp * cy}, right = {cy, 0, -sy}, up = {-sp * sy, cp, -sp * cy};
            GlStateManager.enableTexture2D();
            for (int front = 0; front < 2; front++) { // the far side first, since some can be seen through
                for (int face = 0; face < 6; face++) {
                    if ((way[face / 2] * (face % 2 == 0 ? 1 : -1) > 0 ? 1 : 0) != front) {
                        continue;
                    }
                    int is = CubeView.IS[face], n = face / 2, l = Math.round(255 * CubeView.LIGHT[is]);
                    HubGl.bind(faces[is]);
                    GlStateManager.color(l / 255f, l / 255f, l / 255f, 1f);
                    WorldRenderer r = Tessellator.getInstance().getWorldRenderer();
                    r.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
                    for (int k = 0; k < 4; k++) {
                        double[] p = new double[3];
                        p[n] = face % 2;
                        p[(n + 1) % 3] = k == 1 || k == 2 ? 1 : 0;
                        p[(n + 2) % 3] = k > 1 ? 1 : 0;
                        double x = 0, y = 0;
                        for (int d = 0; d < 3; d++) {
                            x += (p[d] - 0.5) * right[d];
                            y += (p[d] - 0.5) * up[d];
                        }
                        double[] uv = CubeView.on(face, p[0], p[1], p[2]);
                        r.pos(x / 0.9, y / 0.9, 0).tex(uv[0], uv[1]).endVertex();
                    }
                    Tessellator.getInstance().draw();
                }
            }
        });
    }
}
