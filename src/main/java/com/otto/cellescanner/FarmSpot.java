package com.otto.cellescanner;

import net.minecraft.util.BlockPos;

/** A place Farm Bot stands and harvests from: plain values, because it is written to the config. */
public class FarmSpot {

    public String name = "";
    public int x, y, z;
    public int dimension;
    public String server = "";

    public FarmSpot() {
    }

    FarmSpot(String name, BlockPos p, int dimension, String server) {
        this.name = name;
        this.x = p.getX();
        this.y = p.getY();
        this.z = p.getZ();
        this.dimension = dimension;
        this.server = server;
    }

    BlockPos pos() {
        return new BlockPos(x, y, z);
    }
}
