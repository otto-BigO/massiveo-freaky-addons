package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.BlockNetherWart;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.Random;

/**
 * Automation bot that stands in place, harvests fully grown crops (wheat, carrots,
 * potatoes, nether wart) within reach, and automatically replants them. With
 * nothing to harvest it walks over what is lying on the ground. Only
 * crops on the player's side of the walls count, so it never reaches into the
 * celle next door.
 */
public class FarmBot {

    private final Random rng = new Random();

    private boolean wasOn = false;
    /** Crops broken since the game started; the bot HUD counts from when it was switched on. */
    static int harvested = 0;
    private static final FarmRound round = new FarmRound();

    static String goingTo() {
        return round.goingTo();
    }

    private BlockPos targetCrop = null;
    private BlockPos replantPos = null;
    private net.minecraft.item.Item seedItem = null;
    private int delayTicks = 0;

    private float tYaw = 0.0F;
    private float tPitch = 0.0F;

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }

        if (!MassiveOsFreakyAddons.config.farmBotEnabled) {
            if (wasOn) {
                wasOn = false;
                AutoEat.stop(mc);
                round.forget();
            }
            cleanup();
            return;
        }
        wasOn = true;
        if (round.walking(mc)) {
            return; // the walk has the keys, and eats on the way
        }
        if (!MassiveOsFreakyAddons.config.farmBotEnabled) {
            return; // the walk was called off
        }

        // Only run when no menu/GUI screen is open
        if (mc.currentScreen != null && !(mc.currentScreen instanceof net.minecraft.client.gui.GuiChat)) {
            cleanup();
            return;
        }

        // Hungry: eat first, the same as Auto Mine, then carry on.
        if (AutoEat.tick(mc)) {
            stopWalk(mc);
            return;
        }

        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        // 1. Replanting: hold the seeds, look at the soil, and right-click it
        //    only once the crosshair is really on it, as a player would.
        if (replantPos != null) {
            if (++workTicks > GIVE_UP_TICKS) {
                replantPos = null;
                seedItem = null;
                return;
            }
            int seedSlot = findHotbarItem(mc, seedItem);
            if (seedSlot == -1) {
                replantPos = null; // no seeds left in the hotbar
                seedItem = null;
                return;
            }
            if (mc.thePlayer.inventory.currentItem != seedSlot) {
                mc.thePlayer.inventory.currentItem = seedSlot; // the server hears of it before the click
                aimedTicks = 0;
                return;
            }
            BlockPos soil = replantPos.down();
            Vec3 eye = mc.thePlayer.getPositionEyes(1f);
            Vec3 spot = soilAim(mc.theWorld, eye, soil);
            if (spot == null) {
                aimAt(mc, soil, 0.85); // nothing in sight: turn that way and look again
            } else {
                aimAtPoint(mc, spot);
            }
            applyRotation(mc);
            MovingObjectPosition hit = onBlock(mc, soil);
            if (hit == null || hit.sideHit != EnumFacing.UP) {
                return;
            }
            mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld,
                    mc.thePlayer.inventory.getCurrentItem(), soil, hit.sideHit, hit.hitVec);
            mc.thePlayer.swingItem();
            replantPos = null;
            seedItem = null;
            delayTicks = 3 + rng.nextInt(3); // Small human delay
            return;
        }

        // 2. Harvesting: look at the crop and left-click it once the crosshair
        //    is on it. A crop it cannot get the crosshair on is left for a while.
        if (targetCrop != null) {
            if (!isFullyGrownCrop(mc.theWorld, targetCrop)) {
                targetCrop = null;
                return;
            }
            if (++workTicks > GIVE_UP_TICKS) {
                skipped.put(targetCrop, System.currentTimeMillis() + 15000);
                targetCrop = null;
                return;
            }
            aimAt(mc, targetCrop, 0.12); // grown crops are a quarter block high to the crosshair
            applyRotation(mc);
            MovingObjectPosition hit = onBlock(mc, targetCrop);
            if (hit == null) {
                return;
            }
            seedItem = getSeedItem(mc.theWorld.getBlockState(targetCrop).getBlock());
            mc.playerController.clickBlock(targetCrop, hit.sideHit);
            harvested++;
            mc.thePlayer.swingItem();
            replantPos = Boolean.FALSE.equals(MassiveOsFreakyAddons.config.farmReplant) ? null : targetCrop;
            targetCrop = null;
            workTicks = 0;
            aimedTicks = 0;
            delayTicks = 2 + rng.nextInt(2); // let the block clear first
            return;
        }

        // 3. Scan for new crop
        long now = System.currentTimeMillis();
        java.util.Iterator<java.util.Map.Entry<BlockPos, Long>> it = skipped.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() < now) {
                it.remove();
            }
        }
        BlockPos crop = findCrop(mc.theWorld, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, skipped.keySet());
        if (crop != null) {
            stopWalk(mc);
            round.busy();
            targetCrop = crop;
            workTicks = 0;
            aimedTicks = 0;
            return;
        }

        // 4. Nothing to harvest: walk over what is lying on the ground, so it is
        //    picked up rather than left. Real keys (W, and sneak so it never walks
        //    off into the water), and only to things on this side of the walls.
        if (!Boolean.FALSE.equals(MassiveOsFreakyAddons.config.farmPickUp)) {
            pickUp(mc, now);
        }
        if (item != null) {
            round.busy();
        } else {
            round.idle(mc, now);
        }
    }

    private boolean walking = false;
    private net.minecraft.entity.item.EntityItem item = null;
    private long itemSince = 0;
    private double itemStart = 0;
    private final java.util.Map<Integer, Long> skippedItems = new java.util.HashMap<Integer, Long>();

    private void pickUp(Minecraft mc, long now) {
        java.util.Iterator<java.util.Map.Entry<Integer, Long>> it = skippedItems.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() < now) {
                it.remove();
            }
        }
        if (item != null && (item.isDead || skippedItems.containsKey(item.getEntityId()))) {
            item = null;
        }
        if (item == null) {
            item = nearestItem(mc);
            if (item == null) {
                stopWalk(mc);
                return;
            }
            itemSince = now;
            itemStart = flatDist(mc, item);
        }
        // Not got any closer in three seconds: something is in the way.
        if (now - itemSince > 3000 && flatDist(mc, item) > itemStart - 0.5 || now - itemSince > 8000) {
            skippedItems.put(item.getEntityId(), now + 15000);
            item = null;
            stopWalk(mc);
            return;
        }
        double dx = item.posX - mc.thePlayer.posX, dz = item.posZ - mc.thePlayer.posZ;
        tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        tPitch = 45.0F;
        applyRotation(mc);
        float off = Math.abs(MathHelper.wrapAngleTo180_float(tYaw - mc.thePlayer.rotationYaw));
        net.minecraft.client.settings.GameSettings gs = mc.gameSettings;
        BotKeys.set(gs.keyBindSneak.getKeyCode(), true);
        BotKeys.set(gs.keyBindForward.getKeyCode(), off < 35.0F);
        walking = true;
    }

    /** The nearest item on the ground that can be walked to inside the room. */
    private net.minecraft.entity.item.EntityItem nearestItem(Minecraft mc) {
        double x0 = mc.thePlayer.posX, y0 = mc.thePlayer.posY, z0 = mc.thePlayer.posZ;
        int[][] steps = room(mc.theWorld, x0, y0, z0);
        int px = MathHelper.floor_double(x0), pz = MathHelper.floor_double(z0);
        net.minecraft.util.AxisAlignedBB box = new net.minecraft.util.AxisAlignedBB(
                x0 - ROOM, y0 - 2, z0 - ROOM, x0 + ROOM + 1, y0 + 2, z0 + ROOM + 1);
        net.minecraft.entity.item.EntityItem best = null;
        double bestD = Double.MAX_VALUE;
        for (net.minecraft.entity.item.EntityItem e
                : mc.theWorld.getEntitiesWithinAABB(net.minecraft.entity.item.EntityItem.class, box)) {
            if (e.isDead || skippedItems.containsKey(e.getEntityId())) {
                continue;
            }
            int rx = MathHelper.floor_double(e.posX) - px, rz = MathHelper.floor_double(e.posZ) - pz;
            if (Math.abs(rx) > ROOM || Math.abs(rz) > ROOM) {
                continue;
            }
            int away = steps[rx + ROOM][rz + ROOM];
            if (away < 0 || away > ROOM) {
                continue; // behind a wall, or only by the long way round
            }
            double d = flatDist(mc, e);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    private static double flatDist(Minecraft mc, net.minecraft.entity.Entity e) {
        double dx = e.posX - mc.thePlayer.posX, dz = e.posZ - mc.thePlayer.posZ;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Lets go of the keys, if it was this that held them. */
    private void stopWalk(Minecraft mc) {
        if (!walking) {
            return;
        }
        walking = false;
        item = null;
        BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), false);
    }

    /**
     * A point on top of the soil that the eye can see, or null. The middle is
     * often hidden: grown wheat in front stands a quarter block high, and a line
     * to the middle of soil a few blocks off runs through it. So the top face is
     * tried on a grid, far side first, where the line comes down steepest.
     */
    static Vec3 soilAim(World w, Vec3 eye, BlockPos soil) {
        double top = soil.getY() + 0.93;
        double[] at = {0.5, 0.2, 0.8, 0.35, 0.65, 0.1, 0.9};
        Vec3 best = null;
        double bestScore = -1;
        for (double ax : at) {
            for (double az : at) {
                Vec3 p = new Vec3(soil.getX() + ax, top, soil.getZ() + az);
                Vec3 d = p.subtract(eye).normalize();
                Vec3 end = eye.addVector(d.xCoord * 4.5, d.yCoord * 4.5, d.zCoord * 4.5);
                MovingObjectPosition hit = w.rayTraceBlocks(eye, end, false, false, true);
                if (hit == null || !soil.equals(hit.getBlockPos()) || hit.sideHit != EnumFacing.UP) {
                    continue;
                }
                // Prefer the middle of what can be seen: least likely to slip off.
                double score = 1.0 - Math.abs(ax - 0.5) - Math.abs(az - 0.5);
                if (score > bestScore) {
                    bestScore = score;
                    best = p;
                }
            }
        }
        return best;
    }

    /** Ticks to get the crosshair on something before giving it up. */
    private static final int GIVE_UP_TICKS = 40;
    private int workTicks = 0;
    private int aimedTicks = 0;
    private final java.util.Map<BlockPos, Long> skipped = new java.util.HashMap<BlockPos, Long>();

    /**
     * What the crosshair is on, if it is this block and has been for two ticks
     * running, else null. The same test Auto Mine uses before it clicks.
     */
    private MovingObjectPosition onBlock(Minecraft mc, BlockPos pos) {
        MovingObjectPosition hit = mc.thePlayer.rayTrace(4.5, 1f);
        boolean somebody = mc.objectMouseOver != null
                && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY;
        boolean on = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && pos.equals(hit.getBlockPos()) && !somebody;
        aimedTicks = on ? aimedTicks + 1 : 0;
        return on && aimedTicks >= 2 ? hit : null;
    }

    private void cleanup() {
        stopWalk(Minecraft.getMinecraft());
        skippedItems.clear();
        workTicks = 0;
        aimedTicks = 0;
        skipped.clear();
        targetCrop = null;
        replantPos = null;
        seedItem = null;
        delayTicks = 0;
    }

    /** How far the walk-around check looks, in blocks from the player. */
    private static final int ROOM = 6;

    /**
     * The columns the player could walk to without going through a wall: a
     * flood fill at head height from where they stand. A celle wall is solid at
     * head height, so wheat one block away in the next celle is never in here,
     * even though it is in reach. Crops and water are low and never stop it.
     * Each column holds how many steps away it is (-1: no way there), so the way
     * round through two open doors and the hallway is far too long to count.
     */
    static int[][] room(World w, double x0, double y0, double z0) {
        int px = MathHelper.floor_double(x0);
        int pz = MathHelper.floor_double(z0);
        int head = MathHelper.floor_double(y0 + 0.5) + 1;
        int size = ROOM * 2 + 1;
        int[][] steps = new int[size][size];
        for (int[] row : steps) {
            java.util.Arrays.fill(row, -1);
        }
        java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<int[]>();
        steps[ROOM][ROOM] = 0;
        todo.add(new int[] {0, 0});
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!todo.isEmpty()) {
            int[] at = todo.poll();
            for (int[] d : dirs) {
                int x = at[0] + d[0], z = at[1] + d[1];
                if (Math.abs(x) > ROOM || Math.abs(z) > ROOM || steps[x + ROOM][z + ROOM] >= 0) {
                    continue;
                }
                BlockPos p = new BlockPos(px + x, head, pz + z);
                if (w.getBlockState(p).getBlock().getMaterial().blocksMovement()) {
                    continue;
                }
                steps[x + ROOM][z + ROOM] = steps[at[0] + ROOM][at[1] + ROOM] + 1;
                todo.add(new int[] {x, z});
            }
        }
        return steps;
    }

    /** The nearest grown crop in reach from feet at x, y, z, on this side of the walls. */
    static BlockPos findCrop(World w, double x0, double y0, double z0) {
        return findCrop(w, x0, y0, z0, java.util.Collections.<BlockPos>emptySet());
    }

    static BlockPos findCrop(World w, double x0, double y0, double z0, java.util.Set<BlockPos> skip) {
        BlockPos playerPos = new BlockPos(x0, y0, z0);
        double bestDistSq = Double.MAX_VALUE;
        BlockPos bestPos = null;
        int[][] steps = room(w, x0, y0, z0);
        int px = MathHelper.floor_double(x0);
        int pz = MathHelper.floor_double(z0);

        int r = 4;
        for (int x = -r; x <= r; x++) {
            for (int y = -2; y <= 2; y++) {
                for (int z = -r; z <= r; z++) {
                    BlockPos p = playerPos.add(x, y, z);
                    double ddx = p.getX() + 0.5 - x0, ddy = p.getY() + 0.5 - y0, ddz = p.getZ() + 0.5 - z0;
                    double distSq = ddx * ddx + ddy * ddy + ddz * ddz;
                    
                    // Reach limit is 4.5 blocks
                    int rx = p.getX() - px, rz = p.getZ() - pz;
                    int away = Math.abs(rx) <= ROOM && Math.abs(rz) <= ROOM ? steps[rx + ROOM][rz + ROOM] : -1;
                    boolean inside = away >= 0 && away <= ROOM;
                    if (inside && distSq <= 4.5 * 4.5) {
                        if (!skip.contains(p) && isFullyGrownCrop(w, p) && wanted(w.getBlockState(p).getBlock())) {
                            if (distSq < bestDistSq) {
                                bestDistSq = distSq;
                                bestPos = p;
                            }
                        }
                    }
                }
            }
        }
        return bestPos;
    }

    private static boolean wanted(Block b) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        return c == null || !Boolean.FALSE.equals(b == Blocks.wheat ? c.farmWheat : b == Blocks.carrots ? c.farmCarrots
                : b == Blocks.potatoes ? c.farmPotatoes : c.farmWart);
    }

    static boolean isFullyGrownCrop(World world, BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        Block block = state.getBlock();
        if (block == Blocks.wheat) {
            return (Integer) state.getValue(BlockCrops.AGE) == 7;
        }
        if (block == Blocks.carrots) {
            return (Integer) state.getValue(BlockCrops.AGE) == 7;
        }
        if (block == Blocks.potatoes) {
            return (Integer) state.getValue(BlockCrops.AGE) == 7;
        }
        if (block == Blocks.nether_wart) {
            return (Integer) state.getValue(BlockNetherWart.AGE) == 3;
        }
        return false;
    }

    private net.minecraft.item.Item getSeedItem(Block block) {
        if (block == Blocks.wheat) return Items.wheat_seeds;
        if (block == Blocks.carrots) return Items.carrot;
        if (block == Blocks.potatoes) return Items.potato;
        if (block == Blocks.nether_wart) return Items.nether_wart;
        return null;
    }

    private int findHotbarItem(Minecraft mc, net.minecraft.item.Item item) {
        if (item == null) return -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
            if (stack != null && stack.getItem() == item) {
                return i;
            }
        }
        return -1;
    }

    private void aimAtPoint(Minecraft mc, Vec3 p) {
        double dx = p.xCoord - mc.thePlayer.posX;
        double dy = p.yCoord - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = p.zCoord - mc.thePlayer.posZ;
        tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        tPitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    private void aimAt(Minecraft mc, BlockPos pos, double height) {
        double dx = (pos.getX() + 0.5) - mc.thePlayer.posX;
        double dy = (pos.getY() + height) - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = (pos.getZ() + 0.5) - mc.thePlayer.posZ;
        double dh = Math.sqrt(dx * dx + dz * dz);
        tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        tPitch = (float) (-Math.toDegrees(Math.atan2(dy, dh)));
    }

    private void applyRotation(Minecraft mc) {
        float dy = MathHelper.wrapAngleTo180_float(tYaw - mc.thePlayer.rotationYaw);
        float dp = tPitch - mc.thePlayer.rotationPitch;
        
        float stepY = dy * (0.32F + rng.nextFloat() * 0.12F);
        float stepP = dp * (0.32F + rng.nextFloat() * 0.12F);
        float cap = 15.0F + rng.nextFloat() * 5.0F;

        stepY = MathHelper.clamp_float(stepY, -cap, cap);
        stepP = MathHelper.clamp_float(stepP, -cap, cap);

        mc.thePlayer.rotationYaw += stepY;
        mc.thePlayer.rotationPitch = MathHelper.clamp_float(mc.thePlayer.rotationPitch + stepP, -90.0F, 90.0F);
    }
}
