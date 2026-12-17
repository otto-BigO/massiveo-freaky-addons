package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.Random;

/**
 * Auto drop: throws away what the player has put on the {@link DropList}, and
 * nothing else.
 *
 * Something in the hotbar is thrown the way a player does it, by holding it and
 * pressing Q. That takes two ticks, and has to: the server only hears which slot
 * is held once a tick, so choosing a slot and dropping at once throws what was
 * in the hand before. With a pickaxe in it, that was the pickaxe.
 *
 * Something further back in the bag is thrown with a click in the inventory. A
 * server may refuse that and put the stack back. Asking again five times a
 * second for ever is what this used to do, so now it notices and leaves it.
 */
public class AutoTrash {

    public static final AutoTrash INSTANCE = new AutoTrash();

    /** While mining, wait for a fair stack: changing slot for every stone is a lot of changing. */
    private static final int FAIR_STACK = 16;
    private static final int FEW_FREE = 4;
    private static final int REFUSALS = 3;
    private static final long REFUSED_PAUSE = 60000;

    private final Random random = new Random();
    private long nextDrop = 0;

    // The hotbar drop in progress: the slot it is in, and the one to go back to.
    private int slot = -1;
    private int back = -1;
    private String what = null;

    private long waitingSince = 0;   // for the hand to be free
    private long forceUntil = 0;     // someone needs the room, whatever the setting says

    // What the last drop should have done, looked at a second later.
    private int checkSlot = -1;
    private String checkKey = null;
    private int checkSize = 0;
    private long checkAt = 0;
    private final int[] refused = new int[2];        // 0 hotbar, 1 bag
    private final long[] refusedUntil = new long[2];
    private boolean toldRefused = false;

    private int lastCount = -1;
    private long countChanged = 0;

    private AutoTrash() {
    }

    /** True for the two ticks it has the hotbar. Everything else that picks slots waits. */
    public boolean isBusy() {
        return slot >= 0;
    }

    /**
     * Room is needed now, for a pickaxe that has just been paid for. Throws from
     * the list even when auto drop is off. False when there is nothing to throw.
     */
    public boolean makeRoom(Minecraft mc) {
        if (isBusy()) {
            return true;
        }
        forceUntil = System.currentTimeMillis() + 1500;
        return find(mc, true, System.currentTimeMillis()) >= 0;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (cfg == null || mc.thePlayer == null || mc.playerController == null) {
            slot = -1;
            checkSlot = -1;
            return;
        }
        InventoryPlayer inv = mc.thePlayer.inventory;
        long now = System.currentTimeMillis();

        if (slot >= 0) {
            finish(mc, inv, cfg, now);
            return;
        }
        if (checkSlot >= 0 && now >= checkAt) {
            check(mc, inv);
        }

        boolean forced = now < forceUntil;
        if (!cfg.autoTrashEnabled && !forced) {
            return;
        }
        if (now < nextDrop || mc.currentScreen != null || mc.thePlayer.isDead
                || mc.thePlayer.isUsingItem() || AutoEat.isEating() || mc.thePlayer.fishEntity != null
                || mc.thePlayer.capabilities.isCreativeMode) {
            return;
        }

        int found = find(mc, forced, now);
        if (found < 0) {
            waitingSince = 0;
            return;
        }
        if (found >= 9) {
            ItemStack s = inv.mainInventory[found];
            watch(found, s, now);
            // 9 to 35 have the same number in the inventory window. Button 1 is the whole stack.
            mc.playerController.windowClick(0, found, 1, 4, mc.thePlayer);
            pause(now);
            return;
        }
        // Halfway through a block is a bad time to change what is in the hand.
        if (waitingSince == 0) {
            waitingSince = now;
        }
        if (!forced && mc.playerController.getIsHittingBlock() && now - waitingSince < 2000) {
            return;
        }
        waitingSince = 0;
        slot = found;
        back = inv.currentItem;
        what = DropList.key(inv.mainInventory[found]);
        inv.currentItem = found;
    }

    /** The second tick: the server knows what is held now, so throw it and go back. */
    private void finish(Minecraft mc, InventoryPlayer inv, CelleConfig cfg, long now) {
        ItemStack held = inv.getCurrentItem();
        // Only if it is still the very thing chosen a tick ago. The wheel may have
        // been turned, or the stack moved.
        boolean same = inv.currentItem == slot && mc.currentScreen == null
                && DropList.wants(cfg.dropList, held) && DropList.key(held).equals(what);
        if (same) {
            watch(slot, held, now);
            mc.thePlayer.dropOneItem(true);
        }
        if (inv.currentItem == slot) {
            inv.currentItem = back;
        }
        slot = -1;
        pause(now);
    }

    private void pause(long now) {
        nextDrop = now + 180 + random.nextInt(120);
    }

    /** The next slot (0 to 35) with something to throw, or -1. The bag comes first: it costs nothing. */
    private int find(Minecraft mc, boolean forced, long now) {
        ItemStack[] inv = mc.thePlayer.inventory.mainInventory;
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        int free = 0, count = 0;
        for (ItemStack s : inv) {
            if (s == null) {
                free++;
            } else if (DropList.wants(cfg.dropList, s)) {
                count += s.stackSize;
            }
        }
        if (count != lastCount) {
            lastCount = count;
            countChanged = now;
        }
        if (count == 0) {
            return -1;
        }
        boolean all = forced || free <= FEW_FREE || now - countChanged > 3000;
        for (int n = 0; n < 36; n++) {
            int i = (n + 9) % 36;
            ItemStack s = inv[i];
            if (now < refusedUntil[i < 9 ? 0 : 1] || !DropList.wants(cfg.dropList, s)) {
                continue;
            }
            if (all || s.stackSize >= Math.min(FAIR_STACK, s.getMaxStackSize())) {
                return i;
            }
        }
        return -1;
    }

    private void watch(int i, ItemStack s, long now) {
        checkSlot = i;
        checkKey = DropList.key(s);
        checkSize = s.stackSize;
        checkAt = now + 1000;
    }

    /** Did it go? A stack back in its slot as big as it was is the server saying no. */
    private void check(Minecraft mc, InventoryPlayer inv) {
        ItemStack s = inv.mainInventory[checkSlot];
        int way = checkSlot < 9 ? 0 : 1;
        boolean back = s != null && s.stackSize >= checkSize && checkKey != null && checkKey.equals(DropList.key(s));
        checkSlot = -1;
        if (!back) {
            refused[way] = 0;
            return;
        }
        if (++refused[way] < REFUSALS) {
            return;
        }
        refused[way] = 0;
        refusedUntil[way] = System.currentTimeMillis() + REFUSED_PAUSE;
        if (!toldRefused) {
            toldRefused = true;
            Toasts.say(way == 1
                    ? "§eAuto drop: serveren lægger tingene tilbage i tasken. Læg dem i hotbaren, så bliver de smidt."
                    : "§eAuto drop: serveren lader ikke tingene blive smidt her. Prøver igen om lidt.");
        }
    }
}
