package com.otto.cellescanner;

import net.minecraft.block.BlockLadder;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;
import net.minecraft.world.chunk.IChunkProvider;

import java.util.HashMap;

/**
 * A World that is nothing but a map of blocks, for running the pathfinder
 * outside the game. It is made without its constructor ever running, since
 * the real one wants a save folder, a dimension and a profiler.
 */
public class TestWorld extends World {

    private HashMap<BlockPos, IBlockState> blocks;
    /** Block lookups since this was last zeroed: what a search really costs. */
    public long lookups;
    /** Chunks outside these block bounds count as not loaded. Null means everything is loaded. */
    private int[] loadedBounds;

    protected TestWorld() {
        super(null, null, null, null, true);
    }

    public static void boot() {
        try {
            Bootstrap.register();
        } catch (Throwable t) {
            // Stats need the Forge loader; blocks and items are registered before that.
        }
    }

    public static TestWorld create() {
        try {
            // Looked up by name so the compiler does not warn about it on every build.
            Class<?> unsafe = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field f = unsafe.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            TestWorld w = (TestWorld) unsafe.getMethod("allocateInstance", Class.class)
                    .invoke(f.get(null), TestWorld.class);
            w.blocks = new HashMap<BlockPos, IBlockState>();
            return w;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    protected IChunkProvider createChunkProvider() {
        return null;
    }

    @Override
    protected int getRenderDistanceChunks() {
        return 8;
    }

    @Override
    public IBlockState getBlockState(BlockPos pos) {
        lookups++;
        if (loadedBounds != null && !isBlockLoaded(pos, false)) {
            return Blocks.air.getDefaultState();
        }
        IBlockState s = blocks.get(pos);
        return s == null ? Blocks.air.getDefaultState() : s;
    }

    @Override
    public boolean isBlockLoaded(BlockPos pos, boolean allowEmpty) {
        if (loadedBounds == null) {
            return true;
        }
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        return cx >= loadedBounds[0] >> 4 && cx <= loadedBounds[1] >> 4
                && cz >= loadedBounds[2] >> 4 && cz <= loadedBounds[3] >> 4;
    }

    /** Only chunks touching x1..x2, z1..z2 are loaded; the rest reads as empty air, as on a client. */
    public TestWorld loadedOnly(int x1, int x2, int z1, int z2) {
        loadedBounds = new int[] {x1, x2, z1, z2};
        return this;
    }

    private HashMap<BlockPos, net.minecraft.tileentity.TileEntity> tiles;

    @Override
    public net.minecraft.tileentity.TileEntity getTileEntity(BlockPos pos) {
        return tiles == null ? null : tiles.get(pos);
    }

    /** A sign on a wall, its front towards {@code front}, with something written on it. */
    public TestWorld wallSign(BlockPos p, EnumFacing front, String text) {
        set(p.getX(), p.getY(), p.getZ(), Blocks.wall_sign.getDefaultState()
                .withProperty(net.minecraft.block.BlockWallSign.FACING, front));
        net.minecraft.tileentity.TileEntitySign t = new net.minecraft.tileentity.TileEntitySign();
        t.signText[1] = new net.minecraft.util.ChatComponentText(text);
        t.setPos(p);
        if (tiles == null) {
            tiles = new HashMap<BlockPos, net.minecraft.tileentity.TileEntity>();
        }
        tiles.put(p, t);
        return this;
    }

    @Override
    public boolean isAirBlock(BlockPos pos) {
        return getBlockState(pos).getBlock() == Blocks.air;
    }

    public TestWorld set(int x, int y, int z, IBlockState s) {
        BlockPos p = new BlockPos(x, y, z);
        if (s == null || s.getBlock() == Blocks.air) {
            blocks.remove(p);
        } else {
            blocks.put(p, s);
        }
        return this;
    }

    public TestWorld fill(int x1, int y1, int z1, int x2, int y2, int z2, IBlockState s) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    set(x, y, z, s);
                }
            }
        }
        return this;
    }

    public static IBlockState stone() {
        return Blocks.stone.getDefaultState();
    }

    public static IBlockState air() {
        return Blocks.air.getDefaultState();
    }

    /** A ladder hanging on the block in direction {@code wall} from its own cell. */
    public static IBlockState ladderOn(EnumFacing wall) {
        return Blocks.ladder.getDefaultState().withProperty(BlockLadder.FACING, wall.getOpposite());
    }
}
