package com.otto.cellescanner;

import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/**
 * A* pathfinding over standable feet positions, plus the helpers the walking
 * bots (AutoMine, PathWalker, AutoFollow) use to follow the planned route.
 *
 * THE RULES - every one of these was earned from a real in-game bug. Change
 * them only with proof of the new behavior: a debug log (cellescanner-debug.txt),
 * the harness (./gradlew pathTest, src/test) which checks what the search
 * plans against these rules written out the slow way, or the game test
 * (CELLE_GAMETEST=1 ./gradlew gameTest, src/gametest) which lets the bots
 * loose in a real world. Rules 16 on were proven with those two.
 *
 *  1. A cell is PASSABLE if it has no collision box, a short one (carpets,
 *     plates, a shut trapdoor, <= 0.19 high), or is a LADDER/VINE. Ladders have a thin but
 *     FULL-HEIGHT box; without the explicit exception the search could only
 *     ever board a ladder at its TOP rung (the 66-node floor-lock bug).
 *  2. You can STAND on a block whose collision top is 0.5..1.0 high (slab..
 *     full). WATER delegates to the block under it (the water-logged pit floor).
 *  3. You can STAND IN a ladder cell whenever the cell above is passable.
 *  4. Moves: walk level (incl. onto ladders), jump up 1 (needs head clearance
 *     at source AND destination), drop up to maxFall blocks (survivable, see
 *     safeFall), climb ladders straight up/down, and cut level diagonals only
 *     when BOTH orthogonal cells are clear (no corner clipping; rule 28 adds
 *     diagonals up and down one).
 *  5. Costs: 1.0 per step (1.414 diagonal), +1.2/block up, +0.45/block down
 *     (a straight drop beats a long detour), +15.0 per block that must be
 *     MINED (allowMining) - so digging is a last resort, never a shortcut.
 *  6. maxFall comes from health: fall damage is (blocks - 3), keep a ~3-heart
 *     buffer, always allow 3, never above 20. FREE_FALL is the furthest drop
 *     that costs nothing.
 *  7. If the goal is unreachable, return the path to the closest point found
 *     (if it is real progress, > 0.5 closer) so the bot advances and re-plans
 *     as chunks load; otherwise null - and log the failure with node counts.
 *  8. Waypoint consumption is lenient around ladders: a ladder waypoint counts
 *     as reached from ~1.118 blocks away horizontally and up to 3 blocks below
 *     (standing above a shaft), a normal one from ~0.81. NOTE: both radii are
 *     compared as SQUARED distance against 1.25/0.65 - a long-standing quirk
 *     the ladder-mount handoff is tuned around. Do not "fix" it.
 *  9. Never skip PAST a waypoint whose segment changes Y or sits on a ladder -
 *     shortcuts are for flat ground only.
 * 10. Path smoothing (line-of-sight) only on the same Y level, never while
 *     standing on a ladder (climbing needs exact targets).
 * 11. Climb decision (shared by all three bots via climbDecision, so the
 *     clones can never drift apart again):
 *       UP   when the step is above the player and posY is below the exit
 *            threshold - top rung exits at rung + 0.5 (the player physically
 *            cannot climb past ~rung + 0.12, so a higher bar locks the bot
 *            staring at the wall); mid-column exits at step - 0.25.
 *       DOWN when the step is below - unconditionally mid-column (a threshold
 *            there causes bouncing at block boundaries), but at the TOP rung
 *            only once posY < rung + 0.9 (so the bot walks onto the shaft
 *            instead of freezing at the pit edge).
 * 12. HAZARDS are never passable, even when mining: lava, fire and cobwebs
 *     have no (or no useful) collision box, so without this rule the search
 *     saw them as free air and routed straight through. Cactus is never a
 *     floor (contact damage). Checked BEFORE the mining exception - we do
 *     not dig into lava.
 * 13. WATER is a vertical corridor, like a ladder: from a water cell the
 *     search may swim UP one (and sink down one). Execution side (1.8.9):
 *     while in water and not standing on its floor, HOLD SPACE - the player
 *     floats to the surface and bobs out over the bank (Baritone-style,
 *     shouldSwimUp). Standing in 1-deep water (the water-logged pit floor,
 *     onGround true) does NOT swim, so mining there stays undisturbed.
 * 14. Terrain drag is costed: a step into water costs +0.5, onto soul sand
 *     +0.3, so dry fast routes win when they exist without forbidding the
 *     slow ones.
 * 15. Checkpoints may be SKIPPED, never walked back to. When the player ends
 *     up clearly closer (a full block+, within 3) to a LATER waypoint - fell
 *     past ladder rungs, got bumped, overshot - the index fast-forwards to it
 *     (consumeWaypoints' recovery pass) instead of steering backward.
 * 16. The search remembers what it learned about each block for the length of
 *     one search (Grid). The same block used to be looked up about 60 times
 *     per node, so a failed 20000 node search cost 1.2 million world lookups
 *     and froze the game for a frame or ten. The Grid answers exactly as the
 *     public rules above do (the harness checks one against the other); it
 *     only stops asking twice.
 * 17. Smoothing is a WALK check, not a sight line: the straight line needs
 *     footing under it the whole way and room for the player's width. A sight
 *     line through air walked the bot into the very pit the A* had routed
 *     around, and cut wall corners it then had to hop its way along.
 * 18. Goal in chunks that are not loaded yet: plan to the edge of the loaded
 *     world (the frontier node with the lowest total estimate) and stop
 *     searching there, instead of burning the whole budget and then walking to
 *     the nearest point as the crow flies, which is often a dead end against
 *     a wall. Goal loaded but unreachable: rule 7, unchanged.
 * 19. With mining allowed, a solid block ahead can be dug THROUGH, stepped UP
 *     onto, or dug DOWN past, and every block the move sweeps is costed -
 *     the ceiling over the bot included, since a hop needs it gone. The old
 *     else-if chain only ever offered the level tunnel, so the "staircase"
 *     was never planned: a pit 5 deep became a 12 block tunnel to the ladder.
 *     Diagonals never dig. obstruction() tells the follower what to break.
 * 20. A route is only as good as the world it was planned in. pathBroken()
 *     checks the next few waypoints every tick, so a refilled mine or a hole
 *     someone else dug triggers a re-plan at once instead of after 3s stuck.
 * 21. A fence is never a floor. 1.8.9 hands back a fence's box as 1.0 high
 *     though it collides at 1.5, so the height rule let the search plan a hop
 *     onto one, and the bot would stand jumping at a fence it cannot clear.
 *     Glass panes and iron bars are not floors either: an eighth of a block
 *     wide on top, and the bot walked into the pane instead (pathFuzz).
 * 22. Mid-hop the feet are a cell above the ground the route runs on. The
 *     steering used to give up on smoothing for as long as that lasted and
 *     aim at the current waypoint instead, which after a diagonal start was
 *     BEHIND the player: the bot turned round in the air and lost its sprint.
 *     Smoothing now works from the ground under the jump (groundLevel).
 * 23. Run only where there is room to stop. A sprint cannot be braked in the
 *     air, and "the path is straight after the next waypoint" said nothing
 *     about the corner the player was still running at, so the bot sprint-
 *     jumped into every turn and bounced off the far wall. Sprinting needs a
 *     clear walk of 3.5 blocks to the steer target (2 to keep it up), a
 *     sprint-jump 5, with headroom for the jump along it (sprintRoom, hopRoom).
 * 24. A bump is a reason to jump only when the route goes UP from here. The
 *     followers jumped on any touch of a block, so a scrape along a wall after
 *     a turn became a hop on the spot: half a second lost at every corner of a
 *     narrow corridor, and the look of a bot. A step the search planned puts
 *     the steer target a level above the ground (routeClimbs); a wall beside
 *     a level route is nothing to jump at.
 * 25. Stopping to turn means stopping. Letting go of forward at a walk coasts
 *     a quarter of a block further, which at a corner in a narrow passage is
 *     past the middle and onto the far wall. While the follower stands turning
 *     it taps back for as long as the player is still sliding the way it faces
 *     (shouldBrake), as a person does, and stops within a few hundredths.
 * 26. A fall that hurts is paid for: 6 for every half heart, on top of the
 *     drop's own cost, and nothing when the landing is water or a ladder
 *     (neither hurts). At 0.45 a block and nothing more, a 14 block drop into
 *     the mine, five and a half hearts, beat the ladder beside it every time.
 *     A straight drop still beats a GIANT detour, which is what rule 5 was
 *     after; it no longer beats a short one. Auto Mine goes further and does
 *     not plan a fall that hurts at all until nothing else gets there.
 * 27. Down a ladder from the top: creep in, then hold the middle. Walking
 *     into the shaft at a walk carries the player on through the air (drag
 *     takes only 9% a tick) and out of the ladder's cell on the open side:
 *     with the mine on that side, a 14 block fall past the ladder it was
 *     taking to avoid one. Nobody saw it because the bot never took a ladder
 *     down; rule 5 had it jump. So: over the last block before the edge,
 *     forward is pressed a tick at a time (descend), and once in the column
 *     the little steering there is in the air goes into staying in the
 *     middle of the cell, clear of the wall (touching it means climbing).
 * 28. Diagonals may also go up or down one, when nothing has to be dug, both
 *     cells brushed past have head room, and what is in them at foot level is
 *     air or a block that holds a player (never lava, a web, a cactus or a
 *     fence). On a slope the level-only rule gave a zigzag of square steps.
 * 29. A diagonal past a cell with no floor costs 0.7 more. On the line itself
 *     the player clears the corner; a third of a block off it, after a hop or
 *     a turn, it does not, and went down the very pit the route avoided. 0.7
 *     makes the square way round on solid ground the cheaper one, and still
 *     leaves the diagonal where it is the only way.
 * 30. Jump for a step before touching it. Walking into the block first stops
 *     the player dead, and then it crawls over the edge: about nine ticks for
 *     every block of height. Jumping from up to 0.7 out keeps the speed.
 *     Rules 28 to 30 over 354 walks in hills with pits and pillars (pathTest):
 *     falls 9 to 0, getting stuck 55 to 1, and 263 ticks a walk to 234.
 * 31. A route does not end hanging on a ladder while there is ground to stand
 *     on within reach. The top rung beside the mine's first block was "there",
 *     so the route ended on it, the bot let go, slid down, planned the same
 *     route and climbed back, for good (log, 12 December). Only when nothing
 *     better turns up in HANG_LOOK nodes is the rung taken.
 * 32. Off a ladder, push at the way OUT. Pushing against any block climbs, not
 *     only the wall the ladder hangs on. The bot pushed at the wall up to the
 *     top, then turned round to walk off, slid most of a block while crossing
 *     the shaft, turned back to the wall to regain it, and never got off. Now
 *     it turns to the block it is getting onto from a block and a half below,
 *     climbs against that, and pops out over it (ladderKeys).
 * 33. The top of a ladder is not a floor. It reads as a full block, but only an
 *     eighth of one is there, so routes were planned straight across the shaft
 *     and the bot fell down it. Nor does anybody shuffle sideways or cut a
 *     corner while hanging: up or down the column it is on, and off it square.
 * 34. A gap one block wide and too deep to step through can be jumped
 *     (leapKeys). It costs more than walking round one, less than a long
 *     detour, and is never planned over lava, fire, a web or a cactus.
 * 35. At the edge of a hole in the mine, sneak (overEdge). Sneaking is how the
 *     game itself keeps a player from walking off an edge.
 * 36. A jump rises 1.25. From a floor under 0.75 high (a slab) there is no
 *     jump up onto a full block or a stair: that is 1.5 (tooHigh). Found by
 *     the random walks (./gradlew pathFuzz), stuck at the foot of a stair.
 * 37. Ladders, found the same way: standing on the floor of a ladder cell,
 *     a step down beside it is walked, not slid (climbDecision); a column is
 *     entered from beside it before it is pushed up (its own edge stops a
 *     player sliding along the wall into it); and the column to get down is
 *     the one the route goes down, not the one the feet are in. A ladder
 *     the route does not get on (one hanging over the step) is no ladder.
 * 38. Plan from the cell the player is really in (startCell): above a slab
 *     or a stair it stands on, and beside a fence post it leans on.
 * 39. A waypoint a cell up is reached once the feet are near its floor, not
 *     on brushing it mid-jump (belowFloorOf).
 * 40. No jump from thin air: the cell over the top of a ladder is reached by
 *     climbing and left level, never hopped up from. And a search started in
 *     the air over a ladder starts on the ladder (startCell).
 * 41. Heights come from the boxes the game collides a player with
 *     (shapeTop), not the one box getCollisionBoundingBox gives: for a
 *     brewing stand that changed with what was drawn last. A floor is a
 *     fifth of a cell or more at its top: not a rod, a post or a pane. A
 *     shut trapdoor (0.1875) is walked over like a carpet.
 * 42. A move a bot stood stuck on for three seconds costs thirty blocks
 *     more, each time, for two minutes (stuckOn): whatever stopped it, the
 *     next route goes round if there is a way round.
 * 44. A gap two wide is jumped too, at a sprint (leap with wide 2,
 *     leapKeys). The sprint key is held through the jump, as a player would.
 *     Three wide is left out: it only just makes it, and a miss is a fall.
 * 45. Up a ladder and straight on over the edge it hangs on, W held and eyes
 *     ahead all the way, also when the route goes off to the side up there
 *     (overTop). Turning to the side while still on the ladder is a few ticks
 *     of not pushing at the wall, and those slid half a block back down.
 * 46. Down a ladder: hang on until what is left to fall costs nothing. The
 *     rungs count as reached from three blocks up (rule 8), so the route said
 *     "off here" that much too early, and every trip into the mine cost a heart
 *     and a half.
 * 43. Walking climbs 0.6 by itself. A rise of that or less (a slab, a snow
 *     layer, half a stair) is walked up holding W, and so are stairs from
 *     their low side; a jump is only for more (hopStep). Forward is held
 *     through turns up to 90 degrees, and never let go to end a sprint: a
 *     player holds W, they do not tap it.
 * 47. A rung is reached from its own column. Standing on the edge above and
 *     beside it is near enough by rule 8, so the whole ladder was ticked off
 *     from up there, and the next waypoint was the floor of the shaft: the bot
 *     walked off the edge to it. With a layer near the top it always did.
 * 48. Through an open door (doorway).
 */
