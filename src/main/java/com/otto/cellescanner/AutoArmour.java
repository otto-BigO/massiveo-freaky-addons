package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * One key puts the armour in the hotbar on, and takes it off again.
 *
 * It presses the game's own keys instead of sending anything itself, so what
 * leaves for the server is what your own fingers would have sent, in the same
 * order: on is the number key and a right click for each piece, off is the
 * inventory key and a number key over each piece. Either way it can also be one
 * piece for each press. The pauses are a hand's
 * ({@link Hands}). When the server puts a piece back it stops, and never tries
 * again by itself.
 */
public final class AutoArmour {

    public static final AutoArmour INSTANCE = new AutoArmour();

    private enum Step { IDLE, PICK, USE, WORN, BACK, OPEN, TAKE, CLOSE, CHECK }

    /** How long something in the way is waited for. */
    private static final int PATIENCE = 40;

    /** The names of the speeds and the orders, as the settings have them. */
    static final String[] SPEEDS = {"Rolig", "Normal", "Hurtig"}, ORDERS = {"Blandet", "Hjelm", "Støvler"};
    /** How much of a calm hand's pause each speed takes, and how often it hesitates. */
    private static final double[] PACE = {1.0, 0.6, 0.35}, HESITATES = {0.1, 0.07, 0.04};

    private final Hands hands = new Hands(new java.util.Random());
    private Step step = Step.IDLE;
    private int wait, patience, moved, before, slot, type;
    private boolean puttingOn, upwards;
    /** What has been put on or taken off this time, by armour slot: 0 the boots, 3 the helmet. */
    private final boolean[] done = new boolean[4];
    /** Where in the hotbar each piece was, so it goes back there. */
    private final int[] home = {-1, -1, -1, -1};

    private AutoArmour() {
    }

    /** The key: on, off, or stop when it is in the middle of it. */
    public void press() {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP me = mc.thePlayer;
        if (me == null || mc.currentScreen != null) {
            return;
        }
        if (step != Step.IDLE && step != Step.CHECK) {
            step = Step.IDLE;
            return;
        }
        if (me.capabilities.isCreativeMode || me.isSpectator()) {
            say("Virker kun i survival.");
            return;
        }
        java.util.Arrays.fill(done, false);
        moved = 0;
        patience = PATIENCE;
        before = me.inventory.currentItem;
        // One piece a press: with some of it off already, the rest is to come off too, not to go on again.
        boolean more = !puttingOn && cfg().autoArmourOffOne && wearing(me);
        if (!more && next(me) >= 0) {
            puttingOn = true;
            step = Step.PICK;
            wait = hands.pick("start", 1.0, 0, 2);
        } else if (wearing(me)) {
            puttingOn = false;
            upwards = cfg().autoArmourOrder == 0 ? hands.slips(0.3) : cfg().autoArmourOrder == 2;
            step = Step.OPEN;
            wait = hands.pick("start", 1.0, 0, 2);
        } else {
            say("Ingen rustning i hotbaren.");
        }
    }

    boolean busy() {
        return step != Step.IDLE;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.START || step == Step.IDLE) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP me = mc.thePlayer;
        if (me == null || me.isDead || me.getHealth() <= 0f) {
            step = Step.IDLE;
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        switch (step) {
            case PICK: case USE: case WORN: case BACK:
                if (mc.currentScreen != null) {
                    step = Step.IDLE; // you opened something: yours goes first
                    return;
                }
                putOn(mc, me);
                return;
            case OPEN: case TAKE: case CLOSE:
                takeOff(mc, me);
                return;
            default:
                check(me);
        }
    }

