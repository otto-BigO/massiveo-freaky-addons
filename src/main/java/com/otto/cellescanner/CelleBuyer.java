package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.BlockWallSign;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.Map;

/**
 * Celle Buyer. Claims a celle the moment it becomes buyable.
 *
 * The timing is not guesswork. Celle signs tick on a fixed grid: every countdown
 * value is an exact multiple of 1200 seconds, and the sign steps down one notch
 * every step period. How long a step really takes is measured rather than
 * assumed, and lives in {@link CelleGrid}, which learns it from every step this
 * client watches happen.
 *
 * That matters more than it sounds. The period used to be a constant taken from
 * twelve samples, and being under 900 ms short of the truth is nothing for one
 * step and ten seconds by the time it has been multiplied out over four hours.
 * The lead this addon clicks on now grows with the number of steps as well, so a
 * distant celle, whose predicted moment is the vaguest, is the one it starts
 * clicking earliest for.
 *
 * Two things this deliberately does not try to beat. A celle can be dumped from
 * days out when an owner sells up, which nothing predicts, so the addon also fires
 * reactively the moment a sign flips. And an owner can renew a celle one tick
 * before it expires, so an armed target that suddenly gains time is dropped rather
 * than clicked at.
 *
 * Off unless switched on in the menu.
 */
public class CelleBuyer {

    /** Vanilla block reach. Anything past this is the extended reach setting. */
    public static final float VANILLA_REACH = 4.5f;

    /** The server drops block use past six blocks, so further is only wasted packets. */
    public static final float MAX_REACH = 6.0f;

    private long nextClickAllowedMs = 0L;

    /**
     * Celler bought since the game started.
     *
     * Static because the buyer is registered on the event bus and the reference
     * thrown away, so there is no instance for the scanner to call. That is also
     * why this counter never moved: nothing could reach noteBought.
     */
    private static int boughtCount = 0;

    /** What the settings screen shows. Null id means nothing is armed. */
    public static String currentTargetId = null;
    public static long currentTargetFreeInMs = -1L;
    public static boolean currentTargetBuyable = false;
    public static double currentTargetDistance = -1.0;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (cfg == null || !cfg.celleBuyerEnabled) {
            clear();
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            clear();
            return;
        }
        if (!mc.thePlayer.isEntityAlive()) {
            clear();
            return;
        }
        // A screen being open means the purchase dialog is probably up. Clicking
        // through it would be the addon fighting its own first click.
        if (mc.currentScreen != null) {
            return;
        }
        CelleScanner scanner = MassiveOsFreakyAddons.scanner;
        if (scanner == null) {
            clear();
            return;
        }

