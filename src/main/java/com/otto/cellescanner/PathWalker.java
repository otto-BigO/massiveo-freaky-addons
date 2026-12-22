package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.List;

/**
 * Walks the player to a target block using {@link Pathfinder} (routes around
 * walls, climbs ladders), and draws the route on the floor. Used by "Walk to
 * celle". One walk at a time; it stops on arrival, on timeout, or when cancelled.
 *
 * NOTE: AutoMine.navigate() has a very similar path-follow loop (waypoint
 * advance, ladder climb, sprint gating). The two are duplicated on purpose:
 * each is tuned separately (turn easing, walk-angle gates, re-plan policy at
 * the end of a partial path) and both are known-good. If they ever need the
 * same fix twice, hoist the shared follow logic into a helper then.
 */
public class PathWalker {

    private static final double REACH = 2.0;
    /** For a bot that has to stand on the very spot: two blocks off can be the other side of the wall. */
    private static final double REACH_SPOT = 0.9;
    // Celle walks can be long, so let the search work harder than the miner's short hops.
    // The search is about five times cheaper per node than it was (Pathfinder rule 16), which is
    // what pays for three times the reach: 20000 nodes ran out before the far end of a long wall.
    static final int SEARCH_BUDGET = 60000;
    private static final long SEARCH_EVERY = 1000; // ms between (re)searches while walking
    private static final long REPLAN_BROKEN = 400; // ...but a route the world changed under is redone sooner

    // Facing gate with hysteresis: start walking once roughly lined up, but once
    // moving keep walking through the small 45-degree jogs between diagonal
    // waypoints instead of stuttering to a stop at each one. Only a sharp turn
    // (roughly a right angle) still stops to swing around first.
    // It was 35: from that far off, the first block of walking drifts over half a
    // block sideways, which after a turn in a narrow passage is into the wall.
    private static final float WALK_START = 15f;
    private static final float WALK_KEEP = 90f; // Pathfinder rule 43: W stays down through a turn
    private static final float HOP_ANGLE = 10f; // sprint-jump only when aimed this closely (Pathfinder rule 23)

    private static BlockPos goal;
    private static List<BlockPos> path;
    private static int index;
    private static long progressAt;
    private static long lastSearch;
    private static double bestGoalDist;   // closest we've been to the goal
    private static long bestGoalDistAt;   // when that improved (for the stuck check)
    private static boolean active;
    private static boolean walking;       // forward key held (for the hysteresis gate)
    private static boolean sprinting;     // sprint key held (so sprint doesn't flicker)
    private static boolean pathSound;     // the route was whole when planned, so a break in it is news
    private static int misses;            // searches in a row that found nothing (spaces out the retries)

    /** How the last walk ended. */
    enum End { ARRIVED, STUCK, STOPPED }

    private static End end = End.STOPPED;
    /** Walking for another bot: no words about it, right up to the spot, and no jumping about on the crops. */
    private static boolean errand;

    static End end() {
        return end;
    }

    static boolean onErrand() {
        return active && errand;
    }

    private static double reach() {
        return errand ? REACH_SPOT : REACH;
    }

    private static boolean there(double flatSq, double dy) {
        return flatSq < reach() * reach() && Math.abs(dy) < (errand ? 1.5 : 3.0);
    }

    private static void stop(End how) {
        stop();
        end = how;
    }

    /** As walkTo, for a bot that goes on by itself when it is there. Look at end() once it is not active. */
    static void errandTo(BlockPos g) {
        walkTo(g);
        errand = true;
    }

    /** Start walking to a block (in the current world). */
    public static void walkTo(BlockPos g) {
        if (g == null) {
            return;
        }
        errand = false;
        end = End.STOPPED;
        goal = g;
        progressAt = System.currentTimeMillis();
        BotGuard.reset(Minecraft.getMinecraft());
        if (BaritoneIntegration.isAvailable()) {
            BaritoneIntegration.walkTo(g);
            active = true;
            return;
        }
        path = null;
        index = 0;
        misses = 0;
        lastSearch = 0; // search on the very first tick
        bestGoalDist = Double.MAX_VALUE;
        bestGoalDistAt = progressAt;
        active = true;
    }

