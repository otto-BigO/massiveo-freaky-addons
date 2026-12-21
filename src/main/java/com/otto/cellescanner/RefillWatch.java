package com.otto.cellescanner;

import net.minecraft.util.BlockPos;
import net.minecraft.world.World;

import java.util.Arrays;
import java.util.Collection;

/**
 * Sees a mine being filled up again, from the blocks alone.
 *
 * It remembers what stood open in the box and counts what has turned solid since,
 * so it does not matter how deep the bot is, where it stands, or what the server
 * says in the chat. A chunk that is not here says nothing: what was open before it
 * went is still remembered, and is compared when it is back.
 */
final class RefillWatch {

    /** A box bigger than this is looked at in every second, third... block. */
    private static final int MOST = 2000;
    /** A refill comes in pieces. All that came back within this long counts as one. */
    private static final long TOGETHER = 3000;
    /** Fewer than this can be the server putting back a few, or somebody building. */
    private static final int LEAST = 8;
    /** Nobody places this many within TOGETHER. */
    private static final int MANY = 30;

    private static final byte UNKNOWN = 0, OPEN = 1, SOLID = 2;

    private World world;
    private int[] box = new int[0];
    private int step;
    private byte[] state = new byte[0];
    private long[] backAt = new long[0];

    /** How many came back, the last time it said yes. */
    int came;

    /**
     * Look now. True once for each refill.
     *
     * @param bounds minX, maxX, minY, maxY, minZ, maxZ
     * @param not    blocks the server put back one at a time: those are no refill
     */
    boolean look(World w, int[] bounds, Collection<BlockPos> not, long now) {
        int lx = bounds[1] - bounds[0] + 1, ly = bounds[3] - bounds[2] + 1, lz = bounds[5] - bounds[4] + 1;
        if (w != world || !Arrays.equals(box, bounds)) {
            world = w;
            box = bounds.clone();
            long all = (long) lx * ly * lz;
            step = (int) Math.max(1, (all + MOST - 1) / MOST);
            int n = (int) ((all + step - 1) / step);
            state = new byte[n];
            backAt = new long[n];
        }
        int open = 0, back = 0;
        for (int i = 0; i < state.length; i++) {
            long at = (long) i * step;
            BlockPos p = new BlockPos(bounds[0] + (int) (at % lx), bounds[2] + (int) (at / lx / lz),
                    bounds[4] + (int) (at / lx % lz));
            if (!w.isBlockLoaded(p, false)) {
                continue;
            }
            if (w.isAirBlock(p)) {
                state[i] = OPEN;
                backAt[i] = 0;
                open++;
                continue;
            }
            if (state[i] == OPEN && !not.contains(p)) {
                backAt[i] = now;
            }
            state[i] = SOLID;
            if (backAt[i] > 0 && now - backAt[i] <= TOGETHER) {
                back++;
            }
        }
        if (back < LEAST || back < 0.6 * (back + open) && (long) back * step < MANY) {
            return false;
        }
        came = back;
        Arrays.fill(backAt, 0);
        return true;
    }
}
