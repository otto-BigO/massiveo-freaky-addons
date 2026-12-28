package com.otto.cellescanner;

import net.minecraft.block.BlockLadder;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S33PacketUpdateSign;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.io.FileWriter;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The bots, tested in the real game. A second mod that is only ever built into
 * run/mods, never into the release jar, and that does nothing unless the game
 * is started with CELLE_GAMETEST set:
 *
 *     CELLE_GAMETEST=1 ./gradlew gameTest
 *     CELLE_GAMETEST=trace CELLE_GAMETEST_ONLY=mine ./gradlew gameTest
 *
 * It makes a flat world, builds a course in it, lets a bot loose, and writes
 * what happened to run/gametest-result.txt before closing the game. No keys,
 * no clicking. The harness in src/test checks what the pathfinder PLANS; this
 * checks that a player in a real world, with real collision and real ladders,
 * actually gets there.
 */
@Mod(modid = "cellescanner_gametest", name = "CelleScanner game test", version = "1", clientSideOnly = true)
public class BotGameTest {

    private static final String WORLD = "gametest";
    /** CELLE_GAMETEST=trace also writes where the player was, every tick, to run/gametest-trace.txt. */
    private static final boolean TRACE = "trace".equals(System.getenv("CELLE_GAMETEST"));
    private static FileWriter traceOut;

    /** One line per tick: position, facing, speed, and the waypoint the bot is on. */
    @SuppressWarnings("unchecked")
    private static void trace(Minecraft mc, String scenario) {
        try {
            if (traceOut == null) {
                traceOut = new FileWriter(new File(mc.mcDataDir, "gametest-trace.txt"));
            }
            String wp = "";
            try {
                boolean mining = MassiveOsFreakyAddons.config.autoMineEnabled;
                Class<?> c = mining ? AutoMine.class : PathWalker.class;
                java.lang.reflect.Field pf = c.getDeclaredField("path");
                java.lang.reflect.Field xf = c.getDeclaredField(mining ? "pathIndex" : "index");
                pf.setAccessible(true);
                xf.setAccessible(true);
                Object owner = mining ? AutoMine.INSTANCE : null;
                List<BlockPos> path = (List<BlockPos>) pf.get(owner);
                int i = xf.getInt(owner);
                if (path != null && i < path.size()) {
                    BlockPos p = path.get(i);
                    wp = i + "/" + path.size() + " (" + p.getX() + "," + p.getY() + "," + p.getZ() + ")";
                }
            } catch (Exception ignored) {
                // a field was renamed: the trace just goes without the waypoint
            }
            double vx = mc.thePlayer.posX - mc.thePlayer.prevPosX, vz = mc.thePlayer.posZ - mc.thePlayer.prevPosZ;
            traceOut.write(String.format("%s|%.3f|%.3f|%.3f|yaw %.0f|v %.3f|%s%s%s|%s%n", scenario,
                    mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ,
                    net.minecraft.util.MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw),
                    Math.sqrt(vx * vx + vz * vz),
                    mc.thePlayer.isSprinting() ? "S" : "-", mc.thePlayer.onGround ? "G" : "-",
                    mc.thePlayer.isCollidedHorizontally ? "C" : "-", wp));
            traceOut.flush();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private final List<Scenario> scenarios = new ArrayList<Scenario>();
    private final List<String> results = new ArrayList<String>();
    private int stage = 0;       // 0 menu, 1 world loading, 2 running, 3 done
    private int index = 0;       // scenario being run
    private int phase = 0;       // 0 build, 1 settle, 2 run
    private int ticks = 0;       // in the current phase
    private int screenOpen = 0;  // ticks of the course run with a screen open that the course did not open
    private volatile boolean built;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (System.getenv("CELLE_GAMETEST") == null) {
            return;
        }
        scenarios.add(new Course());
        scenarios.add(new Corridor());
        scenarios.add(new OpenField());
        scenarios.add(new DownTheLadder());
        scenarios.add(new MineRoundTrip());
        scenarios.add(new RimStart(32.5, -683.5, 46));
        scenarios.add(new RimStart(33.5, -686.5, 46));
        scenarios.add(new RimStart(33.5, -681.5, 54));
        scenarios.add(new RimStart(45.5, -686.5, 54));
        for (String kind : new String[] {"top", "deep", "empty", "ladder"}) {
            scenarios.add(new Reset(kind));
        }
        if (!Edition.LITE) {
            scenarios.add(new FarmPlaces());
            scenarios.add(new Guide());
            scenarios.add(new OwnCelle());
        }
        scenarios.add(new TrappedInAPit());
        scenarios.add(new TwoLayers());
        scenarios.add(new Ghosts());
        scenarios.add(new LayerWithPits());
        scenarios.add(new FellInAHole());
        scenarios.add(new DeepShaft());
        scenarios.add(new TrenchAcross());
        scenarios.add(new Iron(false));
        scenarios.add(new Iron(true));
        scenarios.add(new SignSpam());
        scenarios.add(new CompactChat());
        if (!Edition.LITE) {
            scenarios.add(new SettingsScreens());
            scenarios.add(new MovedAbout());
            scenarios.add(new ArmourItemsMessages());
            scenarios.add(new IconsAndPictures());
            scenarios.add(new FromAFriend());
            scenarios.add(new OwnSky());
            scenarios.add(new OwnWorld());
            scenarios.add(new OwnGame());
            scenarios.add(new OwnFeel());
            scenarios.add(new OwnView());
            scenarios.add(new OwnPoint());
            scenarios.add(new OwnStart());
            scenarios.add(new Studio());
            scenarios.add(new AimFirstClick());
            scenarios.add(new AimBlockHit());
            scenarios.add(new AimReach());
            scenarios.add(new Armour());
            scenarios.add(new AtTheSign(false));
            scenarios.add(new AtTheSign(true));
            scenarios.add(new FriendsAndFigures());
            scenarios.add(new Crates());
            scenarios.add(new FlyingWalk());
            scenarios.add(new FlyingMine());
            scenarios.add(new FigureEsp());
            scenarios.add(new FigureCrowd("Figure"));
            scenarios.add(new FigureCrowd("Outline"));
            scenarios.add(new FigureCrowd("Glow"));
            scenarios.add(new FigureCrowd("Names"));
            scenarios.add(new FigureCrowd("3D"));
            scenarios.add(new FigureCrowd("own 3D"));
            scenarios.add(new FigureCrowd("own Outline"));
            scenarios.add(new FigureCrowd("own Names"));
        }
        if (Edition.LITE) {
            // The Lite edition has no Walk to celle to test, and one thing the
            // full mod has not: its window.
            for (java.util.Iterator<Scenario> it = scenarios.iterator(); it.hasNext();) {
                if (it.next().name().startsWith("walk")) {
                    it.remove();
                }
            }
            scenarios.add(0, new LiteWindow());
        }
        // Last: they leave more behind than the next course would clear away.
        scenarios.add(new InRealMine(RealMine.C));
        scenarios.add(new InRealMine(RealMine.B));
        // CELLE_GAMETEST_ONLY=mine runs just the courses with that in their name;
        // several can be given with commas between.
        String only = System.getenv("CELLE_GAMETEST_ONLY");
        if (only != null && !only.isEmpty()) {
            for (java.util.Iterator<Scenario> it = scenarios.iterator(); it.hasNext();) {
                String name = it.next().name();
                boolean wanted = false;
                for (String part : only.split(",")) {
                    wanted |= name.contains(part.trim());
                }
                if (!wanted) {
                    it.remove();
                }
            }
        }
        MinecraftForge.EVENT_BUS.register(this);
    }

    private long clientAt, serverAt;

