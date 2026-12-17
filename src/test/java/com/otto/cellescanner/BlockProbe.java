package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Every block: what the pathfinder reads from it against what a player bumps into. */
public class BlockProbe {
    public static void main(String[] a) {
        TestWorld.boot();
        for (Object o : Block.blockRegistry) {
            Block b = (Block) o;
            TestWorld w = TestWorld.create();
            BlockPos p = new BlockPos(0, 10, 0);
            IBlockState s = b.getDefaultState();
            w.set(0, 10, 0, s);
            try {
                AxisAlignedBB one = b.getCollisionBoundingBox(w, p, s);
                List<AxisAlignedBB> all = new ArrayList<AxisAlignedBB>();
                b.addCollisionBoxesToList(w, p, s, new AxisAlignedBB(-1, 9, -1, 2, 12, 2), all, null);
                double h1 = one == null ? 0 : one.maxY - 10, h2 = 0, area = 0;
                for (AxisAlignedBB x : all) {
                    h2 = Math.max(h2, x.maxY - 10);
                }
                boolean pass = Pathfinder.passable(w, p), floor = Pathfinder.canWalkOn(w, p);
                boolean blocksPlayer = h2 > 0.6; // more than a step: a player is stopped by it
                // Wrong: passable but stops a player; a floor at a height nothing is at.
                if (pass && blocksPlayer || floor && (h2 < 0.5 || h2 > 1.0)) {
                    System.out.println(String.format("%-28s pass=%-5b floor=%-5b oneBox=%.3f realBoxes=%.3f n=%d",
                            Block.blockRegistry.getNameForObject(b), pass, floor, h1, h2, all.size()));
                }
            } catch (Throwable t) {
                System.out.println(Block.blockRegistry.getNameForObject(b) + " threw " + t);
            }
        }
    }
}
