package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The outline and the glow for a whole crowd at once, as {@link EspCrowd} does
 * the figures. What is drawn is as {@link EspModels} explains it: the bodies
 * blocked off first, and then rings of wide lines behind them.
 *
 * Each box is put down as its eight corners and nothing else. The sides, the
 * twelve edges and the dots are all drawn from those same corners, and every
 * ring from the same row, so a glow of seven rings costs no more to work out
 * than one. A box that lies inside a piece of armour cannot be seen from
 * outside and is left out. Players with the same colour and the same width of
 * line go in one call.
 */
final class EspLines {

    /** Under this many pixels tall the second skin layer sticks out less than a pixel. */
    private static final float SMALL = 120f;

    private static boolean broken;

    private EspLines() {
    }

    /** Everybody with one colour and one width of line. */
    private static final class Group {
        int colour, fill;
        int wide;
        /** How clear the line and the fill are. */
        float clear, clearFill, shown;
        float[] data = new float[8 * 4 * 16];
        int used;       // floats
        int first;      // first box in the long row
        int idle;

        int boxes() {
            return used / 32;
        }
    }

    private static final Map<Long, Group> GROUPS = new LinkedHashMap<Long, Group>();
    /** The same memory twice: written as numbers, handed to GL as bytes. */
    private static ByteBuffer bytes;
    private static FloatBuffer corners;
    private static IntBuffer sides, edges;

    /**
     * Expects the depth range at the very front and the depth test on LESS, and
     * leaves the line settings for the caller to put back.
     *
     * @param far  who to draw, the furthest first
     * @return false when this client will not have it, and the old way is wanted
     */
    static boolean draw(Minecraft mc, RenderManager rm, List<Esp.Seen> far, float pt, float[] proj, float[] view,
                        boolean outline, boolean fill, int glowRgb, int rings, double ringDepth, float widest) {
        if (broken) {
            return false;
        }
        try {
            crowd(mc, rm, far, pt, proj, view, outline, fill, glowRgb, rings, ringDepth, widest);
            return true;
        } catch (Throwable e) {
            broken = true;
            System.err.println("[CelleScanner] ESP crowd lines switched off: " + e);
            return false;
        }
    }

