package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraft.util.EnumFacing;

import java.util.List;

/**
 * Auto-Follow addon (combat/QOL helper): pathfinds and follows a teammate,
 * positioning the player roughly 1.2 blocks to their side to stand beside them.
 */
public class AutoFollow {

    private static boolean active = false;
    private static String targetName = null;

    private static List<BlockPos> path = null;
    private static int pathIndex = 0;
    private static BlockPos lastGoal = null;
    private static long lastSearch = 0;
    private static long progressAt = 0;
    private static int misses = 0;            // searches in a row that found nothing (spaces out the retries)
    private static boolean pathSprinting = false;
    private static boolean pathSound = false; // the route was whole when planned, so a break in it is news
    private static boolean walking = false;   // W held, for the hysteresis gate
    private static boolean holding = false;   // close enough: standing until they move off

    /**
     * Stop this close, and set off again past FAR. One distance for both made
     * it start and stop on every step they took.
     */
    private static double near() {
        return MassiveOsFreakyAddons.config.followDistance + 0.2;
    }
    /**
     * The route is redone when they have moved this far from where it ended.
     * It used to aim 1.2 blocks to their side, which swung round them every
     * time they turned their head, and every swing was a whole new search.
     */
    private static final double REPLAN_MOVED = 2.5;

    // Movement angles matching AutoMine/PathWalker
    private static final float WALK_ANGLE = 30f;
    private static final float WALK_KEEP = 90f; // Pathfinder rule 43: W stays down through a turn
    // With 5000, 2 of 19 walks through a town got only half a route, and one of those never arrived.
    private static final int SEARCH_BUDGET = 20000;
    private static boolean straight;
    private static final float HOP_ANGLE = 10f; // sprint-jump only when aimed this closely (Pathfinder rule 23)
    private static final float SPRINT_ANGLE = 30f; // sprinting through a gentle turn keeps the speed

    public static void start(String name) {
        targetName = name;
        active = true;
        path = null;
        pathIndex = 0;
        lastGoal = null;
        lastSearch = 0;
        misses = 0;
        walking = false;
        holding = false;
        progressAt = System.currentTimeMillis();
        Minecraft mc = Minecraft.getMinecraft();
        BotGuard.reset(mc);
        if (mc.thePlayer != null) {
            Toasts.say("§aAuto-Følg: Følger nu " + name);
        }
    }