public final class Pathfinder {

    // ---- tuning constants (see THE RULES above) -----------------------------

    private static final int DEFAULT_MAX_NODES = 6000;
    private static final int DEFAULT_MAX_FALL = 4;

    private static final double PASSABLE_MAX_HEIGHT = 0.19; // carpets, plates, a shut trapdoor (0.1875): the head still clears 2.0
    private static final double FLOOR_MIN_AREA = 0.2;       // rule 41: a floor is this much of a cell; not a rod, a post, a pane
    private static final double WALK_ON_MIN_HEIGHT = 0.5;   // slab
    private static final double WALK_ON_MAX_HEIGHT = 1.0;   // full block (fences are 1.5)
    private static final double LOW_FLOOR = 0.75;           // rule 36: a slab, a bed; under this a jump cannot reach a full block

    private static final double COST_DIAGONAL = 1.414;
    private static final double COST_UP_PER_BLOCK = 1.2;
    private static final double COST_DOWN_PER_BLOCK = 0.45;
    private static final double COST_MINE_PER_BLOCK = 15.0;
    private static final double COST_WATER = 0.5;     // rule 14: swimming is slow
    private static final double COST_SOUL_SAND = 0.3; // rule 14: walking drag
    private static final double COST_FALL_DAMAGE = 6.0; // rule 26: per half heart lost to a drop

    private static final double COST_LEDGE = 0.7;     // rule 29: cutting a corner over a drop

    private static final double COST_SHUFFLE = 3.0;   // rule 33: sideways while hanging on a ladder
    private static final double COST_LEAP = 2.2;      // rule 34: on top of the two blocks it covers
    private static final int LEAP_LOOK = 24;          // rule 34: how far down a gap is looked for something deadly
    private static final int HANG_LOOK = 600;         // rule 31: nodes spent looking for ground to end on
    private static final double LEAVE_FROM = 1.4;     // rule 32: turn to the way out this far below it
    private static final double LEAVE_KEEP = 2.6;     // ...and keep at it until this far below
    private static final double LEAP_FROM = 0.25;     // rule 34: take off this far past the middle of the last block
    private static final double LEAP_LET_GO = 1.6;    // ...and stop pushing this far along, to land in the middle
    private static final double COST_LEAP2 = 3.2;     // rule 44: a two wide gap, sprint-jumped
    private static final double LEAP2_FROM = 0.45;    // ...taken off at the very edge, for the most reach
    private static final double LEAP2_LET_GO = 2.6;   // ...and pushed until just short of the middle of the landing

    private static final double EDGE_TICKS = 3.0;     // rule 35: how far ahead an edge is looked for

    private static final double PARTIAL_MIN_PROGRESS = 0.5;

    private static final int WAYPOINT_LOOKAHEAD = 16;
    // Rule 8: these two are compared against SQUARED horizontal distance.
    private static final double WP_RADIUS_SQ = 0.65;
    private static final double WP_LADDER_RADIUS_SQ = 1.25;
    private static final double WP_VERT_UP = 1.3;
    private static final double WP_VERT_DOWN = -1.3;
    private static final double WP_LADDER_VERT_DOWN = -3.0;

    // Measured: 16 walks 0.1 to 1.5% shorter and costs three times the lookups.
    private static final int LOS_LOOKAHEAD = 6;
    private static final double LOS_STEP = 0.1;
    // Rule 17: half the player's width (0.3) and a little over, to cover what
    // falls between two samples of the line.
    private static final double BODY_HALF = 0.33;
    private static final double BODY_FLUSH = 0.27;     // ...and a little under, for a player already against a wall
    // Rule 23: a hop cannot be steered, so whatever the aim is off by at take-off
    // it lands off by. The strip checked for a hop is this wide each side.
    private static final double HOP_HALF = 0.65;
    private static final double BRAKE_SPEED = 0.05;    // rule 25: blocks per tick; slower than this is stopped
    private static final double TURN_SLACK = 0.18;     // rule 17: this short of a corner, the turn clears it

    private static final double TICK_TRAVEL = 0.36;    // rule 17: furthest a sprint-jump carries in a tick
    private static final double SPRINT_START = 3.5;    // rule 23: clear walk needed to break into a run
    private static final double SPRINT_KEEP = 2.0;     // ...and to keep running
    private static final double HOP_MIN = 5.0;         // ...and to sprint-jump: a hop carries about 4.2

    private static final int PATH_CHECK_AHEAD = 5;     // rule 20
    private static final double FRONTIER_MIN_DIST = 2.0; // rule 18: nearer than this is not progress
    private static final int MINE_DROP_MAX = 2;        // rule 19: deepest step down that is dug

    private static final double STEP_UP = 0.6;        // rule 43: what walking climbs by itself
    private static final double HOP_STEP_GAP = 0.7;   // rule 30: jump for a step this far from its face
    private static final double HOP_STEP_SPEED = 0.08; // ...when moving at it at least this fast (blocks a tick)

    private static final double EXIT_TOP_RUNG = 0.5;   // leave climb mode at rung + 0.5
    private static final double EXIT_MID_RUNG = 0.25;  // leave climb mode at step - 0.25
    private static final double ENTER_TOP_RUNG = 0.9;  // start sliding below rung + 0.9

    private static final double LADDER_SIDE = 0.3;     // rule 11: further than this off the column's middle, get into it first
    private static final double DESCEND_NEAR = 1.3;    // rule 27: start creeping this near the ladder's column
    private static final double DESCEND_CREEP = 0.04;  // ...pressing forward only when slower than this (blocks a tick)
    private static final double DESCEND_PAST = 0.15;   // ...aiming this far past the middle, away from the wall
    private static final double DESCEND_DRIFT = 0.15;  // ...and in the air, steering back when this far off the middle

    private static final int SAFE_FALL_MIN = 3;
    /** The furthest a player can drop without losing health (rule 6). */
    public static final int FREE_FALL = SAFE_FALL_MIN;
    private static final int SAFE_FALL_MAX = 20;
    private static final int SAFE_FALL_HEART_BUFFER = 3;

    private static final String LOG_FILE = "cellescanner-debug.txt";

    private static final EnumFacing[] MOVE_DIRS =
            {EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.WEST};

    private Pathfinder() {
    }

    // ---- block rules: what the world lets a player do -----------------------

    /** Rule 1: can a player's body occupy this cell? */
    public static boolean passable(World w, BlockPos p) {
        return passable(w, p, false);
    }

    public static boolean passable(World w, BlockPos p, boolean allowMining) {
        // Single block lookup - this runs on thousands of cells per search.
        IBlockState st = w.getBlockState(p);
        net.minecraft.block.Block block = st.getBlock();
        if (block == Blocks.lava || block == Blocks.flowing_lava
                || block == Blocks.fire || block == Blocks.web) {
            return false; // rule 12: hazards - never, not even when mining
        }
        if (allowMining && AutoMine.isMinableBlock(w, p)) {
            return true; // we may dig through it (costed in the search, rule 5)
        }
        if (block == Blocks.ladder || block == Blocks.vine) {
            return true; // rule 1: thin-but-full-height box, but enterable
        }
        return shapeTop(w, p, st) <= PASSABLE_MAX_HEIGHT
                || block instanceof net.minecraft.block.BlockDoor && doorway(w, p);
    }

    /**
     * Rule 48: an open door still stands in its cell, three sixteenths thick along
     * one side, with room for a player past it. Which way it is turned says it all:
     * free along the panel, and wall (or the other door of two) behind it and across.
     * A shut door has the wall along its panel and is never this.
     */
    private static boolean doorway(World w, BlockPos p) {
        if (SHAPE.isEmpty()) {
            return false;
        }
        AxisAlignedBB panel = SHAPE.get(0);
        boolean alongX = panel.maxX - panel.minX > panel.maxZ - panel.minZ;
        BlockPos a = alongX ? p.west() : p.north(), b = alongX ? p.east() : p.south();
        BlockPos c = alongX ? p.north() : p.west(), d = alongX ? p.south() : p.east();
        return clearCell(w, a) && clearCell(w, b) && !clearCell(w, c) && !clearCell(w, d);
    }

    private static boolean clearCell(World w, BlockPos p) {
        return shapeTop(w, p, w.getBlockState(p)) <= PASSABLE_MAX_HEIGHT;
    }

    // Rule 41: one reusable list; the search and the bots run on the client thread only.
    private static final List<AxisAlignedBB> SHAPE = new ArrayList<AxisAlignedBB>();
    private static double shapeArea;

    /**
     * Rule 41: how high a player bumps into something in this cell, from the
     * boxes the game itself collides with (-1 for nothing at all), and in
     * {@code shapeArea} how much of the cell is that high. The single box
     * getCollisionBoundingBox hands back is not what a player meets: a brewing
     * stand read as 0.125 or 1.0 by what was drawn last, with a rod in it 0.875
     * high that stops a player.
     */
    /** Rule 43: the height a player stands at in this cell: on what is in it, or on the floor under it. */
    static double floorTop(World w, BlockPos cell) {
        double in = floorHeight(w, cell);
        return in > 0.0 && canWalkOn(w, cell) ? cell.getY() + in : cell.getY() - 1 + floorHeight(w, cell.down());
    }

    static double shapeTop(World w, BlockPos p, IBlockState st) {
        net.minecraft.block.Block block = st.getBlock();
        shapeArea = 0.0;
        if (block == Blocks.air) {
            return -1.0;
        }
        int x = p.getX(), y = p.getY(), z = p.getZ();
        SHAPE.clear();
        try {
            block.addCollisionBoxesToList(w, p, st, new AxisAlignedBB(x, y, z, x + 1, y + 1.5, z + 1), SHAPE, null);
        } catch (RuntimeException e) {
            SHAPE.clear();
            AxisAlignedBB one = block.getCollisionBoundingBox(w, p, st);
            if (one != null) {
                SHAPE.add(one);
            }
        }
        double top = -1.0;
        for (AxisAlignedBB b : SHAPE) {
            top = Math.max(top, b.maxY - y);
        }
        for (AxisAlignedBB b : SHAPE) {
            if (b.maxY - y > top - 0.01) {
                shapeArea += (b.maxX - b.minX) * (b.maxZ - b.minZ);
            }
        }
        return top;
    }

    /** Rule 12: blocks that hurt or trap - the search must never enter them. */
    public static boolean isHazard(World w, BlockPos p) {
        net.minecraft.block.Block block = w.getBlockState(p).getBlock();
        return block == Blocks.lava || block == Blocks.flowing_lava
                || block == Blocks.fire || block == Blocks.web;
    }

    /** Rule 13: still or flowing water. */
    public static boolean isWater(World w, BlockPos p) {
        net.minecraft.block.Block block = w.getBlockState(p).getBlock();
        return block == Blocks.water || block == Blocks.flowing_water;
    }

    /** Rule 2: is this block a floor the player can stand on top of? */
    public static boolean canWalkOn(World w, BlockPos p) {
        IBlockState st = w.getBlockState(p);
        net.minecraft.block.Block block = st.getBlock();
        if (block == Blocks.cactus) {
            return false; // rule 12: contact damage - never a floor
        }
        if (block instanceof BlockFence) {
            return false; // rule 21: reads as 1.0 high, collides at 1.5
        }
        if (block instanceof net.minecraft.block.BlockPane) {
            return false; // rule 21: glass panes and iron bars, an eighth wide on top
        }
        if (block == Blocks.ladder) {
            return false; // rule 33: an eighth of a block is not a floor
        }
        if (block == Blocks.water || block == Blocks.flowing_water) {
            return canWalkOn(w, p.down()); // rule 2: water floors delegate down
        }
        double height = shapeTop(w, p, st);
        return height >= WALK_ON_MIN_HEIGHT && height <= WALK_ON_MAX_HEIGHT && shapeArea >= FLOOR_MIN_AREA;
    }

    /** Rules 2+3: can the player's feet BE at p (floor below, room above)? */
    public static boolean canStand(World w, BlockPos p) {
        return canStand(w, p, false);
    }

    /**
     * Rule 36: a jump rises 1.25. From feet at {@code from} on a floor under
     * three quarters high (a slab) it cannot get on top of {@code onto}, a
     * floor a block up that is higher than that: from a slab onto a full block
     * or a stair is a block and a half.
     */
    public static boolean tooHigh(World w, BlockPos from, BlockPos onto) {
        if (isLadder(w, from) || isWater(w, from) || isWater(w, from.down()) || isWater(w, onto)
                || !canWalkOn(w, from.down()) || !canWalkOn(w, onto)) {
            return false;
        }
        return floorHeight(w, from.down()) < LOW_FLOOR && floorHeight(w, onto) >= LOW_FLOOR;
    }