    /** A bot digs by this game's clock and is judged by the server's, so a stop in either of them shows in what it did. */
    private static long gap(String who, long before) {
        long now = System.nanoTime(), ms = (now - before) / 1000000;
        if (before != 0 && ms > 120) {
            Pathfinder.log("[gametest] " + who + " stood still for " + ms + " ms");
        }
        return now;
    }

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            serverAt = gap("the server", serverAt);
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        clientAt = gap("the game", clientAt);
        try {
            step(mc);
        } catch (Throwable t) {
            t.printStackTrace();
            results.add("FAIL  the test itself threw: " + t);
            finish(mc);
        }
    }

    private void step(Minecraft mc) {
        if (stage == 0) {
            // Whatever the saved settings say, no bot runs until a course starts
            // it. Auto Mine left on in the config once started work the moment
            // the world loaded, and the first course found it in the middle of
            // something else.
            MassiveOsFreakyAddons.config.autoMineEnabled = false;
            if (mc.currentScreen instanceof GuiMainMenu) {
                delete(new File(mc.mcDataDir, "saves/" + WORLD));
                WorldSettings settings = new WorldSettings(0L, WorldSettings.GameType.SURVIVAL, false, false,
                        WorldType.FLAT);
                settings.enableCommands();
                mc.launchIntegratedServer(WORLD, WORLD, settings);
                stage = 1;
            }
            return;
        }
        if (stage == 1) {
            if (mc.thePlayer != null && mc.theWorld != null && mc.getIntegratedServer() != null
                    && mc.currentScreen == null && ++ticks > 60) {
                MassiveOsFreakyAddons.config.autoTrashEnabled = false; // it would empty the bag we fill
                stage = 2;
                phase = 0;
                ticks = 0;
            }
            return;
        }
        if (stage != 2 || mc.thePlayer == null) {
            return;
        }
        if (index >= scenarios.size()) {
            finish(mc);
            return;
        }
        final Scenario s = scenarios.get(index);
        if (phase == 0) {
            built = false;
            final MinecraftServer server = mc.getIntegratedServer();
            final String name = mc.thePlayer.getName();
            server.addScheduledTask(new Runnable() {
                public void run() {
                    WorldServer ws = server.worldServerForDimension(0);
                    server.setDifficultyForAllWorlds(EnumDifficulty.PEACEFUL);
                    ws.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
                    ws.getGameRules().setOrCreateGameRule("doDaylightCycle", "false");
                    ws.setWorldTime(6000);
                    EntityPlayerMP mp = server.getConfigurationManager().getPlayerByUsername(name);
                    s.build(ws, mp);
                    mp.setHealth(20f);
                    mp.getFoodStats().addStats(20, 20f);
                    built = true;
                }
            });
            phase = 1;
            ticks = 0;
            return;
        }
        if (phase == 1) {
            // Let the chunks and the bag reach the client, and the player land.
            if (built && ++ticks > 80 && mc.thePlayer.onGround) {
                Pathfinder.log("[gametest] begin " + s.name());
                s.begin(mc);
                phase = 2;
                ticks = 0;
            }
            return;
        }
        ticks++;
        if (mc.currentScreen != null && !s.opensScreens()) {
            screenOpen++;
        }
        String outcome = s.tick(mc, ticks);
        if (outcome == null && ticks > s.timeout()) {
            outcome = "FAIL  timed out after " + (s.timeout() / 20) + "s. " + s.where(mc);
        }
        if (outcome != null) {
            if (screenOpen > 0) {
                // The bot stands still while a screen is open, and no course opens
                // one: somebody was at the keyboard. E opens the inventory, and the
                // game window takes the keys whenever it is in front.
                outcome += String.format("  DISTURBED: a screen was open for %.1fs of it, the times are not to be trusted",
                        screenOpen / 20.0);
            }
            screenOpen = 0;
            s.end(mc);
            Pathfinder.log("[gametest] end " + s.name() + ": " + outcome);
            results.add(String.format("%-22s %s", s.name(), outcome));
            System.out.println("[gametest] " + s.name() + ": " + outcome);
            index++;
            phase = 0;
            ticks = 0;
        }
    }

    private void finish(Minecraft mc) {
        stage = 3;
        try {
            FileWriter fw = new FileWriter(new File(mc.mcDataDir, "gametest-result.txt"));
            for (String r : results) {
                fw.write(r + "\n");
            }
            fw.write("DONE\n");
            fw.close();
        } catch (Exception e) {
            e.printStackTrace();
        }
        MassiveOsFreakyAddons.config.autoMineEnabled = false;
        mc.shutdown();
    }

    private static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                delete(k);
            }
        }
        f.delete();
    }

    // ---- building blocks -----------------------------------------------------

    private static void fill(WorldServer ws, int x1, int y1, int z1, int x2, int y2, int z2, IBlockState s) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                    ws.setBlockState(new BlockPos(x, y, z), s, 2);
                }
            }
        }
    }

    private static IBlockState stone() {
        return Blocks.stone.getDefaultState();
    }

    private static IBlockState air() {
        return Blocks.air.getDefaultState();
    }

    /** Put the player down at a spot, in survival, with exactly this in the bag. */
    private static void place(EntityPlayerMP mp, double x, double y, double z, boolean fullOfJunk) {
        mp.setGameType(WorldSettings.GameType.SURVIVAL);
        mp.inventory.clear();
        mp.inventory.mainInventory[0] = new ItemStack(Items.iron_pickaxe);
        mp.inventory.currentItem = 0;
        if (fullOfJunk) {
            for (int i = 1; i < 36; i++) {
                mp.inventory.mainInventory[i] = new ItemStack(Blocks.cobblestone, 64);
            }
        }
        // All of it, not just what the server sees as changed: Aim Assist's course wears
        // the pickaxe out on a player only the client has, and the server never knew.
        mp.sendContainerToPlayer(mp.inventoryContainer);
        mp.fallDistance = 0f;
        mp.playerNetServerHandler.setPlayerLocation(x, y, z, 0f, 0f);
    }

    /**
     * The default mine as it stands on FreakyVille: box 34..55 x 42..60 x
     * -685..-683, a ladder wall up x=33, the rim at feet level 61, the deposit
     * sign where the bot expects it. Everything above {@code topLayer} is
     * already mined.
     */
    static void mine(WorldServer ws, int topLayer) {
        fill(ws, 16, 38, -704, 64, 60, -672, stone());
        fill(ws, 16, 61, -704, 64, 70, -672, air());
        fill(ws, 15, 61, -705, 65, 62, -705, stone()); // a kerb round the rim: beyond it is a long way down
        fill(ws, 15, 61, -671, 65, 62, -671, stone());
        fill(ws, 15, 61, -705, 15, 62, -671, stone());
        fill(ws, 65, 61, -705, 65, 62, -671, stone());
        fill(ws, 34, 42, -685, 55, 60, -683, Blocks.cobblestone.getDefaultState());
        fill(ws, 34, topLayer + 1, -685, 55, 60, -683, air());
        fill(ws, 33, 41, -685, 33, 60, -683,
                Blocks.ladder.getDefaultState().withProperty(BlockLadder.FACING, EnumFacing.EAST));
        ws.setBlockState(new BlockPos(55, 61, -691), Blocks.standing_sign.getDefaultState(), 2);
    }

    private static final BlockPos DEPOSIT = new BlockPos(55, 61, -691);

    /** Air blocks the client sees in a box of the mine. */
    private static int air(Minecraft mc, int x1, int y1, int z1, int x2, int y2, int z2) {
        int n = 0;
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    if (mc.theWorld.isAirBlock(new BlockPos(x, y, z))) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    private static double eyeDist(Minecraft mc, BlockPos p) {
        double dx = p.getX() + 0.5 - mc.thePlayer.posX;
        double dy = p.getY() + 0.5 - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = p.getZ() + 0.5 - mc.thePlayer.posZ;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private abstract static class Scenario {
        int bumps;          // ticks pressed against a block
        double lowest = 999;

        abstract String name();

        abstract void build(WorldServer ws, EntityPlayerMP mp);

        abstract void begin(Minecraft mc);

        /** Null while still going, else the outcome. */
        abstract String tick(Minecraft mc, int ticks);

        abstract int timeout();

        /** True for a course that is about a screen. For the others an open screen means somebody interfered. */
        boolean opensScreens() {
            return false;
        }

        void end(Minecraft mc) {
            MassiveOsFreakyAddons.config.autoMineEnabled = false;
            PathWalker.stop();
        }

        void watch(Minecraft mc) {
            if (mc.thePlayer.isCollidedHorizontally && !mc.thePlayer.isOnLadder()) {
                bumps++;
            }
            lowest = Math.min(lowest, mc.thePlayer.posY);
            if (TRACE) {
                trace(mc, name());
            }
        }

        String where(Minecraft mc) {
            return String.format("at %.1f %.1f %.1f, health %.0f, %d ticks against a block",
                    mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, mc.thePlayer.getHealth(), bumps);
        }
    }

    /**
     * Walk to celle across forty blocks of pillars and pits. The pits are three
     * deep: no damage, and no way back out, so walking into one ends the walk.
     */
    private static final class Course extends Scenario {
        private final BlockPos goal = new BlockPos(142, 61, -688);

        String name() {
            return "walk: pillars and pits";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 96, 56, -704, 144, 60, -672, stone());
            fill(ws, 96, 61, -704, 144, 70, -672, air());
            fill(ws, 95, 61, -705, 145, 63, -705, stone());
            fill(ws, 95, 61, -671, 145, 63, -671, stone());
            fill(ws, 95, 61, -705, 95, 63, -671, stone());
            fill(ws, 145, 61, -705, 145, 63, -671, stone());
            Random rng = new Random(4181L);
            for (int i = 0; i < 260; i++) {
                int x = 100 + rng.nextInt(40), z = -702 + rng.nextInt(29);
                if (rng.nextInt(100) < 55) {
                    fill(ws, x, 61, z, x, 63, z, stone());
                } else {
                    fill(ws, x, 58, z, x, 60, z, air());
                }
            }
            place(mp, 98.5, 61, -687.5, false);
        }

        void begin(Minecraft mc) {
            PathWalker.walkTo(goal);
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            if (mc.thePlayer.posY < 60.5) {
                return "FAIL  walked into a pit after " + ticks / 20 + "s. " + where(mc);
            }
            if (!PathWalker.isActive()) {
                double dx = goal.getX() + 0.5 - mc.thePlayer.posX, dz = goal.getZ() + 0.5 - mc.thePlayer.posZ;
                boolean there = Math.sqrt(dx * dx + dz * dz) < 2.5;
                return (there ? "PASS  arrived in " : "FAIL  gave up after ") + String.format("%.1f", ticks / 20.0)
                        + "s, " + bumps + " ticks against a block";
            }
            return null;
        }

        int timeout() {
            return 20 * 90;
        }
    }

    /** Shared by the walks that have nowhere to fall: arrive, and count the bumps. */
    private abstract static class Walk extends Scenario {
        abstract BlockPos goal();

        void begin(Minecraft mc) {
            PathWalker.walkTo(goal());
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            if (!PathWalker.isActive()) {
                double dx = goal().getX() + 0.5 - mc.thePlayer.posX, dz = goal().getZ() + 0.5 - mc.thePlayer.posZ;
                boolean there = Math.sqrt(dx * dx + dz * dz) < 2.5;
                return (there ? "PASS  arrived in " : "FAIL  gave up after ") + String.format("%.1f", ticks / 20.0)
                        + "s, " + bumps + " ticks against a block";
            }
            return null;
        }

        int timeout() {
            return 20 * 90;
        }
    }

    /**
     * Walk to celle down a corridor one block wide with eight right-angle
     * turns: the tightest place there is, and every turn a corner to clip.
     */
    private static final class Corridor extends Walk {
        String name() {
            return "walk: narrow corridor";
        }

        BlockPos goal() {
            return new BlockPos(142, 61, -645);
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 96, 56, -660, 144, 63, -630, stone());
            fill(ws, 96, 64, -660, 144, 70, -630, air());
            int[][] legs = {{98, -645, 106, -645}, {106, -645, 106, -651}, {106, -651, 114, -651},
                    {114, -651, 114, -639}, {114, -639, 122, -639}, {122, -639, 122, -651},
                    {122, -651, 130, -651}, {130, -651, 130, -645}, {130, -645, 142, -645}};
            for (int[] l : legs) {
                fill(ws, l[0], 61, l[1], l[2], 63, l[3], air());
            }
            place(mp, 98.5, 61, -644.5, false);
        }
    }

    /** Forty blocks of nothing: the plain running speed, to hold the others against. */
    private static final class OpenField extends Walk {
        String name() {
            return "walk: open field";
        }

        BlockPos goal() {
            return new BlockPos(142, 61, -610);
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 96, 58, -625, 146, 60, -595, stone());
            fill(ws, 96, 61, -625, 146, 70, -595, air());
            fill(ws, 95, 61, -626, 147, 62, -626, stone());
            fill(ws, 95, 61, -594, 147, 62, -594, stone());
            fill(ws, 95, 61, -626, 95, 62, -594, stone());
            fill(ws, 147, 61, -626, 147, 62, -594, stone());
            place(mp, 98.5, 61, -619.5, false);
        }
    }

    /**
     * Walk to celle from the rim of the mine to its floor, 14 down, with the
     * ladder wall 12 blocks along. Jumping costs five and a half hearts.
     */
    private static final class DownTheLadder extends Walk {
        private float lowest = 20f;

        String name() {
            return "walk: down a ladder";
        }

        BlockPos goal() {
            return new BlockPos(45, 47, -684);
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 46);
            place(mp, 45.5, 61, -686.5, false);
        }

        private String arrived;
        private int since;

        String tick(Minecraft mc, int ticks) {
            lowest = Math.min(lowest, mc.thePlayer.getHealth());
            if (arrived == null) {
                arrived = super.tick(mc, ticks);
                since = ticks;
                return null;
            }
            // "Arrived" is called from the air on the way down. Wait for the landing.
            return ticks - since < 40 ? null : arrived + ", health " + (int) lowest;
        }
    }

    /**
     * Auto Mine with a full bag, 14 down in the default mine: out by the ladder
     * wall, round the rim to the deposit sign, then (bag emptied) back in and
     * mining again.
     */
    private static final class MineRoundTrip extends Scenario {
        private int leg = 0;
        private int legStart = 0;
        private int outTicks;
        private volatile boolean emptied;

        String name() {
            return "mine: out and back";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 46);
            place(mp, 45.5, 47, -683.5, true);
        }

        void begin(Minecraft mc) {
            MassiveOsFreakyAddons.config.autoMineEnabled = true;
        }

        String tick(final Minecraft mc, int ticks) {
            watch(mc);
            if (ticks == 60 || ticks == 160 || leg == 1 && ticks == legStart + 100) {
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "mine-" + (leg == 1 ? "back" : ticks) + ".png",
                        mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            }
            if (mc.thePlayer.getHealth() <= 0f) {
                return "FAIL  died. " + where(mc);
            }
            if (leg == 0 && eyeDist(mc, DEPOSIT) <= 3.3) {
                outTicks = ticks;
                leg = 1;
                legStart = ticks;
                final MinecraftServer server = mc.getIntegratedServer();
                final String name = mc.thePlayer.getName();
                server.addScheduledTask(new Runnable() {
                    public void run() {
                        EntityPlayerMP mp = server.getConfigurationManager().getPlayerByUsername(name);
                        for (int i = 1; i < 36; i++) {
                            mp.inventory.mainInventory[i] = null;
                        }
                        mp.inventoryContainer.detectAndSendChanges();
                        emptied = true;
                    }
                });
            }
            if (leg == 1 && emptied) {
                // Back in means a block of the working layer has been broken.
                for (int x = 34; x <= 55; x++) {
                    for (int z = -685; z <= -683; z++) {
                        if (mc.theWorld.isAirBlock(new BlockPos(x, 46, z))) {
                            return String.format("PASS  out in %.1fs, back and mining %.1fs later, health %.0f, "
                                            + "%d ticks against a block",
                                    outTicks / 20.0, (ticks - legStart) / 20.0, mc.thePlayer.getHealth(), bumps);
                        }
                    }
                }
            }
            return null;
        }

        String where(Minecraft mc) {
            return (leg == 0 ? "Never reached the deposit sign. " : "Reached the sign, never got back to mining. ")
                    + super.where(mc);
        }

        int timeout() {
            return 20 * 150;
        }
    }

    /**
     * The mine is filled up again: with the bot on the top layer, deep down, idle in
     * an empty mine, and on its way up the ladder. On the top layer five blocks are put
     * back one at a time first, which is no reset.
     */
    private static final class Reset extends Scenario {
        private final String kind;
        private int before, singles, filledAt = -1, seenAt = -1, idle;
        private WorldServer world;
        private EntityPlayerMP player;

        Reset(String kind) {
            this.kind = kind;
        }

        String name() {
            return "mine: reset " + kind;
        }

        private boolean ladder() {
            return "ladder".equals(kind);
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            world = ws;
            player = mp;
            int top = "top".equals(kind) ? 60 : "empty".equals(kind) ? 42 : 46;
            mine(ws, top);
            if (top == 42) {
                fill(ws, 40, 42, -685, 55, 42, -683, air());
            }
            place(mp, 36.5, top + 1, -683.5, ladder());
        }

        void begin(Minecraft mc) {
            before = AutoMine.refills;
            MassiveOsFreakyAddons.config.autoMineEnabled = true;
        }

        private boolean ready(Minecraft mc, int ticks) {
            if ("top".equals(kind)) {
                int gone = air(mc, 34, 60, -685, 55, 60, -683);
                if (gone >= 15 && singles < 5 && ticks % 15 == 0) {
                    singles++;
                    put(1);
                }
                return singles == 5 && gone >= 25;
            }
            if ("deep".equals(kind)) {
                return air(mc, 34, 46, -685, 55, 46, -683) >= 20;
            }
            if ("empty".equals(kind)) {
                return air(mc, 34, 42, -685, 55, 42, -683) == 66 && ++idle > 60;
            }
            return mc.thePlayer.isOnLadder() && mc.thePlayer.posY > 52;
        }

        /** This many blocks of the top layer back, or with 0 all of the mine, and the player up on the rim. */
        private void put(final int some) {
            MinecraftServer.getServer().addScheduledTask(new Runnable() {
                public void run() {
                    int n = 0;
                    for (int x = 34; x <= 55 && some > 0; x++) {
                        BlockPos p = new BlockPos(x, 60, -685);
                        if (world.isAirBlock(p) && player.getDistanceSq(p) > 9 && n++ < some) {
                            world.setBlockState(p, Blocks.cobblestone.getDefaultState(), 2);
                        }
                    }
                    if (some == 0) {
                        if ("top".equals(kind)) {
                            player.addChatMessage(new net.minecraft.util.ChatComponentText("cmine1 resetter!"));
                        }
                        if (!ladder()) {
                            player.playerNetServerHandler.setPlayerLocation(player.posX, 61, -686.5, 0f, 0f);
                        }
                        fill(world, 34, 42, -685, 55, 60, -683, Blocks.cobblestone.getDefaultState());
                    }
                }
            });
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            if (ticks == 20) {
                before = AutoMine.refills; // the course being built was a refill of the one before it
            }
            if (ticks <= 20) {
                return null;
            }
            int seen = AutoMine.refills - before;
            if (filledAt < 0) {
                if (seen > 0) {
                    return "FAIL  saw a reset that was not there, " + singles + " put back. " + where(mc);
                }
                if (ready(mc, ticks)) {
                    filledAt = ticks;
                    put(0);
                }
                return null;
            }
            if (seenAt < 0 && seen > 0) {
                seenAt = ticks;
            }
            if (seenAt < 0 && ticks - filledAt > 60) {
                return "FAIL  did not see it. " + where(mc);
            }
            boolean on = ladder() ? eyeDist(mc, DEPOSIT) <= 3.3 : air(mc, 34, 60, -685, 55, 60, -683) >= 10;
            if (seenAt < 0 || !on) {
                return null;
            }
            boolean ok = seen == 1 && seenAt - filledAt <= 20 && mc.thePlayer.getHealth() >= 20f;
            return (ok ? "PASS" : "FAIL") + String.format("  seen after %.2fs (%d times), at work again %.1fs after it, health %.0f",
                    (seenAt - filledAt) / 20.0, seen, (ticks - filledAt) / 20.0, mc.thePlayer.getHealth());
        }

        String where(Minecraft mc) {
            return (filledAt < 0 ? "Never got to the reset. " : "") + super.where(mc);
        }

        int timeout() {
            return 20 * 90;
        }
    }

    /**
     * Farm Bot with three places: its own celle, one with the door shut in the middle,
     * and one with the door open. It has to get past the shut one, harvest the last,
     * and stop at ten harvested.
     */
    private static final class FarmPlaces extends Scenario {
        private static final int[] ROOMS = {83, 93, 103};
        private List<FarmSpot> was;
        private int minutes, count, from, at0;
        private double highest;

        String name() {
            return "farm: next celle";
        }

        private static void door(WorldServer ws, int x, boolean open) {
            IBlockState d = Blocks.oak_door.getDefaultState().withProperty(net.minecraft.block.BlockDoor.FACING, EnumFacing.SOUTH)
                    .withProperty(net.minecraft.block.BlockDoor.OPEN, open);
            ws.setBlockState(new BlockPos(x, 61, -654), d, 2);
            ws.setBlockState(new BlockPos(x, 62, -654),
                    d.withProperty(net.minecraft.block.BlockDoor.HALF, net.minecraft.block.BlockDoor.EnumDoorHalf.UPPER), 2);
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 76, 58, -664, 110, 60, -646, stone());
            fill(ws, 76, 61, -664, 110, 66, -646, air());
            for (int x : ROOMS) {
                fill(ws, x - 3, 61, -660, x + 3, 63, -654, stone());
                fill(ws, x - 2, 61, -659, x + 2, 63, -655, air());
                fill(ws, x - 2, 60, -659, x + 2, 60, -659, Blocks.farmland.getDefaultState().withProperty(net.minecraft.block.BlockFarmland.MOISTURE, 7));
                fill(ws, x - 2, 61, -659, x + 2, 61, -659, Blocks.wheat.getDefaultState().withProperty(net.minecraft.block.BlockCrops.AGE, 7));
                door(ws, x, x != 93);
            }
            place(mp, 83.5, 61, -656.5, false);
            mp.inventory.mainInventory[1] = new ItemStack(Items.wheat_seeds, 32);
            mp.sendContainerToPlayer(mp.inventoryContainer);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            was = c.farmSpots;
            minutes = c.farmStopMinutes;
            count = c.farmStopCount;
            c.farmSpots = new ArrayList<FarmSpot>();
            FarmRound.addHere();
            for (int x : new int[] {93, 103}) {
                c.farmSpots.add(new FarmSpot("Celle " + x, new BlockPos(x, 61, -657), 0, CelleScanner.server()));
            }
            c.farmStopMinutes = 0;
            c.farmStopCount = 10;
            from = FarmBot.harvested;
            c.farmBotEnabled = true;
        }

        void end(Minecraft mc) {
            super.end(mc);
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.farmBotEnabled = false;
            c.farmSpots = was;
            c.farmStopMinutes = minutes;
            c.farmStopCount = count;
            c.save();
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            highest = Math.max(highest, mc.thePlayer.posY);
            int got = FarmBot.harvested - from;
            if (at0 == 0 && got == 5) {
                at0 = ticks;
            }
            if (MassiveOsFreakyAddons.config.farmBotEnabled) {
                return null;
            }
            boolean there = Math.abs(mc.thePlayer.posX - 103.5) < 3;
            return (got == 10 && there && highest < 61.3 ? "PASS" : "FAIL") + String.format(
                    "  own celle in %.1fs, past the shut door and done with the next at %.1fs, %d harvested, stopped by itself, highest %.2f. ",
                    at0 / 20.0, ticks / 20.0, got, highest) + where(mc);
        }

        String where(Minecraft mc) {
            return FarmBot.harvested - from + " harvested, going to " + FarmBot.goingTo() + ". " + super.where(mc);
        }

        int timeout() {
            return 20 * 80;
        }
    }

    /**
     * Two sold celler side by side, one of them your own. Yours has the violet label
     * and nothing else, the other its orange box. With the violet labels off it is an
     * ordinary celle again.
     */
    private static final class OwnCelle extends Scenario {
        private final StringBuilder wrong = new StringBuilder();
        private final List<String> mine = new ArrayList<String>();
        private boolean enabled, esp, labels, violet;
        private int min, max;
        private double far;
        private String block;

        String name() {
            return "full: own celle label";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 76, 58, -664, 92, 60, -646, stone());
            fill(ws, 76, 61, -664, 92, 66, -646, air());
            fill(ws, 78, 61, -661, 90, 64, -661, stone());
            String[] ids = {"C1413", "C1414"};
            for (int i = 0; i < 2; i++) {
                BlockPos p = new BlockPos(82 + i * 4, 62, -660);
                ws.setBlockState(p, Blocks.wall_sign.getDefaultState().withProperty(net.minecraft.block.BlockWallSign.FACING, EnumFacing.SOUTH), 2);
                net.minecraft.tileentity.TileEntitySign t = (net.minecraft.tileentity.TileEntitySign) ws.getTileEntity(p);
                String[] said = {"SOLGT", "Otto", ids[i], "Tilbage: 1t 40m"};
                for (int k = 0; k < 4; k++) {
                    t.signText[k] = new net.minecraft.util.ChatComponentText(said[k]);
                }
                t.markDirty();
                ws.markBlockForUpdate(p);
            }
            mp.playerNetServerHandler.setPlayerLocation(84.5, 61, -655.5, 180f, 0f);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            enabled = c.enabled;
            esp = c.espEnabled;
            labels = c.espLabels;
            violet = c.mineCellerEspEnabled;
            min = c.minHours;
            max = c.maxHours;
            far = c.espMaxDistance;
            block = c.celleBlock;
            mine.addAll(c.myCelleIds);
            c.enabled = c.espEnabled = c.espLabels = c.mineCellerEspEnabled = true;
            c.minHours = 0;
            c.maxHours = 24;
            c.espMaxDistance = 0;
            c.celleBlock = "";
            c.myCelleIds.clear();
            c.myCelleIds.add("c1413");
        }

        void end(Minecraft mc) {
            super.end(mc);
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.enabled = enabled;
            c.espEnabled = esp;
            c.espLabels = labels;
            c.mineCellerEspEnabled = violet;
            c.minHours = min;
            c.maxHours = max;
            c.espMaxDistance = far;
            c.celleBlock = block;
            c.myCelleIds.clear();
            c.myCelleIds.addAll(mine);
        }

        /** The celler given an orange or green box in the last frame. */
        @SuppressWarnings("unchecked")
        private static String boxed() {
            try {
                java.lang.reflect.Field e = MassiveOsFreakyAddons.class.getDeclaredField("esp");
                e.setAccessible(true);
                java.lang.reflect.Field v = CelleEsp.class.getDeclaredField("visible");
                v.setAccessible(true);
                java.util.TreeSet<String> ids = new java.util.TreeSet<String>();
                for (Celle c : (List<Celle>) v.get(e.get(null))) {
                    ids.add(c.celleId.toUpperCase());
                }
                return ids.toString();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        String tick(Minecraft mc, int ticks) {
            if (ticks == 80) {
                if (!"[C1414]".equals(boxed())) {
                    wrong.append("boxed with the violet label on: ").append(boxed()).append(". ");
                }
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "full-6-own-celle.png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                MassiveOsFreakyAddons.config.mineCellerEspEnabled = false;
            }
            if (ticks < 120) {
                return null;
            }
            if (!"[C1413, C1414]".equals(boxed())) {
                wrong.append("boxed with it off: ").append(boxed()).append(". ");
            }
            return wrong.length() == 0 ? "PASS  only the violet label on your own, the box is back with it off" : "FAIL  " + wrong;
        }

        int timeout() {
            return 20 * 15;
        }
    }

    /** The mine guide, with right-clicks sent the way the game sends them. */
    private static final class Guide extends Scenario {
        private final StringBuilder wrong = new StringBuilder();
        private int index;

        String name() {
            return "full: the mine guide";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 54);
            place(mp, 45.5, 61, -686.5, false);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            index = c.mineProfileIndex;
            c.mineProfiles.add(new MineProfile("Guidemine"));
            c.mineProfileIndex = c.mineProfiles.size() - 1;
            MineGuide.start();
        }

        void end(Minecraft mc) {
            super.end(mc);
            MineGuide.stop();
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.mineProfiles.remove(c.mineProfiles.size() - 1);
            c.mineProfileIndex = index;
            c.mineAreaSet = false; // the default mine again, for the courses after this one
            c.save();
            AutoMine.invalidatePlan();
        }

        private void expect(boolean ok, String what) {
            if (!ok) {
                wrong.append(wrong.length() == 0 ? "" : "; ").append(what);
            }
        }

        private static void click(Minecraft mc, int x, int y, int z) {
            try {
                net.minecraftforge.client.event.MouseEvent e = new net.minecraftforge.client.event.MouseEvent();
                for (String f : new String[] {"button", "buttonstate"}) {
                    java.lang.reflect.Field one = e.getClass().getField(f);
                    one.setAccessible(true);
                    one.set(e, "button".equals(f) ? (Object) Integer.valueOf(1) : (Object) Boolean.TRUE);
                }
                mc.inGameHasFocus = true;
                mc.objectMouseOver = new net.minecraft.util.MovingObjectPosition(new net.minecraft.util.Vec3(x, y, z), EnumFacing.UP, new BlockPos(x, y, z));
                AutoMine.INSTANCE.onMouseInput(e);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        String tick(Minecraft mc, int ticks) {
            MineProfile p = MassiveOsFreakyAddons.config.activeMineProfile();
            if (ticks == 20) {
                expect(AutoMine.pickMode == AutoMine.PICK_AREA, "did not begin with the area");
                MineGuide.skip();
                expect(AutoMine.pickMode == AutoMine.PICK_AREA, "the area could be skipped");
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "full-3-guide.png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                click(mc, 34, 60, -685);
                click(mc, 55, 42, -683);
                expect(p.areaSet && AutoMine.pickMode == AutoMine.PICK_SHOP, "the area did not lead on to the pickaxe sign");
                click(mc, 40, 60, -690);
                expect(p.shopSet && AutoMine.pickMode == AutoMine.PICK_DEPOSIT, "the pickaxe sign did not lead on to the bin");
                MineGuide.skip();
                expect(!p.depositSet && p.noDeposit && AutoMine.pickMode == AutoMine.PICK_IRON, "skipping the bin did not lead on to the iron");
                click(mc, 42, 60, -690);
                expect(p.ironSet && !MineGuide.on() && AutoMine.pickMode == AutoMine.PICK_NONE, "it did not end after the iron");
            }
            return ticks < 40 ? null : (wrong.length() == 0 ? "PASS  " : "FAIL  " + wrong + ". ") + p.configuredCount() + " of 4 set, the bin skipped";
        }

        int timeout() {
            return 20 * 10;
        }
    }

    /** Auto Mine switched on up on the rim, right beside the ladder: down the ladder, not down the shaft. */
    private static final class RimStart extends Scenario {
        private final double x, z;
        private final int top;
        private float lowest = 20f;

        RimStart(double x, double z, int top) {
            this.x = x;
            this.z = z;
            this.top = top;
        }

        String name() {
            return "mine: rim start " + (int) x + " " + (int) z;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, top);
            place(mp, x, 61, z, false);
        }

        void begin(Minecraft mc) {
            MassiveOsFreakyAddons.config.autoMineEnabled = true;
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            lowest = Math.min(lowest, mc.thePlayer.getHealth());
            if (air(mc, 34, top, -685, 55, top, -683) < 3) {
                return null;
            }
            return (lowest >= 20f ? "PASS" : "FAIL  fell.") + String.format("  mining after %.1fs, health never under %.0f", ticks / 20.0, lowest);
        }

        int timeout() {
            return 20 * 60;
        }
    }

    /**
     * Auto Mine with a full bag at the bottom of a 1x1 pit five deep inside the
     * mine. No way out by air, so it has to dig one, then go and deposit.
     */
    private static final class TrappedInAPit extends Scenario {
        String name() {
            return "mine: dig out of a pit";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 55);
            fill(ws, 45, 51, -684, 45, 55, -684, air());
            place(mp, 45.5, 51, -683.5, true);
        }

        void begin(Minecraft mc) {
            MassiveOsFreakyAddons.config.autoMineEnabled = true;
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            if (eyeDist(mc, DEPOSIT) <= 3.3) {
                int dug = -5; // the pit itself
                for (int x = 34; x <= 55; x++) {
                    for (int y = 42; y <= 55; y++) {
                        for (int z = -685; z <= -683; z++) {
                            if (mc.theWorld.isAirBlock(new BlockPos(x, y, z))) {
                                dug++;
                            }
                        }
                    }
                }
                return String.format("PASS  at the deposit sign in %.1fs, %d blocks dug to get out", ticks / 20.0, dug);
            }
            return null;
        }

        int timeout() {
            return 20 * 150;
        }
    }

    /**
     * The working layer is 46 throughout these three. Standing on it is feet
     * level 47, on the floor it leaves behind 46; anything lower is a hole.
     */
    private abstract static class HoleScenario extends Scenario {
        int inHole;          // ticks spent standing below the floor of the working layer
        float lowestHealth = 20f;

        void begin(Minecraft mc) {
            MassiveOsFreakyAddons.config.autoMineEnabled = true;
        }

        void watchHoles(Minecraft mc) {
            watch(mc);
            if (mc.thePlayer.onGround && mc.thePlayer.posY < 45.5) {
                inHole++;
            }
            lowestHealth = Math.min(lowestHealth, mc.thePlayer.getHealth());
        }

        String where(Minecraft mc) {
            return inHole / 20 + "s spent in a hole. " + super.where(mc);
        }
    }

    /** The server's own mines: from the rim down the ladder, mine, and out to the bin with a full bag. */
    private static final class InRealMine extends HoleScenario {
        private final RealMine mine;
        private final int layer;
        private int mined, full = -1;

        InRealMine(RealMine mine) {
            this.mine = mine;
            this.layer = mine.top - 6;
        }

        String name() {
            return "mine: the server's " + mine.key + " mine";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine.build(ws);
            mine.fill(ws, layer);
            place(mp, 0, 90, 0, false);
            mine.rim(mp);
        }

        void begin(Minecraft mc) {
            mine.profile(MassiveOsFreakyAddons.config.activeMineProfile());
            AutoMine.invalidatePlan();
            MassiveOsFreakyAddons.config.autoMineEnabled = true;
        }

        void end(Minecraft mc) {
            super.end(mc);
            MineProfile p = MassiveOsFreakyAddons.config.activeMineProfile();
            p.areaSet = p.shopSet = p.depositSet = p.noDeposit = false;
            AutoMine.invalidatePlan();
        }

        String tick(Minecraft mc, int ticks) {
            watchHoles(mc);
            if (ticks == 5) {
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "mine-" + mine.key + ".png",
                        mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            }
            if (full < 0) {
                mined = air(mc, mine.from.getX(), layer, mine.from.getZ(), mine.to.getX(), layer, mine.to.getZ());
                if (mined >= 30) {
                    if (mine.bin == null) {
                        return done(mc, ticks, "");
                    }
                    full = ticks;
                    final String who = mc.thePlayer.getName();
                    final MinecraftServer server = mc.getIntegratedServer();
                    server.addScheduledTask(new Runnable() {
                        public void run() {
                            EntityPlayerMP mp = server.getConfigurationManager().getPlayerByUsername(who);
                            for (int i = 1; i < 36; i++) {
                                mp.inventory.mainInventory[i] = new ItemStack(Blocks.cobblestone, 64);
                            }
                            mp.sendContainerToPlayer(mp.inventoryContainer);
                        }
                    });
                }
            } else if (eyeDist(mc, mine.bin) <= 4.5) {
                return done(mc, ticks, String.format(", at the bin %.1fs later", (ticks - full) / 20.0));
            }
            return ticks < timeout() - 1 ? null : "FAIL  " + mined + " blocks mined" + (full < 0 ? "" : ", never got to the bin") + ". " + where(mc);
        }

        private String done(Minecraft mc, int ticks, String more) {
            return (mc.thePlayer.getHealth() < 20 ? "FAIL  hurt. " : "PASS  ") + mine.columns() + " columns, 30 blocks mined by "
                    + String.format("%.1fs", (full < 0 ? ticks : full) / 20.0) + more + ". " + where(mc);
        }

        int timeout() {
            return 20 * 120;
        }
    }

    /**
     * Plain mining, nothing in the way: a whole layer and the start of the next.
     * This is the bot's day job, and the number every other change is held against.
     */
    private static final class TwoLayers extends HoleScenario {
        private int firstDone = -1;
        private final int before = ghosts();

        String name() {
            return "mine: two clean layers";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 46);
            place(mp, 35.5, 47, -683.5, false);
        }

        String tick(Minecraft mc, int ticks) {
            watchHoles(mc);
            int first = air(mc, 34, 46, -685, 55, 46, -683);
            int second = air(mc, 34, 45, -685, 55, 45, -683);
            if (firstDone < 0 && first == 66) {
                firstDone = ticks;
            }
            if (second >= 20) {
                return (ghosts() == before ? "PASS" : "FAIL  " + (ghosts() - before) + " ghosts where there are none.")
                        + String.format("  first layer in %.1fs, 20 blocks into the second %.1fs later, "
                        + "%.1f blocks a minute overall", firstDone / 20.0, (ticks - firstDone) / 20.0,
                        (first + second) * 1200.0 / ticks);
            }
            if (ticks >= timeout() - 1) {
                return "FAIL  " + first + " of 66 on the first layer, " + second + " on the second. " + where(mc);
            }
            return null;
        }

        int timeout() {
            return 20 * 150;
        }
    }

    /** How many ghosts Auto Mine says it has met, or -1 for a version that does not count them. */
    private static int ghosts() {
        try {
            java.lang.reflect.Field f = AutoMine.class.getDeclaredField("ghosts");
            f.setAccessible(true);
            return f.getInt(null);
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * A server that does not go along with every block, 200 ms away. One break in
     * eight it never hears of: gone here, still there. One in eight it puts back.
     * Both only the first time. And one block it always puts back.
     */
    private static final class Ghosts extends HoleScenario {
        private static final BlockPos GUARDED = new BlockPos(44, 46, -684);
        private final java.util.Set<BlockPos> refused = java.util.Collections.synchronizedSet(new java.util.HashSet<BlockPos>());
        private volatile int silent, back, guarded;
        private io.netty.channel.Channel line;
        private WorldServer world;
        private int before, inside, tickLeft = -1;

        String name() {
            return "mine: ghost blocks";
        }

        void build(final WorldServer ws, EntityPlayerMP mp) {
            world = ws;
            mine(ws, 46);
            place(mp, 35.5, 47, -683.5, false);
            line = mp.playerNetServerHandler.getNetworkManager().channel();
            line.pipeline().addBefore("packet_handler", "ghosts", new io.netty.channel.ChannelDuplexHandler() {
                @Override
                public void channelRead(io.netty.channel.ChannelHandlerContext ctx, Object msg) throws Exception {
                    if (msg instanceof net.minecraft.network.play.client.C07PacketPlayerDigging) {
                        net.minecraft.network.play.client.C07PacketPlayerDigging d = (net.minecraft.network.play.client.C07PacketPlayerDigging) msg;
                        if (d.getStatus() == net.minecraft.network.play.client.C07PacketPlayerDigging.Action.STOP_DESTROY_BLOCK) {
                            BlockPos p = d.getPosition();
                            int h = Math.abs(p.getX() * 7 + p.getZ() * 13 + p.getY()) % 8;
                            boolean always = GUARDED.equals(p);
                            if (always || h < 2 && refused.add(p)) {
                                if (always) {
                                    guarded++;
                                } else if (h == 0) {
                                    silent++;
                                } else {
                                    back++;
                                }
                                if (always || h == 1) {
                                    ctx.pipeline().write(new net.minecraft.network.play.server.S23PacketBlockChange(ws, p));
                                    ctx.pipeline().flush();
                                }
                                return;
                            }
                        }
                    }
                    super.channelRead(ctx, msg);
                }

                @Override
                public void write(final io.netty.channel.ChannelHandlerContext ctx, final Object msg,
                                  final io.netty.channel.ChannelPromise promise) throws Exception {
                    if (msg instanceof net.minecraft.network.play.server.S23PacketBlockChange
                            || msg instanceof net.minecraft.network.play.server.S22PacketMultiBlockChange) {
                        ctx.executor().schedule(new Runnable() {
                            public void run() {
                                ctx.writeAndFlush(msg, promise);
                            }
                        }, 200, java.util.concurrent.TimeUnit.MILLISECONDS);
                        return;
                    }
                    super.write(ctx, msg, promise);
                }
            });
        }

        void begin(Minecraft mc) {
            before = ghosts();
            super.begin(mc);
        }

        private int left(int y) {
            int n = 0;
            for (int x = 34; x <= 55; x++) {
                for (int z = -685; z <= -683; z++) {
                    n += world.isAirBlock(new BlockPos(x, y, z)) ? 0 : 1;
                }
            }
            return n;
        }

        String tick(Minecraft mc, int ticks) {
            watchHoles(mc);
            BlockPos feet = new BlockPos(mc.thePlayer);
            inside += world.isAirBlock(feet) && world.isAirBlock(feet.up()) ? 0 : 1;
            int upper = left(46), lower = 66 - left(45);
            if (tickLeft < 0 && upper <= 1) {
                tickLeft = ticks;
            }
            if (lower < 25 && ticks < timeout() - 1) {
                return null;
            }
            int seen = ghosts() - before;
            // Stepping into a fresh hole before the answer is back cannot be helped: not for long, though.
            boolean ok = upper == 1 && inside <= 10 && seen <= silent + back + guarded && seen >= silent + back + guarded - 2 && guarded <= 8 && lower >= 25;
            return (ok ? "PASS  " : "FAIL  ") + String.format("the server still has %d of 66 on the layer (1 is guarded), clear after %.1fs, "
                    + "%d on the next by %.1fs. %d refused in silence, %d put back, the guarded one tried %d times. %d noticed, %d ticks inside a block",
                    upper, tickLeft / 20.0, lower, ticks / 20.0, silent, back, guarded, seen, inside);
        }

        void end(Minecraft mc) {
            super.end(mc);
            line.pipeline().remove("ghosts");
        }

        int timeout() {
            // The human movement digs 55 blocks a minute where the ordinary does 74.
            return 20 * (HumanModel.isHumanized() ? 150 : 100);
        }
    }

    /**
     * Auto Mine on a layer other players have dug six pits into, three deep
     * below the floor: no damage, no way out but digging. A bot that walks in
     * straight lines between blocks ends up in one.
     */
    private static final class LayerWithPits extends HoleScenario {
        private static final int[][] PITS = {{38, -684}, {41, -685}, {44, -683}, {47, -684}, {50, -685}, {53, -683}};

        String name() {
            return "mine: layer with pits";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 46);
            for (int[] p : PITS) {
                fill(ws, p[0], 43, p[1], p[0], 46, p[1], air());
            }
            place(mp, 35.5, 47, -683.5, false);
        }

        String tick(Minecraft mc, int ticks) {
            watchHoles(mc);
            int mined = air(mc, 34, 46, -685, 55, 46, -683) - PITS.length;
            int left = 66 - PITS.length - mined;
            if (left == 0 || ticks >= timeout() - 1) {
                // Blocks gone from under the layer, other than the pits themselves.
                int below = air(mc, 34, 42, -685, 55, 45, -683) - PITS.length * 3;
                String how = left == 0 ? String.format("layer cleared in %.1fs", ticks / 20.0)
                        : mined + " of " + (66 - PITS.length) + " blocks in " + ticks / 20 + "s";
                // A hole is somewhere the bot stays stuck. Stepping through the edge of one is not the point.
                return (inHole <= 20 && mined >= 40 ? "PASS  " : "FAIL  ") + how + ", "
                        + String.format("%.1f", inHole / 20.0) + "s in a hole, " + below
                        + " blocks dug below the layer, lowest health " + (int) lowestHealth;
            }
            return null;
        }

        int timeout() {
            return 20 * 90;
        }
    }

    /**
     * Auto Mine switched on at the bottom of a pit, two below the floor of the
     * layer it is meant to be mining. It has to get out and get on with the layer.
     */
    private static final class FellInAHole extends HoleScenario {
        private int outAt = -1;

        String name() {
            return "mine: fell in a hole";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 46);
            fill(ws, 40, 44, -684, 40, 46, -684, air());
            place(mp, 40.5, 44, -683.5, false);
        }

        String tick(Minecraft mc, int ticks) {
            watchHoles(mc);
            if (outAt < 0 && mc.thePlayer.onGround && mc.thePlayer.posY >= 45.5) {
                outAt = ticks;
            }
            int mined = air(mc, 34, 46, -685, 55, 46, -683) - 1;
            int below = air(mc, 34, 42, -685, 55, 45, -683) - 2;
            if (outAt >= 0 && mined >= 12) {
                return String.format("PASS  out in %.1fs, 12 blocks of the layer mined by %.1fs, %d blocks dug below it",
                        outAt / 20.0, ticks / 20.0, below);
            }
            if (ticks >= timeout() - 1) {
                return "FAIL  " + (outAt < 0 ? "never got out" : String.format("out in %.1fs", outAt / 20.0)) + ", "
                        + mined + " blocks of the layer mined, " + below + " dug below it. " + where(mc);
            }
            return null;
        }

        int timeout() {
            return 20 * 75;
        }
    }

    /**
     * The same, seven below the floor in a shaft one block square: the kind a
     * player digs straight down. A long way to dig back up.
     */
    private static final class DeepShaft extends HoleScenario {
        private int outAt = -1;

        String name() {
            return "mine: down a deep shaft";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 54);
            fill(ws, 44, 47, -684, 44, 54, -684, air());
            place(mp, 44.5, 47, -683.5, false);
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            if (outAt < 0 && mc.thePlayer.onGround && mc.thePlayer.posY >= 53.5) {
                outAt = ticks;
            }
            int mined = air(mc, 34, 54, -685, 55, 54, -683) - 1;
            int below = air(mc, 34, 42, -685, 55, 53, -683) - 7;
            if (outAt >= 0 && mined >= 12) {
                return String.format("PASS  out in %.1fs, 12 blocks of the layer mined by %.1fs, %d blocks dug below it",
                        outAt / 20.0, ticks / 20.0, below);
            }
            if (ticks >= timeout() - 1) {
                return "FAIL  " + (outAt < 0 ? "never got out" : String.format("out in %.1fs", outAt / 20.0)) + ", "
                        + mined + " blocks of the layer mined, " + below + " dug below it. " + super.where(mc);
            }
            return null;
        }

        int timeout() {
            return 20 * 100;
        }
    }

    /**
     * A trench two wide and two below the floor, right across the mine, with
     * the next blocks to mine on the far side. No way round: through it, and
     * out again.
     */
    private static final class TrenchAcross extends HoleScenario {
        String name() {
            return "mine: trench across";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 46);
            fill(ws, 34, 46, -685, 40, 46, -683, air());   // the layer is already mined up to the trench...
            fill(ws, 44, 44, -685, 45, 46, -683, air());   // ...the trench
            place(mp, 38.5, 46, -683.5, false);
        }

        String tick(Minecraft mc, int ticks) {
            watchHoles(mc);
            int near = air(mc, 41, 46, -685, 43, 46, -683);
            int far = air(mc, 46, 46, -685, 55, 46, -683);
            if (far >= 6) {
                int below = air(mc, 34, 42, -685, 55, 45, -683) - 12;
                return String.format("PASS  6 blocks mined beyond the trench by %.1fs, %d blocks dug below the layer, "
                        + "lowest health %d", ticks / 20.0, below, (int) lowestHealth);
            }
            if (ticks >= timeout() - 1) {
                return "FAIL  " + near + " of 9 blocks before the trench, " + far + " beyond it. " + where(mc);
            }
            return null;
        }

        int timeout() {
            return 20 * 90;
        }
    }

    /**
     * The Lite edition's window, opened in the game: a picture of each page is
     * saved to run/screenshots, and the things on it are clicked to see that
     * they do what they say. Run with CELLE_EDITION=lite.
     *
     * Nothing here knows where anything is on the window. It asks for things by
     * name (GuiLite.where), so the window can be laid out again without this
     * having to be.
     */
    private static final class LiteWindow extends Scenario {
        private GuiLite gui;
        private final StringBuilder wrong = new StringBuilder();
        private int shots;
        // What the settings were, to put them back: this clicks on real settings.
        private boolean fast, afk, mineOn;
        private int afkEvery;
        private Integer theme;
        private Boolean loose;

        String name() {
            return "lite: the window";
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 54);
            place(mp, 45.5, 61, -686.5, false);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            fast = c.fastMineEnabled;
            afk = c.antiAfkEnabled;
            mineOn = c.autoMineEnabled;
            afkEvery = c.antiAfkIntervalSeconds;
            theme = c.autoMineOutlineTheme;
            loose = c.autoMineCollectLoose;
            c.fastMineEnabled = false;
            c.autoMineEnabled = false;
            c.antiAfkEnabled = true;
            c.autoMineOutlineTheme = Integer.valueOf(0);
            c.autoMineCollectLoose = Boolean.TRUE;
            File[] old = new File(mc.mcDataDir, "screenshots").listFiles();
            if (old != null) {
                for (File f : old) {
                    if (f.getName().startsWith("lite-")) {
                        f.delete();
                    }
                }
            }
            gui = new GuiLite("Auto Mine");
            mc.displayGuiScreen(gui);
        }

        void end(Minecraft mc) {
            super.end(mc);
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.fastMineEnabled = fast;
            c.antiAfkEnabled = afk;
            c.autoMineEnabled = false; // as every course leaves it
            c.antiAfkIntervalSeconds = afkEvery;
            c.autoMineOutlineTheme = theme;
            c.autoMineCollectLoose = loose;
            AutoMine.cancelPick();
            c.save();
        }

        private void shoot(Minecraft mc, String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, name + ".png", mc.displayWidth,
                    mc.displayHeight, mc.getFramebuffer());
            shots++;
        }

        private void click(String what) throws java.io.IOException {
            int[] at = gui.where(what);
            if (at == null) {
                expect(false, "there is no \"" + what + "\" on show");
                return;
            }
            gui.mouseClicked(at[0], at[1], 0);
        }

        private void expect(boolean ok, String what) {
            if (!ok) {
                wrong.append(wrong.length() == 0 ? "" : "; ").append(what);
            }
        }

        String tick(Minecraft mc, int ticks) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            mc.guiAchievement.clearAchievements(); // the game's own "press E" note sits over the corner of the window
            try {
                // A step a second: long enough for a frame to have been drawn before the picture.
                if (ticks == 20) {
                    expect(mc.currentScreen == gui, "the window did not open");
                    expect(gui.where("tab:Mine") != null, "it did not open on Auto Mine");
                    shoot(mc, "lite-1-auto-mine");
                    click("tab:Jern");
                } else if (ticks == 40) {
                    shoot(mc, "lite-2-auto-mine-jern");
                    click("check:Tag også løst jern");
                    expect(Boolean.FALSE.equals(c.autoMineCollectLoose), "the loose iron box did not switch it off");
                    click("check:Tag også løst jern");
                    expect(Boolean.TRUE.equals(c.autoMineCollectLoose), "...or back on");
                    click("tab:Omrids");
                } else if (ticks == 60) {
                    click("more:Farver");
                    expect(Integer.valueOf(1).equals(c.autoMineOutlineTheme), "the colours arrow did not move on a set");
                } else if (ticks == 80) {
                    shoot(mc, "lite-3-auto-mine-omrids");
                    click("less:Farver");
                    expect(Integer.valueOf(0).equals(c.autoMineOutlineTheme), "the colours arrow did not move back");
                    gui.keyTyped(' ', org.lwjgl.input.Keyboard.KEY_RIGHT); // past the last tab is the first
                    expect(gui.where("push:Område") != null, "the right arrow key did not turn to the next tab");
                    click("power");
                    expect(c.autoMineEnabled, "Start did not start Auto Mine");
                } else if (ticks == 100) {
                    shoot(mc, "lite-4-auto-mine-running");
                    click("power");
                    expect(!c.autoMineEnabled, "Stop did not stop it");
                    click("row:Fast Mine");
                } else if (ticks == 120) {
                    shoot(mc, "lite-5-fast-mine");
                    click("box:Fast Mine");
                    expect(c.fastMineEnabled, "the Fast Mine box did not switch it on");
                    gui.keyTyped(' ', org.lwjgl.input.Keyboard.KEY_SPACE);
                    expect(!c.fastMineEnabled, "space did not switch it back off");
                    gui.keyTyped(' ', org.lwjgl.input.Keyboard.KEY_DOWN);
                } else if (ticks == 140) {
                    expect(gui.where("push:Flyt listen") != null, "the down arrow key did not go to Celle Scanner");
                    shoot(mc, "lite-6-celle-scanner");
                    click("row:Anti AFK");
                } else if (ticks == 160) {
                    int before = c.antiAfkIntervalSeconds;
                    shoot(mc, "lite-7-anti-afk");
                    click("more:Hvert");
                    expect(c.antiAfkIntervalSeconds == before + 5, "the interval arrow did not add 5 seconds");
                    click("close");
                    expect(mc.currentScreen == null, "the red button did not close the window");
                } else if (ticks == 170) {
                    CelleActions.openHub(); // what the B key does
                    expect(mc.currentScreen instanceof GuiLite, "the menu key opened something else");
                    gui = mc.currentScreen instanceof GuiLite ? (GuiLite) mc.currentScreen : gui;
                } else if (ticks == 190) {
                    expect(gui.where("more:Hvert") != null, "it did not come back on the page it was left on");
                    click("row:Auto Mine");
                    click("push:Område");
                    expect(mc.currentScreen == null, "picking the area did not close the window");
                    expect(AutoMine.pickMode == AutoMine.PICK_AREA, "...or start picking");
                    AutoMine.cancelPick();
                    CelleActions.openMenu(); // /celler
                    gui = mc.currentScreen instanceof GuiLite ? (GuiLite) mc.currentScreen : gui;
                } else if (ticks == 210) {
                    expect(gui.where("push:Flyt listen") != null, "/celler did not open on Celle Scanner");
                    click("push:Flyt listen");
                    expect(mc.currentScreen instanceof GuiCelleHudMover, "Flyt listen did not open the mover");
                } else if (ticks == 230) {
                    shoot(mc, "lite-8-moving-the-list");
                    // A screen too small for the window, which is what a 5:4 monitor
                    // gets: the game never scales its GUI below 320 by 240, and the
                    // window is wider than 320. It has to shrink to fit, and a click
                    // still has to land on what it was aimed at. (The game will not
                    // make this window that small, so the screen is told it is.)
                    gui = new GuiLite("Fast Mine");
                    mc.displayGuiScreen(gui);
                    gui.setWorldAndResolution(mc, 320, 240);
                } else if (ticks == 250) {
                    expect(gui.width < LiteUi.W, "the screen was not smaller than the window after all");
                    shoot(mc, "lite-9-on-a-small-screen");
                    click("box:Fast Mine");
                    expect(c.fastMineEnabled, "on a small screen a click did not land where it was aimed");
                    click("close");
                    expect(mc.currentScreen == null, "...nor on the red button");
                    return (wrong.length() == 0 ? "PASS  " : "FAIL  " + wrong + ". ") + shots
                            + " pictures in run/screenshots";
                }
            } catch (Exception e) {
                return "FAIL  " + e;
            }
            return null;
        }

        int timeout() {
            return 20 * 20;
        }
    }

    /**
     * The full mod's window in the game: that it opens on the page it is asked
     * for, draws, and that the settings on two of Auto Mine's pages do what they
     * say. HubPreview goes through every page, but with a canvas of its own; this
     * is the one the game draws on. A picture of each in run/screenshots.
     */
    /**
     * The figure ESP on somebody behind a wall, in armour that has a skin of its
     * own and with a sword in hand, and next to them a Spiller Logger marker of
     * somebody who logged out, which is drawn the same way. Pictures in
     * run/screenshots; the check here is only that nothing switched itself off.
     */
    /** Two hundred armoured players running about in a heap: what the figures cost, the old way and the new. */
    private static final class FigureCrowd extends Scenario {
        private final String style;

        /** Whether they are in a style of a theme. */
        private final boolean own;
        private String theme;

        FigureCrowd(String style) {
            own = style.startsWith("own ");
            this.style = style.replace("own ", "");
        }

        private static final int MANY = 200, WARM = 20, SPAN = 60;
        private final List<net.minecraft.client.entity.EntityOtherPlayerMP> all =
                new ArrayList<net.minecraft.client.entity.EntityOtherPlayerMP>();
        private final java.util.Random dice = new java.util.Random(7);
        private String mode;
        private boolean on, everyone, skins, vsync, hearts, names, worn;
        private int limit, frames;
        private long since;
        private final StringBuilder out = new StringBuilder();
        /** What is over their heads, one thing at a time; the last three with the server's own lines there too. */
        private static final String[] TAGS = {"off", "names", "hearts", "armour", "server lines", "lines+names+hearts", "everything"};
        private final List<net.minecraft.entity.item.EntityArmorStand> lines =
                new ArrayList<net.minecraft.entity.item.EntityArmorStand>();
        private CelleConfig before;

        /** The server's two lines over somebody: a name and a health bar, each an unseen armour stand. */
        private void line(Minecraft mc, int id, String text) {
            net.minecraft.entity.item.EntityArmorStand a = new net.minecraft.entity.item.EntityArmorStand(mc.theWorld);
            a.setCustomNameTag(text);
            a.setAlwaysRenderNameTag(true);
            a.setInvisible(true);
            mc.theWorld.addEntityToWorld(id, a);
            lines.add(a);
        }

        private void tags(Minecraft mc, int round) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            boolean all = round == 6;
            c.playerEspEnabled = c.nameEspThroughWalls = round == 1 || round >= 5;
            c.heartsEnabled = c.heartsThroughWalls = round == 2 || round >= 5;
            c.espAddonEnabled = c.espArmor = round == 3 || all;
            if (round == 4) {
                for (int i = 0; i < all().size(); i++) {
                    line(mc, -6000 - i, "\u00a7a[B] \u00a7fCrowd" + i);
                    line(mc, -7000 - i, "\u00a7c20\u2764");
                }
            }
        }

        private List<net.minecraft.client.entity.EntityOtherPlayerMP> all() {
            return all;
        }

        String name() {
            return "full: crowd " + (own ? "own " : "") + style.toLowerCase();
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -14, 60, -4, 26, 60, 44, stone());
            fill(ws, -14, 61, -4, 26, 72, 44, air());
            fill(ws, -14, 61, 14, 26, 66, 14, stone());
            place(mp, 5.5, 61, 0.5, false);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            mode = c.espMode;
            on = c.espAddonEnabled;
            everyone = c.espAllPlayers;
            skins = c.armorSkinsEnabled;
            hearts = c.heartsEnabled;
            names = c.nameEspAlways;
            worn = c.espArmor;
            vsync = mc.gameSettings.enableVsync;
            limit = mc.gameSettings.limitFramerate;
            c.espMode = style;
            theme = ThemeStore.current();
            if (own) {
                Theme t = new Theme("Mange");
                t.marks = Marks.PLAIN.with(Mark.OTHER, Marks.N.TYPE, Marks.DASHED).with(Mark.OTHER, Marks.N.WIDTH, 200)
                        .with(Mark.OTHER, Marks.N.PAINT, Marks.PULSE).with(Marks.id(Marks.Of.PLAYER, "Crowd7"), 0x00FF00);
                t.feel = style.equals("Names") ? Feel.PLAIN.with(Feel.Font.INTER) : Feel.PLAIN;
                t.use();
            }
            c.espAllPlayers = c.armorSkinsEnabled = true;
            c.heartsEnabled = c.nameEspAlways = c.espArmor = false;
            mc.gameSettings.enableVsync = false;
            mc.gameSettings.limitFramerate = 260;
            org.lwjgl.opengl.Display.setVSyncEnabled(false);
            net.minecraft.item.Item[] hands = {Items.diamond_sword, Items.bow, Items.iron_sword, Items.golden_apple};
            for (int i = 0; i < MANY; i++) {
                // A skin of its own for each, as on a server: that is what cannot be drawn together.
                net.minecraft.client.renderer.texture.DynamicTexture t =
                        new net.minecraft.client.renderer.texture.DynamicTexture(64, 64);
                for (int k = 0; k < t.getTextureData().length; k++) {
                    t.getTextureData()[k] = 0xFF000000 | java.awt.Color.HSBtoRGB(i / (float) MANY, 0.6f, 0.5f + (k % 7) * 0.06f);
                }
                t.updateDynamicTexture();
                final net.minecraft.util.ResourceLocation skin =
                        mc.getTextureManager().getDynamicTextureLocation("crowd" + i, t);
                net.minecraft.client.entity.EntityOtherPlayerMP p = new net.minecraft.client.entity.EntityOtherPlayerMP(
                        mc.theWorld, new com.mojang.authlib.GameProfile(
                        java.util.UUID.nameUUIDFromBytes(("crowd" + i).getBytes()), "Crowd" + i)) {
                    @Override
                    public net.minecraft.util.ResourceLocation getLocationSkin() {
                        return skin;
                    }
                };
                net.minecraft.item.Item[] wear = i % 3 == 0
                        ? new net.minecraft.item.Item[] {Items.iron_boots, Items.iron_leggings, Items.iron_chestplate, Items.iron_helmet}
                        : new net.minecraft.item.Item[] {Items.diamond_boots, Items.diamond_leggings, Items.diamond_chestplate, Items.diamond_helmet};
                p.setCurrentItemOrArmor(0, new ItemStack(hands[i % hands.length]));
                for (int k = 0; k < 4; k++) {
                    ItemStack piece = new ItemStack(wear[k]);
                    piece.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 1 + (i + k) % 4);
                    p.setCurrentItemOrArmor(k + 1, piece);
                }
                p.getDataWatcher().updateObject(10, (byte) 0x7F);
                double x = -8 + dice.nextDouble() * 27, z = 16 + dice.nextDouble() * 20;
                p.setPositionAndRotation(x, 61, z, dice.nextInt(360), 0f);
                p.prevPosX = p.lastTickPosX = x;
                p.prevPosZ = p.lastTickPosZ = z;
                mc.theWorld.addEntityToWorld(-5000 - i, p);
                all.add(p);
            }
            if (style.equals("Names")) {
                before = new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(c), CelleConfig.class);
                c.espMode = "2D";
                c.heartsRange = 64;
                c.nameEspMaxDistance = 0;
                c.nameEspOnlyKnown = false;
                for (net.minecraft.client.entity.EntityOtherPlayerMP p : all) {
                    FigureEsp.listed(mc, p);
                }
            }
            MinecraftForge.EVENT_BUS.register(this);
        }

        /** The game's own drawing of them is left out, as a culling mod does, so that only ours is measured. */
        @SubscribeEvent
        public void body(net.minecraftforge.client.event.RenderPlayerEvent.Pre e) {
            e.setCanceled(!pictures);
            if (!pictures && before != null) {
                // The name comes with the body: without one, ask for the name by itself.
                MinecraftForge.EVENT_BUS.post(new net.minecraftforge.client.event.RenderLivingEvent.Specials.Pre<net.minecraft.client.entity.AbstractClientPlayer>(
                        (net.minecraft.client.entity.AbstractClientPlayer) e.entityPlayer, e.renderer, e.x, e.y, e.z));
            }
        }

        private boolean pictures;

        @SubscribeEvent
        public void frame(TickEvent.RenderTickEvent e) {
            if (e.phase == TickEvent.Phase.END) {
                frames++;
            }
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            CelleConfig c = MassiveOsFreakyAddons.config;
            if (before != null) {
                c.playerEspEnabled = before.playerEspEnabled;
                c.nameEspThroughWalls = before.nameEspThroughWalls;
                c.heartsThroughWalls = before.heartsThroughWalls;
                c.heartsRange = before.heartsRange;
                c.nameEspMaxDistance = before.nameEspMaxDistance;
                c.nameEspOnlyKnown = before.nameEspOnlyKnown;
            }
            for (net.minecraft.entity.item.EntityArmorStand a : lines) {
                mc.theWorld.removeEntityFromWorld(a.getEntityId());
            }
            c.espMode = mode;
            c.espAddonEnabled = on;
            c.espAllPlayers = everyone;
            c.armorSkinsEnabled = skins;
            c.heartsEnabled = hearts;
            c.nameEspAlways = names;
            c.espArmor = worn;
            mc.gameSettings.enableVsync = vsync;
            mc.gameSettings.limitFramerate = limit;
            EspModels.oneByOne = false;
            ThemeStore.use(theme); // last: this writes the settings down
            for (int i = 0; i < all.size(); i++) {
                mc.theWorld.removeEntityFromWorld(-5000 - i);
            }
        }

        String tick(Minecraft mc, int ticks) {
            mc.thePlayer.rotationYaw = 0f;
            mc.thePlayer.rotationPitch = 4f;
            int round = (ticks - 1) / (WARM + SPAN), at = (ticks - 1) % (WARM + SPAN);
            boolean tags = before != null, mixed = !tags && round >= 3;
            if (tags && round >= TAGS.length) {
                // And a close look at four of them, drawn together and one by one.
                int n = (ticks - 1) - TAGS.length * (WARM + SPAN);
                if (n < 40) {
                    CelleConfig c = MassiveOsFreakyAddons.config;
                    c.espAddonEnabled = c.heartsEnabled = false;
                    c.playerEspEnabled = c.nameEspThroughWalls = true;
                    for (int i = 0; i < all.size(); i++) {
                        double x = i < 4 ? 3.5 + i * 1.3 : 0, z = i < 4 ? 4 + i * 0.7 : -60;
                        all.get(i).setPositionAndRotation(x, 61, z, 180f, 0f);
                        all.get(i).lastTickPosX = all.get(i).prevPosX = x;
                        all.get(i).lastTickPosZ = all.get(i).prevPosZ = z;
                        for (int k = 0; k < 2; k++) {
                            net.minecraft.entity.item.EntityArmorStand a = lines.get(i * 2 + k);
                            a.setPosition(x, 61.3, z);
                            a.lastTickPosX = a.prevPosX = x;
                            a.lastTickPosZ = a.prevPosZ = z;
                            a.lastTickPosY = a.prevPosY = 61.3;
                            a.setCustomNameTag(k == 1 || i >= 4 ? "" : i == 0 ? "\u00a7a[B] \u00a7lCrowd\u00a7r Blå" : "Crowd_" + i);
                            a.setAlwaysRenderNameTag(k == 0 && i < 4);
                        }
                    }
                    try {
                        java.lang.reflect.Field f = TagBatch.class.getDeclaredField("broken");
                        f.setAccessible(true);
                        if (n == 19 || n == 39) {
                            if (n == 19 && f.getBoolean(null)) {
                                return "FAIL  names are drawn one by one. " + out;
                            }
                            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir,
                                    "names-" + (n == 19 ? "new" : "old") + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                        }
                        if (n >= 19) {
                            f.setBoolean(null, n < 39);
                        }
                    } catch (Exception e) {
                        return "FAIL  " + e;
                    }
                    return null;
                }
                return "PASS  " + out;
            }
            if (!tags && round >= 6) {
                boolean off = false;
                try {
                    java.lang.reflect.Field f = (style.equals("Figure") ? EspCrowd.class : EspLines.class).getDeclaredField("broken");
                    f.setAccessible(true);
                    off = f.getBoolean(null);
                } catch (Exception e) {
                    off = true;
                }
                return (off ? "FAIL  crowd drawing switched off. " : "PASS  ") + out;
            }
            if (tags && at == 0) {
                tags(mc, round);
            } else if (at == 0) {
                MassiveOsFreakyAddons.config.espAddonEnabled = round % 3 != 0;
                EspModels.oneByOne = round % 3 == 1;
                if (round == 3) {
                    for (int i = 0; i < all.size(); i += 2) {
                        all.get(i).setPosition(-2 + dice.nextDouble() * 15, 61, 6 + dice.nextDouble() * 6);
                    }
                }
            }
            for (int i = 0; i < all.size(); i++) {
                net.minecraft.client.entity.EntityOtherPlayerMP p = all.get(i);
                boolean front = mixed && i % 2 == 0;
                float yaw = p.rotationYaw + dice.nextInt(41) - 20;
                double x = p.posX - Math.sin(Math.toRadians(yaw)) * 0.28, z = p.posZ + Math.cos(Math.toRadians(yaw)) * 0.28;
                if (x < -8 || x > 19 || z < (front ? 5 : 16) || z > (front ? 12 : 38)) {
                    yaw += 150;
                    x = p.posX;
                    z = p.posZ;
                }
                p.setPositionAndRotation2(x, 61, z, yaw, 0f, 3, false);
                p.setRotationYawHead(yaw);
                if (dice.nextInt(12) == 0) {
                    p.swingItem();
                }
                for (int k = 0; k < 2 && !lines.isEmpty(); k++) {
                    net.minecraft.entity.item.EntityArmorStand a = lines.get(i * 2 + k);
                    a.setPositionAndRotation2(x, 61.3 + k * 0.3, z, 0f, 0f, 3, false);
                }
            }
            if (at == WARM) {
                frames = 0;
                since = System.nanoTime();
            } else if (at == WARM + SPAN - 4) {
                double ms = (System.nanoTime() - since) / 1e6 / Math.max(1, frames);
                String what = tags ? TAGS[round] : round % 3 == 0 ? "off" : round % 3 == 1 ? "old" : "new";
                out.append(String.format("%s %s %.1fms(%.0ffps); ", tags ? "" : mixed ? "mixed" : "behind", what, ms, 1000 / ms));
                pictures = true;
            } else if (at == WARM + SPAN - 1) {
                String what = tags ? TAGS[round] : round % 3 == 0 ? "off" : round % 3 == 1 ? "old" : "new";
                pictures = false;
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir,
                        "crowd-" + style + "-" + (mixed ? "mixed" : "behind") + "-" + what + ".png",
                        mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            }
            return null;
        }

        int timeout() {
            return 20 * 120;
        }
    }

    /**
     * Somebody flying the camera about while a bot works: every key held and let
     * go of in turn, as the keyboard would tell the game.
     */
    public static final class Fingers {
        private final Minecraft mc = Minecraft.getMinecraft();
        private final boolean bots = MassiveOsFreakyAddons.config.freecamBots;
        private int clock;
        private int down;
        boolean onlyW;

        Fingers() {
            MassiveOsFreakyAddons.config.freecamBots = true;
            Freecam.INSTANCE.enable();
            MinecraftForge.EVENT_BUS.register(this);
        }

        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
        public void early(TickEvent.ClientTickEvent e) throws Exception {
            if (e.phase != TickEvent.Phase.START) {
                return;
            }
            net.minecraft.client.settings.GameSettings gs = mc.gameSettings;
            int[] keys = {gs.keyBindForward.getKeyCode(), gs.keyBindBack.getKeyCode(), gs.keyBindForward.getKeyCode(),
                    gs.keyBindJump.getKeyCode(), gs.keyBindSneak.getKeyCode(), gs.keyBindSprint.getKeyCode(),
                    gs.keyBindForward.getKeyCode(), gs.keyBindLeft.getKeyCode()};
            int want = onlyW ? keys[0] : clock % 20 < 14 ? keys[clock / 20 % keys.length] : 0;
            clock++;
            java.lang.reflect.Field f = org.lwjgl.input.Keyboard.class.getDeclaredField("keyDownBuffer");
            f.setAccessible(true);
            java.nio.ByteBuffer held = (java.nio.ByteBuffer) f.get(null);
            pressed = want != down;
            if (pressed) {
                if (down != 0) {
                    held.put(down, (byte) 0);
                }
            }
            if (want != 0) {
                held.put(want, (byte) 1);
            }
            was = down;
            down = want;
        }

        private boolean pressed;
        private int was;

        /** The game hears of a key after the bots had their turn in the tick, as from a real keyboard. */
        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST)
        public void late(TickEvent.ClientTickEvent e) {
            if (e.phase == TickEvent.Phase.START && pressed) {
                if (was != 0) {
                    net.minecraft.client.settings.KeyBinding.setKeyBindState(was, false);
                }
                if (down != 0) {
                    net.minecraft.client.settings.KeyBinding.setKeyBindState(down, true);
                }
            }
        }

        /** Whether the camera was still out at the end. */
        boolean stop() {
            boolean out = Freecam.INSTANCE.isActive();
            MinecraftForge.EVENT_BUS.unregister(this);
            Freecam.INSTANCE.disable();
            MassiveOsFreakyAddons.config.freecamBots = bots;
            net.minecraft.client.settings.KeyBinding.unPressAllKeys();
            return out;
        }
    }

    private static final class FlyingWalk extends Walk {
        private Fingers fingers;
        private double x, z, strayed;

        String name() {
            return "full: freecam walk";
        }

        BlockPos goal() {
            return new BlockPos(142, 61, -610);
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            new OpenField().build(ws, mp);
        }

        void begin(Minecraft mc) {
            x = mc.thePlayer.posX;
            z = mc.thePlayer.posZ;
            fingers = new Fingers();
            fingers.onlyW = true;
        }

        String tick(Minecraft mc, int ticks) {
            if (ticks < 40) { // no bot yet: the keys are for the camera alone
                strayed = Math.max(strayed, Math.abs(mc.thePlayer.posX - x) + Math.abs(mc.thePlayer.posZ - z));
                return null;
            }
            if (ticks == 40) {
                fingers.onlyW = false;
                PathWalker.walkTo(goal());
                return null;
            }
            String s = super.tick(mc, ticks - 40);
            if (s == null) {
                return null;
            }
            boolean out = Freecam.INSTANCE.isActive();
            // The open field takes 6.8 s. Stopping for every W made it 9.9.
            return (out && strayed < 0.01 && ticks - 40 < 160 ? s : "FAIL  " + s) + String.format(", camera out %b, body moved %.2f by W alone", out, strayed);
        }

        void end(Minecraft mc) {
            super.end(mc);
            fingers.stop();
        }
    }

    private static final class FlyingMine extends Scenario {
        private final MineRoundTrip trip = new MineRoundTrip();
        private Fingers fingers;

        String name() {
            return "full: freecam mine";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            trip.build(ws, mp);
        }

        void begin(Minecraft mc) {
            fingers = new Fingers();
            trip.begin(mc);
        }

        String tick(Minecraft mc, int ticks) {
            String s = trip.tick(mc, ticks);
            return s == null || Freecam.INSTANCE.isActive() ? s : "FAIL  camera came home. " + s;
        }

        String where(Minecraft mc) {
            return trip.where(mc);
        }

        int timeout() {
            return trip.timeout();
        }

        void end(Minecraft mc) {
            super.end(mc);
            fingers.stop();
        }
    }

    /**
     * Aim Assist with click assist and W-tap, against somebody out of reach,
     * behind a wall, and in front of you; and what it sends while it does it.
     */
    /**
     * The button held, and somebody turns up in reach, off to the side. Ten times over: how
     * long from Aim Assist finding them to the first swing, and from the crosshair touching
     * them to the first hit.
     */
    public static final class AimFirstClick extends Scenario {
        private static final int ROUNDS = 10, EACH = 40;
        private net.minecraft.client.entity.EntityOtherPlayerMP them;
        private String saved;
        private Minecraft mc;
        private int t, found, touched, swung, struck, swings, slowSwing, slowHit, sumSwing, sumHit, missed, most;
        private boolean started;

        String name() {
            return "full: aim first click";
        }

        int timeout() {
            return ROUNDS * EACH + 100;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -4, 60, -4, 15, 60, 14, stone());
            fill(ws, -4, 61, -4, 15, 66, 14, air());
            place(mp, 5.5, 61, 3.5, false);
        }

        void begin(Minecraft mc) {
            this.mc = mc;
            CelleConfig c = MassiveOsFreakyAddons.config;
            saved = new com.google.gson.Gson().toJson(new Object[] {c.aimAssistEnabled, c.aimAssistClicks, c.aimAssistWTap,
                    c.aimAssistWeaponOnly, c.aimAssistOnlyClicking});
            c.aimAssistEnabled = c.aimAssistClicks = true;
            c.aimAssistWTap = c.aimAssistWeaponOnly = c.aimAssistOnlyClicking = false;
            them = new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld, new com.mojang.authlib.GameProfile(
                    java.util.UUID.nameUUIDFromBytes("Maal".getBytes()), "Maal"));
            away();
            mc.theWorld.addEntityToWorld(-4301, them);
            MinecraftForge.EVENT_BUS.register(this);
            mc.getNetHandler().getNetworkManager().channel().pipeline().addBefore("packet_handler", "aimfirst",
                    new io.netty.channel.ChannelOutboundHandlerAdapter() {
                        @Override
                        public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg,
                                          io.netty.channel.ChannelPromise promise) throws Exception {
                            if (msg instanceof net.minecraft.network.play.client.C0APacketAnimation) {
                                swung = swung < 0 && found >= 0 ? t : swung;
                                swings++;
                            } else if (msg instanceof net.minecraft.network.play.client.C02PacketUseEntity) {
                                struck = struck < 0 ? t : struck;
                                return; // the server has nobody by that number
                            }
                            super.write(ctx, msg, promise);
                        }
                    });
            started = true;
        }

        private void away() {
            them.setPositionAndRotation(5.5, 61, 60, 180f, 0f);
            them.prevPosZ = them.lastTickPosZ = 60;
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.getNetHandler().getNetworkManager().channel().pipeline().remove("aimfirst");
            mc.theWorld.removeEntityFromWorld(-4301);
            net.minecraft.client.settings.KeyBinding.unPressAllKeys();
            CelleConfig c = MassiveOsFreakyAddons.config;
            boolean[] b = new com.google.gson.Gson().fromJson(saved, boolean[].class);
            c.aimAssistEnabled = b[0];
            c.aimAssistClicks = b[1];
            c.aimAssistWTap = b[2];
            c.aimAssistWeaponOnly = b[3];
            c.aimAssistOnlyClicking = b[4];
        }

        private boolean found() throws Exception {
            return AimReach.field(AimAssist.class, "target").get(AimAssist.INSTANCE) == them;
        }

        /** A finger resting on the button, before Aim Assist has its turn. */
        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
        public void early(TickEvent.ClientTickEvent e) throws Exception {
            if (e.phase == TickEvent.Phase.START && started && mc.thePlayer != null) {
                mc.inGameHasFocus = true;
                net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindAttack.getKeyCode(), true);
                AimReach.field(AimAssist.class, "lastClick").setLong(AimAssist.INSTANCE, System.currentTimeMillis());
            }
        }

        /** After Aim Assist, before the clicks are made. */
        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST)
        public void late(TickEvent.ClientTickEvent e) throws Exception {
            if (e.phase != TickEvent.Phase.START || !started || mc.thePlayer == null) {
                return;
            }
            found = found < 0 && t % EACH >= 15 && found() ? t : found;
            if (found >= 0 && touched < 0) {
                mc.entityRenderer.getMouseOver(1f);
                touched = mc.objectMouseOver != null && mc.objectMouseOver.entityHit == them ? t : -1;
            }
        }

        String tick(Minecraft mc, int ticks) {
            if (t > 0 && t % EACH == EACH - 1) {
                if (found < 0 || touched < 0 || swung < 0 || struck < 0) {
                    missed++;
                } else {
                    sumSwing += swung - found;
                    sumHit += struck - touched;
                    slowSwing = Math.max(slowSwing, swung - found);
                    slowHit = Math.max(slowHit, struck - touched);
                }
                most = Math.max(most, swings);
            }
            t++;
            if (t >= ROUNDS * EACH) {
                boolean ok = missed == 0 && slowSwing <= 1 && slowHit <= 1 && most <= 24;
                return (ok ? "PASS" : "FAIL") + String.format("  found to first swing %.1f ticks (worst %d), touched to first hit %.1f (worst %d), "
                        + "nothing at all %d of %d, at most %d swings in 1.25 s", sumSwing / (double) Math.max(1, ROUNDS - missed), slowSwing,
                        sumHit / (double) Math.max(1, ROUNDS - missed), slowHit, missed, ROUNDS, most);
            }
            int in = t % EACH;
            if (in == 0) {
                away();
                found = touched = swung = struck = -1;
            } else if (in == 14) {
                swings = 0;
                mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = (t / EACH % 2 == 0 ? 1 : -1) * 28f;
                mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 0f;
            } else if (in == 15) {
                double z = mc.thePlayer.posZ + 2.5;
                them.setPositionAndRotation(mc.thePlayer.posX, 61, z, 180f, 0f);
                them.prevPosZ = them.lastTickPosZ = z;
                them.prevPosX = them.lastTickPosX = them.posX;
            }
            return null;
        }
    }

    /**
     * Click assist with block-hit against somebody in front of you, on a server that answers
     * each hit that counts: one short block for each, and no hit lost to it. A second half
     * with an axe, which cannot block.
     */
    public static final class AimBlockHit extends Scenario {
        private static final int HALF = 200, FIGHT = 600, AXE = 100;
        // The one you fight clicks as well: a hit of theirs lands ten ticks after the last, and up to three later.
        private final java.util.Random theirs = new java.util.Random(11);
        private int myRest, cps;
        private volatile int clicks, clicksBefore; // with the axe: forty a second, two in each tick
        private volatile int taken, blocked;
        private final java.util.Set<Integer> starts = new java.util.TreeSet<Integer>();
        private volatile int hitAt;
        private final java.util.Set<Integer> lengths = new java.util.TreeSet<Integer>();
        private int quietBlocks, quietHits, fightHits;
        private net.minecraft.client.entity.EntityOtherPlayerMP them;
        private String saved;
        private Minecraft mc;
        private boolean started;
        private volatile int t, hits, blocks, releases, since, longest, axeBlocks, stuck, hurt;
        private volatile boolean answer, blocking;

        String name() {
            return "full: aim block-hit";
        }

        int timeout() {
            return HALF + FIGHT + AXE + 100;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -4, 60, -4, 15, 60, 14, stone());
            fill(ws, -4, 61, -4, 15, 66, 14, air());
            place(mp, 5.5, 61, 3.5, false);
            mp.inventory.mainInventory[0] = new net.minecraft.item.ItemStack(net.minecraft.init.Items.diamond_sword); // an iron one breaks after 250 clicks
            mp.inventory.mainInventory[1] = new net.minecraft.item.ItemStack(net.minecraft.init.Items.iron_axe);
        }

        void begin(Minecraft mc) {
            this.mc = mc;
            CelleConfig c = MassiveOsFreakyAddons.config;
            saved = new com.google.gson.Gson().toJson(new Object[] {c.aimAssistEnabled, c.aimAssistClicks, c.aimAssistWTap,
                    c.aimAssistBlockHit, c.aimAssistWeaponOnly, c.aimAssistOnlyClicking});
            cps = c.aimAssistCps;
            c.aimAssistCps = 12;
            c.aimAssistEnabled = c.aimAssistClicks = c.aimAssistBlockHit = true;
            c.aimAssistWTap = c.aimAssistWeaponOnly = c.aimAssistOnlyClicking = false;
            mc.thePlayer.inventory.currentItem = 0;
            mc.thePlayer.rotationYaw = mc.thePlayer.rotationPitch = 0f;
            them = new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld, new com.mojang.authlib.GameProfile(
                    java.util.UUID.nameUUIDFromBytes("Maal".getBytes()), "Maal"));
            them.setPositionAndRotation(5.5, 61, 6.0, 180f, 0f);
            mc.theWorld.addEntityToWorld(-4302, them);
            MinecraftForge.EVENT_BUS.register(this);
            mc.getNetHandler().getNetworkManager().channel().pipeline().addBefore("packet_handler", "aimblock",
                    new io.netty.channel.ChannelOutboundHandlerAdapter() {
                        @Override
                        public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg,
                                          io.netty.channel.ChannelPromise promise) throws Exception {
                            if (msg instanceof net.minecraft.network.play.client.C02PacketUseEntity) {
                                clicks++;
                                if (((net.minecraft.network.play.client.C02PacketUseEntity) msg).getAction()
                                        == net.minecraft.network.play.client.C02PacketUseEntity.Action.ATTACK && hurt <= 0) {
                                    hurt = 10;
                                    hits++;
                                    hitAt = t;
                                    answer = true;
                                }
                                return; // the server has nobody by that number
                            }
                            if (msg instanceof net.minecraft.network.play.client.C08PacketPlayerBlockPlacement) {
                                blocks++;
                                if (t < HALF) {
                                    starts.add(t - hitAt);
                                }
                                blocking = true;
                                since = t;
                            } else if (msg instanceof net.minecraft.network.play.client.C07PacketPlayerDigging
                                    && ((net.minecraft.network.play.client.C07PacketPlayerDigging) msg).getStatus()
                                    == net.minecraft.network.play.client.C07PacketPlayerDigging.Action.RELEASE_USE_ITEM) {
                                releases++;
                                blocking = false;
                                longest = Math.max(longest, t - since);
                                lengths.add(t - since);
                            }
                            super.write(ctx, msg, promise);
                        }
                    });
            started = true;
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.getNetHandler().getNetworkManager().channel().pipeline().remove("aimblock");
            mc.theWorld.removeEntityFromWorld(-4302);
            net.minecraft.client.settings.KeyBinding.unPressAllKeys();
            mc.thePlayer.inventory.currentItem = 0;
            CelleConfig c = MassiveOsFreakyAddons.config;
            boolean[] b = new com.google.gson.Gson().fromJson(saved, boolean[].class);
            c.aimAssistCps = cps;
            c.aimAssistEnabled = b[0];
            c.aimAssistClicks = b[1];
            c.aimAssistWTap = b[2];
            c.aimAssistBlockHit = b[3];
            c.aimAssistWeaponOnly = b[4];
            c.aimAssistOnlyClicking = b[5];
        }

        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
        public void early(TickEvent.ClientTickEvent e) throws Exception {
            if (e.phase == TickEvent.Phase.START && started && mc.thePlayer != null) {
                mc.inGameHasFocus = true;
                hurt--;
                if (t >= HALF && t % 3 == 0) {
                    them.rotationYawHead = them.prevRotationYawHead = 180f; // a server sends this
                    them.swingItem();
                }
                if (t >= HALF && t < HALF + FIGHT && --myRest <= 0) {
                    myRest = 10 + theirs.nextInt(4);
                    taken++;
                    blocked += blocking ? 1 : 0;
                    mc.thePlayer.handleStatusUpdate((byte) 2);
                }
                if (answer) {
                    answer = false;
                    them.handleStatusUpdate((byte) 2);
                }
                net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindAttack.getKeyCode(), true);
                AimReach.field(AimAssist.class, "lastClick").setLong(AimAssist.INSTANCE, System.currentTimeMillis());
            }
        }

        String tick(Minecraft mc, int ticks) {
            t++;
            if (t == HALF) {
                quietBlocks = blocks;
                quietHits = hits;
            } else if (mc.thePlayer.inventory.currentItem == 0 && t >= HALF + FIGHT && !blocking) {
                mc.thePlayer.inventory.currentItem = 1; // not mid-block: a change of item ends one unsaid
                axeBlocks = blocks;
                clicksBefore = clicks;
                MassiveOsFreakyAddons.config.aimAssistCps = 40;
                fightHits = hits - quietHits;
            }
            if (t < HALF + FIGHT + AXE) {
                return null;
            }
            int onSwings = axeBlocks - quietBlocks, withAxe = blocks - axeBlocks, fast = clicks - clicksBefore;
            stuck = blocking || mc.thePlayer.isUsingItem() ? 1 : 0;
            boolean ok = quietHits >= 17 && quietBlocks >= 12 && quietBlocks <= 20 && fightHits >= 48 && blocked * 100 >= taken * 20
                    && starts.size() >= 2
                    && withAxe <= 1 && releases == blocks && longest <= 2 && lengths.size() >= 2 && fast >= 180 && fast <= 215 && stuck == 0;
            return (ok ? "PASS" : "FAIL") + String.format("  quiet: %d hits, %d blocks. swung at: %d hits, %d blocks. "
                    + "%d of their %d hits met a block. axe: %d blocks, %d clicks in 5 s at 40. %d let go, starts %s, lengths %s ticks, %s", quietHits, quietBlocks,
                    fightHits, onSwings, blocked, taken, withAxe, fast, releases, starts, lengths, stuck == 0 ? "not stuck" : "still blocking");
        }
    }

    /**
     * Auto Armour with a real server: on and off again many times with the pieces back where
     * they were, a full hotbar, a full bag, a chest under the crosshair, and a server that
     * puts it back, as FreakyVille has done.
     */
    public static final class Armour extends Scenario {
        private static final int CYCLES = 12; // four at each speed
        private final long[] took = new long[6];
        private int startedAt;
        private String saved;
        private Minecraft mc;
        private int stage = -1, since, cycle, sent, piece;
        private final StringBuilder wrong = new StringBuilder();
        private final java.util.Set<Integer> gaps = new java.util.TreeSet<Integer>(), clickGaps = new java.util.TreeSet<Integer>();
        private volatile int now, uses, clicks, lastUse, lastClick, opened;
        private volatile boolean refuse;

        String name() {
            return "full: auto armour";
        }

        int timeout() {
            return 4000;
        }

        boolean opensScreens() {
            return true;
        }

        private EntityPlayerMP server() {
            return mc.getIntegratedServer().getConfigurationManager().playerEntityList.get(0);
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -4, 60, -4, 15, 60, 14, stone());
            fill(ws, -4, 61, -4, 15, 66, 14, air());
            ws.setBlockState(new BlockPos(5, 62, 5), Blocks.chest.getDefaultState(), 2);
            place(mp, 5.5, 61, 3.5, false);
            pack(mp, false, false);
        }

        /** Sword first, the armour in 3 to 6, and the rest as asked. */
        private static void pack(EntityPlayerMP mp, boolean fullBar, boolean fullBag) {
            mp.inventory.clear();
            mp.inventory.mainInventory[0] = new ItemStack(Items.diamond_sword);
            mp.inventory.mainInventory[2] = new ItemStack(Items.iron_chestplate); // the worse of two
            mp.inventory.mainInventory[3] = new ItemStack(Items.diamond_helmet);
            mp.inventory.mainInventory[4] = new ItemStack(Items.diamond_chestplate);
            mp.inventory.mainInventory[5] = new ItemStack(Items.diamond_leggings);
            mp.inventory.mainInventory[6] = new ItemStack(Items.diamond_boots);
            if (fullBar || fullBag) {
                wear(mp);
                for (int i = 1; i < (fullBag ? 35 : 9); i++) {
                    mp.inventory.mainInventory[i] = new ItemStack(Blocks.cobblestone, 64);
                }
            }
            mp.sendContainerToPlayer(mp.inventoryContainer);
        }

        private static void wear(EntityPlayerMP mp) {
            for (int t = 0; t < 4; t++) {
                mp.inventory.armorInventory[t] = mp.inventory.mainInventory[6 - t];
                mp.inventory.mainInventory[6 - t] = null;
            }
        }

        private void onServer(final Runnable r) {
            mc.getIntegratedServer().addScheduledTask(r);
        }

        void begin(Minecraft mc) {
            this.mc = mc;
            mc.thePlayer.rotationYaw = 0f;
            mc.thePlayer.rotationPitch = -80f;
            CelleConfig c = MassiveOsFreakyAddons.config;
            saved = new com.google.gson.Gson().toJson(new int[] {c.autoArmourSpeed, c.autoArmourOrder, c.autoArmourOnOne ? 1 : 0,
                    c.autoArmourOffOne ? 1 : 0, c.autoArmourToBag ? 1 : 0, c.autoArmourBack ? 1 : 0, c.autoArmourTell ? 1 : 0});
            set(0, 0, false, false, false);
            mc.getNetHandler().getNetworkManager().channel().pipeline().addBefore("packet_handler", "armour",
                    new io.netty.channel.ChannelOutboundHandlerAdapter() {
                        @Override
                        public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg,
                                          io.netty.channel.ChannelPromise promise) throws Exception {
                            if (msg instanceof net.minecraft.network.play.client.C08PacketPlayerBlockPlacement) {
                                if (uses++ % 4 != 0 && stage <= 1) {
                                    gaps.add(now - lastUse);
                                }
                                lastUse = now;
                            } else if (msg instanceof net.minecraft.network.play.client.C0EPacketClickWindow) {
                                if (now - lastClick < 25) {
                                    clickGaps.add(now - lastClick);
                                }
                                clicks++;
                                lastClick = now;
                            } else if (msg instanceof net.minecraft.network.play.client.C16PacketClientStatus) {
                                opened++;
                            }
                            super.write(ctx, msg, promise);
                        }
                    });
        }

        void end(Minecraft mc) {
            super.end(mc);
            mc.getNetHandler().getNetworkManager().channel().pipeline().remove("armour");
            int[] v = new com.google.gson.Gson().fromJson(saved, int[].class);
            set(v[0], v[1], v[2] == 1, v[3] == 1, v[4] == 1);
            MassiveOsFreakyAddons.config.autoArmourBack = v[5] == 1;
            MassiveOsFreakyAddons.config.autoArmourTell = v[6] == 1;
            if (mc.currentScreen != null) {
                mc.displayGuiScreen(null);
            }
        }

        private static void set(int speed, int order, boolean onOne, boolean offOne, boolean bag) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.autoArmourSpeed = speed;
            c.autoArmourOrder = order;
            c.autoArmourOnOne = onOne;
            c.autoArmourOffOne = offOne;
            c.autoArmourToBag = bag;
            c.autoArmourBack = c.autoArmourTell = true;
        }

        private void press() {
            startedAt = now;
            AutoArmour.INSTANCE.press();
        }

        private void expect(String what, boolean ok) {
            if (!ok) {
                wrong.append(' ').append(what).append(';');
            }
        }

        private static int worn(net.minecraft.entity.player.EntityPlayer p) {
            int n = 0;
            for (ItemStack s : p.inventory.armorInventory) {
                n += s == null ? 0 : 1;
            }
            return n;
        }

        private static int armourIn(net.minecraft.entity.player.EntityPlayer p, int from, int to) {
            int n = 0;
            for (int i = from; i < to; i++) {
                ItemStack s = p.inventory.mainInventory[i];
                n += s != null && s.getItem() instanceof net.minecraft.item.ItemArmor ? 1 : 0;
            }
            return n;
        }

        private boolean both(int worn, int bar, int bag) {
            return worn(server()) == worn && worn(mc.thePlayer) == worn && armourIn(server(), 0, 9) == bar
                    && armourIn(mc.thePlayer, 0, 9) == bar && armourIn(server(), 9, 36) == bag;
        }

        private void go(int next) {
            stage = next;
            since = 0;
        }

        String tick(Minecraft mc, int ticks) {
            now = ticks;
            since++;
            mc.inGameHasFocus = mc.currentScreen == null;
            if (ticks < 20 || AutoArmour.INSTANCE.busy() || since < 8) {
                if (refuse && stage == 7) {
                    onServer(new Runnable() {
                        public void run() {
                            EntityPlayerMP mp = server();
                            for (int t = 0; t < 4; t++) {
                                if (mp.inventory.armorInventory[t] != null) {
                                    mp.inventory.mainInventory[6 - t] = mp.inventory.armorInventory[t];
                                    mp.inventory.armorInventory[t] = null;
                                    mp.sendContainerToPlayer(mp.inventoryContainer);
                                }
                            }
                        }
                    });
                }
                return null;
            }
            switch (stage) {
                case -1:
                    expect("start " + worn(server()), both(0, 5, 0));
                    press();
                    go(0);
                    return null;
                case 0: // on
                    took[cycle / 4] += lastUse - startedAt;
                    expect("on " + cycle + " worn " + worn(server()) + "/" + worn(mc.thePlayer), both(4, 1, 0));
                    expect("best chest", server().inventory.armorInventory[2] != null
                            && server().inventory.armorInventory[2].getItem() == Items.diamond_chestplate);
                    expect("hand back", server().inventory.currentItem == 0 && mc.thePlayer.inventory.currentItem == 0);
                    expect("screen", mc.currentScreen == null && opened == cycle);
                    press();
                    go(1);
                    return null;
                case 1: // off
                    took[3 + cycle / 4] += lastClick - startedAt;
                    expect("off " + cycle + " worn " + worn(server()) + "/" + worn(mc.thePlayer), both(0, 5, 0));
                    expect("places", server().inventory.mainInventory[3] != null
                            && server().inventory.mainInventory[3].getItem() == Items.diamond_helmet
                            && server().inventory.mainInventory[6] != null
                            && server().inventory.mainInventory[6].getItem() == Items.diamond_boots);
                    expect("closed", mc.currentScreen == null);
                    if (++cycle < CYCLES) {
                        set(cycle / 4, 0, false, false, false);
                        press();
                        go(0);
                        return null;
                    }
                    expect("packets " + uses + "/" + clicks, uses == CYCLES * 4 && clicks == CYCLES * 4);
                    onServer(new Runnable() {
                        public void run() {
                            pack(server(), true, false);
                        }
                    });
                    go(2);
                    return null;
                case 2:
                    AutoArmour.INSTANCE.press();
                    go(3);
                    return null;
                case 3:
                    expect("full hotbar " + worn(server()) + " " + armourIn(server(), 9, 36), both(0, 0, 4));
                    onServer(new Runnable() {
                        public void run() {
                            pack(server(), false, true);
                        }
                    });
                    go(4);
                    return null;
                case 4: // one free place in the whole bag
                    AutoArmour.INSTANCE.press();
                    go(5);
                    return null;
                case 5:
                    expect("full bag " + worn(server()) + " " + armourIn(server(), 9, 36), both(3, 0, 1) && mc.currentScreen == null);
                    onServer(new Runnable() {
                        public void run() {
                            pack(server(), false, false);
                        }
                    });
                    refuse = true;
                    go(6);
                    return null;
                case 6:
                    sent = uses;
                    AutoArmour.INSTANCE.press();
                    go(7);
                    return null;
                case 7:
                    expect("refused, uses " + (uses - sent), uses - sent >= 1 && uses - sent <= 4 && both(0, 5, 0));
                    refuse = false;
                    set(1, 1, true, true, false);
                    press(); // now one piece a press, the helmet first
                    piece = 1;
                    go(20);
                    return null;
                case 20:
                    expect("one on " + piece + " worn " + worn(server()) + " bar " + armourIn(server(), 0, 9) + " bag " + armourIn(server(), 9, 36) + " hand " + server().inventory.currentItem + "/" + mc.thePlayer.inventory.currentItem, both(piece, 5 - piece, 0)
                            && server().inventory.armorInventory[4 - piece] != null && server().inventory.currentItem == 0);
                    press();
                    piece++;
                    go(piece <= 4 ? 20 : 21);
                    return null;
                case 21:
                    expect("one off " + (piece - 4) + " worn " + worn(server()), both(8 - piece, piece - 3, 0)
                            && server().inventory.armorInventory[8 - piece] == null && mc.currentScreen == null);
                    if (++piece <= 8) {
                        press();
                        go(21);
                        return null;
                    }
                    set(2, 2, false, false, true);
                    press();
                    go(22);
                    return null;
                case 22:
                    expect("on again", both(4, 1, 0));
                    press();
                    go(23);
                    return null;
                case 23:
                    expect("into the bag " + armourIn(server(), 9, 36), both(0, 1, 4));
                    onServer(new Runnable() {
                        public void run() {
                            pack(server(), false, false);
                        }
                    });
                    mc.thePlayer.rotationPitch = 0f; // at the chest
                    sent = uses;
                    go(8);
                    return null;
                case 8:
                    AutoArmour.INSTANCE.press();
                    go(9);
                    return null;
                default:
                    expect("chest, uses " + (uses - sent) + " screen " + mc.currentScreen, uses == sent && mc.currentScreen == null && both(0, 5, 0));
                    expect("no spread", gaps.size() >= 4 && clickGaps.size() >= 4);
                    expect("too quick", !clickGaps.contains(1) && !gaps.contains(1) && !gaps.contains(2));
                    return (wrong.length() == 0 ? "PASS" : "FAIL") + "  " + cycle + " times on and off, ticks between pieces on "
                            + gaps + ", off " + clickGaps + String.format(". seconds on %.2f %.2f %.2f, off %.2f %.2f %.2f (calm, normal, fast)",
                            took[0] / 80.0, took[1] / 80.0, took[2] / 80.0, took[3] / 80.0, took[4] / 80.0, took[5] / 80.0) + wrong;
            }
        }
    }

    public static final class AimReach extends Scenario {
        private net.minecraft.client.entity.EntityOtherPlayerMP them;
        private String saved;
        private int stage, locked, far, wall, near, hits, strayed, stuck;
        private volatile boolean running;
        // The other end of the line, as far as a hit goes: things arrive late and unevenly but in
        // order, a hit counts half a second after the last that did, and uses up the sprint.
        private static final int[] PINGS = {0, 50, 100, 200};
        private static final int ROUND = 200;
        private final java.util.ArrayDeque<long[]> out = new java.util.ArrayDeque<long[]>(), back = new java.util.ArrayDeque<long[]>();
        private final java.util.Random uneven = new java.util.Random(7);
        private final int[] strong = new int[PINGS.length], sprints = new int[PINGS.length];
        private volatile int ping;
        private int hurt, round;
        private boolean sprinting;

        private void send(char what) {
            synchronized (out) {
                late(out, what);
            }
        }

        /** Half the ping each way, with up to 15 ms more or less to it. */
        private void late(java.util.ArrayDeque<long[]> line, char what) {
            long at = System.nanoTime() / 1000000L + ping / 2 + (ping == 0 ? 0 : uneven.nextInt(31) - 15);
            line.add(new long[] {line.isEmpty() ? at : Math.max(at, line.peekLast()[0]), what});
        }

        /** One tick of that server, and of what has come back from it. */
        private void serve() {
            long time = System.nanoTime() / 1000000L;
            synchronized (out) {
                hurt--;
                while (!out.isEmpty() && out.peek()[0] <= time) {
                    long what = out.poll()[1];
                    if (what == 'H') {
                        if (running && hurt <= 0) {
                            hurt = 10;
                            strong[round]++;
                            sprints[round] += sprinting ? 1 : 0;
                            sprinting = false;
                            late(back, 'O');
                        }
                    } else {
                        sprinting = what == 'S';
                    }
                }
                while (!back.isEmpty() && back.peek()[0] <= time) {
                    back.poll();
                    them.handleStatusUpdate((byte) 2);
                }
            }
        }
        private boolean opened;
        private Minecraft mc;
        private volatile int now, clickAt;
        private final int[] gaps = new int[6], each = new int[40]; // ticks between clicks, and clicks in each second
        private final java.util.concurrent.atomic.AtomicInteger uses = new java.util.concurrent.atomic.AtomicInteger(),
                others = new java.util.concurrent.atomic.AtomicInteger();

        String name() {
            return "full: aim reach";
        }

        int timeout() {
            return 1150;
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 2, 60, -4, 9, 60, 330, stone());
            fill(ws, 2, 61, -4, 9, 66, 330, air());
            fill(ws, 3, 61, 5, 8, 64, 5, stone()); // the wall, for the second part
            place(mp, 5.5, 61, 3.5, false);
        }

        private static java.lang.reflect.Field field(Class<?> c, String name) throws Exception {
            java.lang.reflect.Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        }

        void begin(Minecraft mc) {
            this.mc = mc;
            CelleConfig c = MassiveOsFreakyAddons.config;
            saved = new com.google.gson.Gson().toJson(new Object[] {c.aimAssistEnabled, c.aimAssistClicks, c.aimAssistWTap,
                    c.aimAssistWeaponOnly, c.aimAssistOnlyClicking, c.aimAssistThroughWalls});
            c.aimAssistEnabled = c.aimAssistClicks = c.aimAssistWTap = c.aimAssistThroughWalls = true;
            c.aimAssistWeaponOnly = c.aimAssistOnlyClicking = false;
            them = new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld, new com.mojang.authlib.GameProfile(
                    java.util.UUID.nameUUIDFromBytes("Maal".getBytes()), "Maal"));
            them.setPositionAndRotation(5.5, 61, 20, 180f, 0f);
            mc.theWorld.addEntityToWorld(-4300, them);
            MinecraftForge.EVENT_BUS.register(this);
            mc.getNetHandler().getNetworkManager().channel().pipeline().addBefore("packet_handler", "aimreach",
                    new io.netty.channel.ChannelOutboundHandlerAdapter() {
                        @Override
                        public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg,
                                          io.netty.channel.ChannelPromise promise) throws Exception {
                            if (msg instanceof net.minecraft.network.play.client.C02PacketUseEntity) {
                                if (((net.minecraft.network.play.client.C02PacketUseEntity) msg).getAction()
                                        != net.minecraft.network.play.client.C02PacketUseEntity.Action.ATTACK) {
                                    others.incrementAndGet(); // a right click, which is not Aim Assist
                                    super.write(ctx, msg, promise);
                                    return;
                                }
                                uses.incrementAndGet();
                                if (running) {
                                    gaps[Math.min(5, now - clickAt)]++;
                                    each[Math.min(39, (now - 180) / 20)]++;
                                }
                                clickAt = now;
                                send('H');
                            } else if (msg instanceof net.minecraft.network.play.client.C0BPacketEntityAction) {
                                net.minecraft.network.play.client.C0BPacketEntityAction.Action a =
                                        ((net.minecraft.network.play.client.C0BPacketEntityAction) msg).getAction();
                                if (a == net.minecraft.network.play.client.C0BPacketEntityAction.Action.START_SPRINTING) {
                                    send('S');
                                } else if (a == net.minecraft.network.play.client.C0BPacketEntityAction.Action.STOP_SPRINTING) {
                                    send('W');
                                }
                            }
                            super.write(ctx, msg, promise);
                        }
                    });
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.getNetHandler().getNetworkManager().channel().pipeline().remove("aimreach");
            mc.theWorld.removeEntityFromWorld(-4300);
            net.minecraft.client.settings.KeyBinding.unPressAllKeys();
            if (mc.currentScreen != null) {
                mc.displayGuiScreen(null);
            }
            CelleConfig c = MassiveOsFreakyAddons.config;
            boolean[] b = new com.google.gson.Gson().fromJson(saved, boolean[].class);
            c.aimAssistEnabled = b[0];
            c.aimAssistClicks = b[1];
            c.aimAssistWTap = b[2];
            c.aimAssistWeaponOnly = b[3];
            c.aimAssistOnlyClicking = b[4];
            c.aimAssistThroughWalls = b[5];
        }

        private void stand(double z) {
            them.setPositionAndRotation(5.5, 61, z, 180f, 0f);
            them.prevPosZ = them.lastTickPosZ = z;
        }

        /** Before Aim Assist has its turn: a finger on the mouse, and on W when running. */
        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
        public void early(TickEvent.ClientTickEvent e) throws Exception {
            if (e.phase != TickEvent.Phase.START || mc.thePlayer == null) {
                return;
            }
            serve();
            field(AimAssist.class, "lastClick").setLong(AimAssist.INSTANCE, System.currentTimeMillis());
            if (running) {
                ((java.nio.ByteBuffer) field(org.lwjgl.input.Keyboard.class, "keyDownBuffer").get(null))
                        .put(mc.gameSettings.keyBindForward.getKeyCode(), (byte) 1);
            }
        }

        /** What a hit is worth, seen before the game lets go of the sprint. */
        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
        public void hit(net.minecraftforge.event.entity.player.AttackEntityEvent e) {
            if (e.entityPlayer != mc.thePlayer) {
                return;
            }
            hits++;
            net.minecraft.util.Vec3 eye = mc.thePlayer.getPositionEyes(1f);
            net.minecraft.util.MovingObjectPosition at = mc.objectMouseOver;
            if (at == null || at.entityHit != e.target || at.hitVec.distanceTo(eye) > 3.5) {
                strayed++; // 3 blocks, and what the two can have moved since the last frame
            }
        }

        String tick(Minecraft mc, int ticks) {
            now = ticks;
            int forward = mc.gameSettings.keyBindForward.getKeyCode();
            if (ticks == 1) {
                mc.thePlayer.rotationYaw = mc.thePlayer.rotationPitch = 0f;
                // First nothing in the way: the wall is for later.
                for (int x = 3; x <= 8; x++) {
                    for (int y = 61; y <= 64; y++) {
                        mc.theWorld.setBlockToAir(new BlockPos(x, y, 5));
                    }
                }
            }
            boolean on;
            try {
                on = field(AimAssist.class, "target").get(AimAssist.INSTANCE) == them;
            } catch (Exception e) {
                return "FAIL  " + e;
            }
            if (ticks < 60) {
                stand(mc.thePlayer.posZ + 3.9); // their front 3.6 away: seen, not reached
                locked += on ? 1 : 0;
            } else if (ticks == 60) {
                far = hits;
                for (int x = 3; x <= 8; x++) {
                    for (int y = 61; y <= 64; y++) {
                        mc.theWorld.setBlockState(new BlockPos(x, y, 5), stone());
                    }
                }
            } else if (ticks < 120) {
                stand(mc.thePlayer.posZ + 2.9); // in reach, with the wall between
            } else if (ticks == 120) {
                wall = hits - far;
                for (int x = 3; x <= 8; x++) {
                    for (int y = 61; y <= 64; y++) {
                        mc.theWorld.setBlockToAir(new BlockPos(x, y, 5));
                    }
                }
                final MinecraftServer server = mc.getIntegratedServer();
                server.addScheduledTask(new Runnable() {
                    public void run() {
                        fill(server.worldServerForDimension(0), 3, 61, 5, 8, 64, 5, air());
                    }
                });
            } else if (ticks < 180) {
                stand(mc.thePlayer.posZ + 2.5);
            } else if (ticks == 180) {
                near = hits - far - wall;
                running = true;
                net.minecraft.client.settings.KeyBinding.setKeyBindState(forward, true);
                mc.thePlayer.setSprinting(true);
            } else if (ticks < 180 + ROUND * PINGS.length) {
                round = (ticks - 180) / ROUND;
                ping = PINGS[round];
                try { // the tab list says so too, as on a server
                    field(net.minecraft.client.network.NetworkPlayerInfo.class, "responseTime")
                            .setInt(mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID()), ping);
                } catch (Exception e) {
                    return "FAIL  " + e;
                }
                stand(mc.thePlayer.posZ + 2.5);
            } else if (!opened && ticks < 260 + ROUND * PINGS.length) {
                stand(mc.thePlayer.posZ + 2.5);
                try {
                    if (field(AimAssist.class, "wUp").getInt(AimAssist.INSTANCE) > 0) {
                        opened = true;
                        stage = ticks;
                        mc.displayGuiScreen(new net.minecraft.client.gui.GuiChat());
                    }
                } catch (Exception e) {
                    return "FAIL  " + e;
                }
            } else if (opened && ticks < stage + 12) {
                stuck += mc.gameSettings.keyBindForward.isKeyDown() ? 1 : 0;
            } else {
                String taps = "";
                boolean tapped = true;
                for (int i = 0; i < PINGS.length; i++) {
                    taps += " " + PINGS[i] + "ms " + sprints[i] + "/" + strong[i];
                    tapped &= strong[i] >= 10 && sprints[i] >= strong[i] * 0.75; // a hand misses one now and then, on purpose
                }
                java.util.Set<Integer> speeds = new java.util.TreeSet<Integer>();
                int all = 0;
                for (int i = 0; i < 40; i++) {
                    speeds.add(each[i]);
                    all += each[i];
                }
                boolean ok = gaps[1] > 0 && gaps[2] > 0 && gaps[3] > 10 && speeds.size() >= 4 && all >= 440 && all <= 520 && locked > 30 && far == 0 && wall == 0 && near >= 20 && near <= 40 && strayed == 0
                        && uses.get() == hits && tapped && opened && stuck == 0;
                return (ok ? "PASS" : "FAIL") + "  locked " + locked + ", hits out of reach " + far + ", through wall " + wall
                        + ", in reach " + near + ", strayed " + strayed + ", packets " + uses.get() + " for " + hits
                        + " hits, right clicks " + others.get() + ", sprint hits" + taps + ", W stuck " + stuck
                        + ". Clicks " + all + " in 40 s, in a second " + speeds + ", ticks apart " + java.util.Arrays.toString(gaps);
            }
            return null;
        }
    }

    private static final class FigureEsp extends Scenario {
        private net.minecraft.client.entity.EntityOtherPlayerMP behind, gone, caped, open, gold, overlapped;
        private boolean hearts, always, worn, filled;
        private String mode;
        private boolean all, skins, logger;

        String name() {
            return "full: figure esp";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -6, 60, -6, 20, 60, 24, stone());
            fill(ws, -6, 61, -6, 20, 72, 24, air());
            fill(ws, 0, 61, 9, 12, 64, 9, stone()); // the wall
            fill(ws, 6, 61, 6, 8, 61, 6, stone()); // and a step that hides somebody's legs
            place(mp, 5.5, 61, 4.5, false);
        }

        /** Into the tab list, where the hearts and names look for real players. */
        private static void listed(Minecraft mc, net.minecraft.entity.player.EntityPlayer p) {
            try {
                for (java.lang.reflect.Field f : mc.getNetHandler().getClass().getDeclaredFields()) {
                    if (java.util.Map.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        ((java.util.Map) f.get(mc.getNetHandler())).put(p.getUniqueID(),
                                new net.minecraft.client.network.NetworkPlayerInfo(p.getGameProfile()));
                        return;
                    }
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        private net.minecraft.client.entity.EntityOtherPlayerMP cape(Minecraft mc, String name, double x, double z) {
            net.minecraft.client.entity.EntityOtherPlayerMP p = new net.minecraft.client.entity.EntityOtherPlayerMP(
                    mc.theWorld, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(name.getBytes()), name)) {
                @Override
                public boolean hasPlayerInfo() {
                    return true;
                }

                @Override
                public net.minecraft.util.ResourceLocation getLocationCape() {
                    return new net.minecraft.util.ResourceLocation("textures/blocks/wool_colored_red.png");
                }
            };
            p.setPositionAndRotation(x, 61, z, 0f, 0f);
            p.prevChasingPosX = p.chasingPosX = x;
            p.prevChasingPosY = p.chasingPosY = 61;
            p.prevChasingPosZ = p.chasingPosZ = z;
            p.getDataWatcher().updateObject(10, (byte) 0x7F);
            return p;
        }

        private net.minecraft.client.entity.EntityOtherPlayerMP body(Minecraft mc, String name, double x, double z,
                                                                   net.minecraft.item.Item hand) {
            net.minecraft.client.entity.EntityOtherPlayerMP p = new net.minecraft.client.entity.EntityOtherPlayerMP(
                    mc.theWorld, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(name.getBytes()), name));
            p.setPositionAndRotation(x, 61, z, 180f, 0f);
            p.rotationYawHead = p.prevRotationYawHead = p.renderYawOffset = p.prevRenderYawOffset = 180f;
            p.setCurrentItemOrArmor(0, new ItemStack(hand));
            ItemStack chest = new ItemStack(Items.diamond_chestplate), legs = new ItemStack(Items.diamond_leggings);
            ItemStack helmet = new ItemStack(Items.iron_helmet), boots = new ItemStack(Items.diamond_boots);
            chest.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 4);
            legs.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 4);
            boots.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 2);
            helmet.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 3);
            p.setCurrentItemOrArmor(1, boots);
            p.setCurrentItemOrArmor(2, legs);
            p.setCurrentItemOrArmor(3, chest);
            p.setCurrentItemOrArmor(4, helmet);
            return p;
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            mode = c.espMode;
            all = c.espAllPlayers;
            skins = c.armorSkinsEnabled;
            logger = c.playerLoggerEnabled;
            c.espAddonEnabled = true;
            c.espMode = "Figure";
            filled = c.espFill;
            hearts = c.heartsEnabled;
            always = c.nameEspAlways;
            worn = c.espArmor;
            c.heartsEnabled = c.nameEspAlways = c.espArmor = true;
            c.espAllPlayers = true;
            c.armorSkinsEnabled = true;
            c.playerLoggerEnabled = true;
            behind = body(mc, "Bag_Muren", 4.0, 13.5, Items.diamond_sword);
            mc.theWorld.addEntityToWorld(-4242, behind);
            // With their backs to the camera, where the cape is: one behind the wall and one in the open.
            caped = cape(mc, "Kappe_Bag", 6.5, 13.5);
            mc.theWorld.addEntityToWorld(-4243, caped);
            open = cape(mc, "Kappe_Foran", 3.0, 8.0);
            mc.theWorld.addEntityToWorld(-4244, open);
            // A golden helmet with a skin of its own, in the open: it has to look as it does through a wall.
            gold = body(mc, "Guldhjelm", 8.0, 7.5, Items.diamond_sword);
            ItemStack helmet = new ItemStack(Items.golden_helmet);
            helmet.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 1);
            gold.setCurrentItemOrArmor(4, helmet);
            gold.setAbsorptionAmount(16f);
            listed(mc, gold);
            mc.theWorld.addEntityToWorld(-4245, gold);
            // Behind the wall and behind the one with the helmet: must not be painted over them.
            overlapped = body(mc, "Bag_Guld", 11.2, 13.5, Items.iron_sword);
            overlapped.setSneaking(true);
            mc.theWorld.addEntityToWorld(-4246, overlapped);
            gone = body(mc, "Loggede_Ud", 8.0, 13.5, Items.bow);
            try {
                java.lang.reflect.Method m = PlayerLogger.class.getDeclaredMethod("addMarker", String.class,
                        java.util.UUID.class, double.class, double.class, double.class,
                        net.minecraft.util.AxisAlignedBB.class, net.minecraft.entity.player.EntityPlayer.class);
                m.setAccessible(true);
                m.invoke(PlayerLogger.INSTANCE, gone.getName(), gone.getUniqueID(), gone.posX, gone.posY, gone.posZ,
                        gone.getEntityBoundingBox(), gone);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            mc.thePlayer.rotationYaw = 0f;
            mc.thePlayer.rotationPitch = 8f;
        }

        void end(Minecraft mc) {
            super.end(mc);
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.espMode = mode;
            c.heartsEnabled = hearts;
            c.nameEspAlways = always;
            c.espArmor = worn;
            c.espAllPlayers = all;
            c.armorSkinsEnabled = skins;
            c.playerLoggerEnabled = logger;
            if (behind != null) {
                mc.theWorld.removeEntityFromWorld(-4242);
                mc.theWorld.removeEntityFromWorld(-4243);
                mc.theWorld.removeEntityFromWorld(-4244);
                mc.theWorld.removeEntityFromWorld(-4245);
                mc.theWorld.removeEntityFromWorld(-4246);
            }
        }

        private static boolean flag(Class<?> of, String field) {
            try {
                java.lang.reflect.Field f = of.getDeclaredField(field);
                f.setAccessible(true);
                return f.getBoolean(of == Esp.class ? null : null);
            } catch (Exception e) {
                return false;
            }
        }

        String tick(Minecraft mc, int ticks) {
            mc.thePlayer.rotationYaw = 0f;
            mc.thePlayer.rotationPitch = 8f;
            if (ticks == 40) {
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "full-3-figure-esp.png",
                        mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                EspModels.oneByOne = true;
            } else if (ticks == 44) {
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "full-3b-one-by-one.png",
                        mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                EspModels.oneByOne = false;
            } else if (ticks == 50) {
                behind.swingItem();
                for (net.minecraft.entity.Entity hit : new net.minecraft.entity.Entity[] {caped, open}) {
                    MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.player.AttackEntityEvent(mc.thePlayer, hit));
                }
                mc.thePlayer.rotationYaw = 0f;
            } else if (ticks == 60 || ticks == 130) {
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir,
                        ticks == 60 ? "full-4-cape-hit.png" : "full-5-cape-back.png",
                        mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            } else if (ticks >= 140 && ticks < 170) {
                int n = (ticks - 140) / 5;
                String style = n < 2 || n > 3 ? "Outline" : "Glow";
                if (ticks % 5 == 0) {
                    MassiveOsFreakyAddons.config.espMode = style;
                    EspModels.oneByOne = n % 2 == 1;
                    MassiveOsFreakyAddons.config.espFill = n > 3;
                } else if (ticks % 5 == 4) {
                    net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir,
                            "lines-" + style + (n > 3 ? "-fill" : "") + (n % 2 == 1 ? "-old" : "-new") + ".png",
                            mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    EspModels.oneByOne = false;
                    MassiveOsFreakyAddons.config.espFill = filled;
                }
            } else if (ticks == 170) {
                String off = (flag(EspModels.class, "armourBroken") ? " armour" : "")
                        + (flag(EspModels.class, "itemBroken") ? " held item" : "");
                return (off.isEmpty() ? "PASS  " : "FAIL  switched off:" + off + ". ") + "3 pictures in run/screenshots";
            }
            return null;
        }

        int timeout() {
            return 20 * 20;
        }
    }

    /** Every kind of line and box in the colours and styles of a theme: seen or not, by counting what is pink on the screen. */
    public static final class OwnWorld extends Scenario {
        private static final int PINK = 0xFFFF00FF;

        private abstract static class Case {
            final String name;
            final Marks marks;
            final int least, most;

            Case(String name, Marks marks, int least, int most) {
                this.name = name;
                this.marks = marks;
                this.least = least;
                this.most = most;
            }

            abstract void on(CelleConfig c, OwnWorld w);
        }

        private final List<Case> cases = new ArrayList<Case>();
        private final StringBuilder out = new StringBuilder();
        private String was, wrong;
        private CelleConfig before;
        private boolean hidden;
        private net.minecraft.client.entity.EntityOtherPlayerMP who;
        private net.minecraft.entity.monster.EntityCreeper creeper;
        private Mark route;
        private boolean locked, kill;
        private int at, most;
        private final Theme look = new Theme("Verden-test");
        private int glError;
        private String state, plainState;

        String name() {
            return "full: own world";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -6, 60, -6, 20, 60, 24, stone());
            fill(ws, -6, 61, -6, 20, 72, 24, air());
            fill(ws, 0, 61, 10, 12, 65, 10, stone());
            ws.setBlockState(new BlockPos(2, 61, 7), Blocks.diamond_block.getDefaultState(), 2);
            place(mp, 5.5, 61, 0.5, false);
        }

        private static void put(double x, double z, net.minecraft.entity.Entity... all) {
            for (net.minecraft.entity.Entity e : all) {
                e.setPositionAndRotation(x, 61, z, 180f, 0f);
                e.lastTickPosX = e.prevPosX = x;
                e.lastTickPosZ = e.prevPosZ = z;
                e.lastTickPosY = e.prevPosY = 61;
            }
        }

        private static Object of(Class<?> k, String field) throws Exception {
            java.lang.reflect.Field f = k.getDeclaredField(field);
            f.setAccessible(true);
            return f.get(null);
        }

        private void players(final String mode, final boolean behind, String name, Marks m, int least, int most) {
            cases.add(new Case(mode + " " + name, m, least, most) {
                void on(CelleConfig c, OwnWorld w) {
                    c.espAddonEnabled = c.espAllPlayers = true;
                    c.espMode = mode;
                    put(5.5, behind ? 14 : 6, w.who);
                }
            });
        }

        private void mobs(final boolean behind, String name, Marks m, int least, int most) {
            cases.add(new Case("mob " + name, m, least, most) {
                void on(CelleConfig c, OwnWorld w) {
                    c.espAddonEnabled = c.espMobs = true;
                    put(6.5, behind ? 14 : 6, w.creeper);
                }
            });
        }

        private void routes(final Mark which, String name, Marks m, int least, int most) {
            cases.add(new Case("route " + name, m, least, most) {
                void on(CelleConfig c, OwnWorld w) {
                    w.route = which;
                }
            });
        }

        private static final int ANY = Integer.MAX_VALUE;

        private void fillIn() {
            Marks p = Marks.PLAIN;
            String pink = Pictures.add(new Film(new Img[] {new Img(2, 2, new int[] {0xFFFF00FF, 0xFFFF00FF, 0xFFFF00FF, 0xFFFF00FF}, false)}, 1000));
            for (String mode : new String[] {"2D", "Corners", "3D"}) {
                players(mode, false, "plain", p, 60, ANY);
                players(mode, true, "through the wall", p, 40, ANY);
                players(mode, true, "hidden by it", p.with(Mark.OTHER, Marks.N.WALLS, Marks.SEEN), 0, 0);
                players(mode, false, "dashed", p.with(Mark.OTHER, Marks.N.TYPE, Marks.DASHED), 30, ANY);
                players(mode, false, "dots", p.with(Mark.OTHER, Marks.N.TYPE, Marks.DOTS), 20, ANY);
                players(mode, false, "wide", p.with(Mark.OTHER, Marks.N.WIDTH, 300), 150, ANY);
                players(mode, false, "by name", p.with(Marks.id(Marks.Of.PLAYER, "Freja"), 0x00FF00), 0, 20); // the crosshair on something green is pink
            }
            for (String mode : new String[] {"Outline", "Glow"}) {
                players(mode, false, "plain", p, 60, ANY);
                players(mode, false, "wide", p.with(Mark.OTHER, Marks.N.WIDTH, 200), 60, ANY);
                players(mode, false, "by name", p.with(Marks.id(Marks.Of.PLAYER, "Freja"), 0x00FF00), 0, 20); // the crosshair on something green is pink
            }
            mobs(false, "plain", p, 60, ANY);
            for (int shape = 0; shape < Marks.SHAPES; shape++) {
                mobs(false, "shape " + shape, p.with(Mark.MOBS, Marks.N.SHAPE, shape).with(Mark.MOBS, Marks.N.WIDTH, 200), 30, ANY);
            }
            mobs(true, "hidden", p.with(Mark.MOBS, Marks.N.WALLS, Marks.SEEN), 0, 0);
            mobs(true, "faint", p.with(Mark.MOBS, Marks.N.WALLS, Marks.FAINT), 1, ANY);
            mobs(false, "by kind", p.with(Marks.id(Marks.Of.KIND, "Creeper"), 0x00FF00), 0, 0);
            routes(Mark.ROUTE_WALK, "plain", p, 60, ANY);
            for (int type = 1; type < 6; type++) {
                Marks m = p.with(Mark.ROUTE_WALK, Marks.N.TYPE, type).with(Mark.ROUTE_WALK, Marks.Slot.PICTURE, pink);
                routes(Mark.ROUTE_WALK, "type " + type, m, 40, ANY);
            }
            for (int paint = 1; paint < 5; paint++) {
                routes(Mark.ROUTE_WALK, "paint " + paint, p.with(Mark.ROUTE_WALK, Marks.N.PAINT, paint), 20, ANY);
            }
            routes(Mark.ROUTE_FOLLOW, "auto follow", p.with(Mark.ROUTE_FOLLOW, Marks.N.HEIGHT, 50), 60, ANY);
            cases.add(new Case("block plain", p, 60, ANY) {
                void on(CelleConfig c, OwnWorld w) {
                    c.blockEspEnabled = true;
                    c.blockEspLabels = false;
                }
            });
            cases.add(new Case("block by name", p.with(Marks.id(Marks.Of.BLOCK, "minecraft:diamond_block"), 0x00FF00), 0, 0) {
                void on(CelleConfig c, OwnWorld w) {
                    c.blockEspEnabled = true;
                    c.blockEspLabels = false;
                }
            });
            cases.add(new Case("block dashed", p.with(Mark.BLOCKS, Marks.N.TYPE, Marks.DASHED).with(Mark.BLOCKS, Marks.N.WIDTH, 200), 60, ANY) {
                void on(CelleConfig c, OwnWorld w) {
                    c.blockEspEnabled = true;
                    c.blockEspLabels = false;
                }
            });
            for (final int size : new int[] {100, 300}) {
                cases.add(new Case("name " + size, p.with(Mark.NAME, Marks.N.WIDTH, size), 15 * size / 100, ANY) {
                    void on(CelleConfig c, OwnWorld w) {
                        c.playerEspEnabled = c.nameEspThroughWalls = c.nameEspAlways = true;
                        c.nameEspOnlyKnown = false;
                        put(5.5, 6, w.who);
                    }
                });
            }
            cases.add(new Case("hearts of one's own", p.with(Mark.HEARTS, Marks.Slot.PICTURE, pink).with(Mark.HEARTS, Marks.N.WIDTH, 200), 60, ANY) {
                void on(CelleConfig c, OwnWorld w) {
                    c.heartsEnabled = c.heartsThroughWalls = true;
                    put(5.5, 6, w.who);
                }
            });
            cases.add(new Case("aim ring", p, 60, ANY) {
                void on(CelleConfig c, OwnWorld w) {
                    c.aimAssistEnabled = c.aimAssistRing = true;
                    c.aimAssistMark = 0;
                }
            });
            cases.add(new Case("aim ring dashed", p.with(Mark.AIM_RING, Marks.N.TYPE, Marks.DASHED), 40, ANY) {
                void on(CelleConfig c, OwnWorld w) {
                    c.aimAssistEnabled = c.aimAssistRing = true;
                    c.aimAssistMark = 0;
                }
            });
            cases.add(new Case("aim mark of one's own", p.with(Mark.AIM_MARK, Marks.Slot.PICTURE, pink), 60, ANY) {
                void on(CelleConfig c, OwnWorld w) {
                    c.aimAssistEnabled = w.locked = true;
                    c.aimAssistRing = false;
                    c.aimAssistMark = 2;
                    put(5.5, 6, w.who);
                }
            });
            cases.add(new Case("kill of one's own", p.with(Mark.KILL, Marks.Slot.PICTURE, pink).with(Mark.KILL, Marks.N.WIDTH, 300), 60, ANY) {
                void on(CelleConfig c, OwnWorld w) {
                    c.killFxEnabled = w.kill = true;
                    c.killFxMode = 1;
                    c.killFxSound = c.killFxBanner = false;
                }
            });
        }

        private static void quiet(CelleConfig c) {
            c.espAddonEnabled = c.espMobs = c.espAnimals = c.espItems = c.espTracers = c.espArrows = c.espArmor = c.espFill = c.espChams = c.espHurtFlash = false;
            c.blockEspEnabled = c.playerEspEnabled = c.nameEspAlways = c.heartsEnabled = c.aimAssistEnabled = c.killFxEnabled = false;
            c.enabled = c.espEnabled = c.playerLoggerEnabled = c.mineCellerEspEnabled = false;
            c.espOtherNames = false;
        }

        private static void copy(CelleConfig from, CelleConfig to) {
            try {
                for (java.lang.reflect.Field f : CelleConfig.class.getDeclaredFields()) {
                    int m = f.getModifiers();
                    if (!java.lang.reflect.Modifier.isStatic(m) && !java.lang.reflect.Modifier.isFinal(m) && !java.lang.reflect.Modifier.isTransient(m)
                            && java.lang.reflect.Modifier.isPublic(m)) {
                        f.set(to, f.get(from));
                    }
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            before = new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(c), CelleConfig.class);
            was = ThemeStore.current();
            hidden = mc.gameSettings.hideGUI;
            who = new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld, new com.mojang.authlib.GameProfile(
                    java.util.UUID.nameUUIDFromBytes("Freja".getBytes()), "Freja"));
            who.getDataWatcher().updateObject(10, (byte) 0x7F);
            FigureEsp.listed(mc, who);
            creeper = new net.minecraft.entity.monster.EntityCreeper(mc.theWorld);
            put(5.5, 14, who, creeper);
            mc.theWorld.addEntityToWorld(-4342, who);
            mc.theWorld.addEntityToWorld(-4343, creeper);
            c.blockEspBlocks = new ArrayList<String>(java.util.Collections.singletonList("minecraft:diamond_block"));
            for (ThemeKey k : new ThemeKey[] {ThemeKey.ESP_OTHER, ThemeKey.ESP_GLOW, Mark.MOBS.key, ThemeKey.ROUTE, ThemeKey.NAME_TEXT, ThemeKey.AIM_RING, ThemeKey.AIM_LOCKED}) {
                look.set(k, PINK);
            }
            for (int i = ThemeKey.BLOCK_CHEST.ordinal(); i <= ThemeKey.BLOCK_ITEM.ordinal(); i++) {
                look.set(ThemeKey.values()[i], PINK);
            }
            fillIn();
            MinecraftForge.EVENT_BUS.register(this);
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.theWorld.removeEntityFromWorld(-4342);
            mc.theWorld.removeEntityFromWorld(-4343);
            if (before != null) {
                copy(before, MassiveOsFreakyAddons.config);
            }
            mc.gameSettings.hideGUI = hidden;
            ThemeStore.use(was);
        }

        int timeout() {
            return 20 * 90;
        }

        @SubscribeEvent
        public void start(TickEvent.RenderTickEvent e) {
            if (e.phase == TickEvent.Phase.START && locked) {
                try {
                    java.lang.reflect.Field f = AimAssist.class.getDeclaredField("target");
                    f.setAccessible(true);
                    f.set(java.lang.reflect.Modifier.isStatic(f.getModifiers()) ? null : AimAssist.INSTANCE, who);
                } catch (Exception x) {
                    wrong = "aim: " + x;
                }
            }
        }

        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGH)
        public void draw(net.minecraftforge.client.event.RenderWorldLastEvent e) {
            Minecraft mc = Minecraft.getMinecraft();
            if (route != null) {
                List<BlockPos> path = new ArrayList<BlockPos>();
                for (int i = 0; i < 6; i++) {
                    path.add(new BlockPos(5 + i / 2, 61, 2 + i));
                }
                Pathfinder.renderRoute(route, path, 0, MassiveOsFreakyAddons.renderViewer(), mc.thePlayer, e.partialTicks);
            }
        }

        private static int bound(int what) {
            return org.lwjgl.opengl.GL11.glGetInteger(what);
        }

        /** What the game draws after this with: the hand, the hotbar and the next frame. */
        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST)
        public void after(net.minecraftforge.client.event.RenderWorldLastEvent e) {
            int err = org.lwjgl.opengl.GL11.glGetError();
            glError = err != 0 ? err : glError;
            state = "texture " + org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_TEXTURE_2D)
                    + " depth " + org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST)
                    + " writes " + org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK)
                    + " less " + bound(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC) + " matrices " + bound(org.lwjgl.opengl.GL11.GL_MODELVIEW_STACK_DEPTH);
        }

        /** How many pixels are more pink than anything else out here. */
        private static int pink(Minecraft mc) {
            int w = mc.displayWidth, h = mc.displayHeight, n = 0;
            java.nio.ByteBuffer b = org.lwjgl.BufferUtils.createByteBuffer(w * h * 4);
            mc.getFramebuffer().bindFramebuffer(false);
            org.lwjgl.opengl.GL11.glReadPixels(0, 0, w, h, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, b);
            mc.getFramebuffer().unbindFramebuffer();
            for (int i = 0; i < w * h * 4; i += 4) {
                int r = b.get(i) & 255, g = b.get(i + 1) & 255, u = b.get(i + 2) & 255;
                n += r > g + 30 && u > g + 30 ? 1 : 0;
            }
            return n;
        }

        String tick(Minecraft mc, int t) {
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0f;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 14f;
            CelleConfig c = MassiveOsFreakyAddons.config;
            int slow = at == 0 ? 20 : at <= cases.size() && cases.get(at - 1).name.startsWith("block") ? 24 : kill ? 26 : 5, n = t - most;
            if (n == 1) {
                quiet(c);
                put(5.5, -40, who, creeper);
                route = null;
                locked = kill = false;
                if (at > 0) {
                    Case k = cases.get(at - 1);
                    look.marks = k.marks;
                    look.use();
                    k.on(c, this);
                    if (kill) {
                        KillEffects.test();
                    }
                } else {
                    look.marks = Marks.PLAIN;
                    look.use();
                }
                glError = 0;
            } else if (n >= slow) {
                int is = pink(mc);
                Case k = at == 0 ? null : cases.get(at - 1);
                String name = k == null ? "nothing on" : k.name;
                int least = k == null ? 0 : k.least, top = k == null ? 0 : k.most;
                out.append(name).append(' ').append(is).append("; ");
                plainState = at == 0 ? state : plainState;
                String bad = is < least || is > top ? "pink " + is + ", not " + least + " to " + (top == ANY ? "any" : top) : glError != 0 ? "GL error " + glError
                        : !state.equals(plainState) ? state + ", not " + plainState : null;
                if (bad != null) {
                    wrong = (wrong == null ? "" : wrong + "\n      ") + name + ": " + bad;
                }
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "verden-" + (at < 10 ? "0" : "") + at + "-" + name.replaceAll("[^a-zA-Z0-9]+", "-") + ".png",
                        mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                most = t;
                if (++at > cases.size()) {
                    return wrong == null ? "PASS  " + cases.size() + " kinds. " + out : "FAIL  " + wrong + "\n      " + out;
                }
            }
            return null;
        }
    }

    /** The addon in the game: opened from its button, a part moved and coloured, the theme tried, and the way out. */
    private static final class Studio extends Scenario {
        private String was, made, wrong;
        private boolean risk;

        String name() {
            return "full: theme studio";
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 54);
            place(mp, 45.5, 61, -686.5, false);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            was = c.theme;
            risk = c.riskSeen;
            c.riskSeen = true;
            ThemeStore.use(ThemeStore.STANDARD);
        }

        void end(Minecraft mc) {
            super.end(mc);
            mc.displayGuiScreen(null);
            if (made != null) {
                ThemeStore.remove(made);
            }
            MassiveOsFreakyAddons.config.riskSeen = risk;
            ThemeStore.use(was);
        }

        int timeout() {
            return 200;
        }

        private void need(boolean ok, String what) {
            if (!ok && wrong == null) {
                wrong = what;
            }
        }

        private static void shot(Minecraft mc, String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "studio-" + name + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        String tick(Minecraft mc, int t) {
            if (StudioAddon.open == null) { // the main mod by itself
                return "Hent".equals(StudioAddon.text()) ? "PASS  without the addon, which can be downloaded" : "FAIL  " + StudioAddon.text();
            }
            StudioUi ui = GuiStudio.ui();
            StudioUi.Pick title = new StudioUi.Pick(Part.BUBBLE_TITLE);
            if (t == 5) {
                need("\u00c5bn".equals(StudioAddon.text()), "the button says " + StudioAddon.text());
                StudioAddon.press();
                ui.go(Surface.BUBBLE);
            } else if (t == 15) {
                need(mc.currentScreen instanceof GuiStudio, "not open");
                Box b = ui.outOf(title);
                ui.click(b.x + 8, b.y + 4, false);
                ui.drag(b.x + 60, b.y + 4, true);
            } else if (t == 20) {
                shot(mc, "1-traek");
                ui.release(0, 0);
                made = ThemeStore.current();
                need(ThemeStore.now().layout.get(Part.BUBBLE_TITLE).x > 8 && !made.equals(ThemeStore.STANDARD), "the title did not move");
                ThemeStore.set(ThemeKey.ACCENT, 0xC65B5B);
                ui.opened();
                ui.pick(null);
                ui.go(Surface.ARMOR);
            } else if (t == 30) {
                shot(mc, "2-rustning");
                ui.go(Surface.ROW);
            } else if (t == 40) {
                shot(mc, "3-menu");
                ui.go(Surface.SCREEN);
            } else if (t == 50) {
                shot(mc, "4-skaerm");
                int[] at = ui.word(Lang.t("Prøv"));
                ui.click(at[0] + 2, at[1] + 2, false);
            } else if (t == 65) {
                need(!(mc.currentScreen instanceof GuiStudio) && mc.currentScreen != null, "not tried");
                shot(mc, "5-proev");
                mc.displayGuiScreen(null);
                GuiHub hub = new GuiHub("Udseende");
                hub.plain = true;
                mc.displayGuiScreen(hub);
            } else if (t == 75) {
                need((ThemeKey.ACCENT.get() & 0xFFFFFF) == 0x7F9CC0, "the plain window has the theme");
                shot(mc, "6-standard");
                mc.displayGuiScreen(null);
                need((ThemeKey.ACCENT.get() & 0xFFFFFF) == 0xC65B5B, "the theme did not come back");
                net.minecraftforge.client.ClientCommandHandler.instance.executeCommand(mc.thePlayer, "/celler tema nulstil");
                need(ThemeStore.current().equals(ThemeStore.STANDARD) && ThemeStore.ids().contains(made), "the way out");
            } else if (t == 80) {
                return wrong == null ? "PASS  6 pictures in run/screenshots" : "FAIL  " + wrong;
            }
            return null;
        }
    }

    /** A theme made into a file, taken away, and opened from the file again as somebody it was sent to would. */
    private static final class FromAFriend extends Scenario {
        private String was, made, took;
        private boolean risk;
        private int limit, fps, before;
        private Theme theme;
        private java.io.File file;
        private volatile String wrong;
        private volatile long packed, size;

        String name() {
            return "full: a theme from a friend";
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 54);
            place(mp, 45.5, 61, -686.5, false);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            was = c.theme;
            risk = c.riskSeen;
            c.riskSeen = true;
            limit = mc.gameSettings.limitFramerate;
            mc.gameSettings.limitFramerate = 260;
            ThemeStore.use(ThemeStore.STANDARD);
        }

        void end(Minecraft mc) {
            super.end(mc);
            mc.displayGuiScreen(null);
            mc.gameSettings.limitFramerate = limit;
            ThemeOpen.drop();
            if (file != null) {
                file.delete();
            }
            for (String id : new String[] {made, took}) {
                if (id != null) {
                    ThemeStore.remove(id);
                }
            }
            MassiveOsFreakyAddons.config.riskSeen = risk;
            ThemeStore.use(was);
        }

        int timeout() {
            return 700;
        }

        private static void shot(Minecraft mc, String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "ven-" + name + (StudioAddon.open == null ? "-alene" : "") + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        private static Theme look() {
            int[] a = new int[2048 * 1536], i = new int[256];
            for (int n = 0; n < a.length; n++) {
                a[n] = Style.mix(0xFF27365E, 0xFFE59A62, n / (float) a.length) ^ (n * 31 >> 7 & 3);
            }
            for (int n = 0; n < 256; n++) {
                i[n] = (n / 16 + n) % 5 < 2 ? 0xFFE0B050 : 0;
            }
            Theme t = new Theme("Fra Mads");
            t.author = "Mads";
            t.set(ThemeKey.ACCENT, 0xE0B050);
            t.layout.put(Part.WINDOW_CARD, new Cover(Pictures.add(new Film(new Img[] {new Img(2048, 1536, a, true)}, 1000))).with(Cover.DIM, 40));
            for (Part p : new Part[] {Part.LIST_ICON, Part.PAGE_ICON}) {
                Place at = t.layout.get(p);
                at.shown = true;
                t.layout.put(p, at);
            }
            t.icon("auto-mine", Icon.of(16, i));
            return t;
        }

        String tick(Minecraft mc, int t) {
            if (wrong != null) {
                return "FAIL  " + wrong;
            }
            if (t == 5) {
                theme = look();
                ThemeStore.make("Fra Mads", theme);
                made = ThemeStore.current();
                file = new java.io.File(ThemeStore.home(), "test-ven.freaky");
                Pictures.later(() -> {
                    try {
                        long at = System.currentTimeMillis();
                        ThemeFile.write(theme, java.util.EnumSet.allOf(ThemeFile.Piece.class), file);
                        packed = System.currentTimeMillis() - at;
                        size = file.length();
                    } catch (Exception e) {
                        wrong = "not shared: " + e.getMessage();
                    }
                });
                if (StudioAddon.open != null) {
                    GuiStudio.open();
                    GuiStudio.ui().share();
                } else {
                    mc.displayGuiScreen(new GuiHub("Auto Mine"));
                }
            } else if (t == 200) {
                shot(mc, "1-del");
                if (size == 0) {
                    return "FAIL  no file after ten seconds";
                }
                ThemeStore.remove(made);
                made = null;
                mc.displayGuiScreen(new GuiHub("Auto Mine"));
            } else if (t == 280) {
                before = Minecraft.getDebugFPS();
                ThemeOpen.loose(file.getName());
            } else if (t == 400) {
                if (!ThemeOpen.waiting()) {
                    return "FAIL  it was not read";
                }
                fps = Minecraft.getDebugFPS();
                shot(mc, "2-se-det");
                if (ThemeStore.now().sameLook(theme) || Style.getAccentColor() == (0xFF000000 | 0xE0B050)) {
                    return "FAIL  it is on before anybody has said yes";
                }
                if (!GuiHub.ui().press("Tag temaet i brug")) {
                    return "FAIL  the page did not open";
                }
                took = ThemeStore.current();
            } else if (t == 440) {
                mc.displayGuiScreen(new GuiHub("Auto Mine"));
            } else if (t == 480) {
                shot(mc, "3-i-brug");
                return !ThemeStore.now().sameLook(theme) ? "FAIL  it does not look the same"
                        : HubGl.loaded() < 1000000 ? "FAIL  the photo is not there"
                        : fps < before * 0.6 ? "FAIL  slow while it is looked at: " + fps + " frames, " + before + " before"
                        : "PASS  " + ThemeFile.size(size) + " made in " + packed + " ms, " + fps + " frames while looking at it, " + before + " before";
            }
            return null;
        }
    }

    /**
     * Every kind of sky in the world: what is in the middle of the screen is held
     * against what the Studio shows in that direction. Then the time, the rain,
     * the frames, and the game's own sky again.
     */
    public static final class OwnSky extends Scenario {
        private static final int[][] WAYS = {{0, 25}, {60, 50}, {130, 20}, {200, 35}, {290, 15}, {340, 70}};
        private String was, wrong;
        private int limit, distance, at, measured, worst;
        private boolean hidden;
        private float[] turned;
        private final List<Sky> skies = new ArrayList<Sky>();
        private final List<String> names = new ArrayList<String>();
        private final Theme look = new Theme("Himmel-test");
        private Sky unseen;
        private long begun, longest, last, frames;
        private final List<List<Long>> took = new ArrayList<List<Long>>();
        private int timing = -1;
        private float rainSeen = -1f;
        private long timeSeen = -1;
        private int part, start;
        private long slowest;
        private int[] bare;
        private int covered;

        String name() {
            return "full: own sky";
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 44, 90, -688, 46, 90, -686, stone());
            place(mp, 45.5, 91, -686.5, false);
        }

        /** Smooth, and not the same to the left as to the right. */
        private static String photo(int w, int h, int with) {
            int[] a = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    double u = 2 * Math.PI * x / w;
                    a[y * w + x] = SkyLook.rgb((int) (128 + 100 * Math.sin(u)), (int) (128 + 100 * Math.cos(u)), (with + 200 * y / h) % 256);
                }
            }
            return Pictures.add(new Film(new Img[] {new Img(w, h, a, true)}, 1000));
        }

        private void add(String name, Sky s) {
            names.add(name);
            skies.add(s.with(Sky.N.SUN, 0).with(Sky.N.MOON, 0).with(Sky.N.STARS, 0).with(Sky.N.CLOUDS, 0));
        }

        void begin(Minecraft mc) {
            was = ThemeStore.current();
            limit = mc.gameSettings.limitFramerate;
            distance = mc.gameSettings.renderDistanceChunks;
            hidden = mc.gameSettings.hideGUI;
            mc.gameSettings.limitFramerate = 260;
            org.lwjgl.opengl.Display.setVSyncEnabled(false);
            mc.gameSettings.renderDistanceChunks = 8;
            mc.gameSettings.hideGUI = true;
            turned = new float[] {mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch};
            String day = photo(4096, 2048, 20), night = photo(1024, 512, 50);
            add("farver", Sky.PLAIN.with(Sky.Kind.COLOURS).with(Sky.Colour.TOP, 0x3B2A6B).with(Sky.Colour.EDGE, 0xF2A27C));
            add("foto", Sky.PLAIN.with(Sky.Kind.PHOTO).with(Sky.Slot.DAY, day).with(Sky.N.TIMES, 2));
            add("360", Sky.PLAIN.with(Sky.Kind.AROUND).with(Sky.Slot.DAY, day).with(Sky.N.TURN, 40));
            add("360-nat", Sky.PLAIN.with(Sky.Kind.AROUND).with(Sky.Slot.DAY, day).with(Sky.Slot.NIGHT, night).with(Sky.N.TIME, 4));
            Sky box = Sky.PLAIN.with(Sky.Kind.SIDES);
            int n = 0;
            for (Sky.Slot s : Sky.Slot.values()) {
                box = s.side() ? box.with(s, photo(512, 512, 9 * n++)) : box;
            }
            add("6-sider", box);
            unseen = Sky.PLAIN.with(Sky.Kind.AROUND).with(Sky.Slot.DAY, photo(4096, 2048, 60));
            for (int i = 0; i < 6; i++) {
                took.add(new ArrayList<Long>());
            }
            ThemeStore.use(ThemeStore.STANDARD);
            MinecraftForge.EVENT_BUS.register(this);
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.gameSettings.limitFramerate = limit;
            org.lwjgl.opengl.Display.setVSyncEnabled(mc.gameSettings.enableVsync);
            mc.gameSettings.renderDistanceChunks = distance;
            mc.gameSettings.hideGUI = hidden;
            weather(mc, false);
            if (turned != null) {
                mc.thePlayer.rotationYaw = turned[0];
                mc.thePlayer.rotationPitch = turned[1];
            }
            ThemeStore.use(was);
        }

        int timeout() {
            return 1900;
        }

        @SubscribeEvent
        public void drawn(net.minecraftforge.client.event.RenderWorldLastEvent e) {
            rainSeen = Minecraft.getMinecraft().theWorld.getRainStrength(1f);
            timeSeen = Minecraft.getMinecraft().theWorld.getWorldTime() % 24000;
        }

        @SubscribeEvent
        public void frame(TickEvent.RenderTickEvent e) {
            if (e.phase == TickEvent.Phase.START) {
                begun = System.nanoTime();
            } else {
                // The screen says how many frames there can be at most, so it is the work in one that is
                // measured, until the graphics card is done with it.
                org.lwjgl.opengl.GL11.glFinish();
                long now = System.nanoTime();
                if (timing >= 0) {
                    took.get(timing).add(now - begun);
                }
                longest = last == 0 ? 0 : Math.max(longest, now - last);
                last = now;
                frames++;
            }
        }

        /** In ms. One slow frame here and there says nothing about the sky. */
        private static double median(List<Long> l) {
            java.util.Collections.sort(l);
            return l.get(l.size() / 2) / 1e6;
        }

        private static void weather(Minecraft mc, final boolean rain) {
            final WorldServer ws = mc.getIntegratedServer().worldServerForDimension(0);
            mc.getIntegratedServer().addScheduledTask(new Runnable() {
                public void run() {
                    ws.getWorldInfo().setCleanWeatherTime(rain ? 0 : 100000);
                    ws.getWorldInfo().setRainTime(100000);
                    ws.getWorldInfo().setRaining(rain);
                }
            });
        }

        private void put(Sky s) {
            look.sky = s;
            look.use();
        }

        private static void face(Minecraft mc, int from, int up) {
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = from + 180;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = -up;
        }

        private static int middle(Minecraft mc) {
            java.nio.ByteBuffer b = org.lwjgl.BufferUtils.createByteBuffer(4);
            mc.getFramebuffer().bindFramebuffer(false);
            org.lwjgl.opengl.GL11.glReadPixels(mc.displayWidth / 2, mc.displayHeight / 2, 1, 1, org.lwjgl.opengl.GL11.GL_RGBA,
                    org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, b);
            mc.getFramebuffer().unbindFramebuffer();
            return SkyLook.rgb(b.get(0) & 255, b.get(1) & 255, b.get(2) & 255);
        }

        /** 400 places on the screen. */
        private static int[] grid(Minecraft mc) {
            int[] all = new int[400];
            java.nio.ByteBuffer b = org.lwjgl.BufferUtils.createByteBuffer(4);
            mc.getFramebuffer().bindFramebuffer(false);
            for (int i = 0; i < 400; i++) {
                b.clear();
                org.lwjgl.opengl.GL11.glReadPixels(mc.displayWidth * (i % 20) / 20 + 5, mc.displayHeight * (i / 20) / 20 + 5, 1, 1,
                        org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, b);
                all[i] = SkyLook.rgb(b.get(0) & 255, b.get(1) & 255, b.get(2) & 255);
            }
            mc.getFramebuffer().unbindFramebuffer();
            return all;
        }

        private static void shot(Minecraft mc, String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "himmel-" + name + (StudioAddon.open == null ? "-alene" : "") + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        private void next(int t) {
            part++;
            start = t;
        }

        String tick(Minecraft mc, int t) {
            int n = t - start;
            if (part == 0) { // every kind, in every direction
                if (n % 4 == 1) {
                    if (at == skies.size() * WAYS.length) {
                        next(t);
                        return null;
                    }
                    put(skies.get(at / WAYS.length));
                    face(mc, WAYS[at % WAYS.length][0], WAYS[at % WAYS.length][1]);
                    frames = 0;
                } else if (n % 4 == 0 && n > 0) {
                    if (frames < 3) { // it was busy, and nobody has seen that way yet
                        start += 4;
                        return null;
                    }
                    int[] way = WAYS[at % WAYS.length];
                    double y = Math.toRadians(way[0]), p = Math.toRadians(way[1]);
                    if (SkyGl.look == null || mc.theWorld.provider.getSkyRenderer() == null) {
                        return "FAIL  our sky is not there";
                    }
                    int want = SkyGl.look.at(Math.sin(y) * Math.cos(p), Math.sin(p), -Math.cos(y) * Math.cos(p)), is = middle(mc), off = 0;
                    for (int s = 0; s < 24; s += 8) {
                        off = Math.max(off, Math.abs((want >> s & 255) - (is >> s & 255)));
                    }
                    worst = Math.max(worst, off);
                    measured++;
                    if (off > 14 && wrong == null) {
                        wrong = names.get(at / WAYS.length) + " at " + way[0] + "/" + way[1] + " is " + Integer.toHexString(is) + ", the Studio says "
                                + Integer.toHexString(want);
                    }
                    if (at % WAYS.length == 0) {
                        shot(mc, names.get(at / WAYS.length));
                    }
                    at++;
                }
            } else if (part == 1) { // rain and time: only while it is drawn
                if (n == 1) {
                    weather(mc, true);
                    put(Sky.PLAIN);
                    face(mc, 270, 20);
                } else if (n == 130) {
                    if (rainSeen < 0.9f) {
                        return "FAIL  it does not rain in the test: " + rainSeen;
                    }
                    shot(mc, "regn");
                    put(Sky.PLAIN.with(Sky.N.DRY, 1).with(Sky.N.TIME, 3).with(Sky.N.CLOUDS, 60).with(Sky.Colour.CLOUDS, 0xFFB090).with(Sky.N.SUN, 200));
                } else if (n == 140) {
                    long now = mc.theWorld.getWorldTime() % 24000;
                    if (rainSeen != 0f || timeSeen != 12700) {
                        return "FAIL  drawn with rain " + rainSeen + " at " + timeSeen;
                    }
                    if (mc.theWorld.getRainStrength(1f) < 0.9f || Math.abs(now - 6000) > 200) {
                        return "FAIL  the bots see it: rain " + mc.theWorld.getRainStrength(1f) + " at " + now;
                    }
                    shot(mc, "aften");
                    put(Sky.PLAIN.with(Sky.N.DRY, 1).with(Sky.N.TIME, 4).with(Sky.N.STARS, 200).with(Sky.N.MOON, 200));
                    face(mc, 270, 60);
                } else if (n == 146) {
                    shot(mc, "nat");
                    put(Sky.PLAIN.with(Sky.N.DRY, 1).with(Sky.N.TIME, 2).with(Sky.N.CLOUDS, 0));
                } else if (n == 150) {
                    bare = grid(mc);
                    put(Sky.PLAIN.with(Sky.N.DRY, 1).with(Sky.N.TIME, 2).with(Sky.Slot.CLOUDS, photo(256, 256, 0)).with(Sky.N.HEIGHT, 110)); // one without holes in it
                } else if (n == 154) {
                    shot(mc, "egne-skyer");
                    int[] with = grid(mc);
                    for (int i = 0; i < with.length; i++) {
                        int most = 0;
                        for (int s = 0; s < 24; s += 8) {
                            most = Math.max(most, Math.abs((with[i] >> s & 255) - (bare[i] >> s & 255)));
                        }
                        covered += most > 12 ? 1 : 0;
                    }
                    if (covered < 300) {
                        return "FAIL  no clouds of our own: " + covered + " of " + with.length;
                    }
                    put(Sky.PLAIN.with(Sky.N.DRY, 1).with(Sky.N.TIME, 2).with(Sky.Colour.CLOUDS, 0xFF80A0).with(Sky.N.HEIGHT, 110));
                } else if (n == 158) {
                    shot(mc, "skyer");
                    put(Sky.PLAIN.with(Sky.N.DRY, 1).with(Sky.N.FOG, 30).with(Sky.Colour.FOG, 0xC08060));
                    face(mc, 270, -40);
                } else if (n == 160) {
                    shot(mc, "taage");
                    weather(mc, false);
                    ThemeStore.use(ThemeStore.STANDARD);
                    longest = 0;
                    put(unseen); // so it has to go to the graphics card first
                } else if (n == 164) {
                    slowest = longest;
                    ThemeStore.use(ThemeStore.STANDARD);
                } else if (n == 168 && (mc.theWorld.provider.getSkyRenderer() != null || mc.theWorld.provider.getCloudRenderer() != null)) {
                    return "FAIL  the game does not have its own sky back";
                } else if (n == 270) {
                    next(t);
                }
            } else { // on and off by turns
                int turn = (n - 1) / 5, in = (n - 1) % 5, on = turn % 6; // the game's own, and every kind
                if (turn == 192) { // often, so a computer that gets slower on the way is as slow for all of them
                    double off = median(took.get(0)), loss = 0, more = 0;
                    StringBuilder each = new StringBuilder();
                    for (int i = 1; i < 6; i++) {
                        double with = median(took.get(i));
                        loss = Math.max(loss, 100 * (1 - off / with));
                        more = Math.max(more, with - off);
                        each.append(String.format(java.util.Locale.ROOT, ", %s %.2f", names.get(i - 1), with));
                    }
                    int error = org.lwjgl.opengl.GL11.glGetError();
                    // There is next to nothing else to draw here, so in % it looks like more than it is:
                    // 0.15 ms is under 2% where there are 120 frames a second.
                    String all = String.format(java.util.Locale.ROOT, "%d directions, at most %d of 255 from the Studio, ms for a frame: without %.2f%s, at most %.1f%% lost, longest frame when put on %d ms",
                            measured, worst, off, each, loss, slowest / 1000000);
                    return wrong != null ? "FAIL  " + wrong + "; " + all : error != 0 ? "FAIL  GL error " + error : more > 0.15 ? "FAIL  " + all : "PASS  " + all;
                }
                if (in == 0) {
                    face(mc, 270, 20);
                    if (on > 0) { // with the sun and the clouds the game has too
                        put(skies.get(on - 1).with(Sky.N.SUN, 100).with(Sky.N.MOON, 100).with(Sky.N.STARS, 100).with(Sky.N.CLOUDS, 100));
                    } else {
                        ThemeStore.use(ThemeStore.STANDARD);
                    }
                } else if (in == 1) {
                    timing = on;
                } else if (in == 4) {
                    timing = -1;
                }
            }
            return null;
        }
    }

    /**
     * What a theme has in place of the game's own pictures, seen on the screen of
     * the real game: blocks, the bar at the bottom, the crosshair, windows, the
     * hand, armour, one's own skin and the first screen. After each of them the
     * game's own has to be back as it was.
     */
    public static final class OwnGame extends Scenario {
        private interface Look {
            /** Null when it is right. */
            String wrong();
        }

        private static final int RED = 0xFFE01010, GREEN = 0xFF10E010;
        private final List<String> names = new ArrayList<String>();
        private final List<Runnable> acts = new ArrayList<Runnable>();
        private final List<Look> looks = new ArrayList<Look>();
        private final List<Integer> waits = new ArrayList<Integer>();
        private final Theme look = new Theme("Spil-test");
        private final List<List<Long>> took = java.util.Arrays.<List<Long>>asList(new ArrayList<Long>(), new ArrayList<Long>());
        private Minecraft mc;
        private String was;
        private int limit, view, at = -1, began, frames, timing = -1, first, loaded, seenRed, seenBlue;
        private boolean hidden, skins, motion;
        private long begun;
        private int[] bare, bareDown, hud, still;
        private int w, h;
        private Game full = Game.PLAIN;

        String name() {
            return "full: own game";
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 38, 90, -692, 54, 99, -676, air());
            fill(ws, 38, 90, -692, 54, 90, -676, Blocks.grass.getDefaultState());
            fill(ws, 38, 91, -689, 54, 97, -689, stone());
            place(mp, 45.5, 91, -686.5, false);
        }

        private static String plain(int argb, int side) {
            int[] a = new int[side * side];
            java.util.Arrays.fill(a, argb);
            return Pictures.add(new Film(new Img[] {new Img(side, side, a, false)}, 1000));
        }

        private void step(String name, int wait, Runnable act, Look check) {
            names.add(name);
            waits.add(wait);
            acts.add(act);
            looks.add(check);
        }

        private void put(Game g) {
            look.game = g;
            look.use();
        }

        private void face(float yaw, float pitch) {
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = yaw;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = pitch;
        }

        private void shot(String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "spil-" + name + (StudioAddon.open == null ? "-alene" : "") + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        /** All of the screen, the top first. */
        private int[] screen() {
            w = mc.displayWidth;
            h = mc.displayHeight;
            java.nio.ByteBuffer b = org.lwjgl.BufferUtils.createByteBuffer(w * h * 4);
            mc.getFramebuffer().bindFramebuffer(false);
            org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL11.GL_PACK_ALIGNMENT, 1);
            org.lwjgl.opengl.GL11.glReadPixels(0, 0, w, h, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, b);
            mc.getFramebuffer().unbindFramebuffer();
            int[] a = new int[w * h];
            for (int i = 0; i < a.length; i++) {
                int from = ((h - 1 - i / w) * w + i % w) * 4;
                a[i] = SkyLook.rgb(b.get(from) & 255, b.get(from + 1) & 255, b.get(from + 2) & 255);
            }
            return a;
        }

        /** @param x and y as the game counts on the screen */
        private int pixel(int[] a, double x, double y) {
            int f = new net.minecraft.client.gui.ScaledResolution(mc).getScaleFactor();
            return a[(int) (y * f) * w + (int) (x * f)];
        }

        private int wide() {
            return new net.minecraft.client.gui.ScaledResolution(mc).getScaledWidth();
        }

        private int high() {
            return new net.minecraft.client.gui.ScaledResolution(mc).getScaledHeight();
        }

        private static int c(int p, int shift) {
            return p >> shift & 255;
        }

        private static boolean red(int p) {
            return c(p, 16) > 60 && c(p, 8) * 3 < c(p, 16) && c(p, 0) * 3 < c(p, 16);
        }

        private static boolean blue(int p) {
            return c(p, 0) > 60 && c(p, 16) * 3 < c(p, 0) && c(p, 8) * 3 < c(p, 0);
        }

        private static boolean green(int p) {
            return c(p, 8) > 60 && c(p, 16) * 3 < c(p, 8) && c(p, 0) * 3 < c(p, 8);
        }

        private static String must(boolean ok, String what, int p) {
            return ok ? null : what + " is " + Integer.toHexString(p);
        }

        private static int off(int[] a, int[] b) {
            int n = 0;
            for (int i = 0; i < a.length; i++) {
                n += Math.abs(c(a[i], 16) - c(b[i], 16)) > 16 || Math.abs(c(a[i], 8) - c(b[i], 8)) > 16 || Math.abs(c(a[i], 0) - c(b[i], 0)) > 16 ? 1 : 0;
            }
            return n;
        }

        private String same(int[] before, int most) {
            int n = off(before, screen());
            return n <= most ? null : n + " pixels are not as they were";
        }

        private net.minecraft.client.renderer.texture.TextureAtlasSprite sprite(String s) {
            return mc.getTextureMapBlocks().getAtlasSprite("minecraft:" + s);
        }

        private void worn(ItemStack helmet) {
            mc.thePlayer.inventory.armorInventory[3] = helmet;
        }

        void begin(final Minecraft game) {
            mc = game;
            was = ThemeStore.current();
            first = sprite("blocks/stone").getIconWidth();
            limit = mc.gameSettings.limitFramerate;
            view = mc.gameSettings.thirdPersonView;
            hidden = mc.gameSettings.hideGUI;
            skins = MassiveOsFreakyAddons.config.armorSkinsEnabled;
            motion = MassiveOsFreakyAddons.config.hubMotion;
            MassiveOsFreakyAddons.config.hubMotion = true;
            MassiveOsFreakyAddons.config.armorSkinsEnabled = true;
            mc.gameSettings.limitFramerate = 260;
            mc.gameSettings.hideGUI = true;
            ThemeStore.use(ThemeStore.STANDARD);
            MinecraftForge.EVENT_BUS.register(this);
            final String red = plain(RED, 64), green = plain(GREEN, 15), blue = plain(0xFF1010E0, 64);

            step("as it is", 20, () -> {
                put(Game.PLAIN);
                face(180, 0);
            }, () -> {
                bare = screen();
                int p = bare[h / 2 * w + w / 2];
                return must(!blue(p), "stone before anything", p);
            });
            step("stone, at once", 6, () -> put(Game.PLAIN.image("blocks/stone", blue)), () -> {
                int p = screen()[h / 2 * w + w / 2];
                shot("blok");
                return !blue(p) ? must(false, "stone", p) : BlocksGl.coarse() != (first < 64 ? 1 : 0) ? "coarse is " + BlocksGl.coarse() : null;
            });
            step("stone, sharp", 20, () -> {
                long t = System.nanoTime();
                BlocksGl.sharpen();
                loaded = (int) ((System.nanoTime() - t) / 1000000);
            }, () -> {
                int p = screen()[h / 2 * w + w / 2];
                return !blue(p) ? must(false, "stone after Anvend", p) : BlocksGl.coarse() != 0 || sprite("blocks/stone").getIconWidth() != 64
                        ? "not sharp: " + BlocksGl.coarse() + ", " + sprite("blocks/stone").getIconWidth() : null;
            });
            step("stone back", 6, () -> put(Game.PLAIN), () -> same(bare, w * h / 100));
            step("a film on stone", 6, () -> put(Game.PLAIN.image("blocks/stone", Pictures.add(new Film(new Img[] {
                    new Img(16, 16, filled(RED), false), new Img(16, 16, filled(0xFF1010E0), false)}, 100)))), () -> null);
            step("it moves", 30, () -> { }, () -> seenRed > 3 && seenBlue > 3 ? null : "red " + seenRed + ", blue " + seenBlue);
            step("grass", 12, () -> {
                put(Game.PLAIN);
                face(180, 90);
            }, () -> {
                bareDown = screen();
                int p = bareDown[h / 2 * w + w / 2];
                return must(c(p, 8) > c(p, 16) && c(p, 8) > c(p, 0), "the grass of the game", p);
            });
            step("own grass", 25, () -> put(Game.PLAIN.image("blocks/grass_top", red)), () -> {
                int p = screen()[h / 2 * w + w / 2];
                shot("graes");
                return must(red(p), "own grass", p);
            });
            step("grass back", 25, () -> put(Game.PLAIN), () -> same(bareDown, w * h / 100));
            step("water", 4, () -> {
                still = sprite("blocks/water_still").getFrameTextureData(3)[0].clone();
                put(Game.PLAIN.image("blocks/water_still", red));
            }, () -> {
                int p = sprite("blocks/water_still").getFrameTextureData(3)[0][5];
                return must(c(p, 16) > 150 && c(p, 0) < 60, "water", p);
            });
            step("water back", 4, () -> put(Game.PLAIN), () -> java.util.Arrays.equals(still, sprite("blocks/water_still").getFrameTextureData(3)[0]) ? null : "the water is not back");

            step("the screen as it is", 20, () -> {
                mc.gameSettings.hideGUI = false;
                face(180, 0);
            }, () -> {
                hud = screen();
                return null;
            });
            step("bar, hearts, crosshair", 6, () -> put(Game.PLAIN.image(Game.Slot.HOTBAR.key, red).tint(Game.Slot.HEART.key, 0x2060FF).image(Game.Slot.CROSSHAIR.key, green)), () -> {
                int[] a = screen();
                shot("skaerm");
                int bar = pixel(a, wide() / 2 - 91 + 111, high() - 11), heart = pixel(a, wide() / 2 - 91 + 4.5, high() - 39 + 5.5), mid = a[h / 2 * w + w / 2];
                return !red(bar) ? must(false, "the bar", bar) : !green(mid) ? must(false, "the crosshair", mid)
                        : must(c(heart, 0) > 120 && c(heart, 0) > c(heart, 16) * 2, "a heart", heart);
            });
            step("the screen back", 6, () -> put(Game.PLAIN), () -> same(hud, w * h / 200));
            step("outline", 6, () -> {
                look.game = Game.PLAIN;
                look.set(ThemeKey.AIMED_BLOCK, 0x00FF00);
                look.use();
            }, () -> {
                int n = 0;
                for (int p : screen()) {
                    n += green(p) ? 1 : 0;
                }
                shot("streg");
                return n > 200 ? null : "only " + n + " green pixels round the block";
            });
            step("hand", 6, () -> {
                look.reset(ThemeKey.AIMED_BLOCK);
                put(Game.PLAIN.with(Game.N.HAND_Y, 40).with(Game.N.HAND_X, -30).with(Game.N.HAND_SIZE, 150).with(Game.N.SWING, 50));
                mc.thePlayer.swingItem();
            }, () -> {
                int n = off(hud, screen());
                shot("haand");
                return !(mc.entityRenderer.itemRenderer instanceof HandGl) || !(mc.getItemRenderer() instanceof HandGl) ? "not our hand"
                        : n > w * h / 100 ? null : "the hand is where it was: " + n;
            });
            step("hand back", 14, () -> put(Game.PLAIN), () -> same(hud, w * h / 200));
            step("no shine", 20, () -> {
                ItemStack s = new ItemStack(Items.diamond_sword);
                s.addEnchantment(net.minecraft.enchantment.Enchantment.sharpness, 5);
                mc.thePlayer.inventory.mainInventory[0] = s;
                put(Game.PLAIN.with(Game.N.GLINT, 0));
            }, () -> {
                still = screen();
                return null;
            });
            step("green shine", 6, () -> put(Game.PLAIN.glint(0x00FF00).with(Game.N.GLINT, 150)), () -> {
                int[] a = screen();
                long[] more = new long[3];
                int n = 0;
                for (int i = 0; i < a.length; i++) {
                    int g = c(a[i], 8) - c(still[i], 8);
                    if (g > 6) {
                        n++;
                        for (int k = 0; k < 3; k++) {
                            more[k] += c(a[i], 16 - 8 * k) - c(still[i], 16 - 8 * k);
                        }
                    }
                }
                shot("gloed");
                return n > 300 && more[1] > 4 * Math.abs(more[0]) && more[1] > 4 * Math.abs(more[2]) ? null
                        : "the shine: " + n + " pixels, " + more[0] / Math.max(1, n) + "/" + more[1] / Math.max(1, n) + "/" + more[2] / Math.max(1, n);
            });

            step("skin", 10, () -> {
                mc.gameSettings.thirdPersonView = 1;
                mc.gameSettings.hideGUI = true;
                put(Game.PLAIN.image(Game.SKIN, blue).image(Game.CAPE, green));
            }, () -> {
                int p = screen()[h / 2 * w + w / 2];
                shot("skin");
                return must(blue(p), "own skin", p);
            });
            step("skin back", 10, () -> put(Game.PLAIN), () -> {
                int p = screen()[h / 2 * w + w / 2];
                net.minecraft.util.ResourceLocation at = mc.thePlayer.getLocationSkin();
                return at.getResourcePath().startsWith("theme/") || mc.thePlayer.getLocationCape() != null ? "still wearing " + at : must(!blue(p), "the skin", p);
            });
            step("armour", 60, () -> {
                worn(new ItemStack(Items.diamond_helmet));
                put(Game.PLAIN.image("worn/diamond-0-1", blue));
            }, () -> {
                int p = screen()[h / 2 * w + w / 2];
                shot("rustning");
                return must(blue(p), "a helmet", p);
            });
            step("armour, Protection 4", 60, () -> {
                ItemStack s = new ItemStack(Items.diamond_helmet);
                s.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 4);
                worn(s);
                put(Game.PLAIN.image("worn/diamond-4-1", blue).with(Game.N.GLINT, 0));
            }, () -> {
                int p = screen()[h / 2 * w + w / 2];
                return must(blue(p), "a helmet with Protection 4", p);
            });
            step("armour back", 10, () -> put(Game.PLAIN), () -> {
                int p = screen()[h / 2 * w + w / 2];
                worn(null);
                mc.gameSettings.thirdPersonView = 0;
                return must(!blue(p), "the helmet", p);
            });

            step("the bag", 6, () -> {
                mc.gameSettings.hideGUI = false;
                put(Game.PLAIN.image(Game.Slot.WINDOWS.key, red).with(Game.N.PALE, 0));
                mc.displayGuiScreen(new net.minecraft.client.gui.inventory.GuiInventory(mc.thePlayer));
            }, () -> {
                int p = pixel(screen(), (wide() - 176) / 2 + 4, (high() - 166) / 2 + 80);
                shot("taske");
                return must(red(p), "the bag", p);
            });
            step("the bag back", 6, () -> put(Game.PLAIN), () -> {
                int p = pixel(screen(), (wide() - 176) / 2 + 4, (high() - 166) / 2 + 80);
                return must(Math.abs(c(p, 16) - c(p, 0)) < 12, "the bag of the game", p);
            });
            step("a menu", 6, () -> {
                put(Game.PLAIN.image(Game.Slot.BEHIND.key, red).image(Game.Slot.BUTTON.key, plain(GREEN, 64)));
                mc.displayGuiScreen(new Dirt());
            }, () -> {
                int[] a = screen();
                int p = pixel(a, 5, 5), b = pixel(a, 40, 50);
                shot("menu");
                return c(p, 16) < 30 || c(p, 8) > 15 ? must(false, "behind the menu", p) : must(green(b), "a button", b);
            });
            step("the first screen", 6, () -> {
                put(Game.PLAIN.image(Game.Slot.MENU.key, red).image(Game.Slot.LOGO.key, plain(GREEN, 64)));
                mc.displayGuiScreen(new GuiMainMenu());
            }, () -> {
                int[] a = screen();
                int p = pixel(a, 5, high() / 2), l = pixel(a, wide() / 2, 16 + high() / 8);
                shot("forside");
                return !red(p) ? must(false, "the first screen", p) : must(green(l), "the logo", l);
            });
            step("the first screen back", 6, () -> put(Game.PLAIN), () -> {
                int p = pixel(screen(), 5, high() / 2);
                return must(!red(p), "the first screen of the game", p);
            });
            if (StudioAddon.open != null) {
                step("point at a block", 6, () -> WithStudio.point(mc), () -> WithStudio.pointed(mc));
                step("search", 4, () -> mc.displayGuiScreen(null), () -> WithStudio.found());
            }
            full = Game.PLAIN.image("blocks/stone", red).image("blocks/grass_top", red).image("blocks/dirt", Pictures.add(new Film(new Img[] {
                    new Img(16, 16, filled(RED), false), new Img(16, 16, filled(GREEN), false)}, 50))).image(Game.Slot.HOTBAR.key, red)
                    .image(Game.Slot.CROSSHAIR.key, green).with(Game.N.HAND_SIZE, 120).glint(0xFF8000).image(Game.SKIN, red);
        }

        /** On its own, since none of what it names is there without the addon. */
        private static final class WithStudio {
            static void point(Minecraft mc) {
                mc.displayGuiScreen(new GuiStudio.Pointing(l -> { }));
            }

            static String pointed(Minecraft mc) {
                List<String> l = GameThings.at(mc.displayWidth / 2, mc.displayHeight / 2), up = GameThings.at(mc.displayWidth / 2, mc.displayHeight - 2),
                        down = GameThings.at(mc.displayWidth / 2, 1);
                return l.equals(java.util.Arrays.asList("blocks/stone")) && up.equals(l) && !down.isEmpty() ? null : "pointed at " + l + ", " + up + ", " + down;
            }

            static String found() {
                int all = GameThings.textures("").size(), oak = GameThings.textures("oak").size();
                boolean stone = false;
                for (StudioUi.Thing t : GameThings.textures("stone")) {
                    stone |= t.key.equals("blocks/stone");
                }
                return all > 40 && oak > 5 && stone ? null : "found " + all + ", " + oak + ", " + stone;
            }
        }

        private static int[] filled(int argb) {
            int[] a = new int[256];
            java.util.Arrays.fill(a, argb);
            return a;
        }

        private static final class Dirt extends net.minecraft.client.gui.GuiScreen {
            public void initGui() {
                buttonList.add(new net.minecraft.client.gui.GuiButton(1, 20, 40, 200, 20, ""));
            }

            public void drawScreen(int x, int y, float pt) {
                drawBackground(0);
                super.drawScreen(x, y, pt);
            }
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.displayGuiScreen(null);
            mc.gameSettings.limitFramerate = limit;
            mc.gameSettings.thirdPersonView = view;
            mc.gameSettings.hideGUI = hidden;
            MassiveOsFreakyAddons.config.armorSkinsEnabled = skins;
            MassiveOsFreakyAddons.config.hubMotion = motion;
            mc.thePlayer.inventory.armorInventory[3] = null;
            ThemeStore.use(was);
        }

        int timeout() {
            return 1600;
        }

        @SubscribeEvent
        public void frame(TickEvent.RenderTickEvent e) {
            if (e.phase == TickEvent.Phase.START) {
                begun = System.nanoTime();
                return;
            }
            frames++;
            if (timing >= 0) {
                org.lwjgl.opengl.GL11.glFinish();
                took.get(timing).add(System.nanoTime() - begun);
            }
            if (at >= 0 && at < names.size() && names.get(at).equals("it moves")) {
                int p = screen()[h / 2 * w + w / 2];
                seenRed += red(p) ? 1 : 0;
                seenBlue += blue(p) ? 1 : 0;
            }
        }

        String tick(Minecraft mc, int t) {
            if (at < names.size()) {
                if (at >= 0 && (t - began < waits.get(at) || frames < 4)) {
                    return null;
                }
                if (at >= 0) {
                    String wrong = looks.get(at).wrong();
                    if (wrong != null) {
                        shot("fejl");
                        return "FAIL  " + names.get(at) + ": " + wrong;
                    }
                }
                at++;
                began = t;
                frames = 0;
                if (at < names.size()) {
                    acts.get(at).run();
                } else {
                    face(180, 0);
                }
                return null;
            }
            int n = t - began, on = n / 5 % 2, in = n % 5;
            if (n == 400) {
                java.util.Collections.sort(took.get(0));
                java.util.Collections.sort(took.get(1));
                double off = took.get(0).get(took.get(0).size() / 2) / 1e6, with = took.get(1).get(took.get(1).size() / 2) / 1e6;
                int error = org.lwjgl.opengl.GL11.glGetError();
                String all = String.format(java.util.Locale.ROOT, "%d looks, stone was %d wide from the start, Anvend took %d ms, ms for a frame: without %.2f, with %.2f", names.size(), first, loaded, off, with);
                return error != 0 ? "FAIL  GL error " + error : with - off > 0.15 ? "FAIL  " + all : "PASS  " + all;
            }
            if (in == 0) {
                put(on == 1 ? full : Game.PLAIN);
            } else if (in == 2) {
                timing = on;
            } else if (in == 4) {
                timing = -1;
            }
            return null;
        }
    }

    /** The six to start from, each put on in the game: the menu, and then the screen. */
    public static final class OwnStart extends Scenario {
        private final List<String> made = new ArrayList<String>();
        private String was;
        private boolean risk;

        String name() {
            return "full: own start";
        }

        boolean opensScreens() {
            return true;
        }

        int timeout() {
            return 700;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 38, 90, -692, 54, 110, -676, air());
            fill(ws, 38, 90, -692, 54, 90, -676, stone());
            place(mp, 45.5, 91, -686.5, false);
        }

        void begin(Minecraft mc) {
            was = ThemeStore.current();
            risk = MassiveOsFreakyAddons.config.riskSeen;
            MassiveOsFreakyAddons.config.riskSeen = true;
        }

        void end(Minecraft mc) {
            super.end(mc);
            mc.displayGuiScreen(null);
            MassiveOsFreakyAddons.config.riskSeen = risk;
            ThemeStore.use(was);
            for (String id : made) {
                ThemeStore.remove(id);
            }
        }

        private static final class WithStudio {
            static int many() {
                return Presets.values().length;
            }

            static String make(int i) {
                Presets p = Presets.values()[i];
                ThemeStore.make(p.title(), p.theme());
                return p.name().toLowerCase(java.util.Locale.ROOT);
            }
        }

        private String name;

        String tick(Minecraft mc, int t) {
            if (StudioAddon.open == null) {
                return "PASS  they are in the Studio";
            }
            int i = (t - 1) / 60, in = (t - 1) % 60;
            if (i == WithStudio.many()) {
                int error = org.lwjgl.opengl.GL11.glGetError();
                return error != 0 ? "FAIL  GL error " + error : "PASS  " + i + " themes put on";
            }
            if (in == 0) {
                name = WithStudio.make(i);
                made.add(ThemeStore.current());
                mc.thePlayer.rotationPitch = -5;
                mc.displayGuiScreen(new GuiHub("Auto Mine"));
            } else if (in == 30) {
                shot(mc, "menu");
                mc.displayGuiScreen(null);
                Toasts.show("Auto Mine", "Slukket.");
            } else if (in == 55) {
                shot(mc, "spil");
            }
            return null;
        }

        private void shot(Minecraft mc, String what) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "start-" + name + "-" + what + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }
    }

    /** Clicks things in the game itself, and looks at what the Studio opens on. */
    public static final class OwnPoint extends Scenario {
        private String was;
        private boolean enabled, risk;

        String name() {
            return "full: own point";
        }

        boolean opensScreens() {
            return true;
        }

        int timeout() {
            return 600;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 38, 90, -692, 54, 110, -676, air());
            fill(ws, 38, 90, -692, 54, 90, -676, stone());
            place(mp, 45.5, 91, -686.5, false);
        }

        void begin(Minecraft mc) {
            was = ThemeStore.current();
            enabled = MassiveOsFreakyAddons.config.enabled;
            risk = MassiveOsFreakyAddons.config.riskSeen;
            MassiveOsFreakyAddons.config.enabled = MassiveOsFreakyAddons.config.riskSeen = true;
            ThemeStore.use(ThemeStore.STANDARD);
        }

        void end(Minecraft mc) {
            super.end(mc);
            mc.displayGuiScreen(null);
            MassiveOsFreakyAddons.config.enabled = enabled;
            MassiveOsFreakyAddons.config.riskSeen = risk;
            ThemeStore.use(was);
        }

        private static final class WithStudio {
            /** Clicks in the middle of this, and says what is wrong with where that led. */
            static String click(Minecraft mc, Part p) {
                for (int y = 0; y < mc.currentScreen.height; y++) {
                    for (int x = 0; x < mc.currentScreen.width; x++) {
                        PointMode.Target t = PointMode.drawn(x, y);
                        if (t != null && t.part == p) {
                            HudSpots.Spot s = p == Part.CELLE_TITLE ? HudSpots.at(x, y) : null;
                            return p == Part.CELLE_TITLE && (s == null || !s.name.equals("Celle Scanner")) ? "the box is not where it is drawn"
                                    : click(mc, x + t.at.w / 2, y + t.at.h / 2, p.surface, p, null);
                        }
                    }
                }
                return p + " is not there";
            }

            static String click(Minecraft mc, int x, int y, Surface on, Part p, String key) {
                try {
                    if (mc.currentScreen instanceof PointMode) {
                        ((PointMode) mc.currentScreen).mouseClicked(x, y, 0);
                    } else {
                        ((PointMode.Menu) mc.currentScreen).mouseClicked(x, y, 0);
                    }
                } catch (java.io.IOException e) {
                    return e.toString();
                }
                StudioUi ui = GuiStudio.ui();
                return !(mc.currentScreen instanceof GuiStudio) ? "nothing opened at " + x + ", " + y + " for " + on
                        : Sheet.watch != null ? "it still listens"
                        : ui.surface != on ? "on " + ui.surface + " and not " + on
                        : p != null && (ui.picked == null || ui.picked.part != p) ? "not on " + p
                        : key != null && !key.equals(on == Surface.BLOCKS ? ui.game.block : ui.game.slot.key) ? "not on " + key : null;
            }

            static void menu(Minecraft mc) {
                mc.displayGuiScreen(new PointMode.Menu());
            }
        }

        String tick(Minecraft mc, int t) {
            if (StudioAddon.open == null) {
                return StudioAddon.point == null ? "PASS  nothing to point with without the Studio" : "FAIL  half a Studio";
            }
            int step = (t - 1) / 20, in = (t - 1) % 20, w = mc.currentScreen == null ? 0 : mc.currentScreen.width, h = mc.currentScreen == null ? 0 : mc.currentScreen.height;
            String[] names = {"boble", "celle", "hjerte", "blok", "himmel", "menu", "valgt"};
            if (step == names.length) {
                int error = org.lwjgl.opengl.GL11.glGetError();
                return error != 0 ? "FAIL  GL error " + error : "PASS  a bubble, a box, a heart, a block, the sky and the menu";
            }
            if (in == 0) {
                mc.thePlayer.rotationPitch = step == 3 ? 50 : step == 4 ? -60 : 10;
                if (step == 5) {
                    GuiHub.ui().open("Udseende", null);
                    WithStudio.menu(mc);
                } else if (step < 5) {
                    StudioAddon.point.run();
                }
            } else if (in == 16) {
                net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "point-" + names[step] + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            } else if (in == 17) {
                String wrong = step == 0 ? WithStudio.click(mc, Part.BUBBLE_TITLE) : step == 1 ? WithStudio.click(mc, Part.CELLE_TITLE)
                        : step == 2 ? WithStudio.click(mc, w / 2 - 60, h - 35, Surface.PLAYING, null, "gui/heart")
                        : step == 3 ? WithStudio.click(mc, w / 2 + 30, h / 2 + 20, Surface.BLOCKS, null, "blocks/stone")
                        : step == 4 ? WithStudio.click(mc, w / 2 + 30, h / 2 + 20, Surface.SKY, null, null)
                        : step == 5 ? WithStudio.click(mc, Part.ROW_NAME) : null;
                if (wrong != null) {
                    return "FAIL  " + names[step] + ": " + wrong;
                }
            }
            return null;
        }
    }

    /** The small world, the sky and the block in the Studio while they are turned: what they look like, and how many pictures a second. */
    public static final class OwnView extends Scenario {
        private final StringBuilder said = new StringBuilder();
        private String was;
        private int limit, frames;
        private boolean motion, vsync, turning;
        private long began;
        private double worst;

        String name() {
            return "full: own view";
        }

        boolean opensScreens() {
            return true;
        }

        int timeout() {
            return 600;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 38, 90, -692, 54, 99, -676, air());
            fill(ws, 38, 90, -692, 54, 90, -676, stone());
            place(mp, 45.5, 91, -686.5, false);
        }

        void begin(Minecraft mc) {
            was = ThemeStore.current();
            limit = mc.gameSettings.limitFramerate;
            vsync = mc.gameSettings.enableVsync;
            motion = MassiveOsFreakyAddons.config.hubMotion;
            mc.gameSettings.limitFramerate = 260;
            mc.gameSettings.enableVsync = false;
            org.lwjgl.opengl.Display.setVSyncEnabled(false);
            MassiveOsFreakyAddons.config.hubMotion = true;
            ThemeStore.use(ThemeStore.STANDARD);
            MinecraftForge.EVENT_BUS.register(this);
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.displayGuiScreen(null);
            mc.gameSettings.limitFramerate = limit;
            mc.gameSettings.enableVsync = vsync;
            org.lwjgl.opengl.Display.setVSyncEnabled(vsync);
            MassiveOsFreakyAddons.config.hubMotion = motion;
            ThemeStore.use(was);
        }

        @SubscribeEvent
        public void frame(TickEvent.RenderTickEvent e) {
            if (e.phase == TickEvent.Phase.START && turning) {
                WithStudio.turn(3f);
                frames++;
            }
        }

        private static void shot(String name) {
            Minecraft mc = Minecraft.getMinecraft();
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "view-" + name + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        /** On its own, since none of what it names is there without the addon. */
        private static final class WithStudio {
            static void show(int page) {
                if (page == 0) {
                    GuiStudio.open();
                }
                GuiStudio.ui().pick(null);
                Surface s = page == 1 ? Surface.SKY : page == 2 ? Surface.BLOCKS : Surface.WORLD;
                GuiStudio.ui().go(s);
                if (page == 2) {
                    GuiStudio.ui().game.choose("blocks/furnace_front_off");
                }
                GuiStudio.ui().world.choose(page == 3 ? Mark.ROUTE_WALK : null);
            }

            static void turn(float much) {
                StudioUi ui = GuiStudio.ui();
                for (Turn t : new Turn[] {ui.world.turn, ui.sky.turn, ui.game.turn}) {
                    t.to(t.yaw + much, t.pitch);
                }
            }
        }

        private double alone(Minecraft mc) {
            mc.entityRenderer.setupOverlayRendering();
            long at = 0;
            for (int i = 0; i < 130; i++) {
                if (i == 30) {
                    org.lwjgl.opengl.GL11.glFinish();
                    at = System.nanoTime();
                }
                WithStudio.turn(1f);
                mc.currentScreen.drawScreen(0, 0, 1f);
            }
            org.lwjgl.opengl.GL11.glFinish();
            return (System.nanoTime() - at) / 1e8;
        }

        String tick(Minecraft mc, int t) {
            if (StudioAddon.open == null) {
                return "PASS  nothing to look at without the Studio";
            }
            String[] pages = {"verden", "himmel", "blok", "valgt"};
            int page = (t - 1) / 60, in = (t - 1) % 60;
            if (page == pages.length) {
                int error = org.lwjgl.opengl.GL11.glGetError();
                return error != 0 ? "FAIL  GL error " + error : worst > 8 ? "FAIL  slow: " + said : "PASS  " + mc.displayWidth + "x" + mc.displayHeight + said;
            }
            if (in == 0) {
                WithStudio.show(page);
            } else if (in == 14) {
                shot(pages[page]);
            } else if (in == 15) {
                double ms = alone(mc);
                worst = Math.max(worst, ms);
                said.append(String.format(java.util.Locale.ROOT, "  %s: %.2f ms", pages[page], ms));
            } else if (in == 18) {
                frames = 0;
                began = System.nanoTime();
                turning = true;
            } else if (in == 58) {
                turning = false;
                said.append(", ").append(Math.round(frames / ((System.nanoTime() - began) / 1e9))).append(" fps");
                shot(pages[page] + "-drejet");
            }
            return null;
        }
    }

    /**
     * The letters, the sounds and what falls, in the real game: each font in the
     * menu and on the screen, a sound of one's own that is really played, also
     * after the game has loaded its own again, and everything as it was afterwards.
     */
    public static final class OwnFeel extends Scenario {
        private final Theme look = new Theme("Feel-test");
        private final List<List<Long>> took = java.util.Arrays.<List<Long>>asList(new ArrayList<Long>(), new ArrayList<Long>());
        private final List<String> heard = new ArrayList<String>();
        private String was, sound, source, wrong;
        private int limit, timing = -1, w, h;
        private boolean motion, hidden, vsync, risk;
        private float volume, music;
        private long begun;
        private int[] menu, bare;
        private Feel full;

        String name() {
            return "full: own feel";
        }

        boolean opensScreens() {
            return true;
        }

        int timeout() {
            return 1400;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 38, 90, -692, 54, 99, -676, air());
            fill(ws, 38, 90, -692, 54, 97, -689, stone());
            fill(ws, 38, 90, -692, 54, 90, -676, stone());
            place(mp, 45.5, 91, -686.5, false);
        }

        private void put(Feel f) {
            look.feel = f;
            look.use();
        }

        private void need(boolean ok, String what) {
            if (!ok && wrong == null) {
                wrong = what;
            }
        }

        private void shot(String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc().mcDataDir, "feel-" + name + (StudioAddon.open == null ? "-alene" : "") + ".png",
                    mc().displayWidth, mc().displayHeight, mc().getFramebuffer());
        }

        private static Minecraft mc() {
            return Minecraft.getMinecraft();
        }

        private int[] screen() {
            w = mc().displayWidth;
            h = mc().displayHeight;
            java.nio.IntBuffer b = org.lwjgl.BufferUtils.createIntBuffer(w * h);
            mc().getFramebuffer().bindFramebuffer(false);
            org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL11.GL_PACK_ALIGNMENT, 1);
            org.lwjgl.opengl.GL11.glReadPixels(0, 0, w, h, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, b);
            mc().getFramebuffer().unbindFramebuffer();
            int[] a = new int[w * h];
            b.get(a);
            return a;
        }

        private static int off(int[] a, int[] b) {
            int n = 0;
            for (int i = 0; i < a.length; i++) {
                boolean far = false;
                for (int s = 0; s < 24; s += 8) {
                    far |= Math.abs((a[i] >> s & 255) - (b[i] >> s & 255)) > 16;
                }
                n += far ? 1 : 0;
            }
            return n;
        }

        private static byte[] file(String at) throws java.io.IOException {
            java.io.InputStream in = BotGameTest.class.getResourceAsStream(at);
            byte[] all = org.apache.commons.io.IOUtils.toByteArray(in);
            in.close();
            return all;
        }

        void begin(Minecraft mc) {
            was = ThemeStore.current();
            need(!was.equals("feel-start") || FontGl.own() != null && Feel.live.falls == Feel.Falls.SNOW, "the theme from the start is not on");
            limit = mc.gameSettings.limitFramerate;
            hidden = mc.gameSettings.hideGUI;
            motion = MassiveOsFreakyAddons.config.hubMotion;
            volume = mc.gameSettings.getSoundLevel(net.minecraft.client.audio.SoundCategory.MASTER);
            mc.gameSettings.limitFramerate = 260;
            vsync = mc.gameSettings.enableVsync;
            mc.gameSettings.enableVsync = false;
            org.lwjgl.opengl.Display.setVSyncEnabled(false);
            risk = MassiveOsFreakyAddons.config.riskSeen;
            MassiveOsFreakyAddons.config.riskSeen = true;
            MassiveOsFreakyAddons.config.hubMotion = true;
            ThemeStore.use(ThemeStore.STANDARD);
            if (volume <= 0f) {
                mc.gameSettings.setSoundLevel(net.minecraft.client.audio.SoundCategory.MASTER, 0.05f);
            }
            try {
                sound = Extras.add(Extras.Kind.SOUND, file("/lyd/kort.ogg"));
                full = Feel.PLAIN.with(Feel.Font.INTER).with(Feel.Falls.SNOW).with(Feel.N.ALWAYS, 1).with(Feel.Use.ALARM, new Feel.Sound(sound, 100, 100))
                        .with(Feel.Use.BUBBLE, new Feel.Sound("random.pop", 100, 100));
            } catch (Exception e) {
                need(false, "the sound: " + e);
            }
            MinecraftForge.EVENT_BUS.register(this);
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.displayGuiScreen(null);
            mc.gameSettings.limitFramerate = limit;
            mc.gameSettings.enableVsync = vsync;
            org.lwjgl.opengl.Display.setVSyncEnabled(vsync);
            MassiveOsFreakyAddons.config.riskSeen = risk;
            mc.gameSettings.hideGUI = hidden;
            MassiveOsFreakyAddons.config.hubMotion = motion;
            mc.gameSettings.setSoundLevel(net.minecraft.client.audio.SoundCategory.MASTER, volume);
            ThemeStore.use(was);
        }

        @SubscribeEvent
        public void played(net.minecraftforge.client.event.sound.PlaySoundSourceEvent e) {
            heard.add(e.name + " " + e.sound.getSoundLocation());
            if (e.sound.getSoundLocation().getResourcePath().startsWith("theme.")) {
                source = e.uuid;
            }
        }

        /** Whether the sound engine really is playing it, which it is not when it could not read the file. */
        private boolean playing() {
            try {
                for (java.lang.reflect.Field f : net.minecraft.client.audio.SoundHandler.class.getDeclaredFields()) {
                    if (f.getType() == net.minecraft.client.audio.SoundManager.class) {
                        f.setAccessible(true);
                        Object manager = f.get(mc().getSoundHandler());
                        for (java.lang.reflect.Field g : manager.getClass().getDeclaredFields()) {
                            if (paulscode.sound.SoundSystem.class.isAssignableFrom(g.getType())) {
                                g.setAccessible(true);
                                return source != null && ((paulscode.sound.SoundSystem) g.get(manager)).playing(source);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                need(false, "" + e);
            }
            return false;
        }

        @SubscribeEvent
        public void frame(TickEvent.RenderTickEvent e) {
            if (e.phase == TickEvent.Phase.START) {
                begun = System.nanoTime();
            } else if (timing >= 0) {
                org.lwjgl.opengl.GL11.glFinish();
                took.get(timing).add(System.nanoTime() - begun);
            }
        }

        private String cost;

        /** On its own, since none of what it names is there without the addon. */
        private static final class WithStudio {
            static void show(Surface s, Feel f) {
                GuiStudio.open();
                put(s, f);
            }

            static void put(Surface s, Feel f) {
                GuiStudio.ui().theme().feel = f;
                GuiStudio.ui().go(s);
            }
        }


        private double menu(Feel f) {
            put(f);
            mc().entityRenderer.setupOverlayRendering();
            long at = 0;
            for (int i = 0; i < 150; i++) {
                if (i == 50) {
                    org.lwjgl.opengl.GL11.glFinish();
                    at = System.nanoTime();
                }
                mc().currentScreen.drawScreen(0, 0, 1f);
            }
            org.lwjgl.opengl.GL11.glFinish();
            return (System.nanoTime() - at) / 1e8;
        }

        String tick(Minecraft mc, int t) {
            mc.thePlayer.rotationYaw = 180f;
            mc.thePlayer.rotationPitch = 0f;
            if (wrong != null) {
                shot("fejl");
                return "FAIL  " + wrong;
            }
            Feel.Font[] fonts = {Feel.Font.INTER, Feel.Font.RUBIK, Feel.Font.ARCADE};
            int each = 25;
            if (t == 1) {
                put(Feel.PLAIN);
                mc.displayGuiScreen(new GuiHub("Auto Mine"));
            } else if (t == 40) {
                menu = screen();
                shot("spillets");
                need(FontGl.own() == null && FontGl.now() == mc.fontRendererObj, "the game's own letters without a theme");
            }
            for (int i = 0; i < 3; i++) {
                if (t == 40 + i * each) {
                    put(Feel.PLAIN.with(fonts[i]));
                } else if (t == 40 + (i + 1) * each - 1) {
                    need(FontGl.own() != null, fonts[i] + " is not on");
                    int n = off(menu, screen());
                    need(n > w * h / 400, fonts[i] + " is not seen: " + n);
                    shot(fonts[i].id);
                }
            }
            int at = 40 + 3 * each;
            if (t == at) {
                put(Feel.PLAIN);
            } else if (t == at + 25) {
                int n = off(menu, screen());
                need(n < w * h / 400, "the menu is not as it was: " + n);
                put(Feel.PLAIN.with(Feel.Falls.SNOW).with(Feel.N.AMOUNT, 200));
            } else if (t == at + 35) {
                int n = off(menu, screen());
                need(n > 200, "no snow behind the menu: " + n);
                shot("sne");
                put(Feel.PLAIN.with(Feel.Style.SPRINGY).with(Feel.Open.GROW).with(Feel.Falls.PETALS).with(Feel.Font.RUBIK));
                mc.displayGuiScreen(new GuiHub("Auto Mine"));
            } else if (t == at + 60) {
                shot("blade");
                mc.displayGuiScreen(null);
                mc.gameSettings.hideGUI = false;
                put(Feel.PLAIN);
            } else if (t == at + 80) {
                bare = screen();
                put(Feel.PLAIN.with(Feel.Falls.RAIN));
            } else if (t == at + 85) {
                int n = off(bare, screen());
                need(n < w * h / 200, "it falls in the game, and nobody asked for that: " + n);
                put(Feel.PLAIN.with(Feel.Falls.RAIN).with(Feel.N.AMOUNT, 300).with(Feel.N.ALWAYS, 1));
            } else if (t == at + 92) {
                int n = off(bare, screen());
                need(n > 200, "no rain in the game: " + n);
                shot("regn");
                put(full);
                Toasts.show("\u00c6blegr\u00f8d", "R\u00f8dgr\u00f8d med fl\u00f8de p\u00e5 \u2714 \u00d8 \u00c5");
            } else if (t == at + 104) {
                shot("boble");
                need(heard.toString().contains("random.pop"), "the bubble is not heard: " + heard);
                heard.clear();
                MassiveOsFreakyAddons.playAlert(1f, 1f);
                need(heard.toString().contains("theme." + sound), "one's own alarm is not heard: " + heard);
            } else if (t == at + 106) {
                need(playing(), "the sound engine does not play it");
                mc.refreshResources();
                heard.clear();
                source = null;
            } else if (t == at + 130) {
                MassiveOsFreakyAddons.playAlert(1f, 1f);
                need(heard.toString().contains("theme." + sound), "not after the game has loaded again: " + heard);
            } else if (t == at + 132) {
                need(playing(), "the sound engine does not play it after the game has loaded again");
                heard.clear();
                put(Feel.PLAIN);
                MassiveOsFreakyAddons.playAlert(1f, 1f);
                need(heard.size() == 1 && !heard.toString().contains("theme."), "the alarm without a theme: " + heard);
                mc.displayGuiScreen(new GuiHub("Auto Mine"));
            }
            if (StudioAddon.open != null) {
                if (t == at + 136) {
                    ThemeStore.use(ThemeStore.STANDARD);
                    WithStudio.show(Surface.FONT, Feel.PLAIN.with(Feel.Font.INTER));
                } else if (t == at + 143) {
                    menu = screen();
                    shot("studio-skrift");
                    WithStudio.put(Surface.FONT, Feel.PLAIN.with(Feel.Font.ARCADE));
                } else if (t == at + 150) {
                    int n = off(menu, screen());
                    need(n > w * h / 400, "the Studio shows the same letters for both: " + n);
                    WithStudio.put(Surface.FALLS, Feel.PLAIN.with(Feel.Falls.STARS).with(Feel.Font.RUBIK));
                } else if (t == at + 157) {
                    shot("studio-falder");
                    WithStudio.put(Surface.FONT, Feel.PLAIN);
                    mc.displayGuiScreen(new GuiHub("Auto Mine"));
                    ThemeStore.use(ThemeStore.STANDARD);
                    need(ThemeStore.now().feel.isPlain() && FontGl.own() == null, "the Studio leaves its letters behind");
                }
            }
            if (t == at + 178) { // a frame cannot be quicker than the monitor, so what the menu itself takes is found by itself
                cost = String.format(java.util.Locale.ROOT, "the menu by itself: %.2f ms, with letters %.2f, with snow %.2f", menu(Feel.PLAIN), menu(Feel.PLAIN.with(Feel.Font.INTER)),
                        menu(Feel.PLAIN.with(Feel.Falls.SNOW)));
                put(Feel.PLAIN);
            }
            int n = t - at - 180, on = n / 5 % 2, in = n % 5;
            if (n < 0) {
                return null;
            }
            if (n == 400) {
                java.util.Collections.sort(took.get(0));
                java.util.Collections.sort(took.get(1));
                double off = took.get(0).get(took.get(0).size() / 2) / 1e6, with = took.get(1).get(took.get(1).size() / 2) / 1e6;
                int error = org.lwjgl.opengl.GL11.glGetError();
                String all = String.format(java.util.Locale.ROOT, "ms for a frame with the menu open: without %.2f, with letters and snow %.2f; ", off, with) + cost;
                return error != 0 ? "FAIL  GL error " + error : with - off > 1.5 ? "FAIL  " + all : "PASS  " + all;
            }
            if (in == 0) {
                put(on == 1 ? full : Feel.PLAIN);
            } else if (in == 2) {
                timing = on;
            } else if (in == 4) {
                timing = -1;
            }
            return null;
        }
    }

    /** The armour's own icons, heads and diamond blocks drawn large, and a message answered from its bubble. */
    private static final class ArmourItemsMessages extends Scenario {
        private boolean skins, big, toasts, messages;
        private int size;
        private String pack, wrong;
        private volatile String answered;
        private final Object ear = new Object() {
            @SubscribeEvent
            public void heard(net.minecraftforge.client.event.ClientChatReceivedEvent e) {
                if (e.message.getUnformattedText().contains("private message to yourself")) {
                    answered = e.message.getUnformattedText();
                }
            }
        };

        String name() {
            return "full: armour, big items, messages";
        }

        boolean opensScreens() {
            return true;
        }

        private static ItemStack armour(net.minecraft.item.Item item, int protection) {
            ItemStack s = new ItemStack(item);
            if (protection > 0) {
                s.addEnchantment(net.minecraft.enchantment.Enchantment.protection, protection);
            }
            return s;
        }

        /** Twenty eight pieces: the last one has to lie on the hotbar. */
        private static int slot(int i) {
            return i > 35 ? 4 : i;
        }

        private java.util.List<String> list;

        private static ItemStack sword(int sharp, int fire, String name) {
            ItemStack s = new ItemStack(Items.diamond_sword);
            s.addEnchantment(net.minecraft.enchantment.Enchantment.sharpness, sharp);
            if (fire > 0) {
                s.addEnchantment(net.minecraft.enchantment.Enchantment.fireAspect, fire);
            }
            if (name != null) {
                s.setStackDisplayName("\u00a7c" + name);
            }
            return s;
        }

        /** The list itself, without a window. */
        private void lists() {
            ItemStack good = sword(5, 2, "Dragen"), poor = sword(1, 0, null), plain = new ItemStack(Items.diamond_sword);
            String e = BigList.exact(good);
            need("minecraft:diamond_sword|fire_aspect=2,sharpness=5|Dragen".equals(e), "the sword is written as " + e);
            need(BigList.matches(e, good) && !BigList.matches(e, poor) && !BigList.matches(e, plain)
                    && !BigList.matches(e, sword(5, 2, null)), "the wrong swords are on the list");
            need(ItemStack.areItemStackTagsEqual(BigList.stackOf(e), BigList.stackOf(BigList.exact(BigList.stackOf(e)))), "an entry does not survive");
            need(BigList.matches("minecraft:diamond_sword|sharpness=5", good) && !BigList.matches("minecraft:diamond_sword|sharpness=5", poor), "typed sword");
            ItemStack lore = new ItemStack(Items.iron_sword);
            net.minecraft.nbt.NBTTagCompound d = new net.minecraft.nbt.NBTTagCompound();
            net.minecraft.nbt.NBTTagList l = new net.minecraft.nbt.NBTTagList();
            l.appendTag(new net.minecraft.nbt.NBTTagString("\u00a77Sharpness IV, K\u00f8bt af: Muni_Jr"));
            d.setTag("Lore", l);
            lore.setTagInfo("display", d);
            need("minecraft:iron_sword|sharpness=4".equals(BigList.exact(lore)), "lore is read as " + BigList.exact(lore));
            String any = "minecraft:diamond_sword|any=1";
            need(BigList.matches(any, poor) && BigList.matches(any, good) && !BigList.matches(any, plain)
                    && BigList.stackOf(any).isItemEnchanted(), "any enchantment");
            CelleConfig c = MassiveOsFreakyAddons.config;
            boolean on = c.bigItemsEnabled;
            c.bigItemsEnabled = true;
            need(BigItems.big(armour(Items.diamond_chestplate, 1)) && !BigItems.big(armour(Items.diamond_chestplate, 0)) && BigItems.big(good) && BigItems.big(poor)
                    && BigItems.big(lore) && !BigItems.big(plain), "which are large");
            c.bigItemsSwords = false;
            c.bigItemsList.add(e);
            need(BigItems.big(good) && !BigItems.big(poor), "the list makes the wrong ones large");
            c.bigItemsList.clear();
            c.bigItemsSwords = true;
            c.bigItemsEnabled = on;
        }

        private static Object of(Object g, String name, Object... with) throws Exception {
            for (java.lang.reflect.Method m : GuiBigItems.class.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == with.length) {
                    m.setAccessible(true);
                    return m.invoke(g, with);
                }
            }
            throw new NoSuchMethodException(name);
        }

        private static void click(Minecraft mc, int x, int y) throws Exception {
            of(mc.currentScreen, "mouseClicked", x, y, 0);
        }

        private static void cell(Minecraft mc, int i) throws Exception {
            Object g = mc.currentScreen;
            click(mc, (Integer) of(g, "left") + i % 9 * 20 + 10, (Integer) of(g, "gridTop") + i / 9 * 20 + 10);
        }

        /** The two buttons below: 0 the left, 1 the right. */
        private static void press(Minecraft mc, int which) throws Exception {
            Object g = mc.currentScreen;
            click(mc, (Integer) of(g, "side") + 10 + which * 70, (Integer) of(g, "bottom") - 9);
        }

        private static void line(Minecraft mc, int i, boolean setting) throws Exception {
            Object g = mc.currentScreen;
            click(mc, (Integer) of(g, "side") + 122, (Integer) of(g, "sideTop") + (setting ? 20 : 0) + i * 15 + 7);
        }

        private static void type(Minecraft mc, String s) throws Exception {
            for (char ch : s.toCharArray()) {
                of(mc.currentScreen, "keyTyped", ch, 0);
            }
        }

        private static int count(Minecraft mc, String list) throws Exception {
            java.lang.reflect.Field f = GuiBigItems.class.getDeclaredField(list);
            f.setAccessible(true);
            return ((java.util.List<?>) f.get(mc.currentScreen)).size();
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 60);
            place(mp, 45.5, 61, -695.5, false);
            net.minecraft.item.Item[] iron = {Items.iron_helmet, Items.iron_chestplate, Items.iron_leggings, Items.iron_boots};
            net.minecraft.item.Item[] diamond = {Items.diamond_helmet, Items.diamond_chestplate, Items.diamond_leggings, Items.diamond_boots};
            for (int i = 0; i < 4; i++) {
                for (int p = 2; p <= 4; p++) {
                    mp.inventory.mainInventory[slot(9 + (p - 2) + i * 7)] = armour(iron[i], p);
                }
                for (int p = 1; p <= 4; p++) {
                    mp.inventory.mainInventory[slot(12 + (p - 1) + i * 7)] = armour(diamond[i], p);
                }
                mp.inventory.armorInventory[3 - i] = armour(diamond[i], 4);
            }
            mp.inventory.armorInventory[3] = armour(Items.golden_helmet, 4);
            mp.inventory.mainInventory[1] = armour(Items.golden_helmet, 4);
            mp.inventory.mainInventory[2] = armour(Items.golden_helmet, 0);
            mp.inventory.mainInventory[3] = armour(Items.iron_chestplate, 0);
            mp.inventory.mainInventory[5] = sword(5, 2, "Dragen");
            mp.sendContainerToPlayer(mp.inventoryContainer);
            ItemStack[] drops = {new ItemStack(Items.skull, 1, 3), new ItemStack(Blocks.diamond_block, 12),
                    new ItemStack(Items.skull, 1, 0), new ItemStack(Blocks.emerald_block), new ItemStack(Items.iron_ingot),
                    armour(Items.golden_helmet, 4), armour(Items.diamond_chestplate, 3), armour(Items.diamond_chestplate, 0),
                    sword(5, 2, "Dragen"), sword(1, 0, null)};
            for (int i = 0; i < drops.length; i++) {
                net.minecraft.entity.item.EntityItem e = new net.minecraft.entity.item.EntityItem(ws, 49.5 - i % 5 * 2, 61.1, i < 5 ? -690.5 : -687.5, drops[i]);
                e.motionX = e.motionY = e.motionZ = 0;
                e.setInfinitePickupDelay();
                ws.spawnEntityInWorld(e);
            }
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            skins = c.armorSkinsEnabled;
            pack = c.armorSkinPack;
            big = c.bigItemsEnabled;
            size = c.bigItemsSize;
            toasts = c.toastsEnabled;
            messages = c.privateMessages;
            c.armorSkinsEnabled = c.toastsEnabled = c.privateMessages = true;
            c.bigItemsEnabled = false;
            list = c.bigItemsList;
            c.bigItemsList = new java.util.ArrayList<String>();
            c.bigItemsSize = 3;
            MinecraftForge.EVENT_BUS.register(ear);
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(ear);
            mc.displayGuiScreen(null);
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.armorSkinsEnabled = skins;
            c.armorSkinPack = pack;
            c.bigItemsEnabled = big;
            c.bigItemsList = list;
            c.bigItemsSize = size;
            c.toastsEnabled = toasts;
            c.privateMessages = messages;
        }

        int timeout() {
            return 600;
        }

        private void need(boolean ok, String what) {
            if (!ok && wrong == null) {
                wrong = what;
            }
        }

        private static void shot(Minecraft mc, String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "ting-" + name + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        private void icons(Minecraft mc, String of) {
            MassiveOsFreakyAddons.config.armorSkinPack = of;
            java.util.Set<String> seen = new java.util.HashSet<String>();
            for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
                if (s == null || !(s.getItem() instanceof net.minecraft.item.ItemArmor)) {
                    continue;
                }
                String sprite = mc.getRenderItem().getItemModelMesher().getItemModel(s).getParticleTexture().getIconName();
                boolean own = sprite.startsWith("cellescanner:items/" + of);
                need(own == s.isItemEnchanted(), s.getDisplayName() + " is drawn with " + sprite);
                if (own) {
                    seen.add(sprite);
                }
            }
            need(seen.size() == 29, of + ": " + seen.size() + " different icons, not 29");
        }

        String tick(Minecraft mc, int t) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            String me = mc.thePlayer.getName();
            if (t < 210) {
                mc.thePlayer.rotationYaw = 0f;
                mc.thePlayer.rotationPitch = 22f;
            }
            if (t == 20) {
                need(CustomArmorItemModel.MODELS.size() == 58, CustomArmorItemModel.MODELS.size() + " icons loaded, not 58");
                lists();
                need(CustomArmorItemModel.MODELS.get("cellescanner:mesterholm_gold_helmet").isGui3d()
                        && CustomArmorItemModel.MODELS.get("cellescanner:hypixel_diamond_p4_helmet").isGui3d(), "the helmets are flat");
                icons(mc, "hypixel");
                icons(mc, "mesterholm");
                shot(mc, "1-smaa");
                c.bigItemsEnabled = true;
            } else if (t == 24) {
                mc.displayGuiScreen(new GuiBigItems());
            } else if (t == 30) {
                try {
                    int items = count(mc, "all");
                    System.out.println("[Big Items] " + items + " items");
                    need(items > 500, "only " + items + " items in the window");
                    type(mc, "diamond sword");
                    need(count(mc, "found") == 19, "a search for diamond sword finds " + count(mc, "found"));
                    cell(mc, 9); // the one in the bag, as it is
                    press(mc, 0);
                    String own = BigList.exact(mc.thePlayer.inventory.mainInventory[5]);
                    need(c.bigItemsList.toString().equals("[" + own + "]"), "from the bag: " + c.bigItemsList);
                    cell(mc, 18); // a plain one, which is to have Sharpness 5
                    line(mc, 1, true);
                    for (int i = 0; i < 4; i++) {
                        line(mc, 1, true);
                    }
                    press(mc, 0);
                    need(c.bigItemsList.toString().equals("[" + own + ", minecraft:diamond_sword|sharpness=5]"), "with a level: " + c.bigItemsList);
                    line(mc, 0, false); // the first of the list, and away with it
                    press(mc, 1);
                    need(c.bigItemsList.toString().equals("[minecraft:diamond_sword|sharpness=5]"), "after removing: " + c.bigItemsList);
                    need(BigList.has(c.bigItemsList, sword(5, 2, "Dragen")) && !BigList.has(c.bigItemsList, sword(1, 0, null)), "Sharpness 5 makes the wrong ones large");
                } catch (Exception e) {
                    need(false, "using the window: " + (e.getCause() == null ? e : e.getCause()));
                }
            } else if (t == 44) {
                shot(mc, "2a-soeg");
                try {
                    line(mc, 0, false);
                } catch (Exception e) {
                    need(false, "opening one from the list: " + e.getCause());
                }
            } else if (t == 58) {
                shot(mc, "2b-egenskaber");
                mc.displayGuiScreen(new GuiBigItems());
            } else if (t == 72) {
                shot(mc, "2c-alle");
                mc.displayGuiScreen(null);
            } else if (t == 85) {
                shot(mc, "2-store");
                mc.displayGuiScreen(new net.minecraft.client.gui.inventory.GuiInventory(mc.thePlayer));
            } else if (t == 115) {
                shot(mc, "3-mesterholm");
                c.armorSkinPack = "hypixel";
            } else if (t == 145) {
                shot(mc, "4-hypixel");
                mc.displayGuiScreen(null);
                MinecraftForge.EVENT_BUS.post(new net.minecraftforge.client.event.ClientChatReceivedEvent((byte) 0,
                        new ChatComponentText("[[C] " + me + " -> mig]: hej, vil du bytte en diamantblok?")));
            } else if (t == 170) {
                shot(mc, "5-boble");
                mc.displayGuiScreen(new net.minecraft.client.gui.GuiChat());
            } else if (t == 176) {
                net.minecraft.client.gui.ScaledResolution r = new net.minecraft.client.gui.ScaledResolution(mc);
                for (int y = 0; y < r.getScaledHeight() && !(mc.currentScreen instanceof GuiReply); y += 4) {
                    for (int x = 0; x < r.getScaledWidth() && !(mc.currentScreen instanceof GuiReply); x += 8) {
                        Toasts.UP.click(x, y, System.currentTimeMillis());
                    }
                }
                need(mc.currentScreen instanceof GuiReply, "a click on the bubble opens nothing");
            } else if (t == 180 && mc.currentScreen instanceof GuiReply) {
                try {
                    java.lang.reflect.Method key = GuiReply.class.getDeclaredMethod("keyTyped", char.class, int.class);
                    key.setAccessible(true);
                    for (char ch : "ja tak".toCharArray()) {
                        key.invoke(mc.currentScreen, ch, 0);
                    }
                    shot(mc, "6-svar");
                    key.invoke(mc.currentScreen, '\r', org.lwjgl.input.Keyboard.KEY_RETURN);
                } catch (Exception e) {
                    need(false, "typing an answer: " + e);
                }
            } else if (t == 205) {
                need(answered != null, "the server never got the answer");
                return wrong == null ? "PASS  58 icons, 6 pictures in run/screenshots" : "FAIL  " + wrong;
            }
            return null;
        }
    }

    /**
     * A mine with no Skraldespand: the junk, or the worn pickaxe, is to end up over by the
     * sign where pickaxes are sold, and the bot is to get back to mining without it.
     */
    private static final class AtTheSign extends Scenario {
        private final boolean worn;
        private WorldServer world;
        private EntityPlayerMP player;
        private String saved;
        private Integer least;
        private volatile int sold, lying, astray, left;
        private volatile String where = "";

        AtTheSign(boolean worn) {
            this.worn = worn;
        }

        String name() {
            return worn ? "mine: old pickaxe at the sign" : "mine: junk at the sign";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            world = ws;
            player = mp;
            mine(ws, 57);
            for (Object o : new ArrayList<Object>(ws.loadedEntityList)) {
                if (o instanceof net.minecraft.entity.item.EntityItem) {
                    ((net.minecraft.entity.item.EntityItem) o).setDead();
                }
            }
            place(mp, 45.5, 58, -683.5, !worn);
            if (worn) {
                mp.inventory.mainInventory[0] = new ItemStack(Items.iron_pickaxe, 1, 245);
                mp.inventory.mainInventory[20] = new ItemStack(Items.iron_pickaxe, 1, 244);
                mp.sendContainerToPlayer(mp.inventoryContainer);
            }
        }

        void begin(Minecraft mc) {
            MineProfile p = MassiveOsFreakyAddons.config.activeMineProfile();
            saved = new com.google.gson.Gson().toJson(p);
            p.setShop(DEPOSIT, 0);
            p.clearDeposit();
            least = MassiveOsFreakyAddons.config.autoMinePickaxeMinPercent;
            MassiveOsFreakyAddons.config.autoMinePickaxeMinPercent = 10;
            MinecraftForge.EVENT_BUS.register(this);
            MassiveOsFreakyAddons.config.autoMineEnabled = true;
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            MineProfile was = new com.google.gson.Gson().fromJson(saved, MineProfile.class), p = MassiveOsFreakyAddons.config.activeMineProfile();
            p.shopSet = was.shopSet;
            p.shopX = was.shopX;
            p.shopY = was.shopY;
            p.shopZ = was.shopZ;
            p.depositSet = was.depositSet;
            p.noDeposit = was.noDeposit;
            p.dimension = was.dimension;
            MassiveOsFreakyAddons.config.autoMinePickaxeMinPercent = least;
        }

        /** The shop. */
        @SubscribeEvent
        public void onSign(net.minecraftforge.event.entity.player.PlayerInteractEvent e) {
            if (!e.world.isRemote && DEPOSIT.equals(e.pos) && e.entityPlayer instanceof EntityPlayerMP) {
                sold++;
                e.entityPlayer.inventory.addItemStackToInventory(new ItemStack(Items.iron_pickaxe));
                ((EntityPlayerMP) e.entityPlayer).sendContainerToPlayer(e.entityPlayer.inventoryContainer);
            }
        }

        private void count() {
            int n = 0, off = 0, bag = 0;
            StringBuilder b = new StringBuilder();
            for (Object o : world.loadedEntityList) {
                if (o instanceof net.minecraft.entity.item.EntityItem && !((net.minecraft.entity.item.EntityItem) o).isDead) {
                    net.minecraft.entity.item.EntityItem i = (net.minecraft.entity.item.EntityItem) o;
                    boolean pick = i.getEntityItem().getItem() == Items.iron_pickaxe;
                    if (pick != worn || !worn && i.getEntityItem().stackSize < 32) {
                        continue; // what the bot has only just mined
                    }
                    double d = i.getDistance(55.5, 61, -690.5);
                    n += i.getEntityItem().stackSize;
                    off += d > 6 ? 1 : 0;
                    b.append(String.format(" %.1f", d));
                }
            }
            for (ItemStack s : player.inventory.mainInventory) {
                bag += s != null && (worn ? s.getItem() == Items.iron_pickaxe && s.getItemDamage() > 225 : s.stackSize == 64) ? 1 : 0;
            }
            lying = n;
            astray = off;
            left = bag;
            where = b.toString();
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            if (mc.thePlayer.getHealth() <= 0f) {
                return "FAIL  died. " + where(mc);
            }
            if (ticks % 5 == 0) {
                mc.getIntegratedServer().addScheduledTask(new Runnable() {
                    public void run() {
                        count();
                    }
                });
            }
            if (ticks > 40 && lying > 0 && left == 0 && (!worn || sold > 0) && mc.thePlayer.posY < 58.6
                    && air(mc, 34, 57, -685, 55, 57, -683) > 2) {
                String how = String.format("%.0fs, %d lying, blocks from the sign:%s, sold %d", ticks / 20.0, lying, where, sold);
                return (astray == 0 && (!worn || sold == 1) ? "PASS  " : "FAIL  ") + how;
            }
            return null;
        }

        String where(Minecraft mc) {
            return lying + " lying (" + where + "), " + left + " still in the bag, sold " + sold + ", " + super.where(mc);
        }

        int timeout() {
            return 20 * 110;
        }
    }

    /** Keys from the bag into the hotbar: only the kind in use, and then it stops. Discs first, then legend keys. */
    private static final class Crates extends Scenario {
        private final StringBuilder wrong = new StringBuilder();
        private boolean hooks;
        private int since;
        private volatile int used, other;
        private EntityPlayerMP player;

        String name() {
            return "full: auto crate keys";
        }

        private void pack(net.minecraft.item.Item key, net.minecraft.item.Item not) {
            ItemStack[] bag = player.inventory.mainInventory;
            player.inventory.clear();
            bag[0] = new ItemStack(Items.diamond_sword);
            bag[1] = new ItemStack(not);
            bag[2] = new ItemStack(key);
            bag[12] = new ItemStack(key);
            bag[13] = new ItemStack(not);
            bag[30] = new ItemStack(key);
            player.inventory.currentItem = 2;
            player.sendContainerToPlayer(player.inventoryContainer);
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            player = mp;
            fill(ws, -4, 60, -4, 15, 60, 14, stone());
            fill(ws, -4, 61, -4, 15, 66, 14, air());
            ws.setBlockState(new BlockPos(5, 62, 5), Blocks.ender_chest.getDefaultState(), 2);
            place(mp, 5.5, 61, 3.5, false);
            pack(Items.record_cat, Items.record_blocks);
        }

        void begin(Minecraft mc) {
            mc.thePlayer.rotationYaw = 0f;
            mc.thePlayer.rotationPitch = 0f;
            mc.thePlayer.inventory.currentItem = 2;
            MinecraftForge.EVENT_BUS.register(this);
        }

        void end(Minecraft mc) {
            super.end(mc);
            MinecraftForge.EVENT_BUS.unregister(this);
            MassiveOsFreakyAddons.config.autoCrateEnabled = false;
        }

        /** The crate: takes the key in the hand. */
        @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
        public void onCrate(net.minecraftforge.event.entity.player.PlayerInteractEvent e) {
            if (e.action != net.minecraftforge.event.entity.player.PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || e.world.isRemote) {
                return;
            }
            e.setCanceled(true);
            ItemStack held = e.entityPlayer.getHeldItem();
            net.minecraft.item.Item right = hooks ? net.minecraft.item.Item.getItemFromBlock(Blocks.tripwire_hook) : Items.record_cat;
            if (held != null && held.getItem() == right) {
                used++;
                e.entityPlayer.inventory.mainInventory[e.entityPlayer.inventory.currentItem] = null;
            } else {
                other++;
            }
            ((EntityPlayerMP) e.entityPlayer).sendContainerToPlayer(e.entityPlayer.inventoryContainer);
        }

        String tick(Minecraft mc, int ticks) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            since++;
            if (since == 20) {
                c.autoCrateEnabled = true;
            }
            if (since < 25 || c.autoCrateEnabled) {
                return null;
            }
            String what = hooks ? "hooks" : "discs";
            if (used != 3 || other != 0) {
                wrong.append(what).append(": ").append(used).append(" used, ").append(other).append(" wrong. ");
            }
            net.minecraft.item.Item not = hooks ? Items.record_cat : Items.record_blocks;
            if (!mc.thePlayer.inventory.hasItem(not) || mc.thePlayer.inventory.mainInventory[0] == null) {
                wrong.append(what).append(": the other things moved. ");
            }
            if (!hooks) {
                hooks = true;
                since = used = other = 0;
                mc.getIntegratedServer().addScheduledTask(new Runnable() {
                    public void run() {
                        pack(net.minecraft.item.Item.getItemFromBlock(Blocks.tripwire_hook), Items.record_cat);
                    }
                });
                mc.thePlayer.inventory.currentItem = 2;
                return null;
            }
            return wrong.length() == 0 ? "PASS  3 discs and 3 hooks, none of another kind" : "FAIL  " + wrong;
        }

        int timeout() {
            return 900;
        }
    }

    /**
     * Friends are left alone by Aim Assist whatever else is set, the figure of somebody who
     * logged out can be aimed at and asked about and says so when they are back, a kill is
     * only a kill when they die, and the door of your own celle has its outline.
     */
    private static final class FriendsAndFigures extends Scenario {
        private final StringBuilder wrong = new StringBuilder();
        private net.minecraft.client.entity.EntityOtherPlayerMP them;
        private String saved;
        private final List<String> friends = new ArrayList<String>(), mine = new ArrayList<String>();
        private int sounds;

        String name() {
            return "full: friends and figures";
        }

        boolean opensScreens() {
            return true;
        }

        int timeout() {
            return 700;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, 76, 58, -664, 92, 60, -646, stone());
            fill(ws, 76, 61, -664, 92, 66, -646, air());
            fill(ws, 78, 61, -661, 90, 65, -661, stone());
            for (int i = 0; i < 2; i++) { // two celler side by side, each with its door under its sign
                BlockPos d = new BlockPos(83 + i * 3, 61, -661);
                net.minecraft.item.ItemDoor.placeDoor(ws, d, EnumFacing.SOUTH, Blocks.iron_door);
                BlockPos p = new BlockPos(83 + i * 3, 63, -660);
                ws.setBlockState(p, Blocks.wall_sign.getDefaultState().withProperty(net.minecraft.block.BlockWallSign.FACING, EnumFacing.SOUTH), 2);
                net.minecraft.tileentity.TileEntitySign t = (net.minecraft.tileentity.TileEntitySign) ws.getTileEntity(p);
                String[] said = {"SOLGT", "Otto", i == 0 ? "C1513" : "C1514", "Tilbage: 1t 40m"};
                for (int k = 0; k < 4; k++) {
                    t.signText[k] = new ChatComponentText(said[k]);
                }
                t.markDirty();
                ws.markBlockForUpdate(p);
            }
            place(mp, 84.5, 61, -654.5, false);
            mp.inventory.mainInventory[0] = new ItemStack(Items.diamond_sword);
            mp.sendContainerToPlayer(mp.inventoryContainer);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            saved = new com.google.gson.Gson().toJson(new boolean[] {c.aimAssistEnabled, c.aimAssistClicks, c.aimAssistWeaponOnly,
                    c.aimAssistOnlyClicking, c.playerLoggerEnabled, c.loggerSound, c.killFxEnabled, c.mineCellerEspEnabled, c.enabled, c.playerInfoBubble,
                    Boolean.TRUE.equals(c.playerInfoEnabled)});
            friends.addAll(c.bandeMembers);
            mine.addAll(c.myCelleIds);
            c.bandeMembers.clear();
            c.myCelleIds.clear();
            c.myCelleIds.add("c1513");
            c.aimAssistEnabled = c.playerLoggerEnabled = c.loggerSound = c.killFxEnabled = c.mineCellerEspEnabled = c.enabled = true;
            c.playerInfoEnabled = true;
            c.aimAssistClicks = c.aimAssistWeaponOnly = c.aimAssistOnlyClicking = c.playerInfoBubble = false;
            arrive(mc);
            mc.thePlayer.rotationYaw = 180f;
            mc.thePlayer.rotationPitch = 10f;
            sounds = PlayerLogger.sounds;
        }

        /** Somebody new each time, as the server does it: one who has died is only 0.2 high. */
        private void arrive(Minecraft mc) {
            them = new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld, new com.mojang.authlib.GameProfile(
                    java.util.UUID.nameUUIDFromBytes("Kammerat".getBytes()), "Kammerat"));
            them.setPositionAndRotation(84.5, 61, -657.5, 0f, 0f);
            them.setCurrentItemOrArmor(3, new ItemStack(Items.diamond_chestplate));
            mc.theWorld.addEntityToWorld(-4400, them);
        }

        void end(Minecraft mc) {
            super.end(mc);
            CelleConfig c = MassiveOsFreakyAddons.config;
            boolean[] b = new com.google.gson.Gson().fromJson(saved, boolean[].class);
            c.aimAssistEnabled = b[0];
            c.aimAssistClicks = b[1];
            c.aimAssistWeaponOnly = b[2];
            c.aimAssistOnlyClicking = b[3];
            c.playerLoggerEnabled = b[4];
            c.loggerSound = b[5];
            c.killFxEnabled = b[6];
            c.mineCellerEspEnabled = b[7];
            c.enabled = b[8];
            c.playerInfoBubble = b[9];
            c.playerInfoEnabled = b[10];
            c.bandeMembers.clear();
            c.bandeMembers.addAll(friends);
            c.myCelleIds.clear();
            c.myCelleIds.addAll(mine);
            c.save();
            PlayerLogger.clearLogouts();
            mc.theWorld.removeEntityFromWorld(-4400);
            net.minecraft.client.settings.KeyBinding.unPressAllKeys();
            mc.displayGuiScreen(null);
        }

        private static Object get(Class<?> c, Object of, String name) throws Exception {
            java.lang.reflect.Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(of);
        }

        private void need(boolean ok, String what) {
            if (!ok) {
                wrong.append(what).append(". ");
            }
        }

        private static void shot(Minecraft mc, String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "venner-" + name + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        private int kills() throws Exception {
            return ((java.util.Map<?, ?>) get(KillEffects.class, KillEffects.INSTANCE, "killed")).size();
        }

        private void strike(Minecraft mc) {
            MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.player.AttackEntityEvent(mc.thePlayer, them));
        }

        private static void says(String line) {
            MinecraftForge.EVENT_BUS.post(new net.minecraftforge.client.event.ClientChatReceivedEvent((byte) 0, new ChatComponentText(line)));
        }

        private static Object figure() throws Exception {
            List<?> l = (List<?>) get(PlayerLogger.class, PlayerLogger.INSTANCE, "markers");
            return l.isEmpty() ? null : l.get(0);
        }

        String tick(Minecraft mc, int t) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            mc.inGameHasFocus = mc.currentScreen == null;
            try {
                Object target = get(AimAssist.class, AimAssist.INSTANCE, "target");
                if (t == 20) {
                    need(target == them, "it does not aim at a stranger");
                    CelleActions.addBandeMember("\u00a7c[C] Kammerat");
                    need(c.bandeMembers.toString().equals("[Kammerat]"), "added as " + c.bandeMembers);
                } else if (t == 25) {
                    need(target == null, "it aims at a friend");
                    c.bandeMembers.clear();
                    c.bandeMembers.add(" kammerat ");
                } else if (t == 30) {
                    need(target == null, "it aims at a friend written with spaces");
                    c.bandeMembers.clear();
                    shot(mc, "1-doer");
                    net.minecraft.util.AxisAlignedBB door = MineCeller.findDoor(mc.theWorld, new BlockPos(83, 63, -660));
                    need(door != null && door.minX > 82.9 && door.maxX < 84.1 && door.maxY > 62.9 && door.minY < 61, "the door is " + door);
                    them.setHealth(5f);
                    strike(mc); // low, and then through a portal
                } else if (t == 34) {
                    mc.theWorld.removeEntityFromWorld(-4400);
                } else if (t == 40) {
                    need(kills() == 0, "gone through a portal is a kill");
                    them.isDead = false;
                    mc.theWorld.addEntityToWorld(-4400, them);
                } else if (t == 44) {
                    strike(mc);
                } else if (t == 46) {
                    them.handleStatusUpdate((byte) 3); // dead, and taken away in the same moment
                    mc.theWorld.removeEntityFromWorld(-4400);
                } else if (t == 50) {
                    need(kills() == 1, "a death is " + kills() + " kills");
                } else if (t == 60) {
                    arrive(mc);
                    them.setHealth(7f);
                } else if (t == 70) {
                    says("Kammerat forlod spillet");
                    mc.theWorld.removeEntityFromWorld(-4400);
                } else if (t == 80) {
                    PlayerLogger.LogoutMarker m = (PlayerLogger.LogoutMarker) figure();
                    need(m != null && m.body != null && m.health == 7f && m.body.getHealth() == 7f, "the figure's health is " + (m == null ? "none" : m.health));
                    need(m != null && target == m.body, "it does not aim at the figure");
                    need(PlayerLogger.note("Kammerat").contains("3.5"), "the list says " + PlayerLogger.note("Kammerat"));
                    shot(mc, "2-figur");
                    c.bandeMembers.add("Kammerat");
                } else if (t == 85) {
                    need(target == null, "it aims at the figure of a friend");
                    c.bandeMembers.clear();
                } else if (t == 90) {
                    them.isDead = false; // somebody else there goes before a figure
                    net.minecraft.client.entity.EntityOtherPlayerMP other = new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld,
                            new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("Levende".getBytes()), "Levende"));
                    other.setPositionAndRotation(85.4, 61, -657.3, 0f, 0f);
                    mc.theWorld.addEntityToWorld(-4401, other);
                } else if (t == 95) {
                    need(target != null && "Levende".equals(((net.minecraft.entity.Entity) target).getName()), "the figure goes before somebody alive");
                    mc.theWorld.removeEntityFromWorld(-4401);
                } else if (t == 100) {
                    need(target == ((PlayerLogger.LogoutMarker) figure()).body, "not back to the figure");
                    net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindSneak.getKeyCode(), true);
                } else if (t == 105) {
                    net.minecraft.client.settings.KeyBinding.onTick(mc.gameSettings.keyBindUseItem.getKeyCode());
                } else if (t == 110) {
                    need(mc.currentScreen instanceof GuiPlayerInfo, "shift + right-click on the figure opens " + mc.currentScreen);
                    says("[FVcells] Celler spilleren har add til");
                    says("------------={ TCPRE10 }=------------");
                    says("Lokation: Hvid cellegang");
                    says("Ejer: KoldeNiels");
                    says("------------={ C531 }=------------");
                    says("Lokation: Pink cellegang");
                    says("Ejer: Kammerat");
                } else if (t == 125 && mc.currentScreen instanceof GuiPlayerInfo) {
                    java.lang.reflect.Field f = GuiPlayerInfo.class.getDeclaredField("showCeller");
                    f.setAccessible(true);
                    f.setBoolean(mc.currentScreen, true);
                } else if (t == 130 && mc.currentScreen instanceof GuiPlayerInfo) {
                    shot(mc, "3-info");
                    java.lang.reflect.Method icon = GuiPlayerInfo.class.getDeclaredMethod("friendIcon"), click = GuiPlayerInfo.class
                            .getDeclaredMethod("mouseClicked", int.class, int.class, int.class);
                    icon.setAccessible(true);
                    click.setAccessible(true);
                    Box b = (Box) icon.invoke(mc.currentScreen);
                    click.invoke(mc.currentScreen, b.x + 5, b.y + 5, 0);
                    need(c.isBandeMember("Kammerat"), "the icon does not add a friend");
                    click.invoke(mc.currentScreen, b.x + 5, b.y + 5, 0);
                    need(!c.isBandeMember("Kammerat"), "the icon does not take one off");
                    click.invoke(mc.currentScreen, b.x + 5, b.y + 5, 0);
                    java.lang.reflect.Field d = GuiPlayerInfo.class.getDeclaredField("panelDetailId");
                    d.setAccessible(true);
                    d.set(mc.currentScreen, "TCPRE10");
                    PlayerInfo.selectCelle("TCPRE10");
                    says("------------={ TCPRE10 }=------------");
                    says("Lokation: Hvid cellegang");
                    says("Ejer: KoldeNiels");
                    says("Blok: b");
                    says("Medlemmer: Papirsklip Midtomnatten FlumseFader jeb_ Notch Dinnerbone Grumm Steve Alex MHF_Pig MHF_Cow MHF_Chicken");
                    says("Tid: 3 dage");
                } else if (t == 200) {
                    need("B".equals(PlayerInfo.getSelectedCelle().block) && PlayerInfo.whereIs("tcpre10").endsWith("B"), "the block is not known");
                    shot(mc, "4-medlemmer");
                    c.bandeMembers.addAll(java.util.Arrays.asList("jeb_", "Dinnerbone", "Notch", "Grumm", mc.thePlayer.getName()));
                    mc.displayGuiScreen(new GuiFriends());
                } else if (t == 270) {
                    shot(mc, "5-venner");
                    java.lang.reflect.Method key = GuiFriends.class.getDeclaredMethod("keyTyped", char.class, int.class);
                    key.setAccessible(true);
                    for (char ch : "Freja_01".toCharArray()) {
                        key.invoke(mc.currentScreen, ch, 0);
                    }
                    key.invoke(mc.currentScreen, '\r', org.lwjgl.input.Keyboard.KEY_RETURN);
                    need(c.isBandeMember("Freja_01"), "Enter does not add a friend");
                    int n = c.bandeMembers.size();
                    java.lang.reflect.Method left = GuiFriends.class.getDeclaredMethod("left"), top = GuiFriends.class.getDeclaredMethod("top"),
                            click = GuiFriends.class.getDeclaredMethod("mouseClicked", int.class, int.class, int.class);
                    left.setAccessible(true);
                    top.setAccessible(true);
                    click.setAccessible(true);
                    click.invoke(mc.currentScreen, (Integer) left.invoke(mc.currentScreen) + 64, (Integer) top.invoke(mc.currentScreen) + 6, 0);
                    need(c.bandeMembers.size() == n - 1 && !c.isBandeMember("Kammerat"), "the cross leaves " + c.bandeMembers);
                    mc.displayGuiScreen(null);
                    net.minecraft.client.settings.KeyBinding.unPressAllKeys();
                } else if (t == 280) {
                    need(PlayerLogger.sounds == sounds, "a sound before anybody is back");
                    says("Kammerat kom ind i spillet");
                } else if (t == 285) {
                    need(PlayerLogger.sounds == sounds + 1 && figure() == null, "back: " + (PlayerLogger.sounds - sounds) + " sounds");
                    return wrong.length() == 0 ? "PASS  5 pictures in run/screenshots" : "FAIL  " + wrong;
                }
            } catch (Exception e) {
                java.io.StringWriter w = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(w));
                System.err.println(w);
                return "FAIL  " + wrong + (e.getCause() == null ? e : e.getCause()) + " at " + t;
            }
            return null;
        }
    }

    /** An icon drawn with the mouse and a photo from a file, in the menu, and then away again. */
    private static final class IconsAndPictures extends Scenario {
        private String was, made, wrong;
        private boolean risk;
        private int plainFps, fps, limit, waited;
        private volatile Film photo;
        private volatile String reading = "";
        private java.io.File file;

        String name() {
            return "full: icons and pictures";
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 54);
            place(mp, 45.5, 61, -686.5, false);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            was = c.theme;
            risk = c.riskSeen;
            c.riskSeen = true;
            limit = mc.gameSettings.limitFramerate;
            mc.gameSettings.limitFramerate = 260;
            ThemeStore.use(ThemeStore.STANDARD);
        }

        void end(Minecraft mc) {
            super.end(mc);
            mc.displayGuiScreen(null);
            mc.gameSettings.limitFramerate = limit;
            if (file != null) {
                file.delete();
            }
            if (made != null) {
                ThemeStore.remove(made);
            }
            MassiveOsFreakyAddons.config.riskSeen = risk;
            ThemeStore.use(was);
        }

        int timeout() {
            return 1400;
        }

        private void need(boolean ok, String what) {
            if (!ok && wrong == null) {
                wrong = what;
            }
        }

        private static void shot(Minecraft mc, String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "ikoner-" + name + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        private static void stroke(StudioUi ui, int x0, int y0, int x1, int y1) {
            int[] a = ui.editor.middle(x0, y0), b = ui.editor.middle(x1, y1);
            ui.click(a[0], a[1], false);
            ui.drag(b[0], b[1], false);
            ui.release(b[0], b[1]);
        }

        /** A photo as large as one from a phone. */
        private void take() throws Exception {
            java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(4032, 3024, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 3024; y++) {
                for (int x = 0; x < 4032; x++) {
                    float t = y / 3024f, sun = Math.max(0f, 1f - (float) Math.hypot(x - 2600, y - 1500) / 900f);
                    int sky = Style.mix(0xFF27365E, 0xFFE59A62, Math.min(1f, t * 1.9f));
                    b.setRGB(x, y, t < 0.55f ? Style.mix(sky, 0xFFFFE9B8, sun * sun) : Style.mix(0xFF7A5160, 0xFF141C33, (t - 0.55f) * 2.2f));
                }
            }
            file = java.io.File.createTempFile("foto", ".jpg");
            javax.imageio.ImageIO.write(b, "jpg", file);
            long at = System.currentTimeMillis();
            photo = Photo.read(file);
            reading = System.currentTimeMillis() - at + " ms to read it";
        }

        String tick(Minecraft mc, int t) {
            if (StudioAddon.open == null) { // the main mod by itself: it shows what the addon has made
                if (t == 5) {
                    Theme theme = new Theme("Ikoner");
                    theme.layout.put(Part.WINDOW_CARD, new Cover(Pictures.add(new Film(new Img[] {new Img(2, 1, new int[] {0xFF884422, 0xFF224488}, true)}, 1000))));
                    Place p = theme.layout.get(Part.LIST_ICON);
                    p.shown = true;
                    theme.layout.put(Part.LIST_ICON, p);
                    ThemeStore.make("Ikoner", theme);
                    made = ThemeStore.current();
                    mc.displayGuiScreen(new GuiHub("Auto Mine"));
                } else if (t == 40) {
                    shot(mc, "uden-studio");
                    return HubGl.loaded() > 0 ? "PASS  shown without the addon" : "FAIL  nothing shown";
                }
                return null;
            }
            StudioUi ui = GuiStudio.ui();
            if (t >= 120 && photo == null && wrong == null && waited < 600) {
                waited++; // making the photo takes longer than reading it
                return null;
            }
            t -= waited;
            if (t == 5) {
                Thread th = new Thread(() -> {
                    try {
                        take();
                    } catch (Throwable e) {
                        reading = "" + e;
                        need(false, "photo: " + e);
                    }
                });
                th.setDaemon(true);
                th.start();
                mc.displayGuiScreen(new GuiHub("Auto Mine"));
            } else if (t == 120) {
                need(photo != null, "the photo was not read: " + reading);
                plainFps = Minecraft.getDebugFPS();
                GuiStudio.open();
                ui.go(Surface.WINDOW);
                ui.edit("auto-mine");
            } else if (t == 125) {
                ui.editor.start(Icon.of(16, new int[256]));
            } else if (t == 130) {
                ui.editor.colour = 0xFFE0B050;
                ui.editor.tool = IconEditor.Tool.BOX;
                stroke(ui, 2, 2, 13, 13);
                ui.editor.colour = 0xFF7FA0D0;
                ui.editor.tool = IconEditor.Tool.LINE;
                stroke(ui, 4, 11, 11, 4);
                ui.editor.tool = IconEditor.Tool.PENCIL;
                stroke(ui, 4, 4, 6, 6);
                made = ThemeStore.current();
                need(!made.equals(ThemeStore.STANDARD) && ThemeStore.now().icons.get("auto-mine").get(Icon.State.NORMAL, 0)[2 * 16 + 2] == 0xFFE0B050, "the icon was not drawn");
            } else if (t == 140) {
                shot(mc, "1-tegner");
                ui.editor.starting = true;
                ui.editor.search = "diamond";
                need(ui.things("diamond").size() > 5, "things from the game: " + ui.things("diamond").size());
            } else if (t == 150) {
                shot(mc, "2-start-fra");
                ui.edit(null);
                if (photo != null) {
                    ui.cover(Part.WINDOW_CARD, photo);
                }
                Theme now = ui.theme();
                for (Part p : new Part[] {Part.LIST_ICON, Part.PAGE_ICON, Part.BUBBLE_ICON, Part.BOT_ICON}) {
                    Place at = now.layout.get(p);
                    at.shown = true;
                    now.layout.put(p, at);
                }
                ui.save();
            } else if (t == 170) {
                shot(mc, "3-foto-i-studio");
                mc.displayGuiScreen(new GuiHub("Auto Mine"));
            } else if (t == 260) {
                fps = Minecraft.getDebugFPS();
                need(HubGl.loaded() > 1000000, "the photo is not there: " + HubGl.loaded());
                shot(mc, "4-menu");
                need(fps > plainFps * 0.7, "slower: " + fps + " frames, and " + plainFps + " without");
                mc.displayGuiScreen(null);
                Toasts.show("Auto Mine", "Slukket.");
            } else if (t == 280) {
                shot(mc, "5-boble");
                Thread th = new Thread(() -> {
                    try {
                        FilePick.pasted(); // whatever it is; only that the game goes on
                        reading += ", the clipboard can be asked";
                    } catch (Exception e) {
                        reading += ", the clipboard says " + e.getClass().getSimpleName();
                    }
                });
                th.setDaemon(true);
                th.start();
            } else if (t == 560) {
                need(HubGl.loaded() == 0, "still in the memory: " + HubGl.loaded());
                need(reading.contains("clipboard"), "the clipboard does not answer");
                return wrong == null ? "PASS  " + fps + " frames with the photo, " + plainFps + " without, " + reading : "FAIL  " + wrong;
            }
            return null;
        }
    }

    /** The boxes on the screen, the window and the box editor, first as they are and then with a theme file written by hand. */
    private static final class MovedAbout extends Scenario {
        private String was;
        private boolean pvp, armour, debug, risk;
        private Boolean items;
        private java.io.File folder;

        String name() {
            return "full: moved about";
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 54);
            place(mp, 45.5, 61, -686.5, false);
            net.minecraft.item.Item[] worn = {net.minecraft.init.Items.diamond_boots, net.minecraft.init.Items.iron_leggings,
                    net.minecraft.init.Items.diamond_chestplate, net.minecraft.init.Items.golden_helmet};
            for (int i = 0; i < 4; i++) {
                ItemStack piece = new ItemStack(worn[i]);
                piece.setItemDamage(piece.getMaxDamage() * (3 - i) * 31 / 100);
                mp.inventory.armorInventory[i] = piece;
            }
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            was = c.theme;
            pvp = c.pvpMineEnabled;
            armour = c.armorHudEnabled;
            items = c.itemPickupEnabled;
            debug = c.debugOverlayEnabled;
            risk = c.riskSeen;
            c.riskSeen = true;
            c.pvpMineEnabled = c.armorHudEnabled = c.debugOverlayEnabled = true;
            c.itemPickupEnabled = Boolean.TRUE;
            c.debugX = 200;
            ThemeStore.use(ThemeStore.STANDARD);
        }

        void end(Minecraft mc) {
            super.end(mc);
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.pvpMineEnabled = pvp;
            c.armorHudEnabled = armour;
            c.itemPickupEnabled = items;
            c.debugOverlayEnabled = debug;
            c.debugX = 6;
            c.riskSeen = risk;
            ThemeStore.use(was);
            if (folder != null) {
                new java.io.File(folder, "theme.json").delete();
                folder.delete();
                ThemeStore.reload();
            }
            mc.displayGuiScreen(null);
        }

        private static void shot(Minecraft mc, String name) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "moved-" + name + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        private static void something(Minecraft mc) {
            EntityPlayerMP mp = mc.getIntegratedServer().getConfigurationManager().playerEntityList.get(0);
            mc.getIntegratedServer().addScheduledTask(() -> {
                mp.inventory.addItemStackToInventory(new ItemStack(net.minecraft.init.Blocks.iron_ore, 5));
                mp.inventory.addItemStackToInventory(new ItemStack(net.minecraft.init.Items.diamond, 2));
            });
            Toasts.say("[Auto Mine] En besked i hjørnet.");
        }

        String tick(Minecraft mc, int ticks) {
            mc.guiAchievement.clearAchievements();
            try {
                if (ticks == 20 || ticks == 90) {
                    something(mc);
                } else if (ticks == 40) {
                    shot(mc, "1-before");
                    mc.displayGuiScreen(new GuiHudEditor());
                } else if (ticks == 50) {
                    shot(mc, "2-editor-before");
                    mc.displayGuiScreen(null);
                    folder = new java.io.File(mc.mcDataDir, "config/massiveo_themes/flyttet");
                    folder.mkdirs();
                    java.nio.file.Files.write(new java.io.File(folder, "theme.json").toPath(), ("{\"format\":1,\"name\":\"Flyttet\",\"values\":{},"
                            + "\"layout\":{\"parts\":{\"screen.bubbles\":{\"side\":\"left\",\"edge\":\"top\"},\"bubble.title\":{\"side\":\"right\",\"size\":150},"
                            + "\"bubble.text\":{\"y\":22},\"celle.title\":{\"text\":\"{titel} kl. {kl}\",\"color\":\"#E7B3C4\"},\"armor.icon\":{\"x\":40,\"w\":20,\"h\":20},"
                            + "\"armor.text\":{\"x\":0,\"y\":6,\"text\":\"{procent}%\"},\"pvp.back\":{\"shown\":false},\"debug.fps\":{\"size\":200},"
                            + "\"debug.memory\":{\"y\":36},\"debug.things\":{\"y\":47},\"window.list\":{\"side\":\"right\"},\"window.list.line\":{\"side\":\"right\"},"
                            + "\"window.page\":{\"x\":10,\"w\":123},\"page.title\":{\"size\":150,\"y\":6}},\"own\":[{\"on\":\"debug\",\"kind\":\"text\","
                            + "\"side\":\"right\",\"x\":6,\"y\":5,\"text\":\"Otto\",\"shadow\":true}]}}").getBytes("UTF-8"));
                    ThemeStore.reload();
                    ThemeStore.use("flyttet");
                    if (!"flyttet".equals(ThemeStore.current())) {
                        return "FAIL  the theme was not found";
                    }
                } else if (ticks == 110) {
                    shot(mc, "3-after");
                    mc.displayGuiScreen(new GuiHudEditor());
                } else if (ticks == 120) {
                    shot(mc, "4-editor-after");
                    mc.displayGuiScreen(new GuiHub("Auto Mine", "Gravning"));
                } else if (ticks == 140) {
                    shot(mc, "5-window-after");
                    return "PASS  5 pictures in run/screenshots";
                }
            } catch (Exception e) {
                return "FAIL  " + e;
            }
            return null;
        }

        int timeout() {
            return 20 * 20;
        }
    }

    private static final class SettingsScreens extends Scenario {
        private final StringBuilder wrong = new StringBuilder();
        private Integer show;
        private String theme;
        private Boolean collect, loose;
        private boolean risk;

        String name() {
            return "full: the window";
        }

        boolean opensScreens() {
            return true;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, 54);
            place(mp, 45.5, 61, -686.5, false);
        }

        void begin(Minecraft mc) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            show = c.autoMineOutline;
            theme = c.theme;
            collect = c.autoMineCollectDrops;
            loose = c.autoMineCollectLoose;
            c.autoMineOutline = Integer.valueOf(0);
            ThemeStore.use(ThemeStore.STANDARD);
            c.autoMineCollectDrops = Boolean.TRUE;
            c.autoMineCollectLoose = Boolean.FALSE;
            risk = c.riskSeen;
            c.riskSeen = true;
            mc.displayGuiScreen(new GuiHub("Auto Mine", "Omrids"));
        }

        void end(Minecraft mc) {
            super.end(mc);
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.autoMineOutline = show;
            if (!ThemeStore.current().equals(theme)) {
                ThemeStore.remove(ThemeStore.current()); // the one the course made
            }
            ThemeStore.use(theme);
            c.autoMineCollectDrops = collect;
            c.autoMineCollectLoose = loose;
            c.riskSeen = risk;
            c.save();
            mc.displayGuiScreen(null);
        }

        private void expect(boolean ok, String what) {
            if (!ok) {
                wrong.append(wrong.length() == 0 ? "" : "; ").append(what);
            }
        }

        /** Press the line with this label. */
        private void press(String label) {
            expect(GuiHub.ui().press(label), "no line that says \"" + label + "\"");
        }

        String tick(Minecraft mc, int ticks) {
            CelleConfig c = MassiveOsFreakyAddons.config;
            mc.guiAchievement.clearAchievements();
            try {
                if (ticks == 20) {
                    expect(mc.currentScreen instanceof GuiHub, "the window did not open");
                    press("Farver");
                    press("Farver");
                    expect(MineOverlay.inTheme() == 2, "Farver did not step through the sets");
                    press("Vis");
                    expect(Integer.valueOf(1).equals(c.autoMineOutline), "Vis did not step on");
                } else if (ticks == 40) {
                    net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "full-1-omrids.png",
                            mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    GuiHub.ui().open("Auto Mine", "Gravning");
                } else if (ticks == 60) {
                    press("Saml jern");
                    expect(Boolean.TRUE.equals(c.autoMineCollectLoose) && Boolean.TRUE.equals(c.autoMineCollectDrops),
                            "Saml jern did not step to own and loose");
                    press("Saml jern");
                    expect(Boolean.FALSE.equals(c.autoMineCollectDrops), "...nor on to off");
                    press("Saml jern");
                    expect(Boolean.TRUE.equals(c.autoMineCollectDrops) && Boolean.FALSE.equals(c.autoMineCollectLoose),
                            "...nor round to own only");
                } else if (ticks == 80) {
                    net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "full-2-gravning.png",
                            mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    return (wrong.length() == 0 ? "PASS  " : "FAIL  " + wrong + ". ") + "2 pictures in run/screenshots";
                }
            } catch (Exception e) {
                return "FAIL  " + e;
            }
            return null;
        }

        int timeout() {
            return 20 * 20;
        }
    }

    /**
     * Iron in the mine: does the bot end up with it? A layer with iron ore in
     * about a third of its blocks, in the mine as it is on FreakyVille (three
     * wide) and in a wide one, where most of what drops lands well to the side
     * of where the bot walks. Counted when the layer is gone: the ore in the
     * bag, and the ore still lying on the ground.
     */
    private static final class Iron extends HoleScenario {
        private final boolean wide;
        private final int x1, x2, z1, z2, y;
        private int ore;
        private int clearedAt = -1;
        private Boolean loose; // the setting as it was, to put back

        Iron(boolean wide) {
            this.wide = wide;
            x1 = wide ? 18 : 34;
            x2 = wide ? 29 : 55;
            z1 = wide ? -700 : -685;
            z2 = wide ? -690 : -683;
            y = wide ? 60 : 46;
        }

        String name() {
            return wide ? "iron: a wide mine" : "iron: the mine";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            mine(ws, wide ? 60 : 46);
            Random r = new Random(wide ? 7 : 3);
            ore = 0;
            for (int x = x1; x <= x2; x++) {
                for (int z = z1; z <= z2; z++) {
                    boolean iron = r.nextInt(10) < 3;
                    ws.setBlockState(new BlockPos(x, y, z),
                            (iron ? Blocks.iron_ore : Blocks.cobblestone).getDefaultState(), 2);
                    if (iron) {
                        ore++;
                    }
                }
            }
            if (!wide) {
                // And one piece at the bottom of the ladder shaft beside the mine,
                // where iron knocked loose in the first row can roll. It is not to
                // be gone after: on a ladder, walking at something below is
                // climbing. The bot once spent a whole course hanging on the ladder
                // nine blocks above a piece like this one.
                net.minecraft.entity.item.EntityItem lost = new net.minecraft.entity.item.EntityItem(ws,
                        33.6, 41.2, z2 + 0.5, new ItemStack(Blocks.iron_ore));
                lost.motionX = lost.motionY = lost.motionZ = 0;
                ws.spawnEntityInWorld(lost);
            }
            place(mp, x1 + 1.5, y + 1, z2 + 0.5, false);
        }

        void begin(Minecraft mc) {
            MineProfile p = MassiveOsFreakyAddons.config.activeMineProfile();
            if (wide) {
                p.setArea(new BlockPos(x1, y, z1), new BlockPos(x2, y, z2), 0);
            } else {
                p.areaSet = false;
            }
            // With loose iron taken as well in the mine itself: that is the
            // setting under which the piece down the shaft is the bot's to want.
            loose = MassiveOsFreakyAddons.config.autoMineCollectLoose;
            MassiveOsFreakyAddons.config.autoMineCollectLoose = Boolean.valueOf(!wide);
            AutoMine.invalidatePlan();
            MassiveOsFreakyAddons.config.autoMineEnabled = true;
        }

        void end(Minecraft mc) {
            super.end(mc);
            MassiveOsFreakyAddons.config.activeMineProfile().areaSet = false;
            MassiveOsFreakyAddons.config.autoMineCollectLoose = loose;
            AutoMine.invalidatePlan();
        }

        private boolean inTheMine(net.minecraft.entity.Entity e) {
            return e.posX >= x1 - 0.2 && e.posX <= x2 + 1.2 && e.posZ >= z1 - 0.2 && e.posZ <= z2 + 1.2
                    && e.posY >= y - 0.5;
        }

        private static void outline(int set) {
            if (Edition.LITE) {
                MassiveOsFreakyAddons.config.autoMineOutlineTheme = Integer.valueOf(set);
            } else {
                MineOverlay.THEMES[set].into(ThemeStore.own());
                ThemeStore.changed();
            }
        }

        private static boolean isOre(ItemStack s) {
            return s != null && s.getItem() == net.minecraft.item.Item.getItemFromBlock(Blocks.iron_ore);
        }

        String tick(Minecraft mc, int ticks) {
            watch(mc);
            lowestHealth = Math.min(lowestHealth, mc.thePlayer.getHealth());
            if (wide) {
                // A picture of the outlines in each set of colours, from behind the
                // bot, to run/screenshots: the one thing here a number cannot check.
                int k = ticks - 240, set = k / 70;
                if (k >= 0 && set < MineOverlay.THEMES.length) {
                    if (k % 70 == 0) {
                        outline(set);
                        mc.gameSettings.thirdPersonView = set % 2 == 0 ? 1 : 0;
                    } else if (k % 70 == 45) {
                        net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir,
                                "outline-" + (set + 1) + "-" + MineOverlay.THEMES[set].name.toLowerCase() + ".png",
                                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    }
                } else if (k >= 0 && set == MineOverlay.THEMES.length && k % 70 == 0) {
                    outline(0);
                    mc.gameSettings.thirdPersonView = 0;
                }
            }
            int blocks = (x2 - x1 + 1) * (z2 - z1 + 1);
            int gone = air(mc, x1, y, z1, x2, y, z2);
            if (clearedAt < 0 && gone == blocks) {
                clearedAt = ticks;
            }
            // Twelve seconds after the last block: time to go back for what is lying about.
            boolean over = clearedAt >= 0 && ticks - clearedAt >= 240;
            if (!over && ticks < timeout() - 1) {
                return null;
            }
            int bag = 0, lying = 0, shaft = 0;
            for (ItemStack st : mc.thePlayer.inventory.mainInventory) {
                if (isOre(st)) {
                    bag += st.stackSize;
                }
            }
            for (Object o : mc.theWorld.loadedEntityList) {
                if (!(o instanceof net.minecraft.entity.item.EntityItem)
                        || !isOre(((net.minecraft.entity.item.EntityItem) o).getEntityItem())) {
                    continue;
                }
                net.minecraft.entity.item.EntityItem e = (net.minecraft.entity.item.EntityItem) o;
                if (inTheMine(e)) {
                    lying += e.getEntityItem().stackSize;
                } else if (!wide && e.posX < x1 && e.posY < y - 1) {
                    shaft += e.getEntityItem().stackSize;
                }
            }
            // Iron from the row beside the ladder can roll into the shaft and fall
            // to the bottom of it. The bot does not go down there after it, and is
            // not marked down for that. One piece is put there to begin with.
            int rolled = shaft - 1;
            String how = clearedAt >= 0 ? String.format("layer cleared in %.1fs", clearedAt / 20.0)
                    : gone + " of " + blocks + " blocks in " + ticks / 20 + "s";
            String fell = wide ? "" : ", " + rolled + " rolled down the ladder shaft";
            return (clearedAt >= 0 && lying == 0 && bag + (wide ? 0 : rolled) >= ore ? "PASS  " : "FAIL  ") + bag
                    + " of " + ore + " iron in the bag, " + lying + " left lying" + fell + ", " + how
                    + ", lowest health " + (int) lowestHealth;
        }

        int timeout() {
            return 20 * (wide ? 260 : 130);
        }
    }

    private static final class SignSpam extends Scenario {
        String name() {
            return "chat: sign spam hidden";
        }

        int timeout() {
            return 100;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -4, 60, -4, 15, 60, 14, stone());
            fill(ws, -4, 61, -4, 15, 66, 14, air());
            place(mp, 5.5, 61, 3.5, false);
        }

        void begin(final Minecraft mc) {
            mc.ingameGUI.getChatGUI().clearChatMessages();
            mc.getIntegratedServer().addScheduledTask(new Runnable() {
                public void run() {
                    MinecraftServer server = mc.getIntegratedServer();
                    EntityPlayerMP mp = server.getConfigurationManager().getPlayerByUsername(mc.thePlayer.getName());
                    WorldServer ws = server.worldServerForDimension(0);
                    IChatComponent[] lines = new IChatComponent[] {new ChatComponentText(""),
                            new ChatComponentText(""), new ChatComponentText(""), new ChatComponentText("")};
                    BlockPos pos = new BlockPos((int) Math.floor(mp.posX), (int) Math.floor(mp.posY) + 3,
                            (int) Math.floor(mp.posZ));
                    mp.playerNetServerHandler.sendPacket(new S33PacketUpdateSign(ws, pos, lines));
                    mp.playerNetServerHandler.sendPacket(new S02PacketChat(
                            new ChatComponentText("chatclean probe ok"), (byte) 1));
                }
            });
        }

        String tick(Minecraft mc, int ticks) {
            if (ticks < 20) {
                return null;
            }
            try {
                if (mc.ingameGUI.getChatGUI().getClass() == net.minecraft.client.gui.GuiNewChat.class) {
                    return "FAIL  ChatClean did not replace the chat gui";
                }
                Field f = net.minecraft.client.gui.GuiNewChat.class.getDeclaredField("chatLines");
                f.setAccessible(true);
                List<?> lines = (List<?>) f.get(mc.ingameGUI.getChatGUI());
                boolean bad = false, probe = false;
                for (Object o : lines) {
                    String text = ((net.minecraft.client.gui.ChatLine) o).getChatComponent().getUnformattedText();
                    if (text.contains("Unable to locate sign at ")) {
                        bad = true;
                    }
                    if (text.equals("chatclean probe ok")) {
                        probe = true;
                    }
                }
                if (bad) {
                    return "FAIL  sign error still in chat";
                }
                if (!probe) {
                    return "FAIL  normal chat did not arrive";
                }
                return "PASS  sign spam hidden, normal chat shown";
            } catch (Exception e) {
                return "FAIL  " + e;
            }
        }
    }

    private static final class CompactChat extends Scenario {
        String name() {
            return "chat: compact repeats";
        }

        int timeout() {
            return 100;
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -4, 60, -4, 15, 60, 14, stone());
            fill(ws, -4, 61, -4, 15, 66, 14, air());
            place(mp, 5.5, 61, 3.5, false);
        }

        void begin(final Minecraft mc) {
            MassiveOsFreakyAddons.config.compactChatEnabled = Boolean.TRUE;
            mc.ingameGUI.getChatGUI().clearChatMessages();
            mc.getIntegratedServer().addScheduledTask(new Runnable() {
                public void run() {
                    MinecraftServer server = mc.getIntegratedServer();
                    EntityPlayerMP mp = server.getConfigurationManager().getPlayerByUsername(mc.thePlayer.getName());
                    mp.playerNetServerHandler.sendPacket(new S02PacketChat(new ChatComponentText("Du kan ikke slaa her!"), (byte) 1));
                    mp.playerNetServerHandler.sendPacket(new S02PacketChat(new ChatComponentText("Du kan ikke slaa her!"), (byte) 1));
                    mp.playerNetServerHandler.sendPacket(new S02PacketChat(new ChatComponentText("Noget andet"), (byte) 1));
                    mp.playerNetServerHandler.sendPacket(new S02PacketChat(new ChatComponentText("Du kan ikke slaa her!"), (byte) 1));
                }
            });
        }

        String tick(Minecraft mc, int ticks) {
            if (ticks < 20) {
                return null;
            }
            try {
                Field f = net.minecraft.client.gui.GuiNewChat.class.getDeclaredField("chatLines");
                f.setAccessible(true);
                List<?> lines = (List<?>) f.get(mc.ingameGUI.getChatGUI());
                int doubled = 0, single = 0, other = 0;
                for (Object o : lines) {
                    String text = ((net.minecraft.client.gui.ChatLine) o).getChatComponent().getUnformattedText();
                    if (text.equals("Du kan ikke slaa her! (2)")) {
                        doubled++;
                    } else if (text.equals("Du kan ikke slaa her!")) {
                        single++;
                    } else if (text.equals("Noget andet")) {
                        other++;
                    }
                }
                if (doubled != 1 || single != 1 || other != 1) {
                    return "FAIL  doubled=" + doubled + " single=" + single + " other=" + other;
                }
                return "PASS  repeat collapsed to (2) and a later run started fresh";
            } catch (Exception e) {
                return "FAIL  " + e;
            }
        }
    }
}
