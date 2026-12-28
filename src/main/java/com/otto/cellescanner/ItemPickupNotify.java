package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * A small SkyHanni-style item pickup log in the bottom-right: when items enter
 * your inventory, a "+N Item" line appears and fades out. Detected by diffing
 * the inventory each tick (increase = pickup), so it works client-side and
 * doesn't false-trigger on just moving items around.
 */
public class ItemPickupNotify {

    public static int lastWidth = 96;
    public static int lastHeight = 44;

    private static final long LIFETIME_MS = 4000L;
    private static final long FADE_MS = 800L;
    private static final long MERGE_MS = 3000L;  // add to an existing line if the same item comes again soon
    private static final int MAX_LINES = 6;

    private final Map<String, Integer> prev = new HashMap<String, Integer>();
    private static long shownAt;
    private boolean primed = false;
    private int tick = 0;
    private final List<Entry> entries = new ArrayList<Entry>();

    static final class Entry {
        String key;
        String name;
        int count;
        long time;
        int color;

        String line() {
            return (count > 0 ? "+" : "") + count + " " + name;
        }

        /** For the box editor. */
        static Entry sample(String name, int count, ThemeKey colour) {
            Entry e = new Entry();
            e.name = name;
            e.count = count;
            e.color = colour.get();
            e.time = System.currentTimeMillis();
            return e;
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !MassiveOsFreakyAddons.config.itemPickupEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.thePlayer.inventory == null) {
            primed = false;
            prev.clear();
            return;
        }
        if (++tick % 2 != 0) {
            return;
        }

        Map<String, Integer> cur = new HashMap<String, Integer>();
        Map<String, ItemStack> repr = new HashMap<String, ItemStack>();
        for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            if (s == null) {
                continue;
            }
            String key = keyOf(s);
            Integer c = cur.get(key);
            cur.put(key, (c == null ? 0 : c) + s.stackSize);
            if (!repr.containsKey(key)) {
                repr.put(key, s);
            }
        }

