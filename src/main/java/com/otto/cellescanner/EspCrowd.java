package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelBox;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.PositionTextureVertex;
import net.minecraft.client.model.TexturedQuad;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.layers.LayerBipedArmor;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The figures behind the walls, for a whole crowd at once.
 *
 * The game draws a player as some thirty small pieces, each with its own
 * turning and its own call to the graphics card, and every figure had to be
 * drawn twice. With two hundred players that is tens of thousands of calls a
 * frame, and it is the calls that cost, not the pixels. Here the corners are
 * worked out in Java, put in one long row, and drawn with one call for each
 * picture: one for each skin, and one for all the diamond chestplates together.
 *
 * Who is in front of whom is left to the depth buffer. Those a wall hides
 * completely need not be held against the world at all, so they get a part of
 * the depth range to themselves, nearer than anything in the world, and sort
 * themselves out in there. Only those who are half behind something are drawn
 * one at a time, pressed against the wall as {@link EspModels} explains.
 */
final class EspCrowd {

    /** Numbers to a corner: x y z w, u v, colour. */
    private static final int SIZE = 7;
    private static final float PX = 0.0625f;
    private static final int WHITE = 0xFFFFFFFF;
    /** Under this many pixels tall the second skin layer is less than a pixel thick and is left out. */
    private static final float SMALL = 36f;
    /** The part of the depth range that is ours. The world starts at about 0.9, and Aim Assist's line uses up to 0.09. */
    private static final double FRONT = 0.1, BACK = 0.5;

    static final int HIDDEN = 0, PARTLY = 1, OPEN = 2;

    private static boolean broken;

    private EspCrowd() {
    }

    /** All that shares one picture. Kept from frame to frame, so nothing is made anew. */
    private static final class Batch {
        ResourceLocation picture;
        int[] data = new int[24 * SIZE * 14];
        int used;        // ints
        int base;        // first corner in the long row
        int idle;

        void room(int more) {
            if (used + more > data.length) {
                data = java.util.Arrays.copyOf(data, Math.max(data.length * 2, used + more));
            }
        }
    }

    /** One stretch of one batch, belonging to one player. */
    private static final class Run {
        Batch of;
        int from, count;
    }

    private static final Map<ResourceLocation, Batch> CROWD = new LinkedHashMap<ResourceLocation, Batch>();
    private static final Map<ResourceLocation, Batch> OTHERS = new LinkedHashMap<ResourceLocation, Batch>();
    private static final List<Run> RUNS = new ArrayList<Run>();
    private static int runs;
    private static int[] state = new int[64], firstRun = new int[64], lastRun = new int[64];
    private static boolean[] stopsPartly = new boolean[64], stopsHidden = new boolean[64];

    private static ByteBuffer bytes;
    private static IntBuffer ints;

    private static final float[] EYE = new float[16], BODY = new float[16], PART = new float[16], HAND = new float[16];

    // ------------------------------------------------------------- the crowd

    /**
     * @param far  who to draw, the furthest first
     * @return false when this client will not have it, and the old way is wanted
     */
    static boolean draw(Minecraft mc, RenderManager rm, List<Esp.Seen> far, float pt, float[] proj, float[] view) {
        if (broken) {
            return false;
        }
        try {
            crowd(mc, rm, far, pt, proj, view);
            return true;
        } catch (Throwable e) {
            broken = true;
            System.err.println("[CelleScanner] ESP crowd drawing switched off: " + e);
            return false;
        } finally {
            for (int i = 0; i < runs; i++) {
                RUNS.get(i).of = null;
            }
            runs = 0;
        }
    }