    private static double floorHeight(World w, BlockPos p) {
        return Math.max(0.0, shapeTop(w, p, w.getBlockState(p)));
    }

    public static boolean canStand(World w, BlockPos p, boolean allowMining) {
        if (isLadder(w, p)) {
            return passable(w, p.up(), allowMining); // rule 3
        }
        return passable(w, p, allowMining)
                && passable(w, p.up(), allowMining)
                && canWalkOn(w, p.down());
    }

    static final int WALL = Integer.MIN_VALUE;
    static final int HOLE = Integer.MIN_VALUE + 1;

    /**
     * The feet level a walker at level {@code from} would have after stepping
     * into this column: the same, one down, or one up. WALL when the column is
     * blocked, HOLE when the ground there is two or more down, which is a drop
     * no jump gets back out of. A ladder with nothing under it is a hole too:
     * the shaft beside the mine is the deepest one there is.
     */
    static int footing(World w, int x, int z, int from) {
        BlockPos at = new BlockPos(x, from, z);
        if (stands(w, at)) {
            return from;
        }
        if (passable(w, at) && passable(w, at.up())) {
            return stands(w, at.down()) ? from - 1 : HOLE;
        }
        return stands(w, at.up()) ? from + 1 : WALL;
    }

    private static boolean stands(World w, BlockPos at) {
        return canStand(w, at) && !hanging(w, at);
    }

    /**
     * Rule 35: about to go over an edge? Looks where the player will be in a
     * few ticks at this speed, and says yes when nothing within a step down
     * would be under any part of them there. For the short walks in the mine:
     * the line to the next block is checked before it is walked, but a shove
     * from another player, or the last of a run, goes where it likes.
     */
    public static boolean overEdge(World w, double px, double py, double pz, double mx, double mz) {
        double x = px + mx * EDGE_TICKS, z = pz + mz * EDGE_TICKS;
        int level = (int) Math.floor(py + 0.01);
        for (int cx = (int) Math.floor(x - 0.3); cx <= (int) Math.floor(x + 0.3); cx++) {
            for (int cz = (int) Math.floor(z - 0.3); cz <= (int) Math.floor(z + 0.3); cz++) {
                if (footing(w, cx, cz, level) != HOLE) {
                    return false;
                }
            }
        }
        return true;
    }

    /** On a ladder with nothing under the feet but more of it, or air (rule 31). */
    public static boolean hanging(World w, BlockPos p) {
        return isLadder(w, p) && !canWalkOn(w, p.down());
    }

    /** Rule 31: does this route leave the player hanging? */
    public static boolean endsHanging(World w, List<BlockPos> path) {
        return path != null && !path.isEmpty() && hanging(w, path.get(path.size() - 1));
    }

    public static boolean isLadder(World w, BlockPos p) {
        net.minecraft.block.Block block = w.getBlockState(p).getBlock();
        return block == Blocks.ladder || block == Blocks.vine;
    }

    /** Rule 6: survivable drop height for this player, from current health. */
    public static int safeFall(EntityPlayer p) {
        int maxFall = (int) Math.floor(p.getHealth()) - SAFE_FALL_HEART_BUFFER;
        if (maxFall < SAFE_FALL_MIN) {
            maxFall = SAFE_FALL_MIN;
        }
        if (maxFall > SAFE_FALL_MAX) {
            maxFall = SAFE_FALL_MAX;
        }
        return maxFall;
    }

    // ---- the search ---------------------------------------------------------

    /** A route from start to a standable spot within {@code reach} of goal, or null. */
    public static List<BlockPos> findPath(World w, BlockPos start, BlockPos goal, double reach) {
        return findPath(w, start, goal, reach, DEFAULT_MAX_NODES, DEFAULT_MAX_FALL, false);
    }

    public static List<BlockPos> findPath(World w, BlockPos start, BlockPos goal, double reach, int maxNodes) {
        return findPath(w, start, goal, reach, maxNodes, DEFAULT_MAX_FALL, false);
    }

    public static List<BlockPos> findPath(World w, BlockPos start, BlockPos goal, double reach, int maxNodes, int maxFall) {
        return findPath(w, start, goal, reach, maxNodes, maxFall, false);
    }

    public static List<BlockPos> findPath(World w, BlockPos start, BlockPos goal, double reach,
                                          int maxNodes, int maxFall, boolean allowMining) {
        Grid grid = new Grid(w, allowMining);
        int gx = goal.getX(), gy = goal.getY(), gz = goal.getZ();
        int sx = start.getX(), sy = start.getY(), sz = start.getZ();

        PriorityQueue<Node> open = new PriorityQueue<Node>();
        Scores scores = new Scores();
        open.add(new Node(sx, sy, sz, null, 0.0, estimate(sx, sy, sz, gx, gy, gz)));
        scores.improve(key(sx, sy, sz), 0.0);

        int expanded = 0;
        double startD = dist(sx, sy, sz, gx, gy, gz);
        Node closest = null; // rule 7: closest node reached, for partial paths
        double closestD = startD;
        boolean goalLoaded = grid.loaded(gx >> 4, gz >> 4);
        Node rung = null; // rule 31: within reach, but hanging on a ladder
        int rungAt = 0;
        boolean wantsRung = grid.ladder(gx, gy, gz);
        Node frontier = null; // rule 18: best node on the edge of the loaded world
        int fall = Math.max(1, maxFall);
        Moves moves = new Moves();
        List<Node> firstNodes = new ArrayList<Node>(); // for the failure log only

        while (!open.isEmpty() && expanded < maxNodes && (rung == null || expanded - rungAt < HANG_LOOK)) {
            Node cur = open.poll();
            if (!scores.close(key(cur.x, cur.y, cur.z), cur.g)) {
                continue; // a cheaper way here was found after this entry was queued
            }
            expanded++;
            if (firstNodes.size() < 200) {
                firstNodes.add(cur);
            }

            double d = dist(cur.x, cur.y, cur.z, gx, gy, gz);
            if (d <= reach) {
                if (wantsRung || !grid.hanging(cur.x, cur.y, cur.z)) {
                    lastExpanded = expanded;
                    return reconstruct(cur); // arrived
                }
                if (rung == null) {
                    rung = cur;
                    rungAt = expanded;
                }
            }
            if (d < closestD) {
                closestD = d;
                closest = cur;
            }

            moves.n = 0;
            boolean edge = neighbors(grid, cur.x, cur.y, cur.z, fall, moves);
            if (edge && !goalLoaded) {
                // Rule 18: nodes come off the queue cheapest total first, so this is
                // the best way out of the loaded world. The goal is beyond it, so
                // nothing found by searching on could beat walking there first.
                frontier = cur;
                break;
            }
            boolean avoiding = !STUCK.isEmpty();
            for (int i = 0; i < moves.n; i++) {
                int nx = moves.x[i], ny = moves.y[i], nz = moves.z[i];
                double g = cur.g + moves.cost[i];
                if (avoiding) {
                    g += stuckCost(key(cur.x, cur.y, cur.z), key(nx, ny, nz)); // rule 42
                }
                if (scores.improve(key(nx, ny, nz), g)) {
                    open.add(new Node(nx, ny, nz, cur, g, estimate(nx, ny, nz, gx, gy, gz)));
                }
            }
        }
        lastExpanded = expanded;
        if (rung != null) {
            return reconstruct(rung);
        }

        if (frontier != null) {
            // Already standing at the edge: nothing to walk, wait for the chunks.
            return dist(frontier.x, frontier.y, frontier.z, sx, sy, sz) >= FRONTIER_MIN_DIST
                    ? reconstruct(frontier) : null;
        }
        // Rule 7: no full route - take real partial progress, else fail loudly.
        if (closest != null && closestD < startD - PARTIAL_MIN_PROGRESS) {
            return reconstruct(closest);
        }
        log("[Pathfinder-Debug] failed. start=" + start + " goal=" + goal
                + " expanded=" + expanded + " maxNodes=" + maxNodes
                + " bestH=" + closestD + " startH=" + startD + " allowMining=" + allowMining);
        if (expanded < 200) {
            StringBuilder sb = new StringBuilder("[Pathfinder-Debug] closed nodes: [");
            for (int i = 0; i < firstNodes.size(); i++) {
                Node n = firstNodes.get(i);
                sb.append(i == 0 ? "" : ", ").append(new BlockPos(n.x, n.y, n.z));
            }
            log(sb.append("]").toString());
        }
        return null;
    }

    /** Nodes the last search expanded. Read by the harness to keep the budget honest. */
    static int lastExpanded;

    // ---- rule 42: moves a bot got stuck on --------------------------------------

    private static final long STUCK_FORGET = 120000L;  // ms a stuck move is remembered
    private static final double COST_STUCK = 30.0;      // per time stuck on it: about thirty blocks of detour
    private static final java.util.HashMap<Long, long[]> STUCK = new java.util.HashMap<Long, long[]>();

    /**
     * Rule 42: the walker stood three seconds on the move from {@code from} to
     * {@code to} without getting anywhere. Whatever the reason (a block the
     * rules read wrong, a player in the way, the server pushing back), the next
     * searches price that move as thirty blocks of walking, more each time, so
     * a way round is taken if there is one. Forgotten after two minutes.
     */
    public static void stuckOn(BlockPos from, BlockPos to) {
        if (from == null || to == null || from.equals(to)) {
            return;
        }
        long k = edge(key(from.getX(), from.getY(), from.getZ()), key(to.getX(), to.getY(), to.getZ()));
        long[] e = STUCK.get(k);
        long now = System.currentTimeMillis();
        if (e == null || now > e[1]) {
            STUCK.put(k, new long[] {1, now + STUCK_FORGET});
        } else {
            e[0] = Math.min(e[0] + 1, 5);
            e[1] = now + STUCK_FORGET;
        }
        log("[Pathfinder-Stuck] " + from + " -> " + to + " x" + STUCK.get(k)[0]);
    }

    /** Rule 42: forget every stuck move (a new world, or a test starting over). */
    public static void forgetStuck() {
        STUCK.clear();
    }

    private static long edge(long a, long b) {
        return a * 0x9E3779B97F4A7C15L ^ b;
    }

    private static double stuckCost(long from, long to) {
        long[] e = STUCK.get(edge(from, to));
        if (e == null) {
            return 0.0;
        }
        if (System.currentTimeMillis() > e[1]) {
            STUCK.remove(edge(from, to));
            return 0.0;
        }
        return e[0] * COST_STUCK;
    }

    /** Rule 42: the move a walker at waypoint {@code index} of {@code path} is trying to make. */
    public static void stuckOn(List<BlockPos> path, int index) {
        if (path == null || path.size() < 2) {
            return;
        }
        int i = Math.max(1, Math.min(index, path.size() - 1));
        stuckOn(path.get(i - 1), path.get(i));
    }

