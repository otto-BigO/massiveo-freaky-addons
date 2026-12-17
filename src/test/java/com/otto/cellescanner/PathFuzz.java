package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.BlockStairs;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/**
 * Random walks to find where the walker gets stuck. Each trip is a random
 * world, a random start and a random goal the written rules say can be
 * reached, walked with the keys PathWalker presses by a body that moves the
 * way 1.8.9 moves a player: real collision boxes for slabs, stairs, fences,
 * panes and carpets, the 0.6 step-up, ladders that hold and climb.
 *
 *   ./gradlew pathFuzz                      every kind, 150 worlds each
 *   FUZZ_TRIPS=500 ./gradlew pathFuzz       more of them
 *   FUZZ_BASE=7000 ./gradlew pathFuzz       other worlds
 *   FUZZ_ONE=clutter:1234 ./gradlew pathFuzz one trip, told tick by tick
 *   FUZZ_BLOCKS=1 ./gradlew pathFuzz        every block the search reads wrong
 */
public class PathFuzz {

    static final long BASE = System.getenv("FUZZ_BASE") == null ? 0 : Long.parseLong(System.getenv("FUZZ_BASE"));

    static final String[] KINDS = {"terrain", "rooms", "clutter", "mine", "gaps", "stairs"};

    public static void main(String[] args) {
        if (System.getenv("FUZZ_BLOCKS") != null) {
            BlockProbe.main(args);
            return;
        }
        TestWorld.boot();
        new AutoMine();
        String one = System.getenv("FUZZ_ONE");
        if (one != null) {
            String[] p = one.split(":");
            Trip t = run(p[0], Long.parseLong(p[1]), true);
            System.out.println(t == null ? "no trip in that world" : t.describe());
            if (t != null) {
                TestWorld w = world(p[0], new Random(Long.parseLong(p[1])));
                dump(w, t.at);
                for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 2; dz++) for (int dx = -1; dx <= 1; dx++) {
                    BlockPos q = t.at.add(dx, dy, dz);
                    System.out.println("    " + q + " " + w.getBlockState(q));
                }
            }
            return;
        }
        int trips = System.getenv("FUZZ_TRIPS") == null ? 150 : Integer.parseInt(System.getenv("FUZZ_TRIPS"));
        Report all = sweep(trips, true);
        System.out.println();
        System.out.println(all.line("all"));
    }

    /** Every kind of world, {@code trips} of each. */
    static Report sweep(int trips, boolean talk) {
        Report all = new Report();
        for (String kind : KINDS) {
            Report r = new Report();
            for (int n = 0; n < trips; n++) {
                long seed = kind.hashCode() * 1000003L + n + BASE;
                Trip t = run(kind, seed, false);
                if (t == null) {
                    continue;
                }
                r.add(t);
                all.add(t);
                if (talk && !t.arrived && r.shown++ < 6) {
                    System.out.println("    " + kind + ":" + seed + "  " + t.describe());
                }
            }
            if (talk) {
                System.out.println(r.line(kind));
            }
        }
        return all;
    }

    /** The blocks round a spot, a layer at a time: # stone, H ladder, _ slab, s stair, f fence, | pane, w wall, c carpet, . snow, ~ soul sand. */
    static void dump(World w, BlockPos at) {
        for (int y = at.getY() + 2; y >= at.getY() - 3; y--) {
            System.out.println("  y=" + y + "   (x " + (at.getX() - 4) + ".." + (at.getX() + 4) + " across, z down)");
            for (int z = at.getZ() - 4; z <= at.getZ() + 4; z++) {
                StringBuilder sb = new StringBuilder("   ");
                for (int x = at.getX() - 4; x <= at.getX() + 4; x++) {
                    IBlockState s = w.getBlockState(new BlockPos(x, y, z));
                    Block k = s.getBlock();
                    String c = k == Blocks.air ? " " : k == Blocks.stone ? "#" : k == Blocks.ladder ? "H"
                            : k == Blocks.stone_slab ? "_" : k == Blocks.oak_stairs ? "s" : k == Blocks.oak_fence ? "f"
                            : k == Blocks.glass_pane ? "|" : k == Blocks.cobblestone_wall ? "w" : k == Blocks.carpet ? "c"
                            : k == Blocks.snow_layer ? "." : k == Blocks.soul_sand ? "~" : "?";
                    if (k == Blocks.ladder) {
                        EnumFacing f = Pathfinder.ladderInto(w, new BlockPos(x, y, z));
                        c = f == EnumFacing.NORTH ? "^" : f == EnumFacing.SOUTH ? "v" : f == EnumFacing.EAST ? ">" : "<";
                    }
                    sb.append(x == at.getX() && z == at.getZ() ? "[" + c + "]" : " " + c + " ");
                }
                System.out.println(sb);
            }
        }
    }

    // ---- the results ------------------------------------------------------------

    static final class Trip {
        boolean arrived, fell, stuck, timedOut;
        int ticks, searches, misses, stuckMoves, wDown, jumps;
        long searchNanos;
        int nodes;
        double straight;
        BlockPos start, goal, at;
        String last = "";

        String describe() {
            String what = arrived ? "arrived" : fell ? "FELL" : stuck ? "STUCK" : "TIMED OUT";
            return what + " " + start + " -> " + goal + " at " + at + " after " + ticks + " ticks, "
                    + searches + " searches (" + misses + " empty)" + (last.isEmpty() ? "" : ", " + last);
        }
    }

    static final class Report {
        int trips, arrived, fell, stuck, timedOut, ticks, searches, shown, wDown, jumps;
        long nanos;
        double straight;

        void add(Trip t) {
            trips++;
            arrived += t.arrived ? 1 : 0;
            fell += t.fell ? 1 : 0;
            stuck += t.stuck ? 1 : 0;
            timedOut += t.timedOut ? 1 : 0;
            if (t.arrived) {
                ticks += t.ticks;
                straight += t.straight;
                wDown += t.wDown;
                jumps += t.jumps;
            }
            searches += t.searches;
            nanos += t.searchNanos;
        }

        int failed() {
            return trips - arrived;
        }

        String line(String name) {
            return String.format("  %-8s %4d trips, %4d arrived, %3d stuck, %3d fell, %3d slow; %.1f ticks a block, %.2f ms a search;"
                            + " %.1f W presses and %.1f jumps per 10 blocks",
                    name, trips, arrived, stuck, fell, timedOut,
                    straight == 0 ? 0 : ticks / straight, searches == 0 ? 0 : nanos / 1e6 / searches,
                    straight == 0 ? 0 : 10 * wDown / straight, straight == 0 ? 0 : 10 * jumps / straight);
        }
    }

    // ---- one trip ---------------------------------------------------------------

    static Trip run(String kind, long seed, boolean talk) {
        Random rng = new Random(seed);
        TestWorld w = world(kind, rng);
        int size = SIZE;
        BlockPos start = null, goal = null;
        for (int tries = 0; tries < 40 && goal == null; tries++) {
            start = standable(w, rng, size);
            if (start == null) {
                continue;
            }
            HashMap<BlockPos, Double> reach = PathfinderHarness.cheapest(w, start, Pathfinder.FREE_FALL);
            List<BlockPos> far = new ArrayList<BlockPos>();
            for (BlockPos p : reach.keySet()) {
                if (!Pathfinder.isLadder(w, p) && p.distanceSq(start) > 36 && Pathfinder.canStand(w, p)) {
                    far.add(p);
                }
            }
            if (!far.isEmpty()) {
                java.util.Collections.sort(far, new java.util.Comparator<BlockPos>() {
                    public int compare(BlockPos a, BlockPos b) {
                        return a.getX() != b.getX() ? a.getX() - b.getX()
                                : a.getY() != b.getY() ? a.getY() - b.getY() : a.getZ() - b.getZ();
                    }
                });
                goal = far.get(rng.nextInt(far.size()));
            }
        }
        if (goal == null) {
            return null;
        }
        int w0 = W_DOWN, j0 = JUMPS;
        Trip t = walk(w, start, goal, rng.nextFloat() * 360f - 180f, talk);
        t.wDown = W_DOWN - w0;
        t.jumps = JUMPS - j0;
        return t;
    }

    /** W pressed down (it was up the tick before) and jumps taken, over every trip. */
    static int W_DOWN, JUMPS;
    static float X_TURN = env("FZ_TURN", 18), X_KEEP = env("FZ_KEEP", 90);
    static boolean X_TAP = env("FZ_TAP", 0) > 0;

    static float env(String k, float d) {
        String v = System.getenv(k);
        return v == null ? d : Float.parseFloat(v);
    }

    static final double REACH = 2.0;
    static boolean TALK;

    /** PathWalker.tickWalk, tick by tick, with a 1.8.9 body under it. */
    static Trip walk(World w, BlockPos start, BlockPos goal, float yaw, boolean talk) {
        TALK = talk;
        Pathfinder.forgetStuck();
        Trip t = new Trip();
        t.start = start;
        t.goal = goal;
        t.straight = Math.sqrt(start.distanceSq(goal));
        Body b = new Body(w, start, yaw);
        List<BlockPos> path = null;
        int index = 0, misses = 0;
        int progressAt = 0, lastSearch = -1000, bestAt = 0;
        double best = Double.MAX_VALUE;
        boolean pathSound = false;
        int limit = 600 + (int) (t.straight * 40);
        for (t.ticks = 0; ; t.ticks++) {
            int now = t.ticks;
            BlockPos feet = new BlockPos(Math.floor(b.x), Math.floor(b.y), Math.floor(b.z));
            t.at = feet;
            double gdx = goal.getX() + 0.5 - b.x, gdz = goal.getZ() + 0.5 - b.z, gdy = goal.getY() - b.y;
            if (gdx * gdx + gdz * gdz < REACH * REACH && Math.abs(gdy) < 3.0) {
                t.arrived = true;
                return t;
            }
            if (b.y < 0) {
                t.fell = true;
                return t;
            }
            double gd = Math.sqrt(gdx * gdx + gdy * gdy + gdz * gdz);
            if (gd < best - 0.5) {
                best = gd;
                bestAt = now;
            }
            if (now - bestAt > 400) { // PathWalker: 20 s without getting closer
                t.stuck = true;
                return t;
            }
            if (now > limit) {
                t.timedOut = true;
                return t;
            }
            boolean stale = path == null || now - progressAt > 60;
            boolean broken = !stale && (pathSound && Pathfinder.pathBroken(w, path, index, false)
                    || Pathfinder.offRoute(w, feet, b.ground, path, index));
            int wait = broken ? 8 : (path == null ? 20 << Math.min(Math.max(misses - 1, 0), 2) : 20);
            if ((stale || broken) && now - lastSearch >= wait) {
                if (path != null && !path.isEmpty() && now - progressAt > 60 && !FORGET) {
                    Pathfinder.stuckOn(path, index);
                    t.stuckMoves++;
                }
                path = search(w, b, goal, t);
                lastSearch = now;
                index = 0;
                if (path == null || path.isEmpty()) {
                    misses++;
                    pathSound = false;
                } else {
                    misses = 0;
                    progressAt = now;
                    pathSound = Pathfinder.pathWhole(w, path, false);
                }
            }
            if (path == null || path.isEmpty()) {
                b.tick(0, false, false);
                continue;
            }
            int reached = Pathfinder.consumeWaypoints(w, path, index, b.x, b.y, b.z);
            if (reached != index) {
                index = reached;
                progressAt = now;
            }
            if (index >= path.size()) {
                BlockPos end = path.get(path.size() - 1);
                if (end.distanceSq(goal) <= REACH * REACH) {
                    double ex = end.getX() + 0.5 - b.x, ez = end.getZ() + 0.5 - b.z;
                    if (ex * ex + ez * ez <= 0.35 * 0.35) {
                        t.arrived = true; // PathWalker calls this arrived
                        return t;
                    }
                    index = path.size() - 1;
                } else {
                    if (now - lastSearch < 8) {
                        b.tick(0, false, false);
                        continue;
                    }
                    path = search(w, b, goal, t);
                    lastSearch = now;
                    index = 0;
                    progressAt = now;
                    if (path == null || path.isEmpty()) {
                        b.tick(0, false, false);
                        continue;
                    }
                }
            }
            BlockPos step = Pathfinder.getLineOfSightTarget(w, feet, path, index, b.x, b.z);
            Pathfinder.Keys keys = Pathfinder.leapKeys(w, feet, path, index, b.x, b.y, b.z, b.yaw, b.ground);
            String from = keys == null ? "ladder" : "leap";
            if (keys == null) {
                keys = Pathfinder.ladderKeys(w, feet, path, index, step, b.x, b.y, b.z, b.mx, b.mz, b.yaw, b.ground, b.hit);
            }
            if (talk && keys != null) {
                System.out.print("  [" + from + " " + Pathfinder.getClimbableLadder(w, feet, step) + "]");
            }
            if (talk) {
                System.out.println(String.format("  %4d  %.2f %.2f %.2f %s yaw %.0f  wp %d/%d %s  step %s%s",
                        now, b.x, b.y, b.z, b.ground ? "G" : " ", b.yaw, index, path.size(),
                        index < path.size() ? path.get(index) : "", step,
                        keys == null ? "" : "  keys " + keys.yaw + (keys.forward ? " W" : "") + (keys.jump ? " J" : "")));
            }
            if (keys != null) {
                b.yaw = keys.yaw;
                b.walking = false;
                b.tick(keys.forward ? 1 : 0, keys.jump, false);
                continue;
            }
            if (Pathfinder.isLadder(w, feet) && !b.ground) {
                b.yaw = (float) (Math.toDegrees(Math.atan2(step.getZ() + 0.5 - b.z, step.getX() + 0.5 - b.x)) - 90.0);
            }
            boolean sprint = Pathfinder.sprintRoom(step, b.x, b.z, b.sprinting);
            boolean hop = sprint && Pathfinder.hopRoom(w, feet, step, b.x, b.z);
            boolean stepUp = b.ground && Pathfinder.hopStep(w, feet, step, b.x, b.y, b.z, b.mx, b.mz, b.hit);
            faceAndWalk(w, b, step.getX() + 0.5, step.getZ() + 0.5, sprint, hop, stepUp);
            t.last = "wp " + index + "/" + path.size() + " " + (index < path.size() ? path.get(index) : "") + " step " + step;
        }
    }

    private static List<BlockPos> search(World w, Body b, BlockPos goal, Trip t) {
        long began = System.nanoTime();
        BlockPos from = Pathfinder.startCell(w, b.x, b.y, b.z);
        List<BlockPos> p = Pathfinder.findPath(w, from, goal, REACH, PathWalker.SEARCH_BUDGET, Pathfinder.FREE_FALL);
        t.searchNanos += System.nanoTime() - began;
        t.searches++;
        t.nodes += Pathfinder.lastExpanded;
        if (p == null || p.isEmpty()) {
            t.misses++;
        }
        if (TALK) {
            System.out.println("  search from " + from + ": " + p);
        }
        return p;
    }

    /** PathWalker.faceAndWalk. */
    private static void faceAndWalk(World w, Body b, double x, double z, boolean sprint, boolean hop, boolean stepUp) {
        float want = (float) (Math.toDegrees(Math.atan2(z - b.z, x - b.x)) - 90.0);
        float diff = MathHelper.wrapAngleTo180_float(want - b.yaw);
        float step = diff * 0.35f;
        step = step < -X_TURN ? -X_TURN : (step > X_TURN ? X_TURN : step);
        b.yaw += step;
        float adiff = Math.abs(diff);
        float gate = b.walking ? X_KEEP : 15f;
        if (adiff < gate) {
            b.walking = true;
            boolean sprintNow = sprint && adiff < 12f;
            BlockPos feet = new BlockPos(Math.floor(b.x), Math.floor(b.y), Math.floor(b.z));
            boolean ceilingClear = Pathfinder.passable(w, feet.up().up());
            boolean jump = sprintNow && hop && adiff < 5f && ceilingClear || stepUp;
            int forward = X_TAP && !sprint && b.sprint && b.ground ? 0 : 1;
            b.tick(forward, jump, sprintNow);
            b.sprinting = sprintNow;
        } else {
            b.walking = false;
            b.sprinting = false;
            double yaw = Math.toRadians(b.yaw);
            boolean brake = b.ground && -Math.sin(yaw) * b.mx + Math.cos(yaw) * b.mz > 0.05;
            b.tick(brake ? -1 : 0, false, false);
        }
    }

    // ---- a body that moves like 1.8.9 -------------------------------------------

    /** Blocks only the body bumps into: what the rules cannot see (a player in the way, a block read wrong). */
    static final java.util.HashSet<BlockPos> GHOSTS = new java.util.HashSet<BlockPos>();

    static final class Body {
        final World w;
        double x, y, z, mx, my, mz;
        float yaw;
        boolean ground = true, hit, sprint, sprinting, walking;

        Body(World w, BlockPos at, float yaw) {
            this.w = w;
            x = at.getX() + 0.5;
            y = at.getY();
            z = at.getZ() + 0.5;
            this.yaw = yaw;
            settle();
        }

        /** Drop onto whatever is under the start cell (a slab top, a carpet). */
        private void settle() {
            double d = move(0, -1.0, 0, false)[1];
            ground = d > -1.0;
        }

        AxisAlignedBB box() {
            return new AxisAlignedBB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
        }

        List<AxisAlignedBB> boxes(AxisAlignedBB area) {
            List<AxisAlignedBB> out = new ArrayList<AxisAlignedBB>();
            int x0 = MathHelper.floor_double(area.minX), x1 = MathHelper.floor_double(area.maxX + 1.0);
            int y0 = MathHelper.floor_double(area.minY), y1 = MathHelper.floor_double(area.maxY + 1.0);
            int z0 = MathHelper.floor_double(area.minZ), z1 = MathHelper.floor_double(area.maxZ + 1.0);
            for (int bx = x0; bx < x1; bx++) {
                for (int bz = z0; bz < z1; bz++) {
                    for (int by = y0 - 1; by < y1; by++) {
                        BlockPos p = new BlockPos(bx, by, bz);
                        if (GHOSTS.contains(p)) {
                            AxisAlignedBB g = new AxisAlignedBB(bx, by, bz, bx + 1, by + 1, bz + 1);
                            if (g.intersectsWith(area)) {
                                out.add(g);
                            }
                            continue;
                        }
                        IBlockState s = w.getBlockState(p);
                        if (s.getBlock() != Blocks.air) {
                            s.getBlock().addCollisionBoxesToList(w, p, s, area, out, null);
                        }
                    }
                }
            }
            return out;
        }

        boolean onLadder() {
            Block k = w.getBlockState(new BlockPos(Math.floor(x), Math.floor(y), Math.floor(z))).getBlock();
            return k == Blocks.ladder || k == Blocks.vine;
        }

        /** Entity.moveEntity, steps included. Returns the motion that happened. */
        double[] move(double dx, double dy, double dz, boolean canStep) {
            double ox = dx, oy = dy, oz = dz;
            AxisAlignedBB start = box(), bb = start;
            List<AxisAlignedBB> l = boxes(bb.addCoord(dx, dy, dz));
            for (AxisAlignedBB c : l) dy = c.calculateYOffset(bb, dy);
            bb = bb.offset(0, dy, 0);
            boolean onFloor = ground || oy != dy && oy < 0;
            for (AxisAlignedBB c : l) dx = c.calculateXOffset(bb, dx);
            bb = bb.offset(dx, 0, 0);
            for (AxisAlignedBB c : l) dz = c.calculateZOffset(bb, dz);
            bb = bb.offset(0, 0, dz);
            if (canStep && onFloor && (ox != dx || oz != dz)) {
                double sx = dx, sy = dy, sz = dz;
                AxisAlignedBB sbb = bb;
                double h = 0.6;
                List<AxisAlignedBB> l2 = boxes(start.addCoord(ox, h, oz));
                AxisAlignedBB b4 = start, b5 = b4.addCoord(ox, 0, oz);
                double y1 = h;
                for (AxisAlignedBB c : l2) y1 = c.calculateYOffset(b5, y1);
                b4 = b4.offset(0, y1, 0);
                double x1 = ox;
                for (AxisAlignedBB c : l2) x1 = c.calculateXOffset(b4, x1);
                b4 = b4.offset(x1, 0, 0);
                double z1 = oz;
                for (AxisAlignedBB c : l2) z1 = c.calculateZOffset(b4, z1);
                b4 = b4.offset(0, 0, z1);
                AxisAlignedBB b14 = start;
                double y2 = h;
                for (AxisAlignedBB c : l2) y2 = c.calculateYOffset(b14, y2);
                b14 = b14.offset(0, y2, 0);
                double x2 = ox;
                for (AxisAlignedBB c : l2) x2 = c.calculateXOffset(b14, x2);
                b14 = b14.offset(x2, 0, 0);
                double z2 = oz;
                for (AxisAlignedBB c : l2) z2 = c.calculateZOffset(b14, z2);
                b14 = b14.offset(0, 0, z2);
                if (x1 * x1 + z1 * z1 > x2 * x2 + z2 * z2) {
                    dx = x1;
                    dz = z1;
                    dy = -y1;
                    bb = b4;
                } else {
                    dx = x2;
                    dz = z2;
                    dy = -y2;
                    bb = b14;
                }
                for (AxisAlignedBB c : l2) dy = c.calculateYOffset(bb, dy);
                bb = bb.offset(0, dy, 0);
                if (sx * sx + sz * sz >= dx * dx + dz * dz) {
                    dx = sx;
                    dy = sy;
                    dz = sz;
                    bb = sbb;
                }
            }
            double nx = (bb.minX + bb.maxX) / 2, ny = bb.minY, nz = (bb.minZ + bb.maxZ) / 2;
            double[] moved = {nx - x, ny - y, nz - z};
            x = nx;
            y = ny;
            z = nz;
            hit = ox != dx || oz != dz;
            ground = oy != dy && oy < 0;
            return moved;
        }

        boolean lastForward;

        void tick(int forward, boolean jump, boolean run) {
            if (forward > 0 && !lastForward) {
                W_DOWN++;
            }
            lastForward = forward > 0;
            if (jump && ground) {
                JUMPS++;
            }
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
            boolean ladder = onLadder();
            if (ladder) {
                mx = Math.max(-0.15, Math.min(0.15, mx));
                mz = Math.max(-0.15, Math.min(0.15, mz));
                my = Math.max(-0.15, my);
            }
            double ox = mx, oy = my, oz = mz;
            double[] d = move(mx, my, mz, true);
            if (Math.abs(d[0] - ox) > 1e-9) mx = 0;
            if (Math.abs(d[2] - oz) > 1e-9) mz = 0;
            if (Math.abs(d[1] - oy) > 1e-9 && !(d[1] > oy)) my = 0;
            if (ground && my < 0) my = 0;
            if (hit && onLadder()) {
                my = 0.2;
            }
            my = (my - 0.08) * 0.98;
            mx *= drag;
            mz *= drag;
        }
    }

    /**
     * Rule 42: a doorway the rules see open and the body cannot pass. The short
     * way is through it, the long way round a wall. Stuck at the door, the
     * walker has to give up on it and go round.
     */
    static Trip ghostDoor(boolean remember) {
        TestWorld w = TestWorld.create();
        w.fill(-2, 0, -2, 30, 8, 20, TestWorld.stone());
        w.fill(10, 9, 0, 10, 11, 14, TestWorld.stone()); // a wall from z=0 to 14, open past it
        w.fill(10, 9, 3, 10, 10, 3, Blocks.air.getDefaultState()); // a door in it, at z=3
        GHOSTS.clear();
        GHOSTS.add(new BlockPos(10, 9, 3));
        GHOSTS.add(new BlockPos(10, 10, 3));
        try {
            Trip t = remember ? walk(w, new BlockPos(5, 9, 3), new BlockPos(16, 9, 3), -90f, false)
                    : walkForgetting(w, new BlockPos(5, 9, 3), new BlockPos(16, 9, 3));
            return t;
        } finally {
            GHOSTS.clear();
        }
    }

    private static Trip walkForgetting(World w, BlockPos a, BlockPos b) {
        FORGET = true;
        try {
            return walk(w, a, b, -90f, false);
        } finally {
            FORGET = false;
        }
    }

    static boolean FORGET;

    // ---- the worlds -------------------------------------------------------------

    static final int SIZE = 28;

    static TestWorld world(String kind, Random rng) {
        TestWorld w = TestWorld.create();
        int s = SIZE;
        w.fill(-2, 0, -2, s + 1, 4, s + 1, TestWorld.stone());
        w.fill(-2, 5, -2, s + 1, 30, -1, TestWorld.stone());
        w.fill(-2, 5, s, s + 1, 30, s + 1, TestWorld.stone());
        w.fill(-2, 5, -2, -1, 30, s + 1, TestWorld.stone());
        w.fill(s, 5, -2, s + 1, 30, s + 1, TestWorld.stone());
        if (kind.equals("terrain")) {
            terrain(w, rng);
        } else if (kind.equals("rooms")) {
            rooms(w, rng);
        } else if (kind.equals("clutter")) {
            clutter(w, rng);
        } else if (kind.equals("mine")) {
            mine(w, rng);
        } else if (kind.equals("gaps")) {
            gaps(w, rng);
        } else {
            stairs(w, rng);
        }
        return w;
    }

    private static IBlockState stair(Random rng) {
        EnumFacing[] f = {EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.WEST};
        return Blocks.oak_stairs.getDefaultState().withProperty(BlockStairs.FACING, f[rng.nextInt(4)]);
    }

    /** Something a player meets on the floor: half the time nothing. */
    private static IBlockState prop(Random rng) {
        int r = rng.nextInt(100);
        if (r < 10) return Blocks.stone_slab.getDefaultState();
        if (r < 18) return stair(rng);
        if (r < 26) return Blocks.oak_fence.getDefaultState();
        if (r < 32) return Blocks.glass_pane.getDefaultState();
        if (r < 37) return Blocks.cobblestone_wall.getDefaultState();
        if (r < 45) return Blocks.carpet.getDefaultState();
        if (r < 50) return Blocks.snow_layer.getDefaultState();
        if (r < 60) return TestWorld.stone();
        if (r < 62) return Blocks.brewing_stand.getDefaultState();
        if (r < 64) return Blocks.cauldron.getDefaultState();
        if (r < 66) return Blocks.trapdoor.getDefaultState();
        if (r < 68) return Blocks.chest.getDefaultState();
        if (r < 69) return Blocks.enchanting_table.getDefaultState();
        if (r < 70) return Blocks.daylight_detector.getDefaultState();
        if (r < 71) return Blocks.hopper.getDefaultState();
        if (r < 72) return Blocks.flower_pot.getDefaultState();
        return null;
    }

    /** Uneven ground with cliffs, pits, ladders and things lying about. */
    private static void terrain(TestWorld w, Random rng) {
        int s = SIZE;
        int[][] top = new int[s][s];
        double a = rng.nextDouble() * 6, b = rng.nextDouble() * 6;
        for (int x = 0; x < s; x++) {
            for (int z = 0; z < s; z++) {
                int h = 9 + (int) Math.round(2.0 * Math.sin(x * 0.3 + a) + 2.0 * Math.cos(z * 0.27 + b));
                int r = rng.nextInt(100);
                h += r < 6 ? 2 + rng.nextInt(3) : r < 10 ? -2 - rng.nextInt(3) : 0;
                top[x][z] = h;
                w.fill(x, 5, z, x, h, z, TestWorld.stone());
                if (rng.nextInt(100) < 18) {
                    IBlockState p = prop(rng);
                    if (p != null) {
                        w.set(x, h + 1, z, p);
                    }
                }
                if (rng.nextInt(100) < 3) {
                    w.set(x, h, z, Blocks.soul_sand.getDefaultState());
                }
            }
        }
        ladders(w, rng, top);
    }

    private static void ladders(TestWorld w, Random rng, int[][] top) {
        int s = top.length;
        EnumFacing[] dirs = {EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.WEST};
        for (int x = 0; x < s; x++) {
            for (int z = 0; z < s; z++) {
                for (EnumFacing d : dirs) {
                    int ox = x + d.getFrontOffsetX(), oz = z + d.getFrontOffsetZ();
                    if (ox < 0 || oz < 0 || ox >= s || oz >= s || top[ox][oz] - top[x][z] < 2 || rng.nextInt(100) > 50) {
                        continue;
                    }
                    for (int y = top[x][z] + 1; y <= top[ox][oz]; y++) {
                        if (w.getBlockState(new BlockPos(x, y, z)).getBlock() == Blocks.air) {
                            w.set(x, y, z, TestWorld.ladderOn(d));
                        }
                    }
                }
            }
        }
    }

    /** A maze of rooms, three high, doorways one or two wide, some with a step or a slab in them. */
    private static void rooms(TestWorld w, Random rng) {
        int s = SIZE, floor = 8;
        w.fill(0, 5, 0, s - 1, floor, s - 1, TestWorld.stone());
        int cell = 3 + rng.nextInt(3);
        int n = (s - 1) / (cell + 1);
        // walls on every cell edge, then knock doorways along a spanning tree
        for (int i = 0; i <= n; i++) {
            int c = i * (cell + 1);
            w.fill(c, floor + 1, 0, c, floor + 3, n * (cell + 1), TestWorld.stone());
            w.fill(0, floor + 1, c, n * (cell + 1), floor + 3, c, TestWorld.stone());
        }
        boolean[][] seen = new boolean[n][n];
        java.util.ArrayDeque<int[]> stack = new java.util.ArrayDeque<int[]>();
        stack.push(new int[] {0, 0});
        seen[0][0] = true;
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!stack.isEmpty()) {
            int[] c = stack.peek();
            List<int[]> next = new ArrayList<int[]>();
            for (int[] d : steps) {
                int nx = c[0] + d[0], nz = c[1] + d[1];
                if (nx >= 0 && nz >= 0 && nx < n && nz < n && !seen[nx][nz]) {
                    next.add(new int[] {nx, nz, d[0], d[1]});
                }
            }
            if (next.isEmpty()) {
                stack.pop();
                continue;
            }
            int[] g = next.get(rng.nextInt(next.size()));
            seen[g[0]][g[1]] = true;
            door(w, rng, c[0], c[1], g[2], g[3], cell, floor);
            stack.push(new int[] {g[0], g[1]});
        }
        // a few extra doors make loops
        for (int k = 0; k < n; k++) {
            int cx = rng.nextInt(n), cz = rng.nextInt(n);
            int[] d = steps[rng.nextInt(4)];
            if (cx + d[0] >= 0 && cz + d[1] >= 0 && cx + d[0] < n && cz + d[1] < n) {
                door(w, rng, cx, cz, d[0], d[1], cell, floor);
            }
        }
        for (int k = 0; k < s; k++) {
            int x = rng.nextInt(s), z = rng.nextInt(s);
            if (w.getBlockState(new BlockPos(x, floor + 1, z)).getBlock() == Blocks.air) {
                IBlockState p = prop(rng);
                if (p != null) {
                    w.set(x, floor + 1, z, p);
                }
            }
        }
    }

    private static void door(TestWorld w, Random rng, int cx, int cz, int dx, int dz, int cell, int floor) {
        int bx = cx * (cell + 1), bz = cz * (cell + 1);
        int wide = 1 + rng.nextInt(2);
        int off = 1 + rng.nextInt(cell - wide + 1);
        for (int k = 0; k < wide; k++) {
            int x, z;
            if (dx != 0) {
                x = dx > 0 ? bx + cell + 1 : bx;
                z = bz + off + k;
            } else {
                z = dz > 0 ? bz + cell + 1 : bz;
                x = bx + off + k;
            }
            w.fill(x, floor + 1, z, x, floor + 2, z, Blocks.air.getDefaultState());
            int r = rng.nextInt(10);
            if (r == 0) {
                w.set(x, floor + 1, z, Blocks.stone_slab.getDefaultState());
            } else if (r == 1) {
                w.set(x, floor + 1, z, Blocks.carpet.getDefaultState());
            }
        }
    }

    /** A flat floor strewn with single blocks, slabs, fences and panes. */
    private static void clutter(TestWorld w, Random rng) {
        int s = SIZE, floor = 8;
        w.fill(0, 5, 0, s - 1, floor, s - 1, TestWorld.stone());
        int density = 15 + rng.nextInt(25);
        for (int x = 0; x < s; x++) {
            for (int z = 0; z < s; z++) {
                if (rng.nextInt(100) < density) {
                    IBlockState p = prop(rng);
                    if (p != null) {
                        w.set(x, floor + 1, z, p);
                        if (p.getBlock() == Blocks.stone && rng.nextInt(3) == 0) {
                            w.set(x, floor + 2, z, TestWorld.stone());
                        }
                    }
                }
                if (rng.nextInt(100) < 4) {
                    w.set(x, floor + 3, z, TestWorld.stone()); // a low beam
                }
            }
        }
    }

    /** A pit with ladders up its walls, ledges and a stair of blocks, like the mines. */
    private static void mine(TestWorld w, Random rng) {
        int s = SIZE, rim = 16;
        w.fill(0, 5, 0, s - 1, rim, s - 1, TestWorld.stone());
        int x0 = 4 + rng.nextInt(4), z0 = 4 + rng.nextInt(4), x1 = s - 5 - rng.nextInt(4), z1 = s - 5 - rng.nextInt(4);
        int bottom = 7 + rng.nextInt(3);
        w.fill(x0, bottom + 1, z0, x1, rim, z1, Blocks.air.getDefaultState());
        // ladders on one or more walls
        int walls = 1 + rng.nextInt(3);
        for (int k = 0; k < walls; k++) {
            int side = rng.nextInt(4), wide = 1 + rng.nextInt(3);
            int from = bottom + 1 + (rng.nextInt(4) == 0 ? 1 : 0);
            for (int i = 0; i < wide; i++) {
                if (side == 0) {
                    int z = z0 + 1 + rng.nextInt(z1 - z0 - 1);
                    w.fill(x0, from, z, x0, rim, z, TestWorld.ladderOn(EnumFacing.WEST));
                } else if (side == 1) {
                    int z = z0 + 1 + rng.nextInt(z1 - z0 - 1);
                    w.fill(x1, from, z, x1, rim, z, TestWorld.ladderOn(EnumFacing.EAST));
                } else if (side == 2) {
                    int x = x0 + 1 + rng.nextInt(x1 - x0 - 1);
                    w.fill(x, from, z0, x, rim, z0, TestWorld.ladderOn(EnumFacing.NORTH));
                } else {
                    int x = x0 + 1 + rng.nextInt(x1 - x0 - 1);
                    w.fill(x, from, z1, x, rim, z1, TestWorld.ladderOn(EnumFacing.SOUTH));
                }
            }
        }
        // lumps on the floor of the pit, as half-mined blocks leave it
        for (int k = 0; k < (x1 - x0) * (z1 - z0) / 6; k++) {
            int x = x0 + 1 + rng.nextInt(x1 - x0 - 1), z = z0 + 1 + rng.nextInt(z1 - z0 - 1);
            int h = 1 + rng.nextInt(2);
            w.fill(x, bottom + 1, z, x, bottom + h, z, TestWorld.stone());
        }
        // sometimes a stair of blocks up one wall
        if (rng.nextBoolean()) {
            for (int i = 0; bottom + 1 + i <= rim && x0 + 1 + i < x1; i++) {
                w.fill(x0 + 1 + i, bottom + 1, z1 - 1, x0 + 1 + i, bottom + 1 + i, z1 - 1, TestWorld.stone());
            }
        }
    }

    /** A floor with gaps a block or two wide over a deep drop. */
    private static void gaps(TestWorld w, Random rng) {
        int s = SIZE, floor = 14;
        w.fill(0, 5, 0, s - 1, floor, s - 1, TestWorld.stone());
        int n = 6 + rng.nextInt(10);
        for (int k = 0; k < n; k++) {
            boolean alongX = rng.nextBoolean();
            int at = 2 + rng.nextInt(s - 4), from = rng.nextInt(s), len = 3 + rng.nextInt(12);
            for (int i = from; i < Math.min(s, from + len); i++) {
                int x = alongX ? i : at, z = alongX ? at : i;
                w.fill(x, 6, z, x, floor, z, Blocks.air.getDefaultState());
            }
        }
        for (int k = 0; k < s * 2; k++) {
            int x = rng.nextInt(s), z = rng.nextInt(s);
            if (w.getBlockState(new BlockPos(x, floor, z)).getBlock() != Blocks.air
                    && rng.nextInt(4) == 0) {
                w.set(x, floor + 1, z, prop(rng) == null ? Blocks.carpet.getDefaultState() : TestWorld.stone());
            }
        }
    }

    /** Hills built of stairs and slabs instead of whole blocks. */
    private static void stairs(TestWorld w, Random rng) {
        int s = SIZE;
        double a = rng.nextDouble() * 6;
        for (int x = 0; x < s; x++) {
            for (int z = 0; z < s; z++) {
                int h = 9 + (int) Math.round(2.5 * Math.sin(x * 0.25 + a) * Math.cos(z * 0.22));
                w.fill(x, 5, z, x, h, z, TestWorld.stone());
                int r = rng.nextInt(100);
                if (r < 25) {
                    w.set(x, h + 1, z, Blocks.stone_slab.getDefaultState());
                } else if (r < 45) {
                    w.set(x, h + 1, z, stair(rng));
                } else if (r < 50) {
                    w.set(x, h + 1, z, Blocks.oak_fence.getDefaultState());
                }
            }
        }
    }

    static BlockPos standable(TestWorld w, Random rng, int size) {
        for (int tries = 0; tries < 300; tries++) {
            int x = rng.nextInt(size), z = rng.nextInt(size);
            for (int y = 26; y > 5; y--) {
                BlockPos p = new BlockPos(x, y, z);
                if (Pathfinder.canStand(w, p) && !Pathfinder.isLadder(w, p)) {
                    return p;
                }
            }
        }
        return null;
    }
}
