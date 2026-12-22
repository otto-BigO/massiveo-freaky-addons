package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Blok ESP: the blocks the player has chosen, seen through walls, and if asked
 * for the things lying on the ground too. Came from FastPlace.
 *
 * The world is read a few chunks at a time, nearest first, so it never costs a
 * frame, and what was found is kept for each chunk. Before something is drawn it
 * is looked up again, so a block that has been broken is gone at once; a new one
 * is there after the next time round, within a second or two.
 *
 * Blocks of the same colour side by side are drawn as one shape. A vein is one
 * vein, and a double chest one chest.
 */
public final class BlockEsp {

    public static final BlockEsp INSTANCE = new BlockEsp();

    static final List<String> DEFAULTS = Arrays.asList(
            "minecraft:chest", "minecraft:ender_chest", "minecraft:diamond_ore", "minecraft:mob_spawner");

    /** Offered in the window besides the blocks in the bag. */
    static final List<String> COMMON = Arrays.asList(
            "minecraft:chest", "minecraft:trapped_chest", "minecraft:ender_chest", "minecraft:furnace",
            "minecraft:hopper", "minecraft:dispenser", "minecraft:dropper", "minecraft:anvil:0",
            "minecraft:enchanting_table", "minecraft:iron_ore", "minecraft:gold_ore", "minecraft:diamond_ore",
            "minecraft:emerald_ore", "minecraft:redstone_ore", "minecraft:lapis_ore", "minecraft:coal_ore",
            "minecraft:quartz_ore", "minecraft:mob_spawner", "minecraft:diamond_block", "minecraft:gold_block",
            "minecraft:iron_block", "minecraft:emerald_block", "minecraft:obsidian", "minecraft:beacon",
            "minecraft:sign", "minecraft:iron_door", "minecraft:ladder");

    private static final int CHUNKS_PER_TICK = 3;
    private static final int MAX_DRAWN = 2500;
    private static final int MAX_LABELS = 24;
    private static final int MAX_TRACERS = 64;

    private static final class Info {
        final String name;
        private final String entry;
        private final Block block;
        private int color, at = -1;

        Info(String name, String entry, Block block) {
            this.name = name;
            this.entry = entry;
            this.block = block;
        }

        /** Its colour in the theme in use. Looked up again only when something about those has changed. */
        int color() {
            if (at != stamp) {
                at = stamp;
                color = Marks.live.named(Marks.Of.BLOCK, entry, colorOf(block));
            }
            return color;
        }
    }

    private static final class Hit {
        final BlockPos pos;
        final Block block;
        final Info info;
        final int variant; // what it had to be, or -1 when any will do

        Hit(BlockPos pos, Block block, Info info, int variant) {
            this.pos = pos;
            this.block = block;
            this.info = info;
            this.variant = variant;
        }
    }

    private static final class Drawn {
        final AxisAlignedBB box; // from the camera
        final String name;
        final int color;
        final double dist;
        boolean inView;
        BlockPos pos;            // set for a whole cube, which can join with its neighbours
        int open = 0x3F;         // the sides that do not

        Drawn(AxisAlignedBB box, String name, int color, double dist) {
            this.box = box;
            this.name = name;
            this.color = color;
            this.dist = dist;
        }
    }

    private static int stamp;
    private static long looks;
    private static Marks looked;

    /** Whether the theme has other colours for blocks than it had the last time. */
    private static void stamp() {
        long now = 7;
        for (int i = ThemeKey.BLOCK_CHEST.ordinal(); i <= ThemeKey.BLOCK_PLAIN.ordinal(); i++) {
            now = now * 31 + ThemeKey.values()[i].get();
        }
        if (now != looks || looked != Marks.live) {
            looks = now;
            looked = Marks.live;
            stamp++;
        }
    }

    private final Map<Long, List<Hit>> chunks = new HashMap<Long, List<Hit>>();
    private final ArrayDeque<Long> queue = new ArrayDeque<Long>();
    private final IdentityHashMap<Block, Info> any = new IdentityHashMap<Block, Info>();
    private final IdentityHashMap<Block, Info[]> variants = new IdentityHashMap<Block, Info[]>();
    private final Map<Long, Integer> joined = new HashMap<Long, Integer>();
    private World lastWorld;
    private int rest = 0;

