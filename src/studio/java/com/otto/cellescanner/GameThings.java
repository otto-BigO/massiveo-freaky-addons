package com.otto.cellescanner;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.entity.Entity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.util.glu.GLU;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The things in Minecraft as flat pictures, from the resource pack that is on. */
final class GameThings {

    private static final int MOST = 28;

    private GameThings() {
    }

    static List<StudioUi.Thing> find(String search) {
        List<StudioUi.Thing> out = new ArrayList<StudioUi.Thing>();
        Set<String> had = new HashSet<String>();
        for (Item item : Item.itemRegistry) {
            List<ItemStack> kinds = new ArrayList<ItemStack>();
            try {
                item.getSubItems(item, null, kinds);
            } catch (RuntimeException odd) {
                continue; // from another mod, and not made for being asked
            }
            for (ItemStack s : kinds) {
                try {
                    String name = s.getDisplayName();
                    if (!name.toLowerCase().contains(search) && !String.valueOf(Item.itemRegistry.getNameForObject(item)).contains(search)) {
                        continue;
                    }
                    Img look = look(s, had);
                    if (look != null) {
                        out.add(new StudioUi.Thing(name, look));
                    }
                    if (out.size() >= MOST) {
                        return out;
                    }
                } catch (Exception odd) {
                    // that one is left out
                }
            }
        }
        return out;
    }

    /** By what they are called: each picture on the game's sheet once, with the first thing that has it. */
    private static Map<String, String> called;
    private static String language;

    static List<StudioUi.Thing> textures(String search) {
        String now = Minecraft.getMinecraft().gameSettings.language;
        if (called == null || !now.equals(language)) {
            language = now;
            called = new LinkedHashMap<String, String>();
            Set<String> all = BlocksGl.names();
            for (Item item : Item.itemRegistry) {
                List<ItemStack> kinds = new ArrayList<ItemStack>();
                try {
                    item.getSubItems(item, null, kinds);
                    for (ItemStack s : kinds) {
                        IBakedModel m = Minecraft.getMinecraft().getRenderItem().getItemModelMesher().getItemModel(s);
                        for (String key : keys(item instanceof ItemBlock && m.isGui3d() ? BlocksGl.sides(m, null)
                                : Collections.singletonList(m.getParticleTexture().getIconName()))) {
                            if (!called.containsKey(key)) {
                                called.put(key, s.getDisplayName());
                            }
                        }
                    }
                } catch (RuntimeException odd) {
                    // from another mod, and not made for being asked
                }
            }
            for (String key : keys(all)) { // and those that are on no thing, such as water
                if (!called.containsKey(key)) {
                    called.put(key, GamePage.name(key));
                }
            }
        }
        List<StudioUi.Thing> out = new ArrayList<StudioUi.Thing>();
        for (Map.Entry<String, String> e : called.entrySet()) {
            if (out.size() < MOST * 2 && (e.getValue().toLowerCase().contains(search) || e.getKey().replace('_', ' ').contains(search))) {
                out.add(new StudioUi.Thing(e.getValue(), null, e.getKey()));
            }
        }
        return out;
    }

    /** The names a theme can have, of those the game has. */
    static List<String> keys(Collection<String> names) {
        List<String> out = new ArrayList<String>();
        for (String s : names) {
            String key = s.startsWith("minecraft:") ? s.substring(10) : s;
            if ((key.startsWith("blocks/") || key.startsWith("items/")) && Game.known(key)) {
                out.add(key);
            }
        }
        return out;
    }

    /** What the block that is seen here on the screen is made of, the side that is seen first. Empty when it is none that can be changed. */
    static List<String> at(int x, int y) {
        Minecraft mc = Minecraft.getMinecraft();
        MovingObjectPosition hit = hit(x, y);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return Collections.emptyList();
        }
        IBlockState is = mc.theWorld.getBlockState(hit.getBlockPos());
        int kind = is.getBlock().getRenderType();
        if (kind == 1) {
            return Collections.singletonList(is.getBlock().getMaterial() == Material.lava ? "blocks/lava_still" : "blocks/water_still");
        }
        return kind != 3 ? Collections.<String>emptyList()
                : keys(BlocksGl.sides(mc.getBlockRendererDispatcher().getModelFromBlockState(is, mc.theWorld, hit.getBlockPos()), hit.sideHit));
    }

    /** Whether there is nothing there but the sky. */
    static boolean sky(int x, int y) {
        MovingObjectPosition hit = hit(x, y);
        Entity eye = Minecraft.getMinecraft().getRenderViewEntity();
        // One that hits nothing ends far out, and what is under the eye out there is ground too far away to be seen.
        return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.MISS && hit.hitVec.yCoord > eye.posY + eye.getEyeHeight();
    }

    /** @param x and y in pixels on the monitor, from the bottom */
    private static MovingObjectPosition hit(int x, int y) {
        Minecraft mc = Minecraft.getMinecraft();
        Entity eye = mc.getRenderViewEntity();
        if (eye == null || mc.theWorld == null) {
            return null;
        }
        FloatBuffer view = ReflectionHelper.getPrivateValue(ActiveRenderInfo.class, null, "MODELVIEW", "field_178812_b");
        FloatBuffer lens = ReflectionHelper.getPrivateValue(ActiveRenderInfo.class, null, "PROJECTION", "field_178813_c");
        IntBuffer window = ReflectionHelper.getPrivateValue(ActiveRenderInfo.class, null, "VIEWPORT", "field_178814_a");
        Vec3[] ends = new Vec3[2];
        for (int n = 0; n < 2; n++) {
            FloatBuffer out = BufferUtils.createFloatBuffer(3);
            if (!GLU.gluUnProject(x, y, n == 0 ? 0f : 0.9f, view, lens, window, out)) {
                return null;
            }
            ends[n] = new Vec3(out.get(0) + eye.posX, out.get(1) + eye.posY, out.get(2) + eye.posZ);
        }
        Vec3 way = ends[1].subtract(ends[0]).normalize();
        Vec3 far = ends[0].addVector(way.xCoord * 100, way.yCoord * 100, way.zCoord * 100);
        MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(ends[0], far, true, false, false);
        return hit != null ? hit : new MovingObjectPosition(MovingObjectPosition.MovingObjectType.MISS, far, null, null);
    }

    private static Img look(ItemStack s, Set<String> had) throws Exception {
        Minecraft mc = Minecraft.getMinecraft();
        TextureAtlasSprite t = mc.getRenderItem().getItemModelMesher().getItemModel(s).getParticleTexture();
        int tint = s.getItem().getColorFromItemStack(s, 0);
        if (t == null || t.getIconName().equals("missingno") || !had.add(t.getIconName() + tint)) {
            return null;
        }
        ResourceLocation at = new ResourceLocation(t.getIconName());
        InputStream in = mc.getResourceManager().getResource(new ResourceLocation(at.getResourceDomain(), "textures/" + at.getResourcePath() + ".png"))
                .getInputStream();
        try {
            BufferedImage b = ImageIO.read(in);
            int side = Math.min(b.getWidth(), b.getHeight()); // one that moves has its frames under each other
            int[] a = b.getRGB(0, 0, side, side, null, 0, side);
            for (int i = 0; i < a.length; i++) {
                a[i] = Img.times(a[i], 255 << 24 | tint);
            }
            return new Img(side, side, a, false);
        } finally {
            in.close();
        }
    }
}
