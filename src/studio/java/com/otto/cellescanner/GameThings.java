package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