    private void putOn(Minecraft mc, EntityPlayerSP me) {
        if (step == Step.PICK) {
            if (refused(me)) {
                return;
            }
            slot = cfg().autoArmourOnOne && moved > 0 ? -1 : next(me);
            if (slot < 0) {
                step = Step.BACK;
                wait = pause("back", 2.4, 1, 6);
                return;
            }
            type = kind(me.inventory.mainInventory[slot]);
            KeyBinding.onTick(mc.gameSettings.keyBindsHotbar[slot].getKeyCode());
            step = Step.USE;
            wait = pause("aim", 1.8, 1, 5);
        } else if (step == Step.USE) {
            if (me.inventory.currentItem != slot || kind(me.inventory.mainInventory[slot]) != type) {
                step = Step.IDLE; // you scrolled away or moved it
                return;
            }
            if (me.isUsingItem() || !clear(mc)) {
                if (--patience <= 0) {
                    say("Peg et andet sted hen, og tryk igen.");
                    step = Step.IDLE;
                }
                return;
            }
            KeyBinding.onTick(mc.gameSettings.keyBindUseItem.getKeyCode());
            step = Step.WORN;
        } else if (step == Step.WORN) {
            home[type] = slot;
            done[type] = true;
            if (me.inventory.armorInventory[type] == null) {
                back(mc, me);
                say("Den kunne ikke tages på.");
                step = Step.IDLE;
                return;
            }
            moved++;
            step = Step.PICK;
            wait = pause("next", 1.8, 0, 5);
        } else {
            back(mc, me);
            finish(me);
        }
    }

    private void takeOff(Minecraft mc, EntityPlayerSP me) {
        if (step == Step.OPEN) {
            KeyBinding.onTick(mc.gameSettings.keyBindInventory.getKeyCode());
            step = Step.TAKE;
            wait = pause("look", 5.5, 3, 11); // find the first piece with the mouse
            return;
        }
        // LabyMod may have its own inventory screen, so not the exact class.
        if (!(mc.currentScreen instanceof GuiContainer) || me.openContainer != me.inventoryContainer) {
            step = Step.IDLE; // you closed it, or something else is open
            return;
        }
        if (step == Step.CLOSE) {
            me.closeScreen();
            finish(me);
            return;
        }
        if (me.inventory.getItemStack() != null) {
            step = Step.IDLE; // you are holding something yourself
            return;
        }
        type = -1;
        for (int i = 0; i < 4; i++) {
            int t = upwards ? i : 3 - i;
            if (me.inventory.armorInventory[t] != null && !done[t] && !(cfg().autoArmourOffOne && moved > 0)) {
                type = t;
                break;
            }
        }
        if (type < 0 || me.inventory.getFirstEmptyStack() < 0) {
            if (type >= 0) {
                say("Ikke plads til resten.");
            }
            step = Step.CLOSE;
            wait = pause("close", 3.4, 2, 8);
            return;
        }
        int to = cfg().autoArmourToBag ? -1 : free(me, type);
        if (to >= 0) {
            mc.playerController.windowClick(me.inventoryContainer.windowId, 8 - type, to, 2, me); // its number key
        } else {
            mc.playerController.windowClick(me.inventoryContainer.windowId, 8 - type, 0, 1, me); // shift-click: into the bag
        }
        done[type] = true;
        moved++;
        wait = pause("take", 3.4, 2, 8);
    }

    /** Back to the sword, unless you have scrolled somewhere else yourself. */
    private void back(Minecraft mc, EntityPlayerSP me) {
        if (cfg().autoArmourBack && mc.currentScreen == null && done(me.inventory.currentItem)) {
            KeyBinding.onTick(mc.gameSettings.keyBindsHotbar[before].getKeyCode());
        }
    }

    private void finish(EntityPlayerSP me) {
        step = Step.CHECK;
        NetworkPlayerInfo i = me.sendQueue.getPlayerInfo(me.getUniqueID());
        wait = 10 + (i == null ? 0 : Math.min(20, i.getResponseTime() / 50));
    }

    /** The server has had time to answer: is it as it was left? */
    private void check(EntityPlayerSP me) {
        if (refused(me)) {
            return;
        }
        step = Step.IDLE;
        if (moved > 0 && cfg().autoArmourTell) {
            say((puttingOn ? "På: " : "Af: ") + moved);
        }
    }

    /** Has the server put a piece back? Then this is over, with no second try. */
    private boolean refused(EntityPlayerSP me) {
        for (int t = 0; t < 4; t++) {
            if (done[t] && me.inventory.armorInventory[t] == null == puttingOn) {
                step = Step.IDLE;
                if (puttingOn) {
                    back(Minecraft.getMinecraft(), me);
                }
                say("Serveren satte rustningen tilbage.");
                return true;
            }
        }
        return false;
    }