    private BlockEsp() {
    }

    /** Start looking from scratch: the choice or the distance was changed. */
    public void rescan() {
        chunks.clear();
        queue.clear();
        rest = 0;
    }

    // ---------------------------------------------------------------- what to look for

    /** The blocks an item stands for. Mostly its own, but a sign on the wall has no item. */
    static List<Block> blocksOf(Item item) {
        if (item == Items.sign) {
            return Arrays.<Block>asList(Blocks.standing_sign, Blocks.wall_sign);
        }
        if (item == Items.iron_door) {
            return Arrays.<Block>asList(Blocks.iron_door);
        }
        if (item == Items.oak_door) {
            return Arrays.<Block>asList(Blocks.oak_door);
        }
        if (item == Items.brewing_stand) {
            return Arrays.<Block>asList(Blocks.brewing_stand);
        }
        if (item == Items.cauldron) {
            return Arrays.<Block>asList(Blocks.cauldron);
        }
        if (item == Items.bed) {
            return Arrays.<Block>asList(Blocks.bed);
        }
        Block b = item == null ? null : Block.getBlockFromItem(item);
        if (b == null || b == Blocks.air) {
            return Collections.<Block>emptyList();
        }
        if (b == Blocks.redstone_ore) {
            return Arrays.asList(b, Blocks.lit_redstone_ore);
        }
        if (b == Blocks.furnace) {
            return Arrays.asList(b, Blocks.lit_furnace);
        }
        return Collections.singletonList(b);
    }

    /** The entry for a block in the hand, or null when it is not something that can be placed. */
    static String keyOf(ItemStack s) {
        if (s == null || blocksOf(s.getItem()).isEmpty()) {
            return null;
        }
        String k = DropList.key(new ItemStack(s.getItem(), 1, s.getMetadata()));
        return k;
    }

    static int colorOf(Block b) {
        if (b == Blocks.chest) return ThemeKey.BLOCK_CHEST.get();
        if (b == Blocks.trapped_chest) return ThemeKey.BLOCK_TRAPPED.get();
        if (b == Blocks.ender_chest) return ThemeKey.BLOCK_ENDER.get();
        if (b == Blocks.diamond_ore || b == Blocks.diamond_block) return ThemeKey.BLOCK_DIAMOND.get();
        if (b == Blocks.emerald_ore || b == Blocks.emerald_block) return ThemeKey.BLOCK_EMERALD.get();
        if (b == Blocks.gold_ore || b == Blocks.gold_block) return ThemeKey.BLOCK_GOLD.get();
        if (b == Blocks.iron_ore || b == Blocks.iron_block) return ThemeKey.BLOCK_IRON.get();
        if (b == Blocks.redstone_ore || b == Blocks.lit_redstone_ore) return ThemeKey.BLOCK_REDSTONE.get();
        if (b == Blocks.lapis_ore || b == Blocks.lapis_block) return ThemeKey.BLOCK_LAPIS.get();
        if (b == Blocks.mob_spawner) return ThemeKey.BLOCK_SPAWNER.get();
        if (b == Blocks.obsidian) return ThemeKey.BLOCK_OBSIDIAN.get();
        MapColor m = b.getMaterial().getMaterialMapColor();
        // Lifted until it can be seen: stone and coal are near black on a map.
        return PlayerEsp.readable(m == null || m.colorValue == 0 ? ThemeKey.BLOCK_PLAIN.get() : m.colorValue);
    }

    private void buildLookup(CelleConfig cfg) {
        any.clear();
        variants.clear();
        for (String entry : cfg.blockEspBlocks) {
            ItemStack s = DropList.stackOf(entry);
            if (s == null) {
                continue;
            }
            for (Block b : blocksOf(s.getItem())) {
                Info info = new Info(s.getDisplayName(), entry, b);
                if (!s.getItem().getHasSubtypes() || s.getMetadata() > 15) {
                    any.put(b, info);
                    continue;
                }
                Info[] row = variants.get(b);
                if (row == null) {
                    variants.put(b, row = new Info[16]);
                }
                row[s.getMetadata()] = info;
            }
        }
    }

