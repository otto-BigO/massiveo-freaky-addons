package com.otto.cellescanner;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.WorldServer;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/**
 * The C mine and the B mine of the server, block for block and at their own
 * coordinates, as Atlas recorded them (tools/atlas/mines.mjs cuts them out).
 *
 * The server hides ore nobody can see, so only the top layer is known. What a
 * refill puts below it is mixed like the top layer was.
 */
enum RealMine {

    /** Stone only, 62 deep. The box is the one Otto mines in there. No bin was recorded near it. */
    C("c", new BlockPos(-31, 0, -72), 3, 64, new BlockPos(-45, 3, -73), new BlockPos(-17, 64, -71),
            null, new BlockPos(-12, 66, -66), -13.5, 65, -71.5, 90f, 0, 0),
    B("b", new BlockPos(45, 0, -684), 41, 60, new BlockPos(34, 41, -685), new BlockPos(55, 60, -683),
            new BlockPos(55, 61, -691), new BlockPos(24, 62, -689), 45.5, 61, -672.5, 180f, 83, 41);

    final String key;
    private final BlockPos middle;
    final int bottom, top;
    final BlockPos from, to, bin, shop;
    private final double x, y, z;
    private final float yaw;
    /** How many in a thousand are lapis and sandstone. */
    private final int lapis, sand;
    private List<int[]> columns;

    RealMine(String key, BlockPos middle, int bottom, int top, BlockPos from, BlockPos to, BlockPos bin, BlockPos shop,
             double x, double y, double z, float yaw, int lapis, int sand) {
        this.key = key;
        this.middle = middle;
        this.bottom = bottom;
        this.top = top;
        this.from = from;
        this.to = to;
        this.bin = bin;
        this.shop = shop;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.lapis = lapis;
        this.sand = sand;
    }

    static RealMine of(String key) {
        for (RealMine m : values()) {
            if (m.key.equalsIgnoreCase(key)) {
                return m;
            }
        }
        return null;
    }