    public static void stop() {
        if (BaritoneIntegration.isAvailable()) {
            BaritoneIntegration.cancel();
        }
        active = false;
        path = null;
        goal = null;
        walking = false;
        sprinting = false;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.gameSettings != null) {
            BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), false);
            BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), false);
            BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
            BotKeys.set(mc.gameSettings.keyBindSprint.getKeyCode(), false);
            AutoEat.stop(mc);
        }
    }

    public static boolean isActive() {
        return active;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !active) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            path = null; // between worlds: whatever comes next, this route is not in it
            releaseKeys(mc);
            return;
        }
        // Don't fight the Auto Mine bot for the controls.
        if (MassiveOsFreakyAddons.config.autoMineEnabled) {
            stop();
            return;
        }
        if (BotGuard.stopForMenu(mc)) {
            stop();
            return;
        }
        if (BotGuard.stopForHit(mc)) {
            message(mc, "§cGå til celle: stoppet, nogen slog dig.");
            stop();
            return;
        }

        if (BaritoneIntegration.isAvailable()) {
            double gdx = (goal.getX() + 0.5) - mc.thePlayer.posX;
            double gdz = (goal.getZ() + 0.5) - mc.thePlayer.posZ;
            double gdy = goal.getY() - mc.thePlayer.posY;
            if (there(gdx * gdx + gdz * gdz, gdy)) {
                arrived(mc);
                return;
            }
            if (!BaritoneIntegration.isPathing() && !BaritoneIntegration.hasPath()) {
                if (System.currentTimeMillis() - progressAt > 2000) {
                    message(mc, "§cKunne ikke finde vej til cellen.");
                    stop(End.STUCK);
                    return;
                }
            }
            return;
        }

        // Pause (hands off the keys) while any screen is open, except inventory or chat.
        if (mc.currentScreen != null && !(mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiInventory) && !(mc.currentScreen instanceof net.minecraft.client.gui.GuiChat)) {
            releaseKeys(mc);
            AutoEat.stop(mc);
            return;
        }
        // Auto-eat so we don't starve on a long walk (sprinting burns hunger).
        if (AutoEat.tick(mc)) {
            releaseKeys(mc);
            return; // eating - hold still
        }
        tickWalk(mc);
    }

    private void tickWalk(Minecraft mc) {
        long now = System.currentTimeMillis();

        // Arrived?
        double gdx = (goal.getX() + 0.5) - mc.thePlayer.posX;
        double gdz = (goal.getZ() + 0.5) - mc.thePlayer.posZ;
        double gdy = goal.getY() - mc.thePlayer.posY;
        if (there(gdx * gdx + gdz * gdz, gdy)) {
            arrived(mc);
            return;
        }

        // Track progress toward the goal; give up only if we stop getting closer for
        // a while (so a far but reachable celle keeps going, segment by segment).
        double goalDist = Math.sqrt(gdx * gdx + gdy * gdy + gdz * gdz);
        if (goalDist < bestGoalDist - 0.5) {
            bestGoalDist = goalDist;
            bestGoalDistAt = now;
        }
        if (now - bestGoalDistAt > 20000) {
            message(mc, "§cWalk to celle: sidder fast / kan ikke komme tættere på cellen.");
            stop(End.STUCK);
            return;
        }

        BlockPos currentGoal = goal;
        BlockPos portalEntrance = null;
        String targetCelleId = errand ? null : CelleFinder.getTarget();
        CellePositions.Entry targetCelle = targetCelleId != null ? CellePositions.get(targetCelleId) : null;
        String targetGang = targetCelle != null ? targetCelle.gang : null;

        if (targetGang != null) {
            PortalRouting.Portal portal = PortalRouting.getPortalForGang(targetGang);
            if (portal != null) {
                String playerGang = null;
                CellePositions.Entry closest = null;
                double closestDist = Double.MAX_VALUE;
                for (CellePositions.Entry pe : CellePositions.snapshot().values()) {
                    if (pe.x == 0 && pe.y == 0 && pe.z == 0) continue;
                    double dx = pe.x - mc.thePlayer.posX;
                    double dy = pe.y - mc.thePlayer.posY;
                    double dz = pe.z - mc.thePlayer.posZ;
                    double dist = dx * dx + dy * dy + dz * dz;
                    if (dist < closestDist) {
                        closestDist = dist;
                        closest = pe;
                    }
                }
                if (closest != null && closestDist < 1600.0) { // within 40 blocks
                    playerGang = closest.gang;
                }
                if (playerGang == null || !playerGang.equalsIgnoreCase(targetGang)) {
                    portalEntrance = portal.getEntrance();
                }
            }
        }

        if (portalEntrance == null) {
            portalEntrance = PortalRouting.getPortalEntranceFor(
                    mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ,
                    goal.getX() + 0.5, goal.getY() + 0.5, goal.getZ() + 0.5
            );
        }

        if (portalEntrance != null) {
            currentGoal = portalEntrance;
        }

        World w = mc.theWorld;
        BlockPos feet = new BlockPos(MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posY), MathHelper.floor_double(mc.thePlayer.posZ));

        boolean stale = path == null || now - progressAt > 3000; // no path yet, or stuck
        // Pathfinder rule 20: the world changed under the route - plan again now.
        boolean broken = !stale && (pathSound && Pathfinder.pathBroken(w, path, index, false)
                || Pathfinder.offRoute(w, feet, mc.thePlayer.onGround, path, index));
        // A search that finds nothing has run its whole budget: retry after 1s, 2s, then every 4s.
        long wait = broken ? REPLAN_BROKEN
                : (path == null ? SEARCH_EVERY << Math.min(Math.max(misses - 1, 0), 2) : SEARCH_EVERY);
        if ((stale || broken) && now - lastSearch >= wait) {
            if (path != null && !path.isEmpty() && now - progressAt > 3000) {
                Pathfinder.stuckOn(path, index); // rule 42: three seconds on this move, go round it next time
            }
            search(w, feet, currentGoal, mc, now);
        }
        if (path == null || path.isEmpty()) {
            // Not even a partial toward the goal - stand still and keep searching.
            releaseKeys(mc);
            return;
        }

        int reached = Pathfinder.consumeWaypoints(w, path, index,
                mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        if (reached != index) {
            index = reached;
            progressAt = now;
        }
        if (index >= path.size()) {
            // The route was walked to its end. If that end is where the search
            // counts the goal as reached, walk onto it and we are there: the
            // check at the top measures from the player and can disagree by a
            // hair, and then the walk was planned again every tick while the
            // player stood on its waypoint, two blocks from the celle.
            BlockPos last = path.get(path.size() - 1);
            if (currentGoal == goal && last.distanceSq(goal) <= reach() * reach()) {
                double ex = last.getX() + 0.5 - mc.thePlayer.posX, ez = last.getZ() + 0.5 - mc.thePlayer.posZ;
                if (ex * ex + ez * ez <= 0.35 * 0.35) {
                    arrived(mc);
                    return;
                }
                index = path.size() - 1; // ticked off from up to 0.8 away: walk it out
            } else {
                // It was a partial path - re-plan from here now (new chunks have
                // loaded as we walked, so the next segment goes further). Not
                // every tick, though: when there is nowhere further to go the next
                // one ends here too, and a whole search twenty times a second is
                // the game standing still.
                if (now - lastSearch < REPLAN_BROKEN) {
                    releaseKeys(mc);
                    return;
                }
                search(w, feet, currentGoal, mc, now);
                progressAt = now;
                if (path == null || path.isEmpty()) {
                    releaseKeys(mc);
                    return;
                }
            }
        }
        BlockPos step = Pathfinder.getLineOfSightTarget(w, feet, path, index,
                mc.thePlayer.posX, mc.thePlayer.posZ);

        // A gap to jump, or a ladder: the keys are settled in Pathfinder, the same
        // for all three bots (rules 11, 27, 32 to 34).
        Pathfinder.Keys keys = Pathfinder.leapKeys(w, mc.thePlayer, feet, path, index);
        if (keys == null) {
            keys = Pathfinder.ladderKeys(w, mc.thePlayer, feet, path, index, step);
        }
        if (keys != null) {
            if (mc.thePlayer.onGround) {
                Look.aim(keys.yaw);
            } else {
                Look.snap(keys.yaw);
            }
            releaseKeys(mc);
            BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), keys.forward);
            BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), keys.jump);
            BotKeys.set(mc.gameSettings.keyBindSprint.getKeyCode(), keys.sprint);
            return;
        }
        double px = mc.thePlayer.posX, pz = mc.thePlayer.posZ;
        if (Pathfinder.isLadder(w, feet) && !mc.thePlayer.onGround) {
            // Stepping off a ladder sideways, part way up. Turn at once: turning at
            // the usual pace means standing with the keys up until lined up, and on
            // a ladder that is sliding down, past the level, to be climbed back up
            // (facing the wall again) for the next try. It never got off.
            Look.snap((float) (Math.toDegrees(
                    Math.atan2(step.getZ() + 0.5 - pz, step.getX() + 0.5 - px)) - 90.0));
        }
        // Pathfinder rule 23: run only where there is room to stop. More room is
        // asked to start a sprint than to keep one, so the FOV doesn't pump.
        boolean sprint = Pathfinder.sprintRoom(step, px, pz, sprinting);
        faceAndWalk(mc, step.getX() + 0.5, step.getZ() + 0.5, sprint,
                sprint && !errand && Pathfinder.hopRoom(w, feet, step, px, pz), Pathfinder.hopStep(w, mc.thePlayer, feet, step));
    }

    /** Off the server: the celle it was walking to is not here any more. */
    @SubscribeEvent
    public void onDisconnect(net.minecraftforge.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        active = false;
        end = End.STOPPED;
        path = null;
    }

    /** Plan the route afresh from where the player stands. */
    private void search(World w, BlockPos feet, BlockPos to, Minecraft mc, long now) {
        long began = System.nanoTime();
        // Mid-hop, on a slab, against a fence: plan from the cell really stood in (Pathfinder rule 38).
        feet = Pathfinder.startCell(w, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        path = Pathfinder.findPath(w, feet, to, to == goal ? reach() : REACH, SEARCH_BUDGET, Pathfinder.safeFall(mc.thePlayer));
        lastSearch = now;
        index = 0;
        Pathfinder.log("[PathWalker-Path] " + feet + " -> " + to + ": "
                + (path == null || path.isEmpty() ? "no route" : path.size() + " waypoints")
                + ", " + Pathfinder.lastExpanded + " nodes, " + (System.nanoTime() - began) / 1000000 + " ms");
        if (path == null || path.isEmpty()) {
            misses++;
            pathSound = false;
            return;
        }
        misses = 0;
        progressAt = now;
        pathSound = Pathfinder.pathWhole(w, path, false);
    }

    /**
     * Ease the look toward (x,z) and walk once roughly facing it. With room ahead
     * it sprints, and with more room sprint-jumps (bunny-hops) to cover ground
     * faster; near turns it drops to a walk and auto-jumps 1-block steps.
     */
    private void faceAndWalk(Minecraft mc, double x, double z, boolean sprint, boolean hop, boolean stepUp) {
        double dx = x - mc.thePlayer.posX;
        double dz = z - mc.thePlayer.posZ;
        float want = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float diff = MathHelper.wrapAngleTo180_float(want - mc.thePlayer.rotationYaw);
        Look.aim(want); // smoothly, each frame

        float adiff = Math.abs(diff);
        float gate = walking ? WALK_KEEP : WALK_START;
        if (adiff < gate) {
            walking = true;
            BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), true);
            BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), false);
            boolean sprintNow = sprint && adiff < 30f; // a gentle turn keeps the run
            BlockPos feet = new BlockPos(MathHelper.floor_double(mc.thePlayer.posX),
                    MathHelper.floor_double(mc.thePlayer.posY), MathHelper.floor_double(mc.thePlayer.posZ));
            boolean ceilingClear = Pathfinder.passable(mc.theWorld, feet.up().up());
            // A hop cannot be steered, so it wants the aim closer than a sprint does.
            boolean doSprintJump = sprintNow && hop && adiff < HOP_ANGLE && ceilingClear;
            BotKeys.set(mc.gameSettings.keyBindSprint.getKeyCode(), sprintNow);
            // Rule 13: swimming - hold space to float up/out of water (Baritone-style).
            BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(),
                    doSprintJump || stepUp || Pathfinder.shouldSwimUp(mc.thePlayer));
            sprinting = sprintNow;
        } else {
            // Stopped to swing round. Pathfinder rule 25: and stop, rather than coast on.
            releaseKeys(mc);
            BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), Pathfinder.shouldBrake(mc.thePlayer));
        }
    }

    private void releaseKeys(Minecraft mc) {
        BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindSprint.getKeyCode(), false);
        walking = false;
        sprinting = false;
    }

    private void arrived(Minecraft mc) {
        message(mc, "§aWalk to celle: ankommet.");
        if (!errand) {
            CelleFinder.clearTarget(); // stop showing the sign outline once we're there
        }
        stop(End.ARRIVED);
    }

    private void message(Minecraft mc, String text) {
        if (mc.thePlayer != null && !errand) {
            Toasts.say(text);
        }
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (!active || path == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null && MassiveOsFreakyAddons.config.pathLine) {
            Pathfinder.renderRoute(Mark.ROUTE_WALK, path, index, MassiveOsFreakyAddons.renderViewer(), mc.thePlayer, event.partialTicks);
        }
    }
}