    public static void stop() {
        if (active) {
            active = false;
            targetName = null;
            path = null;
            if (BaritoneIntegration.isAvailable()) {
                BaritoneIntegration.cancel();
            }
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null) {
                releaseKeys(mc);
                if (mc.thePlayer != null) {
                    Toasts.say("§aAuto-Følg: Stoppet.");
                }
            }
        }
    }

    public static boolean isActive() {
        return active;
    }

    public static String getTargetName() {
        return targetName;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !active) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null || targetName == null) {
            path = null;
            releaseKeys(mc);
            return;
        }
        // Don't fight the Auto Mine bot
        if (MassiveOsFreakyAddons.config.autoMineEnabled) {
            stop();
            return;
        }
        // Don't fight PathWalker (walk to celle)
        if (PathWalker.isActive()) {
            stop();
            return;
        }

        if (BotGuard.stopForMenu(mc)) {
            stop();
            return;
        }
        if (BotGuard.stopForHit(mc)) {
            Toasts.say("§cAuto-Følg: nogen slog dig.");
            stop();
            return;
        }

        // Stand still while any screen is open (when a menu does not stop it)
        if (mc.currentScreen != null && !(mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiInventory) && !(mc.currentScreen instanceof net.minecraft.client.gui.GuiChat)) {
            releaseKeys(mc);
            return;
        }

        EntityPlayer target = null;
        for (Object o : mc.theWorld.playerEntities) {
            if (o instanceof EntityPlayer) {
                EntityPlayer p = (EntityPlayer) o;
                if (p.getName().equalsIgnoreCase(targetName)) {
                    target = p;
                    break;
                }
            }
        }

        if (target == null) {
            // Player walked out of render distance - wait still
            releaseKeys(mc);
            path = null;
            return;
        }

        World w = mc.theWorld;
        double tdx = target.posX - mc.thePlayer.posX;
        double tdz = target.posZ - mc.thePlayer.posZ;
        double tdy = target.posY - mc.thePlayer.posY;
        double dist = Math.sqrt(tdx * tdx + tdz * tdz + tdy * tdy * 0.25);
        BlockPos goal = Pathfinder.startCell(w, target.posX, target.posY, target.posZ);

        if (BaritoneIntegration.isAvailable()) {
            if (dist < near()) {
                BaritoneIntegration.cancel();
                lastGoal = null;
                face(mc, target);
            } else if (lastGoal == null || lastGoal.distanceSq(goal) > REPLAN_MOVED * REPLAN_MOVED) {
                BaritoneIntegration.walkTo(goal);
                lastGoal = goal;
            }
            return;
        }

        // Close enough: stand beside them until they move off.
        if (dist < near() || (holding && dist < near() + 1.0)) {
            holding = true;
            releaseKeys(mc);
            path = null;
            face(mc, target);
            return;
        }
        holding = false;

        long now = System.currentTimeMillis();
        BlockPos feet = Pathfinder.startCell(w, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);

        // In the open on the same level: straight at them, no search at all.
        // Most following is this, and it turns with them at once instead of
        // waiting for a route.
        // Mid-hop it stays as it was: leaving this for the route every jump and
        // coming back on landing turned the camera to and fro all the time.
        boolean straightNow = mc.thePlayer.onGround
                ? Math.abs(tdy) < 0.6 && dist < 24
                    && Pathfinder.clearWalk(w, mc.thePlayer.posX, mc.thePlayer.posZ, feet.getY(), target.posX, target.posZ)
                : straight && Math.abs(tdy) < 1.6 && dist < 24;
        straight = straightNow;
        if (straightNow) {
            path = null;
            lastGoal = null;
            progressAt = now;
            steer(mc, w, feet, target.posX, target.posZ, goal);
            return;
        }

        boolean goalMoved = lastGoal == null
                || lastGoal.distanceSq(goal) > REPLAN_MOVED * REPLAN_MOVED;
        // Stuck, or (Pathfinder rule 20) the world changed under the route.
        boolean stale = path == null || now - progressAt > 3000
                || (pathSound && Pathfinder.pathBroken(w, path, pathIndex, false))
                || Pathfinder.offRoute(w, feet, mc.thePlayer.onGround, path, pathIndex);

        // A search that finds nothing has run its whole budget: 0.5s, 1s, 2s, then
        // every 4s, as the other two do. A route that is only out of date waits 0.6s.
        long gap = stale ? 500L << Math.min(misses, 3) : 600L;
        if ((goalMoved || stale) && now - lastSearch >= gap) {
            if (path != null && now - progressAt > 3000) {
                Pathfinder.stuckOn(path, pathIndex);
            }
            long began = System.nanoTime();
            path = Pathfinder.findPath(w, feet, goal, near() - 0.4, SEARCH_BUDGET, Pathfinder.safeFall(mc.thePlayer));
            Pathfinder.log("[AutoFollow-Path] " + feet + " -> " + goal + ": "
                    + (path == null || path.isEmpty() ? "no route" : path.size() + " waypoints")
                    + ", " + Pathfinder.lastExpanded + " nodes, " + (System.nanoTime() - began) / 1000000 + " ms");
            misses = path == null || path.isEmpty() ? misses + 1 : 0;
            lastSearch = now;
            pathIndex = 0;
            lastGoal = goal;
            if (path != null) {
                progressAt = now;
            }
            pathSound = path != null && Pathfinder.pathWhole(w, path, false);
        }

        if (path == null || path.isEmpty()) {
            releaseKeys(mc);
            return;
        }

        int reached = Pathfinder.consumeWaypoints(w, path, pathIndex,
                mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        if (reached != pathIndex) {
            pathIndex = reached;
            progressAt = now;
        }

        if (pathIndex >= path.size()) {
            // The end of the route, and they are not here: straight on for them.
            path = null;
            releaseKeys(mc);
            return;
        }

        BlockPos step = Pathfinder.getLineOfSightTarget(w, feet, path, pathIndex,
                mc.thePlayer.posX, mc.thePlayer.posZ);

        // A gap to jump, or a ladder: the keys are settled in Pathfinder, the same
        // for all three bots (rules 11, 27, 32 to 34).
        Pathfinder.Keys keys = Pathfinder.leapKeys(w, mc.thePlayer, feet, path, pathIndex);
        if (keys == null) {
            keys = Pathfinder.ladderKeys(w, mc.thePlayer, feet, path, pathIndex, step);
        }
        if (keys != null) {
            if (mc.thePlayer.onGround) {
                Look.aim(keys.yaw);
            } else {
                Look.snap(keys.yaw); // in the air the aim is the landing: no time to ease
            }
            releaseKeys(mc);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), keys.forward);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), keys.jump);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), keys.sprint);
            return;
        }
        if (Pathfinder.isLadder(w, feet) && !mc.thePlayer.onGround) {
            // Stepping off a ladder sideways: turn at once. Standing with the keys
            // up until lined up is, on a ladder, sliding down past the level.
            Look.snap(yawTo(mc, step.getX() + 0.5, step.getZ() + 0.5));
        }
        steer(mc, w, feet, step.getX() + 0.5, step.getZ() + 0.5, step);
    }

    @SubscribeEvent
    public void onRenderWorldLast(net.minecraftforge.client.event.RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!active || path == null || mc.thePlayer == null || !MassiveOsFreakyAddons.config.pathLine) {
            return;
        }
        Pathfinder.renderRoute(path, pathIndex, MassiveOsFreakyAddons.renderViewer(), mc.thePlayer, event.partialTicks);
    }

    private static float yawTo(Minecraft mc, double x, double z) {
        return (float) (Math.toDegrees(Math.atan2(z - mc.thePlayer.posZ, x - mc.thePlayer.posX)) - 90.0);
    }

    private static void face(Minecraft mc, EntityPlayer target) {
        Look.aim(yawTo(mc, target.posX, target.posZ));
    }

    /** Turn towards (x,z) and walk, sprint and hop as the ground ahead allows. */
    private static void steer(Minecraft mc, World w, BlockPos feet, double x, double z, BlockPos step) {
        float want = yawTo(mc, x, z);
        float diff = MathHelper.wrapAngleTo180_float(want - mc.thePlayer.rotationYaw);
        float adiff = Math.abs(diff);
        // The camera turns smoothly, each frame (Look), not in jumps each tick.
        Look.aim(want);

        boolean walk = adiff < (walking ? WALK_KEEP : WALK_ANGLE);
        if (walk) {
            walking = true;
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), true);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindBack.getKeyCode(), false);
            // Pathfinder rule 23: run only where there is room to stop.
            boolean room = Pathfinder.sprintRoom(step, mc.thePlayer.posX, mc.thePlayer.posZ, pathSprinting);
            boolean sprintNow = room && adiff < SPRINT_ANGLE;
            boolean autoJump = Pathfinder.hopStep(w, mc.thePlayer, feet, step);
            boolean ceilingClear = Pathfinder.passable(w, feet.up().up());
            // A hop cannot be steered, so it wants the aim closer than a sprint does.
            boolean doSprintJump = sprintNow && ceilingClear && adiff < HOP_ANGLE
                    && Pathfinder.hopRoom(w, feet, step, mc.thePlayer.posX, mc.thePlayer.posZ);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), sprintNow);
            // Rule 13: swimming - hold space to float up/out of water (Baritone-style).
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(),
                    doSprintJump || autoJump || Pathfinder.shouldSwimUp(mc.thePlayer));
            pathSprinting = sprintNow;
        } else {
            // Stopped to swing round. Pathfinder rule 25: and stop, rather than coast on.
            walking = false;
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindBack.getKeyCode(), Pathfinder.shouldBrake(mc.thePlayer));
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), false);
        }
    }

    private static void releaseKeys(Minecraft mc) {
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindBack.getKeyCode(), false);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), false);
        pathSprinting = false;
        walking = false;
    }
}