    private static void crowd(Minecraft mc, RenderManager rm, List<Esp.Seen> far, float pt, float[] proj, float[] view) {
        int n = far.size();
        if (state.length < n) {
            int big = Math.max(n, state.length * 2);
            state = new int[big];
            firstRun = new int[big];
            lastRun = new int[big];
            stopsPartly = new boolean[big];
            stopsHidden = new boolean[big];
        }
        EspModels.looksLeft = EspModels.LOOKS;
        int hidden = 0, partly = 0;
        for (int i = 0; i < n; i++) {
            state[i] = EspModels.sight(mc, far.get(i).p, pt);
            hidden += state[i] == HIDDEN ? 1 : 0;
            partly += state[i] == PARTLY ? 1 : 0;
        }
        if (hidden + partly == 0) {
            return;
        }
        // Somebody in view only matters when there is a figure behind them that must not cover them.
        for (int i = 0; i < n; i++) {
            stopsPartly[i] = stopsHidden[i] = false;
            if (state[i] == HIDDEN) {
                continue;
            }
            Esp.Seen a = far.get(i);
            for (int k = 0; k < i && !(stopsPartly[i] && stopsHidden[i]); k++) {
                if (state[k] != OPEN && overlap(a, far.get(k))) {
                    stopsPartly[i] |= state[k] == PARTLY;
                    stopsHidden[i] |= state[k] == HIDDEN;
                }
            }
        }

        empty(CROWD);
        empty(OTHERS);
        eye(proj, view);
        for (int i = n - 1; i >= 0; i--) {
            firstRun[i] = runs;
            if (state[i] == HIDDEN || state[i] == PARTLY || stopsPartly[i] || stopsHidden[i]) {
                put(mc, rm, far.get(i), pt, state[i] == HIDDEN ? CROWD : OTHERS);
            }
            lastRun[i] = runs;
        }
        int total = line(OTHERS, line(CROWD, 0));
        if (total == 0) {
            return;
        }
        upload(total);

        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.color(1f, 1f, 1f, 1f);
        pointers();
        try {
            if (partly > 0) {
                GlStateManager.depthFunc(GL11.GL_GREATER);
                for (int i = n - 1; i >= 0; i--) {
                    if (state[i] == PARTLY && EspModels.press(far.get(i))) {
                        try {
                            player(mc, i);
                        } finally {
                            EspModels.unpress();
                        }
                    }
                    if (state[i] != HIDDEN && stopsPartly[i]) {
                        GL11.glDepthRange(1.0, 1.0);
                        GlStateManager.colorMask(false, false, false, false);
                        player(mc, i);
                        GlStateManager.colorMask(true, true, true, true);
                        GL11.glDepthRange(0.0, 1.0);
                    }
                }
            }
            if (hidden > 0) {
                GL11.glDepthRange(FRONT, BACK);
                GlStateManager.depthFunc(GL11.GL_LEQUAL);
                GlStateManager.colorMask(false, false, false, false);
                for (int i = 0; i < n; i++) {
                    if (stopsHidden[i]) {
                        player(mc, i);
                    }
                }
                GlStateManager.colorMask(true, true, true, true);
                for (Batch b : CROWD.values()) {
                    if (b.used > 0) {
                        bind(mc, b);
                        GL11.glDrawArrays(GL11.GL_QUADS, b.base, b.used / SIZE);
                    }
                }
            }
        } finally {
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
            GlStateManager.resetColor(); // the last corner's colour is left behind
            GlStateManager.color(1f, 1f, 1f, 1f);
            GlStateManager.colorMask(true, true, true, true);
            GL11.glDepthRange(0.0, 1.0);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
        }
    }

    /** Whether two could touch on the screen, with room for a sword held out to the side. */
    private static boolean overlap(Esp.Seen a, Esp.Seen b) {
        float room = 0.8f * ((a.maxX - a.minX) + (b.maxX - b.minX));
        return a.minX - room < b.maxX && b.minX - room < a.maxX && a.minY - room < b.maxY && b.minY - room < a.maxY;
    }

    private static void player(Minecraft mc, int i) {
        for (int r = firstRun[i]; r < lastRun[i]; r++) {
            Run run = RUNS.get(r);
            bind(mc, run.of);
            GL11.glDrawArrays(GL11.GL_QUADS, run.of.base + run.from, run.count);
        }
    }