        if (primed) {
            java.util.Set<String> allKeys = new java.util.HashSet<String>();
            allKeys.addAll(prev.keySet());
            allKeys.addAll(cur.keySet());

            for (String k : allKeys) {
                int before = prev.containsKey(k) ? prev.get(k) : 0;
                int after = cur.containsKey(k) ? cur.get(k) : 0;
                int delta = after - before;
                if (delta != 0) {
                    addTransaction(k, repr.get(k), delta);
                }
            }
        }
        prev.clear();
        prev.putAll(cur);
        primed = true;
    }

    private static String keyOf(ItemStack s) {
        // For tools/armor the "damage" is durability, not a variant - excluding it
        // means losing durability (e.g. mining with a pickaxe) isn't mistaken for
        // picking up a new one. For everything else the damage is the subtype
        // (wool colour, dye, etc.) so it stays part of the identity.
        int meta = s.isItemStackDamageable() ? 0 : s.getItemDamage();
        return Item.getIdFromItem(s.getItem()) + ":" + meta + ":" + s.getDisplayName();
    }

    private int getRarityColor(String displayName, ItemStack stack) {
        if (stack != null) {
            Item item = stack.getItem();
            if (item == net.minecraft.init.Items.skull
                    || item instanceof net.minecraft.item.ItemRecord) {
                return ThemeKey.ITEM_BEST.get();
            }
            if (item == net.minecraft.init.Items.diamond
                    || item == net.minecraft.init.Items.emerald
                    || item == Item.getItemFromBlock(net.minecraft.init.Blocks.diamond_block)
                    || item == Item.getItemFromBlock(net.minecraft.init.Blocks.emerald_block)) {
                return ThemeKey.ITEM_RARE.get();
            }
        }

        String lower = displayName.toLowerCase();

        // 1. Legendary (gold) - Player heads, key music discs
        if (lower.contains("hoved")
                || lower.contains("head")
                || lower.contains("skalle")
                || lower.contains("polet")
                || lower.contains("nøgle")
                || lower.contains("key")
                || lower.contains("crate")) {
            return ThemeKey.ITEM_BEST.get();
        }

        // 2. Rare (blue) - Diamonds, emeralds, and diamond items
        if (lower.contains("diamond")
                || lower.contains("diamant")
                || lower.contains("emerald")
                || lower.contains("smaragd")) {
            return ThemeKey.ITEM_RARE.get();
        }

        // 3. Uncommon (light grey) - Iron, gold, coal blocks, redstone, lapis, tools/armor
        if (lower.contains("jern")
                || lower.contains("iron")
                || lower.contains("guld")
                || lower.contains("gold")
                || lower.contains("redstone")
                || lower.contains("lapis")
                || lower.contains("kul")
                || lower.contains("coal")
                || lower.contains("sværd")
                || lower.contains("sword")
                || lower.contains("økse")
                || lower.contains("axe")
                || lower.contains("hakke")
                || lower.contains("pickaxe")
                || lower.contains("skovl")
                || lower.contains("shovel")
                || lower.contains("hjelm")
                || lower.contains("helmet")
                || lower.contains("brystplade")
                || lower.contains("chestplate")
                || lower.contains("bukser")
                || lower.contains("leggings")
                || lower.contains("støvler")
                || lower.contains("boots")) {
            return ThemeKey.ITEM_GOOD.get();
        }

        // 4. Common (grey) - Blocks (Cobble, Sandstone, etc.)
        return ThemeKey.ITEM_PLAIN.get();
    }

    private void addTransaction(String key, ItemStack stack, int delta) {
        long now = System.currentTimeMillis();
        for (Entry e : entries) {
            boolean sameSign = (delta > 0 && e.count > 0) || (delta < 0 && e.count < 0);
            if (e.key.equals(key) && sameSign && now - e.time < MERGE_MS) {
                e.count += delta;
                e.time = now;
                return;
            }
        }
        Entry e = new Entry();
        e.key = key;

        String[] parts = key.split(":", 3);
        String displayName = parts.length > 2 ? parts[2] : "Ukendt";
        e.name = EnumChatFormatting.getTextWithoutFormattingCodes(displayName);

        e.count = delta;
        e.time = now;
        e.color = (delta > 0) ? getRarityColor(displayName, stack) : ThemeKey.ITEM_LOST.get();
        entries.add(e);
        while (entries.size() > MAX_LINES) {
            entries.remove(0);
        }
    }

    @SubscribeEvent
    public void onRender(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL
                || !MassiveOsFreakyAddons.config.itemPickupEnabled || entries.isEmpty()
                || Minecraft.getMinecraft().gameSettings.showDebugInfo) {
            return;
        }
        try {
            render();
        } catch (Throwable ignored) {
        }
    }

    /** How much of the bottom right corner the log takes up, so the messages there go above it. */
    static int space(ScaledResolution sr) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (shownAt + LIFETIME_MS < System.currentTimeMillis() || !Boolean.TRUE.equals(c.itemPickupEnabled)) {
            return 0;
        }
        boolean corner = c.itemPickupX == null || (c.itemPickupX + lastWidth > sr.getScaledWidth() - 160
                && c.itemPickupY != null && c.itemPickupY + lastHeight > sr.getScaledHeight() - 60);
        return corner ? Math.round(lastHeight * c.itemPickupScale) + 12 : 0;
    }

    private void render() {
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer fr = FontGl.now();
        ScaledResolution sr = new ScaledResolution(mc);
        long now = System.currentTimeMillis();

        Iterator<Entry> it = entries.iterator();
        while (it.hasNext()) {
            if (now - it.next().time > LIFETIME_MS) {
                it.remove();
            }
        }
        if (entries.isEmpty()) {
            return;
        }

        GlStateManager.enableBlend();
        canvas.begin(fr, 1f);
        Sheet sheet = sheet(canvas, entries, now);
        int boxW = sheet.needW(0), boxH = sheet.needH(0);
        for (Entry e : entries) {
            shownAt = Math.max(shownAt, e.time);
        }
        lastWidth = Math.max(96, boxW - 8);
        lastHeight = Math.max(20, boxH - 5);
        float scale = MassiveOsFreakyAddons.config.itemPickupScale;
        int sw = sr.getScaledWidth();
        int sh = sr.getScaledHeight();
        int x = MassiveOsFreakyAddons.config.itemPickupX != null ? MassiveOsFreakyAddons.config.itemPickupX : Math.round(sw - (boxW - 8) * scale - 8);
        int y = MassiveOsFreakyAddons.config.itemPickupY != null ? MassiveOsFreakyAddons.config.itemPickupY : Math.round(sh - (boxH - 5) * scale - 8);

        HudSpots.seen("Item-log", Math.round(x - 4 * scale), Math.round(y - 3 * scale), Math.round(x + (boxW - 4) * scale),
                Math.round(y + (boxH - 3) * scale), (l, t) -> {
                    float s = MassiveOsFreakyAddons.config.itemPickupScale;
                    MassiveOsFreakyAddons.config.itemPickupX = Math.round(l + 4 * s);
                    MassiveOsFreakyAddons.config.itemPickupY = Math.round(t + 3 * s);
                });
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0f);
        GlStateManager.scale(scale, scale, 1f);
        GlStateManager.translate((float) -x, (float) -y, 0f);
        sheet.draw(new Box(x - 4, y - 3, boxW, boxH));
        GlStateManager.popMatrix();
        GlStateManager.color(1f, 1f, 1f, 1f);
        // Blend was switched on above and has to be switched off again. Left
        // on, it is inherited by whatever the game draws next, which is how a
        // HUD overlay ends up quietly changing how unrelated elements look
        // while these notifications happen to be on screen.
        GlStateManager.disableBlend();
    }

    private final HubGl canvas = new HubGl();

    /** Newest first. The box is there until the last of them fades. */
    static Sheet sheet(HubCanvas c, List<Entry> entries, long now) {
        int line = Size.ITEMS_LINE.get(), widest = 0;
        for (Entry e : entries) {
            widest = Math.max(widest, c.textWidth(e.line()));
        }
        Sheet s = new Sheet(c, Surface.ITEMS);
        if (entries.get(entries.size() - 1).time > now - LIFETIME_MS + FADE_MS) {
            s.card(Part.ITEMS_CARD, Style.hudBack());
        }
        return s.add(Part.ITEMS_LIST, widest, entries.size() * line - 2, b -> {
            int y = b.y;
            for (int i = entries.size() - 1; i >= 0; i--) {
                Entry e = entries.get(i);
                float there = Math.min(1f, (LIFETIME_MS - (now - e.time)) / (float) FADE_MS);
                if (there > 0.03f) {
                    c.shadow(e.line(), b.x, y, Math.max(8, (int) (there * 255)) << 24 | e.color & 0xFFFFFF);
                }
                y += line;
            }
        });
    }
}