    /**
     * Rule 4: every position reachable in one move from (x,y,z), with its cost
     * (rules 5, 14, 19). Returns true when the node touches a chunk that is not
     * loaded, which makes it a frontier node (rule 18).
     */
    private static boolean neighbors(Grid g, int x, int y, int z, int fall, Moves out) {
        boolean edge = false;

        // Ladder verticals.
        if (g.ladder(x, y, z)) {
            if (g.pass(x, y + 1, z)) {
                out.add(x, y + 1, z, vertical(g, x, y + 1, z, 1)); // climb up
            }
            if (g.stand(x, y - 1, z)) {
                out.add(x, y - 1, z, vertical(g, x, y - 1, z, -1)); // climb/slide down
            }
        } else {
            boolean up = false, down = false;
            // Rule 13: a water column is a vertical corridor too - swim up
            // (execution holds space, shouldSwimUp) or sink down one.
            if (g.water(x, y, z)) {
                up = g.pass(x, y + 1, z);
                down = g.stand(x, y - 1, z);
            }
            up = up || g.ladder(x, y + 1, z);     // step up into a ladder directly above
            down = down || g.ladder(x, y - 1, z); // step down onto a ladder directly below
            if (up) {
                out.add(x, y + 1, z, vertical(g, x, y + 1, z, 1));
            }
            if (down) {
                out.add(x, y - 1, z, vertical(g, x, y - 1, z, -1));
            }
        }

        boolean hangs = g.hanging(x, y, z);
        boolean onFoot = !g.ladder(x, y, z) && !g.water(x, y, z) && g.walkOn(x, y - 1, z);

        // Level walks, jump-ups, drops.
        // Room to hop from here, and something to hop off (rule 40): ground, a
        // ladder, water. Not the air over the top of a ladder, reached by climbing.
        boolean srcHeadClear = g.pass(x, y + 1, z) && g.pass(x, y + 2, z)
                && (g.walkOn(x, y - 1, z) || g.ladder(x, y, z) || g.water(x, y, z));
        for (int i = 0; i < 4; i++) {
            int fx = x + DIR_X[i], fz = z + DIR_Z[i];
            if (g.unloaded(fx, y, fz)) {
                edge = true; // rule 18: the world ends here for now
                continue;
            }
            boolean level = g.stand(fx, y, fz);
            if (level) {
                int digs = g.dig(fx, y, fz) + g.dig(fx, y + 1, fz);
                out.add(fx, y, fz, 1.0 + g.terrain(fx, y, fz) + digs * COST_MINE_PER_BLOCK
                        + (hangs && g.hanging(fx, y, fz) ? COST_SHUFFLE : 0.0)); // walk level (or onto a ladder)
                if (digs == 0) {
                    continue; // open ground ahead: nothing to hop onto or drop into
                }
                // Rule 19: the level step exists only because we can dig it, so
                // stepping up onto the block or digging down past it are also on offer.
            }
            boolean hop = srcHeadClear && ascend(g, fx, y, fz) && !g.tooHigh(x, y, z, fx, fz); // rule 36
            if (hop) {
                int digs = g.dig(fx, y + 1, fz) + g.dig(fx, y + 2, fz) + g.dig(x, y + 2, z);
                out.add(fx, y + 1, fz, 1.0 + COST_UP_PER_BLOCK + g.terrain(fx, y + 1, fz)
                        + digs * COST_MINE_PER_BLOCK); // jump up 1
                if (!level) {
                    continue;
                }
            }
            if (onFoot && g.leap(x, y, z, DIR_X[i], DIR_Z[i])) {
                out.add(x + 2 * DIR_X[i], y, z + 2 * DIR_Z[i],
                        2.0 + COST_LEAP + g.terrain(x + 2 * DIR_X[i], y, z + 2 * DIR_Z[i])); // rule 34
            } else if (onFoot && g.leap(x, y, z, DIR_X[i], DIR_Z[i], 2)) {
                out.add(x + 3 * DIR_X[i], y, z + 3 * DIR_Z[i],
                        3.0 + COST_LEAP2 + g.terrain(x + 3 * DIR_X[i], y, z + 3 * DIR_Z[i])); // rule 44
            }
            if (g.pass(fx, y, fz) && g.pass(fx, y + 1, fz)) {
                int digs = g.dig(fx, y, fz) + g.dig(fx, y + 1, fz);
                for (int k = 1; k <= fall; k++) { // drop, if survivable (rule 6)
                    int dy = y - k;
                    boolean land = g.stand(fx, dy, fz);
                    digs += g.dig(fx, dy, fz);
                    if (digs > 0 && k > MINE_DROP_MAX) {
                        break; // rule 19: never dig a shaft, only a step down
                    }
                    if (land) {
                        // Rule 26: a drop of more than three hurts, a point for every
                        // block over, unless it ends in water or on a ladder.
                        double hurt = k > SAFE_FALL_MIN && !g.water(fx, dy, fz) && !g.ladder(fx, dy, fz)
                                ? (k - SAFE_FALL_MIN) * COST_FALL_DAMAGE : 0.0;
                        out.add(fx, dy, fz, 1.0 + k * COST_DOWN_PER_BLOCK + hurt + g.terrain(fx, dy, fz)
                                + digs * COST_MINE_PER_BLOCK);
                        break;
                    }
                    if (!g.pass(fx, dy, fz)) {
                        break; // hit a floor we can't stand on
                    }
                }
            }
        }

        // Diagonals, level only, both orthogonals clear (no corner clipping).
        // Rule 19: never through anything that would have to be dug.
        boolean onLadder = g.ladder(x, y, z);
        boolean hopFree = g.free(x, y + 2, z) && g.walkOn(x, y - 1, z); // rule 28: room to hop without digging; rule 40
        for (int a = -1; a <= 1; a += 2) {
            for (int b = -1; b <= 1; b += 2) {
                int dx = x + b, dz = z + a;
                if (!hangs && !g.hanging(dx, y, dz) && g.standFree(dx, y, dz)
                        && g.free(x, y, dz) && g.free(x, y + 1, dz)
                        && g.free(dx, y, z) && g.free(dx, y + 1, z)) {
                    out.add(dx, y, dz, COST_DIAGONAL + g.terrain(dx, y, dz) + g.ledge(x, y, z, dx, dz));
                }
                // Rule 28: the same, up or down one, where the ground is uneven.
                if (onLadder || !g.sides(x, y, z, dx, dz)) {
                    continue;
                }
                if (hopFree && !g.ladder(dx, y + 1, dz) && g.standFree(dx, y + 1, dz) && !g.tooHigh(x, y, z, dx, dz)
                        && g.free(x, y + 2, dz) && g.free(dx, y + 2, z)
                        && g.level(x, y, dz) && g.level(dx, y, z)) {
                    out.add(dx, y + 1, dz, COST_DIAGONAL + COST_UP_PER_BLOCK + g.terrain(dx, y + 1, dz)
                            + g.ledge(x, y, z, dx, dz));
                } else if (!g.ladder(dx, y - 1, dz) && g.standFree(dx, y - 1, dz) && g.free(dx, y + 1, dz)
                        && g.free(x, y, dz) && g.free(dx, y, z)
                        && g.level(x, y - 1, dz) && g.level(dx, y - 1, z)) {
                    out.add(dx, y - 1, dz, COST_DIAGONAL + COST_DOWN_PER_BLOCK + g.terrain(dx, y - 1, dz)
                            + g.ledge(x, y, z, dx, dz));
                }
            }
        }
        return edge;
    }

    private static final int[] DIR_X = {0, 0, 1, -1}; // north, south, east, west
    private static final int[] DIR_Z = {-1, 1, 0, 0};

    /** Rule 4 (jump up 1): landing spot valid? Hanging ladders skip the floor check. */
    private static boolean ascend(Grid g, int fx, int y, int fz) {
        if (g.ladder(fx, y + 1, fz)) {
            // A ladder column whose lowest rung hangs above the floor - the hop
            // into it doesn't need a solid landing block.
            return g.pass(fx, y, fz) && g.pass(fx, y + 1, fz) && g.pass(fx, y + 2, fz);
        }
        return g.walkOn(fx, y, fz)
                && g.pass(fx, y + 1, fz)   // destination feet
                && g.pass(fx, y + 2, fz);  // destination head
    }

    /** Rule 5: cost of a straight up or down move into (x,y,z), a ladder rung or a stroke of swimming. */
    private static double vertical(Grid g, int x, int y, int z, int dy) {
        return 1.0 + (dy > 0 ? COST_UP_PER_BLOCK : COST_DOWN_PER_BLOCK) + g.terrain(x, y, z)
                + (g.dig(x, y, z) + g.dig(x, y + 1, z)) * COST_MINE_PER_BLOCK;
    }

    /**
     * What is left to the goal at best: the level distance with diagonals, plus
     * the climb or the drop at what those cost (rule 5). Never more than the
     * real cost, so the first route to arrive is still the cheapest; and closer
     * to it than plain distance was, so fewer nodes get looked at on the way.
     */
    private static double estimate(int x, int y, int z, int gx, int gy, int gz) {
        int dx = Math.abs(gx - x), dz = Math.abs(gz - z), dy = gy - y;
        double level = Math.max(dx, dz) + (COST_DIAGONAL - 1.0) * Math.min(dx, dz);
        return level + (dy > 0 ? dy * COST_UP_PER_BLOCK : -dy * COST_DOWN_PER_BLOCK);
    }

    private static double dist(int ax, int ay, int az, int bx, int by, int bz) {
        double dx = ax - bx, dy = ay - by, dz = az - bz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static List<BlockPos> reconstruct(Node end) {
        ArrayList<BlockPos> list = new ArrayList<BlockPos>();
        for (Node n = end; n != null; n = n.parent) {
            list.add(new BlockPos(n.x, n.y, n.z));
        }
        Collections.reverse(list);
        return list;
    }

    /** One cell as a number, so nothing has to be allocated to look it up. */
    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private static final class Node implements Comparable<Node> {
        final int x, y, z;
        final Node parent;
        final double g, h;

        Node(int x, int y, int z, Node parent, double g, double h) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.parent = parent;
            this.g = g;
            this.h = h;
        }

        public int compareTo(Node o) {
            int c = Double.compare(this.g + this.h, o.g + o.h);
            // Equal totals: take the one nearer the goal, which walks a straight
            // corridor in one go instead of fanning out across every tie.
            return c != 0 ? c : Double.compare(this.h, o.h);
        }
    }

    /** The moves out of one node. One buffer reused for the whole search. */
    private static final class Moves {
        // 2 vertical + 4 x (level, hop, drop, leap) + 4 x (diagonal, slanted diagonal)
        final int[] x = new int[26], y = new int[26], z = new int[26];
        final double[] cost = new double[26];
        int n;

        void add(int nx, int ny, int nz, double c) {
            x[n] = nx;
            y[n] = ny;
            z[n] = nz;
            cost[n] = c;
            n++;
        }
    }

    /** Best known cost per cell and whether the cell is settled. Open addressing, no boxing. */
    private static final class Scores {
        private static final byte EMPTY = 0, OPEN = 1, CLOSED = 2;
        private long[] keys = new long[1 << 12];
        private double[] cost = new double[1 << 12];
        private byte[] state = new byte[1 << 12];
        private int size;

        private int slot(long key) {
            int mask = keys.length - 1;
            int i = (int) ((key * 0x9E3779B97F4A7C15L) >>> 40) & mask;
            while (state[i] != EMPTY && keys[i] != key) {
                i = (i + 1) & mask;
            }
            return i;
        }

        /** Record g for this cell if it beats what is known. False for a settled cell. */
        boolean improve(long key, double g) {
            int i = slot(key);
            if (state[i] == EMPTY) {
                keys[i] = key;
                cost[i] = g;
                state[i] = OPEN;
                if (++size * 2 > keys.length) {
                    grow();
                }
                return true;
            }
            if (state[i] == CLOSED || g >= cost[i]) {
                return false;
            }
            cost[i] = g;
            return true;
        }

        /** Settle the cell. False if it already is, or if g is a stale, dearer entry. */
        boolean close(long key, double g) {
            int i = slot(key);
            if (state[i] != OPEN || g > cost[i]) {
                return false;
            }
            state[i] = CLOSED;
            return true;
        }

        private void grow() {
            long[] ok = keys;
            double[] oc = cost;
            byte[] os = state;
            keys = new long[ok.length * 2];
            cost = new double[ok.length * 2];
            state = new byte[ok.length * 2];
            for (int j = 0; j < ok.length; j++) {
                if (os[j] != EMPTY) {
                    int i = slot(ok[j]);
                    keys[i] = ok[j];
                    cost[i] = oc[j];
                    state[i] = os[j];
                }
            }
        }
    }

    /**
     * Rule 16: the block rules, remembered per cell for one search. Cells are
     * kept in 16x16x16 slabs so a lookup is an array read once the slab is at
     * hand. Each answer here must match the public rule of the same name above.
     */
    private static final class Grid {
        private static final int KNOWN = 1, FREE = 2, MINE = 4, FLOOR = 8,
                LADDER = 16, WATER = 32, SOUL = 64, UNLOADED = 128, LOW = 256;
        private static final char[] NOT_LOADED = new char[4096];

        static {
            java.util.Arrays.fill(NOT_LOADED, (char) (KNOWN | FREE | UNLOADED));
        }

        private final World w;
        private final boolean mining;
        // Every slab touched, by slab position. Open addressing, no boxing.
        private long[] slabKeys = new long[256];
        private char[][] slabs = new char[256][];
        private int slabCount;
        // The eight slabs last used, one per corner of a 2x2x2 block of slabs, so
        // a node on a slab boundary (the floor at y=63, the feet at y=64) does not
        // go back to the table for every other question.
        private final long[] nearKey = new long[8];
        private final char[][] near = new char[8][];

        Grid(World w, boolean mining) {
            this.w = w;
            this.mining = mining;
        }

        private int flags(int x, int y, int z) {
            if (y < 0 || y > 255) {
                return KNOWN | FREE; // below the world or above it: nothing there
            }
            int cx = x >> 4, cz = z >> 4, cy = y >> 4;
            long k = ((long) cx << 36) ^ (((long) cz & 0xFFFFFFFFL) << 4) ^ cy;
            int n = (cx & 1) | ((cz & 1) << 1) | ((cy & 1) << 2);
            char[] slab = near[n];
            if (slab == null || nearKey[n] != k) {
                slab = slab(k, x, z);
                near[n] = slab;
                nearKey[n] = k;
            }
            int i = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15);
            int f = slab[i];
            if (f == 0) {
                f = classify(x, y, z);
                slab[i] = (char) f;
            }
            return f;
        }

        private char[] slab(long k, int x, int z) {
            int mask = slabKeys.length - 1;
            int i = (int) ((k * 0x9E3779B97F4A7C15L) >>> 40) & mask;
            while (slabs[i] != null) {
                if (slabKeys[i] == k) {
                    return slabs[i];
                }
                i = (i + 1) & mask;
            }
            char[] made = w.isBlockLoaded(new BlockPos(x, 0, z), false) ? new char[4096] : NOT_LOADED;
            slabKeys[i] = k;
            slabs[i] = made;
            if (++slabCount * 2 > slabKeys.length) {
                long[] oldKeys = slabKeys;
                char[][] oldSlabs = slabs;
                slabKeys = new long[oldKeys.length * 2];
                slabs = new char[oldKeys.length * 2][];
                int m = slabKeys.length - 1;
                for (int j = 0; j < oldKeys.length; j++) {
                    if (oldSlabs[j] != null) {
                        int t = (int) ((oldKeys[j] * 0x9E3779B97F4A7C15L) >>> 40) & m;
                        while (slabs[t] != null) {
                            t = (t + 1) & m;
                        }
                        slabKeys[t] = oldKeys[j];
                        slabs[t] = oldSlabs[j];
                    }
                }
            }
            return made;
        }