        long now = System.currentTimeMillis();
        float reach = effectiveReach(cfg);
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0f);

        BlockPos bestPos = null;
        Celle best = null;
        double bestDist = Double.MAX_VALUE;
        long bestFreeIn = Long.MAX_VALUE;
        boolean bestBuyable = false;

        for (Map.Entry<BlockPos, Celle> entry : scanner.getCache().entrySet()) {
            BlockPos pos = entry.getKey();
            Celle celle = entry.getValue();
            if (celle == null) {
                continue;
            }
            double rx = pos.getX() + 0.5 - eyes.xCoord, ry = pos.getY() + 0.5 - eyes.yCoord, rz = pos.getZ() + 0.5 - eyes.zCoord;
            if (rx * rx + ry * ry + rz * rz > (reach + 1) * (reach + 1)) {
                continue; // most of them, without looking the block up
            }
            Vec3 face = faceCenter(mc, pos);
            double dist = eyes.distanceTo(face);
            if (dist > reach) {
                continue;
            }

            if (!isWhitelisted(cfg, celle.celleId)) {
                continue;
            }

            boolean buyable = celle.status == CelleStatus.TIL_SALG;
            long freeIn;
            if (buyable) {
                freeIn = 0L;
            } else {
                long predicted = predictedFreeAt(celle, cfg);
                if (predicted < 0L) {
                    continue;
                }
                freeIn = predicted - now;
                if (freeIn > cfg.celleBuyerArmSeconds * 1000L) {
                    continue;
                }
                /* Overdue is not a reason to stop. The prediction only ever says
                   when to start; the sign says when to stop, by changing. So a
                   negative figure here keeps the celle targeted and keeps the
                   clicks going.

                   The floor is a backstop, not a deadline. It catches the sign
                   whose anchor is stale and the celle that is simply never going
                   to flip, so the addon does not sit clicking one square for the
                   rest of the session. */
                if (freeIn < -(cfg.celleBuyerMaxOverrunSeconds * 1000L)) {
                    continue;
                }
            }

            // Buyable beats armed, then soonest, then nearest.
            boolean better;
            if (buyable != bestBuyable) {
                better = buyable;
            } else if (freeIn != bestFreeIn) {
                better = freeIn < bestFreeIn;
            } else {
                better = dist < bestDist;
            }
            if (better) {
                bestPos = pos;
                best = celle;
                bestDist = dist;
                bestFreeIn = freeIn;
                bestBuyable = buyable;
            }
        }

        if (best == null) {
            clear();
            return;
        }

        currentTargetId = best.celleId;
        currentTargetFreeInMs = bestFreeIn;
        currentTargetBuyable = bestBuyable;
        currentTargetDistance = bestDist;

        // Fire once it is actually buyable, or slightly before the predicted flip
        // so the click is already in flight when the server releases it. Clicking
        // a sold sign costs nothing, which is what makes the lead safe to spend.
        /* The lead is not a fixed number any more.

           A prediction is the measured length of a step multiplied by the steps
           left, so its error grows with the count: a celle twenty minutes out is
           a promise to the millisecond, one twenty hours out is not. Clicking a
           sign that is still sold costs nothing, so the answer is to start
           earlier on the vague ones rather than to trust them. */
        long lead = cfg.celleBuyerPreClickMs + CelleGrid.uncertaintyMs(best.remainingSeconds);
        // bestFreeIn goes negative once the predicted moment has passed, so this
        // stays true and the clicking continues until the sign itself changes.
        boolean fire = bestBuyable || bestFreeIn <= lead;

        // Aim just before the click, not for the whole arm window. Arming can be
        // set as far out as ten minutes and it only means "watch this one", so
        // aiming from that moment held the player's view on a sign for minutes
        // when silent aim was off, and sent a steady stream of look packets at
        // one sign when it was on. The short lead is still enough for the
        // rotation to land ahead of the click rather than sharing its tick.
        if (fire || bestFreeIn <= aimLeadMs(cfg) + CelleGrid.uncertaintyMs(best.remainingSeconds)) {
            aimAt(mc, cfg, faceCenter(mc, bestPos));
        }

        if (!fire || now < nextClickAllowedMs) {
            return;
        }

        clickSign(mc, bestPos);
        nextClickAllowedMs = now + Math.max(50, cfg.celleBuyerClickIntervalMs);
    }

    /**
     * How long before the flip to start pointing at the sign. Enough for the
     * rotation to be registered ahead of the first click and no longer, since
     * the whole point is not to sit aimed at a sign for minutes.
     */
    private static long aimLeadMs(CelleConfig cfg) {
        return Math.max(1000L, cfg.celleBuyerPreClickMs + 750L);
    }

    private void clear() {
        currentTargetId = null;
        currentTargetFreeInMs = -1L;
        currentTargetBuyable = false;
        currentTargetDistance = -1.0;
    }

    /**
     * Celle ids are stored and compared uppercase. The same celle has turned up
     * as both "c1289" and "C1289" depending on whether it was owned or free, so
     * matching on the sign's own casing would silently split one celle into two.
     */
    public static String normalizeId(String id) {
        return id == null ? "" : id.trim().toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * Whether this celle is one to buy. With the list off everything passes; with
     * it on an empty list passes nothing, which is the safe way for it to fail.
     */
    public static boolean isWhitelisted(CelleConfig cfg, String celleId) {
        if (cfg == null) {
            return false;
        }
        if (!cfg.celleBuyerUseWhitelist) {
            return true;
        }
        if (cfg.celleBuyerWhitelist == null || cfg.celleBuyerWhitelist.isEmpty()) {
            return false;
        }
        String want = normalizeId(celleId);
        if (want.isEmpty()) {
            return false;
        }
        for (int i = 0; i < cfg.celleBuyerWhitelist.size(); i++) {
            if (want.equals(normalizeId(cfg.celleBuyerWhitelist.get(i)))) {
                return true;
            }
        }
        return false;
    }

    /** Adds a celle to the list. False when it is blank or already there. */
    public static boolean addToWhitelist(CelleConfig cfg, String celleId) {
        if (cfg == null) {
            return false;
        }
        String id = normalizeId(celleId);
        if (id.isEmpty()) {
            return false;
        }
        if (cfg.celleBuyerWhitelist == null) {
            cfg.celleBuyerWhitelist = new java.util.ArrayList<String>();
        }
        for (int i = 0; i < cfg.celleBuyerWhitelist.size(); i++) {
            if (id.equals(normalizeId(cfg.celleBuyerWhitelist.get(i)))) {
                return false;
            }
        }
        cfg.celleBuyerWhitelist.add(id);
        cfg.save();
        return true;
    }

    public static void removeFromWhitelist(CelleConfig cfg, String celleId) {
        if (cfg == null || cfg.celleBuyerWhitelist == null) {
            return;
        }
        String id = normalizeId(celleId);
        java.util.Iterator<String> it = cfg.celleBuyerWhitelist.iterator();
        while (it.hasNext()) {
            if (id.equals(normalizeId(it.next()))) {
                it.remove();
            }
        }
        cfg.save();
    }

    /** Reach is held at vanilla unless extended reach is explicitly switched on. */
    public static float effectiveReach(CelleConfig cfg) {
        if (cfg == null) {
            return VANILLA_REACH;
        }
        if (!cfg.celleBuyerExtendedReach) {
            return VANILLA_REACH;
        }
        return Math.max(VANILLA_REACH, Math.min(MAX_REACH, cfg.celleBuyerReach));
    }

    /**
     * When this celle should hit zero, in wall-clock millis, or -1 when there is
     * nothing worth predicting from.
     *
     * timerConfirmed means this client saw the step the sign is in begin. Without
     * it the moment is known to about a minute (see CelleGrid).
     */
    public static long predictedFreeAt(Celle celle, CelleConfig cfg) {
        if (celle == null || celle.valueUpdatedAt <= 0L) {
            return -1L;
        }
        if (cfg != null && cfg.celleBuyerOnlyConfirmed && !celle.timerConfirmed) {
            return -1L;
        }
        /* A sign reading zero that still says SOLGT is not a celle to give up
           on, it is the one moment worth clicking hardest: the countdown has
           run out and the server has not released it yet. This used to return
           -1 here and the caller dropped the target, so the buyer stopped
           exactly when it should have been spamming. Zero is allowed through
           and lands in the past, which is what marks it overdue. */
        if (celle.remainingSeconds < 0L) {
            return -1L;
        }
        return celle.soonest();
    }

    /**
     * The middle of the sign's front face. Wall signs carry the direction they
     * face; a standing sign is approached from above.
     */
    private static Vec3 faceCenter(Minecraft mc, BlockPos pos) {
        EnumFacing side = frontFace(mc, pos);
        return new Vec3(
                pos.getX() + 0.5 + side.getFrontOffsetX() * 0.5,
                pos.getY() + 0.5 + side.getFrontOffsetY() * 0.5,
                pos.getZ() + 0.5 + side.getFrontOffsetZ() * 0.5);
    }

    private static EnumFacing frontFace(Minecraft mc, BlockPos pos) {
        try {
            IBlockState state = mc.theWorld.getBlockState(pos);
            Block block = state.getBlock();
            if (block instanceof BlockWallSign) {
                Object facing = state.getValue(BlockWallSign.FACING);
                if (facing instanceof EnumFacing) {
                    return (EnumFacing) facing;
                }
            }
        } catch (Exception ignored) {
            // Chunk unloaded under us, or a state without the property. Fall through.
        }
        return EnumFacing.UP;
    }

    /**
     * Points at the sign. Silent aim puts the rotation in the packet only, so the
     * camera never swings and the player keeps whatever view they were holding.
     */
    private void aimAt(Minecraft mc, CelleConfig cfg, Vec3 point) {
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0f);
        double dx = point.xCoord - eyes.xCoord;
        double dy = point.yCoord - eyes.yCoord;
        double dz = point.zCoord - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, flat)));

        if (cfg.celleBuyerSilentAim) {
            if (mc.getNetHandler() != null) {
                mc.getNetHandler().addToSendQueue(
                        new C03PacketPlayer.C05PacketPlayerLook(yaw, pitch, mc.thePlayer.onGround));
            }
            return;
        }
        mc.thePlayer.rotationYaw = yaw;
        mc.thePlayer.rotationPitch = pitch;
    }

    /**
     * Uses the sign directly by position rather than through whatever the crosshair
     * happens to be over. That is the part that survives a crowd: a player standing
     * between you and the sign blocks the client raytrace but not this.
     */
    private void clickSign(Minecraft mc, BlockPos pos) {
        if (mc.playerController == null) {
            return;
        }
        EnumFacing side = frontFace(mc, pos);
        Vec3 hit = faceCenter(mc, pos);
        mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld,
                mc.thePlayer.getCurrentEquippedItem(), pos, side, hit);
        mc.thePlayer.swingItem();
    }

    /** Called by the scanner when a celle we were clicking at turns up as ours. */
    public static void noteBought() {
        boughtCount++;
    }

    public static int getBoughtCount() {
        return boughtCount;
    }
}