    /** Puts it in the world, full to the brim. */
    void build(WorldServer ws) {
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(
                    new GZIPInputStream(RealMine.class.getResourceAsStream("/miner/" + key + ".gz"))));
            int x0 = in.readInt(), y0 = in.readInt(), z0 = in.readInt(), w = in.readInt(), h = in.readInt(), l = in.readInt();
            for (int i = 0; i < w * h * l; i++) {
                int s = in.readUnsignedShort();
                BlockPos p = new BlockPos(x0 + i % w, y0 + i / (w * l), z0 + i / w % l);
                IBlockState state = Block.getBlockById(s >> 4).getStateFromMeta(s & 15);
                if (ws.getBlockState(p) != state) {
                    ws.setBlockState(p, state, 2);
                }
            }
            for (int n = in.readInt(); n > 0; n--) {
                BlockPos p = new BlockPos(in.readInt(), in.readInt(), in.readInt());
                TileEntity t = ws.getTileEntity(p);
                for (int i = 0; i < 4; i++) {
                    String text = in.readUTF();
                    if (t instanceof TileEntitySign) {
                        ((TileEntitySign) t).signText[i] = new ChatComponentText(text);
                    }
                }
                if (t != null) {
                    t.markDirty();
                    ws.markBlockForUpdate(p);
                }
            }
            in.close();
        } catch (java.io.IOException e) {
            throw new RuntimeException("the " + key + " mine", e);
        }
        columns = shaft(ws);
        fill(ws, top);
    }

    /** Every column that is mined, found from the middle and out to the wall and the ladders. */
    private List<int[]> shaft(WorldServer ws) {
        List<int[]> found = new ArrayList<int[]>();
        java.util.Set<Long> seen = new java.util.HashSet<Long>();
        ArrayDeque<int[]> todo = new ArrayDeque<int[]>();
        todo.add(new int[] {middle.getX(), middle.getZ()});
        while (!todo.isEmpty()) {
            int[] c = todo.poll();
            Block b = ws.getBlockState(new BlockPos(c[0], 50, c[1])).getBlock();
            if (!seen.add((long) c[0] << 32 | c[1] & 0xFFFFFFFFL) || b != Blocks.stone && !(b instanceof net.minecraft.block.BlockOre)
                    && b != Blocks.sandstone && b != Blocks.cobblestone) {
                continue;
            }
            found.add(c);
            if (found.size() > 1500) {
                throw new IllegalStateException("the wall of the " + key + " mine has a hole in it");
            }
            todo.add(new int[] {c[0] + 1, c[1]});
            todo.add(new int[] {c[0] - 1, c[1]});
            todo.add(new int[] {c[0], c[1] + 1});
            todo.add(new int[] {c[0], c[1] - 1});
        }
        return found;
    }

    int columns() {
        return columns.size();
    }

    /** As after a reset, but only up to and including this layer: the ones above are mined away. */
    void fill(WorldServer ws, int upTo) {
        Random r = new Random(5);
        for (int layer = bottom; layer <= top; layer++) {
            for (int[] c : columns) {
                int n = r.nextInt(1000);
                IBlockState s = layer > upTo ? Blocks.air.getDefaultState() : n < lapis ? Blocks.lapis_ore.getDefaultState()
                        : n < lapis + sand ? Blocks.sandstone.getDefaultState() : Blocks.stone.getDefaultState();
                BlockPos p = new BlockPos(c[0], layer, c[1]);
                if (ws.getBlockState(p) != s) {
                    ws.setBlockState(p, s, 2);
                }
            }
        }
    }

    boolean empty(WorldServer ws) {
        for (BlockPos p : BlockPos.getAllInBox(new BlockPos(from.getX(), bottom, from.getZ()), new BlockPos(to.getX(), bottom, to.getZ()))) {
            if (!ws.isAirBlock(p)) {
                return false;
            }
        }
        return true;
    }

    /** On the rim, in front of a ladder or the edge. */
    void rim(EntityPlayerMP mp) {
        mp.fallDistance = 0f;
        mp.playerNetServerHandler.setPlayerLocation(x, y, z, yaw, 20f);
    }

    /** Auto Mine set up as Otto has it there: the lane between two ladders, the bin and the pickaxe sign. */
    void profile(MineProfile p) {
        p.setArea(from, to, 0);
        p.setShop(shop, 0);
        if (bin != null) {
            p.setDeposit(bin, 0);
        } else {
            p.clearDeposit();
        }
    }

    /** /mine b, /mine c, /mine fyld: go to one of them, or fill the nearest up again. */
    static final class Command extends CommandBase {
        public String getCommandName() {
            return "mine";
        }

        public String getCommandUsage(ICommandSender s) {
            return "/mine b, /mine c, /mine fyld [lag]";
        }

        public int getRequiredPermissionLevel() {
            return 0;
        }

        public void processCommand(ICommandSender s, String[] a) throws net.minecraft.command.CommandException {
            EntityPlayerMP mp = getCommandSenderAsPlayer(s);
            RealMine m = a.length == 0 ? null : of(a[0]);
            if (m != null) {
                m.rim(mp);
                m.profile(MassiveOsFreakyAddons.config.activeMineProfile());
                AutoMine.invalidatePlan();
                mp.addChatMessage(new ChatComponentText("\u00a7a" + m.name() + "-minen. \u00a77Omr\u00e5det til Auto Mine er sat."));
            } else if (a.length > 0 && a[0].equals("fyld")) {
                RealMine near = mp.posZ < -400 ? B : C;
                near.rim(mp);
                near.fill((WorldServer) mp.worldObj, a.length > 1 ? parseInt(a[1]) : near.top);
                mp.addChatMessage(new ChatComponentText("\u00a7a" + near.name() + "-minen er fyldt op."));
            } else {
                throw new net.minecraft.command.WrongUsageException(getCommandUsage(s));
            }
        }
    }

    /** What a click on one of its signs does on the server: a bin that forgets, or a new pickaxe. */
    static boolean clicked(net.minecraftforge.event.entity.player.PlayerInteractEvent e) {
        TileEntity t = e.pos == null ? null : e.world.getTileEntity(e.pos);
        if (e.world.isRemote || e.action != net.minecraftforge.event.entity.player.PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK
                || !(t instanceof TileEntitySign)) {
            return false;
        }
        StringBuilder all = new StringBuilder();
        for (net.minecraft.util.IChatComponent c : ((TileEntitySign) t).signText) {
            all.append(c == null ? "" : c.getUnformattedText()).append('|');
        }
        String s = all.toString();
        if (s.contains("Skraldespand")) {
            e.entityPlayer.displayGUIChest(new net.minecraft.inventory.InventoryBasic("Skraldespand", true, 54));
            return true;
        }
        if (s.contains("ickaxe") && !s.startsWith("[Sell]")) {
            e.entityPlayer.inventory.addItemStackToInventory(new ItemStack(s.contains("Iron") ? Items.iron_pickaxe : Items.stone_pickaxe));
            e.entityPlayer.inventoryContainer.detectAndSendChanges();
            return true;
        }
        return false;
    }
}