        /** One world lookup per cell: everything the rules ever ask about a block. */
        private int classify(int x, int y, int z) {
            BlockPos p = new BlockPos(x, y, z);
            IBlockState st = w.getBlockState(p);
            net.minecraft.block.Block block = st.getBlock();
            if (block == Blocks.air) {
                return KNOWN | FREE;
            }
            int f = KNOWN;
            if (block == Blocks.soul_sand) {
                f |= SOUL;
            }
            boolean water = block == Blocks.water || block == Blocks.flowing_water;
            if (water) {
                f |= WATER;
            }
            boolean ladder = block == Blocks.ladder || block == Blocks.vine;
            if (ladder) {
                f |= LADDER;
            }
            boolean hazard = block == Blocks.lava || block == Blocks.flowing_lava
                    || block == Blocks.fire || block == Blocks.web;
            double height = shapeTop(w, p, st); // rule 41
            boolean box = height >= 0.0, wide = shapeArea >= FLOOR_MIN_AREA;
            if (!hazard) { // rule 12: hazards are never free and never dug
                if (ladder || height <= PASSABLE_MAX_HEIGHT
                        || block instanceof net.minecraft.block.BlockDoor && doorway(w, p)) { // rule 48: asked last, it measures again
                    f |= FREE;
                }
                if (mining && AutoMine.mayDig(p) && block != Blocks.barrier && block != Blocks.bedrock) {
                    f |= MINE;
                }
            }
            if (box && wide && !water && block != Blocks.cactus && !ladder && !(block instanceof BlockFence)
                    && !(block instanceof net.minecraft.block.BlockPane)
                    && height >= WALK_ON_MIN_HEIGHT && height <= WALK_ON_MAX_HEIGHT) {
                f |= FLOOR;
                if (height < LOW_FLOOR) {
                    f |= LOW;
                }
            }
            return f;
        }

        boolean loaded(int cx, int cz) {
            return w.isBlockLoaded(new BlockPos(cx << 4, 0, cz << 4), false);
        }

        boolean unloaded(int x, int y, int z) {
            return (flags(x, y, z) & UNLOADED) != 0;
        }

        /** passable() without digging. */
        boolean free(int x, int y, int z) {
            return (flags(x, y, z) & FREE) != 0;
        }

        /** passable(), digging included when the search allows it. */
        boolean pass(int x, int y, int z) {
            return (flags(x, y, z) & (FREE | MINE)) != 0;
        }

        /** 1 if entering this cell means breaking the block in it, else 0. */
        int dig(int x, int y, int z) {
            return (flags(x, y, z) & (FREE | MINE)) == MINE ? 1 : 0;
        }

        boolean ladder(int x, int y, int z) {
            return (flags(x, y, z) & LADDER) != 0;
        }

        boolean water(int x, int y, int z) {
            return (flags(x, y, z) & WATER) != 0;
        }

        /** canWalkOn(): water hands the question to the block under it. */
        boolean walkOn(int x, int y, int z) {
            int f = flags(x, y, z);
            while ((f & WATER) != 0 && y > 0) {
                f = flags(x, --y, z);
            }
            return (f & (FLOOR | WATER)) == FLOOR;
        }

        /** canStand(). */
        boolean stand(int x, int y, int z) {
            if (ladder(x, y, z)) {
                return pass(x, y + 1, z);
            }
            return pass(x, y, z) && pass(x, y + 1, z) && walkOn(x, y - 1, z);
        }

        /** hanging(). */
        boolean hanging(int x, int y, int z) {
            return ladder(x, y, z) && !walkOn(x, y - 1, z);
        }

        /** Rule 34: a gap one wide ahead, with ground at the same level behind it and nothing deadly in it. */
        boolean leap(int x, int y, int z, int ox, int oz) {
            return leap(x, y, z, ox, oz, 1);
        }

        /**
         * Rule 34 and 44: a gap {@code wide} blocks wide ahead (one or two), with
         * ground at the same level behind it and nothing deadly in it. Two wide is
         * taken at a sprint: a sprint-jump carries about 4.2 blocks, so it lands
         * with room to spare.
         */
        boolean leap(int x, int y, int z, int ox, int oz, int wide) {
            int lx = x + (wide + 1) * ox, lz = z + (wide + 1) * oz;
            if (!free(x, y + 2, z) || unloaded(lx, y, lz) || ladder(lx, y, lz) || water(lx, y, lz)
                    || !standFree(lx, y, lz) || !free(lx, y + 2, lz)) {
                return false;
            }
            for (int k = 1; k <= wide; k++) {
                int fx = x + k * ox, fz = z + k * oz;
                if (!free(fx, y, fz) || !free(fx, y + 1, fz) || !free(fx, y + 2, fz)
                        || ladder(fx, y, fz) || water(fx, y, fz) || unloaded(fx, y, fz)) {
                    return false;
                }
                if (free(fx, y - 1, fz) && !ladder(fx, y - 1, fz) && walkOn(fx, y - 2, fz)) {
                    return false; // one down: step through it
                }
                if (!safeBelow(fx, y, fz)) {
                    return false;
                }
            }
            return true;
        }

        /** Nothing deadly down a gap column: the first solid thing under it is a floor, or there is none. */
        private boolean safeBelow(int fx, int y, int fz) {
            for (int dy = y - 1; dy >= y - LEAP_LOOK; dy--) {
                if (!free(fx, dy, fz)) {
                    return (flags(fx, dy, fz) & FLOOR) != 0;
                }
            }
            return true;
        }

        /** Rule 28: head room over both cells a diagonal brushes past. */
        boolean sides(int x, int y, int z, int dx, int dz) {
            return free(x, y + 1, dz) && free(dx, y + 1, z);
        }

        /** Rule 29: what it costs to cut a corner that has nothing under it. */
        double ledge(int x, int y, int z, int dx, int dz) {
            return footing(x, y, dz) && footing(dx, y, z) ? 0.0 : COST_LEDGE;
        }

        private boolean footing(int x, int y, int z) {
            return !free(x, y, z) || walkOn(x, y - 1, z);
        }

        /** Rule 28: open, or a block that holds a player up. Not lava, a web, a cactus or a fence. */
        boolean level(int x, int y, int z) {
            return free(x, y, z) || (flags(x, y, z) & FLOOR) != 0;
        }

        /** tooHigh(): a jump from a low floor up onto a high one. */
        boolean tooHigh(int x, int y, int z, int fx, int fz) {
            int from = flags(x, y - 1, z), onto = flags(fx, y, fz);
            return (from & (FLOOR | LOW)) == (FLOOR | LOW) && !ladder(x, y, z) && !water(x, y, z)
                    && (onto & (FLOOR | LOW)) == FLOOR;
        }

        /** canStand() without digging. */
        boolean standFree(int x, int y, int z) {
            if (ladder(x, y, z)) {
                return free(x, y + 1, z);
            }
            return free(x, y, z) && free(x, y + 1, z) && walkOn(x, y - 1, z);
        }