    private static void bind(Minecraft mc, Batch b) {
        mc.getTextureManager().bindTexture(b.picture);
    }

    // ------------------------------------------------------------- one long row

    private static void empty(Map<ResourceLocation, Batch> all) {
        for (java.util.Iterator<Batch> it = all.values().iterator(); it.hasNext();) {
            Batch b = it.next();
            b.idle = b.used == 0 ? b.idle + 1 : 0;
            b.used = 0;
            if (b.idle > 600) {
                it.remove(); // a skin nobody has worn for a while
            }
        }
    }

    private static Batch batch(Map<ResourceLocation, Batch> all, ResourceLocation picture) {
        Batch b = all.get(picture);
        if (b == null) {
            b = new Batch();
            b.picture = picture;
            all.put(picture, b);
        }
        return b;
    }

    private static int line(Map<ResourceLocation, Batch> all, int at) {
        for (Batch b : all.values()) {
            b.base = at;
            at += b.used / SIZE;
        }
        return at;
    }

    private static void upload(int total) {
        int need = total * SIZE;
        if (ints == null || ints.capacity() < need) {
            bytes = BufferUtils.createByteBuffer(need * 4 * 3 / 2);
            ints = bytes.asIntBuffer();
        }
        ints.clear();
        for (Batch b : CROWD.values()) {
            ints.put(b.data, 0, b.used);
        }
        for (Batch b : OTHERS.values()) {
            ints.put(b.data, 0, b.used);
        }
    }

