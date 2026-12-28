package com.otto.cellescanner;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The player's own list for {@link BigItems}. An entry is a kind of item, and
 * what it must have on it at the least:
 *
 *   minecraft:diamond_sword                              every diamond sword
 *   minecraft:diamond_sword|sharpness=5,fire_aspect=2    those with at least that
 *   minecraft:diamond_sword|sharpness=5|Dragen           and with that name
 *
 * The word "any" among them asks for an enchantment, whichever it is.
 * FreakyVille writes some enchantments as plain text on the item, so that is
 * read as well as the real ones.
 */
final class BigList {

    static final int MOST = 45;
    private static final Pattern IN_TEXT = Pattern.compile("([\\p{L} ]+?)\\s*:?\\s+([IVXivx]+|\\d+)");
    /** The name of each enchantment by its number. */
    private static final Map<Integer, String> NAMES = new HashMap<Integer, String>();

    private BigList() {
    }

    static final String ANY = "any";

    static Map<Integer, String> names() {
        if (NAMES.isEmpty()) {
            for (ResourceLocation at : Enchantment.func_181077_c()) {
                NAMES.put(Enchantment.getEnchantmentByLocation(at.toString()).effectId, at.getResourcePath());
            }
        }
        return NAMES;
    }

    private static String plain(String s) {
        return s.replaceAll("(?i)§[0-9a-fk-or]", "").trim();
    }

    private static String word(String s) {
        String w = plain(s).toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", "_");
        return w.equals("beskyttelse") ? "protection" : w.equals("skarphed") ? "sharpness" : w;
    }

    private static int number(String s) {
        return s.matches("\\d+") ? s.length() > 6 ? 0 : Integer.parseInt(s) : ArmorProtection.roman(s);
    }

    /** What is on an item, real or written on it, with the level. */
    static Map<String, Integer> enchants(ItemStack s) {
        Map<String, Integer> all = new TreeMap<String, Integer>();
        if (!s.hasTagCompound()) {
            return all;
        }
        for (Map.Entry<Integer, Integer> e : EnchantmentHelper.getEnchantments(s).entrySet()) {
            String n = names().get(e.getKey());
            if (n != null) {
                all.put(n, e.getValue());
            }
        }
        NBTTagList lore = s.getTagCompound().getCompoundTag("display").getTagList("Lore", 8);
        for (int i = 0; i < lore.tagCount(); i++) {
            for (String part : plain(lore.getStringTagAt(i)).split(",")) {
                Matcher m = IN_TEXT.matcher(part.trim());
                if (m.matches() && names().containsValue(word(m.group(1)))) {
                    Integer had = all.get(word(m.group(1)));
                    int n = number(m.group(2));
                    if (n > 0 && (had == null || had < n)) {
                        all.put(word(m.group(1)), n);
                    }
                }
            }
        }
        return all;
    }

    /** Every item of the same kind, or null. */
    static String kind(ItemStack s) {
        Object name = s == null || s.getItem() == null ? null : Item.itemRegistry.getNameForObject(s.getItem());
        return name == null ? null : name + (s.getItem().getHasSubtypes() ? ":" + s.getMetadata() : "");
    }

    /** This very item: its kind, its enchantments and its name. */
    static String exact(ItemStack s) {
        String k = kind(s);
        if (k == null) {
            return null;
        }
        return entry(k, enchants(s), nameOf(s));
    }

    /** An entry out of its parts; the name may be empty. */
    static String entry(String kind, Map<String, Integer> on, String name) {
        String o = join(on);
        return o.isEmpty() && name.isEmpty() ? kind : kind + "|" + o + (name.isEmpty() ? "" : "|" + name);
    }

    static String nameOf(ItemStack s) {
        return s.hasDisplayName() ? plain(s.getDisplayName()).replace('|', ' ') : "";
    }

    private static String join(Map<String, Integer> on) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : on.entrySet()) {
            b.append(b.length() == 0 ? "" : ",").append(e.getKey()).append('=').append(e.getValue());
        }
        return b.toString();
    }

    static Map<String, Integer> split(String on) {
        Map<String, Integer> all = new LinkedHashMap<String, Integer>();
        for (String e : on.split(",")) {
            int at = e.indexOf('=');
            if (at > 0 && e.substring(at + 1).matches("\\d{1,6}")) {
                all.put(e.substring(0, at), Integer.parseInt(e.substring(at + 1)));
            }
        }
        return all;
    }

    static boolean matches(String entry, ItemStack s) {
        String k = kind(s);
        if (k == null || entry == null) {
            return false;
        }
        String[] p = entry.split("\\|", 3);
        if (!k.equals(p[0]) && !(s.getItem().getHasSubtypes() && k.equals(p[0] + ":" + s.getMetadata()))) {
            return false;
        }
        if (p.length > 2 && !p[2].equals(nameOf(s))) {
            return false;
        }
        if (p.length > 1 && !p[1].isEmpty()) {
            Map<String, Integer> has = enchants(s);
            for (Map.Entry<String, Integer> e : split(p[1]).entrySet()) {
                if (e.getKey().equals(ANY)) {
                    if (has.isEmpty() && !s.isItemEnchanted()) {
                        return false;
                    }
                    continue;
                }
                Integer n = has.get(e.getKey());
                if (n == null || n < e.getValue()) {
                    return false;
                }
            }
        }
        return true;
    }

    static boolean has(Collection<String> list, ItemStack s) {
        if (list != null && !list.isEmpty()) {
            for (String e : list) {
                if (matches(e, s)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Something to show for an entry, or null when there is no such item. */
    static ItemStack stackOf(String entry) {
        if (entry == null) {
            return null;
        }
        String[] p = entry.split("\\|", 3);
        ItemStack s = DropList.stackOf(p[0]);
        if (s != null && p.length > 1) {
            for (Map.Entry<String, Integer> e : split(p[1]).entrySet()) {
                Enchantment of = Enchantment.getEnchantmentByLocation(e.getKey());
                if (of != null) {
                    s.addEnchantment(of, e.getValue());
                } else if (e.getKey().equals(ANY) && !s.isItemEnchanted()) {
                    s.setTagInfo("ench", new NBTTagList()); // the shine, and nothing else
                }
            }
        }
        if (s != null && p.length > 2) {
            s.setStackDisplayName(p[2]);
        }
        return s;
    }

    /** What an entry asks for, one line for each enchantment. */
    static List<String> lines(String entry) {
        List<String> l = new ArrayList<String>();
        String[] p = entry.split("\\|", 3);
        if (p.length > 1) {
            for (Map.Entry<String, Integer> e : split(p[1]).entrySet()) {
                Enchantment of = Enchantment.getEnchantmentByLocation(e.getKey());
                l.add(of == null ? "Enchanted" : of.getTranslatedName(e.getValue()) + "+");
            }
        }
        return l;
    }
}