    private static void crowd(Minecraft mc, RenderManager rm, List<Esp.Seen> far, float pt, float[] proj, float[] view,
                              boolean outline, boolean fill, int glowRgb, int rings, double ringDepth, float widest) {
        for (java.util.Iterator<Group> it = GROUPS.values().iterator(); it.hasNext();) {
            Group g = it.next();
            g.idle = g.used == 0 ? g.idle + 1 : 0;
            g.used = 0;
            if (g.idle > 120) {
                it.remove();
            }
        }
        EspCrowd.eye(proj, view);
        for (Esp.Seen s : far) {
            float tall = s.maxY - s.minY;
            int wide = outline ? (tall > 250 ? 6 : 4) : Math.round(Math.max(6f, Math.min(36f, tall * 0.1f)));
            wide = Math.max(outline ? 1 : 3, Math.min(255, Math.round(wide * s.wide)));
            int colour = outline ? s.color : s.or(glowRgb);
            int clear = Math.round(Math.min(4f, s.clear) * s.shown * 60);
            // The fill is the same for all with the same colour who are the same to you.
            long key = (long) (s.mark == null ? 63 : s.mark.ordinal()) << 48 | (long) clear << 40 | (long) (s.shown == 1f ? 0 : 1) << 39 | (long) colour << 8 | wide;
            Group g = GROUPS.get(key);
            if (g == null) {
                g = new Group();
                g.colour = colour;
                g.wide = wide;
                g.shown = s.shown;
                GROUPS.put(key, g);
            }
            g.fill = s.fill();
            g.clear = s.clear;
            g.clearFill = (s.clearFill < 0 ? 0.35f : s.clearFill) * s.shown;
            put(rm, s, pt, g);
        }
        int boxes = 0;
        for (Group g : GROUPS.values()) {
            g.first = boxes;
            boxes += g.boxes();
        }
        if (boxes == 0) {
            return;
        }
        upload(boxes);

        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        if (OpenGlHelper.useVbo()) {
            OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, 0);
        }
        // With the kind of number named and the memory as bytes: the shorter call is
        // not there in LabyMod, which runs on LWJGL 3.
        GL11.glVertexPointer(4, GL11.GL_FLOAT, 16, bytes);
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        try {
            boolean paint = outline && fill;
            if (!paint) {
                GlStateManager.colorMask(false, false, false, false);
            }
            for (Group g : GROUPS.values()) {
                if (g.used > 0) {
                    EspModels.paint(g.fill, g.clearFill);
                    draw(GL11.GL_QUADS, sides, g);
                }
            }
            GlStateManager.colorMask(true, true, true, true);
            for (int k = 0; k < (outline ? 1 : rings); k++) {
                GL11.glDepthRange(outline ? 0.01 : ringDepth - 0.01 * k, outline ? 0.01 : ringDepth - 0.01 * k);
                float alpha = outline ? 1f : k == rings - 1 ? 0.9f : 0.05f + 0.035f * k;
                for (Group g : GROUPS.values()) {
                    if (g.used > 0) {
                        EspModels.paint(g.colour, Math.min(1f, alpha * g.clear) * g.shown);
                        ring(mc, g, outline ? g.wide : 2f + (g.wide - 2f) * (rings - 1 - k) / (rings - 1), widest, outline);
                    }
                }
            }
        } finally {
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
            GlStateManager.colorMask(true, true, true, true);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
        }
    }

    private static void draw(int what, IntBuffer order, Group g) {
        order.limit((g.first + g.boxes()) * 24).position(g.first * 24);
        GL11.glDrawElements(what, order);
        order.clear();
    }

    private static void ring(Minecraft mc, Group g, float width, float widest, boolean smooth) {
        if (width <= widest) {
            GL11.glPointSize(width);
            GL11.glEnable(GL11.GL_POINT_SMOOTH);
            GL11.glDrawArrays(GL11.GL_POINTS, g.first * 8, g.boxes() * 8);
            GL11.glDisable(GL11.GL_POINT_SMOOTH);
            lines(g, width, smooth);
            return;
        }
        // Wider than the card can draw: the widest it can, moved round in a circle.
        float r = (width - widest) / 2f;
        int steps = r * 1.42f < widest ? 4 : 8;
        for (int i = 0; i < steps; i++) {
            double a = 2 * Math.PI * i / steps + (steps == 4 ? Math.PI / 4 : 0);
            GlStateManager.pushMatrix();
            GlStateManager.translate(2.0 * r * Math.cos(a) / mc.displayWidth, 2.0 * r * Math.sin(a) / mc.displayHeight, 0.0);
            lines(g, widest, smooth);
            GlStateManager.popMatrix();
        }
    }

    private static void lines(Group g, float width, boolean smooth) {
        GL11.glLineWidth(width);
        if (smooth) {
            GL11.glEnable(GL11.GL_LINE_SMOOTH);
        }
        draw(GL11.GL_LINES, edges, g);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
    }

    private static void upload(int boxes) {
        if (corners == null || corners.capacity() < boxes * 32) {
            int room = boxes * 3 / 2 + 16;
            bytes = BufferUtils.createByteBuffer(room * 32 * 4);
            corners = bytes.asFloatBuffer();
            sides = BufferUtils.createIntBuffer(room * 24);
            edges = BufferUtils.createIntBuffer(room * 24);
            // Corner number: 1 for the far side in x, 2 in y, 4 in z.
            int[] side = {0, 2, 6, 4, 1, 3, 7, 5, 0, 1, 5, 4, 2, 3, 7, 6, 0, 1, 3, 2, 4, 5, 7, 6};
            int[] edge = {0, 1, 2, 3, 4, 5, 6, 7, 0, 2, 1, 3, 4, 6, 5, 7, 0, 4, 1, 5, 2, 6, 3, 7};
            for (int i = 0; i < room; i++) {
                for (int k = 0; k < 24; k++) {
                    sides.put(i * 8 + side[k]);
                    edges.put(i * 8 + edge[k]);
                }
            }
            sides.clear();
            edges.clear();
        }
        corners.clear();
        for (Group g : GROUPS.values()) {
            corners.put(g.data, 0, g.used);
        }
        corners.flip();
    }

    // ------------------------------------------------------------- one player

    private static void put(RenderManager rm, Esp.Seen s, float pt, Group g) {
        EntityPlayer p = s.p;
        ModelBiped m = EspModels.modelOf(rm, p);
        EspCrowd.pose(s, pt);
        boolean[] on = new boolean[5];
        ModelBiped posed = null;
        for (int slot = 4; slot >= 1; slot--) {
            ItemStack worn = p.getCurrentArmor(slot - 1);
            if (worn == null || !(worn.getItem() instanceof ItemArmor)) {
                continue;
            }
            on[slot] = true;
            ModelBiped a = EspModels.armour(rm, p).getArmorModel(slot);
            if (a != posed) {
                EspCrowd.bend(a, p, pt);
                posed = a;
            }
            if (slot == 4) {
                box(g, a.bipedHead);
                box(g, a.bipedHeadwear);
            }
            if (slot == 3 || slot == 2 && !on[3]) {
                box(g, a.bipedBody);
            }
            if (slot == 3) {
                box(g, a.bipedRightArm);
                box(g, a.bipedLeftArm);
            }
            // Boots are a whole leg in this model, and a thicker one than the leggings.
            if (slot == 1 || slot == 2 && !boots(p)) {
                box(g, a.bipedRightLeg);
                box(g, a.bipedLeftLeg);
            }
        }
        EspCrowd.bend(m, p, pt);
        ModelPlayer more = m instanceof ModelPlayer && s.maxY - s.minY >= SMALL ? (ModelPlayer) m : null;
        if (!on[4]) {
            box(g, m.bipedHead);
            if (p.isWearing(EnumPlayerModelParts.HAT)) {
                box(g, m.bipedHeadwear);
            }
        }
        if (!on[3] && !on[2]) {
            box(g, m.bipedBody);
            if (more != null && p.isWearing(EnumPlayerModelParts.JACKET)) {
                box(g, more.bipedBodyWear);
            }
        }
        if (!on[3]) {
            box(g, m.bipedRightArm);
            box(g, m.bipedLeftArm);
            if (more != null && p.isWearing(EnumPlayerModelParts.RIGHT_SLEEVE)) {
                box(g, more.bipedRightArmwear);
            }
            if (more != null && p.isWearing(EnumPlayerModelParts.LEFT_SLEEVE)) {
                box(g, more.bipedLeftArmwear);
            }
        }
        if (!on[2] && !on[1]) {
            box(g, m.bipedRightLeg);
            box(g, m.bipedLeftLeg);
            if (more != null && p.isWearing(EnumPlayerModelParts.RIGHT_PANTS_LEG)) {
                box(g, more.bipedRightLegwear);
            }
            if (more != null && p.isWearing(EnumPlayerModelParts.LEFT_PANTS_LEG)) {
                box(g, more.bipedLeftLegwear);
            }
        }
    }

    private static boolean boots(EntityPlayer p) {
        ItemStack worn = p.getCurrentArmor(0);
        return worn != null && worn.getItem() instanceof ItemArmor;
    }

    /** The two opposite corners of each box of a part: x y z, x y z. */
    private static final Map<ModelRenderer, float[]> BOXES = new IdentityHashMap<ModelRenderer, float[]>();

    private static void box(Group g, ModelRenderer r) {
        if (r.isHidden) {
            return;
        }
        float[] all = BOXES.get(r);
        if (all == null) {
            if (BOXES.size() > 256) {
                BOXES.clear();
            }
            all = boxesOf(r);
            BOXES.put(r, all);
        }
        float[] m = EspCrowd.placed(r);
        if (g.used + all.length / 6 * 32 > g.data.length) {
            g.data = java.util.Arrays.copyOf(g.data, g.data.length * 2 + all.length / 6 * 32);
        }
        float[] out = g.data;
        int o = g.used;
        for (int i = 0; i < all.length; i += 6) {
            for (int c = 0; c < 8; c++) {
                float x = all[i + 3 * (c & 1)], y = all[i + 1 + 3 * (c >> 1 & 1)], z = all[i + 2 + 3 * (c >> 2)];
                for (int row = 0; row < 4; row++) {
                    out[o++] = m[row] * x + m[4 + row] * y + m[8 + row] * z + m[12 + row];
                }
            }
        }
        g.used = o;
    }

    private static float[] boxesOf(ModelRenderer r) {
        float[] shape = EspCrowd.shapeOf(r); // 24 corners to a box, 5 numbers to a corner
        float[] out = new float[shape.length / 120 * 6];
        for (int b = 0; b < out.length / 6; b++) {
            for (int axis = 0; axis < 3; axis++) {
                float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
                for (int k = 0; k < 24; k++) {
                    float at = shape[b * 120 + k * 5 + axis];
                    low = Math.min(low, at);
                    high = Math.max(high, at);
                }
                out[b * 6 + axis] = low;
                out[b * 6 + 3 + axis] = high;
            }
        }
        return out;
    }
}
