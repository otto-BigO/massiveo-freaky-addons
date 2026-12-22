package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.client.renderer.entity.layers.LayerBipedArmor;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.EnumAction;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The part of the player ESP that has the player's own shape: the figure seen
 * through a wall, the outline and the glow.
 *
 * All of it is the player's model put through once more after the world, with
 * nothing but plain GL: no shaders and no buffers of its own, which is what
 * LabyMod and OptiFine fight over.
 *
 * An outline is a line round the OUTSIDE of somebody. Drawing the model as
 * lines gives every edge of every box in it, so the inside is blocked off
 * first: the whole body is written into the depth buffer as being right at the
 * lens, and lines drawn a hair behind that only come out where the body is not.
 * Each ring also writes its own depth, so a pixel is only ever painted once by
 * it, and lines that cross do not show as spots. A glow is the same thing with
 * a lot of thin rings on top of each other.
 */
final class EspModels {

    private static final int RINGS = 7;
    /** How far from the lens the widest ring lies. Nothing in the world is nearer than about 0.5. */
    private static final double RING_DEPTH = 0.09;

    private static final float[] PROJ = new float[16], VIEW = new float[16];
    private static final FloatBuffer BUFFER = BufferUtils.createFloatBuffer(16);
    /** The pressing in {@link #hidden}, filled in each time instead of made anew. */
    private static final float[] PRESS = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};
    private static float widest = 0f;
    private static LayerBipedArmor armour;
    private static RendererLivingEntity<?> armourOf;
    private static boolean armourBroken;
    /** Every figure on its own, as it was before {@link EspCrowd}. Only for measuring the one against the other. */
    static boolean oneByOne;

    private EspModels() {
    }

    // ------------------------------------------------------------- what the ESP asks for

    /**
     * @param skin    show the figure where a wall hides it
     * @param outline a line round it
     * @param fill    and colour inside the line
     * @param glow    a glow round it
     * @param glowRgb the colour of the glow, or -1 for the colour of the player
     */
    static void draw(Minecraft mc, List<Esp.Seen> seen, float pt, boolean skin, boolean outline, boolean fill,
                     boolean glow, int glowRgb) {
        RenderManager rm = mc.getRenderManager();
        List<Esp.Seen> far = new ArrayList<Esp.Seen>();
        for (Esp.Seen s : seen) {
            if (s.onScreen && s.shown > 0f && modelOf(rm, s.p) != null) {
                far.add(s);
            }
        }
        if (far.isEmpty()) {
            return;
        }
        // The furthest first: somebody seen through a wall must not end up in
        // front of somebody standing before it.
        Collections.sort(far, new Comparator<Esp.Seen>() {
            @Override
            public int compare(Esp.Seen a, Esp.Seen b) {
                return Double.compare(b.dist, a.dist);
            }
        });
        int matrices = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
        try {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableLighting();
            GlStateManager.disableFog();
            GlStateManager.disableCull();
            GlStateManager.enableDepth();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.depthMask(true);
            if (skin) {
                matrix(GL11.GL_PROJECTION_MATRIX, PROJ);
                matrix(GL11.GL_MODELVIEW_MATRIX, VIEW);
                boolean done = !oneByOne && EspCrowd.draw(mc, rm, far, pt, PROJ, VIEW);
                for (int i = far.size() - 1; i >= 0 && !done; i--) {
                    ModelBiped m = modelOf(rm, far.get(i).p);
                    GlStateManager.enableTexture2D();
                    GlStateManager.enableAlpha(); // see-through pixels in the skin must not count
                    GlStateManager.color(1f, 1f, 1f, 1f);
                    GlStateManager.depthFunc(GL11.GL_GREATER);
                    if (!inTheOpen(mc, far.get(i).p, pt)) {
                        hidden(mc, m, far.get(i), pt);
                    }
                    GL11.glDepthRange(1.0, 1.0);
                    GlStateManager.colorMask(false, false, false, false);
                    figure(mc, m, far.get(i), pt, true);
                    GlStateManager.colorMask(true, true, true, true);
                    GL11.glDepthRange(0.0, 1.0);
                }
            }
            if (outline || glow) {
                silhouettes(mc, rm, far, pt, outline, fill, glowRgb);
            }
        } finally {
            while (GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH) > matrices) {
                GlStateManager.popMatrix();
            }
            GL11.glDepthRange(0.0, 1.0);
            GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, GL11.GL_FILL);
            GL11.glDisable(GL11.GL_LINE_SMOOTH);
            GL11.glDisable(GL11.GL_POINT_SMOOTH);
            GL11.glLineWidth(1f);
            GL11.glPointSize(1f);
            GlStateManager.colorMask(true, true, true, true);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.depthMask(true);
            GlStateManager.enableTexture2D();
            GlStateManager.enableCull();
            GlStateManager.disableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.disableRescaleNormal();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }

    // ------------------------------------------------------------- the figure

    /** How far in front of the middle of somebody a thing has to be to count as hiding them. */
    private static final double BEFORE = 0.6;
    /** How flat the figure is pressed. */
    private static final double FLAT = 0.35;

    /**
     * What a wall is hiding, armour and all, and nothing of what can be seen
     * already: painting over that took the armour and the sword off everybody.
     *
     * The figure is drawn flattened, a little nearer than it is, and with near
     * and far swapped. What is further off than the wall then passes, so only
     * the hidden part is drawn, and of that the nearest side ends on top. The
     * nearest player goes first and is then marked as being as far off as can
     * be, so that nobody behind is painted over them.
     */
    private static void hidden(Minecraft mc, ModelBiped m, Esp.Seen s, float pt) {
        if (!press(s)) {
            return;
        }
        try {
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            BUFFER.clear();
            BUFFER.put(PROJ).flip();
            GlStateManager.multMatrix(BUFFER);
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            figure(mc, m, s, pt, true);
        } finally {
            unpress();
        }
    }

    /** Puts only the pressing on as the projection, or false for somebody too near. {@link #unpress} takes it off. */
    static boolean press(Esp.Seen s) {
        // Depth is a + b / distance. Both are read out of the matrix, where the bobbing of the view is mixed in.
        double n = PROJ[3] * PROJ[3] + PROJ[7] * PROJ[7] + PROJ[11] * PROJ[11];
        double a = (PROJ[2] * PROJ[3] + PROJ[6] * PROJ[7] + PROJ[10] * PROJ[11]) / n, b = PROJ[14] - a * PROJ[15];
        double far = PROJ[15];
        for (int k = 0; k < 3; k++) {
            far += PROJ[3 + 4 * k] * (VIEW[k] * s.x + VIEW[4 + k] * (s.y + 0.9) + VIEW[8 + k] * s.z + VIEW[12 + k]);
        }
        if (far < 0.3) {
            return false;
        }
        double middle = a + b / far, shown = a + b / Math.max(far - BEFORE, far * 0.3);

        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        BUFFER.clear();
        PRESS[10] = (float) -FLAT;
        PRESS[14] = (float) (shown + FLAT * middle);
        BUFFER.put(PRESS);
        BUFFER.flip();
        GlStateManager.multMatrix(BUFFER);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        return true;
    }

    static void unpress() {
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    }

    private static void matrix(int which, float[] into) {
        BUFFER.clear();
        GL11.glGetFloat(which, BUFFER);
        BUFFER.get(into);
    }

    /** How many ticks an answer from {@link #inTheOpen} is kept: looking costs up to 8 rays a player. */
    private static final int OPEN_TICKS = 3;
    /** Per player: the tick it was looked at, and what {@link #sight} made of it. */
    private static final Map<Integer, int[]> OPEN = new HashMap<Integer, int[]>();

    /**
     * Whether there is nothing at all between the eye and somebody. Then the
     * game's own drawing is left alone. Kept for a few ticks: tracing rays
     * every frame for everybody around cost a good part of the frame rate.
     */
    private static boolean inTheOpen(Minecraft mc, EntityPlayer p, float pt) {
        return sight(mc, p, pt) == EspCrowd.OPEN;
    }

    /** New looks allowed this frame. In a crowd they are spread out, so no single frame gets them all. */
    static final int LOOKS = 24;
    static int looksLeft = LOOKS;

    /** Whether the walls hide all of somebody, some of them or nothing. */
    static int sight(Minecraft mc, EntityPlayer p, float pt) {
        Entity view = mc.getRenderViewEntity();
        if (view == null || mc.gameSettings.thirdPersonView != 0) {
            return EspCrowd.PARTLY;
        }
        int now = (int) mc.theWorld.getTotalWorldTime();
        int[] known = OPEN.get(p.getEntityId());
        if (known != null && now - known[0] >= 0 && (now - known[0] < OPEN_TICKS
                || looksLeft <= 0 && now - known[0] < OPEN_TICKS * 3)) {
            return known[1];
        }
        looksLeft--;
        if (known == null) {
            if (OPEN.size() > 512) {
                OPEN.clear();
            }
            known = new int[2];
            OPEN.put(p.getEntityId(), known);
        }
        known[0] = now;
        known[1] = looked(mc, view, p, pt);
        return known[1];
    }

    private static int looked(Minecraft mc, Entity view, EntityPlayer p, float pt) {
        Vec3 eye = view.getPositionEyes(pt);
        double x = p.lastTickPosX + (p.posX - p.lastTickPosX) * pt, y = p.lastTickPosY + (p.posY - p.lastTickPosY) * pt;
        double z = p.lastTickPosZ + (p.posZ - p.lastTickPosZ) * pt;
        // The middle of the body first: that is the one most often hidden, and one hit is enough.
        boolean hid = mc.theWorld.rayTraceBlocks(eye, new Vec3(x, y + 1.0, z), false, true, false) != null;
        for (double up = 0.1; up < 2.0; up += 0.85) {
            for (int side = 0; side < 4; side++) {
                Vec3 at = new Vec3(x + (side % 2 == 0 ? -0.45 : 0.45), y + up, z + (side < 2 ? -0.45 : 0.45));
                if (mc.theWorld.rayTraceBlocks(eye, at, false, true, false) != null != hid) {
                    return EspCrowd.PARTLY;
                }
            }
        }
        return hid ? EspCrowd.HIDDEN : EspCrowd.OPEN;
    }

    /** The body and the armour on it, in their own colours or as a bare shape. */
    private static void figure(Minecraft mc, ModelBiped m, Esp.Seen s, float pt, boolean textured) {
        if (textured && s.p instanceof AbstractClientPlayer) {
            mc.getTextureManager().bindTexture(((AbstractClientPlayer) s.p).getLocationSkin());
        }
        drawModel(m, s, pt, textured);
        if (armourBroken) {
            return;
        }
        try {
            for (int slot = 4; slot >= 1; slot--) {
                ItemStack worn = s.p.getCurrentArmor(slot - 1);
                if (worn == null || !(worn.getItem() instanceof ItemArmor)) {
                    continue;
                }
                LayerBipedArmor layer = armour(mc.getRenderManager(), s.p);
                ModelBiped a = layer.getArmorModel(slot);
                a.setInvisible(false);
                a.bipedHead.showModel = a.bipedHeadwear.showModel = slot == 4;
                a.bipedBody.showModel = slot == 2 || slot == 3;
                a.bipedRightArm.showModel = a.bipedLeftArm.showModel = slot == 3;
                a.bipedRightLeg.showModel = a.bipedLeftLeg.showModel = slot <= 2;
                if (!textured) {
                    drawModel(a, s, pt, false);
                    continue;
                }
                mc.getTextureManager().bindTexture(layer.getArmorResource(s.p, worn, slot, null));
                int dyed = ((ItemArmor) worn.getItem()).getColor(worn);
                if (dyed != -1) {
                    GlStateManager.color((dyed >> 16 & 255) / 255f, (dyed >> 8 & 255) / 255f, (dyed & 255) / 255f, 1f);
                }
                drawModel(a, s, pt, false);
                GlStateManager.color(1f, 1f, 1f, 1f);
            }
        } catch (RuntimeException e) {
            // Somebody else's armour that will not be drawn like this: the body is enough.
            armourBroken = true;
            System.err.println("[CelleScanner] ESP armour switched off: " + e);
        }
    }

    static LayerBipedArmor armour(RenderManager rm, EntityPlayer p) {
        RendererLivingEntity<?> r = (RendererLivingEntity<?>) (Render<?>) rm.getEntityRenderObject(p);
        if (armour == null || armourOf != r) {
            armour = new CustomArmorLayer(r); // the armour skins too, as on the player itself
            armourOf = r;
        }
        return armour;
    }

    // ------------------------------------------------------------- outline and glow

    private static void silhouettes(Minecraft mc, RenderManager rm, List<Esp.Seen> far, float pt, boolean outline,
                                    boolean fill, int glowRgb) {
        if (widest == 0f) {
            // Some cards draw a line 64 wide, some no more than 8.
            BUFFER.clear();
            GL11.glGetFloat(GL11.GL_LINE_WIDTH_RANGE, BUFFER);
            widest = Math.max(1f, BUFFER.get(1));
        }
        BUFFER.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, BUFFER);
        BUFFER.get(PROJ);

        GlStateManager.disableTexture2D();
        GlStateManager.disableAlpha();
        GlStateManager.depthFunc(GL11.GL_LESS);
        GL11.glDepthRange(0.0, 0.0);
        if (!oneByOne) {
            matrix(GL11.GL_MODELVIEW_MATRIX, VIEW);
            if (EspLines.draw(mc, rm, far, pt, PROJ, VIEW, outline, fill, glowRgb, RINGS, RING_DEPTH, widest)) {
                return;
            }
            GL11.glDepthRange(0.0, 0.0);
        }
        boolean colour = outline && fill;
        for (Esp.Seen s : far) {
            if (colour) {
                paint(s.fill(), (s.clearFill < 0 ? 0.35f : s.clearFill) * s.shown);
            } else {
                GlStateManager.colorMask(false, false, false, false);
            }
            figure(mc, modelOf(rm, s.p), s, pt, false);
            GlStateManager.colorMask(true, true, true, true);
        }
        if (outline) {
            for (Esp.Seen s : far) {
                paint(s.color, Math.min(1f, s.clear) * s.shown);
                ring(mc, rm, s, pt, Math.max(1f, (s.maxY - s.minY > 250 ? 6f : 4f) * s.wide), 0.01, true);
            }
            return;
        }
        for (int k = 0; k < RINGS; k++) {
            for (Esp.Seen s : far) {
                float wide = Math.max(3f, Math.max(6f, Math.min(36f, (s.maxY - s.minY) * 0.1f)) * s.wide);
                paint(s.or(glowRgb), Math.min(1f, (k == RINGS - 1 ? 0.9f : 0.05f + 0.035f * k) * s.clear) * s.shown);
                ring(mc, rm, s, pt, 2f + (wide - 2f) * (RINGS - 1 - k) / (RINGS - 1), RING_DEPTH - 0.01 * k, false);
            }
        }
    }

    static void paint(int rgb, float alpha) {
        GlStateManager.color((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static void ring(Minecraft mc, RenderManager rm, Esp.Seen s, float pt, float width, double depth, boolean smooth) {
        GL11.glDepthRange(depth, depth);
        ModelBiped m = modelOf(rm, s.p);
        if (width <= widest) {
            lines(mc, m, s, pt, width, smooth, true);
            return;
        }
        // Wider than the card can draw: the widest it can, moved round in a circle,
        // which rounds the corners off by itself.
        float r = (width - widest) / 2f;
        // Four steps close up as long as they lie less than a line apart; else eight.
        int steps = r * 1.42f < widest ? 4 : 8;
        for (int i = 0; i < steps; i++) {
            double a = 2 * Math.PI * i / steps + (steps == 4 ? Math.PI / 4 : 0);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.pushMatrix();
            GlStateManager.loadIdentity();
            GlStateManager.translate(2.0 * r * Math.cos(a) / mc.displayWidth, 2.0 * r * Math.sin(a) / mc.displayHeight, 0.0);
            BUFFER.clear();
            BUFFER.put(PROJ).flip();
            GlStateManager.multMatrix(BUFFER);
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            lines(mc, m, s, pt, widest, smooth, false);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        }
    }

    /** Every edge as a line, and with {@code dots} every corner as a round dot so that the lines meet. */
    private static void lines(Minecraft mc, ModelBiped m, Esp.Seen s, float pt, float width, boolean smooth,
                              boolean dots) {
        GL11.glPointSize(width);
        GL11.glLineWidth(width);
        if (dots) {
            GL11.glEnable(GL11.GL_POINT_SMOOTH);
            GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, GL11.GL_POINT);
            figure(mc, m, s, pt, false);
            GL11.glDisable(GL11.GL_POINT_SMOOTH);
        }
        if (smooth) {
            GL11.glEnable(GL11.GL_LINE_SMOOTH);
        }
        GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, GL11.GL_LINE);
        figure(mc, m, s, pt, false);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, GL11.GL_FILL);
    }

    // ------------------------------------------------------------- the model

    static ModelBiped modelOf(RenderManager rm, EntityPlayer p) {
        Render<EntityPlayer> r = rm.getEntityRenderObject(p);
        if (!(r instanceof RendererLivingEntity)) {
            return null;
        }
        ModelBase m = ((RendererLivingEntity<?>) r).getMainModel();
        return m instanceof ModelBiped ? (ModelBiped) m : null;
    }

    /** The turning and scaling the game does for a player, without its layers, names and state changes. */
    private static void drawModel(ModelBiped m, Esp.Seen s, float pt, boolean withItem) {
        EntityPlayer p = s.p;
        GlStateManager.pushMatrix();
        GlStateManager.translate(s.x, s.y - (p.isSneaking() ? 0.125 : 0.0), s.z);
        float yaw = turned(p.prevRenderYawOffset, p.renderYawOffset, pt);
        float head = turned(p.prevRotationYawHead, p.rotationYawHead, pt);
        float pitch = p.prevRotationPitch + (p.rotationPitch - p.prevRotationPitch) * pt;
        GlStateManager.rotate(180f - yaw, 0f, 1f, 0f);
        GlStateManager.enableRescaleNormal();
        GlStateManager.scale(-0.9375f, -0.9375f, 0.9375f);
        GlStateManager.translate(0f, -1.5078125f, 0f);
        float amount = Math.min(1f, p.prevLimbSwingAmount + (p.limbSwingAmount - p.prevLimbSwingAmount) * pt);
        float swing = p.limbSwing - p.limbSwingAmount * (1f - pt);
        ItemStack held = p.getHeldItem();
        stance(m, p, pt);
        m.setLivingAnimations(p, swing, amount, pt);
        m.render(p, swing, amount, p.ticksExisted + pt, head - yaw, pitch, 0.0625f);
        if (withItem && s.cape) {
            EspCape.draw(m, (AbstractClientPlayer) p, pt);
        }
        if (withItem && held != null && !itemBroken) {
            heldItem(m, p, held);
        }
        GlStateManager.popMatrix();
    }

    /** What somebody is doing, for the model to bend to. */
    static void stance(ModelBiped m, EntityPlayer p, float pt) {
        ItemStack held = p.getHeldItem();
        boolean using = held != null && p.getItemInUseCount() > 0;
        m.swingProgress = p.getSwingProgress(pt);
        m.isSneak = p.isSneaking();
        m.isRiding = p.isRiding();
        m.isChild = false;
        m.heldItemLeft = 0;
        m.heldItemRight = held == null ? 0 : (using && held.getItemUseAction() == EnumAction.BLOCK ? 3 : 1);
        m.aimedBow = using && held.getItemUseAction() == EnumAction.BOW;
    }

    private static boolean itemBroken;

    /**
     * What they hold, in the right hand, as the game's own held item layer puts
     * it there. The item drawing changes blending and culling on its way out, so
     * those are put back as the figure needs them.
     */
    private static void heldItem(ModelBiped m, EntityPlayer p, ItemStack held) {
        Minecraft mc = Minecraft.getMinecraft();
        // The glint on an enchanted sword sets the depth test back to the game's own.
        int depth = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean writes = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        GlStateManager.pushMatrix();
        try {
            m.postRenderArm(0.0625f);
            GlStateManager.translate(-0.0625f, 0.4375f, 0.0625f);
            ItemStack stack = p.fishEntity != null ? new ItemStack(net.minecraft.init.Items.fishing_rod, 0) : held;
            net.minecraft.item.Item item = stack.getItem();
            if (item instanceof net.minecraft.item.ItemBlock
                    && net.minecraft.block.Block.getBlockFromItem(item).getRenderType() == 2) {
                GlStateManager.translate(0f, 0.1875f, -0.3125f);
                GlStateManager.rotate(20f, 1f, 0f, 0f);
                GlStateManager.rotate(45f, 0f, 1f, 0f);
                GlStateManager.scale(-0.375f, -0.375f, 0.375f);
            }
            if (p.isSneaking()) {
                GlStateManager.translate(0f, 0.203125f, 0f);
            }
            mc.getItemRenderer().renderItem(p, stack,
                    net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType.THIRD_PERSON);
        } catch (RuntimeException e) {
            itemBroken = true; // an item somebody else draws their own way: the figure is enough
            System.err.println("[CelleScanner] ESP held item switched off: " + e);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.depthFunc(depth);
            GlStateManager.depthMask(writes);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.disableCull();
            GlStateManager.disableLighting();
            GlStateManager.enableAlpha();
            GlStateManager.color(1f, 1f, 1f, 1f);
            if (p instanceof AbstractClientPlayer) {
                mc.getTextureManager().bindTexture(((AbstractClientPlayer) p).getLocationSkin());
            }
        }
    }

    /**
     * A player as they stood when last seen, through walls, for the logout
     * markers of the Spiller Logger. Drawn in a sliver of the depth range right
     * at the lens: in front of the whole world, and still right about which of
     * its own parts is in front.
     *
     * @return false when it could not be drawn, and a box is wanted instead
     */
    static boolean drawStill(Minecraft mc, EntityPlayer p, double x, double y, double z, float pt) {
        ModelBiped m = modelOf(mc.getRenderManager(), p);
        if (m == null) {
            return false;
        }
        Esp.Seen s = new Esp.Seen();
        s.p = p;
        s.x = x;
        s.y = y;
        s.z = z;
        int matrices = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
        try {
            GlStateManager.enableDepth();
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.depthMask(true);
            GL11.glDepthRange(0.0, 0.02);
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.disableLighting();
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.color(1f, 1f, 1f, 1f);
            figure(mc, m, s, pt, true);
            return true;
        } finally {
            while (GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH) > matrices) {
                GlStateManager.popMatrix();
            }
            GL11.glDepthRange(0.0, 1.0);
            GlStateManager.disableTexture2D();
            GlStateManager.disableDepth();
            GlStateManager.depthMask(false);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.disableRescaleNormal();
            GlStateManager.enableCull();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }

    /**
     * A line round one player, through walls, for who Aim Assist is on. Last
     * thing drawn, because the outline uses the depth buffer as the ESP does.
     */
    static void outline(Minecraft mc, EntityPlayer p, double x, double y, double z, int rgb, float wide, float clear, float pt) {
        Esp.Seen s = new Esp.Seen();
        s.wide = wide;
        s.clear = clear;
        s.p = p;
        s.x = x;
        s.y = y;
        s.z = z;
        s.dist = Math.sqrt(x * x + y * y + z * z);
        s.color = rgb;
        s.onScreen = true;
        draw(mc, java.util.Collections.singletonList(s), pt, false, true, false, false, -1);
    }

    /** A player's figure in one see-through colour, for the kill effects. */
    static void drawGhost(EntityPlayer p, double x, double y, double z, float spin, float alpha, int tint, float pt) {
        Minecraft mc = Minecraft.getMinecraft();
        ModelBiped m = p == null || alpha <= 0.01f ? null : modelOf(mc.getRenderManager(), p);
        if (m == null) {
            return;
        }
        Esp.Seen s = new Esp.Seen();
        s.p = p;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x, y, z);
            GlStateManager.rotate(spin, 0f, 1f, 0f);
            GlStateManager.disableLighting();
            GlStateManager.disableCull();
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.003f);
            if (p instanceof AbstractClientPlayer) {
                mc.getTextureManager().bindTexture(((AbstractClientPlayer) p).getLocationSkin());
            }
            // How far away it is first, then the colour on the nearest side only,
            // so the back of the figure does not shine through the front.
            GlStateManager.colorMask(false, false, false, false);
            GlStateManager.depthMask(true);
            GlStateManager.color(1f, 1f, 1f, 1f);
            drawModel(m, s, pt, false);
            GlStateManager.colorMask(true, true, true, true);
            GlStateManager.depthFunc(GL11.GL_EQUAL);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, 1, 0);
            GlStateManager.color(((tint >> 16) & 255) / 255f, ((tint >> 8) & 255) / 255f, (tint & 255) / 255f, alpha);
            drawModel(m, s, pt, false);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.colorMask(true, true, true, true);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.disableBlend();
            GlStateManager.disableRescaleNormal();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }

    static float turned(float from, float to, float pt) {
        return from + pt * MathHelper.wrapAngleTo180_float(to - from);
    }
}
