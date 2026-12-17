package com.otto.cellescanner;

import net.minecraft.block.BlockLadder;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.BlockPos;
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
        scenarios.add(new TrappedInAPit());
        scenarios.add(new TwoLayers());
        scenarios.add(new LayerWithPits());
        scenarios.add(new FellInAHole());
        scenarios.add(new DeepShaft());
        scenarios.add(new TrenchAcross());
        scenarios.add(new Iron(false));
        scenarios.add(new Iron(true));
        if (!Edition.LITE) {
            scenarios.add(new SettingsScreens());
            scenarios.add(new FigureEsp());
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

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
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
        mp.inventoryContainer.detectAndSendChanges();
        mp.fallDistance = 0f;
        mp.playerNetServerHandler.setPlayerLocation(x, y, z, 0f, 0f);
    }

    /**
     * The default mine as it stands on FreakyVille: box 34..55 x 42..60 x
     * -685..-683, a ladder wall up x=33, the rim at feet level 61, the deposit
     * sign where the bot expects it. Everything above {@code topLayer} is
     * already mined.
     */
    private static void mine(WorldServer ws, int topLayer) {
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

    /**
     * Plain mining, nothing in the way: a whole layer and the start of the next.
     * This is the bot's day job, and the number every other change is held against.
     */
    private static final class TwoLayers extends HoleScenario {
        private int firstDone = -1;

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
                return String.format("PASS  first layer in %.1fs, 20 blocks into the second %.1fs later, "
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
    private static final class FigureEsp extends Scenario {
        private net.minecraft.client.entity.EntityOtherPlayerMP behind, gone;
        private String mode;
        private boolean all, skins, logger;

        String name() {
            return "full: figure esp";
        }

        void build(WorldServer ws, EntityPlayerMP mp) {
            fill(ws, -6, 60, -6, 20, 60, 24, stone());
            fill(ws, -6, 61, -6, 20, 72, 24, air());
            fill(ws, 0, 61, 9, 12, 64, 9, stone()); // the wall
            place(mp, 5.5, 61, 4.5, false);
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
            c.espAllPlayers = true;
            c.armorSkinsEnabled = true;
            c.playerLoggerEnabled = true;
            behind = body(mc, "Bag_Muren", 4.0, 13.5, Items.diamond_sword);
            mc.theWorld.addEntityToWorld(-4242, behind);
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
            c.espAllPlayers = all;
            c.armorSkinsEnabled = skins;
            c.playerLoggerEnabled = logger;
            if (behind != null) {
                mc.theWorld.removeEntityFromWorld(-4242);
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
            } else if (ticks == 50) {
                behind.swingItem();
                mc.thePlayer.rotationYaw = 0f;
            } else if (ticks == 60) {
                String off = (flag(EspModels.class, "armourBroken") ? " armour" : "")
                        + (flag(EspModels.class, "itemBroken") ? " held item" : "");
                return (off.isEmpty() ? "PASS  " : "FAIL  switched off:" + off + ". ") + "1 picture in run/screenshots";
            }
            return null;
        }

        int timeout() {
            return 20 * 20;
        }
    }

    private static final class SettingsScreens extends Scenario {
        private final StringBuilder wrong = new StringBuilder();
        private Integer show, theme;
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
            theme = c.autoMineOutlineTheme;
            collect = c.autoMineCollectDrops;
            loose = c.autoMineCollectLoose;
            c.autoMineOutline = Integer.valueOf(0);
            c.autoMineOutlineTheme = Integer.valueOf(0);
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
            c.autoMineOutlineTheme = theme;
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
                    expect(Integer.valueOf(2).equals(c.autoMineOutlineTheme), "Farver did not step through the sets");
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
                        MassiveOsFreakyAddons.config.autoMineOutlineTheme = Integer.valueOf(set);
                        mc.gameSettings.thirdPersonView = set % 2 == 0 ? 1 : 0;
                    } else if (k % 70 == 45) {
                        net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir,
                                "outline-" + (set + 1) + "-" + MineOverlay.THEMES[set].name.toLowerCase() + ".png",
                                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    }
                } else if (k >= 0 && set == MineOverlay.THEMES.length && k % 70 == 0) {
                    MassiveOsFreakyAddons.config.autoMineOutlineTheme = Integer.valueOf(0);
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
}
