package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemRecord;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.lang.reflect.Method;

/**
 * Opens crates, one after the other, with the key in the hand: a music disc or
 * a tripwire hook. When the hand is empty the next of the same kind is fetched,
 * also from the bag.
 */
public class AutoCrate {

    private static Method rightClickMethod = null;
    static {
        try {
            rightClickMethod = Minecraft.class.getDeclaredMethod("rightClickMouse");
            rightClickMethod.setAccessible(true);
        } catch (Throwable t1) {
            try {
                rightClickMethod = Minecraft.class.getDeclaredMethod("func_147121_ag");
                rightClickMethod.setAccessible(true);
            } catch (Throwable t2) {
                System.err.println("[CelleScanner] AutoCrate reflection failed to find rightClickMouse method: " + t2);
            }
        }
    }

    /** Crates opened since the game started. */
    static int opened = 0;
    private int tickCooldown = 0;
    private boolean guiWasOpen = false;

    private void rightClick() {
        try {
            if (rightClickMethod != null) {
                rightClickMethod.invoke(Minecraft.getMinecraft());
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }

        if (!MassiveOsFreakyAddons.config.autoCrateEnabled) {
            guiWasOpen = false;
            tickCooldown = 0;
            kind = null;
            slot = -1;
            fetched = 0;
            return;
        }

        // If a chest GUI is currently open, we are watching the opening animation.
        if (mc.currentScreen instanceof GuiChest) {
            guiWasOpen = true;
            tickCooldown = 1 + MassiveOsFreakyAddons.config.autoCratePauseTicks; // counted from when the screen closes
            return;
        }

        if (mc.currentScreen != null || AutoTrash.INSTANCE.isBusy()) {
            return; // the player's own screen, or the hotbar is in use
        }

        // GUI is closed. Handle transition from open to closed.
        if (guiWasOpen && mc.currentScreen == null) {
            guiWasOpen = false;
            opened++;
        }

        // Handle active click cooldown
        if (tickCooldown > 0) {
            tickCooldown--;
            return;
        }

        if (!key(mc)) {
            return;
        }

        // Verify player is looking at a block to click on
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            rightClick();
            // Fallback click timer: if the GUI doesn't open within 30 ticks (1.5s) due to a
            // lag/miss, click again.
            tickCooldown = 30;
        }
    }

    // ------------------------------------------------------------ the keys

    /** Refills in a row that the server put back again. */
    private static final int TRIES = 4;

    /** The key in use. A crate takes only its own, so no other kind is ever tried. */
    private ItemStack kind;
    /** Where in the hotbar it is, as this left it. */
    private int slot = -1;
    private int fetched;

    /** A music disc, or a tripwire hook: the server's legend keys. */
    static boolean isKey(ItemStack s) {
        return s != null && (s.getItem() instanceof ItemRecord || s.getItem() == Item.getItemFromBlock(Blocks.tripwire_hook));
    }

    private boolean same(ItemStack s) {
        return isKey(s) && s.getItem() == kind.getItem() && s.getMetadata() == kind.getMetadata()
                && s.getDisplayName().equals(kind.getDisplayName());
    }

    /** Is the key in the hand? If not, it is on its way there, or there are no more and this is over. */
    private boolean key(Minecraft mc) {
        InventoryPlayer inv = mc.thePlayer.inventory;
        ItemStack held = inv.getCurrentItem();
        // The one in the hand when it starts, and another one if you scroll to it yourself.
        // Not what a crate has just put in the empty hand.
        if (isKey(held) && (kind == null || inv.currentItem != slot && !same(held))) {
            kind = held.copy();
        }
        if (kind == null && !first(inv)) {
            return false;
        }
        if (same(held)) {
            slot = inv.currentItem;
            fetched = 0;
            return true;
        }
        for (int i = 0; i < 9; i++) {
            if (same(inv.mainInventory[i])) {
                inv.currentItem = slot = i;
                tickCooldown = 1;
                return false;
            }
        }
        for (int i = 9; i < 36; i++) {
            if (same(inv.mainInventory[i])) {
                if (++fetched > TRIES) {
                    stop("Nøglen kan ikke flyttes til hotbaren.");
                    return false;
                }
                // 9 to 35 have the same number in the inventory window. Mode 2 is the number key over the slot.
                mc.playerController.windowClick(0, i, place(inv), 2, mc.thePlayer);
                tickCooldown = 6 + (int) (Math.random() * 6);
                return false;
            }
        }
        stop("Ikke flere af den nøgle.");
        return false;
    }

    /** With no key in the hand: the first in the hotbar, or the only kind in the bag. */
    private boolean first(InventoryPlayer inv) {
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.mainInventory[i];
            if (!isKey(s)) {
                continue;
            }
            if (kind == null) {
                kind = s.copy();
                if (i < 9) {
                    return true;
                }
            } else if (!same(s)) {
                stop("Hold den nøgle, kassen skal bruge.");
                return false;
            }
        }
        if (kind == null) {
            stop("Du har ingen nøgler.");
        }
        return kind != null;
    }

    /** An empty place in the hotbar, else where the last key was. */
    private int place(InventoryPlayer inv) {
        if (inv.getCurrentItem() == null) {
            return inv.currentItem;
        }
        for (int i = 0; i < 9; i++) {
            if (inv.mainInventory[i] == null) {
                return i;
            }
        }
        return slot >= 0 ? slot : inv.currentItem;
    }

    private void stop(String why) {
        MassiveOsFreakyAddons.config.autoCrateEnabled = false;
        MassiveOsFreakyAddons.config.save();
        kind = null;
        Toasts.show("Auto Crate", why + " Slukket.");
    }
}
