package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.DrawBlockHighlightEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything of a theme's that is in place of something of the game's, except
 * for the blocks: the bar at the bottom, windows, buttons, the crosshair, armour,
 * one's own skin, and the first screen.
 */
public final class GameGl {

    private static final Minecraft MC = Minecraft.getMinecraft();

    // ---- pictures the game asks for by name ------------------------------------------

    private interface Make {
        /** An {@link Img}, or a Shine. Null when there is nothing to make it of. */
        Object now(Game g);
    }

    private static final class Shine {
        final int w, h;
        final float[] rgba;

        Shine(int w, int h, float[] rgba) {
            this.w = w;
            this.h = h;
            this.rgba = rgba;
        }
    }

    /** Stands where the game's picture stood, and is not made before the game asks for it. */
    private static final class Own implements ITextureObject {
        private final Make make;
        private final boolean smooth;
        private int id = -1;
        private boolean old = true;
        /** What it was made of, so that it is only made again when that is something else. */
        Object from;

        Own(Make make, boolean smooth) {
            this.make = make;
            this.smooth = smooth;
        }

        @Override
        public int getGlTextureId() {
            if (id == -1) {
                id = TextureUtil.glGenTextures();
            }
            if (old) {
                old = false;
                Object now = make.now(Game.live);
                if (now instanceof Shine) {
                    shine((Shine) now);
                } else {
                    Img i = now == null ? new Img(1, 1, new int[1], false) : (Img) now;
                    TextureUtil.allocateTexture(id, i.w, i.h);
                    TextureUtil.uploadTexture(id, i.argb, i.w, i.h);
                    around(smooth, false);
                }
            }
            return id;
        }

        /** With numbers above one, where the graphics card can have that. */
        private void shine(Shine s) {
            boolean more = GLContext.getCapabilities().OpenGL30 || GLContext.getCapabilities().GL_ARB_texture_float;
            FloatBuffer b = BufferUtils.createFloatBuffer(s.rgba.length);
            b.put(s.rgba).flip();
            GlStateManager.bindTexture(id);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, more ? GL30.GL_RGBA16F : GL11.GL_RGBA, s.w, s.h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, b);
            around(true, true);
        }

