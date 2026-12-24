package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.client.resources.data.IMetadataSerializer;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.WeightedBakedModel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Blocks and items of a theme. The game keeps all of them on one large sheet on
 * the graphics card, and the new ones are written straight into it, so nothing
 * has to be loaded again while somebody is trying things out.
 *
 * What cannot be done that way is to give one more room on the sheet than it
 * has. Until the game's resources are loaded again, such a picture is shown as
 * coarse as the block was. {@link #coarse()} says how many there are.
 */
public final class BlocksGl {

    private static final String NAME = "Massiveo theme";
    private static final Pack PACK = new Pack();
    /** Set while the original of one is looked for, so our pack does not answer, and ask for it once more to do so. */
    private static final ThreadLocal<Boolean> LOOKING = new ThreadLocal<Boolean>();

    /** What is on the sheet now, by the game's name for each. */
    private static final Map<String, Game.Swap> ON = new HashMap<String, Game.Swap>();
    /** The frames of those that move by themselves, as the game made them. */
    private static final Map<String, List<int[][]>> MOVING = new HashMap<String, List<int[][]>>();
    /** Somebody's own moving pictures: every frame, ready to be put on the sheet. */
    private static final Map<String, Playing> PLAYING = new HashMap<String, Playing>();
    private static Game seen = Game.PLAIN;
    private static boolean again, waiting;
    private static int coarse, ticks;
    private static boolean hooked;

    private static final class Playing {
        TextureAtlasSprite on;
        int[][][] frames;
        int ms, shown = -1;
    }

    // ---- when the game loads its resources ---------------------------------------------

    /** The theme's pictures as a resource pack on top of all others, which only the sheet asks. It gives each the room it needs. */
    private static final class Pack implements IResourcePack {
        private static final Set<String> DOMAINS = new HashSet<String>(Arrays.asList("minecraft", "cellescanner"));

        private static String name(ResourceLocation l) {
            String p = l.getResourcePath();
            return p.startsWith("textures/") && p.endsWith(".png") ? l.getResourceDomain() + ":" + p.substring(9, p.length() - 4) : null;
        }

        @Override
        public boolean resourceExists(ResourceLocation l) {
            if (SoundGl.file(l) != null) {
                return true;
            }
            Game g = Game.live;
            if (g.swaps.isEmpty() || LOOKING.get() != null) {
                return false;
            }
            String name = name(l);
            Game.Swap s = name == null ? null : g.sprites().get(name);
            return s != null && s.image != null && larger(name, s, g) > 0;
        }

        @Override
        public InputStream getInputStream(ResourceLocation l) throws IOException {
            byte[] sound = SoundGl.file(l);
            if (sound != null) {
                return new ByteArrayInputStream(sound);
            }
            Game g = Game.live;
            String name = name(l);
            Game.Swap s = g.sprites().get(name);
            Img i = GameLook.tile(GameArt.tile(name), Pictures.wait(s.image).at(0, 0), s.tint, larger(name, s, g));
            BufferedImage b = new BufferedImage(i.w, i.h, BufferedImage.TYPE_INT_ARGB);
            b.setRGB(0, 0, i.w, i.h, i.argb, 0, i.w);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(b, "png", out);
            return new ByteArrayInputStream(out.toByteArray());
        }

        @Override
        public Set<String> getResourceDomains() {
            return DOMAINS;
        }

        @Override
        public <T extends IMetadataSection> T getPackMetadata(IMetadataSerializer m, String n) {
            return null;
        }

        @Override
        public BufferedImage getPackImage() {
            return null;
        }

        @Override
        public String getPackName() {
            return NAME;
        }
    }

    /** How large it is on the sheet when it gets the room it needs. 0 when what it has already is enough. */
    private static int larger(String name, Game.Swap s, Game g) {
        Img own = GameArt.sprite(name);
        if (own == null || own.w != own.h) {
            return 0; // one that moves by itself keeps its size
        }
        Film f = Pictures.wait(s.image);
        int side = f == null ? 0 : GameLook.side(own, f.frames[0], g.fine());
        return side > own.w ? side : 0;
    }

    /** Before the game makes its sheet the first time, so a theme that is on is right from the start. */
    static void hook() {
        GameArt.source = BlocksGl::original;
        try {
            SimpleReloadableResourceManager rm = (SimpleReloadableResourceManager) Minecraft.getMinecraft().getResourceManager();
            for (Field f : SimpleReloadableResourceManager.class.getDeclaredFields()) {
                if (f.getType() == List.class) {
                    f.setAccessible(true);
                    @SuppressWarnings("unchecked")
                    List<IResourceManagerReloadListener> all = (List<IResourceManagerReloadListener>) f.get(rm);
                    all.add(0, new IResourceManagerReloadListener() {
                        @Override
                        public void onResourceManagerReload(IResourceManager m) {
                            GameArt.forget();
                            rm.reloadResourcePack(PACK);
                        }
                    });
                    hooked = true;
                    break;
                }
            }
            rm.reloadResourcePack(PACK);
        } catch (Exception e) {
            System.err.println("[CelleScanner] Pictures finer than the game's own cannot be used: " + e);
        }
    }

    /** Whether the game asks our pack at all. */
    static boolean hooked() {
        return hooked;
    }

    /** What there is without the theme: the last pack that has it and is not ours. */
    private static InputStream original(String path) {
        InputStream last = null;
        LOOKING.set(true);
        try {
            for (IResource r : Minecraft.getMinecraft().getResourceManager().getAllResources(new ResourceLocation(path))) {
                if (NAME.equals(r.getResourcePackName())) {
                    r.getInputStream().close();
                } else {
                    if (last != null) {
                        last.close();
                    }
                    last = r.getInputStream();
                }
            }
        } catch (IOException none) {
            return last;
        } finally {
            LOOKING.remove();
        }
        return last;
    }

    @SubscribeEvent
    public void stitched(TextureStitchEvent.Post e) {
        if (e.map == Minecraft.getMinecraft().getTextureMapBlocks() || Minecraft.getMinecraft().getTextureMapBlocks() == null) {
            ON.clear();
            MOVING.clear();
            PLAYING.clear();
            BARE.clear();
            bare = new HashSet<String>();
            again = true;
        }
    }

    // ---- while playing -------------------------------------------------------------------

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.END) {
            Game g = Game.live;
            if (again || g != seen || waiting && ++ticks % 5 == 0) {
                put(g);
            }
            play();
        }
    }

    /** Makes the sheet what the theme says. Only what is not already so is touched. */
    static void put(Game g) {
        TextureMap map = Minecraft.getMinecraft().getTextureMapBlocks();
        if (map == null) {
            return;
        }
        Map<String, Game.Swap> want = g.sprites();
        seen = g;
        again = waiting = false;
        for (String name : new ArrayList<String>(ON.keySet())) {
            if (!want.containsKey(name)) {
                back(map, name);
                ON.remove(name);
            }
        }
        int rough = 0;
        for (Map.Entry<String, Game.Swap> e : want.entrySet()) {
            TextureAtlasSprite at = map.getAtlasSprite(e.getKey());
            if (at == map.getMissingSprite()) {
                continue;
            }
            Film f = Game.film(e.getValue());
            if (f == null && e.getValue().image != null) {
                waiting = true;
                continue;
            }
            if (e.getValue() != ON.get(e.getKey())) {
                one(at, e.getKey(), e.getValue(), f);
                ON.put(e.getKey(), e.getValue());
            }
            if (f != null && larger(e.getKey(), e.getValue(), g) > at.getIconWidth()) {
                rough++;
            }
        }
        coarse = rough;
        bare(want.keySet());
    }

    private static int levels(TextureAtlasSprite s) {
        try {
            return s.getFrameTextureData(0).length - 1;
        } catch (RuntimeException notKept) {
            return Minecraft.getMinecraft().gameSettings.mipmapLevels;
        }
    }

    /** The same picture smaller and smaller, as the game wants it for what is far away. */
    private static int[][] small(Img i, int levels) {
        int[][] data = new int[levels + 1][];
        data[0] = i.argb;
        return levels == 0 ? data : TextureUtil.generateMipmapData(levels, i.w, data);
    }

    private static void upload(TextureAtlasSprite at, int[][] data) {
        GlStateManager.bindTexture(Minecraft.getMinecraft().getTextureMapBlocks().getGlTextureId());
        TextureUtil.uploadTextureMipmap(data, at.getIconWidth(), at.getIconHeight(), at.getOriginX(), at.getOriginY(), false, false);
    }

    private static void one(TextureAtlasSprite at, String name, Game.Swap s, Film f) {
        int side = at.getIconWidth(), levels = levels(at);
        PLAYING.remove(name);
        if (at.hasAnimationMetadata()) {
            List<int[][]> own = MOVING.get(name);
            if (own == null) {
                own = new ArrayList<int[][]>();
                for (int n = 0; n < at.getFrameCount(); n++) {
                    own.add(at.getFrameTextureData(n));
                }
                MOVING.put(name, own);
            }
            Img strip = GameArt.sprite(name);
            List<int[][]> now = new ArrayList<int[][]>();
            for (int n = 0; n < own.size(); n++) {
                // Another mod may make its frames itself, and then there is no file to look in.
                Img was = own.get(n) != null ? new Img(side, side, own.get(n)[0], false) : strip == null ? null : GameArt.frame(strip, n);
                now.add(small(s == Game.GONE ? new Img(side, side, new int[side * side], false)
                        : GameLook.tile(was, f == null ? null : f.frames[n % f.frames.length], s.tint, side), levels));
            }
            at.setFramesTextureData(now);
            if (!now.isEmpty()) {
                upload(at, now.get(0));
            }
            return;
        }
        Img own = GameArt.tile(name);
        if (s == Game.GONE) {
            upload(at, small(new Img(side, side, new int[side * side], false), levels));
            return;
        }
        if (f != null && f.frames.length > 1) {
            Playing p = new Playing();
            p.on = at;
            p.ms = f.ms;
            p.frames = new int[f.frames.length][][];
            for (int n = 0; n < p.frames.length; n++) {
                p.frames[n] = small(GameLook.tile(own, f.frames[n], s.tint, side), levels);
            }
            PLAYING.put(name, p);
            return;
        }
        upload(at, small(GameLook.tile(own, f == null ? null : f.frames[0], s.tint, side), levels));
    }

    private static void back(TextureMap map, String name) {
        TextureAtlasSprite at = map.getAtlasSprite(name);
        PLAYING.remove(name);
        List<int[][]> own = MOVING.remove(name);
        if (own != null) {
            at.setFramesTextureData(own);
            if (!own.isEmpty() && own.get(0) != null) {
                upload(at, own.get(0));
            }
            return;
        }
        Img i = GameArt.tile(name);
        if (i != null) {
            upload(at, small(i.sized(at.getIconWidth(), at.getIconHeight()), levels(at)));
        }
    }

    private static void play() {
        long now = Pictures.now();
        for (Playing p : PLAYING.values()) {
            int n = (int) (now / p.ms % p.frames.length);
            if (n != p.shown) {
                p.shown = n;
                upload(p.on, p.frames[n]);
            }
        }
    }

    // ---- what the game colours by where it is ----------------------------------------------

    private static final Field TINT = ReflectionHelper.findField(BakedQuad.class, "tintIndex", "field_178213_b");
    /** Those that have been told not to be coloured, and what they said before. */
    private static final Map<BakedQuad, Integer> BARE = new IdentityHashMap<BakedQuad, Integer>();
    private static Set<String> bare = new HashSet<String>();

    /** Grass and leaves are grey pictures the game makes green. One that is somebody's own keeps the colours it has. */
    private static void bare(Set<String> on) {
        Set<String> want = new HashSet<String>();
        for (String s : on) {
            if (s.matches("minecraft:blocks/(grass_top|grass_side_overlay|leaves_.*|tallgrass|fern|double_plant_(grass|fern)_.*|vine|waterlily|reeds"
                    + "|redstone_dust_.*|(melon|pumpkin)_stem_.*)")) {
                want.add(s);
            }
        }
        if (want.equals(bare)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        try {
            for (Map.Entry<BakedQuad, Integer> e : BARE.entrySet()) {
                TINT.setInt(e.getKey(), e.getValue());
            }
            BARE.clear();
            List<TextureAtlasSprite> at = new ArrayList<TextureAtlasSprite>();
            for (String s : want) {
                at.add(mc.getTextureMapBlocks().getAtlasSprite(s));
            }
            if (!at.isEmpty()) {
                for (IBakedModel m : models(mc)) {
                    quads(m, at);
                }
            }
            bare = want;
            if (mc.theWorld != null) {
                mc.renderGlobal.loadRenderers();
            }
        } catch (Exception e) {
            bare = want; // once is enough
            System.err.println("[CelleScanner] Grass and leaves keep the game's colour: " + e);
        }
    }

    private static Set<IBakedModel> models(Minecraft mc) throws Exception {
        ModelManager all = mc.getRenderItem().getItemModelMesher().getModelManager();
        Object registry = ReflectionHelper.findField(ModelManager.class, "modelRegistry", "field_174958_a").get(all);
        Set<IBakedModel> out = java.util.Collections.newSetFromMap(new IdentityHashMap<IBakedModel, Boolean>());
        for (Object m : (Iterable<?>) registry) {
            if (m instanceof WeightedBakedModel) {
                List<?> some = (List<?>) ReflectionHelper.findField(WeightedBakedModel.class, "models", "field_177565_b").get(m);
                for (Object one : some) {
                    for (Field f : one.getClass().getDeclaredFields()) {
                        if (IBakedModel.class.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            out.add((IBakedModel) f.get(one));
                        }
                    }
                }
            } else if (m instanceof IBakedModel) {
                out.add((IBakedModel) m);
            }
        }
        return out;
    }

    private static void quads(IBakedModel m, List<TextureAtlasSprite> at) throws IllegalAccessException {
        List<BakedQuad> all = new ArrayList<BakedQuad>();
        try {
            all.addAll(m.getGeneralQuads());
            for (EnumFacing f : EnumFacing.values()) {
                all.addAll(m.getFaceQuads(f));
            }
        } catch (RuntimeException odd) {
            return; // one that is made while it is drawn
        }
        for (BakedQuad q : all) {
            if (q.hasTintIndex() && on(q, at) != null) {
                BARE.put(q, q.getTintIndex());
                TINT.setInt(q, -1);
            }
        }
    }

    /** Which of them is on this side of a block. Null when it is another. */
    static TextureAtlasSprite on(BakedQuad q, Iterable<TextureAtlasSprite> at) {
        int[] v = q.getVertexData();
        int each = v.length / 4;
        float x = 0, y = 0;
        for (int n = 0; n < 4; n++) {
            x += Float.intBitsToFloat(v[n * each + 4]) / 4;
            y += Float.intBitsToFloat(v[n * each + 5]) / 4;
        }
        for (TextureAtlasSprite s : at) {
            if (x >= s.getMinU() && x <= s.getMaxU() && y >= s.getMinV() && y <= s.getMaxV()) {
                return s;
            }
        }
        return null;
    }

    // ---- for the Studio ---------------------------------------------------------------------

    /** How many are shown coarser than they could be. */
    static int coarse() {
        return hooked ? coarse : 0;
    }

    /** Loads the game's resources again, which gives all of them the room they need. The game stands still for some seconds. */
    static void sharpen() {
        Minecraft.getMinecraft().refreshResources();
    }

    /** What the sides of a block are called on the sheet, without the same one twice. @param first the side to begin with, null for the top */
    static List<String> sides(IBakedModel m, EnumFacing first) {
        Set<String> out = new LinkedHashSet<String>();
        TextureMap map = Minecraft.getMinecraft().getTextureMapBlocks();
        @SuppressWarnings("unchecked")
        Map<String, TextureAtlasSprite> all = (Map<String, TextureAtlasSprite>) ReflectionHelper.getPrivateValue(TextureMap.class, map,
                "mapUploadedSprites", "field_94252_e");
        List<BakedQuad> quads = new ArrayList<BakedQuad>();
        try {
            if (first != null) {
                quads.addAll(m.getFaceQuads(first));
            }
            for (EnumFacing f : new EnumFacing[] {EnumFacing.UP, EnumFacing.NORTH, EnumFacing.WEST, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.DOWN}) {
                quads.addAll(m.getFaceQuads(f));
            }
            quads.addAll(m.getGeneralQuads());
            for (BakedQuad q : quads) {
                TextureAtlasSprite s = on(q, all.values());
                if (s != null) {
                    out.add(s.getIconName());
                }
            }
        } catch (RuntimeException odd) {
            // then only what flies about when it is broken
        }
        if (out.isEmpty() && m.getParticleTexture() != null) {
            out.add(m.getParticleTexture().getIconName());
        }
        return new ArrayList<String>(out);
    }

    /** Every name on the sheet that is the game's own. */
    static Set<String> names() {
        Map<String, TextureAtlasSprite> all = ReflectionHelper.getPrivateValue(TextureMap.class, Minecraft.getMinecraft().getTextureMapBlocks(),
                "mapUploadedSprites", "field_94252_e");
        return new TreeMap<String, TextureAtlasSprite>(all).keySet();
    }
}
