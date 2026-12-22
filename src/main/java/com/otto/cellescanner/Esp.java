package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Player ESP: who is where, in the colour of what they are to you (bande and
 * friends, vagter, everybody else).
 *
 * One of six shapes for each player:
 * 1. 2D       a box on the screen
 * 2. Corners  only the corners of it
 * 3. 3D       the box the game itself uses for the player
 * 4. Outline  a line round the player's own shape
 * 5. Glow     a glow round it, and the skin as it is, through walls too
 * 6. Figure   only the skin through walls, and nothing round it
 *
 * The first four can be filled in with colour. On top of that, each with its own
 * switch: the skin through walls, a life bar, lines, arrows towards those off
 * the screen, and what they are wearing. Monsters, animals and things on the
 * ground have a box of their own (OtherEsp).
 *
 * The shape and the skin are drawn after the world (EspModels), by putting the
 * player's model through once more. They used to ride along on the game's own drawing of
 * the player, and there is nothing to ride on when LabyMod or a culling mod has
 * decided that someone behind a wall need not be drawn at all. That is why the
 * outline went missing exactly when it was wanted. Came from FastPlace, where it
 * has been running on the same client.
 */
public class Esp {

    private static final int MAX_ARMOR = 8;
    private static final double ARMOR_RANGE = 48;

    /** Someone to draw this frame. Reused from frame to frame. */
    static final class Seen {
        EntityPlayer p;
        int color;
        double dist;
        double x, y, z;                     // feet, seen from the camera
        boolean cape;                       // hang their cape on the figure
        float tagX, tagY;                   // just over the name and the hearts, in real pixels
        boolean onScreen;                   // any of the box is in the picture
        float minX, minY, maxX, maxY;       // the box in real pixels, y downwards
        // What the theme makes of it. All as the mod has it when nobody has touched it.
        Mark mark;
        int plain;                          // the colour before the theme lets it change by itself
        int fill = -1;                      // or -1 for the colour above
        boolean called;                     // has a colour by name, which goes for all that is drawn of them
        float wide = 1f;                    // how thick the line is, as a part of the usual
        float clear = 1f, clearFill = -1f;  // how clear the line and the fill are, the fill -1 for the usual
        float shown = 1f;                   // less behind a wall, or nothing at all

        int fill() {
            return fill < 0 || called ? color : fill;
        }

        /** What it is to be, when there is one colour for all of that kind, or -1. */
        int or(int all) {
            return all < 0 || called ? color : all;
        }
    }

    private final List<Seen> seen = new ArrayList<Seen>();
    private final List<Seen> pool = new ArrayList<Seen>();

    private final FloatBuffer buffer = BufferUtils.createFloatBuffer(16);
    private final float[] model = new float[16];
    private final float[] proj = new float[16];
    private final double[][] clip = new double[8][4];

    private boolean modelsBroken = false;

    // ------------------------------------------------------------- who is who

    /** Whether someone is a vagt, remembered for a second: it can mean reading every name tag around. */
    private static final Map<UUID, long[]> VAGT = new HashMap<UUID, long[]>();

    private static boolean isVagt(EntityPlayer p) {
        long now = System.currentTimeMillis();
        long[] known = VAGT.get(p.getUniqueID());
        if (known == null || now - known[1] > 1000) {
            if (VAGT.size() > 500) {
                VAGT.clear();
            }
            known = new long[] {VagtTargets.isVagt(p) ? 1 : 0, now};
            VAGT.put(p.getUniqueID(), known);
        }
        return known[0] == 1;
    }

    /** Whether the ESP is drawing players' own figures, skin and all. */
    static boolean figures(CelleConfig cfg) {
        return cfg.espAddonEnabled && (cfg.espChams || "Glow".equalsIgnoreCase(cfg.espMode)
                || "Figure".equalsIgnoreCase(cfg.espMode));
    }

