package com.otto.cellescanner;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.network.play.server.S21PacketChunkData;
import net.minecraft.network.play.server.S22PacketMultiBlockChange;
import net.minecraft.network.play.server.S23PacketBlockChange;
import net.minecraft.network.play.server.S26PacketMapChunkBulk;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * What the server says to each block a bot breaks.
 *
 * The game takes a block away the moment it has been dug, without waiting for the
 * server. The server answers every one: air when it agrees, the block when it does
 * not. When it never got that far (it turned the dig down in silence) there is no
 * answer, and the block is still there, only not on this screen: a ghost. The game
 * cannot see one, so it is told from the answer that did not come.
 *
 * It only listens, it sends nothing. A ghost is put back in this client's world, so
 * the bot sees it, walks round it and digs it again like any other block. Should the
 * answer come after all, the game takes the block away again by itself.
 */
final class BlockEcho {

    static final class Verdict {
        final BlockPos pos;
        /** Taken away here and never on the server, against put back by the server. */
        final boolean ghost;

        Verdict(BlockPos pos, boolean ghost) {
            this.pos = pos;
            this.ghost = ghost;
        }
    }

    private static final class Broken {
        final IBlockState was;
        final long at;

        Broken(IBlockState was, long at) {
            this.was = was;
            this.at = at;
        }
    }

    /** One block as the server says it is, or with no block: a whole chunk was sent, look for yourself. */
    private static final class Heard {
        final BlockPos pos;
        final boolean air;
        final long at = System.currentTimeMillis();

        Heard(BlockPos pos, IBlockState state) {
            this.pos = pos;
            this.air = state != null && state.getBlock() == Blocks.air;
        }
    }

    private static final String NAME = "cellescanner_echo";
    /** An answer is late after this, or after four times what they usually take. */
    private static final long LATE = 1200, LATEST = 6000;
    /** The server answers in order, so an answer to a block broken this much later settles it. */
    private static final long ORDER = 150;

    private final ConcurrentLinkedQueue<Heard> heard = new ConcurrentLinkedQueue<Heard>();
    private final Map<BlockPos, Broken> waiting = new LinkedHashMap<BlockPos, Broken>();
    /** Blocks the server took away that nobody had said were broken yet, and when. */
    private final Map<BlockPos, Long> early = new LinkedHashMap<BlockPos, Long>();
    /** The game digs with the real key held, and the bot sees it up to a tick or two later. */
    private static final long EARLY = 250;
    private World world;
    private volatile long lastPacket;
    /** When the bot last asked. Nobody asking for this long: nothing is kept for them. */
    private volatile long lastTick;
    private static final long NOBODY = 3000;
    private long chunkAt;
    /** How long an answer takes, or 0 while none has come. With none ever, silence means nothing. */
    private double usual;