        private static void around(boolean smooth, boolean repeat) {
            int how = smooth ? GL11.GL_LINEAR : GL11.GL_NEAREST, edge = repeat ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE;
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, how);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, how);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, edge);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, edge);
        }

        /** The game has loaded its resources again. */
        @Override
        public void loadTexture(IResourceManager m) {
            old = true;
        }

        @Override
        public void setBlurMipmap(boolean blur, boolean mipmap) {
        }

        @Override
        public void restoreLastBlurMipmap() {
        }

        void gone() {
            if (id != -1) {
                TextureUtil.deleteTexture(id);
                id = -1;
                old = true;
            }
        }
    }

    /** Those of ours that stand where one of the game's did, and the one that did. */
    private static final Map<String, Own> IN = new HashMap<String, Own>();
    private static final Map<String, ITextureObject> WAS = new HashMap<String, ITextureObject>();

    /** @param from what it is made of. Null when the theme has nothing there */
    private static void stand(String path, Object from, boolean smooth, Make make) {
        Own is = IN.get(path);
        ResourceLocation at = new ResourceLocation(path);
        TextureManager all = MC.getTextureManager();
        if (from == null) {
            if (is != null && path.startsWith("cellescanner:")) {
                is.gone(); // there was nothing of the game's here
                is.from = null;
            } else if (is != null) {
                IN.remove(path);
                ITextureObject was = WAS.remove(path);
                all.loadTexture(at, was == null ? new net.minecraft.client.renderer.texture.SimpleTexture(at) : was);
                is.gone();
            }
            return;
        }
        if (is == null) {
            is = new Own(make, smooth);
            IN.put(path, is);
            WAS.put(path, all.getTexture(at));
            all.loadTexture(at, is);
        }
        if (!from.equals(is.from)) {
            is.from = from;
            is.old = true;
        }
    }

    /** A picture by its name, and whether there was one that is not read yet. */
    private static boolean missing;

    private static Img picture(String name) {
        Film f = Pictures.get(name);
        missing |= f == null;
        return f == null ? null : f.frames[0];
    }

    /** What the pictures of these are now, to be compared with. Null when the theme has none of them. */
    private static Object of(Game g, List<Game.Slot> slots, Object also) {
        boolean any = false;
        Object[] all = new Object[slots.size() + 1];
        for (int n = 0; n < slots.size(); n++) {
            Game.Swap s = g.get(slots.get(n));
            any |= !s.isNothing();
            // Also when its picture has been read since, which it may not be at first.
            all[n] = Arrays.asList(s, s.image == null || Pictures.get(s.image) != null);
        }
        all[slots.size()] = also;
        return any ? Arrays.asList(all) : null;
    }

    private static Game seen = Game.PLAIN;
    private static boolean waiting;
    private static int ticks;

    private static void sheets(Game g) {
        for (String sheet : new String[] {GameLook.WIDGETS, GameLook.ICONS}) {
            stand(sheet, of(g, GameLook.on(sheet), null), false, now -> GameLook.sheet(sheet, GameArt.get(sheet), now, GameGl::picture));
        }
        Object windows = of(g, Arrays.asList(Game.Slot.WINDOWS), g.get(Game.N.PALE));
        for (String w : GameLook.WINDOWS) {
            stand(w, GameArt.get(w) == null ? null : windows, false, now -> {
                Game.Swap s = now.get(Game.Slot.WINDOWS);
                return GameLook.window(GameArt.get(w), s.image == null ? null : picture(s.image), s.tint, now.get(Game.N.PALE));
            });
        }
        stand(GameLook.BEHIND, of(g, Arrays.asList(Game.Slot.BEHIND), null), false, now -> {
            Game.Swap s = now.get(Game.Slot.BEHIND);
            Img own = s.image == null ? null : picture(s.image);
            return GameLook.tinted(own == null ? GameArt.get(GameLook.BEHIND) : own, s.tint);
        });
        stand(GameLook.GLINT, g.ownGlint() ? Arrays.asList(g.glint, g.get(Game.N.GLINT)) : null, true, now -> {
            Img own = GameArt.get(GameLook.GLINT);
            return own == null ? null : new Shine(own.w, own.h, GameLook.glint(own, now.glint, now.part(Game.N.GLINT)));
        });
    }

    // ---- what is worn -------------------------------------------------------------------

    private static final Map<String, ResourceLocation> WORN = new HashMap<String, ResourceLocation>();

    /** What this set looks like in the theme. Null when it has nothing for it. @param pack the one that is chosen in the mod */
    static ResourceLocation worn(String set, int layer, String pack) {
        Game g = Game.live;
        String key = Game.worn(set, layer);
        Game.Swap s = g.get(key);
        if (s.isNothing()) {
            return null;
        }
        String path = "cellescanner:theme/" + key + (set.endsWith("-0") ? "" : "-" + pack);
        ResourceLocation at = WORN.get(path);
        if (at == null) {
            WORN.put(path, at = new ResourceLocation(path));
        }
        stand(path, Arrays.asList(s, s.image == null || Pictures.get(s.image) != null), false, now -> {
            Game.Swap is = now.get(key);
            return GameLook.worn(GameArt.worn(set, layer, pack), is.image == null ? null : picture(is.image), is.tint);
        });
        return at;
    }

    private static final String SKIN = "cellescanner:theme/skin", CAPE = "cellescanner:theme/cape";
    private static final Field[] SEEN = {ReflectionHelper.findField(NetworkPlayerInfo.class, "locationSkin", "field_178865_e"),
            ReflectionHelper.findField(NetworkPlayerInfo.class, "locationCape", "field_178862_f"),
            ReflectionHelper.findField(NetworkPlayerInfo.class, "skinType", "field_178863_g")};
    private static final Field INFO = ReflectionHelper.findField(AbstractClientPlayer.class, "playerInfo", "field_175157_a");
    /** Whose it is, and what was there before, in the same order. */
    private static NetworkPlayerInfo me;
    private static final Object[] MINE = new Object[3];

    /** One's own skin and cape. Nobody else sees them: the server is never told. */
    private static void self(Game g) {
        NetworkPlayerInfo now = null;
        try { // what is drawn goes by the one the player was given first, and the list can have another since
            now = MC.thePlayer == null || !MC.thePlayer.hasPlayerInfo() ? null : (NetworkPlayerInfo) INFO.get(MC.thePlayer);
        } catch (IllegalAccessException never) {
            throw new IllegalStateException(never);
        }
        if (now != me) {
            me = now;
            Arrays.fill(MINE, null);
        }
        if (now == null) {
            return;
        }
        Film skin = Game.film(g.get(Game.SKIN)), cape = Game.film(g.get(Game.CAPE));
        stand(SKIN, skin == null ? null : g.get(Game.SKIN), false, live -> GameLook.skin(picture(live.get(Game.SKIN).image)));
        stand(CAPE, cape == null ? null : g.get(Game.CAPE), false, live -> GameLook.cape(picture(live.get(Game.CAPE).image)));
        try {
            boolean on = skin != null && GameLook.isSkin(skin.frames[0]);
            wear(now, 0, on ? new ResourceLocation(SKIN) : null);
            wear(now, 2, on ? g.get(Game.N.SLIM) == 1 ? "slim" : "default" : null);
            wear(now, 1, cape != null ? new ResourceLocation(CAPE) : null);
        } catch (IllegalAccessException e) {
            System.err.println("[CelleScanner] Not one's own skin: " + e);
        }
    }

    private static final boolean[] WEARING = new boolean[3];

    private static void wear(NetworkPlayerInfo p, int what, Object ours) throws IllegalAccessException {
        Object is = SEEN[what].get(p);
        if (ours != null) {
            if (!ours.equals(is)) {
                MINE[what] = is; // the first time, and when the real one is there at last
                SEEN[what].set(p, ours);
            }
            WEARING[what] = true;
        } else if (WEARING[what]) {
            WEARING[what] = false;
            if (is != null && (what == 2 || ((ResourceLocation) is).getResourcePath().startsWith("theme/"))) {
                SEEN[what].set(p, MINE[what]);
            }
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) {
            return;
        }
        Game g = Game.live;
        if (g != seen || waiting && ++ticks % 5 == 0) {
            seen = g;
            sheets(g);
            waiting = !g.images().isEmpty() && !read(g);
        }
        self(g);
        HandGl.tick(MC);
    }

    private static boolean read(Game g) {
        for (String s : g.images()) {
            if (Pictures.get(s) == null) {
                return false;
            }
        }
        return true;
    }

    // ---- the middle of the screen ----------------------------------------------------------

    private static Img crosshair;
    private static Object crosshairOf;

    /** The same rules as the game has for its own. */
    private static boolean shown() {
        if (MC.gameSettings.showDebugInfo && !MC.thePlayer.hasReducedDebug() && !MC.gameSettings.reducedDebugInfo) {
            return false;
        }
        if (!MC.playerController.isSpectator()) {
            return true;
        }
        MovingObjectPosition at = MC.objectMouseOver;
        return MC.pointedEntity != null || at != null && at.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && MC.theWorld.getTileEntity(at.getBlockPos()) instanceof IInventory;
    }

    @SubscribeEvent
    public void crosshair(RenderGameOverlayEvent.Pre e) {
        Game g = Game.live;
        if (e.type != RenderGameOverlayEvent.ElementType.CROSSHAIRS || !g.ownCrosshair() || MC.thePlayer == null) {
            return;
        }
        Game.Swap s = g.get(Game.Slot.CROSSHAIR);
        Film f = Game.film(s);
        Img own = f == null ? null : f.at(Pictures.now(), 0), icons = GameArt.get(GameLook.ICONS);
        if (own == null && icons == null) {
            return;
        }
        e.setCanceled(true);
        if (!shown()) {
            return;
        }
        Object from = Arrays.asList(s.tint, own == null ? icons : own);
        if (!from.equals(crosshairOf)) {
            crosshairOf = from;
            HubGl.forget(crosshair);
            crosshair = GameLook.crosshair(g, icons, name -> own);
        }
        ScaledResolution r = e.resolution;
        float[] at = GameLook.crosshair(g, own, r.getScaledWidth() / 2, r.getScaledHeight() / 2);
        boolean turned = own == null && s.tint == -1;
        GlStateManager.enableBlend();
        if (turned) {
            GlStateManager.tryBlendFuncSeparate(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ONE_MINUS_SRC_COLOR, 1, 0);
        } else {
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        }
        GlStateManager.enableAlpha();
        GlStateManager.color(1f, 1f, 1f, 1f);
        quad(crosshair, at[0], at[1], at[2], at[3]);
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.disableBlend();
        MC.getTextureManager().bindTexture(new ResourceLocation(GameLook.ICONS)); // what the game has bound here
    }

    private static void quad(Img i, float x, float y, float w, float h) {
        GlStateManager.enableTexture2D();
        HubGl.bind(i);
        WorldRenderer r = Tessellator.getInstance().getWorldRenderer();
        r.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        r.pos(x, y + h, 0).tex(0, 1).endVertex();
        r.pos(x + w, y + h, 0).tex(1, 1).endVertex();
        r.pos(x + w, y, 0).tex(1, 0).endVertex();
        r.pos(x, y, 0).tex(0, 0).endVertex();
        Tessellator.getInstance().draw();
    }

    // ---- round the block that is looked at ---------------------------------------------------

    @SubscribeEvent
    public void outline(DrawBlockHighlightEvent e) {
        int rgb = ThemeKey.AIMED_BLOCK.get();
        if (e.subID != 0 || e.target == null || e.target.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
                || !Marks.live.own(Mark.AIMED_BLOCK) && rgb == ThemeKey.AIMED_BLOCK.standard()) {
            return;
        }
        BlockPos at = e.target.getBlockPos();
        Block b = MC.theWorld.getBlockState(at).getBlock();
        e.setCanceled(true);
        if (b.getMaterial() == Material.air || !MC.theWorld.getWorldBorder().contains(at)) {
            return;
        }
        EntityPlayer p = e.player;
        double px = p.lastTickPosX + (p.posX - p.lastTickPosX) * e.partialTicks, py = p.lastTickPosY + (p.posY - p.lastTickPosY) * e.partialTicks,
                pz = p.lastTickPosZ + (p.posZ - p.lastTickPosZ) * e.partialTicks;
        b.setBlockBoundsBasedOnState(MC.theWorld, at);
        AxisAlignedBB box = b.getSelectedBoundingBox(MC.theWorld, at).expand(0.002, 0.002, 0.002).offset(-px, -py, -pz);
        StrokesGl gl = new StrokesGl();
        gl.pen.box(Mark.AIMED_BLOCK, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, rgb, GameLook.clear(rgb), 2, Marks.live.fill(Mark.AIMED_BLOCK, 0f));
        gl.flush();
    }

    // ---- the first screen -----------------------------------------------------------------------

    private static final Field BUTTONS = ReflectionHelper.findField(GuiScreen.class, "buttonList", "field_146292_n");

    @SubscribeEvent
    public void menu(GuiScreenEvent.DrawScreenEvent.Pre e) {
        Game g = Game.live;
        Film behind = Game.film(g.get(Game.Slot.MENU)), logo = Game.film(g.get(Game.Slot.LOGO));
        if (e.gui.getClass() != GuiMainMenu.class || behind == null && logo == null) {
            return;
        }
        int w = e.gui.width, h = e.gui.height;
        e.setCanceled(true);
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.color(1f, 1f, 1f, 1f);
        if (behind == null) { // nothing but the game itself can draw what turns round there, so it is a colour
            GuiScreen.drawRect(0, 0, w, h, ThemeKey.WINDOW.get() | 255 << 24);
        } else {
            Img i = behind.at(Pictures.now(), 0);
            float k = Math.max(w / (float) i.w, h / (float) i.h);
            quad(i, (w - i.w * k) / 2, (h - i.h * k) / 2, i.w * k, i.h * k);
        }
        GlStateManager.enableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
        if (logo != null) {
            Img i = logo.at(Pictures.now(), 0);
            float k = Math.min(274f / i.w, Math.min(80f, h / 4f) / i.h);
            quad(i, (w - i.w * k) / 2, 16 + Math.max(0, (h / 4f - i.h * k) / 2), i.w * k, i.h * k);
        } else {
            MC.getTextureManager().bindTexture(new ResourceLocation("textures/gui/title/minecraft.png"));
            e.gui.drawTexturedModalRect(w / 2 - 137, 30, 0, 0, 155, 44);
            e.gui.drawTexturedModalRect(w / 2 + 18, 30, 0, 45, 155, 44);
        }
        String rights = "Copyright Mojang AB. Do not distribute!";
        MC.fontRendererObj.drawStringWithShadow(rights, w - MC.fontRendererObj.getStringWidth(rights) - 2, h - 10, -1);
        MC.fontRendererObj.drawStringWithShadow("Minecraft 1.8.9", 2, h - 10, -1);
        try {
            for (Object b : (List<?>) BUTTONS.get(e.gui)) {
                ((GuiButton) b).drawButton(MC, e.mouseX, e.mouseY);
            }
        } catch (IllegalAccessException never) {
            throw new IllegalStateException(never);
        }
    }
}