    private static void pointers() {
        if (OpenGlHelper.useVbo()) {
            OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, 0);
        }
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        // With the kind of number named and the memory as bytes: the shorter calls are
        // not there in LabyMod, which runs on LWJGL 3.
        bytes.position(0);
        GL11.glVertexPointer(4, GL11.GL_FLOAT, SIZE * 4, bytes);
        bytes.position(16);
        GL11.glTexCoordPointer(2, GL11.GL_FLOAT, SIZE * 4, bytes);
        bytes.position(24);
        GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, SIZE * 4, bytes);
        bytes.position(0);
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
    }

    // ------------------------------------------------------------- one player

    /** Body, armour, cape and what they hold, standing as {@link EspModels} would have stood them. */
    private static void put(Minecraft mc, RenderManager rm, Esp.Seen s, float pt, Map<ResourceLocation, Batch> into) {
        EntityPlayer p = s.p;
        ModelBiped m = EspModels.modelOf(rm, p);
        pose(s, pt);
        bend(m, p, pt);

        ResourceLocation skin = p instanceof AbstractClientPlayer ? ((AbstractClientPlayer) p).getLocationSkin() : null;
        if (skin != null) {
            Batch b = batch(into, skin);
            int from = b.used;
            boolean close = s.maxY - s.minY >= SMALL;
            part(b, m.bipedHead, WHITE);
            part(b, m.bipedBody, WHITE);
            part(b, m.bipedRightArm, WHITE);
            part(b, m.bipedLeftArm, WHITE);
            part(b, m.bipedRightLeg, WHITE);
            part(b, m.bipedLeftLeg, WHITE);
            if (p.isWearing(EnumPlayerModelParts.HAT)) {
                part(b, m.bipedHeadwear, WHITE);
            }
            if (close && m instanceof ModelPlayer) {
                ModelPlayer mp = (ModelPlayer) m;
                if (p.isWearing(EnumPlayerModelParts.JACKET)) {
                    part(b, mp.bipedBodyWear, WHITE);
                }
                if (p.isWearing(EnumPlayerModelParts.RIGHT_SLEEVE)) {
                    part(b, mp.bipedRightArmwear, WHITE);
                }
                if (p.isWearing(EnumPlayerModelParts.LEFT_SLEEVE)) {
                    part(b, mp.bipedLeftArmwear, WHITE);
                }
                if (p.isWearing(EnumPlayerModelParts.RIGHT_PANTS_LEG)) {
                    part(b, mp.bipedRightLegwear, WHITE);
                }
                if (p.isWearing(EnumPlayerModelParts.LEFT_PANTS_LEG)) {
                    part(b, mp.bipedLeftLegwear, WHITE);
                }
            }
            run(b, from);
        }
        worn(rm, p, pt, into);
        if (s.cape && m instanceof ModelPlayer) {
            ModelRenderer cape = cape((ModelPlayer) m);
            if (cape != null) {
                Batch b = batch(into, ((AbstractClientPlayer) p).getLocationCape());
                int from = b.used;
                System.arraycopy(HAND, 0, BODY, 0, 16);
                float[] hang = EspCape.hang(p, pt);
                translate(BODY, 0f, 0f, 0.125f);
                turn(BODY, 0, (float) Math.toRadians(hang[0]));
                turn(BODY, 2, (float) Math.toRadians(hang[1]));
                turn(BODY, 1, (float) Math.toRadians(180f - hang[1]));
                part(b, cape, WHITE);
                run(b, from);
            }
        }
        ItemStack held = p.getHeldItem();
        if (held != null) {
            held(mc, p, m, held, into);
        }
    }

    private static float swing, amount, head, pitch;

    static void eye(float[] proj, float[] view) {
        multiply(proj, view, EYE);
    }

    /** Where somebody stands and how they are turned. Goes before {@link #bend} and {@link #placed}. */
    static void pose(Esp.Seen s, float pt) {
        EntityPlayer p = s.p;
        boolean sneaks = p.isSneaking();
        float yaw = EspModels.turned(p.prevRenderYawOffset, p.renderYawOffset, pt);
        head = EspModels.turned(p.prevRotationYawHead, p.rotationYawHead, pt) - yaw;
        pitch = p.prevRotationPitch + (p.rotationPitch - p.prevRotationPitch) * pt;
        amount = Math.min(1f, p.prevLimbSwingAmount + (p.limbSwingAmount - p.prevLimbSwingAmount) * pt);
        swing = p.limbSwing - p.limbSwingAmount * (1f - pt);
        System.arraycopy(EYE, 0, BODY, 0, 16);
        translate(BODY, (float) s.x, (float) (s.y - (sneaks ? 0.125 : 0.0)), (float) s.z);
        turn(BODY, 1, (float) Math.toRadians(180f - yaw));
        scale(BODY, -0.9375f, -0.9375f, 0.9375f);
        translate(BODY, 0f, -1.5078125f, 0f);
        // The hand and the cape hang from here; the body itself is let down a little when sneaking.
        System.arraycopy(BODY, 0, HAND, 0, 16);
        if (sneaks) {
            translate(BODY, 0f, 0.2f, 0f);
        }
    }

    /** Bends a model, of the body or of the armour, to what the posed player is doing. */
    static void bend(ModelBiped m, EntityPlayer p, float pt) {
        EspModels.stance(m, p, pt);
        m.setLivingAnimations(p, swing, amount, pt);
        m.setRotationAngles(swing, amount, p.ticksExisted + pt, head, pitch, PX, p);
    }

    /** Where a part of a bent model ends up on the screen. Good until the next one is asked for. */
    static float[] placed(ModelRenderer r) {
        System.arraycopy(BODY, 0, PART, 0, 16);
        stand(PART, r, 0f);
        return PART;
    }

    private static void run(Batch b, int from) {
        if (b.used == from) {
            return;
        }
        if (RUNS.size() <= runs) {
            RUNS.add(new Run());
        }
        Run r = RUNS.get(runs++);
        r.of = b;
        r.from = from / SIZE;
        r.count = (b.used - from) / SIZE;
    }

    private static void worn(RenderManager rm, EntityPlayer p, float pt, Map<ResourceLocation, Batch> into) {
        LayerBipedArmor layer = null;
        ModelBiped posed = null;
        for (int slot = 4; slot >= 1; slot--) {
            ItemStack worn = p.getCurrentArmor(slot - 1);
            if (worn == null || !(worn.getItem() instanceof ItemArmor)) {
                continue;
            }
            if (layer == null) {
                layer = EspModels.armour(rm, p);
            }
            ModelBiped a = layer.getArmorModel(slot);
            if (a != posed) {
                bend(a, p, pt);
                posed = a;
            }
            int dyed = ((ItemArmor) worn.getItem()).getColor(worn);
            int colour = dyed == -1 ? WHITE
                    : 0xFF000000 | (dyed & 255) << 16 | (dyed & 0xFF00) | (dyed >> 16 & 255);
            Batch b = batch(into, layer.getArmorResource(p, worn, slot, null));
            int from = b.used;
            if (slot == 4) {
                part(b, a.bipedHead, colour);
                part(b, a.bipedHeadwear, colour);
            }
            if (slot == 2 || slot == 3) {
                part(b, a.bipedBody, colour);
            }
            if (slot == 3) {
                part(b, a.bipedRightArm, colour);
                part(b, a.bipedLeftArm, colour);
            }
            if (slot <= 2) {
                part(b, a.bipedRightLeg, colour);
                part(b, a.bipedLeftLeg, colour);
            }
            run(b, from);
        }
    }

    // ------------------------------------------------------------- the boxes of a model

    private static final Map<ModelRenderer, float[]> SHAPES = new IdentityHashMap<ModelRenderer, float[]>();
    private static final Field QUADS = ReflectionHelper.findField(ModelBox.class, "quadList", "field_78254_i");
    private static final Field CAPE = ReflectionHelper.findField(ModelPlayer.class, "bipedCape", "field_178729_w");
    private static final Field SLIM = ReflectionHelper.findField(ModelPlayer.class, "smallArms", "field_178735_y");

    private static ModelRenderer cape(ModelPlayer m) {
        try {
            return (ModelRenderer) CAPE.get(m);
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    private static void part(Batch b, ModelRenderer r, int colour) {
        if (r.isHidden) {
            return;
        }
        float[] shape = SHAPES.get(r);
        if (shape == null) {
            if (SHAPES.size() > 256) {
                SHAPES.clear(); // models made anew all the time by somebody else's mod
            }
            shape = shapeOf(r);
            SHAPES.put(r, shape);
        }
        corners(b, shape, placed(r), colour);
    }

    /** Every corner of every box: x y z, u v. */
    static float[] shapeOf(ModelRenderer r) {
        try {
            int count = 0;
            for (ModelBox box : r.cubeList) {
                count += ((TexturedQuad[]) QUADS.get(box)).length * 4;
            }
            float[] out = new float[count * 5];
            int i = 0;
            for (ModelBox box : r.cubeList) {
                for (TexturedQuad q : (TexturedQuad[]) QUADS.get(box)) {
                    for (PositionTextureVertex v : q.vertexPositions) {
                        out[i++] = (float) v.vector3D.xCoord * PX;
                        out[i++] = (float) v.vector3D.yCoord * PX;
                        out[i++] = (float) v.vector3D.zCoord * PX;
                        out[i++] = v.texturePositionX;
                        out[i++] = v.texturePositionY;
                    }
                }
            }
            return out;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void stand(float[] at, ModelRenderer r, float aside) {
        translate(at, r.offsetX + (r.rotationPointX + aside) * PX, r.offsetY + r.rotationPointY * PX,
                r.offsetZ + r.rotationPointZ * PX);
        turn(at, 2, r.rotateAngleZ);
        turn(at, 1, r.rotateAngleY);
        turn(at, 0, r.rotateAngleX);
    }

    private static void corners(Batch b, float[] shape, float[] m, int colour) {
        b.room(shape.length / 5 * SIZE);
        int[] out = b.data;
        int o = b.used;
        for (int i = 0; i < shape.length; i += 5) {
            float x = shape[i], y = shape[i + 1], z = shape[i + 2];
            out[o] = Float.floatToRawIntBits(m[0] * x + m[4] * y + m[8] * z + m[12]);
            out[o + 1] = Float.floatToRawIntBits(m[1] * x + m[5] * y + m[9] * z + m[13]);
            out[o + 2] = Float.floatToRawIntBits(m[2] * x + m[6] * y + m[10] * z + m[14]);
            out[o + 3] = Float.floatToRawIntBits(m[3] * x + m[7] * y + m[11] * z + m[15]);
            out[o + 4] = Float.floatToRawIntBits(shape[i + 3]);
            out[o + 5] = Float.floatToRawIntBits(shape[i + 4]);
            out[o + 6] = colour;
            o += SIZE;
        }
        b.used = o;
    }

    // ------------------------------------------------------------- what they hold

    /** The corners of an item as it sits in a hand, with every turning of the item already in them. */
    private static final class Thing {
        int meta;
        float[] shape;
        int[] colours;
    }

    private static final Map<IBakedModel, Thing> THINGS = new IdentityHashMap<IBakedModel, Thing>();

    private static void held(Minecraft mc, EntityPlayer p, ModelBiped m, ItemStack held, Map<ResourceLocation, Batch> into) {
        ItemStack stack = p.fishEntity != null ? new ItemStack(Items.fishing_rod, 0) : held;
        IBakedModel model = modelFor(mc, p, stack);
        if (model == null || model.isBuiltInRenderer()) {
            return; // a chest, a banner or a head: drawn by code of its own, one at a time
        }
        Thing t = THINGS.get(model);
        if (t == null || t.meta != stack.getMetadata()) {
            if (THINGS.size() > 256) {
                THINGS.clear();
            }
            t = thing(mc, stack, model);
            THINGS.put(model, t);
        }
        Batch b = batch(into, TextureMap.locationBlocksTexture);
        int from = b.used;
        boolean slim;
        try {
            slim = m instanceof ModelPlayer && SLIM.getBoolean(m);
        } catch (IllegalAccessException e) {
            slim = false;
        }
        stand(HAND, m.bipedRightArm, slim ? 1f : 0f);
        translate(HAND, -0.0625f, 0.4375f, 0.0625f);
        Item item = stack.getItem();
        if (item instanceof net.minecraft.item.ItemBlock && Block.getBlockFromItem(item).getRenderType() == 2) {
            translate(HAND, 0f, 0.1875f, -0.3125f);
            turn(HAND, 0, (float) Math.toRadians(20));
            turn(HAND, 1, (float) Math.toRadians(45));
            scale(HAND, -0.375f, -0.375f, 0.375f);
        }
        if (p.isSneaking()) {
            translate(HAND, 0f, 0.203125f, 0f);
        }
        corners(b, t.shape, HAND, WHITE);
        for (int i = 0, o = from + 6; i < t.colours.length; i++, o += SIZE) {
            b.data[o] = t.colours[i];
        }
        run(b, from);
    }

    /** The same choice the game makes: a bow looks different when it is drawn. */
    private static IBakedModel modelFor(Minecraft mc, EntityPlayer p, ItemStack stack) {
        net.minecraft.client.renderer.ItemModelMesher mesher = mc.getRenderItem().getItemModelMesher();
        Item item = stack.getItem();
        ModelResourceLocation other = null;
        if (item == Items.fishing_rod && p.fishEntity != null) {
            other = new ModelResourceLocation("fishing_rod_cast", "inventory");
        } else if (item == Items.bow && p.getItemInUse() != null) {
            int i = stack.getMaxItemUseDuration() - p.getItemInUseCount();
            if (i > 0) {
                other = new ModelResourceLocation(i >= 18 ? "bow_pulling_2" : i > 13 ? "bow_pulling_1" : "bow_pulling_0",
                        "inventory");
            }
        } else {
            other = item.getModel(stack, p, p.getItemInUseCount());
        }
        return other != null ? mesher.getModelManager().getModel(other) : mesher.getItemModel(stack);
    }

    private static Thing thing(Minecraft mc, ItemStack stack, IBakedModel model) {
        Thing t = new Thing();
        t.meta = stack.getMetadata();
        // The turnings are read back from GL once for each kind of item, so that
        // those of other mods come along too.
        float[] m = new float[16];
        GlStateManager.pushMatrix();
        try {
            GlStateManager.loadIdentity();
            GlStateManager.scale(2f, 2f, 2f); // in the hand for a block, in the item drawing for the rest
            model = ForgeHooksClient.handleCameraTransforms(model, ItemCameraTransforms.TransformType.THIRD_PERSON);
            GlStateManager.scale(0.5f, 0.5f, 0.5f);
            GlStateManager.translate(-0.5f, -0.5f, -0.5f);
            FloatBuffer read = BufferUtils.createFloatBuffer(16);
            GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, read);
            read.get(m);
        } finally {
            GlStateManager.popMatrix();
        }
        List<BakedQuad> quads = new ArrayList<BakedQuad>(model.getGeneralQuads());
        for (EnumFacing side : EnumFacing.values()) {
            quads.addAll(model.getFaceQuads(side));
        }
        t.shape = new float[quads.size() * 4 * 5];
        t.colours = new int[quads.size() * 4];
        int o = 0, c = 0;
        for (BakedQuad q : quads) {
            int[] d = q.getVertexData();
            int step = d.length / 4;
            int tint = q.hasTintIndex() ? stack.getItem().getColorFromItemStack(stack, q.getTintIndex()) : 0xFFFFFF;
            for (int k = 0; k < 4; k++) {
                float x = Float.intBitsToFloat(d[k * step]), y = Float.intBitsToFloat(d[k * step + 1]);
                float z = Float.intBitsToFloat(d[k * step + 2]);
                t.shape[o++] = m[0] * x + m[4] * y + m[8] * z + m[12];
                t.shape[o++] = m[1] * x + m[5] * y + m[9] * z + m[13];
                t.shape[o++] = m[2] * x + m[6] * y + m[10] * z + m[14];
                t.shape[o++] = Float.intBitsToFloat(d[k * step + 4]);
                t.shape[o++] = Float.intBitsToFloat(d[k * step + 5]);
                t.colours[c++] = 0xFF000000 | (tint & 255) << 16 | (tint & 0xFF00) | (tint >> 16 & 255);
            }
        }
        return t;
    }

    // ------------------------------------------------------------- turning and moving, columns first as GL has it

    private static void multiply(float[] a, float[] b, float[] out) {
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                out[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2]
                        + a[12 + r] * b[c * 4 + 3];
            }
        }
    }

    private static void translate(float[] m, float x, float y, float z) {
        for (int r = 0; r < 4; r++) {
            m[12 + r] += m[r] * x + m[4 + r] * y + m[8 + r] * z;
        }
    }

    private static void scale(float[] m, float x, float y, float z) {
        for (int r = 0; r < 4; r++) {
            m[r] *= x;
            m[4 + r] *= y;
            m[8 + r] *= z;
        }
    }

    /** Round x, y or z (0, 1, 2), in radians. */
    private static void turn(float[] m, int axis, float angle) {
        if (angle == 0f) {
            return;
        }
        float sin = MathHelper.sin(angle), cos = MathHelper.cos(angle);
        int a = 4 * ((axis + 1) % 3), b = 4 * ((axis + 2) % 3);
        for (int r = 0; r < 4; r++) {
            float u = m[a + r], v = m[b + r];
            m[a + r] = u * cos + v * sin;
            m[b + r] = v * cos - u * sin;
        }
    }
}
