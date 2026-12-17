package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.BlockSign;
import net.minecraft.block.BlockWallSign;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Where a sign really is, where to stand to click it, and where on it to look.
 *
 * A sign on a wall is a thin plate on one side of its block. Looking at the
 * middle of the block, as Auto Mine used to, goes past it from the side, and a
 * spot that is near enough can be behind the wall. It is also easy to mark the
 * wall instead of the sign, and then the bot clicked on a wall.
 */
final class SignFinder {

    static final String[] SHOP = {"hakke", "pickaxe", "pikaxe", "pick axe"};
    static final String[] BIN = {"skrald", "affald", "trash", "disposal", "deposit", "diposit"};

    /** From the eyes to the sign. The game allows 4.5. */
    static final double REACH = 3.8;
    private static final double EYES = 1.62;
    private static final double[] PARTS = {0.5, 0.25, 0.75, 0.08, 0.92};

    private SignFinder() {
    }

    static boolean isSign(World w, BlockPos p) {
        return w.getBlockState(p).getBlock() instanceof BlockSign;
    }

    /**
     * What to click when {@code marked} was the place the player chose. A sign,
     * a chest or anything else that does something is taken at its word. For a
     * plain block it is the sign hanging on it, or the nearest one within two
     * blocks, best of all one that says what it should.
     */
    static BlockPos find(World w, BlockPos marked, String[] words) {
        if (isSign(w, marked) || w.getTileEntity(marked) != null || doesSomething(w, marked)) {
            return marked;
        }
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos p = marked.add(dx, dy, dz);
                    if (!isSign(w, p)) {
                        continue;
                    }
                    double score = Math.sqrt(dx * dx + dy * dy + dz * dz) + (says(w, p, words) ? -8 : 0)
                            + (marked.equals(hangsOn(w, p)) ? -4 : 0);
                    if (score < bestScore) {
                        bestScore = score;
                        best = p;
                    }
                }
            }
        }
        if (best != null) {
            return best;
        }
        // Moved a little further off: only one that says so will do.
        List<TileEntity> all = w.loadedTileEntityList;
        if (all != null) {
            for (TileEntity t : all) {
                if (t instanceof TileEntitySign && t.getPos().distanceSq(marked) < Math.min(bestScore, 12 * 12)
                        && says(w, t.getPos(), words)) {
                    bestScore = t.getPos().distanceSq(marked);
                    best = t.getPos();
                }
            }
        }
        return best == null ? marked : best;
    }

    private static boolean doesSomething(World w, BlockPos p) {
        Block b = w.getBlockState(p).getBlock();
        return b instanceof net.minecraft.block.BlockButton || b instanceof net.minecraft.block.BlockLever
                || b instanceof net.minecraft.block.BlockCauldron || b instanceof net.minecraft.block.BlockWorkbench
                || b instanceof net.minecraft.block.BlockAnvil;
    }

    private static BlockPos hangsOn(World w, BlockPos sign) {
        IBlockState s = w.getBlockState(sign);
        return s.getBlock() instanceof BlockWallSign
                ? sign.offset(((EnumFacing) s.getValue(BlockWallSign.FACING)).getOpposite()) : sign.down();
    }

    static boolean says(World w, BlockPos p, String[] words) {
        TileEntity t = w.getTileEntity(p);
        if (!(t instanceof TileEntitySign)) {
            return false;
        }
        StringBuilder sb = new StringBuilder();
        for (IChatComponent line : ((TileEntitySign) t).signText) {
            if (line != null) {
                sb.append(line.getUnformattedText()).append(' ');
            }
        }
        String text = sb.toString().replaceAll("§.", "").toLowerCase();
        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A point on the block that can be seen from {@code eye} and is near enough
     * to click, the middle of it if that is one. Null when there is none.
     */
    static Vec3 aim(World w, Vec3 eye, BlockPos p) {
        Block b = w.getBlockState(p).getBlock();
        b.setBlockBoundsBasedOnState(w, p);
        double x0 = b.getBlockBoundsMinX(), y0 = b.getBlockBoundsMinY(), z0 = b.getBlockBoundsMinZ();
        double xs = b.getBlockBoundsMaxX() - x0, ys = b.getBlockBoundsMaxY() - y0, zs = b.getBlockBoundsMaxZ() - z0;
        for (double fy : PARTS) {
            for (double fx : PARTS) {
                for (double fz : PARTS) {
                    Vec3 at = new Vec3(p.getX() + x0 + xs * fx, p.getY() + y0 + ys * fy, p.getZ() + z0 + zs * fz);
                    if (eye.distanceTo(at) > REACH) {
                        continue;
                    }
                    MovingObjectPosition hit = w.rayTraceBlocks(eye, at, false, false, false);
                    if (hit != null && p.equals(hit.getBlockPos())) {
                        return at;
                    }
                }
            }
        }
        return null;
    }

    /**
     * The places to stand and click {@code p} from, best first: near the player,
     * a couple of blocks off and straight in front of the sign.
     */
    static List<BlockPos> spots(World w, final BlockPos p, final BlockPos from, Collection<BlockPos> not) {
        final IBlockState s = w.getBlockState(p);
        final EnumFacing front = s.getBlock() instanceof BlockWallSign
                ? (EnumFacing) s.getValue(BlockWallSign.FACING) : null;
        List<BlockPos> out = new ArrayList<BlockPos>();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -4; dy <= 2; dy++) {
                    BlockPos c = p.add(dx, dy, dz);
                    if (not.contains(c) || Pathfinder.isLadder(w, c) || !Pathfinder.canStand(w, c)
                            || Pathfinder.isWater(w, c)) {
                        continue;
                    }
                    if (aim(w, new Vec3(c.getX() + 0.5, c.getY() + EYES, c.getZ() + 0.5), p) != null) {
                        out.add(c);
                    }
                }
            }
        }
        Collections.sort(out, new Comparator<BlockPos>() {
            @Override
            public int compare(BlockPos a, BlockPos b) {
                return Double.compare(cost(a), cost(b));
            }

            private double cost(BlockPos c) {
                double x = c.getX() - p.getX(), z = c.getZ() - p.getZ(), far = Math.sqrt(x * x + z * z);
                double cost = Math.sqrt(c.distanceSq(from)) + 1.5 * Math.abs(far - 2.0);
                if (front != null && far > 0) {
                    cost += 4 * (1 - (x * front.getFrontOffsetX() + z * front.getFrontOffsetZ()) / far);
                }
                return cost;
            }
        });
        return out;
    }
}
