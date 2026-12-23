package com.otto.cellescanner;

import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.client.renderer.entity.layers.LayerBipedArmor;
import net.minecraft.entity.Entity;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * Drop-in replacement for the vanilla biped armor layer.
 * Swaps worn armor textures based on protection enchantment level & item type:
 * - Golden Helmet (enchanted) -> Divan helmet on head.
 * - Iron P2 -> Mineral armor (helmet from the SkyBlock Mineral Helmet skull).
 * - Iron P3 -> Unstable Dragon armor (helmet from the Unstable Dragon Helmet skull).
 * - Iron P4 -> Tank Wither armor.
 * - Diamond P1 -> Vanguard armor.
 * - Diamond P2 -> Rampart armor.
 * - Diamond P3 -> Speed Wither armor.
 * - Diamond P4 -> Shadow Assassin armor.
 */
public class CustomArmorLayer extends LayerBipedArmor {

    public static String previewPackOverride = null;

    private static final Map<String, ResourceLocation> CACHE = new HashMap<String, ResourceLocation>();

    public CustomArmorLayer(RendererLivingEntity<?> renderer) {
        super(renderer);
    }

    @Override
    public ResourceLocation getArmorResource(Entity entity, ItemStack stack, int slot, String type) {
        ResourceLocation custom = customFor(stack, slot, type);
        return custom != null ? custom : super.getArmorResource(entity, stack, slot, type);
    }

    private ResourceLocation customFor(ItemStack stack, int slot, String type) {
        if (type != null || stack == null) {
            return null;
        }
        if (!MassiveOsFreakyAddons.config.armorSkinsEnabled) {
            return plain(stack, slot);
        }

        Item item = stack.getItem();

        // 1. Golden Helmet with ANY enchantment -> Divan helmet. The game asks with
        // the number of the texture layer (1 or 2), not of the armour slot.
        if (item == Items.golden_helmet) {
            if (read(stack)[2] == 1) {
                return getCachedResource(activePack() + "/gold_helmet_layer_1");
            }
            return plain(stack, slot);
        }

        String material = materialKey(item);
        if (material == null) {
            return plain(stack, slot);
        }

        int level = mappedLevel(material, (int) read(stack)[1]);
        if (level == 0) {
            return plain(stack, slot);
        }

        // Layer 2 for leggings (slot 2), Layer 1 for helmet/chestplate/boots.
        int layer = (slot == 2) ? 2 : 1;

        ResourceLocation own = GameGl.worn(material + "-" + level, layer, activePack());
        if (own != null) {
            return own;
        }
        String key = activePack() + "/" + material + "_p" + level + "_layer_" + layer;
        return getCachedResource(key);
    }

    /** What a theme has for armour as the game has it, or null. */
    private static ResourceLocation plain(ItemStack stack, int slot) {
        if (stack.getItem().getClass() != ItemArmor.class) {
            return null;
        }
        String set = ((ItemArmor) stack.getItem()).getArmorMaterial().getName() + "-0";
        return GameGl.worn(set, slot == 2 ? 2 : 1, "");
    }

    /** For each piece: when it was read, its Protection level, and 1 when enchanted at all. */
    private static final Map<ItemStack, long[]> READ = new java.util.WeakHashMap<ItemStack, long[]>();

    /**
     * What {@link ArmorProtection} makes of a piece, kept for a second. It can
     * mean going through every line of text on it, which for a crowd in armour
     * was done hundreds of times a frame.
     */
    private static long[] read(ItemStack stack) {
        long now = System.currentTimeMillis();
        long[] known = READ.get(stack);
        if (known == null || now - known[0] > 1000) {
            known = new long[] {now, ArmorProtection.level(stack), ArmorProtection.isEnchanted(stack) ? 1 : 0};
            READ.put(stack, known);
        }
        return known;
    }

    private static String activePack() {
        if (previewPackOverride != null) {
            return previewPackOverride;
        }
        return "hypixel".equals(MassiveOsFreakyAddons.config.armorSkinPack) ? "hypixel" : "mesterholm";
    }

    private static ResourceLocation getCachedResource(String key) {
        ResourceLocation res = CACHE.get(key);
        if (res == null) {
            res = new ResourceLocation("cellescanner", "textures/models/armor/" + key + ".png");
            CACHE.put(key, res);
        }
        return res;
    }

    private static String materialKey(Item item) {
        if (item == Items.iron_helmet || item == Items.iron_chestplate
                || item == Items.iron_leggings || item == Items.iron_boots) {
            return "iron";
        }
        if (item == Items.diamond_helmet || item == Items.diamond_chestplate
                || item == Items.diamond_leggings || item == Items.diamond_boots) {
            return "diamond";
        }
        return null;
    }

    private static int mappedLevel(String material, int protection) {
        if ("iron".equals(material)) {
            if (protection >= 4) return 4;
            if (protection == 3) return 3;
            if (protection == 2) return 2;
            return 0;
        }
        if (protection >= 4) {
            return 4;
        }
        return protection;
    }
}