    /** The colour to draw a player in, or -1 for someone who is not being drawn. */
    static int colorOf(CelleConfig cfg, EntityPlayer p) {
        Mark m = markOf(cfg, p);
        return m == null ? -1 : Marks.live.named(Marks.Of.PLAYER, p.getName(), m.key.get());
    }

    /** What somebody is to you, or null for someone who is not being drawn. */
    static Mark markOf(CelleConfig cfg, EntityPlayer p) {
        if (isFriend(cfg, p) || cfg.isBandeMember(p.getName())) {
            return Mark.FRIEND;
        }
        if (isVagt(p)) {
            return Mark.STAFF;
        }
        return cfg.espAllPlayers ? Mark.OTHER : null;
    }

    private static boolean isFriend(CelleConfig cfg, EntityPlayer p) {
        if (!cfg.friendEspEnabled || p.getName() == null) {
            return false;
        }
        for (String friend : cfg.friendsList) {
            if (friend != null && friend.equalsIgnoreCase(p.getName())) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------- the world

    /** Last of all, because the outline uses the depth buffer for itself and leaves it like that. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        seen.clear();
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        Minecraft mc = Minecraft.getMinecraft();
        if (cfg == null || !cfg.espAddonEnabled || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        float pt = event.partialTicks;
        // The camera, which is not the player when Freecam is out.
        Entity view = MassiveOsFreakyAddons.renderViewer();
        double cx = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double cy = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double cz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;
        readMatrix(GL11.GL_MODELVIEW_MATRIX, model);
        readMatrix(GL11.GL_PROJECTION_MATRIX, proj);

        for (EntityPlayer p : mc.theWorld.playerEntities) {
            if (p == mc.thePlayer || p == view || p.isDead || p.deathTime > 0) {
                continue;
            }
            Mark mark = markOf(cfg, p);
            if (mark == null) {
                continue;
            }
            int color = Marks.live.named(Marks.Of.PLAYER, p.getName(), mark.key.get());
            Seen s = obtain();
            s.p = p;
            // FastPlace's hit flash: red for the half second after a blow.
            s.plain = s.color = hit(cfg, p, color);
            s.x = p.lastTickPosX + (p.posX - p.lastTickPosX) * pt - cx;
            s.y = p.lastTickPosY + (p.posY - p.lastTickPosY) * pt - cy;
            s.z = p.lastTickPosZ + (p.posZ - p.lastTickPosZ) * pt - cz;
            s.dist = Math.sqrt(s.x * s.x + s.y * s.y + s.z * s.z);
            theme(cfg, mc, s, mark, color, pt);
            s.cape = figures(cfg) && EspCape.shown(p);
            s.onScreen = bounds(s, mc.displayWidth, mc.displayHeight);
            if (cfg.espArmor && s.onScreen && s.dist <= ARMOR_RANGE) {
                overName(s, view, cy, pt, mc.displayWidth, mc.displayHeight);
            }
            seen.add(s);
        }
        if (seen.isEmpty()) {
            return;
        }

        String mode = cfg.espMode != null ? cfg.espMode : "2D";
        boolean outline = mode.equalsIgnoreCase("Outline"), glow = mode.equalsIgnoreCase("Glow");
        boolean cube = mode.equalsIgnoreCase("3D"), figure = mode.equalsIgnoreCase("Figure");
        boolean skin = cfg.espChams || glow || figure;
        if ((outline || skin) && !modelsBroken) {
            try {
                EspModels.draw(mc, seen, pt, skin, outline, cfg.espFill, glow, ThemeKey.ESP_GLOW.get());
            } catch (Throwable t) {
                // Some clients swap the player model for one that will not be drawn
                // like this. Say so once and leave it, rather than failing every frame.
                modelsBroken = true;
                System.err.println("[CelleScanner] ESP models switched off: " + t);
                CelleActions.message("ESP: din klient vil ikke tegne figurer gennem vægge. Vælg Firkant, Hjørner eller Kasse.");
            }
        }
        if (cube || cfg.espTracers) {
            drawLines(view, pt, cube, cfg.espFill, cfg.espTracers);
        }
        boolean box = !outline && !glow && !figure && !cube;
        if (box) {
            drawFlat(mc, box, mode.equalsIgnoreCase("Corners"), cfg.espFill, false);
        }
    }

    private static int hit(CelleConfig cfg, EntityPlayer p, int color) {
        return cfg.espHurtFlash && p.hurtTime > 0
                ? Style.mix(color, ThemeKey.ESP_HIT.get(), Math.min(1f, p.hurtTime / 8f)) & 0xFFFFFF : color;
    }

    /** Puts on what the theme says about somebody like this. */
    private static void theme(CelleConfig cfg, Minecraft mc, Seen s, Mark mark, int color, float pt) {
        Marks t = Marks.live;
        s.mark = mark;
        s.fill = ThemeKey.ESP_FILL.get();
        s.called = t.called(Marks.Of.PLAYER, s.p.getName());
        s.wide = s.clear = s.shown = 1f;
        s.clearFill = -1f;
        if (!t.own(mark)) {
            return;
        }
        s.color = hit(cfg, s.p, Strokes.whole(t, mark, color, s.dist, Pictures.now()));
        s.wide = t.part(mark, Marks.N.WIDTH);
        s.clear = t.part(mark, Marks.N.OPACITY);
        s.clearFill = t.fill(mark, -1f);
        int walls = t.get(mark, Marks.N.WALLS);
        if (walls != Marks.THROUGH && EspModels.sight(mc, s.p, pt) == EspCrowd.HIDDEN) {
            s.shown = walls == Marks.FAINT ? 0.3f : 0f;
        }
    }

    private Seen obtain() {
        if (pool.size() <= seen.size()) {
            pool.add(new Seen());
        }
        return pool.get(seen.size());
    }

    private void readMatrix(int which, float[] into) {
        buffer.clear();
        GL11.glGetFloat(which, buffer);
        buffer.get(into);
    }

    // ------------------------------------------------------- box on the screen

    private static final int[][] EDGES = {
            {0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
    private static final double NEAR = 0.05;

    /**
     * Where a player's box lands on the screen. Edges that go behind the camera
     * are cut off there: leaving their corners out, as this used to, made the box
     * shrink and jump when someone walked past close by.
     */
    private boolean bounds(Seen s, int w, int h) {
        double half = s.p.width / 2.0, top = s.p.height;
        for (int i = 0; i < 8; i++) {
            double x = s.x + (i % 4 == 0 || i % 4 == 3 ? -half : half);
            double y = s.y + (i < 4 ? 0 : top);
            double z = s.z + (i % 4 < 2 ? -half : half);
            toClip(model, proj, x, y, z, clip[i]);
        }
        s.minX = s.minY = Float.MAX_VALUE;
        s.maxX = s.maxY = -Float.MAX_VALUE;
        for (int[] e : EDGES) {
            double[] a = clip[e[0]], b = clip[e[1]];
            if (a[3] < NEAR && b[3] < NEAR) {
                continue;
            }
            include(s, a, b, a[3] < NEAR ? (NEAR - a[3]) / (b[3] - a[3]) : 0, w, h);
            include(s, b, a, b[3] < NEAR ? (NEAR - b[3]) / (a[3] - b[3]) : 0, w, h);
        }
        return s.maxX > s.minX && s.maxY > s.minY && s.maxX > 0 && s.maxY > 0 && s.minX < w && s.minY < h;
    }

    /**
     * Where what they wear is put: over the name, the hearts and the mark of a
     * mod user, whichever of them are there. Those stand upright on the screen,
     * so it is measured along what is up for the camera.
     */
    private void overName(Seen s, Entity view, double cy, float pt, int w, int h) {
        double up = Math.max(0.04, Hearts.reach(s.p, view));
        if (ModSignal.marked(s.p, view)) {
            up = Math.max(up, ModSignal.over(up > 0.04) + 0.02);
        }
        double y = PlayerEsp.nameTop(s.p, pt) - cy;
        double[] at = clip[0];
        toClip(model, proj, s.x + model[1] * up, y + model[5] * up, s.z + model[9] * up, at);
        if (at[3] < NEAR) {
            s.tagX = (s.minX + s.maxX) / 2f;
            s.tagY = s.minY - (s.maxY - s.minY) * 0.35f;
            return;
        }
        s.tagX = (float) ((at[0] / at[3] + 1) / 2 * w);
        s.tagY = (float) ((1 - at[1] / at[3]) / 2 * h);
    }

    private static void include(Seen s, double[] a, double[] b, double t, int w, int h) {
        double cw = a[3] + (b[3] - a[3]) * t;
        float x = (float) (((a[0] + (b[0] - a[0]) * t) / cw + 1) / 2 * w);
        float y = (float) ((1 - (a[1] + (b[1] - a[1]) * t) / cw) / 2 * h);
        s.minX = Math.min(s.minX, x);
        s.minY = Math.min(s.minY, y);
        s.maxX = Math.max(s.maxX, x);
        s.maxY = Math.max(s.maxY, y);
    }

    /** A point seen from the camera, put through both matrices (column by column, as GL has them). */
    static void toClip(float[] m, float[] p, double x, double y, double z, double[] out) {
        double ex = m[0] * x + m[4] * y + m[8] * z + m[12];
        double ey = m[1] * x + m[5] * y + m[9] * z + m[13];
        double ez = m[2] * x + m[6] * y + m[10] * z + m[14];
        double ew = m[3] * x + m[7] * y + m[11] * z + m[15];
        for (int i = 0; i < 4; i++) {
            out[i] = p[i] * ex + p[4 + i] * ey + p[8 + i] * ez + p[12 + i] * ew;
        }
    }

    private void drawFlat(Minecraft mc, boolean box, boolean corners, boolean fill, boolean health) {
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0, mc.displayWidth, mc.displayHeight, 0, -1, 1);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        begin();

        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        for (Seen s : seen) {
            if (!s.onScreen || s.shown == 0f) {
                continue;
            }
            float x1 = Math.round(s.minX), y1 = Math.round(s.minY), x2 = Math.round(s.maxX), y2 = Math.round(s.maxY);
            if (box && fill) {
                rect(wr, x1, y1, x2, y2, s.fill(), alpha(s.clearFill < 0 ? 55 : 255 * s.clearFill, s.shown));
            }
            if (box) {
                // Black under, colour over: a thin line of one colour drowns in a wall of it.
                int type = Marks.live.get(s.mark, Marks.N.TYPE), line = Math.max(1, Math.round(2 * s.wide));
                frame(wr, x1, y1, x2, y2, corners, line, 1, type, ThemeKey.ESP_EDGE.get(), alpha(170 * s.clear, s.shown));
                frame(wr, x1, y1, x2, y2, corners, line, 0, type, s.color, alpha(255 * s.clear, s.shown));
            }
            if (health) {
                float max = Math.max(1f, s.p.getMaxHealth());
                float part = Math.max(0f, Math.min(1f, s.p.getHealth() / max));
                float hx = x1 - 7;
                rect(wr, hx - 1, y1 - 1, hx + 3, y2 + 1, ThemeKey.ESP_EDGE.get(), 170);
                int c = part > 0.5f ? ThemeKey.HEALTH_HIGH.get() : (part > 0.25f ? ThemeKey.HEALTH_HALF.get() : ThemeKey.HEALTH_LOW.get());
                rect(wr, hx, y2 - (y2 - y1) * part, hx + 2, y2, c, 255);
            }
        }
        Tessellator.getInstance().draw();

        end();
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.popMatrix();
    }

    private static void frame(WorldRenderer wr, float x1, float y1, float x2, float y2, boolean corners,
                              int line, int grow, int type, int c, int a) {
        x1 -= grow;
        y1 -= grow;
        x2 += grow;
        y2 += grow;
        int t = line + grow * 2;
        if (type != Marks.WHOLE) {
            // Dots are as long as they are thick, dashes three times that.
            float w = (x2 - x1) * 0.25f, h = (y2 - y1) * 0.25f;
            for (int i = 0; i < 4; i++) {
                boolean second = i % 2 == 1, upright = i > 1;
                float at = upright ? second ? x2 - t : x1 : second ? y2 - t : y1;
                float from = upright ? y1 : x1, to = upright ? y2 : x2, part = upright ? h : w;
                if (corners) {
                    dashes(wr, upright, at, from, from + part, line, grow, type, c, a);
                    dashes(wr, upright, at, to - part, to, line, grow, type, c, a);
                } else {
                    dashes(wr, upright, at, from, to, line, grow, type, c, a);
                }
            }
            return;
        }
        if (!corners) {
            rect(wr, x1, y1, x2, y1 + t, c, a);
            rect(wr, x1, y2 - t, x2, y2, c, a);
            rect(wr, x1, y1 + t, x1 + t, y2 - t, c, a);
            rect(wr, x2 - t, y1 + t, x2, y2 - t, c, a);
            return;
        }
        float w = (x2 - x1) * 0.25f, h = (y2 - y1) * 0.25f;
        for (int i = 0; i < 4; i++) {
            boolean right = i % 2 == 1, low = i > 1;
            rect(wr, right ? x2 - w : x1, low ? y2 - t : y1, right ? x2 : x1 + w, low ? y2 : y1 + t, c, a);
            rect(wr, right ? x2 - t : x1, low ? y2 - h : y1, right ? x2 : x1 + t, low ? y2 : y1 + h, c, a);
        }
    }

    private static int alpha(float usual, float shown) {
        return Math.round(Math.min(255f, usual) * shown);
    }

    /** One side, from an end to the other, with a mark at both ends. */
    private static void dashes(WorldRenderer wr, boolean upright, float at, float from, float to, int line, int grow, int type, int c, int a) {
        float t = line + grow * 2, one = line * (type == Marks.DOTS ? 1f : 3f);
        float room = to - from - 2 * grow - one;
        int n = Math.max(1, Math.round(room / (one + Math.max(3f, line * 2f))));
        for (int i = 0; i <= n; i++) {
            float s = from + room * i / n, e = Math.min(to, s + one + 2 * grow);
            if (upright) {
                rect(wr, at, s, at + t, e, c, a);
            } else {
                rect(wr, s, at, e, at + t, c, a);
            }
        }
    }

    private static void rect(WorldRenderer wr, float x1, float y1, float x2, float y2, int c, int a) {
        v(wr, x1, y1, 0, c, a);
        v(wr, x1, y2, 0, c, a);
        v(wr, x2, y2, 0, c, a);
        v(wr, x2, y1, 0, c, a);
    }

    static void v(WorldRenderer wr, double x, double y, double z, int c, int a) {
        wr.pos(x, y, z).color((c >> 16) & 255, (c >> 8) & 255, c & 255, a).endVertex();
    }

    // ------------------------------------------------------------ lines in the world

    private void drawLines(Entity view, float pt, boolean boxes, boolean fill, boolean tracers) {
        Vec3 look = view.getLook(pt);
        double sx = look.xCoord * 0.5, sy = view.getEyeHeight() + look.yCoord * 0.5, sz = look.zCoord * 0.5;
        int line = ThemeKey.ESP_LINE.get();
        boolean ownLine = tracers && Marks.live.own(Mark.PLAYER_LINE);
        StrokesGl gl = null;
        for (Seen s : seen) {
            boolean own = boxes && Marks.live.own(s.mark);
            if (!own && !ownLine) {
                continue;
            }
            gl = gl == null ? new StrokesGl() : gl;
            if (own) {
                AxisAlignedBB b = around(s);
                if (fill) {
                    gl.pen.faces(s.mark, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, s.fill < 0 || s.called ? s.plain : s.fill,
                            Marks.live.fill(s.mark, 55 / 255f), 63);
                }
                gl.pen.box(s.mark, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, s.plain, 230 / 255.0, 2.5, 0);
            }
            if (ownLine) {
                gl.pen.line(Mark.PLAYER_LINE, sx, sy, sz, s.x, s.y + s.p.height / 2.0, s.z, s.or(line), 40 / 255.0, 210 / 255.0, 1.5);
            }
        }
        if (gl != null) {
            gl.flush();
        }
        begin();
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        if (boxes && fill) {
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            for (Seen s : seen) {
                if (!Marks.live.own(s.mark)) {
                    BlockEsp.fillBox(wr, around(s), s.fill(), 55);
                }
            }
            Tessellator.getInstance().draw();
        }
        if (boxes) {
            GL11.glLineWidth(2.5f);
            wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
            for (Seen s : seen) {
                if (!Marks.live.own(s.mark)) {
                    BlockEsp.outlineBox(wr, around(s), s.color, 230);
                }
            }
            Tessellator.getInstance().draw();
        }
        if (tracers && !ownLine) {
            GL11.glLineWidth(1.5f);
            wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
            for (Seen s : seen) {
                v(wr, sx, sy, sz, s.or(line), 40);
                v(wr, s.x, s.y + s.p.height / 2.0, s.z, s.or(line), 210);
            }
            Tessellator.getInstance().draw();
        }
        GL11.glLineWidth(1f);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        end();
    }

    private static AxisAlignedBB around(Seen s) {
        double half = s.p.width / 2.0;
        return new AxisAlignedBB(s.x - half, s.y, s.z - half, s.x + half, s.y + s.p.height, s.z + half);
    }

    /** Plain colours, seen through everything. */
    static void begin() {
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.disableAlpha();
        GlStateManager.disableFog();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
    }

    static void end() {
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.enableAlpha();
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    // ------------------------------------------------------------ on top of it all

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post event) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        Minecraft mc = Minecraft.getMinecraft();
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || seen.isEmpty() || cfg == null
                || !cfg.espAddonEnabled || mc.thePlayer == null || mc.gameSettings.showDebugInfo) {
            return;
        }
        if (cfg.espArrows) {
            drawArrows(mc, event.resolution, event.partialTicks);
        }
        if (cfg.espArmor) {
            drawArmor(mc, event.resolution.getScaleFactor());
        }
    }

    /** Round the crosshair, pointing at everyone who is not in the picture. */
    private void drawArrows(Minecraft mc, ScaledResolution res, float pt) {
        Entity view = MassiveOsFreakyAddons.renderViewer();
        float yaw = view.prevRotationYaw + (view.rotationYaw - view.prevRotationYaw) * pt;
        float cx = res.getScaledWidth() / 2f, cy = res.getScaledHeight() / 2f;
        float radius = Math.min(res.getScaledWidth(), res.getScaledHeight()) * 0.18f + 20f;
        FontRenderer fr = mc.fontRendererObj;
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        int arrow = ThemeKey.ESP_ARROW.get();
        float size = Marks.size(Mark.PLAYER_ARROW), past = 14 + (size - 1) * 7;
        for (Seen s : seen) {
            if (s.onScreen) {
                continue;
            }
            double rel = Math.toRadians(Math.toDegrees(Math.atan2(s.z, s.x)) - 90.0 - yaw);
            float sin = (float) Math.sin(rel), cos = (float) Math.cos(rel);
            int a = (int) (Math.min(1f, Marks.live.part(Mark.PLAYER_ARROW, Marks.N.OPACITY)) * 255 * Math.max(0.4, 1.0 - s.dist / 100.0));
            int c = s.or(arrow);

            GlStateManager.pushMatrix();
            GlStateManager.translate(cx + sin * radius, cy - cos * radius, 0);
            GlStateManager.rotate((float) Math.toDegrees(rel), 0, 0, 1);
            GlStateManager.scale(size, size, 1f);
            begin();
            wr.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_COLOR);
            v(wr, 0, -8.5, 0, 0, a / 2);
            v(wr, -7, 5.7, 0, 0, a / 2);
            v(wr, 7, 5.7, 0, 0, a / 2);
            v(wr, 0, -7, 0, c, a);
            v(wr, -5.6, 4.2, 0, c, a);
            v(wr, 0, 1.8, 0, c, a);
            v(wr, 0, -7, 0, c, a);
            v(wr, 0, 1.8, 0, c, a);
            v(wr, 5.6, 4.2, 0, c, a);
            Tessellator.getInstance().draw();
            end();
            GlStateManager.popMatrix();

            String d = Math.round(s.dist) + "m";
            GlStateManager.pushMatrix();
            GlStateManager.translate(cx + sin * (radius + past), cy - cos * (radius + past), 0);
            GlStateManager.scale(0.75f, 0.75f, 1f);
            GlStateManager.enableBlend();
            fr.drawStringWithShadow(d, -fr.getStringWidth(d) / 2f, -4, a << 24 | ThemeKey.ESP_DISTANCE.get());
            GlStateManager.popMatrix();
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** What the nearest are wearing and holding, over their heads. */
    private void drawArmor(Minecraft mc, int factor) {
        List<Seen> near = new ArrayList<Seen>();
        for (Seen s : seen) {
            if (s.onScreen && s.dist <= ARMOR_RANGE) {
                near.add(s);
            }
        }
        Collections.sort(near, new Comparator<Seen>() {
            @Override
            public int compare(Seen a, Seen b) {
                return Double.compare(b.dist, a.dist); // the nearest last, on top
            }
        });
        RenderItem ri = mc.getRenderItem();
        for (int n = Math.max(0, near.size() - MAX_ARMOR); n < near.size(); n++) {
            Seen s = near.get(n);
            List<ItemStack> items = new ArrayList<ItemStack>(5);
            for (int i = 3; i >= 0; i--) {
                if (s.p.getCurrentArmor(i) != null) {
                    items.add(s.p.getCurrentArmor(i));
                }
            }
            if (s.p.getHeldItem() != null) {
                items.add(s.p.getHeldItem());
            }
            if (items.isEmpty()) {
                continue;
            }
            float scale = (float) Math.max(0.55, Math.min(0.85, 1.1 - s.dist / 40.0));
            GlStateManager.pushMatrix();
            GlStateManager.translate(s.tagX / factor, s.tagY / factor - 2, 0);
            GlStateManager.scale(scale, scale, 1f);
            GlStateManager.enableRescaleNormal();
            RenderHelper.enableGUIStandardItemLighting();
            int x = -items.size() * 17 / 2;
            for (ItemStack st : items) {
                try {
                    ri.renderItemAndEffectIntoGUI(st, x, -16);
                    ri.renderItemOverlays(mc.fontRendererObj, st, x, -16);
                } catch (Throwable ignored) {
                    // A server's own item with no picture. The rest still have one.
                }
                x += 17;
            }
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
            GlStateManager.disableLighting();
            GlStateManager.popMatrix();
        }
        GlStateManager.enableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    public static String bandeTag(EntityPlayer target) {
        try {
            net.minecraft.world.World w = target.worldObj;
            if (w == null) return null;
            String best = null;
            double bestH = 1.3 * 1.3;
            for (Object o : w.loadedEntityList) {
                if (!(o instanceof EntityArmorStand)) continue;
                Entity e = (Entity) o;
                if (!e.hasCustomName()) continue;
                double dx = e.posX - target.posX;
                double dz = e.posZ - target.posZ;
                double h = dx * dx + dz * dz;
                if (h > bestH || Math.abs(e.posY - target.posY) > 3.0) continue;
                String raw = EnumChatFormatting.getTextWithoutFormattingCodes(e.getCustomNameTag()).trim();
                if (!raw.isEmpty()) {
                    bestH = h;
                    best = raw;
                }
            }
            return best;
        } catch (Throwable e) {
            return null;
        }
    }
}
