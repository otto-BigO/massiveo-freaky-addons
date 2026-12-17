package com.otto.cellescanner;

import net.minecraft.item.Item;
import net.minecraft.item.ItemPickaxe;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * What may be thrown away, chosen by the player. One list for everything that
 * gets rid of things: the auto drop, the trips to the bin, and making room at
 * the pickaxe shop. There used to be three, and only one could be changed.
 *
 * An entry is the item's registry name, with the variant after it when the item
 * has variants ("minecraft:dye:4" is lapis), and a star when it is the named or
 * enchanted kind. The star keeps the two apart: picking a plain leather cap does
 * not throw away the one with Protection on it.
 *
 * A pickaxe is never on it. That is checked when something is added, and again
 * by {@link #wants} on the stack about to be thrown, so an old or hand-edited
 * config cannot get one dropped either.
 */
public final class DropList {

    /** What a new install starts with: what comes up while mining and is worth nothing. */
    static final List<String> DEFAULTS = Arrays.asList(
            "minecraft:cobblestone", "minecraft:sandstone:0", "minecraft:lapis_block", "minecraft:dye:4",
            "minecraft:dirt:0", "minecraft:gravel", "minecraft:sand:0", "minecraft:flint",
            "minecraft:rotten_flesh");

    /** Offered in the window besides what is in the bag, so it can be set up empty-handed. */
    static final List<String> COMMON = Arrays.asList(
            "minecraft:cobblestone", "minecraft:stone:0", "minecraft:sandstone:0", "minecraft:dirt:0",
            "minecraft:gravel", "minecraft:sand:0", "minecraft:netherrack", "minecraft:lapis_block",
            "minecraft:dye:4", "minecraft:coal", "minecraft:redstone", "minecraft:flint",
            "minecraft:rotten_flesh", "minecraft:poisonous_potato", "minecraft:wheat_seeds",
            "minecraft:bone", "minecraft:string", "minecraft:spider_eye");

    private DropList() {
    }

    public static boolean isPickaxe(ItemStack s) {
        return s != null && s.getItem() != null
                && (s.getItem() instanceof ItemPickaxe || s.getItem().getToolClasses(s).contains("pickaxe"));
    }

    /** The entry for a stack, or null for one that can never be on the list. */
    public static String key(ItemStack s) {
        if (s == null || s.getItem() == null || isPickaxe(s)) {
            return null;
        }
        Object name = Item.itemRegistry.getNameForObject(s.getItem());
        if (name == null) {
            return null;
        }
        return name + (s.getItem().getHasSubtypes() ? ":" + s.getMetadata() : "")
                + (s.hasDisplayName() || s.isItemEnchanted() ? "*" : "");
    }

    /** Whether the player has asked for this stack to be thrown away. */
    public static boolean wants(Collection<String> list, ItemStack s) {
        String k = key(s);
        return k != null && list != null && list.contains(k);
    }

    /** A stack to show for an entry, or null when nothing by that name exists. */
    public static ItemStack stackOf(String entry) {
        if (entry == null) {
            return null;
        }
        String e = entry.endsWith("*") ? entry.substring(0, entry.length() - 1) : entry;
        int meta = 0;
        int last = e.lastIndexOf(':');
        if (last > e.indexOf(':')) {
            try {
                meta = Integer.parseInt(e.substring(last + 1));
                e = e.substring(0, last);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        Item item = Item.getByNameOrId(e);
        return item == null ? null : new ItemStack(item, 1, meta);
    }

    /**
     * The list for someone coming from the old settings: four checkboxes by Danish
     * name, and a switch for dirt, gravel, sand and the like. The two switches for
     * wooden and stone tools are left behind on purpose. They could not be seen
     * anywhere, they were on, and they are what threw the pickaxes away.
     */
    static List<String> migrate(Collection<String> names, boolean blocks) {
        List<String> out = new ArrayList<String>();
        if (names != null && names.contains("Cobblestone") || blocks) {
            out.add("minecraft:cobblestone");
        }
        if (names != null) {
            if (names.contains("Sandstone")) {
                out.addAll(Arrays.asList("minecraft:sandstone:0", "minecraft:sandstone:1", "minecraft:sandstone:2"));
            }
            if (names.contains("Lapis Blok")) {
                out.add("minecraft:lapis_block");
            }
            if (names.contains("Lapis Lazuli")) {
                out.add("minecraft:dye:4");
            }
        }
        if (blocks) {
            out.addAll(Arrays.asList("minecraft:dirt:0", "minecraft:gravel", "minecraft:sand:0",
                    "minecraft:cobblestone_wall:0", "minecraft:flint", "minecraft:rotten_flesh",
                    "minecraft:poisonous_potato"));
        }
        return out;
    }
}