    /** A pause, and now and then a longer one, as when the finger has to look for the key. */
    private int pause(String what, double usual, int least, int most) {
        double pace = PACE[cfg().autoArmourSpeed];
        return hands.pick(what, usual * pace, (int) Math.ceil(least * pace), (int) Math.ceil(most * pace))
                + (hands.slips(HESITATES[cfg().autoArmourSpeed]) ? hands.pick("slow", 4.0 * pace, 1, (int) Math.ceil(8 * pace)) : 0);
    }

    /** The next hotbar slot with a piece for an empty place, from the left or in the order chosen. */
    private int next(EntityPlayer me) {
        int order = cfg().autoArmourOrder;
        for (int k = 0; order != 0 && k < 4; k++) {
            int i = next(me, order == 1 ? 3 - k : k);
            if (i >= 0) {
                return i;
            }
        }
        return order == 0 ? next(me, -1) : -1;
    }

    /** The same for one kind, or -1 for any. The best one where there are two. */
    private int next(EntityPlayer me, int only) {
        for (int i = 0; i < 9; i++) {
            int t = kind(me.inventory.mainInventory[i]);
            if (t < 0 || only >= 0 && t != only || done[t] || me.inventory.armorInventory[t] != null) {
                continue;
            }
            int best = i;
            for (int k = i + 1; k < 9; k++) {
                if (kind(me.inventory.mainInventory[k]) == t
                        && worth(me.inventory.mainInventory[k]) > worth(me.inventory.mainInventory[best])) {
                    best = k;
                }
            }
            return best;
        }
        return -1;
    }

    /** Which armour slot it goes in, 0 the boots to 3 the helmet, or -1. */
    private static int kind(ItemStack s) {
        return s != null && s.getItem() instanceof ItemArmor ? 3 - ((ItemArmor) s.getItem()).armorType : -1;
    }

    private static int worth(ItemStack s) {
        return ((ItemArmor) s.getItem()).damageReduceAmount * 10
                + EnchantmentHelper.getEnchantmentLevel(Enchantment.protection.effectId, s) * 4;
    }

    private static boolean wearing(EntityPlayer me) {
        for (ItemStack s : me.inventory.armorInventory) {
            if (s != null) {
                return true;
            }
        }
        return false;
    }

    /** Where in the hotbar to: where it came from, else the first free one, else -1. */
    private int free(EntityPlayer me, int t) {
        if (home[t] >= 0 && me.inventory.mainInventory[home[t]] == null) {
            return home[t];
        }
        for (int i = 0; i < 9; i++) {
            if (me.inventory.mainInventory[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /** Is this hotbar slot one a piece has just left? */
    private boolean done(int hotbar) {
        for (int t = 0; t < 4; t++) {
            if (done[t] && home[t] == hotbar) {
                return true;
            }
        }
        return false;
    }

    /**
     * Would a right click here only put the armour on? On a chest, a sign or a
     * shop it does something else, and an item frame or a stand takes the piece.
     */
    private static boolean clear(Minecraft mc) {
        MovingObjectPosition at = mc.objectMouseOver;
        if (at == null || at.typeOfHit == MovingObjectPosition.MovingObjectType.MISS) {
            return true;
        }
        if (at.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
            // A real player is in the tab list, a shop that looks like one is not.
            return at.entityHit instanceof EntityPlayer && !mc.thePlayer.isSneaking()
                    && mc.getNetHandler().getPlayerInfo(at.entityHit.getUniqueID()) != null;
        }
        net.minecraft.block.state.IBlockState s = mc.theWorld.getBlockState(at.getBlockPos());
        Block b = s.getBlock();
        return !(b.hasTileEntity(s) || b instanceof net.minecraft.block.BlockDoor
                || b instanceof net.minecraft.block.BlockTrapDoor || b instanceof net.minecraft.block.BlockFenceGate
                || b instanceof net.minecraft.block.BlockButton || b instanceof net.minecraft.block.BlockLever
                || b instanceof net.minecraft.block.BlockWorkbench || b instanceof net.minecraft.block.BlockAnvil
                || b instanceof net.minecraft.block.BlockBed || b instanceof net.minecraft.block.BlockRedstoneDiode
                || b instanceof net.minecraft.block.BlockCake || b instanceof net.minecraft.block.BlockCauldron
                || b instanceof net.minecraft.block.BlockDragonEgg);
    }

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    private static void say(String text) {
        Toasts.show("Auto Armour", text);
    }
}