    private final class Ear extends ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            try {
                lastPacket = System.currentTimeMillis();
                if (lastPacket - lastTick > NOBODY) {
                    // the bot is off: not even listening
                } else if (msg instanceof S23PacketBlockChange) {
                    S23PacketBlockChange p = (S23PacketBlockChange) msg;
                    heard.add(new Heard(p.getBlockPosition(), p.getBlockState()));
                } else if (msg instanceof S22PacketMultiBlockChange) {
                    for (S22PacketMultiBlockChange.BlockUpdateData d : ((S22PacketMultiBlockChange) msg).getChangedBlocks()) {
                        heard.add(new Heard(d.getPos(), d.getBlockState()));
                    }
                } else if (msg instanceof S21PacketChunkData || msg instanceof S26PacketMapChunkBulk) {
                    heard.add(new Heard(null, null));
                }
            } catch (Throwable t) {
                // never in the way of the game's own handling of the packet
            }
            super.channelRead(ctx, msg);
        }
    }

    /** Listen on this connection. Called every tick, does something once. */
    private void listen(Minecraft mc) {
        try {
            ChannelPipeline line = mc.getNetHandler().getNetworkManager().channel().pipeline();
            if (line.get(NAME) == null && line.get("packet_handler") != null) {
                line.addBefore("packet_handler", NAME, new Ear());
                usual = 0;
            }
        } catch (Exception e) {
            // on the way out of the server
        }
    }

    /** A block has just gone here. */
    void broke(BlockPos pos, IBlockState was) {
        // The answer can be here first. Waiting for a second one, that never came,
        // put a block back that was gone, and it was dug three times over.
        if (early.remove(pos) != null) {
            return;
        }
        waiting.put(new BlockPos(pos), new Broken(was, System.currentTimeMillis()));
    }

    /** Is there a block in here the server has not answered yet? After this long it is not waited for. */
    boolean unsure(AxisAlignedBB box) {
        long now = System.currentTimeMillis();
        for (Map.Entry<BlockPos, Broken> e : waiting.entrySet()) {
            BlockPos p = e.getKey();
            if (now - e.getValue().at < LATE + 300 && box.intersectsWith(new AxisAlignedBB(p, p.add(1, 1, 1)))) {
                return true;
            }
        }
        return false;
    }

    void forget() {
        waiting.clear();
        early.clear();
    }

    /** Every tick: what turned out not to be broken after all. The ghosts are back in the world by then. */
    List<Verdict> tick(Minecraft mc) {
        long asked = System.currentTimeMillis();
        boolean away = asked - lastTick > NOBODY;
        lastTick = asked;
        if (world != mc.theWorld || away) {
            world = mc.theWorld;
            heard.clear();
            waiting.clear();
            early.clear();
            chunkAt = 0;
        }
        listen(mc);
        List<Verdict> out = new ArrayList<Verdict>();
        for (Iterator<Long> it = early.values().iterator(); it.hasNext();) {
            if (asked - it.next() > EARLY) {
                it.remove();
            }
        }
        long settled = 0; // everything broken before this has had its turn
        for (Heard h; (h = heard.poll()) != null;) {
            if (h.pos == null) {
                chunkAt = h.at;
                continue;
            }
            Broken b = waiting.get(h.pos);
            if (b == null) {
                if (h.air) {
                    early.put(h.pos, h.at);
                } else {
                    early.remove(h.pos);
                }
                continue;
            }
            waiting.remove(h.pos);
            settled = Math.max(settled, b.at);
            if (h.air) {
                double took = Math.max(0, h.at - b.at);
                usual = usual == 0 ? Math.max(1, took) : usual * 0.8 + took * 0.2;
            } else {
                out.add(new Verdict(h.pos, false));
            }
        }
        long now = System.currentTimeMillis();
        if (chunkAt > 0 && now - chunkAt > 200) {
            // Whole chunks came, and are in the world by now. What is solid came back.
            for (Iterator<Map.Entry<BlockPos, Broken>> it = waiting.entrySet().iterator(); it.hasNext();) {
                Map.Entry<BlockPos, Broken> e = it.next();
                if (e.getValue().at < chunkAt && !mc.theWorld.isAirBlock(e.getKey())) {
                    out.add(new Verdict(e.getKey(), false));
                    it.remove();
                }
            }
            chunkAt = 0;
        }
        long late = (long) Math.min(LATEST, Math.max(LATE, usual * 4));
        for (Iterator<Map.Entry<BlockPos, Broken>> it = waiting.entrySet().iterator(); it.hasNext();) {
            Map.Entry<BlockPos, Broken> e = it.next();
            Broken b = e.getValue();
            // Late only counts when something else has come through since: a server
            // that stands still answers nothing, and has refused nothing.
            boolean overdue = now - b.at > late && lastPacket > b.at + late;
            if (usual == 0 || !(overdue || settled > b.at + ORDER)) {
                continue;
            }
            BlockPos p = e.getKey();
            if (mc.theWorld.isAirBlock(p)) {
                if (mc.thePlayer.getEntityBoundingBox().intersectsWith(new AxisAlignedBB(p, p.add(1, 1, 1)))) {
                    continue; // standing in it: the server is about to move us out
                }
                mc.theWorld.setBlockState(p, b.was, 3);
            }
            out.add(new Verdict(p, true));
            it.remove();
        }
        return out;
    }
}
