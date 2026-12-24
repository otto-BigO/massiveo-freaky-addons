package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFishFood;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;

/**
 * Shared auto-eat used by both the Auto Mine bot and Walk to celle, so neither
 * starves (sprinting drains hunger). Eats a food item from the hotbar when hunger
 * drops, holds right-click until full, and restores the previously held slot. It
 * only ever holds an ItemFood - it never moves items (which the server flags).
 *
 * {@link #tick} returns true while it's actively eating, so the caller holds still.
 */
public final class AutoEat {

    private static final int EAT_BELOW = 16;
    private static final int EAT_FULL = 20;

    private static boolean eating = false;
    private static int prevSlot = -1;

    private AutoEat() {
    }

    /** Eat if hungry. Returns true while eating (the caller should hold still). */
    public static boolean tick(Minecraft mc) {
        if (mc.thePlayer == null || mc.thePlayer.inventory == null) {
            return false;
        }
        int food = mc.thePlayer.getFoodStats().getFoodLevel();
        if (!eating) {
            if (food > EAT_BELOW) {
                return false;
            }
            int slot = findFoodSlot(mc);
            if (slot < 0) {
                return false; // no food in the hotbar - nothing we can do
            }
            eating = true;
            prevSlot = mc.thePlayer.inventory.currentItem;
            mc.thePlayer.inventory.currentItem = slot;
        }

        ItemStack held = mc.thePlayer.inventory.getCurrentItem();
        boolean holdingFood = isMeal(held);
        if (food >= EAT_FULL) {
            stop(mc);
            return false;
        }
        if (!holdingFood) {
            int slot = findFoodSlot(mc); // ate the whole stack - grab another
            if (slot < 0) {
                stop(mc);
                return false;
            }
            mc.thePlayer.inventory.currentItem = slot;
        }

        BotKeys.set(mc.gameSettings.keyBindUseItem.getKeyCode(), true);
        return true;
    }

    /** Hungry, and nothing in the hotbar to eat. */
    static boolean outOfFood(Minecraft mc) {
        return !eating && mc.thePlayer.getFoodStats().getFoodLevel() <= EAT_BELOW && findFoodSlot(mc) < 0;
    }

    public static void stop(Minecraft mc) {
        if (!eating) {
            return; // not ours to let go of: the player may be holding it
        }
        if (mc.gameSettings != null) {
            BotKeys.set(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
        }
        if (prevSlot >= 0 && mc.thePlayer != null) {
            mc.thePlayer.inventory.currentItem = prevSlot;
        }
        prevSlot = -1;
        eating = false;
    }

    public static boolean isEating() {
        return eating;
    }

    /**
     * Food worth eating without being asked. Not what makes you ill, and not
     * golden apples: those are for a fight, and worth more than the hunger.
     */
    static boolean isMeal(ItemStack s) {
        if (s == null || !(s.getItem() instanceof ItemFood)) {
            return false;
        }
        Item i = s.getItem();
        return i != Items.rotten_flesh && i != Items.spider_eye && i != Items.poisonous_potato
                && i != Items.golden_apple && !(i == Items.chicken)
                && !(i == Items.fish && s.getMetadata() == ItemFishFood.FishType.PUFFERFISH.getMetadata());
    }

    /**
     * The most filling meal in the hotbar (just a held-item change, never a moved
     * item), or -1.
     */
    private static int findFoodSlot(Minecraft mc) {
        ItemStack[] inv = mc.thePlayer.inventory.mainInventory;
        int best = -1, bestHeal = -1;
        for (int i = 0; i < 9; i++) {
            if (isMeal(inv[i])) {
                int heal = ((ItemFood) inv[i].getItem()).getHealAmount(inv[i]);
                if (heal > bestHeal) {
                    best = i;
                    bestHeal = heal;
                }
            }
        }
        return best;
    }
}
