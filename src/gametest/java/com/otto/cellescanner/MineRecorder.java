package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Writes down how you mine, to measure the bot against: which way you walk, how
 * you take the ladder and the corners, which block comes after which. Only ever
 * to a file on this computer, and only while it is switched on. No chat, no
 * names, and nothing about the server or anybody else on it.
 *
 * A line a tick:    T;tick;x;y;z;yaw;pitch;keys;state;slot;free;block aimed at;health
 * A line a block:   B;tick;x y z;what it was
 * keys:  1 W, 2 A, 4 S, 8 D, 16 jump, 32 sneak, 64 sprint, 128 dig, 256 use
 * state: 1 on the ground, 2 on a ladder, 4 against something, 8 sprinting, 16 sneaking, 32 a screen open, 64 the bot
 */
public final class MineRecorder {

    static final MineRecorder INSTANCE = new MineRecorder();

    /** An hour. After that it has been forgotten, not used. */
    private static final int MOST = 20 * 60 * 60;
    /** A block is yours if it goes within this many ticks of your aiming at it. */
    private static final int MINE = 12;

    private BufferedWriter out;
    private File file;
    private int tick, blocks;
    private final Map<BlockPos, Object[]> aimed = new LinkedHashMap<BlockPos, Object[]>();

    private MineRecorder() {
    }

    static File folder() {
        return new File(Minecraft.getMinecraft().mcDataDir, "cellescanner-optagelser");
    }

    boolean on() {
        return out != null;
    }

    void toggle() {
        if (on()) {
            stop();
        } else {
            start();
        }
    }

    void start() {
        if (on() || Minecraft.getMinecraft().thePlayer == null) {
            return;
        }
        try {
            folder().mkdirs();
            file = new File(folder(), "mining-" + new SimpleDateFormat("yyyy-MM-dd-HHmmss").format(new Date()) + ".csv");
            out = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), "UTF-8"));
            int[] b = AutoMine.boxBounds();
            out.write("M;1;" + b[0] + " " + b[1] + " " + b[2] + " " + b[3] + " " + b[4] + " " + b[5] + "\n");
            tick = blocks = 0;
            aimed.clear();
            Toasts.show("Optag mining", "Optager. Min nu, som du plejer.");
        } catch (IOException e) {
            out = null;
            Toasts.warn("Optag mining", "Filen kunne ikke skrives.");
        }
    }

    void stop() {
        if (!on()) {
            return;
        }
        try {
            out.close();
        } catch (IOException ignored) {
            // what got written is there
        }
        out = null;
        Toasts.show("Optag mining", "Gemt.");
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (!on() || e.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || mc.theWorld == null || ++tick > MOST) {
            stop();
            return;
        }
        try {
            write(mc, p);
            if (tick % 100 == 0) {
                out.flush(); // closing the game must not cost more than five seconds
            }
        } catch (IOException ex) {
            stop();
        }
    }

    private void write(Minecraft mc, EntityPlayerSP p) throws IOException {
        for (Iterator<Map.Entry<BlockPos, Object[]>> it = aimed.entrySet().iterator(); it.hasNext();) {
            Map.Entry<BlockPos, Object[]> a = it.next();
            BlockPos at = a.getKey();
            if (mc.theWorld.isAirBlock(at)) {
                out.write("B;" + tick + ";" + place(at) + ";" + a.getValue()[1] + "\n");
                blocks++;
                it.remove();
            } else if (tick - (Integer) a.getValue()[0] > MINE) {
                it.remove();
            }
        }
        MovingObjectPosition hit = mc.objectMouseOver;
        BlockPos at = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK ? hit.getBlockPos() : null;
        if (at != null) {
            Block b = mc.theWorld.getBlockState(at).getBlock();
            if (b.getMaterial() != Material.air) {
                aimed.put(at, new Object[] {tick, Block.blockRegistry.getNameForObject(b)});
            }
        }
        GameSettings gs = mc.gameSettings;
        KeyBinding[] order = {gs.keyBindForward, gs.keyBindLeft, gs.keyBindBack, gs.keyBindRight, gs.keyBindJump,
                gs.keyBindSneak, gs.keyBindSprint, gs.keyBindAttack, gs.keyBindUseItem};
        int keys = 0;
        for (int i = 0; i < order.length; i++) {
            keys |= order[i].isKeyDown() ? 1 << i : 0;
        }
        int state = (p.onGround ? 1 : 0) | (p.isOnLadder() ? 2 : 0) | (p.isCollidedHorizontally ? 4 : 0)
                | (p.isSprinting() ? 8 : 0) | (p.isSneaking() ? 16 : 0) | (mc.currentScreen != null ? 32 : 0)
                | (MassiveOsFreakyAddons.config.autoMineEnabled ? 64 : 0);
        int free = 0;
        for (ItemStack s : p.inventory.mainInventory) {
            free += s == null ? 1 : 0;
        }
        out.write(String.format(Locale.ROOT, "T;%d;%.3f;%.3f;%.3f;%.1f;%.1f;%d;%d;%d;%d;%s;%.0f%n", tick, p.posX, p.posY,
                p.posZ, p.rotationYaw, p.rotationPitch, keys, state, p.inventory.currentItem, free,
                at == null ? "" : place(at), p.getHealth()));
    }

    private static String place(BlockPos b) {
        return b.getX() + " " + b.getY() + " " + b.getZ();
    }
}
