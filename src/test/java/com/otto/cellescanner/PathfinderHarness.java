package com.otto.cellescanner;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * Runs the pathfinder outside the game, on maps built block by block, and
 * checks what it plans. Run it with: ./gradlew pathTest
 *
 * The rules in Pathfinder were each earned from a bug seen in the game. This
 * is the other half: a place where a rule can be shown to hold, or shown to be
 * broken, in seconds and without a server. Every check here pins down one of
 * those rules or one of the faults that was fixed with it.
 */
public class PathfinderHarness {

    private static int passed, failed;

    public static void main(String[] args) {
        TestWorld.boot();
        new AutoMine(); // the search asks it where the mine box is

        searchMatchesTheRules();
        steeringStaysOutOfHoles();
        steeringLeavesCornersAlone();
        corridorIsWalkedClean();
        steeringHoldsThroughAHop();
        searchIsCheap();
        longWallIsWalkedAround();
        farGoalHeadsForTheEdgeOfTheWorld();
        ladderIsBoardedAtTheBottom();
        outOfTheMineByLadder();
        hisMineIsGotInAndOutOf();
        signsAreFoundAndClicked();
        keysAreOffWhileWriting();
        bubblesInsteadOfChat();
        playerInfoIsOneBubble();
        bubbleOpensOnClick();
        heartsLikeTheGame();
        freecamFlies();
        staffKeepsItself();
        ownCellerAndProfiles();
        signsAreRead();
        celleTimesAreTrue();
        hazardsAreNeverEntered();
        twoWideGapIsJumped();
        modSignalIsFound();
        fenceIsNotAFloor();
        waterIsSwumUp();
        stairsAreDugWhenTrapped();
        brokenRouteIsNoticed();
        startAtTheGoal();
        hillsAreWalked();
        randomWalksArrive();
        pickaxesAreKept();
        updaterPicksTheRightJar();
        settingsSurvive();
        farmBotStaysInItsCelle();
        farmBotSeesTheSoil();

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("  ok    " + what + (detail.isEmpty() ? "" : "  (" + detail + ")"));
        } else {
            failed++;
            System.out.println("  FAIL  " + what + (detail.isEmpty() ? "" : "  (" + detail + ")"));
        }
    }

    // ---- the rules, written out the slow and obvious way ---------------------

    /**
     * Every move the rules allow from p, straight from the public block rules
     * and with no cache in between. The search has to agree with this.
     */
    static List<BlockPos> legalMoves(World w, BlockPos p, int maxFall) {
        List<BlockPos> out = new ArrayList<BlockPos>();
        if (Pathfinder.isLadder(w, p)) {
            if (Pathfinder.passable(w, p.up())) {
                out.add(p.up());
            }
            if (Pathfinder.canStand(w, p.down())) {
                out.add(p.down());
            }
        } else {
            if (Pathfinder.isWater(w, p)) {
                if (Pathfinder.passable(w, p.up())) {
                    out.add(p.up());
                }
                if (Pathfinder.canStand(w, p.down())) {
                    out.add(p.down());
                }
            }
            if (Pathfinder.isLadder(w, p.up()) && !out.contains(p.up())) {
                out.add(p.up());
            }
            if (Pathfinder.isLadder(w, p.down()) && !out.contains(p.down())) {
                out.add(p.down());
            }
        }
        boolean headClear = Pathfinder.passable(w, p.up()) && Pathfinder.passable(w, p.up(2))
                && (Pathfinder.canWalkOn(w, p.down()) || Pathfinder.isLadder(w, p) || Pathfinder.isWater(w, p)); // rule 40
        EnumFacing[] dirs = {EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.WEST};
        for (EnumFacing d : dirs) {
            BlockPos fwd = p.offset(d);
            if (leapable(w, p, d)) {
                out.add(fwd.offset(d)); // rule 34
            } else if (leapable2(w, p, d)) {
                out.add(fwd.offset(d).offset(d)); // rule 44
            }
            if (Pathfinder.canStand(w, fwd)) {
                out.add(fwd);
            } else if (headClear && canHopOnto(w, fwd) && !Pathfinder.tooHigh(w, p, fwd)) { // rule 36
                out.add(fwd.up());
            } else if (Pathfinder.passable(w, fwd) && Pathfinder.passable(w, fwd.up())) {
                for (int k = 1; k <= Math.max(1, maxFall); k++) {
                    BlockPos dn = fwd.down(k);
                    if (Pathfinder.canStand(w, dn)) {
                        out.add(dn);
                        break;
                    }
                    if (!Pathfinder.passable(w, dn)) {
                        break;
                    }
                }
            }
        }
        EnumFacing[] ns = {EnumFacing.NORTH, EnumFacing.SOUTH};
        EnumFacing[] ew = {EnumFacing.EAST, EnumFacing.WEST};
        for (EnumFacing a : ns) {
            for (EnumFacing b : ew) {
                BlockPos oa = p.offset(a), ob = p.offset(b), diag = oa.offset(b);
                if (Pathfinder.canStand(w, diag) && !Pathfinder.hanging(w, p) && !Pathfinder.hanging(w, diag) // rule 33
                        && Pathfinder.passable(w, oa) && Pathfinder.passable(w, oa.up())
                        && Pathfinder.passable(w, ob) && Pathfinder.passable(w, ob.up())) {
                    out.add(diag);
                }
                if (Pathfinder.isLadder(w, p) || !Pathfinder.passable(w, oa.up()) || !Pathfinder.passable(w, ob.up())) {
                    continue;
                }
                // Rule 28.
                if (headClear && !Pathfinder.isLadder(w, diag.up()) && Pathfinder.canStand(w, diag.up())
                        && !Pathfinder.tooHigh(w, p, diag) && Pathfinder.canWalkOn(w, p.down())
                        && Pathfinder.passable(w, oa.up(2)) && Pathfinder.passable(w, ob.up(2))
                        && brushable(w, oa) && brushable(w, ob)) {
                    out.add(diag.up());
                }
                if (!Pathfinder.isLadder(w, diag.down()) && Pathfinder.canStand(w, diag.down())
                        && Pathfinder.passable(w, diag.up()) && Pathfinder.passable(w, oa) && Pathfinder.passable(w, ob)
                        && brushable(w, oa.down()) && brushable(w, ob.down())) {
                    out.add(diag.down());
                }
            }
        }
        return out;
    }

    /** Rule 44: two wide, both cells as rule 34 asks of one. */
    private static boolean leapable2(World w, BlockPos p, EnumFacing d) {
        BlockPos a = p.offset(d), b = a.offset(d), to = b.offset(d);
        for (BlockPos c : new BlockPos[] {p, a, b, to}) {
            if (Pathfinder.isLadder(w, c) || Pathfinder.isWater(w, c) || !Pathfinder.passable(w, c.up(2))) {
                return false;
            }
        }
        if (!Pathfinder.canWalkOn(w, p.down()) || !Pathfinder.canStand(w, to)) {
            return false;
        }
        for (BlockPos gap : new BlockPos[] {a, b}) {
            if (!Pathfinder.passable(w, gap) || !Pathfinder.passable(w, gap.up()) || Pathfinder.canStand(w, gap)
                    || Pathfinder.canStand(w, gap.down()) && !Pathfinder.isLadder(w, gap.down())) {
                return false;
            }
        }
        return true;
    }

    private static boolean leapable(World w, BlockPos p, EnumFacing d) {
        BlockPos gap = p.offset(d), to = gap.offset(d);
        for (BlockPos c : new BlockPos[] {p, gap, to}) {
            if (Pathfinder.isLadder(w, c) || Pathfinder.isWater(w, c) || !Pathfinder.passable(w, c.up(2))) {
                return false;
            }
        }
        if (!Pathfinder.canWalkOn(w, p.down()) || !Pathfinder.canStand(w, to)
                || !Pathfinder.passable(w, gap) || !Pathfinder.passable(w, gap.up()) || Pathfinder.canStand(w, gap)
                || Pathfinder.canStand(w, gap.down()) && !Pathfinder.isLadder(w, gap.down())) {
            return false;
        }
        for (BlockPos c = gap.down(); c.getY() >= p.getY() - 24; c = c.down()) {
            if (!Pathfinder.passable(w, c)) {
                return Pathfinder.canWalkOn(w, c);
            }
        }
        return true;
    }

    private static boolean brushable(World w, BlockPos p) {
        return Pathfinder.passable(w, p) || Pathfinder.canWalkOn(w, p) && !Pathfinder.isWater(w, p);
    }

    private static boolean canHopOnto(World w, BlockPos fwd) {
        if (Pathfinder.isLadder(w, fwd.up())) {
            return Pathfinder.passable(w, fwd) && Pathfinder.passable(w, fwd.up())
                    && Pathfinder.passable(w, fwd.up(2));
        }
        return Pathfinder.canWalkOn(w, fwd) && Pathfinder.passable(w, fwd.up())
                && Pathfinder.passable(w, fwd.up(2));
    }

    /** Rule 5 and 14, the slow way. */
    static double moveCost(World w, BlockPos a, BlockPos b) {
        int dx = Math.abs(b.getX() - a.getX()), dz = Math.abs(b.getZ() - a.getZ());
        int dy = b.getY() - a.getY();
        double cost = (dx != 0 && dz != 0) ? 1.414 : 1.0;
        if (dx + dz == 2 && (dx == 0 || dz == 0)) {
            cost = 2.0 + 2.2; // rule 34
        } else if (dx + dz == 3 && (dx == 0 || dz == 0)) {
            cost = 3.0 + 3.2; // rule 44
        } else if (dx + dz == 1 && dy == 0 && Pathfinder.hanging(w, a) && Pathfinder.hanging(w, b)) {
            cost += 3.0; // rule 33
        }
        cost += dy > 0 ? dy * 1.2 : -dy * 0.45;
        if (dy < -3 && (dx != 0 || dz != 0) && !Pathfinder.isWater(w, b) && !Pathfinder.isLadder(w, b)) {
            cost += (-dy - 3) * 6.0; // rule 26: a fall that hurts
        }
        if (Pathfinder.isWater(w, b)) {
            cost += 0.5;
        }
        if (w.getBlockState(b.down()).getBlock() == Blocks.soul_sand) {
            cost += 0.3;
        }
        if (dx != 0 && dz != 0) { // rule 29
            BlockPos oa = new BlockPos(b.getX(), a.getY(), a.getZ()), ob = new BlockPos(a.getX(), a.getY(), b.getZ());
            if (Pathfinder.passable(w, oa) && !Pathfinder.canWalkOn(w, oa.down())
                    || Pathfinder.passable(w, ob) && !Pathfinder.canWalkOn(w, ob.down())) {
                cost += 0.7;
            }
        }
        return cost;
    }

    static double routeCost(World w, List<BlockPos> path) {
        double c = 0;
        for (int i = 1; i < path.size(); i++) {
            c += moveCost(w, path.get(i - 1), path.get(i));
        }
        return c;
    }

    /** First step of the route that the slow rules do not allow, or -1. */
    static int firstIllegalStep(World w, List<BlockPos> path, int maxFall) {
        for (int i = 1; i < path.size(); i++) {
            if (!legalMoves(w, path.get(i - 1), maxFall).contains(path.get(i))) {
                return i;
            }
        }
        return -1;
    }

    /** Cheapest cost from start to every cell it can reach, by plain Dijkstra over the slow rules. */
    static HashMap<BlockPos, Double> cheapest(final World w, BlockPos start, int maxFall) {
        final HashMap<BlockPos, Double> best = new HashMap<BlockPos, Double>();
        PriorityQueue<Object[]> open = new PriorityQueue<Object[]>(64, new java.util.Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                return Double.compare((Double) a[1], (Double) b[1]);
            }
        });
        best.put(start, 0.0);
        open.add(new Object[] {start, 0.0});
        while (!open.isEmpty()) {
            Object[] e = open.poll();
            BlockPos p = (BlockPos) e[0];
            double g = (Double) e[1];
            if (g > best.get(p)) {
                continue;
            }
            for (BlockPos nb : legalMoves(w, p, maxFall)) {
                double ng = g + moveCost(w, p, nb);
                Double old = best.get(nb);
                if (old == null || ng < old - 1e-12) {
                    best.put(nb, ng);
                    open.add(new Object[] {nb, ng});
                }
            }
        }
        return best;
    }

    /**
     * A player as 1.8.9 moves one, for ground made of whole blocks: the same
     * acceleration, drag, gravity and jump, and a box stopped on one axis at a
     * time (y, then x, then z). Steered the way PathWalker does it.
     */
    private static final class Body {
        final World w;
        double x, y, z, mx, my, mz;
        float yaw;
        boolean ground = true, hit, sprint, walking;
        double lowest;

        Body(World w, BlockPos at) {
            this.w = w;
            x = at.getX() + 0.5;
            y = lowest = at.getY();
            z = at.getZ() + 0.5;
        }

        private boolean free(double x, double y, double z) {
            for (int cx = (int) Math.floor(x - 0.3 + 1e-7); cx <= (int) Math.floor(x + 0.3 - 1e-7); cx++) {
                for (int cz = (int) Math.floor(z - 0.3 + 1e-7); cz <= (int) Math.floor(z + 0.3 - 1e-7); cz++) {
                    for (int cy = (int) Math.floor(y + 1e-7); cy <= (int) Math.floor(y + 1.8 - 1e-7); cy++) {
                        BlockPos c = new BlockPos(cx, cy, cz);
                        if (Pathfinder.isLadder(w, c)) {
                            // An eighth thick against its wall, and as tall as the block.
                            EnumFacing into = Pathfinder.ladderInto(w, c);
                            double lx = into.getFrontOffsetX(), lz = into.getFrontOffsetZ(), e = 1e-7;
                            boolean touches = lx > 0 ? x + 0.3 > cx + 0.875 + e : lx < 0 ? x - 0.3 < cx + 0.125 - e
                                    : lz > 0 ? z + 0.3 > cz + 0.875 + e : z - 0.3 < cz + 0.125 - e;
                            if (touches) {
                                return false;
                            }
                        } else if (!Pathfinder.passable(w, c)) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }

        boolean onLadder() {
            return Pathfinder.isLadder(w, new BlockPos(Math.floor(x), Math.floor(y), Math.floor(z)));
        }

        /** How far of d the box gets before it touches something, on one axis. */
        private double upTo(double d, int axis) {
            if (free(x + (axis == 0 ? d : 0), y + (axis == 1 ? d : 0), z + (axis == 2 ? d : 0))) {
                return d;
            }
            double lo = 0, hi = d;
            for (int i = 0; i < 30; i++) {
                double m = (lo + hi) / 2;
                if (free(x + (axis == 0 ? m : 0), y + (axis == 1 ? m : 0), z + (axis == 2 ? m : 0))) {
                    lo = m;
                } else {
                    hi = m;
                }
            }
            // The game stops exactly at the block, and a hair under a floor is a cell lower.
            double at = axis == 1 ? y : (axis == 0 ? x : z);
            double edge = axis == 1 ? (d > 0 ? 1.8 : 0) : (d > 0 ? 0.3 : -0.3);
            return Math.rint((at + lo + edge) * 8) / 8 - edge - at; // whole blocks, and a ladder's eighth
        }

        void tick(int forward, boolean jump, boolean run) {
            if (forward <= 0 || hit) {
                sprint = false;
            } else if (run) {
                sprint = true;
            }
            double rad = Math.toRadians(yaw), sin = Math.sin(rad), cos = Math.cos(rad);
            if (jump && ground) {
                my = 0.42;
                if (sprint) {
                    mx -= sin * 0.2;
                    mz += cos * 0.2;
                }
            }
            double drag = ground ? 0.546 : 0.91;
            double push = (ground ? 0.1 : 0.02) * (sprint ? 1.3 : 1.0) * 0.98 * forward;
            mx -= sin * push;
            mz += cos * push;
            if (onLadder()) {
                mx = Math.max(-0.15, Math.min(0.15, mx));
                mz = Math.max(-0.15, Math.min(0.15, mz));
                my = Math.max(-0.15, my);
            }
            double dy = upTo(my, 1);
            y += dy;
            y = Math.abs(y - Math.rint(y)) < 1e-9 ? Math.rint(y) : y;
            ground = my < 0 && dy != my;
            double dx = upTo(mx, 0);
            x += dx;
            double dz = upTo(mz, 2);
            z += dz;
            hit = dx != mx || dz != mz;
            mx = dx != mx ? 0 : mx;
            mz = dz != mz ? 0 : mz;
            my = dy != my ? 0 : my;
            if (hit && onLadder()) {
                my = 0.2; // pushing against anything at all is climbing
            }
            my = (my - 0.08) * 0.98;
            mx *= drag;
            mz *= drag;
            lowest = Math.min(lowest, y);
        }
    }

    /** Walk a route with {@link Body}, with the keys PathWalker would press. */
    private static Walk stride(World w, List<BlockPos> path) {
        BlockPos goal = path.get(path.size() - 1);
        int progress = 0;
        Walk r = new Walk();
        Body b = new Body(w, path.get(0));
        int index = 0, floor = 999;
        for (BlockPos p : path) {
            floor = Math.min(floor, p.getY());
        }
        for (r.ticks = 0; r.ticks < 4000; r.ticks++) {
            int was = index;
            index = Pathfinder.consumeWaypoints(w, path, index, b.x, b.y, b.z);
            if (index >= path.size()) {
                r.arrived = true;
                return r;
            }
            BlockPos feet = new BlockPos(Math.floor(b.x), Math.floor(b.y), Math.floor(b.z));
            progress = index == was ? progress : r.ticks;
            if (r.ticks - progress > 60 && b.ground) { // three seconds at the same waypoint: plan again, as the bots do
                List<BlockPos> again = Pathfinder.findPath(w, feet, goal, 0.0, 60000, 3);
                r.replans++;
                progress = r.ticks;
                if (again != null) {
                    path = again;
                    index = 0;
                }
            }
            BlockPos t = Pathfinder.getLineOfSightTarget(w, feet, path, index, b.x, b.z);
            Pathfinder.Keys keys = Pathfinder.leapKeys(w, feet, path, index, b.x, b.y, b.z, b.yaw, b.ground);
            if (keys != null) {
                b.yaw = keys.yaw;
                b.tick(keys.forward ? 1 : 0, keys.jump, keys.sprint);
                r.leaps += keys.jump ? 1 : 0;
                if (b.lowest < floor - 0.5) {
                    r.fell = true;
                    return r;
                }
                continue;
            }
            double want = Math.toDegrees(Math.atan2(t.getZ() + 0.5 - b.z, t.getX() + 0.5 - b.x)) - 90.0;
            float diff = net.minecraft.util.MathHelper.wrapAngleTo180_float((float) (want - b.yaw));
            b.yaw += Math.max(-18f, Math.min(18f, diff * 0.35f));
            float off = Math.abs(diff);
            boolean room = Pathfinder.sprintRoom(t, b.x, b.z, b.sprint);
            boolean hop = room && Pathfinder.hopRoom(w, feet, t, b.x, b.z);
            if (off < (b.walking ? 60f : 15f)) {
                b.walking = true;
                boolean run = room && off < 12f;
                boolean climb = b.ground
                        && Pathfinder.hopStep(w, feet, t, b.x, b.y, b.z, b.mx, b.mz, b.hit);
                b.tick(!room && b.sprint && b.ground ? 0 : 1, climb || run && hop && off < 5f, run);
            } else {
                b.walking = false;
                double yaw = Math.toRadians(b.yaw);
                b.tick(b.ground && -Math.sin(yaw) * b.mx + Math.cos(yaw) * b.mz > 0.05 ? -1 : 0, false, false);
            }
            if (b.hit) {
                r.bumps++;
            }
            if (b.lowest < floor - 0.5) {
                r.fell = true;
                return r;
            }
        }
        return r;
    }

    /** A whole trip, planned and walked the way Auto Mine does it, ladders and planning again included. */
    private static Walk trip(World w, BlockPos start, BlockPos goal, double reach, int limit, boolean talk) {
        Walk r = new Walk();
        Body b = new Body(w, start);
        List<BlockPos> path = null;
        int index = 0, searched = -100, progress = 0;
        for (r.ticks = 0; r.ticks < limit; r.ticks++) {
            BlockPos feet = new BlockPos(Math.floor(b.x), Math.floor(b.y), Math.floor(b.z));
            if (b.ground && Math.sqrt(feet.distanceSq(goal)) <= reach + 0.01) {
                r.arrived = true;
                return r;
            }
            boolean again = path == null || r.ticks - progress > 60
                    || Pathfinder.offRoute(w, feet, b.ground, path, index);
            if (again && r.ticks - searched >= 5) {
                BlockPos from = new BlockPos(feet.getX(), Pathfinder.groundLevel(w, feet), feet.getZ());
                path = Pathfinder.findPath(w, from, goal, reach, 60000, 3);
                index = 0;
                r.replans++;
                searched = progress = r.ticks;
            }
            if (path == null) {
                b.tick(0, false, false);
                continue;
            }
            int was = index;
            index = Pathfinder.consumeWaypoints(w, path, index, b.x, b.y, b.z);
            progress = index == was ? progress : r.ticks;
            if (index >= path.size()) {
                BlockPos end = path.get(path.size() - 1);
                double ex = end.getX() + 0.5 - b.x, ez = end.getZ() + 0.5 - b.z;
                if (ex * ex + ez * ez <= 0.35 * 0.35) {
                    b.tick(0, false, false);
                    continue;
                }
                index = path.size() - 1; // ticked off from a way off: walk it out
            }
            BlockPos t = Pathfinder.getLineOfSightTarget(w, feet, path, index, b.x, b.z);
            Pathfinder.Keys keys = Pathfinder.leapKeys(w, feet, path, index, b.x, b.y, b.z, b.yaw, b.ground);
            if (keys == null) {
                keys = Pathfinder.ladderKeys(w, feet, path, index, t, b.x, b.y, b.z, b.mx, b.mz, b.yaw, b.ground, b.hit);
            }
            if (talk && r.ticks < 400 && r.ticks % 4 == 0) {
                System.out.println(String.format("    %d  %.2f %.2f %.2f  step %d %d %d  %s", r.ticks, b.x, b.y, b.z, t.getX(), t.getY(), t.getZ(), keys == null ? "" : keys.yaw + (keys.forward ? " W" : "") + (keys.jump ? " jump" : "")));
            }
            if (keys != null) {
                b.yaw = keys.yaw;
                b.tick(keys.forward ? 1 : 0, keys.jump, keys.sprint);
                continue;
            }
            double want = Math.toDegrees(Math.atan2(t.getZ() + 0.5 - b.z, t.getX() + 0.5 - b.x)) - 90.0;
            float diff = net.minecraft.util.MathHelper.wrapAngleTo180_float((float) (want - b.yaw));
            b.yaw += Pathfinder.isLadder(w, feet) && !b.ground ? diff : Math.max(-18f, Math.min(18f, diff * 0.35f));
            boolean go = Math.abs(diff) < (b.walking ? 60f : 15f) || b.onLadder();
            b.walking = go;
            b.tick(go ? 1 : 0, go && b.ground && Pathfinder.hopStep(w, feet, t, b.x, b.y, b.z, b.mx, b.mz, b.hit), false);
        }
        return r;
    }

    /** Otto's mine as it stands on the server: ladders three wide up both ends, a rim at 65. */
    private static TestWorld hisMine(int topLayer) {
        TestWorld w = TestWorld.create();
        w.fill(-60, 40, -85, 0, 64, -60, TestWorld.stone());
        w.fill(-45, topLayer + 1, -73, -17, 64, -71, TestWorld.air());
        w.fill(-46, topLayer + 1, -73, -46, 64, -71, TestWorld.ladderOn(EnumFacing.WEST));
        w.fill(-16, topLayer + 1, -73, -16, 64, -71, TestWorld.ladderOn(EnumFacing.EAST));
        return w;
    }

    static void hisMineIsGotInAndOutOf() {
        System.out.println("The mine from the log, ladders three wide");
        BlockPos start = new BlockPos(-45, 64, -73);
        TestWorld full = hisMine(51);
        full.fill(-45, 40, -73, -17, 64, -71, TestWorld.stone()); // refilled while the bot was down there
        full.fill(-46, 52, -73, -46, 64, -71, TestWorld.ladderOn(EnumFacing.WEST));
        full.fill(-16, 52, -73, -16, 64, -71, TestWorld.ladderOn(EnumFacing.EAST));
        BlockPos bottom = new BlockPos(-46, 52, -71);
        Walk a = trip(full, bottom, start, 1.0, 1200, false);
        check("up the ladder and onto the mine, not left hanging", a.arrived, a.ticks + " ticks, planned " + a.replans + " (was for ever)");

        // Walls down both sides, so the shaft at the near end has to be crossed.
        full.fill(-60, 65, -74, 0, 68, -74, TestWorld.stone());
        full.fill(-60, 65, -70, 0, 68, -70, TestWorld.stone());
        Walk b = trip(full, new BlockPos(-13, 65, -71), start, 1.0, 1200, false);
        check("from outside, over the shaft at the far end", b.arrived, b.ticks + " ticks, planned " + b.replans + " (was for ever)");

        check("the shaft beside the mine counts as a hole, the mine and a step down do not",
                Pathfinder.footing(full, -46, -72, 65) == Pathfinder.HOLE && Pathfinder.footing(full, -45, -72, 65) == 65
                        && Pathfinder.footing(full, -45, -72, 66) == 65, "");
        check("sliding at the edge of it is noticed before the edge",
                Pathfinder.overEdge(full, -45.1, 65, -71.5, -0.2, 0)
                        && !Pathfinder.overEdge(full, -44.0, 65, -71.5, -0.2, 0)
                        && !Pathfinder.overEdge(full, -45.1, 65, -71.5, 0, 0), "");

        int trips = 0, stuck = 0, slow = 0, plans = 0;
        String first = "";
        for (int layer = 46; layer <= 63; layer++) {
            TestWorld w = hisMine(layer);
            for (int lane = -73; lane <= -71; lane++) {
                BlockPos[] spots = {new BlockPos(-49, 65, lane), new BlockPos(-13, 65, lane),
                        new BlockPos(-31, layer + 1, lane), new BlockPos(-46, layer + 1, lane), new BlockPos(-17, layer + 1, lane)};
                for (BlockPos from : spots) {
                    for (BlockPos to : spots) {
                        if (from == to) {
                            continue;
                        }
                        Walk t = trip(w, from, to, 1.0, 3000, false);
                        trips++;
                        plans += t.replans;
                        if (!t.arrived) {
                            stuck++;
                            first = first.isEmpty() ? "layer " + layer + " " + from + " to " + to : first;
                        } else if (t.ticks > 900) {
                            slow++;
                        }
                    }
                }
            }
        }
        check("every way in, out and across, at every depth", stuck == 0, trips + " trips, " + stuck + " stuck, " + slow + " slow, "
                + plans + " plans; " + first);
    }

    /** Uneven ground: hills a block at a time, with a pit or a pillar here and there. */
    static TestWorld hills(Random rng, int size) {
        TestWorld f = TestWorld.create();
        double a = rng.nextDouble() * 6, b = rng.nextDouble() * 6, fx = 0.12 + rng.nextDouble() * 0.25, fz = 0.12 + rng.nextDouble() * 0.25;
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                int h = 63 + (int) Math.round(2.4 * Math.sin(x * fx + a) + 2.4 * Math.cos(z * fz + b + x * 0.07));
                int r = rng.nextInt(100);
                h += r < 4 ? 3 : (r < 7 ? -6 : 0);
                f.fill(x, 50, z, x, h, z, TestWorld.stone());
            }
        }
        return f;
    }

    static BlockPos top(World f, int x, int z) {
        int y = 80;
        while (Pathfinder.passable(f, new BlockPos(x, y - 1, z)) && y > 40) y--;
        return new BlockPos(x, y, z);
    }

    // ---- the checks ----------------------------------------------------------

    /**
     * Rule 16. On 300 small random worlds full of cliffs, ladders, water and
     * hazards, the search must find a route exactly when one exists, never take
     * a step the slow rules forbid, and never pay more than the cheapest route.
     */
    static void searchMatchesTheRules() {
        System.out.println("Search against the written rules, 300 random worlds");
        Random rng = new Random(20261003L);
        int illegal = 0, missed = 0, phantom = 0, dearer = 0, routes = 0, unreachable = 0;
        String first = "";
        for (int n = 0; n < 300; n++) {
            TestWorld w = randomWorld(rng);
            BlockPos start = standable(w, rng), goal = standable(w, rng);
            if (start == null || goal == null || start.equals(goal)) {
                continue;
            }
            int fall = 3 + rng.nextInt(3);
            Double want = cheapest(w, start, fall).get(goal);
            List<BlockPos> got = Pathfinder.findPath(w, start, goal, 0.0, 1000000, fall);
            boolean arrived = got != null && got.get(got.size() - 1).equals(goal);
            if (got != null && firstIllegalStep(w, got, fall) >= 0) {
                illegal++;
                int i = firstIllegalStep(w, got, fall);
                first = first.isEmpty() ? "world " + n + " " + got.get(i - 1) + " -> " + got.get(i) : first;
            }
            if (want != null && !arrived) {
                missed++;
                first = first.isEmpty() ? "world " + n + " missed " + start + " -> " + goal : first;
            } else if (want == null && arrived) {
                phantom++;
            } else if (want != null && routeCost(w, got) > want + 1e-6) {
                dearer++;
                first = first.isEmpty() ? "world " + n + " paid " + routeCost(w, got) + " for " + want : first;
            }
            if (want != null) {
                routes++;
            } else {
                unreachable++;
            }
        }
        check("no step the rules forbid", illegal == 0, illegal + " routes with one; " + first);
        check("finds a route whenever one exists", missed == 0, routes + " reachable, " + missed + " missed");
        check("finds none when there is none", phantom == 0, unreachable + " unreachable");
        check("always the cheapest route", dearer == 0, dearer + " dearer; " + first);
    }

    private static TestWorld randomWorld(Random rng) {
        TestWorld w = TestWorld.create();
        int size = 12;
        w.fill(-2, 0, -2, size + 1, 4, size + 1, TestWorld.stone());
        w.fill(-2, 5, -2, size + 1, 24, -1, TestWorld.stone()); // walls all round, so the map is closed
        w.fill(-2, 5, size, size + 1, 24, size + 1, TestWorld.stone());
        w.fill(-2, 5, -2, -1, 24, size + 1, TestWorld.stone());
        w.fill(size, 5, -2, size + 1, 24, size + 1, TestWorld.stone());
        int[][] top = new int[size][size];
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                int h = 8 + rng.nextInt(2);
                int r = rng.nextInt(100);
                if (r < 14) {
                    h += 1 + rng.nextInt(4); // pillar or cliff
                } else if (r < 26) {
                    h -= 1 + rng.nextInt(4); // pit
                }
                top[x][z] = h;
                w.fill(x, 5, z, x, h, z, TestWorld.stone());
                int t = rng.nextInt(100);
                if (t < 5) {
                    w.set(x, h, z, Blocks.water.getDefaultState());
                    if (rng.nextBoolean()) {
                        w.set(x, h - 1, z, Blocks.water.getDefaultState());
                    }
                } else if (t < 8) {
                    w.set(x, h, z, Blocks.lava.getDefaultState());
                } else if (t < 10) {
                    w.set(x, h + 1, z, Blocks.web.getDefaultState());
                } else if (t < 12) {
                    w.set(x, h + 1, z, Blocks.cactus.getDefaultState());
                } else if (t < 15) {
                    w.set(x, h + 1, z, Blocks.carpet.getDefaultState());
                } else if (t < 18) {
                    w.set(x, h + 1, z, Blocks.oak_fence.getDefaultState());
                } else if (t < 21) {
                    w.set(x, h, z, Blocks.soul_sand.getDefaultState());
                } else if (t < 23) {
                    w.set(x, h + 3, z, TestWorld.stone()); // low ceiling
                } else if (t < 25) {
                    w.set(x, h + 1, z, Blocks.stone_slab.getDefaultState());
                }
            }
        }
        // Ladders up some of the cliff faces, a few of them starting a block off the ground.
        EnumFacing[] dirs = {EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.WEST};
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                for (EnumFacing d : dirs) {
                    int ox = x + d.getFrontOffsetX(), oz = z + d.getFrontOffsetZ();
                    if (ox < 0 || oz < 0 || ox >= size || oz >= size) {
                        continue;
                    }
                    if (top[ox][oz] - top[x][z] >= 2 && rng.nextInt(100) < 45) {
                        int from = top[x][z] + 1 + (rng.nextInt(5) == 0 ? 1 : 0);
                        for (int y = from; y <= top[ox][oz]; y++) {
                            if (w.getBlockState(new BlockPos(x, y, z)).getBlock() == Blocks.air) {
                                w.set(x, y, z, TestWorld.ladderOn(d));
                            }
                        }
                    }
                }
            }
        }
        return w;
    }

    private static BlockPos standable(TestWorld w, Random rng) {
        for (int tries = 0; tries < 200; tries++) {
            BlockPos p = new BlockPos(rng.nextInt(12), 4 + rng.nextInt(14), rng.nextInt(12));
            if (Pathfinder.canStand(w, p) && !Pathfinder.isLadder(w, p)) {
                return p;
            }
        }
        return null;
    }

    /** Rules 28 to 30, with a body that has weight: hills with pits and pillars in them. */
    static void hillsAreWalked() {
        System.out.println("Over the hills, 400 of them, with real falling and jumping");
        Random rng = new Random(4);
        int walks = 0, ticks = 0, lost = 0, fell = 0, replans = 0;
        for (int n = 0; n < 400; n++) {
            TestWorld f = hills(rng, 40);
            BlockPos a = top(f, rng.nextInt(40), 1), b = top(f, rng.nextInt(40), 38);
            List<BlockPos> p = Pathfinder.findPath(f, a, b, 0.0, 60000, 3);
            if (p == null || !p.get(p.size() - 1).equals(b)) {
                continue;
            }
            Walk w = stride(f, p);
            walks++;
            ticks += w.ticks;
            replans += w.replans;
            fell += w.fell ? 1 : 0;
            lost += w.arrived || w.fell ? 0 : 1;
        }
        check("every walk arrives", walks > 300 && lost == 0, walks + " walks, " + lost + " lost");
        check("at most one in a hundred ends in a pit", fell * 100 <= walks, fell + " falls (was 9)");
        check("nor stands still long enough to plan again", replans * 100 <= walks, replans + " times (was 55)");
        check("and the steps up do not stop it", ticks / walks <= 240, ticks / walks + " ticks a walk (was 263)");
    }

    /**
     * Rules 36 to 42, found by PathFuzz: random worlds of cliffs, ladders,
     * slabs, stairs, fences, panes and clutter, walked with PathWalker's keys
     * by a body that moves like 1.8.9. Every trip must arrive.
     */
    static void randomWalksArrive() {
        System.out.println("Random walks, 6 kinds of world, 40 of each");
        long began = System.currentTimeMillis();
        PathFuzz.Report r = PathFuzz.sweep(40, false);
        check("every random walk arrives", r.trips > 200 && r.failed() == 0,
                r.trips + " trips, " + r.stuck + " stuck, " + r.fell + " fell, " + r.timedOut + " slow, "
                        + (System.currentTimeMillis() - began) + " ms");
        PathFuzz.Trip forgets = PathFuzz.ghostDoor(false), learns = PathFuzz.ghostDoor(true);
        check("a doorway it cannot get through holds it for good without rule 42", !forgets.arrived, forgets.describe());
        check("and with it, it goes round", learns.arrived, learns.describe() + ", " + learns.stuckMoves + " stuck moves");
    }

    /** The drop list: what it may hold, and that a pickaxe never goes. */
    static void pickaxesAreKept() {
        System.out.println("The drop list");
        net.minecraft.item.Item[] picks = {net.minecraft.init.Items.wooden_pickaxe, net.minecraft.init.Items.stone_pickaxe,
                net.minecraft.init.Items.iron_pickaxe, net.minecraft.init.Items.golden_pickaxe,
                net.minecraft.init.Items.diamond_pickaxe};
        List<String> forced = new ArrayList<String>(java.util.Arrays.asList("minecraft:wooden_pickaxe",
                "minecraft:stone_pickaxe*", "minecraft:iron_pickaxe", "minecraft:golden_pickaxe", "minecraft:diamond_pickaxe"));
        boolean kept = true;
        for (net.minecraft.item.Item i : picks) {
            net.minecraft.item.ItemStack plain = new net.minecraft.item.ItemStack(i), used = new net.minecraft.item.ItemStack(i, 1, 20);
            net.minecraft.item.ItemStack named = new net.minecraft.item.ItemStack(i).setStackDisplayName("Hakke");
            for (net.minecraft.item.ItemStack s : java.util.Arrays.asList(plain, used, named)) {
                kept &= !DropList.wants(forced, s) && DropList.key(s) == null;
            }
        }
        check("no pickaxe is ever dropped, even written into the file by hand", kept, "");
        net.minecraft.item.ItemStack cobble = new net.minecraft.item.ItemStack(Blocks.cobblestone, 64);
        List<String> list = new ArrayList<String>();
        check("nothing is dropped that was not chosen", !DropList.wants(list, cobble), "");
        list.add(DropList.key(cobble));
        check("what was chosen is", DropList.wants(list, cobble), list.toString());
        check("and its neighbours are not", !DropList.wants(list, new net.minecraft.item.ItemStack(Blocks.stone)), "");
        net.minecraft.item.ItemStack lapis = new net.minecraft.item.ItemStack(net.minecraft.init.Items.dye, 3, 4);
        list.add(DropList.key(lapis));
        check("lapis, but no other dye", DropList.wants(list, lapis)
                && !DropList.wants(list, new net.minecraft.item.ItemStack(net.minecraft.init.Items.dye, 3, 1)), list.toString());
        net.minecraft.item.ItemStack named = new net.minecraft.item.ItemStack(Blocks.cobblestone).setStackDisplayName("Min sten");
        check("one with a name is kept until chosen itself", !DropList.wants(list, named), DropList.key(named));
        boolean shown = true;
        String bad = "";
        for (List<String> l : java.util.Arrays.asList(DropList.COMMON, DropList.DEFAULTS, BlockEsp.COMMON, BlockEsp.DEFAULTS)) {
            for (String e : l) {
                if (DropList.stackOf(e) == null) {
                    shown = false;
                    bad += e + " ";
                }
            }
        }
        check("everything offered in the windows exists", shown, bad);
        boolean found = true;
        for (String e : BlockEsp.COMMON) {
            if (BlockEsp.blocksOf(DropList.stackOf(e).getItem()).isEmpty()) {
                found = false;
                bad += e + " ";
            }
        }
        check("and every block to look for is a block", found, bad);
    }

    /** The updater must take this edition's own jar and no other. */
    static void updaterPicksTheRightJar() {
        System.out.println("The updater");
        check("the full jar is taken", AutoUpdater.isFullJar("cellescanner-4.19.0.jar"), "");
        check("Lite and sources are not", !AutoUpdater.isFullJar("cellescanner-lite-4.19.0.jar")
                && !AutoUpdater.isFullJar("cellescanner-4.19.0-sources.jar")
                && !AutoUpdater.isFullJar("massiveo-lite-4.19.0.jar"), "");
    }

    /** Settings written by an older version, saved and read again, and a file cut off half way. */
    static void settingsSurvive() {
        System.out.println("The settings file");
        try {
            java.io.File dir = java.nio.file.Files.createTempDirectory("celle").toFile();
            java.io.File f = new java.io.File(dir, "cellescanner.json");
            write(f, "{\"trashItems\":[\"Cobblestone\",\"Stenhakke\"],\"autoTrashEnabled\":true}");
            CelleConfig c = new CelleConfig(f);
            c.load();
            check("an old list is carried over, without its pickaxe", c.dropList.contains("minecraft:cobblestone")
                    && !c.dropList.toString().contains("pickaxe"), c.dropList.toString());
            c.dropList.clear();
            c.dropList.add("minecraft:dye:4");
            c.espChams = c.espTracers = c.espArrows = c.espArmor = true;
            c.blockEspEnabled = c.blockEspItems = c.blockEspTracers = true;
            c.blockEspLabels = false;
            c.blockEspRadius = 96;
            c.blockEspBlocks.clear();
            c.save();
            CelleConfig d = new CelleConfig(f);
            d.load();
            check("the choices come back as they were saved", d.dropList.equals(java.util.Arrays.asList("minecraft:dye:4"))
                    && d.espChams && d.espTracers && d.espArrows && d.espArmor && d.blockEspEnabled
                    && d.blockEspItems && d.blockEspTracers && !d.blockEspLabels && d.blockEspRadius == 96
                    && d.blockEspBlocks.isEmpty(), d.dropList.toString());
            d.dropList.clear();
            d.save();
            CelleConfig e = new CelleConfig(f);
            e.load();
            check("an emptied drop list stays empty", e.dropList.isEmpty(), e.dropList.toString());
            write(f, "{\"trashItems\":[\"mine");
            new CelleConfig(f).load();
            check("a file that cannot be read is put aside, not lost", new java.io.File(f.getPath() + ".broken").exists(), "");
        } catch (java.io.IOException e) {
            check("could write to a temporary folder", false, e.toString());
        }
    }

    private static void write(java.io.File f, String text) throws java.io.IOException {
        java.nio.file.Files.write(f.toPath(), text.getBytes("UTF-8"));
    }

    /** What walking a flat route came to. */
    private static final class Walk {
        boolean arrived, fell;
        int bumps, ticks, replans, leaps;
    }

    /**
     * Follow a flat route the way the three bots do: tick off waypoints, ask
     * for the steer target, take a step toward it. The player is a 0.6 wide box
     * that stops against solid blocks and falls when none of it is over a floor.
     */
    private static Walk walk(World w, List<BlockPos> path) {
        Walk r = new Walk();
        int y = path.get(0).getY();
        double x = path.get(0).getX() + 0.5, z = path.get(0).getZ() + 0.5;
        int index = 0;
        for (r.ticks = 0; r.ticks < 3000; r.ticks++) {
            index = Pathfinder.consumeWaypoints(w, path, index, x, y, z);
            if (index >= path.size()) {
                r.arrived = true;
                return r;
            }
            BlockPos feet = new BlockPos(Math.floor(x), y, Math.floor(z));
            BlockPos t = Pathfinder.getLineOfSightTarget(w, feet, path, index, x, z);
            double dx = t.getX() + 0.5 - x, dz = t.getZ() + 0.5 - z;
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1e-6) {
                continue;
            }
            double step = Math.min(0.2, len);
            double nx = x + dx / len * step, nz = z + dz / len * step;
            boolean bumped = false;
            if (boxFree(w, nx, y, z)) {
                x = nx;
            } else {
                bumped = true;
            }
            if (boxFree(w, x, y, nz)) {
                z = nz;
            } else {
                bumped = true;
            }
            if (bumped) {
                r.bumps++;
            }
            if (!boxSupported(w, x, y, z)) {
                r.fell = true;
                return r;
            }
        }
        return r;
    }

    private static boolean boxFree(World w, double x, int y, double z) {
        for (int cx = (int) Math.floor(x - 0.3); cx <= (int) Math.floor(x + 0.3); cx++) {
            for (int cz = (int) Math.floor(z - 0.3); cz <= (int) Math.floor(z + 0.3); cz++) {
                if (!Pathfinder.passable(w, new BlockPos(cx, y, cz))
                        || !Pathfinder.passable(w, new BlockPos(cx, y + 1, cz))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean boxSupported(World w, double x, int y, double z) {
        for (int cx = (int) Math.floor(x - 0.3); cx <= (int) Math.floor(x + 0.3); cx++) {
            for (int cz = (int) Math.floor(z - 0.3); cz <= (int) Math.floor(z + 0.3); cz++) {
                if (Pathfinder.canWalkOn(w, new BlockPos(cx, y - 1, cz))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Rule 17. A pit dead ahead: the route goes round it, and so must the walk.
     * The old sight line saw only air over the pit and steered straight across.
     */
    static void steeringStaysOutOfHoles() {
        System.out.println("Steering round a pit the route avoids");
        TestWorld w = TestWorld.create();
        w.fill(-3, 58, -3, 8, 63, 3, TestWorld.stone());
        w.fill(2, 59, 0, 2, 63, 0, TestWorld.air()); // five deep, at x=2 z=0
        BlockPos start = new BlockPos(0, 64, 0), goal = new BlockPos(4, 64, 0);
        List<BlockPos> path = Pathfinder.findPath(w, start, goal, 0.5, 6000, 3);
        check("route goes round the pit", path != null && !path.contains(new BlockPos(2, 64, 0)), "");
        check("no straight walk across it", !Pathfinder.clearWalk(w, 0.5, 0.5, 64, 4.5, 0.5), "");
        Walk r = walk(w, path);
        check("walk arrives without falling in", r.arrived && !r.fell, r.ticks + " ticks, fell=" + r.fell);

        // A whole field of pits: no walk across it may ever end at the bottom of one.
        Random rng = new Random(7L);
        int falls = 0, walks = 0;
        for (int n = 0; n < 60; n++) {
            TestWorld f = TestWorld.create();
            f.fill(-1, 56, -1, 16, 63, 16, TestWorld.stone());
            for (int i = 0; i < 30; i++) {
                int px = 1 + rng.nextInt(14), pz = 1 + rng.nextInt(14);
                f.fill(px, 58, pz, px, 63, pz, TestWorld.air());
            }
            BlockPos a = new BlockPos(0, 64, rng.nextInt(16)), b = new BlockPos(15, 64, rng.nextInt(16));
            if (!Pathfinder.canStand(f, a) || !Pathfinder.canStand(f, b)) {
                continue;
            }
            List<BlockPos> p = Pathfinder.findPath(f, a, b, 0.0, 20000, 3);
            if (p == null || !p.get(p.size() - 1).equals(b) || !flat(p)) {
                continue;
            }
            walks++;
            if (walk(f, p).fell) {
                falls++;
            }
        }
        check("60 fields of pits, never in one", falls == 0 && walks > 20, walks + " walks, " + falls + " falls");
    }

    private static boolean flat(List<BlockPos> path) {
        for (BlockPos p : path) {
            if (p.getY() != path.get(0).getY()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Rule 17. Round the end of a wall: the smoothed line used to graze the
     * corner block, so the player's box hit it and the bot hopped along it.
     */
    static void steeringLeavesCornersAlone() {
        System.out.println("Steering round a wall corner");
        TestWorld w = TestWorld.create();
        w.fill(-3, 63, -3, 8, 63, 8, TestWorld.stone());
        w.fill(1, 64, 1, 1, 66, 6, TestWorld.stone()); // wall along z at x=1
        BlockPos start = new BlockPos(0, 64, 3), goal = new BlockPos(3, 64, 3);
        List<BlockPos> path = Pathfinder.findPath(w, start, goal, 0.5, 6000, 3);
        Walk r = walk(w, path);
        check("walk arrives", r.arrived, r.ticks + " ticks");
        check("without touching the wall", r.bumps == 0, r.bumps + " ticks pressed against a block");

        // Rooms full of pillars: a route through them is walked without a single bump.
        Random rng = new Random(11L);
        int bumps = 0, walks = 0, stuck = 0;
        for (int n = 0; n < 60; n++) {
            TestWorld f = TestWorld.create();
            f.fill(-1, 63, -1, 16, 63, 16, TestWorld.stone());
            f.fill(-1, 64, -1, 16, 66, -1, TestWorld.stone());
            f.fill(-1, 64, 16, 16, 66, 16, TestWorld.stone());
            f.fill(-1, 64, -1, -1, 66, 16, TestWorld.stone());
            f.fill(16, 64, -1, 16, 66, 16, TestWorld.stone());
            for (int i = 0; i < 45; i++) {
                int px = rng.nextInt(16), pz = rng.nextInt(16);
                f.fill(px, 64, pz, px, 66, pz, TestWorld.stone());
            }
            BlockPos a = new BlockPos(0, 64, rng.nextInt(16)), b = new BlockPos(15, 64, rng.nextInt(16));
            if (!Pathfinder.canStand(f, a) || !Pathfinder.canStand(f, b)) {
                continue;
            }
            List<BlockPos> p = Pathfinder.findPath(f, a, b, 0.0, 20000, 3);
            if (p == null || !p.get(p.size() - 1).equals(b)) {
                continue;
            }
            walks++;
            Walk wr = walk(f, p);
            bumps += wr.bumps;
            if (!wr.arrived) {
                stuck++;
            }
        }
        check("60 rooms of pillars, every walk arrives", stuck == 0 && walks > 20, walks + " walks, " + stuck + " stuck");
        check("and none of them touches a pillar", bumps == 0, bumps + " bumps in all");
    }

    /** A corridor one block wide with eight right-angle turns: every turn a corner to clip. */
    private static TestWorld corridor() {
        TestWorld w = TestWorld.create();
        w.fill(96, 56, -660, 144, 63, -630, TestWorld.stone());
        int[][] legs = {{98, -645, 106, -645}, {106, -645, 106, -651}, {106, -651, 114, -651},
                {114, -651, 114, -639}, {114, -639, 122, -639}, {122, -639, 122, -651},
                {122, -651, 130, -651}, {130, -651, 130, -645}, {130, -645, 142, -645}};
        for (int[] l : legs) {
            w.fill(l[0], 61, l[1], l[2], 63, l[3], TestWorld.air());
        }
        return w;
    }

    static void corridorIsWalkedClean() {
        System.out.println("A corridor one block wide, eight turns");
        TestWorld w = corridor();
        List<BlockPos> path = Pathfinder.findPath(w, new BlockPos(98, 61, -645), new BlockPos(142, 61, -645),
                0.0, 20000, 3);
        Walk r = walk(w, path);
        check("walked end to end without touching a wall", r.arrived && r.bumps == 0,
                r.ticks + " ticks, " + r.bumps + " against a block");

        // Rule 23. Running at a corner: room to sprint far out, none close in, and
        // never room to jump when the landing would be past the turn.
        BlockPos corner = new BlockPos(106, 61, -645);
        check("room to sprint 6 blocks from a corner", Pathfinder.sprintRoom(corner, 100.5, -644.5, false), "");
        check("no room to start one 3 blocks from it", !Pathfinder.sprintRoom(corner, 103.5, -644.5, false), "");
        check("nor to keep one going 1.5 blocks from it", !Pathfinder.sprintRoom(corner, 105.0, -644.5, true), "");
        BlockPos feet = new BlockPos(100, 61, -645);
        check("no room to sprint-jump in a corridor one block wide: a hop drifts",
                !Pathfinder.hopRoom(w, feet, corner, 100.5, -644.5), "");
        check("but sliding along its wall the walk ahead still counts as clear",
                Pathfinder.clearWalk(w, 100.5, -644.3, 61, 105.5, -644.5), "");
        w.fill(98, 61, -646, 106, 63, -644, TestWorld.air()); // the first leg widened to three
        check("three wide, there is room 6 blocks from the corner", Pathfinder.hopRoom(w, feet, corner, 100.5, -644.5), "");
        check("and none 4 blocks from it", !Pathfinder.hopRoom(w, new BlockPos(102, 61, -645), corner, 102.5, -644.5), "");
        w.set(103, 63, -645, TestWorld.stone()); // a beam at head height for a jumper
        check("none under a low beam, though walking under it is fine",
                !Pathfinder.hopRoom(w, feet, corner, 100.5, -644.5)
                        && Pathfinder.clearWalk(w, 100.5, -644.5, 61, 106.5, -644.5), "");
    }

    /**
     * Rule 22. Mid-hop the feet are a cell above the route. Steering must keep
     * to the far waypoint it had, not fall back to one already behind.
     */
    static void steeringHoldsThroughAHop() {
        System.out.println("Steering in mid-air");
        TestWorld w = TestWorld.create();
        w.fill(-2, 63, -4, 14, 63, 4, TestWorld.stone());
        List<BlockPos> path = new ArrayList<BlockPos>();
        path.add(new BlockPos(0, 64, 0));
        path.add(new BlockPos(1, 64, -1)); // the route starts with a step to the side...
        for (int x = 2; x <= 12; x++) {
            path.add(new BlockPos(x, 64, -1));
        }
        // ...and the player has run on along its own line and is now in the air past waypoint 1.
        BlockPos onGround = Pathfinder.getLineOfSightTarget(w, new BlockPos(2, 64, 0), path, 1, 2.6, 0.5);
        BlockPos inAir = Pathfinder.getLineOfSightTarget(w, new BlockPos(2, 65, 0), path, 1, 2.6, 0.5);
        check("the same far target on the ground and in the air",
                onGround != null && onGround.equals(inAir) && inAir.getX() > 3,
                "ground " + onGround + ", air " + inAir);
        check("ground level under a hop is the floor's", Pathfinder.groundLevel(w, new BlockPos(2, 65, 0)) == 64, "");
    }

    /**
     * Rule 16. A search that cannot succeed runs its whole budget, and that is
     * the one that froze the game: it used to cost 1.24 million block lookups.
     */
    static void searchIsCheap() {
        System.out.println("Cost of a search that cannot reach its goal");
        TestWorld w = TestWorld.create();
        w.fill(-150, 63, -150, 150, 63, 150, TestWorld.stone());
        BlockPos start = new BlockPos(0, 64, 0), goal = new BlockPos(0, 90, 0); // in the sky
        double bestMs = Double.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            long t = System.nanoTime();
            w.lookups = 0;
            Pathfinder.findPath(w, start, goal, 2.0, 20000, 3);
            bestMs = Math.min(bestMs, (System.nanoTime() - t) / 1e6);
        }
        check("20000 nodes for under 150000 block lookups", w.lookups < 150000,
                w.lookups + " lookups, " + String.format("%.1f", bestMs) + " ms, "
                        + Pathfinder.lastExpanded + " nodes");
    }

    /**
     * A wall 380 long with one gap near its far end. On 20000 nodes the search
     * ran out before it found the gap, walked to the wall and stood there.
     */
    static void longWallIsWalkedAround() {
        System.out.println("A long wall with the gap far to the side");
        TestWorld w = TestWorld.create();
        w.fill(-200, 63, -200, 200, 63, 200, TestWorld.stone());
        w.fill(20, 64, -190, 20, 66, 190, TestWorld.stone());
        w.fill(20, 64, 170, 20, 66, 172, TestWorld.air());
        BlockPos start = new BlockPos(0, 64, 0), goal = new BlockPos(60, 64, 0);
        long t = System.nanoTime();
        List<BlockPos> path = Pathfinder.findPath(w, start, goal, 2.0, PathWalker.SEARCH_BUDGET, 3);
        double ms = (System.nanoTime() - t) / 1e6;
        boolean through = false;
        for (BlockPos p : path == null ? new ArrayList<BlockPos>() : path) {
            through |= p.getX() == 20 && p.getZ() >= 170 && p.getZ() <= 172;
        }
        check("route goes through the gap and reaches the goal",
                through && path.get(path.size() - 1).distanceSq(goal) <= 4.0,
                (path == null ? "no route" : path.size() + " waypoints") + ", " + Pathfinder.lastExpanded
                        + " nodes, " + String.format("%.0f", ms) + " ms");
    }

    /**
     * Rule 18. The goal is 300 blocks east in chunks that are not loaded. Due
     * east is a dead-end pocket; the way on is a corridor that leaves the loaded
     * world to the north-east. Nearest-point planning walks into the pocket.
     */
    static void farGoalHeadsForTheEdgeOfTheWorld() {
        System.out.println("A far goal beyond the loaded chunks");
        TestWorld w = TestWorld.create();
        w.fill(-40, 63, -40, 400, 63, 40, TestWorld.stone());
        w.fill(-40, 64, -40, 400, 68, 40, TestWorld.stone());    // solid rock...
        w.fill(-5, 64, -2, 30, 66, 2, TestWorld.air());          // ...a hall, with a pocket east to x=30
        w.fill(0, 64, -30, 2, 66, -2, TestWorld.air());          // a corridor north from the hall
        w.fill(0, 64, -30, 400, 66, -28, TestWorld.air());       // that turns east and runs on out of sight
        w.loadedOnly(-40, 63, -40, 40);
        BlockPos start = new BlockPos(1, 64, 0), goal = new BlockPos(300, 64, -29);
        w.lookups = 0;
        List<BlockPos> path = Pathfinder.findPath(w, start, goal, 2.0, 20000, 3);
        BlockPos end = path == null ? null : path.get(path.size() - 1);
        check("route ends at the edge of the loaded world, in the corridor",
                end != null && end.getX() >= 60 && end.getZ() <= -28,
                "ends " + end + ", " + Pathfinder.lastExpanded + " nodes");
        check("and stops searching once it has it", Pathfinder.lastExpanded < 2000,
                Pathfinder.lastExpanded + " nodes");

        // Goal loaded but walled off: rule 7, the nearest point, exactly as before.
        TestWorld c = TestWorld.create();
        c.fill(-20, 63, -20, 40, 63, 20, TestWorld.stone());
        c.fill(10, 64, -20, 10, 66, 20, TestWorld.stone());
        c.fill(-21, 64, -21, 41, 66, -21, TestWorld.stone());
        c.fill(-21, 64, 21, 41, 66, 21, TestWorld.stone());
        c.fill(-21, 64, -21, -21, 66, 21, TestWorld.stone());
        List<BlockPos> part = Pathfinder.findPath(c, new BlockPos(0, 64, 0), new BlockPos(20, 64, 0), 2.0, 20000, 3);
        check("a loaded goal behind a wall still gets the nearest point",
                part != null && part.get(part.size() - 1).equals(new BlockPos(9, 64, 0)),
                part == null ? "null" : "ends " + part.get(part.size() - 1));
        List<BlockPos> again = Pathfinder.findPath(c, new BlockPos(9, 64, 0), new BlockPos(20, 64, 0), 2.0, 20000, 3);
        check("and once there, nothing more to walk", again == null, "");
    }

    /** The default mine: box 34..55 x 42..60 x -685..-683, ladders up x=33, rim at feet level 61. */
    private static TestWorld mine(int topLayer) {
        TestWorld w = TestWorld.create();
        w.fill(10, 38, -700, 70, 60, -670, TestWorld.stone());
        w.fill(34, 42, -685, 55, 60, -683, Blocks.cobblestone.getDefaultState());
        w.fill(34, topLayer + 1, -685, 55, 60, -683, TestWorld.air());
        w.fill(33, 41, -685, 33, 60, -683, TestWorld.ladderOn(EnumFacing.WEST));
        return w;
    }

    /**
     * Rule 1. The 66 node floor-lock: a ladder has a thin box the full height
     * of the block, and unless it counts as passable the search can only get
     * on at the top rung, which from the bottom of a pit means never.
     */
    static void ladderIsBoardedAtTheBottom() {
        System.out.println("Out of a pit by its ladder");
        TestWorld w = TestWorld.create();
        w.fill(-6, 50, -6, 12, 63, 6, TestWorld.stone());
        w.fill(0, 54, -1, 6, 63, 1, TestWorld.air());                    // pit, feet level 54
        w.fill(0, 54, 0, 0, 63, 0, TestWorld.ladderOn(EnumFacing.WEST)); // ladder up its west wall
        BlockPos start = new BlockPos(5, 54, 0), goal = new BlockPos(-4, 64, 0);
        List<BlockPos> path = Pathfinder.findPath(w, start, goal, 0.5, 6000, 3);
        boolean bottomRung = path != null && path.contains(new BlockPos(0, 54, 0));
        check("route boards the ladder at its lowest rung and gets out",
                bottomRung && path.get(path.size() - 1).getY() == 64,
                path == null ? "no route" : path.size() + " waypoints");

        // The lowest rung hanging a block off the floor: a hop gets you on.
        w.set(0, 54, 0, TestWorld.air());
        List<BlockPos> hang = Pathfinder.findPath(w, start, goal, 0.5, 6000, 3);
        check("a ladder that starts a block up is hopped onto",
                hang != null && hang.contains(new BlockPos(0, 55, 0)) && hang.get(hang.size() - 1).getY() == 64, "");
    }

    /** What a click at {@code sign} from the middle of a cell lands on, aimed the way Auto Mine aims. */
    private static BlockPos clicked(World w, BlockPos stand, BlockPos sign, boolean atTheMiddle) {
        net.minecraft.util.Vec3 eye = new net.minecraft.util.Vec3(stand.getX() + 0.5, stand.getY() + 1.62, stand.getZ() + 0.5);
        net.minecraft.util.Vec3 at = atTheMiddle
                ? new net.minecraft.util.Vec3(sign.getX() + 0.5, sign.getY() + 0.5, sign.getZ() + 0.5)
                : SignFinder.aim(w, eye, sign);
        if (at == null) {
            return null;
        }
        // Through the two angles, as the game does it, and on to the full reach.
        double dx = at.xCoord - eye.xCoord, dy = at.yCoord - eye.yCoord, dz = at.zCoord - eye.zCoord;
        float yaw = (float) Math.toRadians((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
        float pitch = (float) Math.toRadians((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        double lx = -Math.sin(yaw) * Math.cos(pitch), ly = -Math.sin(pitch), lz = Math.cos(yaw) * Math.cos(pitch);
        net.minecraft.util.MovingObjectPosition hit = w.rayTraceBlocks(eye, eye.addVector(lx * 4.5, ly * 4.5, lz * 4.5),
                false, false, false);
        return hit == null ? null : hit.getBlockPos();
    }

    static void signsAreFoundAndClicked() {
        System.out.println("Signs");
        int tried = 0, missed = 0, oldMissed = 0, noSpot = 0, noWay = 0, wrong = 0;
        Random r = new Random(7);
        for (int n = 0; n < 400; n++) {
            EnumFacing front = EnumFacing.HORIZONTALS[n % 4];
            TestWorld w = TestWorld.create();
            w.fill(-12, 60, -12, 12, 60, 12, TestWorld.stone());
            // A wall through the middle with a way round the end, things in the way, and the sign on one side.
            EnumFacing along = front.rotateY();
            for (int i = -12; i <= 7; i++) {
                for (int y = 61; y <= 65; y++) {
                    w.set(along.getFrontOffsetX() * i, y, along.getFrontOffsetZ() * i, TestWorld.stone());
                }
            }
            BlockPos wall = new BlockPos(0, 62 + r.nextInt(2), 0), sign = wall.offset(front);
            for (int i = 0; i < 14; i++) {
                int x = r.nextInt(9) - 4, z = r.nextInt(9) - 4;
                if (Math.abs(x) + Math.abs(z) > 1) {
                    w.fill(x, 61, z, x, 61 + r.nextInt(3), z, TestWorld.stone());
                }
            }
            w.set(sign.getX(), sign.getY(), sign.getZ(), TestWorld.air());
            w.wallSign(sign, front, "\u00a71[Skraldespand]");
            // Marked on the sign, on the wall behind it, or a block to the side of it.
            BlockPos marked = n % 3 == 0 ? sign : n % 3 == 1 ? wall : wall.offset(along);
            wrong += sign.equals(SignFinder.find(w, marked, SignFinder.BIN)) ? 0 : 1;

            BlockPos start = new BlockPos(0, 61, 0).offset(n % 2 == 0 ? front : front.getOpposite(), 9);
            List<BlockPos> spots = SignFinder.spots(w, sign, start, new ArrayList<BlockPos>());
            if (spots.isEmpty()) {
                noSpot++;
                continue;
            }
            for (BlockPos c : spots) {
                tried++;
                missed += sign.equals(clicked(w, c, sign, false)) ? 0 : 1;
                oldMissed += sign.equals(clicked(w, c, sign, true)) ? 0 : 1;
            }
            boolean way = false;
            for (int i = 0; i < 5 && i < spots.size() && !way; i++) {
                way = trip(w, start, spots.get(i), 0.5, 600, false).arrived;
            }
            noWay += way ? 0 : 1;
        }
        check("the sign is found, also when the wall was marked", wrong == 0, wrong + " of 400 wrong");
        check("every place to stand can click it", missed == 0 && tried > 2000,
                missed + " of " + tried + " miss, " + oldMissed + " did when aimed at the middle of the block");
        check("there is a place to stand, and a way to it round the wall", noSpot + noWay <= 12,
                noSpot + " boxed in, " + noWay + " not reached, of 400");

        // Two signs beside each other, and a plain block marked between them.
        TestWorld w = TestWorld.create();
        w.fill(-5, 60, -5, 5, 60, 5, TestWorld.stone()).fill(-5, 61, 0, 5, 64, 0, TestWorld.stone());
        w.wallSign(new BlockPos(0, 62, 1), EnumFacing.SOUTH, "Regler").wallSign(new BlockPos(2, 62, 1), EnumFacing.SOUTH, "K\u00f8b Hakke");
        check("the one that says what it should is chosen",
                new BlockPos(2, 62, 1).equals(SignFinder.find(w, new BlockPos(1, 62, 0), SignFinder.SHOP)), "");
        check("but a sign that was marked itself is taken at its word",
                new BlockPos(0, 62, 1).equals(SignFinder.find(w, new BlockPos(0, 62, 1), SignFinder.SHOP)), "");
    }

    /** Holds W for a second and lets go for two, at this many frames a second. */
    static double[] flown(int fps, double side, int glide) {
        FreecamFlight f = new FreecamFlight();
        double x = 0, z = 0, top = 0;
        for (int i = 0; i < fps * 3; i++) {
            boolean held = i < fps;
            f.step(held ? 1 : 0, held ? side : 0, 0, 0f, 0f, true, 1.5, glide, 1.0 / fps);
            x += f.dx;
            z += f.dz;
            top = Math.max(top, Math.sqrt(f.vx * f.vx + f.vz * f.vz));
        }
        return new double[] {x, z, top, Math.abs(f.vx) + Math.abs(f.vz)};
    }

    static void freecamFlies() {
        System.out.println("Freecam");
        boolean same = true, stops = true;
        for (int glide = 0; glide < 3; glide++) {
            double[] slow = flown(20, 0, glide), fast = flown(240, 0, glide);
            same &= Math.abs(slow[1] - fast[1]) < 0.05 && Math.abs(slow[1] - 10.5) < 0.1;
            stops &= fast[3] == 0;
        }
        check("20 and 240 frames a second fly equally far", same, "");
        check("it comes to a full stop", stops, "");
        check("two keys are not faster than one", Math.abs(flown(60, 1, 1)[2] - flown(60, 0, 1)[2]) < 0.01, "");
        FreecamFlight f = new FreecamFlight();
        f.step(1, 0, 0, 0f, 60f, false, 1, 0, 1);
        boolean level = f.dy == 0 && Math.abs(f.dz - 7) < 1e-6;
        f.step(1, 0, 0, 0f, 60f, true, 1, 0, 1);
        check("forwards stays level, or follows the look", level && f.dy < -6 && Math.abs(f.dz - 3.5) < 1e-6, "");
        // The hardest knockback and a free fall at full speed (3.92 a tick) are not teleports.
        check("a blow or a fall keeps the camera out, a teleport does not", !Freecam.teleported(2, 1, 2)
                && !Freecam.teleported(0.5, -3.92, 0) && Freecam.teleported(0, 0, 30), "");
        CelleConfig c = new CelleConfig(new java.io.File("build/no-such.cfg"));
        c.playerInfoBubble = true;
        boolean bubble = PlayerInfo.bubbleOnly(c);
        c.toastsEnabled = false;
        check("only a bubble, but never nothing at all", bubble && !PlayerInfo.bubbleOnly(c), "");
    }

    static void ownCellerAndProfiles() {
        System.out.println("Own celler, profiles, logger");
        java.util.Map<String, Integer> told = new java.util.HashMap<String, Integer>();
        long h = MyCelleWatch.HOUR;
        boolean quiet = MyCelleWatch.check("B12", 30 * h, told) == null;
        String day = MyCelleWatch.check("B12", 23 * h + 40 * 60000L, told);
        boolean once = MyCelleWatch.check("B12", 22 * h, told) == null;
        String three = MyCelleWatch.check("B12", 2 * h + 30 * 60000L, told);
        boolean again = MyCelleWatch.check("B12", 2 * h, told) == null;
        boolean paid = MyCelleWatch.check("B12", 7 * 24 * h, told) == null && !told.containsKey("b12");
        String next = MyCelleWatch.check("B12", 20 * h, told);
        check("your own celle: said a day before and three hours before, once each", quiet && "~24h".equals(day) && once
                && "~2h 30m".equals(three) && again && paid && next != null, day + " " + three + " " + next);

        java.io.File dir = new java.io.File("profiles-test");
        dir.mkdirs();
        CelleConfig cfg = new CelleConfig(new java.io.File(dir, "c.json"));
        cfg.espAddonEnabled = true;
        cfg.aimAssistStrength = 40;
        cfg.autoMineEnabled = false;
        cfg.myCelleIds.add("B1");
        com.google.gson.JsonObject pvp = Profiles.take(cfg);
        cfg.espAddonEnabled = false;
        cfg.aimAssistStrength = 10;
        cfg.autoMineEnabled = true;
        cfg.myCelleIds.add("B2");
        Profiles.put(cfg, pvp);
        check("a profile puts the settings back, not the lists or the bots", cfg.espAddonEnabled && cfg.aimAssistStrength == 40
                && cfg.autoMineEnabled && cfg.myCelleIds.size() == 2 && !pvp.has("autoMineEnabled") && !pvp.has("hudX")
                && !pvp.has("myCelleIds"), "" + pvp.entrySet().size());
        check("how long somebody was gone", PlayerLogger.since(4 * 60000L).equals("4m") && PlayerLogger.since(80 * 60000L).equals("1t 20m"), "");
    }

    static void staffKeepsItself() {
        System.out.println("Staff");
        long now = 1797000000000L, day = 86400000L;
        java.util.Map<String, String> start = new java.util.LinkedHashMap<String, String>();
        start.put("KnockbackKnud", "A Vagt");
        start.put("Vagt", "");
        start.put("Slyqnn", "Officer");
        StaffList l = new StaffList();
        java.io.File f = new java.io.File("staff-test.json");
        f.delete();
        l.load(f, start);
        check("a rank is not a name", l.size() == 2, "");
        String n = l.heard("§8§7§8§8§7§8§8[§73§8]§8[§aA Vagt§8]§a§8[§3Titan§8]§3§a§3 Y4ungG§f: Hej igen chat", now);
        check("a new vagt is found when they talk", "Y4ungG er ny på listen (A Vagt)".equals(n) && l.contains("y4ungg"), n);
        check("two ranks", "A Vagt, Mod".equals(StaffList.rankIn("§8[§711§8]§8[§aA Vagt§8]§a§8[§9Mod§8]§9§a§9")), "");
        l.heard("§8[§7Mod§8]§8[§71§8]§8§7§8§8[§9B§8]§7§7 Svindler§f: hej", now);
        l.heard("§8[§7*Bagud§8]§8[§725§8]§8§7§8§8[§eB+§8]§7§7 Benito692§f: §8[§aA Vagt§8] Falsk§f: hej", now);
        check("a gang called Mod is not staff, nor is what somebody writes", l.size() == 3 && !l.contains("Falsk"), "" + l.size());
        l.heard("§8§7§8§8§7§8§8§7§8§8[§9B§8]§7§7 KnockbackKnud§f: hej", now);
        check("a vagt in A may be a prisoner in B", l.contains("KnockbackKnud"), "");
        n = l.heard("§8§7§8§8§7§8§8§7§8§8[§2A§8]§7§7 KnockbackKnud§f: hej", now);
        check("but a prisoner in A has stopped", "KnockbackKnud er ikke staff mere".equals(n) && !l.contains("KnockbackKnud"), n);
        l.remove("Y4ungG");
        l.heard("§8§7§8§8§7§8§8[§73§8]§8[§aA Vagt§8]§a§a Y4ungG§f: hej", now + 1);
        l.add("Egen_En");
        l.heard("§8§7§8§8§7§8§8§7§8§8[§2A§8]§7§7 Egen_En§f: hej", now + 1);
        check("what you took off stays off, what you put on stays on", !l.contains("Y4ungG") && l.contains("egen_en"), "");
        l.save();
        StaffList again = new StaffList();
        check("and it is kept", again.load(f, start) && again.contains("Egen_En") && !again.contains("Y4ungG")
                && again.gone().size() == 2, "" + again.gone());
        int read = again.readPage("Menu\nVagter\nVagterne, der holder orden i fængslet.\nOfficere\n2\nElChapoAKA\nOfficer\nGyymmr\nOfficer\n"
                + "A Vagter\n3\nOGSword\n\nA Vagt\nJuhll\nA Vagt\nBlebman\nA Vagt\n", now + day);
        check("the copied page puts new ones on and takes old ones off", read == 5 && again.contains("OGSword")
                && !again.contains("Slyqnn") && again.contains("Egen_En"), "" + read);
        check("something else on the clipboard does nothing", again.readPage("hej\nMod\n", now) == 0 && again.contains("OGSword"), "");
        String logs = System.getenv("STAFF_LOGS");
        if (logs != null) {
            StaffList real = new StaffList();
            java.util.Map<String, String> old = new java.util.LinkedHashMap<String, String>();
            old.put("badensoe", "A Vagt");
            old.put("KnockbackKnud", "A Vagt");
            old.put("Oliber1337", "A Vagt");
            real.load(new java.io.File("staff-logs.json"), old);
            long began = System.currentTimeMillis();
            real.readLogs(new java.io.File(logs), began);
            System.out.println("  logs  " + (System.currentTimeMillis() - began) + " ms");
            for (String s : real.names()) {
                System.out.println("        " + s + ": " + real.note(s, began));
            }
            System.out.println("        gone " + real.gone());
        }
    }

    static void signsAreRead() {
        System.out.println("Celle signs");
        CelleScanner.Read a = CelleScanner.parse("SOLGT!", "InfoPrisen", "b1663", "Tilbage: 7d 21t");
        check("an owner called InfoPrisen is still an owner", a.status == CelleStatus.SOLGT && a.remaining == 7 * 86400 + 21 * 3600
                && a.owner.equals("InfoPrisen") && a.key.equals("b1663"), "");
        check("a free celle", CelleScanner.parse("TIL SALG!", "C61", "5000 kr", "").status == CelleStatus.TIL_SALG, "");
        check("shops and boards are not celler", CelleScanner.parse("TIL SALG", "64 Jern", "500 kr", "").status == null
                && CelleScanner.parse("SOLGT", "Bo", "Hus", "i dag").status == null
                && CelleScanner.parse("INFO", "LEDIG", "C61", "").status == null, "");
    }

    static Celle celle(long said, long anchor, boolean sure) {
        Celle c = new Celle(new BlockPos(1, 2, 3));
        c.status = CelleStatus.SOLGT;
        c.celleId = "B1";
        c.remainingSeconds = said;
        c.valueUpdatedAt = anchor;
        c.timerConfirmed = sure;
        c.least = said;
        c.most = said;
        c.celleId = "b1";
        return c;
    }

    static void celleTimesAreTrue() {
        System.out.println("Celle times");
        long now = System.currentTimeMillis(), step = CelleGrid.periodMs(), hour = 3600000L;
        CelleGrid.forgetSteps();

        // b111 as it stood in Otto's file: 197 hours on the sign, read 129 days ago and again today.
        Celle old = celle(197 * 3600, now - 3102 * hour, true);
        old.read(197 * 3600, false, false, now, Celle.LATE_MS);
        old.lastSeen = now;
        check("an old note does not decide what a sign says today", !old.timerConfirmed && !old.toTheMinute()
                && old.soonest() - now > 196 * hour && old.latest() - now < 198 * hour, "" + (old.freeAt() - now) / hour);

        Celle away = celle(10 * 1200, now - 3 * step - 20000, true);
        away.read(7 * 1200, false, false, now, Celle.LATE_MS);
        check("three steps while away: still exact", away.timerConfirmed && now - away.valueUpdatedAt == 20000, "");
        Celle seen = celle(5 * 1200, now - 400000, false);
        seen.read(4 * 1200, true, false, now, Celle.LATE_MS);
        Celle other = celle(0, 0, false);
        other.read(8 * 1200, false, false, now + 60000, Celle.LATE_MS);
        check("one sign seen to step sets the clock for the rest", seen.timerConfirmed && other.valueUpdatedAt == now
                && other.toTheMinute(), "");
        Celle bought = celle(3 * 1200, now - 300000, true);
        bought.read(3 * 1200 + 604800 - 3600, true, false, now, Celle.LATE_MS);
        check("a week more: the same step, and the minutes are not known", bought.valueUpdatedAt == now - 300000
                && bought.timerConfirmed && !bought.toTheMinute(), "");
        bought = celle(3 * 1200 + 1200, now - 300000, true);
        bought.read(604800 + 3600, true, false, now, Celle.LATE_MS);
        check("but when it is whole days more, they are", bought.toTheMinute() && bought.least == 604800 + 4800, "" + bought.least);
        Celle hourly = celle(30 * 3600, now - 400000, false);
        hourly.read(29 * 3600, true, false, now, Celle.LATE_MS);
        check("30t becomes 29t: there are 29 hours and 40 minutes left", hourly.timerConfirmed && hourly.least == 29 * 3600 + 2400
                && hourly.toTheMinute(), "" + hourly.least);
        CelleGrid.forgetSteps();

        // As the server wrote it on 12 December: 18 hours at 20:36, and the sign said 14t 20m at 00:13.
        long clicked = 1797104182000L, later = 1797117211341L;
        CelleTold t = new CelleTold();
        t.line("------------={ B299 }=------------", clicked);
        t.line("Ejer: Bo", clicked);
        long left = t.line("Tid: 18 timer, 0 minutter", clicked);
        Celle b299 = celle(0, 0, false);
        b299.celleId = t.id();
        b299.told(left, clicked);
        b299.read(51600, false, false, later, Celle.LATE_MS);
        check("what the server said at 20:36 fits the sign at 00:13", left == 64800 && b299.toTheMinute() && b299.least == 51600
                && CelleGrid.clockStep(later) - CelleGrid.clockStep(clicked) == 11 * 1200000L, left + " " + b299.least);
        check("nobody can write it in the chat", new CelleTold().line("[A] Bo: Tid: 1 dage", now) == -1
                && CelleTold.seconds("Tid: 9 dage, 14 timer, 20 minutter") == 829200, "");
        likeTheServer();
        CelleGrid.forgetSteps();

        Celle run = celle(1200, now - step - 1000, true);
        run.lastSeen = now - 60000;
        check("run out while away: off the list", !CelleScanner.listed(run, now, 0, 51, false, false), "");
        run.lastSeen = now;
        check("run out in sight: the sign decides, and it does not say 0", CelleScanner.listed(run, now, 0, 51, false, false)
                && CelleHud.time(run, now).equals("Hvert øjeblik"), CelleHud.time(run, now));
        Celle free = celle(0, now, true);
        free.status = CelleStatus.TIL_SALG;
        free.lastSeen = now - 30000;
        boolean soon = CelleScanner.listed(free, now, 5, 51, false, false);
        free.lastSeen = now - 130000;
        check("a free celle out of sight goes after two minutes", soon && !CelleScanner.listed(free, now, 5, 51, false, false), "");
        Celle far = celle(90 * 3600, now, true);
        far.lastSeen = now;
        check("a celle you follow is listed whatever the hours", CelleScanner.listed(far, now, 0, 51, true, true)
                && !CelleScanner.listed(far, now, 0, 51, true, false), "");
        // In the middle of a twenty minutes: a click just after a step cannot tell
        // whether the step has come yet, and rightly says so. That is not this check.
        long mid = CelleGrid.clockStep(now) + 600000L;
        Celle kept = celle(0, 0, false);
        kept.lastSeen = mid;
        kept.read(30 * 3600, false, false, mid, Celle.LATE_MS);
        String vague = CelleHud.time(kept, mid);
        kept.told(30 * 3600 + 1200, mid);
        String clear = CelleHud.time(kept, mid);
        check("30t on the sign is not written with minutes, and after a click it is", vague.equals("~31h") || vague.equals("~30h") ? clear.startsWith("~30h ") || clear.startsWith("~29h ") : false, vague + " | " + clear);
        check("and the clock says the same", CelleHud.clock(kept, mid).matches("[a-zæøå]{3} \\d\\d:(0|1|2|3|4|5)\\d"), CelleHud.clock(kept, mid));
        check("the block of a celle", CellePositions.blockOf("bpre104").equals("BPRE") && CellePositions.blockOf("B12").equals("B"), "");
        fromTheFile();
        forgetting();
    }

    /** Otto's own file, when it is there: written before any of this was kept. */
    static void fromTheFile() {
        String dir = System.getenv("CELLE_FILE");
        if (dir == null) {
            return;
        }
        CellePositions.init(new java.io.File(dir));
        int sold = 0, known = 0, minute = 0;
        long newest = 0;
        for (CellePositions.Entry e : CellePositions.snapshot().values()) {
            newest = Math.max(newest, e.lastSeen);
        }
        List<Celle> all = new ArrayList<Celle>();
        for (CellePositions.Entry e : CellePositions.snapshot().values()) {
            if (e.free) {
                continue;
            }
            Celle c = new Celle(new BlockPos(e.x, e.y, e.z));
            c.restore(e);
            sold++;
            known += c.known(System.currentTimeMillis()) ? 1 : 0;
            minute += c.toTheMinute() ? 1 : 0;
            all.add(c);
        }
        java.util.Collections.sort(all, (a, b) -> Long.compare(a.freeAt(), b.freeAt()));
        System.out.println("        file: " + sold + " sold, " + known + " still to come, " + minute + " to the minute, blocks " + CellePositions.blocks());
        for (Celle c : all.subList(0, Math.min(25, all.size()))) {
            System.out.println("        " + c.celleId + " sign " + c.remainingSeconds / 3600.0 + "  " + CelleHud.time(c, newest) + "  kl. " + CelleHud.clock(c, newest));
        }
    }

    /** A server with its own rhythm, owners that pay, and somebody who walks in and out of sight for a year. */
    static void likeTheServer() {
        java.util.Random rng = new java.util.Random(11);
        long start = 1785700000000L, outside = 0, reads = 0, minute = 0, exact = 0, worst = 0, unclear = 0;
        CelleGrid.forgetSteps();
        String first = "";
        for (int run = 0; run < 60; run++) {
            CelleGrid.forgetSteps();
            long t = start + run * 1234567L, left = (1 + rng.nextInt(1000)) * 1200L;
            long day = -1, next = 0, late = rng.nextInt(12000);
            boolean free = false, sight = false, was = false;
            long until = t;
            Celle c = null;
            long pace = 1200000 + rng.nextInt(300), end = t + 6 * 86400000L;
            while (t < end) {
                if (t / 86400000L != day) { // started again in the night
                    day = t / 86400000L;
                    next = t - t % 1200000L + 690000 + rng.nextInt(86000) + late;
                    next += next <= t ? 1200000L : 0;
                }
                if (t >= until) {
                    sight = !sight;
                    was = false;
                    until = t + (sight ? 20000 + (long) (rng.nextDouble() * 5400000L) : 60000 + (long) (Math.pow(rng.nextDouble(), 3) * 72000000L));
                }
                t += sight ? 1000 : Math.max(1000, Math.min(20000, until - t));
                if (t >= next) {
                    next += pace;
                    if (!free) {
                        left -= 1200;
                        free = left <= 0;
                    }
                }
                if (free ? rng.nextInt(600) == 0 : rng.nextInt(40000) == 0) {
                    left = (free ? 0 : left) + (1 + rng.nextInt(7)) * 86400L;
                    free = false;
                }
                if (!sight) {
                    continue;
                }
                if (c == null) {
                    c = new Celle(new BlockPos(1, 2, 3));
                    c.celleId = "b1";
                }
                boolean wasFree = c.status == CelleStatus.TIL_SALG;
                c.status = free ? CelleStatus.TIL_SALG : CelleStatus.SOLGT;
                c.lastSeen = t;
                c.read(free ? 0 : left >= 86400 ? left - left % 3600 : left, was, wasFree, t, Celle.LATE_MS);
                was = true;
                if (!free && rng.nextInt(5000) == 0) {
                    c.told(left, t);
                }
                if (!free) {
                    long steps = left / 1200, at = next + (steps - 1) * pace;
                    long off = Math.max(c.soonest() - at, at - c.latest());
                    reads++;
                    minute += c.toTheMinute() ? 1 : 0;
                    exact += c.toTheMinute() && c.timerConfirmed ? 1 : 0;
                    unclear += c.toTheMinute() ? 0 : 1;
                    if (off > c.offMs + 16000 + steps * 350) {
                        outside++;
                        if (first.isEmpty()) {
                            first = "run " + run + " left " + left + " least " + c.least + " most " + c.most + " off " + off + " offMs " + c.offMs
                                    + " sure " + c.timerConfirmed + " into step " + (pace - next + t) / 1000;
                        }
                    } else if (c.toTheMinute()) {
                        worst = Math.max(worst, off);
                    }
                }
            }
        }
        check("a year of walking in and out: what it says holds", outside * 1000 < reads, outside + " of " + reads + " wrong. " + first);
        System.out.println("        known to the minute " + 100 * minute / reads + "%, to the second " + 100 * exact / reads + "%");
    }

    static void forgetting() {
        try {
            java.io.File dir = java.nio.file.Files.createTempDirectory("celler").toFile();
            java.io.File file = new java.io.File(dir, "cellescanner_positions.json");
            CellePositions.init(dir);
            Celle c = celle(3600, System.currentTimeMillis(), true);
            CellePositions.record("b1", "B1", c.position, 0, c);
            CellePositions.save();
            for (int i = 0; i < 100 && !file.exists(); i++) {
                Thread.sleep(20);
            }
            boolean kept = new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").contains("b1");
            int n = CellePositions.forget();
            String left = "b1";
            for (int i = 0; i < 100 && left.contains("b1"); i++) {
                Thread.sleep(20);
                left = new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8");
            }
            check("forgetting empties the memory and the file", kept && n == 1 && left.equals("{}")
                    && CellePositions.get("B1") == null && CellePositions.recentIds(12).isEmpty(), left);
        } catch (Exception e) {
            check("forgetting empties the memory and the file", false, "" + e);
        }
    }

    static void bubblesInsteadOfChat() {
        System.out.println("Bubbles");
        Bubbles.Message staff = Bubbles.read("§c[Auto Mine] Staff tæt på: Bo"), on = Bubbles.read("§b[Massiveo's addons] §rESP er nu til.");
        Bubbles.Message full = Bubbles.read("§eAuto Mine: tasken er fuld af jern - slukket."), late = Bubbles.read("§b[Massiveo's addons] §r§cIngen vej.");
        check("a chat line becomes a title, a text and a warning",
                staff.warn && staff.title.equals("Auto Mine") && staff.text.equals("Staff tæt på: Bo")
                        && !on.warn && on.title.equals("Freaky Addons") && on.text.equals("ESP er nu til.")
                        && !full.warn && full.title.equals("Auto Mine") && full.text.startsWith("Tasken") && late.warn, "");
        Bubbles b = new Bubbles();
        for (int i = 0; i < 5; i++) {
            b.say("§b[Massiveo's addons] §rAuto Mine: " + (i % 2 == 0 ? "til" : "fra"), 1000 + i * 300);
        }
        check("switching on and off five times is one bubble", b.texts(2300).toString().equals("[Auto Mine | Til]"), b.texts(2300).toString());
        b.say("§cAuto Mine: kunne ikke købe en ny hakke - slukket.", 9000);
        b.say("§c[Auto Mine] Skiltet ved 1 2 3 svarer ikke.", 9001);
        check("what went wrong and why are in the same bubble", b.texts(9100).size() == 1
                && b.texts(9100).get(0).endsWith("svarer ikke."), b.texts(9100).toString());
        b.say("[Auto Mine] Noget helt andet.", 12000);
        check("a warning is not written over by the next message", b.texts(12001).size() == 2, b.texts(12001).toString());
    }

    /** A canvas that only measures: 6 pixels a letter, as the game's font roughly is. */
    static final class Measure implements HubCanvas {
        public void image(Img i, float fromX, float fromY, float fromW, float fromH, int x, int y, int w, int h, int argb) { }
        public void rect(int x, int y, int w, int h, int argb) { }
        public void text(String s, int x, int y, int argb) { }
        public void shadow(String s, int x, int y, int argb) { }
        public void scaled(float x, float y, float k, Runnable drawing) { drawing.run(); }
        public int textWidth(String s) { return 6 * s.length(); }
        public void turned(float x, float y, float degrees, Runnable drawing) { drawing.run(); }
        public void fade(float k) { }
        public void clip(int x, int y, int w, int h) { }
        public void unclip() { }
    }

    static void heartsLikeTheGame() {
        System.out.println("Hearts");
        check("full health is ten full hearts", java.util.Arrays.toString(Hearts.layout(20, 20, 0, 0))
                .equals("[1, 1, 1, 1, 1, 1, 1, 1, 1, 1]"), "");
        int[] h = Hearts.layout(13, 20, 0, 0);
        check("13 is six and a half", h[5] == Hearts.FULL && h[6] == Hearts.HALF && h[7] == Hearts.EMPTY,
                java.util.Arrays.toString(h));
        int[] lost = Hearts.layout(13, 20, 0, 4);
        check("what was just lost is white", lost[6] == Hearts.HALF && lost[7] == Hearts.LOST_FULL
                && lost[8] == Hearts.LOST_HALF && lost[9] == Hearts.EMPTY, java.util.Arrays.toString(lost));
        int[] gold = Hearts.layout(20, 20, 5, 0);
        check("absorption comes after, in gold", gold.length == 13 && gold[10] == Hearts.GOLD
                && gold[12] == Hearts.GOLD_HALF, java.util.Arrays.toString(gold));
        check("a sliver of health is still half a heart", Hearts.layout(0.3f, 20, 0, 0)[0] == Hearts.HALF, "");
        check("the number reads in hearts", Hearts.amount(17).equals("8.5\u2764") && Hearts.amount(20).equals("10\u2764"),
                Hearts.amount(17));
    }

    static void bubbleOpensOnClick() {
        System.out.println("Bubble opens on a click");
        Bubbles b = new Bubbles();
        java.util.List<String> few = java.util.Arrays.asList("Bo har add til 9 celler:", "C1", "C2", "C3", "C4", "og 5 mere.");
        java.util.List<String> all = new java.util.ArrayList<String>();
        for (int i = 1; i <= 9; i++) {
            all.add("C" + i + " hos Bo (Cellegang #" + i + ")");
        }
        b.show("Spiller Info", few, false, null, all, 1000);
        b.say("ESP er nu til.", 1001);
        Measure m = new Measure();
        b.clickable(true);
        for (long t = 1000; t <= 1600; t += 50) {
            b.draw(m, 640, 360, 350, t);
        }
        String before = b.texts(1600).toString();
        check("a click beside the bubbles does nothing", !b.click(10, 10, 1600), "");
        // The info bubble is the upper one: the lowest ends at 350, so it is above the ESP one.
        boolean hit = false;
        for (int y = 60; y < 350 && !hit; y += 2) {
            hit = b.click(600, y, 1600) && b.texts(1600).toString().equals(before);
            if (hit) {
                for (long t = 1650; t <= 2000; t += 50) {
                    b.draw(m, 640, 360, 350, t);
                }
            }
        }
        check("a click on it opens it", hit, before);
        check("and it stays up to be read", b.texts(25000).size() == 1, b.texts(25000).toString());
        Bubbles plain = new Bubbles();
        plain.say("ESP er nu til.", 1000);
        plain.clickable(true);
        for (long t = 1000; t <= 1600; t += 50) {
            plain.draw(m, 640, 360, 350, t);
        }
        boolean took = false;
        for (int y = 250; y < 350; y++) {
            took |= plain.click(600, y, 1600);
        }
        check("a bubble with nothing more takes no click", !took, "");
    }

    static void playerInfoIsOneBubble() {
        System.out.println("Player Info");
        // As the server wrote it on 4 August and 12 December.
        String[] answer = {"[FVcells] Celler spilleren har add til", "------------={ C61 }=------------", "Lokation: Cellegang #1",
                "Ejer: kevin12", "------------={ c1348 }=------------", "Lokation: Midteportalen til venstre", "Ejer: Asjiff"};
        FindReply r = new FindReply();
        boolean all = !r.line("[*Cash][20][A] Ditlev: soger bud på apre396 msg");
        for (String s : answer) {
            all &= r.line(s);
        }
        all &= !r.line("[*Cash][20][A] Ditlev: soger bud på apre396 msg") && !r.line("$150 has been taken from your account.");
        check("every line of the answer is taken, and no one else's", all && r.found.size() == 2
                && r.found.get(0).owner.equals("kevin12") && r.found.get(1).id.equals("C1348"), "");
        check("and it is one bubble", java.util.Arrays.toString(r.lines("Bo")).equals(
                "[Bo har add til 2 celler:, C61 hos kevin12, C1348 hos Asjiff]"), java.util.Arrays.toString(r.lines("Bo")));
        FindReply none = new FindReply();
        check("a player without any", none.line("[FVcells] Spilleren har ikke add i nogle celler")
                && none.lines("Bo")[0].equals("Bo har ikke add til nogen celler."), "");
        check("opened, it lists every one with its corridor", java.util.Arrays.toString(r.allLines("Bo")).equals(
                "[Bo har add til 2 celler:, C61 hos kevin12 (Cellegang #1), C1348 hos Asjiff (Midteportalen til venstre)]"),
                java.util.Arrays.toString(r.allLines("Bo")));
    }

    static void keysAreOffWhileWriting() {
        System.out.println("Keys while writing");
        check("off on a sign, in the chat, in a book and at the anvil, on in a chest", true
                && !Typing.keysWorkIn(null)
                && !Typing.writes(net.minecraft.client.gui.inventory.GuiChest.class)
                && Typing.writes(net.minecraft.client.gui.inventory.GuiEditSign.class)
                && Typing.writes(net.minecraft.client.gui.GuiChat.class)
                && Typing.writes(net.minecraft.client.gui.GuiScreenBook.class)
                && Typing.writes(net.minecraft.client.gui.GuiRepair.class)
                && Typing.writes(net.minecraft.client.gui.inventory.GuiContainerCreative.class), "");
    }

    static void outOfTheMineByLadder() {
        System.out.println("The default mine, 14 down");
        TestWorld w = mine(46);
        w.set(24, 62, -689, Blocks.wall_sign.getDefaultState());
        BlockPos floor = new BlockPos(45, 47, -683), shop = new BlockPos(24, 62, -689);
        List<BlockPos> out = Pathfinder.findPath(w, floor, shop, 2.5, 20000, 3);
        int rungs = 0, sideways = 0;
        for (int i = 1; out != null && i < out.size(); i++) {
            BlockPos a = out.get(i - 1), b = out.get(i);
            if (Pathfinder.isLadder(w, a) && Pathfinder.isLadder(w, b)) {
                if (b.getY() > a.getY()) {
                    rungs++;
                } else if (!Pathfinder.canWalkOn(w, a.down())) {
                    sideways++;
                }
            }
        }
        check("to the shop: up the ladder wall and over the rim",
                out != null && rungs >= 13 && out.get(out.size() - 1).distanceSq(shop) <= 12.0,
                out == null ? "no route" : rungs + " rungs, " + out.size() + " waypoints");
        check("without shuffling sideways while hanging on it", sideways == 0, sideways + " sideways moves");

        BlockPos rim = new BlockPos(45, 61, -687), block = new BlockPos(45, 46, -684);
        List<BlockPos> hurt = Pathfinder.findPath(w, rim, block, 2.0, 20000, 3);
        boolean byLadder = false;
        for (BlockPos p : hurt == null ? new ArrayList<BlockPos>() : hurt) {
            byLadder |= Pathfinder.isLadder(w, p);
        }
        check("back in with a fall of 3 allowed: down the ladder", byLadder, "");
        // Rule 26. At full health the 14 block drop is allowed, and costs five and
        // a half hearts. With a ladder 12 blocks off, the ladder it is.
        List<BlockPos> full = Pathfinder.findPath(w, rim, block, 2.0, 20000, 17);
        boolean ladder = false;
        int worst = 0;
        for (int i = 1; full != null && i < full.size(); i++) {
            ladder |= Pathfinder.isLadder(w, full.get(i));
            worst = Math.max(worst, full.get(i - 1).getY() - full.get(i).getY());
        }
        check("back in at full health: still the ladder, not the 14 block drop", ladder && worst <= 3,
                "biggest drop " + worst);
        TestWorld bare = mine(46);
        bare.fill(33, 41, -685, 33, 60, -683, TestWorld.stone()); // the same mine with no ladders
        List<BlockPos> jump = Pathfinder.findPath(bare, rim, block, 2.0, 20000, 17);
        check("with no ladder at all, the drop is taken", jump != null && jump.size() <= 4,
                jump == null ? "no route" : jump.size() + " waypoints");
        TestWorld pool = mine(46);
        pool.fill(33, 41, -685, 33, 60, -683, TestWorld.stone());
        pool.fill(40, 20, -686, 50, 60, -686, TestWorld.air());   // a shaft beside the rim, far deeper than is survivable,
        pool.fill(40, 20, -686, 50, 21, -686, Blocks.water.getDefaultState()); // with water at the bottom
        List<BlockPos> dive = Pathfinder.findPath(pool, rim, new BlockPos(45, 22, -686), 1.5, 20000, 17);
        check("a drop the health does not allow is not planned, water or no water", dive == null
                || dive.get(dive.size() - 1).getY() > 40, dive == null ? "no route" : "ends " + dive.get(dive.size() - 1));
    }

    static void modSignalIsFound() {
        System.out.println("Mod users");
        try {
            java.io.File f = java.io.File.createTempFile("cellescanner-signal", ".cfg");
            f.delete();
            CelleConfig c = new CelleConfig(f);
            check("a new player is shown to others", c.modSignalSend && !c.modSignalTold, "send " + c.modSignalSend);
            java.nio.file.Files.write(f.toPath(), "{\"modSignalSend\": false}".getBytes("UTF-8"));
            c = new CelleConfig(f);
            c.load();
            check("an old settings file is turned on once", c.modSignalSend && !c.modSignalTold, "send " + c.modSignalSend);
            c.modSignalSend = false;
            c.modSignalTold = true;
            c.save();
            c = new CelleConfig(f);
            c.load();
            check("turned off stays off", !c.modSignalSend && c.modSignalTold, "send " + c.modSignalSend);
            com.google.gson.JsonObject old = new com.google.gson.JsonObject();
            old.addProperty("modSignalSend", true);
            Profiles.put(c, old);
            check("a profile does not change it", !c.modSignalSend
                    && !Profiles.take(c).has("modSignalSend") && !Profiles.take(c).has("modSignalTold"), "");
            f.delete();
        } catch (java.io.IOException e) {
            check("the settings file for mod users", false, e.toString());
        }
        int cape = ModSignal.BIT, all = 0x7F;
        long ms = ModSignal.SPACING * 50L;
        ModSignal.Watch w = new ModSignal.Watch();
        boolean seen = w.read(all, 0);
        for (int i = 1; i <= ModSignal.FLIPS && !seen; i++) {
            seen = w.read(i % 2 == 1 ? all ^ cape : all, i * ms);
        }
        check("the skin layer blinking is found", seen, "");
        ModSignal.Watch lost = new ModSignal.Watch();
        lost.read(all, 0);
        lost.read(all ^ cape, ms);
        // the second flip lost on the way: both arrive as the same value
        boolean stillSeen = lost.read(all ^ cape, 3 * ms) | lost.read(all, 4 * ms) | lost.read(all ^ cape, 5 * ms);
        check("one flip lost on the way is still found", stillSeen, "");
        ModSignal.Watch menu = new ModSignal.Watch();
        menu.read(all, 0);
        boolean wrong = menu.read(all ^ cape, 100) | menu.read(all ^ cape ^ 0x40, 400)
                | menu.read(all ^ 0x40, 700) | menu.read(all, 1000);
        check("somebody clicking about in the skin menu is not", !wrong, "");
        ModSignal.Watch slow = new ModSignal.Watch();
        slow.read(all, 0);
        boolean slowSeen = false;
        for (int i = 1; i <= 6; i++) {
            slowSeen |= slow.read(i % 2 == 1 ? all ^ cape : all, i * 2000L);
        }
        check("a layer turned on and off now and then is not", !slowSeen, "");
        ModSignal.Watch first = new ModSignal.Watch();
        check("what they wear when first seen is not a flip", !first.read(all ^ cape, 0) && !first.read(all ^ cape, 50), "");
    }

    /** Rule 44: a gap two wide, nothing under it and no way round, is sprint-jumped. */
    static void twoWideGapIsJumped() {
        System.out.println("Two wide gap");
        TestWorld w = TestWorld.create();
        w.fill(-2, 63, -1, 3, 63, 1, TestWorld.stone());
        w.fill(6, 63, -1, 12, 63, 1, TestWorld.stone());
        List<BlockPos> path = Pathfinder.findPath(w, new BlockPos(0, 64, 0), new BlockPos(10, 64, 0), 0.0, 20000, 3);
        boolean leap = false;
        for (int i = 1; path != null && i < path.size(); i++) {
            leap |= Math.abs(path.get(i).getX() - path.get(i - 1).getX()) == 3;
        }
        check("a route over a gap two wide jumps it", leap, path == null ? "no route" : path.toString());
        Walk r = stride(w, path);
        check("and the bot makes the jump", r.arrived && !r.fell && r.leaps > 0,
                "arrived=" + r.arrived + " fell=" + r.fell + " leaps=" + r.leaps + " ticks=" + r.ticks);
        TestWorld wide = TestWorld.create();
        wide.fill(-2, 63, -1, 3, 63, 1, TestWorld.stone());
        wide.fill(7, 63, -1, 12, 63, 1, TestWorld.stone());
        List<BlockPos> no = Pathfinder.findPath(wide, new BlockPos(0, 64, 0), new BlockPos(10, 64, 0), 0.0, 20000, 3);
        check("three wide is not tried", no == null || no.get(no.size() - 1).getX() <= 3,
                no == null ? "no route" : no.toString());
    }

    /** Rule 12. */
    static void hazardsAreNeverEntered() {
        System.out.println("Hazards");
        TestWorld w = TestWorld.create();
        w.fill(-2, 63, -4, 12, 63, 4, TestWorld.stone());
        w.fill(-3, 64, -5, 13, 66, -5, TestWorld.stone());
        w.fill(-3, 64, 5, 13, 66, 5, TestWorld.stone());
        w.fill(5, 63, -4, 5, 63, 3, Blocks.lava.getDefaultState());  // a lava trench, one gap at z=4
        w.fill(8, 64, -3, 8, 65, 4, Blocks.web.getDefaultState());   // a curtain of webs, gap at z=-4
        List<BlockPos> path = Pathfinder.findPath(w, new BlockPos(0, 64, 0), new BlockPos(11, 64, 0), 0.0, 20000, 3);
        boolean clean = path != null;
        for (BlockPos p : path == null ? new ArrayList<BlockPos>() : path) {
            clean &= !Pathfinder.isHazard(w, p) && !Pathfinder.isHazard(w, p.down());
        }
        check("route threads the gaps in the lava and the webs", clean,
                path == null ? "no route" : path.size() + " waypoints");
        Walk r = walk(w, path);
        check("and the walk does not cut the corner over the lava", r.arrived && !r.fell, "fell=" + r.fell);
    }

    /**
     * 1.8.9 reports a fence as 1.0 high but it collides at 1.5, so the height
     * rule let the search hop onto one. The bot then jumped at it forever.
     */
    static void fenceIsNotAFloor() {
        System.out.println("Fences");
        TestWorld w = TestWorld.create();
        w.fill(-2, 63, -3, 10, 63, 3, TestWorld.stone());
        w.fill(-3, 64, -4, 11, 67, -4, TestWorld.stone());
        w.fill(-3, 64, 4, 11, 67, 4, TestWorld.stone());
        w.fill(4, 64, -3, 4, 64, 3, Blocks.oak_fence.getDefaultState()); // fence right across
        w.fill(-3, 64, -4, -3, 67, 4, TestWorld.stone());
        w.fill(11, 64, -4, 11, 67, 4, TestWorld.stone());
        List<BlockPos> path = Pathfinder.findPath(w, new BlockPos(0, 64, 0), new BlockPos(8, 64, 0), 0.0, 20000, 3);
        boolean over = path != null && path.get(path.size() - 1).getX() > 4;
        check("a fence across the way is not hopped over", !over,
                path == null ? "no route" : "ends " + path.get(path.size() - 1));
        check("nor stood on", !Pathfinder.canStand(w, new BlockPos(4, 65, 0)), "");
    }

    /** Rule 13. */
    static void waterIsSwumUp() {
        System.out.println("Water");
        TestWorld w = TestWorld.create();
        w.fill(-4, 55, -4, 10, 63, 4, TestWorld.stone());
        w.fill(0, 58, -1, 3, 63, 1, Blocks.water.getDefaultState()); // a pool six deep
        BlockPos bottom = new BlockPos(1, 58, 0), bank = new BlockPos(8, 64, 0);
        List<BlockPos> path = Pathfinder.findPath(w, bottom, bank, 0.0, 20000, 3);
        check("from the bottom of a pool, up and out over the bank",
                path != null && path.get(path.size() - 1).equals(bank),
                path == null ? "no route" : path.size() + " waypoints");
    }

    /**
     * Rule 19. A pit five deep inside the mine, no way out by air. The route
     * has to be a staircase, and the follower has to be able to dig all of it:
     * every block in the way is found by obstruction() and is a mine block.
     */
    static void stairsAreDugWhenTrapped() {
        System.out.println("Trapped in a pit inside the mine");
        TestWorld w = mine(55);
        w.fill(45, 51, -684, 45, 55, -684, TestWorld.air()); // 1x1, feet level 51
        BlockPos start = new BlockPos(45, 51, -684), goal = new BlockPos(50, 56, -684);
        check("no way out without digging",
                Pathfinder.findPath(w, start, goal, 1.0, 20000, 3, false) == null, "");
        List<BlockPos> path = Pathfinder.findPath(w, start, goal, 1.0, 20000, 3, true);
        check("with digging there is one", path != null && path.get(path.size() - 1).distanceSq(goal) <= 1.0,
                path == null ? "no route" : path.size() + " waypoints");
        if (path == null) {
            return;
        }
        int dug = 0;
        boolean ok = true;
        String why = "";
        for (int i = 1; i < path.size() && ok; i++) {
            BlockPos a = path.get(i - 1), b = path.get(i);
            for (int guard = 0; guard < 12; guard++) {
                BlockPos block = Pathfinder.obstruction(w, a, b, true);
                if (block == null) {
                    break;
                }
                if (!AutoMine.isMinableBlock(w, block)) {
                    ok = false;
                    why = block + " is not ours to dig";
                    break;
                }
                w.set(block.getX(), block.getY(), block.getZ(), TestWorld.air());
                dug++;
            }
            if (ok && !legalMoves(w, a, 3).contains(b)) {
                ok = false;
                why = "after digging, " + a + " -> " + b + " still cannot be made";
            }
        }
        check("every step can be dug and then taken", ok, why.isEmpty() ? dug + " blocks dug" : why);
        check("a staircase, not a tunnel to the ladder", dug <= 12, dug + " blocks dug (the tunnel was 24)");
    }

    /** Rule 20. */
    static void brokenRouteIsNoticed() {
        System.out.println("The world changing under a route");
        TestWorld w = TestWorld.create();
        w.fill(-2, 60, -2, 12, 63, 2, TestWorld.stone());
        List<BlockPos> path = Pathfinder.findPath(w, new BlockPos(0, 64, 0), new BlockPos(10, 64, 0), 0.0, 6000, 3);
        check("a sound route is left alone", !Pathfinder.pathBroken(w, path, 0, false), "");
        BlockPos third = path.get(3);
        IBlockState was = w.getBlockState(third.down());
        w.set(third.getX(), third.getY() - 1, third.getZ(), TestWorld.air());
        check("the floor dug out from under a waypoint ahead", Pathfinder.pathBroken(w, path, 0, false), "");
        w.set(third.getX(), third.getY() - 1, third.getZ(), was);
        w.set(third.getX(), third.getY(), third.getZ(), TestWorld.stone());
        check("a block put in the way ahead", Pathfinder.pathBroken(w, path, 1, false), "");
        check("but not one already walked past", !Pathfinder.pathBroken(w, path, 4, false), "");
    }

    static void startAtTheGoal() {
        System.out.println("Starting within reach of the goal");
        TestWorld w = TestWorld.create();
        w.fill(-5, 63, -5, 5, 63, 5, TestWorld.stone());
        List<BlockPos> path = Pathfinder.findPath(w, new BlockPos(0, 64, 0), new BlockPos(1, 64, 0), 2.0, 6000, 3);
        check("a route of one waypoint, the start", path != null && path.size() == 1, "");
    }

    /** Wheat one block away, behind the wall in the next celle, is left alone. */
    private static void farmBotStaysInItsCelle() {
        TestWorld w = TestWorld.create();
        net.minecraft.block.state.IBlockState ripe = Blocks.wheat.getDefaultState()
                .withProperty(net.minecraft.block.BlockCrops.AGE, 7);
        for (int x = -2; x <= 10; x++) {
            for (int z = -2; z <= 10; z++) {
                w.set(x, 60, z, Blocks.farmland.getDefaultState());
            }
        }
        for (int z = -2; z <= 10; z++) {
            for (int y = 61; y <= 63; y++) {
                w.set(4, y, z, Blocks.stone.getDefaultState());
            }
        }
        double fx = 3.5, fy = 60.9375, fz = 1.5;
        w.set(5, 61, 1, ripe);
        check("farm bot: wheat in the next celle is not picked",
                FarmBot.findCrop(w, fx, fy, fz) == null, "");
        for (int y = 61; y <= 63; y++) {
            w.set(4, y, 6, Blocks.air.getDefaultState());
        }
        check("farm bot: not even the long way round through an open door",
                FarmBot.findCrop(w, fx, fy, fz) == null, "");
        w.set(1, 61, 1, ripe);
        BlockPos got = FarmBot.findCrop(w, fx, fy, fz);
        check("farm bot: wheat in its own celle is picked",
                new BlockPos(1, 61, 1).equals(got), String.valueOf(got));

        // Where it aims has to be what the crosshair lands on, or it never clicks.
        net.minecraft.util.Vec3 eye = new net.minecraft.util.Vec3(fx, fy + 1.62, fz);
        net.minecraft.util.MovingObjectPosition onCrop = w.rayTraceBlocks(eye,
                far(eye, new net.minecraft.util.Vec3(1.5, 61.12, 1.5)), false, false, true);
        check("farm bot: aiming at the crop puts the crosshair on it",
                onCrop != null && new BlockPos(1, 61, 1).equals(onCrop.getBlockPos()), String.valueOf(onCrop));
        w.set(1, 61, 1, Blocks.air.getDefaultState());
        net.minecraft.util.MovingObjectPosition onSoil = w.rayTraceBlocks(eye,
                far(eye, new net.minecraft.util.Vec3(1.5, 60.85, 1.5)), false, false, true);
        check("farm bot: aiming at the soil hits its top",
                onSoil != null && new BlockPos(1, 60, 1).equals(onSoil.getBlockPos())
                        && onSoil.sideHit == EnumFacing.UP, String.valueOf(onSoil));
    }

    /** Soil a few blocks off, with grown wheat in front of it, can still be planted on. */
    private static void farmBotSeesTheSoil() {
        TestWorld w = TestWorld.create();
        net.minecraft.block.state.IBlockState ripe = Blocks.wheat.getDefaultState()
                .withProperty(net.minecraft.block.BlockCrops.AGE, 7);
        for (int x = -2; x <= 8; x++) {
            for (int z = -2; z <= 8; z++) {
                w.set(x, 60, z, Blocks.farmland.getDefaultState());
                w.set(x, 61, z, ripe);
            }
        }
        w.set(0, 61, 0, Blocks.air.getDefaultState()); // where the player stands
        BlockPos soil = new BlockPos(3, 60, 1);
        w.set(3, 61, 1, Blocks.air.getDefaultState()); // just harvested
        net.minecraft.util.Vec3 eye = new net.minecraft.util.Vec3(0.5, 60.9375 + 1.62, 0.5);
        net.minecraft.util.MovingObjectPosition centre = w.rayTraceBlocks(eye,
                far(eye, new net.minecraft.util.Vec3(3.5, 60.85, 1.5)), false, false, true);
        check("farm bot: the middle of far soil is behind the wheat in front (the old aim)",
                centre == null || !soil.equals(centre.getBlockPos()), String.valueOf(centre));
        net.minecraft.util.Vec3 aim = FarmBot.soilAim(w, eye, soil);
        net.minecraft.util.MovingObjectPosition hit = aim == null ? null
                : w.rayTraceBlocks(eye, far(eye, aim), false, false, true);
        check("farm bot: it finds a part of the soil it can see",
                hit != null && soil.equals(hit.getBlockPos()) && hit.sideHit == EnumFacing.UP, String.valueOf(hit));
    }

    /** 4.5 blocks from the eye through the point, as the crosshair reaches. */
    private static net.minecraft.util.Vec3 far(net.minecraft.util.Vec3 eye, net.minecraft.util.Vec3 at) {
        net.minecraft.util.Vec3 d = at.subtract(eye).normalize();
        return eye.addVector(d.xCoord * 4.5, d.yCoord * 4.5, d.zCoord * 4.5);
    }
}