    private static int variantOf(Block b, IBlockState st) {
        try {
            return b.damageDropped(st);
        } catch (Throwable t) {
            return -1;
        }
    }

    // ---------------------------------------------------------------- looking

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        World w = mc.theWorld;
        if (cfg == null || !cfg.blockEspEnabled || w == null || mc.thePlayer == null || cfg.blockEspBlocks.isEmpty()) {
            if (!chunks.isEmpty() || !queue.isEmpty()) {
                rescan();
            }
            lastWorld = w;
            return;
        }
        if (w != lastWorld) {
            rescan();
            lastWorld = w;
        }
        Entity view = MassiveOsFreakyAddons.renderViewer();
        final int cx = (int) Math.floor(view.posX) >> 4, cz = (int) Math.floor(view.posZ) >> 4;
        int far = (cfg.blockEspRadius >> 4) + 1;

        for (Iterator<Long> it = chunks.keySet().iterator(); it.hasNext();) {
            long k = it.next();
            if (Math.abs((int) (k >> 32) - cx) > far + 1 || Math.abs((int) k - cz) > far + 1) {
                it.remove();
            }
        }
        if (queue.isEmpty() && --rest <= 0) {
            rest = 10;
            buildLookup(cfg);
            List<Long> order = new ArrayList<Long>();
            for (int dx = -far; dx <= far; dx++) {
                for (int dz = -far; dz <= far; dz++) {
                    if (w.getChunkProvider().chunkExists(cx + dx, cz + dz)) {
                        order.add(key(cx + dx, cz + dz));
                    }
                }
            }
            Collections.sort(order, new Comparator<Long>() {
                @Override
                public int compare(Long a, Long b) {
                    return Long.compare(away(a), away(b));
                }

                private long away(long k) {
                    long x = (int) (k >> 32) - cx, z = (int) k - cz;
                    return x * x + z * z;
                }
            });
            queue.addAll(order);
        }
        for (int i = 0; i < CHUNKS_PER_TICK && !queue.isEmpty(); i++) {
            long k = queue.poll();
            List<Hit> hits = scan(w, (int) (k >> 32), (int) k);
            if (hits.isEmpty()) {
                chunks.remove(k);
            } else {
                chunks.put(k, hits);
            }
        }
    }

    private List<Hit> scan(World w, int cx, int cz) {
        List<Hit> hits = new ArrayList<Hit>();
        Chunk chunk = w.getChunkFromChunkCoords(cx, cz);
        for (ExtendedBlockStorage s : chunk.getBlockStorageArray()) {
            if (s == null || s.isEmpty()) {
                continue;
            }
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, z = i >> 4 & 15, y = i >> 8;
                IBlockState st = s.get(x, y, z);
                Block b = st.getBlock();
                if (b == Blocks.air) {
                    continue;
                }
                Info info = any.get(b);
                int variant = -1;
                if (info == null && !variants.isEmpty()) {
                    Info[] row = variants.get(b);
                    if (row != null) {
                        variant = variantOf(b, st);
                        info = variant >= 0 && variant < 16 ? row[variant] : null;
                    }
                }
                if (info != null) {
                    hits.add(new Hit(new BlockPos((cx << 4) + x, s.getYLocation() + y, (cz << 4) + z), b, info, variant));
                }
            }
        }
        return hits;
    }

    // ---------------------------------------------------------------- drawing

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        Minecraft mc = Minecraft.getMinecraft();
        World w = mc.theWorld;
        if (cfg == null || !cfg.blockEspEnabled || w == null || mc.thePlayer == null) {
            return;
        }
        float pt = event.partialTicks;
        Entity view = MassiveOsFreakyAddons.renderViewer();
        double cx = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double cy = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double cz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;
        double radius = cfg.blockEspRadius;

        stamp();
        Frustum frustum = new Frustum();
        frustum.setPosition(0, 0, 0);
        List<Drawn> all = new ArrayList<Drawn>();
        blocks:
        for (List<Hit> list : chunks.values()) {
            for (Hit h : list) {
                if (all.size() >= MAX_DRAWN) {
                    break blocks;
                }
                double dx = h.pos.getX() + 0.5 - cx, dy = h.pos.getY() + 0.5 - cy, dz = h.pos.getZ() + 0.5 - cz;
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 > radius * radius) {
                    continue;
                }
                IBlockState st = w.getBlockState(h.pos);
                if (st.getBlock() != h.block || h.variant >= 0 && variantOf(h.block, st) != h.variant) {
                    continue; // broken, or something else by now
                }
                h.block.setBlockBoundsBasedOnState(w, h.pos);
                AxisAlignedBB b = h.block.getSelectedBoundingBox(w, h.pos);
                if (b == null) {
                    continue;
                }
                Drawn d = new Drawn(b.expand(0.002, 0.002, 0.002).offset(-cx, -cy, -cz), h.info.name, h.info.color(),
                        Math.sqrt(d2));
                if (b.maxX - b.minX > 0.99 && b.maxY - b.minY > 0.99 && b.maxZ - b.minZ > 0.99) {
                    d.pos = h.pos;
                }
                d.inView = frustum.isBoundingBoxInFrustum(d.box);
                all.add(d);
            }
        }
        join(all);
        if (cfg.blockEspItems) {
            for (Entity e : w.loadedEntityList) {
                if (!(e instanceof EntityItem) || ((EntityItem) e).getEntityItem() == null) {
                    continue;
                }
                double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * pt - cx;
                double y = e.lastTickPosY + (e.posY - e.lastTickPosY) * pt - cy;
                double z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt - cz;
                double dist = Math.sqrt(x * x + y * y + z * z);
                if (dist > radius) {
                    continue;
                }
                ItemStack s = ((EntityItem) e).getEntityItem();
                Drawn d = new Drawn(new AxisAlignedBB(x - 0.18, y + 0.02, z - 0.18, x + 0.18, y + 0.38, z + 0.18),
                        s.getDisplayName() + (s.stackSize > 1 ? " x" + s.stackSize : ""), Marks.live.named(Marks.Of.KIND, OtherEsp.kindOf(e), ThemeKey.BLOCK_ITEM.get()), dist);
                d.inView = frustum.isBoundingBoxInFrustum(d.box);
                all.add(d);
            }
        }
        if (all.isEmpty()) {
            return;
        }

        boolean own = Marks.live.own(Mark.BLOCKS), ownLine = Marks.live.own(Mark.BLOCK_LINE);
        Vec3 look = view.getLook(pt);
        double sx = look.xCoord * 0.5, sy = view.getEyeHeight() + look.yCoord * 0.5, sz = look.zCoord * 0.5;
        if (own || ownLine && cfg.blockEspTracers) {
            StrokesGl gl = new StrokesGl();
            for (int i = 0; own && i < all.size(); i++) {
                if (all.get(i).inView) {
                    styled(gl.pen, all.get(i), fade(all.get(i).dist, radius));
                }
            }
            if (ownLine && cfg.blockEspTracers) {
                List<Drawn> nearest = nearest(all);
                for (int i = 0; i < nearest.size() && i < MAX_TRACERS; i++) {
                    AxisAlignedBB b = nearest.get(i).box;
                    gl.pen.line(Mark.BLOCK_LINE, sx, sy, sz, (b.minX + b.maxX) / 2, (b.minY + b.maxY) / 2, (b.minZ + b.maxZ) / 2,
                            nearest.get(i).color, 0.16, 0.82, 1.5);
                }
            }
            gl.flush();
        }

        Esp.begin();
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        for (Drawn d : all) {
            if (d.inView && !own) {
                fill(wr, d.box, d.color, (int) (60 * fade(d.dist, radius)), d.open);
            }
        }
        Tessellator.getInstance().draw();

        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(2f);
        wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
        for (Drawn d : all) {
            if (d.inView && !own) {
                outline(wr, d, (int) (230 * fade(d.dist, radius)));
            }
        }
        Tessellator.getInstance().draw();

        if (cfg.blockEspTracers && !ownLine) {
            List<Drawn> nearest = nearest(all);
            GL11.glLineWidth(1.5f);
            wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
            for (int i = 0; i < nearest.size() && i < MAX_TRACERS; i++) {
                AxisAlignedBB b = nearest.get(i).box;
                Esp.v(wr, sx, sy, sz, nearest.get(i).color, 40);
                Esp.v(wr, (b.minX + b.maxX) / 2, (b.minY + b.maxY) / 2, (b.minZ + b.maxZ) / 2, nearest.get(i).color, 210);
            }
            Tessellator.getInstance().draw();
        }
        GL11.glLineWidth(1f);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        if (cfg.blockEspLabels) {
            labels(mc, nearest(all));
        }
        Esp.end();
    }

    private static List<Drawn> nearest(List<Drawn> all) {
        List<Drawn> out = new ArrayList<Drawn>(all);
        Collections.sort(out, new Comparator<Drawn>() {
            @Override
            public int compare(Drawn a, Drawn b) {
                return Double.compare(a.dist, b.dist);
            }
        });
        return out;
    }

    private static float fade(double dist, double radius) {
        double t = dist / radius;
        return (float) Math.max(0.3, 1.0 - t * t * 0.7);
    }

    // The six sides: down, up, north, south, west, east. Bit i of Drawn.open is SIDES[i].
    private static final int[][] SIDES = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    private void join(List<Drawn> all) {
        joined.clear();
        for (Drawn d : all) {
            if (d.pos != null) {
                joined.put(d.pos.toLong(), d.color);
            }
        }
        for (Drawn d : all) {
            if (d.pos == null) {
                continue;
            }
            d.open = 0;
            for (int i = 0; i < 6; i++) {
                if (!same(d, SIDES[i][0], SIDES[i][1], SIDES[i][2])) {
                    d.open |= 1 << i;
                }
            }
        }
    }

    private boolean same(Drawn d, int x, int y, int z) {
        Integer c = joined.get(d.pos.add(x, y, z).toLong());
        return c != null && c == d.color;
    }

    /** The open sides of a box. The order of the corners does not matter: both faces are drawn. */
    private static void fill(WorldRenderer wr, AxisAlignedBB b, int c, int a, int open) {
        double[] xs = {b.minX, b.maxX}, ys = {b.minY, b.maxY}, zs = {b.minZ, b.maxZ};
        for (int i = 0; i < 6; i++) {
            if ((open & 1 << i) == 0) {
                continue;
            }
            int hi = i & 1;
            for (int k = 0; k < 4; k++) {
                int u = k == 1 || k == 2 ? 1 : 0, v = k >> 1;
                if (i < 2) {
                    Esp.v(wr, xs[u], ys[hi], zs[v], c, a);
                } else if (i < 4) {
                    Esp.v(wr, xs[u], ys[v], zs[hi], c, a);
                } else {
                    Esp.v(wr, xs[hi], ys[v], zs[u], c, a);
                }
            }
        }
    }

    /**
     * The twelve edges. With neighbours joined on, an edge is only an edge of the
     * whole shape where both its sides are open (a corner sticking out) or both are
     * joined with nothing diagonally across (a corner going in).
     */
    private void outline(WorldRenderer wr, Drawn d, int a) {
        if (d.pos == null) {
            outlineBox(wr, d.box, d.color, a);
            return;
        }
        for (int i = 0; i < 6; i++) {
            for (int j = i / 2 * 2 + 2; j < 6; j++) {
                boolean oi = (d.open & 1 << i) != 0, oj = (d.open & 1 << j) != 0;
                int[] p = SIDES[i], q = SIDES[j];
                if (oi != oj || !oi && same(d, p[0] + q[0], p[1] + q[1], p[2] + q[2])) {
                    continue;
                }
                edge(wr, d.box, p[0] + q[0], p[1] + q[1], p[2] + q[2], d.color, a);
            }
        }
    }

    /** The same in the style of the theme. Corners are put on each block by itself, since a whole shape has none to put them on. */
    private void styled(Strokes pen, Drawn d, float fade) {
        AxisAlignedBB b = d.box;
        double fill = Marks.live.fill(Mark.BLOCKS, 60 / 255f) * fade, alpha = 230 / 255.0 * fade;
        pen.faces(Mark.BLOCKS, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, d.color, fill, d.open);
        if (d.pos == null || Marks.live.get(Mark.BLOCKS, Marks.N.SHAPE) != Marks.FULL) {
            pen.box(Mark.BLOCKS, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, d.color, alpha, 2, 0);
            return;
        }
        for (int i = 0; i < 6; i++) {
            for (int j = i / 2 * 2 + 2; j < 6; j++) {
                boolean oi = (d.open & 1 << i) != 0, oj = (d.open & 1 << j) != 0;
                int x = SIDES[i][0] + SIDES[j][0], y = SIDES[i][1] + SIDES[j][1], z = SIDES[i][2] + SIDES[j][2];
                if (oi != oj || !oi && same(d, x, y, z)) {
                    continue;
                }
                pen.edge(Mark.BLOCKS, x > 0 ? b.maxX : b.minX, y > 0 ? b.maxY : b.minY, z > 0 ? b.maxZ : b.minZ,
                        x < 0 ? b.minX : b.maxX, y < 0 ? b.minY : b.maxY, z < 0 ? b.minZ : b.maxZ, d.color, alpha, 2);
            }
        }
    }

    /** One edge of a box: -1 and 1 say which side of each axis it is on, 0 is the axis it runs along. */
    private static void edge(WorldRenderer wr, AxisAlignedBB b, int x, int y, int z, int c, int a) {
        Esp.v(wr, x > 0 ? b.maxX : b.minX, y > 0 ? b.maxY : b.minY, z > 0 ? b.maxZ : b.minZ, c, a);
        Esp.v(wr, x < 0 ? b.minX : b.maxX, y < 0 ? b.minY : b.maxY, z < 0 ? b.minZ : b.maxZ, c, a);
    }

    static void fillBox(WorldRenderer wr, AxisAlignedBB b, int c, int a) {
        fill(wr, b, c, a, 63);
    }

    static void outlineBox(WorldRenderer wr, AxisAlignedBB b, int c, int a) {
        for (int i = 0; i < 6; i++) {
            for (int j = i / 2 * 2 + 2; j < 6; j++) {
                int[] p = SIDES[i], q = SIDES[j];
                edge(wr, b, p[0] + q[0], p[1] + q[1], p[2] + q[2], c, a);
            }
        }
    }

    private static void labels(Minecraft mc, List<Drawn> nearest) {
        RenderManager rm = mc.getRenderManager();
        FontRenderer fr = mc.fontRendererObj;
        int n = 0;
        for (Drawn d : nearest) {
            if (!d.inView) {
                continue;
            }
            if (n++ >= MAX_LABELS) {
                break;
            }
            label(rm, fr, d.box, d.dist, d.name, d.color);
        }
    }

    /** A name and how far off it is, over a box. */
    static void label(RenderManager rm, FontRenderer fr, AxisAlignedBB box, double far, String name, int color) {
        String dist = "  " + Math.round(far) + "m";
        int w = fr.getStringWidth(name + dist);
        float scale = (float) (0.016 * Math.max(1.0, far / 6.0)) * Marks.size(Mark.BLOCK_LABEL);
        int back = Marks.plate(Mark.BLOCK_LABEL, 170 << 24) >>> 24;
        GlStateManager.pushMatrix();
        GlStateManager.translate((box.minX + box.maxX) / 2, box.maxY + 0.45, (box.minZ + box.maxZ) / 2);
        GlStateManager.rotate(-rm.playerViewY, 0f, 1f, 0f);
        GlStateManager.rotate(rm.playerViewX, 1f, 0f, 0f);
        GlStateManager.scale(-scale, -scale, scale);
        GlStateManager.disableTexture2D();
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        Esp.v(wr, -w / 2f - 3, -2, 0, ThemeKey.BLOCK_LABEL.get(), back);
        Esp.v(wr, -w / 2f - 3, 10, 0, ThemeKey.BLOCK_LABEL.get(), back);
        Esp.v(wr, w / 2f + 3, 10, 0, ThemeKey.BLOCK_LABEL.get(), back);
        Esp.v(wr, w / 2f + 3, -2, 0, ThemeKey.BLOCK_LABEL.get(), back);
        Tessellator.getInstance().draw();
        GlStateManager.enableTexture2D();
        fr.drawString(name, -w / 2f, 0, 0xFF000000 | color, false);
        fr.drawString(dist, -w / 2f + fr.getStringWidth(name), 0, ThemeKey.BLOCK_DISTANCE.get(), false);
        GlStateManager.popMatrix();
    }
}