        /** Rule 14: drag surcharge - prefer dry, firm routes when they exist. */
        double terrain(int x, int y, int z) {
            double cost = 0.0;
            if (water(x, y, z)) {
                cost += COST_WATER;
            }
            if ((flags(x, y - 1, z) & SOUL) != 0) {
                cost += COST_SOUL_SAND;
            }
            return cost;
        }
    }

    // ---- following the path -------------------------------------------------

    /**
     * Advance the waypoint index past everything already reached, scanning up to
     * WAYPOINT_LOOKAHEAD ahead (backward from the furthest, so shortcuts
     * fast-forward). Tolerances per rule 8; skipping gated by rule 9.
     */
    public static int consumeWaypoints(World w, List<BlockPos> path, int index, double px, double py, double pz) {
        if (path == null || path.isEmpty() || index >= path.size()) {
            return index;
        }
        int limit = Math.min(path.size(), index + WAYPOINT_LOOKAHEAD);
        BlockPos at = new BlockPos(Math.floor(px), Math.floor(py), Math.floor(pz));
        boolean climbing = isLadder(w, at);
        for (int j = limit - 1; j >= index; j--) {
            BlockPos wp = path.get(j);
            if (climbing && wp.getY() > py && (wp.getX() != at.getX() || wp.getZ() != at.getZ()) && !isLadder(w, wp)) {
                continue; // rule 32: beside the ground it is getting off onto is not on it
            }
            if (!climbing && wp.getY() < py - 0.5 && isLadder(w, wp) && (wp.getX() != at.getX() || wp.getZ() != at.getZ())) {
                continue; // rule 47: on the edge above a ladder is not on the ladder
            }
            double dx = (wp.getX() + 0.5) - px;
            double dz = (wp.getZ() + 0.5) - pz;
            double dy = wp.getY() - py;

            boolean isL = isLadder(w, wp);
            double radiusSq = isL ? WP_LADDER_RADIUS_SQ : WP_RADIUS_SQ; // rule 8 (squared!)
            double vertDown = isL ? WP_LADDER_VERT_DOWN : WP_VERT_DOWN;

            if (dx * dx + dz * dz < radiusSq && dy >= vertDown && dy <= WP_VERT_UP) {
                if (!isL && wp.getY() > Math.floor(py + 1e-3) && belowFloorOf(w, wp, py)) {
                    continue; // rule 39: mid-jump beside a step up is not on it
                }
                if (flatSkippable(w, path, index, j)) {
                    return j + 1;
                }
            }
        }

        // Rule 15: overshoot recovery - checkpoints may be SKIPPED, never walked
        // back to. If the player ended up clearly closer to a LATER waypoint than
        // the current one (fell past ladder rungs, got bumped, took a shortcut
        // the flat-skip gate refused), fast-forward the index to that waypoint
        // instead of steering backward to checkpoints that no longer matter.
        BlockPos curWp = path.get(index);
        double curD = dist3(curWp, px, py, pz);
        int bestJ = -1;
        double bestD = curD - 1.0; // must be a full block closer - no jitter skips
        for (int j = index + 1; j < limit; j++) {
            double d = dist3(path.get(j), px, py, pz);
            if (d < bestD && d <= 3.0) { // and genuinely nearby
                bestD = d;
                bestJ = j;
            }
        }
        if (bestJ > index) {
            log("[Pathfinder-Skip] overshoot recovery: index " + index + " -> " + bestJ
                    + " (curD=" + String.format("%.2f", curD) + " newD=" + String.format("%.2f", bestD) + ")");
            return bestJ;
        }
        return index;
    }

    /**
     * Rule 39: are the feet still clearly under the floor of {@code wp}, a cell
     * higher than they are? A jump at a step peaks a quarter over it, and from
     * the side of a stair's tall half not even that: ticked off there, the
     * route was walked on from below the step, at its face, for good.
     */
    private static boolean belowFloorOf(World w, BlockPos wp, double py) {
        BlockPos under = wp.down();
        if (isWater(w, wp) || !canWalkOn(w, under)) {
            return false;
        }
        return py < under.getY() + floorHeight(w, under) - 0.2;
    }

    private static double dist3(BlockPos wp, double px, double py, double pz) {
        double dx = (wp.getX() + 0.5) - px;
        double dy = wp.getY() - py;
        double dz = (wp.getZ() + 0.5) - pz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Rule 9: may every waypoint in [index, j) be skipped over? Flat, no ladders. */
    private static boolean flatSkippable(World w, List<BlockPos> path, int index, int j) {
        for (int k = index; k < j; k++) {
            BlockPos stepK = path.get(k);
            BlockPos nextK = path.get(k + 1);
            if (stepK.getY() != nextK.getY() || isLadder(w, stepK)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Rule 17: can the player WALK the straight line from (x0,z0) to (x1,z1) at
     * feet level y? The line itself needs footing all the way, and the player's
     * box must stay in open cells, so the walk neither crosses a hole nor clips
     * a corner. The box does not turn with the player, so across the line its
     * widest points are two opposite corners. A third point runs ahead of the
     * corner that leads in x: the game moves a player along x and then along z
     * within a tick, so that corner gets a tick's worth of x before z catches up,
     * and that is the one that catches on a block the diagonal itself would miss.
     */
    public static boolean clearWalk(World w, double x0, double z0, int y, double x1, double z1) {
        // Already against a wall? Then the margin over the player's real width is
        // what puts the first sample inside it. Measure with a hair under the real
        // width instead, or a player sliding along a wall could shortcut nowhere.
        double half = BODY_HALF;
        if (!open(w, x0 - half, y, z0 - half, 2) || !open(w, x0 - half, y, z0 + half, 2)
                || !open(w, x0 + half, y, z0 - half, 2) || !open(w, x0 + half, y, z0 + half, 2)) {
            half = BODY_FLUSH;
        }
        return clearWalk(w, x0, z0, y, x1, z1, 2, half);
    }

    /** As above for a box {@code half} wide each side, with {@code height} cells of room: 2 to walk, 3 to jump. */
    private static boolean clearWalk(World w, double x0, double z0, int y, double x1, double z1,
                                     int height, double half) {
        double dx = x1 - x0, dz = z1 - z0;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.1) {
            return true;
        }
        double sgx = Math.signum(dx), sgz = Math.signum(dz);
        double lead = TICK_TRAVEL / len; // one tick further along the line
        int steps = (int) Math.ceil(len / LOS_STEP);
        long seenMid = Long.MIN_VALUE, seenA = Long.MIN_VALUE, seenB = Long.MIN_VALUE, seenL = Long.MIN_VALUE;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double cx = x0 + dx * t, cz = z0 + dz * t;

            long mid = key((int) Math.floor(cx), y, (int) Math.floor(cz));
            if (i > 0 && mid != seenMid) { // most samples land in the cell the last one did
                seenMid = mid;
                BlockPos c = new BlockPos(Math.floor(cx), y, Math.floor(cz));
                if (!open(w, c, height) || (!isLadder(w, c) && !canWalkOn(w, c.down()))) {
                    return false; // blocked, or nothing to walk on under the line
                }
            }
            double ax = cx - sgz * half, az = cz + sgx * half;
            long a = key((int) Math.floor(ax), y, (int) Math.floor(az));
            if (a != seenA) {
                seenA = a;
                if (!open(w, ax, y, az, height)) {
                    return false;
                }
            }
            double bx = cx + sgz * half, bz = cz - sgx * half;
            long b = key((int) Math.floor(bx), y, (int) Math.floor(bz));
            if (b != seenB) {
                seenB = b;
                if (!open(w, bx, y, bz, height)) {
                    return false;
                }
            }
            double lx = x0 + dx * Math.min(1.0, t + lead) + sgx * half, lz = cz - sgz * half;
            long l = key((int) Math.floor(lx), y, (int) Math.floor(lz));
            if (l != seenL) {
                seenL = l;
                if (!open(w, lx, y, lz, height)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean open(World w, double x, int y, double z, int height) {
        return open(w, new BlockPos(Math.floor(x), y, Math.floor(z)), height);
    }

    /** Room for a player in this cell: feet and head, and the cell over the head for a jump. */
    private static boolean open(World w, BlockPos c, int height) {
        return passable(w, c) && passable(w, c.up()) && (height < 3 || passable(w, c.up(2)));
    }

    /**
     * Rule 22: the level the player is moving along. Standing, that is the feet
     * cell; a block up in the air over a floor (a hop, the last of a step down)
     * it is the cell below.
     */
    /**
     * Rule 38: the cell to plan from. Mid-hop, the ground under the jump
     * (groundLevel). On a slab, a stair or soul sand the middle of the feet is
     * inside the block stood on: the cell above it. And beside a fence post or
     * a pane the middle of the player can be over a cell nobody can stand in,
     * while the rest of it stands in the next: that one. A search from the
     * fence's own cell walked straight back into the fence, for good.
     */
    public static BlockPos startCell(World w, double px, double py, double pz) {
        BlockPos feet = new BlockPos(MathHelper.floor_double(px), MathHelper.floor_double(py), MathHelper.floor_double(pz));
        if (!passable(w, feet) && canWalkOn(w, feet) && canStand(w, feet.up())) {
            return feet.up();
        }
        BlockPos at = new BlockPos(feet.getX(), groundLevel(w, feet), feet.getZ());
        if (canStand(w, at) || isLadder(w, at) || isWater(w, at)) {
            return at;
        }
        if (isLadder(w, at.down())) {
            return at.down(); // risen off the top of a ladder: it is where the player comes back to
        }
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = at.getX() + dx, cz = at.getZ() + dz;
                if (dx == 0 && dz == 0 || px + 0.3 <= cx || px - 0.3 >= cx + 1 || pz + 0.3 <= cz || pz - 0.3 >= cz + 1) {
                    continue; // the player is not in this one at all
                }
                BlockPos c = new BlockPos(cx, at.getY(), cz);
                double d = (cx + 0.5 - px) * (cx + 0.5 - px) + (cz + 0.5 - pz) * (cz + 0.5 - pz);
                if (canStand(w, c) && d < bestD) {
                    best = c;
                    bestD = d;
                }
            }
        }
        return best != null ? best : at;
    }

    public static int groundLevel(World w, BlockPos feet) {
        if (!canStand(w, feet) && !isLadder(w, feet.down()) && canStand(w, feet.down())) {
            return feet.getY() - 1;
        }
        return feet.getY();
    }

    /**
     * Rule 25: is the player, keys released to turn, still sliding the way it
     * faces? Then a tap of the back key stops it where it meant to stop.
     */
    public static boolean shouldBrake(EntityPlayer p) {
        if (!p.onGround) {
            return false;
        }
        double yaw = Math.toRadians(p.rotationYaw);
        double ahead = -Math.sin(yaw) * p.motionX + Math.cos(yaw) * p.motionZ;
        return ahead > BRAKE_SPEED;
    }

    /**
     * Rule 24: does the route go up from where the player is? Then walking into
     * the block ahead is the step the search planned, and worth a jump.
     */
    public static boolean routeClimbs(World w, BlockPos feet, BlockPos step) {
        return step != null && step.getY() > groundLevel(w, feet);
    }

    /**
     * Rules 24 and 30: is this the tick to jump for the step up ahead? On
     * touching it, as ever, or already on the way there.
     */
    public static boolean hopStep(World w, EntityPlayer p, BlockPos feet, BlockPos step) {
        return p.onGround && hopStep(w, feet, step, p.posX, p.posY, p.posZ, p.motionX, p.motionZ, p.isCollidedHorizontally);
    }

    static boolean hopStep(World w, BlockPos feet, BlockPos step, double px, double py, double pz,
                           double mx, double mz, boolean collided) {
        if (!routeClimbs(w, feet, step)) {
            return false;
        }
        // Rule 43: the player steps up 0.6 by walking. Onto a slab, a snow layer,
        // up a half step: hold W, as a player does. A jump there only bobs.
        double rise = floorTop(w, step) - py;
        if (rise <= STEP_UP) {
            return false;
        }
        double dx = step.getX() + 0.5 - px, dz = step.getZ() + 0.5 - pz;
        if (Math.abs(dx) < 0.5 && Math.abs(dz) < 0.5) {
            return true; // the step is overhead, out of a cauldron or a hole: up is the only way
        }
        if (collided) {
            return true;
        }
        if (w.getBlockState(step.down()).getBlock() instanceof net.minecraft.block.BlockStairs) {
            return false; // walked up from the low side; from any other side it is a bump, and that jumps above
        }
        double gap = Math.max(Math.abs(dx), Math.abs(dz)) - 0.8; // half the block and half the player
        double len = Math.sqrt(dx * dx + dz * dz);
        return gap < HOP_STEP_GAP && len > 0.1 && (mx * dx + mz * dz) / len > HOP_STEP_SPEED
                && Math.abs(step.getX() - feet.getX()) <= 1 && Math.abs(step.getZ() - feet.getZ()) <= 1
                && passable(w, feet.up(2));
    }

    /**
     * Rule 23: is there room to run at {@code step}, the steer target? That
     * target is the far end of a walk already checked clear (rule 17), so its
     * distance is the room there is. More is asked to start a sprint than to
     * keep one, so it does not flicker on and off.
     */
    public static boolean sprintRoom(BlockPos step, double px, double pz, boolean sprinting) {
        double dx = step.getX() + 0.5 - px, dz = step.getZ() + 0.5 - pz;
        double need = sprinting ? SPRINT_KEEP : SPRINT_START;
        return dx * dx + dz * dz >= need * need;
    }

    /**
     * Rule 23: is there room to sprint-JUMP at the steer target? A hop carries
     * about 4.2 blocks and cannot be steered or braked, so it needs that much
     * clear walk ahead and a little more to land in, with headroom all along.
     */
    public static boolean hopRoom(World w, BlockPos feet, BlockPos step, double px, double pz) {
        int y = groundLevel(w, feet);
        double dx = step.getX() + 0.5 - px, dz = step.getZ() + 0.5 - pz;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (step.getY() != y || len < HOP_MIN) {
            return false;
        }
        double far = (HOP_MIN + 0.5) / len; // the jump is over by then; a low beam further on is no concern
        far = far > 1.0 ? 1.0 : far;
        return clearWalk(w, px, pz, y, px + dx * far, pz + dz * far, 3, HOP_HALF);
    }

    /** As below, measured from the middle of the feet cell. */
    public static BlockPos getLineOfSightTarget(World w, BlockPos feet, List<BlockPos> path, int currentIndex) {
        return getLineOfSightTarget(w, feet, path, currentIndex, feet.getX() + 0.5, feet.getZ() + 0.5);
    }

    /**
     * Rule 10: the waypoint to steer at - the furthest same-level waypoint the
     * player can walk straight to from where it actually stands (rule 17), so
     * diagonal chains walk as one line, or the exact current waypoint while on a
     * ladder / when nothing is smoothable.
     */
    public static BlockPos getLineOfSightTarget(World w, BlockPos feet, List<BlockPos> path, int currentIndex,
                                                double px, double pz) {
        if (path == null || path.isEmpty() || currentIndex >= path.size()) {
            return null;
        }
        if (isLadder(w, feet)) {
            return path.get(currentIndex); // climbing needs exact targets
        }
        int y = groundLevel(w, feet); // rule 22: mid-hop, the ground under the jump
        int limit = Math.min(path.size(), currentIndex + LOS_LOOKAHEAD);
        for (int k = limit - 1; k > currentIndex; k--) {
            BlockPos target = path.get(k);
            if (target.getY() == y && clearWalk(w, px, pz, y, target.getX() + 0.5, target.getZ() + 0.5)) {
                return target;
            }
        }
        BlockPos next = path.get(currentIndex);
        if (currentIndex > 0 && finishTurnFirst(w, y, path, currentIndex, px, pz)) {
            return path.get(currentIndex - 1);
        }
        return next;
    }

    /**
     * Rule 17, at a turn. A waypoint is ticked off from up to 0.8 away (rule 8),
     * so the next one becomes the target while the player is still short of the
     * corner, and steering straight at it drags the player's box across the
     * block the route was turning around. So while the walk to the next waypoint
     * is not clear AND the player is still short of the corner, keep on to the
     * corner waypoint and turn there.
     *
     * "Short of the corner" is measured along the way in, and only that way:
     * a player who has run past the corner is never sent back to it (rule 15).
     * An earlier version asked only "how far off the planned line", could not
     * tell short from past, and stood at a corner turning from one to the
     * other. The same holds on a straight stretch walked from off to one side:
     * the waypoint ahead is the way back onto the line.
     */
    private static boolean finishTurnFirst(World w, int y, List<BlockPos> path, int index,
                                           double px, double pz) {
        BlockPos prev = path.get(index - 1), next = path.get(index);
        if (prev.getY() != y || next.getY() != y || isLadder(w, prev) || isLadder(w, next)) {
            return false; // flat ground only, like every other shortcut (rules 9, 10)
        }
        if (!open(w, prev, 2)) {
            // Waypoint 0 is wherever the player stood, which can be a cell no route
            // would use (inside a slab). Never a thing to steer at.
            return false;
        }
        double ax = prev.getX() + 0.5, az = prev.getZ() + 0.5;
        double bx = next.getX() + 0.5, bz = next.getZ() + 0.5;
        double toPrevSq = (px - ax) * (px - ax) + (pz - az) * (pz - az);
        if (toPrevSq >= WP_RADIUS_SQ) {
            return false; // not at that waypoint: never walk back to one (rule 15)
        }
        double toGo;
        if (index >= 2 && path.get(index - 2).getY() == y) {
            BlockPos before = path.get(index - 2);
            int inX = prev.getX() - before.getX(), inZ = prev.getZ() - before.getZ();
            double inLen = Math.sqrt(inX * inX + inZ * inZ);
            toGo = -((px - ax) * inX + (pz - az) * inZ) / inLen; // > 0 still to go, < 0 run past
        } else {
            // The very start: there is no way in to measure along, so measure how
            // far to the side of the first move the player stands. Walking that
            // move does not change it, so this cannot flip back either.
            double abx = bx - ax, abz = bz - az;
            toGo = Math.abs((px - ax) * abz - (pz - az) * abx) / Math.sqrt(abx * abx + abz * abz);
        }
        return toGo > TURN_SLACK && !clearWalk(w, px, pz, y, bx, bz);
    }

    /**
     * Rule 20: has the world changed under the route? True when one of the next
     * few waypoints can no longer be stood in: a refilled mine, a floor someone
     * dug away. {@code mined} is whether the route was planned with digging, in
     * which case solid mine blocks on it are expected.
     */
    public static boolean pathBroken(World w, List<BlockPos> path, int index, boolean mined) {
        return path != null && firstBadWaypoint(w, path, index, index + PATH_CHECK_AHEAD, mined) >= 0;
    }

    /**
     * Rule 20: is every waypoint of a fresh route one the check above accepts?
     * Asked once, when the route is planned. A route that fails it here holds
     * some waypoint the check misjudges, and reacting to that later would only
     * plan the same route again, so such a route is simply not watched.
     */
    public static boolean pathWhole(World w, List<BlockPos> path, boolean mined) {
        return path != null && firstBadWaypoint(w, path, 0, path.size(), mined) < 0;
    }

    private static int firstBadWaypoint(World w, List<BlockPos> path, int index, int end, boolean mined) {
        // Waypoint 0 is wherever the player happened to be, mid-jump included.
        int limit = Math.min(path.size(), end);
        for (int k = Math.max(1, index); k < limit; k++) {
            BlockPos wp = path.get(k);
            if (canStand(w, wp, mined)) {
                continue;
            }
            // Reached by climbing or swimming rather than by standing: the cell
            // over a vine's last rung, a stroke up a water column.
            boolean held = passable(w, wp, mined) && passable(w, wp.up(), mined)
                    && (isLadder(w, wp.down()) || isWater(w, wp) || isWater(w, wp.down()));
            if (!held) {
                return k;
            }
        }
        return -1;
    }

    /**
     * The next block that has to go before the player at {@code feet} can move
     * to {@code step}, or null when the way is open. Always the step itself,
     * feet then head. With {@code dug} (the route was planned with mining, rule
     * 19) also the other cells the search costed: the ceiling over the player
     * for a hop up, and the column down to a lower step. Those are left out for
     * an ordinary route, where they are open by plan and a mid-jump feet cell
     * would only misread them. Whether the block may be dug is the caller's call.
     */
    public static BlockPos obstruction(World w, BlockPos feet, BlockPos step, boolean dug) {
        boolean beside = Math.abs(step.getX() - feet.getX()) + Math.abs(step.getZ() - feet.getZ()) == 1;
        if (dug && beside && step.getY() == feet.getY() + 1 && !passable(w, feet.up(2))) {
            return feet.up(2);
        }
        if (dug && beside && step.getY() < feet.getY()) {
            for (int y = feet.getY() + 1; y > step.getY() + 1; y--) {
                BlockPos c = new BlockPos(step.getX(), y, step.getZ());
                if (!passable(w, c)) {
                    return c;
                }
            }
        }
        if (!passable(w, step)) {
            return step;
        }
        return passable(w, step.up()) ? null : step.up();
    }

    // ---- ladders: shared helpers for the three walking bots -----------------

    /** What a bot should do about a ladder this tick. */
    public enum Climb {
        UP, DOWN, NONE
    }

    /** The ladder cell relevant to this tick: at/above/below the feet, then the step. */
    public static BlockPos getClimbableLadder(World w, BlockPos feet, BlockPos step) {
        if (isLadder(w, feet)) {
            return feet;
        }
        if (isLadder(w, feet.up())) {
            return feet.up();
        }
        if (isLadder(w, feet.down())) {
            return feet.down();
        }
        if (step != null) {
            if (isLadder(w, step)) {
                return step;
            }
            if (isLadder(w, step.up())) {
                return step.up();
            }
            if (isLadder(w, step.down())) {
                return step.down();
            }
        }
        return null;
    }

    /**
     * Rule 11: the one shared climb decision. All three bots (AutoMine,
     * PathWalker, AutoFollow) call this so the thresholds can never drift
     * between them again. The ACTION (which keys to press) stays per-bot.
     */
    public static Climb climbDecision(World w, BlockPos feet, BlockPos step, BlockPos ladderPos, double posY) {
        if (ladderPos == null || step == null || feet == null) {
            return Climb.NONE;
        }
        boolean topRung = !isLadder(w, ladderPos.up());
        if (step.getY() > (int) Math.floor(posY)) {
            double threshold = topRung
                    ? ladderPos.getY() + EXIT_TOP_RUNG   // exit early: can't climb past the top
                    : step.getY() - EXIT_MID_RUNG;
            return posY < threshold ? Climb.UP : Climb.NONE;
        }
        if (step.getY() < feet.getY()) {
            // Standing on the floor of a ladder cell with the way on a step down
            // beside it: that is a walk off a ledge, not a slide. Creeping for a
            // column that goes nowhere rocked the player on the spot for good.
            if (!isLadder(w, ladderPos.down()) && !isLadder(w, step) && !sameColumn(step, ladderPos)) {
                return Climb.NONE;
            }
            // Mid-column: always slide. Top rung: only once we're low enough to
            // actually be entering the shaft (else keep walking toward it).
            if (!topRung || posY < ladderPos.getY() + ENTER_TOP_RUNG) {
                return Climb.DOWN;
            }
        }
        return Climb.NONE;
    }

    /** The keys for one tick, when a ladder or a gap decides them. */
    public static final class Keys {
        public final float yaw;
        public final boolean forward, jump;
        /** Run: a two wide gap is only cleared at a sprint (rule 44). */
        public final boolean sprint;

        Keys(float yaw, boolean forward, boolean jump) {
            this(yaw, forward, jump, false);
        }

        Keys(float yaw, boolean forward, boolean jump, boolean sprint) {
            this.yaw = yaw;
            this.forward = forward;
            this.jump = jump;
            this.sprint = sprint;
        }
    }

    /**
     * Rule 33: hanging on a ladder the rest of the route does not use (bumped
     * into the next column, or fell short of a jump across the shaft)? Then it
     * has to be planned again, from this one.
     */
    public static boolean offRoute(World w, BlockPos feet, boolean onGround, List<BlockPos> path, int index) {
        if (onGround || path == null || !hanging(w, feet)) {
            return false;
        }
        for (int k = Math.max(0, index - 1); k < path.size(); k++) {
            if (sameColumn(path.get(k), feet)) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameColumn(BlockPos a, BlockPos b) {
        return a.getX() == b.getX() && a.getZ() == b.getZ();
    }

    /** The keys for a ladder this tick, or null when there is none to mind. The same for all three bots. */
    public static Keys ladderKeys(World w, EntityPlayer p, BlockPos feet, List<BlockPos> path, int index, BlockPos step) {
        return ladderKeys(w, feet, path, index, step, p.posX, p.posY, p.posZ, p.motionX, p.motionZ,
                p.rotationYaw, p.onGround, p.isCollidedHorizontally);
    }

    /**
     * Rule 45: coming up a ladder whose route leaves it at the top to the side,
     * is it straight on instead? The way to push, or null. Also in the air over
     * the last rung, until the player stands on the edge.
     */
    private static EnumFacing overTop(World w, BlockPos feet, List<BlockPos> path, int index, double py, boolean ground) {
        boolean on = isLadder(w, feet);
        if (ground || !on && !isLadder(w, feet.down())) {
            return null;
        }
        BlockPos out = null;
        boolean column = false;
        for (int k = Math.max(0, index - 2); k < path.size() && out == null; k++) {
            BlockPos p = path.get(k);
            if (sameColumn(p, feet)) {
                column = true;
            } else if (column) {
                out = p;
            }
        }
        if (out == null || out.getY() - py > LEAVE_KEEP || out.getY() < feet.getY()) {
            return null;
        }
        BlockPos rung = new BlockPos(feet.getX(), out.getY() - 1, feet.getZ());
        if (!isLadder(w, rung) || isLadder(w, rung.up()) || isLadder(w, out)) {
            return null; // not off the very top of it
        }
        EnumFacing into = ladderInto(w, rung);
        int ox = out.getX() - feet.getX(), oz = out.getZ() - feet.getZ();
        if (into == null || Math.abs(ox) > 1 || Math.abs(oz) > 1
                || ox * into.getFrontOffsetX() + oz * into.getFrontOffsetZ() < 0) {
            return null; // the way on is behind us: across the shaft
        }
        BlockPos edge = rung.up().offset(into);
        return canWalkOn(w, edge.down()) && canStand(w, edge) && passable(w, edge.up())
                && passable(w, rung.up()) && passable(w, rung.up(2)) ? into : null;
    }

    static Keys ladderKeys(World w, BlockPos feet, List<BlockPos> path, int index, BlockPos step,
                           double px, double py, double pz, double mx, double mz,
                           float yaw, boolean ground, boolean collided) {
        EnumFacing over = overTop(w, feet, path, index, py, ground);
        if (over != null) {
            return new Keys(yawOf(over), true, false);
        }
        BlockPos ladder = getClimbableLadder(w, feet, step);
        if (ladder == null) {
            return null;
        }
        if (!isLadder(w, feet) && !routeUsesLadder(w, path, index)) {
            return null; // a ladder beside the way, over the step or under it, that the route never gets on
        }
        if (!isLadder(w, feet) && !columnOnRoute(path, index, ladder)) {
            // The ladder under the feet is not the one the route takes (over a
            // wall with a ladder up each side): the step's is.
            BlockPos alt = isLadder(w, step) ? step : isLadder(w, step.down()) ? step.down()
                    : isLadder(w, step.up()) ? step.up() : null;
            if (alt == null) {
                return null;
            }
            ladder = alt;
        }
        if (isLadder(w, feet)) {
            // What the route does with this column: how far along it, and where off it.
            BlockPos last = null, out = null;
            for (int k = index; k < path.size() && out == null; k++) {
                if (sameColumn(path.get(k), feet)) {
                    last = path.get(k);
                } else {
                    out = path.get(k);
                }
            }
            if (out != null && index > 1 && Math.abs(out.getX() - feet.getX()) + Math.abs(out.getZ() - feet.getZ()) != 1) {
                // The way off was ticked off from down the shaft (rule 8 is lenient
                // by ladders) and the next waypoint is further on and lower. It is
                // still the way off: without it the lower one read as a slide down
                // the column, and the player rode it up and down for good.
                BlockPos prev = path.get(index - 1);
                if (!sameColumn(prev, feet) && sameColumn(path.get(index - 2), feet)
                        && Math.abs(prev.getX() - feet.getX()) + Math.abs(prev.getZ() - feet.getZ()) == 1) {
                    out = prev;
                }
            }
            if (out != null && !ground) {
                int ox = out.getX() - feet.getX(), oz = out.getZ() - feet.getZ();
                if (Math.abs(ox) + Math.abs(oz) == 1 && canWalkOn(w, out.down())) {
                    // Rule 32.
                    float way = (float) (Math.toDegrees(Math.atan2(oz, ox)) - 90.0);
                    boolean at = Math.abs(MathHelper.wrapAngleTo180_float(way - yaw)) < 45f;
                    double below = out.getY() - py;
                    if (below < (at ? LEAVE_KEEP : LEAVE_FROM) && below > -0.6) {
                        return new Keys(way, true, false);
                    }
                }
            }
            if (out != null && !ground && py - out.getY() > FREE_FALL + 0.4 && isLadder(w, feet.down())
                    && Math.abs(out.getX() - feet.getX()) <= 1 && Math.abs(out.getZ() - feet.getZ()) <= 1) {
                // Rule 46.
                EnumFacing wall = ladderInto(w, feet);
                if (wall != null) {
                    return new Keys(yawOf(wall), false, false);
                }
            }
            if (last != null && last.getY() > step.getY()) {
                step = last; // up the column in one go, not a rung at a time
            }
            if (out != null && (last == null || last.getY() >= feet.getY()) && step.getY() < feet.getY()) {
                // The route goes off this column without going down it, and on
                // down somewhere else. Lower ahead is not a slide: walk off.
                return null;
            }
            if (ground && !sameColumn(step, feet) && !isLadder(w, step) && (last == null || last.getY() <= feet.getY())) {
                // On the floor of a ladder cell, the way on beside it and the
                // column not climbed: walk it, hopping a step as anywhere else.
                // Climbing first went up the ladder past the step, for good.
                return null;
            }
        }
        Climb climb = climbDecision(w, feet, step, ladder, py);
        if (climb == Climb.UP) {
            EnumFacing into = ladderInto(w, ladder);
            if (into != null) {
                // 1.8.9 climbs only with the middle of the player inside the
                // ladder's cell. Beside the column, pushing at the wall just
                // rubs it, hopping, for ever: get into the column first. Aim a
                // tenth off the middle, away from the wall: sliding along the
                // wall runs into the ladder's own edge, an eighth of a block
                // that stops a player, and further off runs into whatever stands
                // on the far side of a column one wide.
                double cx = ladder.getX() + 0.5, cz = ladder.getZ() + 0.5;
                double side = into.getFrontOffsetX() != 0 ? pz - cz : px - cx;
                if (Math.abs(side) > LADDER_SIDE) {
                    double tx = cx - into.getFrontOffsetX() * 0.1, tz = cz - into.getFrontOffsetZ() * 0.1;
                    // A column hanging over a step up is got into with a hop onto the step.
                    boolean hop = ground && collided && !isLadder(w, feet) && ladder.getY() > feet.getY();
                    return new Keys((float) (Math.toDegrees(Math.atan2(tz - pz, tx - px)) - 90.0), true, hop);
                }
                // Pushing every tick: one without it is a tick of sliding down. The
                // lowest rung can hang a block above the floor, and 1.8.9 only asks
                // what is at the feet: hop to get them into it.
                return new Keys(yawOf(into), true, !isLadder(w, feet) && ground);
            }
        } else if (climb == Climb.DOWN || ground && atLadderTop(w, feet, step, descentColumn(w, ladder, step), px, pz)) {
            // Rule 27.
            BlockPos column = descentColumn(w, ladder, step);
            EnumFacing into = ladderInto(w, column);
            if (into != null) {
                Descent d = descend(px, pz, mx, mz, ground, collided, column, into);
                return new Keys(d.yaw, d.forward, false);
            }
        }
        return null;
    }

    /** Rule 37: does the route touch the column of {@code ladder} within the next few waypoints? */
    private static boolean columnOnRoute(List<BlockPos> path, int index, BlockPos ladder) {
        for (int k = Math.max(0, index - 1); k < Math.min(path.size(), index + 4); k++) {
            if (sameColumn(path.get(k), ladder)) {
                return true;
            }
        }
        return false;
    }

    /** Rule 37: does the route get on a ladder within the next few waypoints? */
    private static boolean routeUsesLadder(World w, List<BlockPos> path, int index) {
        for (int k = Math.max(0, index); k < Math.min(path.size(), index + 4); k++) {
            if (isLadder(w, path.get(k))) {
                return true;
            }
        }
        return false;
    }

    /** Rule 34: the keys for the jump over a gap, or null when the route has none here. */
    public static Keys leapKeys(World w, EntityPlayer p, BlockPos feet, List<BlockPos> path, int index) {
        return leapKeys(w, feet, path, index, p.posX, p.posY, p.posZ, p.rotationYaw, p.onGround);
    }

    static Keys leapKeys(World w, BlockPos feet, List<BlockPos> path, int index,
                         double px, double py, double pz, float yaw, boolean ground) {
        if (index < 1 || index >= path.size() || isLadder(w, feet)) {
            return null;
        }
        BlockPos from = path.get(index - 1), to = path.get(index);
        int sx = to.getX() - from.getX(), sz = to.getZ() - from.getZ();
        int span = Math.abs(sx) + Math.abs(sz);
        if (from.getY() != to.getY() || (sx != 0 && sz != 0) || span < 2 || span > 3
                || py < from.getY() - 0.01) {
            return null;
        }
        int ox = Integer.signum(sx), oz = Integer.signum(sz);
        for (int k = 1; k < span; k++) {
            if (canStand(w, from.add(k * ox, 0, k * oz))) {
                return null; // ground to walk on: no jump
            }
        }
        boolean wide = span == 3; // rule 44: two wide, a sprint-jump
        double takeOff = wide ? LEAP2_FROM : LEAP_FROM, letGo = wide ? LEAP2_LET_GO : LEAP_LET_GO;
        double along = (px - from.getX() - 0.5) * ox + (pz - from.getZ() - 0.5) * oz;
        float want = (float) (Math.toDegrees(Math.atan2(to.getZ() + 0.5 - pz, to.getX() + 0.5 - px)) - 90.0);
        if (!ground) {
            return along < takeOff ? null
                    : new Keys(along < letGo ? want : yaw, along < letGo, false, wide && along < letGo);
        }
        if (along > span - 1.0) {
            return null; // over it
        }
        float diff = MathHelper.wrapAngleTo180_float(want - yaw);
        float turned = yaw + Math.max(-25f, Math.min(25f, diff));
        boolean lined = Math.abs(diff) < (wide ? 12f : 25f);
        return new Keys(turned, lined, lined && along > takeOff, wide && lined);
    }

    /** What the keys should do this tick on the way down a ladder (rule 27). */
    public static final class Descent {
        public final float yaw;
        public final boolean forward;

        Descent(float yaw, boolean forward) {
            this.yaw = yaw;
            this.forward = forward;
        }
    }

    /**
     * Rule 27: one tick of getting down the ladder column at {@code ladder},
     * whose wall is on the {@code into} side. On the ground (the rim, or the
     * narrow top edge of the ladder itself, which holds a player up) creep
     * towards the open side of the column until the feet come off. In the
     * air, steer back to the middle of the cell whenever more than a little
     * off it, and otherwise face the wall with every key up and slide.
     */
    static Descent descend(double px, double pz, double mx, double mz, boolean ground, boolean collided,
                           BlockPos ladder, EnumFacing into) {
        double cx = ladder.getX() + 0.5, cz = ladder.getZ() + 0.5;
        if (ground) {
            // Aim past the middle, away from the wall: the ladder's own top edge
            // is 1/8 wide on the wall side and the player has to be clear of it.
            double tx = cx - into.getFrontOffsetX() * DESCEND_PAST, tz = cz - into.getFrontOffsetZ() * DESCEND_PAST;
            float yaw = (float) (Math.toDegrees(Math.atan2(tz - pz, tx - px)) - 90.0);
            double speed = Math.sqrt(mx * mx + mz * mz);
            return new Descent(yaw, speed < DESCEND_CREEP);
        }
        double dx = cx - px, dz = cz - pz;
        if (dx * dx + dz * dz > DESCEND_DRIFT * DESCEND_DRIFT && !collided) {
            return new Descent((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0), true);
        }
        return new Descent(yawOf(into), false);
    }

    /**
     * Rule 27: is this the moment to start creeping? The step is a ladder cell
     * lower down, the player is on the ground and within a block and a bit of
     * that ladder's column. (climbDecision says NONE up here: its DOWN starts
     * only once the feet are below the top rung.)
     */
    private static boolean atLadderTop(World w, BlockPos feet, BlockPos step, BlockPos ladderPos, double px, double pz) {
        if (ladderPos == null || step == null || step.getY() >= feet.getY() || !isLadder(w, step)) {
            return false;
        }
        if (feet.getY() - step.getY() == 1 && canWalkOn(w, step.down())) {
            return false; // a ladder cell one down with a floor in it: a step down, walked like any other
        }
        double dx = ladderPos.getX() + 0.5 - px, dz = ladderPos.getZ() + 0.5 - pz;
        return dx * dx + dz * dz < DESCEND_NEAR * DESCEND_NEAR;
    }

    /**
     * Rule 27: the column to get down. The one the player stands in, unless it
     * ends at the feet and the way down is a ladder in the next column: creeping
     * to the middle of the wrong one rocked the player there for good.
     */
    private static BlockPos descentColumn(World w, BlockPos ladder, BlockPos step) {
        BlockPos column = isLadder(w, ladder) ? ladder : step;
        if (isLadder(w, step) && !sameColumn(step, column) && !isLadder(w, column.down())) {
            return step;
        }
        return column;
    }

    /**
     * Rule 13, execution side (1.8.9): hold SPACE while in water and not standing
     * on its floor - the player floats to the surface and bobs out over the bank,
     * Baritone-style. Standing in 1-deep water (onGround) does NOT trigger, so
     * mining on the water-logged pit floor is undisturbed.
     */
    public static boolean shouldSwimUp(EntityPlayer p) {
        return p.isInWater() && !p.onGround;
    }

    /** The direction to push to climb this ladder: toward the wall it hangs on. */
    public static EnumFacing ladderInto(World w, BlockPos p) {
        IBlockState st = w.getBlockState(p);
        if (st.getBlock() == Blocks.ladder) {
            return ((EnumFacing) st.getValue(BlockLadder.FACING)).getOpposite();
        }
        for (EnumFacing d : MOVE_DIRS) {
            if (!passable(w, p.offset(d))) {
                return d;
            }
        }
        return null;
    }

    public static float yawOf(EnumFacing f) {
        return (float) (Math.toDegrees(Math.atan2(f.getFrontOffsetZ(), f.getFrontOffsetX())) - 90.0);
    }

    // ---- rendering + debug --------------------------------------------------

    /**
     * The route ahead as a line on the ground, in the colour of the theme: from the
     * feet to the end, only what is left of it, fading out further along. Seen
     * faintly through walls, clearly where it is in view.
     */
    static void renderRoute(Mark mark, List<BlockPos> path, int from, Entity viewer, Entity walker, float pt) {
        if (path == null || viewer == null || walker == null || from >= path.size()) {
            return;
        }
        if (Marks.live.own(mark)) {
            StrokesGl gl = new StrokesGl();
            route(gl.pen, mark, path, from, viewer, walker, pt, mark.key.get(), 0.85f, 3f, true);
            gl.flush();
            GlStateManager.enableLighting();
            return;
        }
        double px = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * pt;
        double py = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * pt;
        double pz = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * pt;
        double wx = walker.lastTickPosX + (walker.posX - walker.lastTickPosX) * pt;
        double wy = walker.lastTickPosY + (walker.posY - walker.lastTickPosY) * pt;
        double wz = walker.lastTickPosZ + (walker.posZ - walker.lastTickPosZ) * pt;
        int rgb = mark.key.get();
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;

        GlStateManager.pushMatrix();
        GlStateManager.translate(-px, -py, -pz);
        GlStateManager.disableLighting();
        GlStateManager.disableTexture2D();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        // Twice: faint through walls, then clear where it can be seen.
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 0) {
                GlStateManager.disableDepth();
            } else {
                GlStateManager.enableDepth();
            }
            GL11.glLineWidth(pass == 0 ? 2.0f : 3.0f);
            GL11.glBegin(GL11.GL_LINE_STRIP);
            float base = pass == 0 ? 0.25f : 0.85f;
            GL11.glColor4f(r, g, b, base);
            GL11.glVertex3d(wx, wy + 0.06, wz);
            double along = 0;
            double lx = wx, lz = wz;
            for (int i = from; i < path.size(); i++) {
                BlockPos p = path.get(i);
                double x = p.getX() + 0.5, z = p.getZ() + 0.5;
                along += Math.sqrt((x - lx) * (x - lx) + (z - lz) * (z - lz));
                lx = x;
                lz = z;
                float a = base * (float) Math.max(0.15, 1.0 - along / 40.0);
                GL11.glColor4f(r, g, b, a);
                GL11.glVertex3d(x, groundY(p) + 0.06, z);
            }
            GL11.glEnd();
        }
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    /** The same in the style of the theme, with what has been walked already if that has a colour. */
    static void route(Strokes pen, Mark mark, List<BlockPos> path, int from, Entity viewer, Entity walker, float pt, int rgb, float alpha,
                      float width, boolean fading) {
        double px = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * pt;
        double py = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * pt;
        double pz = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * pt;
        from = Math.max(0, Math.min(from, path.size()));
        int first = Marks.live.get(mark, Marks.C.WALKED) == -1 ? from : 0, behind = from - first;
        double[] to = new double[(path.size() - first + 1) * 3];
        boolean[] jumps = new boolean[to.length / 3];
        for (int i = 0; i < jumps.length; i++) {
            double x, y, z;
            if (i == behind) {
                x = walker.lastTickPosX + (walker.posX - walker.lastTickPosX) * pt;
                y = walker.lastTickPosY + (walker.posY - walker.lastTickPosY) * pt;
                z = walker.lastTickPosZ + (walker.posZ - walker.lastTickPosZ) * pt;
            } else {
                BlockPos p = path.get(first + (i < behind ? i : i - 1));
                x = p.getX() + 0.5;
                y = groundY(p);
                z = p.getZ() + 0.5;
            }
            to[i * 3] = x - px;
            to[i * 3 + 1] = y - py;
            to[i * 3 + 2] = z - pz;
            // Up further than a step, or straight up or down: a jump or a ladder.
            jumps[i] = i > 0 && i != behind && (to[i * 3 + 1] - to[i * 3 - 2] > 0.6
                    || Math.abs(to[i * 3] - to[i * 3 - 3]) + Math.abs(to[i * 3 + 2] - to[i * 3 - 1]) < 0.1);
        }
        pen.route(mark, to, behind, jumps, rgb, alpha, width, fading);
    }

    /** The top of what is stood on in this cell, so the line lies on slabs and stairs. */
    private static double groundY(BlockPos p) {
        net.minecraft.world.World w = net.minecraft.client.Minecraft.getMinecraft().theWorld;
        if (w == null) {
            return p.getY();
        }
        net.minecraft.block.state.IBlockState s = w.getBlockState(p);
        if (!s.getBlock().getMaterial().blocksMovement()) {
            return p.getY();
        }
        s.getBlock().setBlockBoundsBasedOnState(w, p);
        double top = s.getBlock().getBlockBoundsMaxY();
        return top < 1.0 ? p.getY() + top : p.getY();
    }

    /** Append a line to cellescanner-debug.txt (the tool that caught every bug above). */
    public static synchronized void log(String msg) {
        // The same line over and over (standing on a ladder writes one a tick) is
        // one thing happening, not twenty.
        if (msg.equals(lastLogged)) {
            return;
        }
        lastLogged = msg;
        try {
            if (logOut == null) {
                java.io.File f = new java.io.File(LOG_FILE);
                if (f.length() > LOG_MAX) {
                    // Start over, keeping the last one beside it. It used to grow for ever.
                    java.io.File old = new java.io.File(LOG_FILE + ".old");
                    old.delete();
                    f.renameTo(old);
                }
                logOut = new java.io.BufferedWriter(new java.io.FileWriter(f, true));
            }
            logOut.write("[" + LOG_TIME.format(new java.util.Date()) + "] " + msg + "\n");
            // Once a second is enough to read along with, and a write to disk on
            // every line was a stutter on every line.
            long now = System.currentTimeMillis();
            if (now - logFlushed > 1000) {
                logFlushed = now;
                logOut.flush();
                if (new java.io.File(LOG_FILE).length() > LOG_MAX) {
                    logOut.close();
                    logOut = null;
                }
            }
        } catch (Exception e) {
            logOut = null;
        }
    }

    private static final long LOG_MAX = 5L * 1024L * 1024L;
    private static final java.text.SimpleDateFormat LOG_TIME = new java.text.SimpleDateFormat("HH:mm:ss.SSS");
    private static java.io.Writer logOut = null;
    private static String lastLogged = null;
    private static long logFlushed = 0;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread("Massiveo-Log") {
            @Override
            public void run() {
                synchronized (Pathfinder.class) {
                    try {
                        if (logOut != null) {
                            logOut.flush();
                        }
                    } catch (java.io.IOException ignored) {
                    }
                }
            }
        });
    }
}
