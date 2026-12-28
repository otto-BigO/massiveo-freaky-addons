package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.util.Random;

/**
 * The mine, to mine in by hand, with everything written down:
 *
 *     CELLE_PRACTICE=me ./gradlew gameTest
 *     CELLE_PRACTICE=bot CELLE_PRACTICE_SECONDS=60 ./gradlew gameTest
 *
 * CELLE_MINE=c or CELLE_MINE=b gives the server's own C and B mine instead, both
 * in the same world: /mine c and /mine b go from one to the other, and
 * /mine fyld fills the one you are at.
 *
 * The second puts Auto Mine in the very same mine and closes the game after,
 * so the two can be laid side by side.
 */
@Mod(modid = "cellescanner_practice", name = "CelleScanner practice mine", version = "1", clientSideOnly = true)
public class MinePractice {

    private static final String WORLD = "mineoevelse";
    private static final BlockPos BIN = new BlockPos(55, 61, -691);
    /** Six layers are gone already, so there is a ladder to climb from the first trip. */
    private static final int TOP = 54;

    private final String who = System.getenv("CELLE_PRACTICE");
    private final RealMine real = RealMine.of(String.valueOf(System.getenv("CELLE_MINE")));
    private int stage, ticks;
    private volatile boolean built;

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        if (who != null) {
            MinecraftForge.EVENT_BUS.register(this);
            MinecraftForge.EVENT_BUS.register(MineRecorder.INSTANCE);
        }
    }

    @Mod.EventHandler
    public void starting(net.minecraftforge.fml.common.event.FMLServerStartingEvent e) {
        if (who != null && real != null) {
            e.registerServerCommand(new RealMine.Command());
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) {
            return;
        }
        final Minecraft mc = Minecraft.getMinecraft();
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (stage == 0 && mc.currentScreen instanceof GuiMainMenu) {
            c.autoMineEnabled = c.farmBotEnabled = c.autoTrashEnabled = c.espAddonEnabled = false;
            c.riskSeen = true;
            c.activeMineProfile().areaSet = false;
            delete(new File(mc.mcDataDir, "saves/" + WORLD));
            WorldSettings s = new WorldSettings(0L, WorldSettings.GameType.SURVIVAL, false, false, WorldType.FLAT);
            s.enableCommands();
            mc.launchIntegratedServer(WORLD, WORLD, s);
            stage = 1;
        } else if (stage == 1 && mc.thePlayer != null && mc.getIntegratedServer() != null && ++ticks > 60) {
            final MinecraftServer server = mc.getIntegratedServer();
            final String name = mc.thePlayer.getName();
            server.addScheduledTask(new Runnable() {
                public void run() {
                    build(real, server.worldServerForDimension(0), server.getConfigurationManager().getPlayerByUsername(name), server);
                    built = true;
                }
            });
            stage = 2;
            ticks = 0;
        } else if (stage == 2 && built && ++ticks > 80 && mc.thePlayer != null && mc.thePlayer.onGround) {
            stage = 3;
            ticks = 0;
            if (real != null) {
                real.profile(c.activeMineProfile());
                AutoMine.invalidatePlan();
            }
            MineRecorder.INSTANCE.start();
            if ("bot".equals(who)) {
                mc.inGameHasFocus = true;
                c.autoMineHumanized = !"standard".equalsIgnoreCase(System.getenv("CELLE_PRACTICE_MODEL"));
                String seed = System.getenv("CELLE_PRACTICE_SEED");
                HumanModel.seed(seed == null ? 20261220L : Long.parseLong(seed));
                HumanModel.reset();
                AutoMine.invalidatePlan();
                c.autoMineEnabled = true;
            } else {
                say(mc, "\u00a7aOptagelsen k\u00f8rer. Min som du plejer, gerne 10-15 minutter.");
                say(mc, "\u00a77Er tasken fuld, s\u00e5 h\u00f8jreklik p\u00e5 skraldespand-skiltet oppe p\u00e5 kanten.");
                say(mc, "\u00a77Luk bare spillet, n\u00e5r du er f\u00e6rdig. Alt bliver gemt.");
            }
        } else if (stage == 3) {
            String s = System.getenv("CELLE_PRACTICE_SECONDS"), first = System.getenv("CELLE_PRACTICE_SAY");
            if (first != null && ticks == 300) { // fifteen seconds in, for trying a command without hands
                mc.thePlayer.sendChatMessage(first);
            }
            if (s != null && ++ticks > Integer.parseInt(s) * 20) {
                stage = 4;
                c.autoMineEnabled = false;
                MineRecorder.INSTANCE.stop();
                mc.shutdown();
            }
        }
    }

    private static void say(Minecraft mc, String s) {
        mc.thePlayer.addChatMessage(new ChatComponentText(s));
    }

    private static void build(RealMine real, WorldServer ws, EntityPlayerMP mp, MinecraftServer server) {
        server.setDifficultyForAllWorlds(EnumDifficulty.PEACEFUL);
        ws.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
        ws.getGameRules().setOrCreateGameRule("doDaylightCycle", "false");
        ws.setWorldTime(6000);
        if (real != null) {
            for (RealMine m : RealMine.values()) {
                m.build(ws);
                m.fill(ws, m.top - 6); // so there is a ladder to climb from the first trip
            }
        } else {
            BotGameTest.mine(ws, TOP);
            ore(ws);
            TileEntitySign sign = (TileEntitySign) ws.getTileEntity(BIN);
            sign.signText[1] = new ChatComponentText("Skraldespand");
            sign.markDirty();
            ws.markBlockForUpdate(BIN);
        }
        mp.setGameType(WorldSettings.GameType.SURVIVAL);
        mp.inventory.clear();
        ItemStack pick = new ItemStack(Items.iron_pickaxe);
        pick.setTagCompound(new NBTTagCompound());
        pick.getTagCompound().setBoolean("Unbreakable", true);
        mp.inventory.mainInventory[0] = pick;
        // Four places free, so the bag is full every few minutes and not once an hour.
        String free = System.getenv("CELLE_PRACTICE_FREE");
        for (int i = 1 + (free == null ? 4 : Integer.parseInt(free)); i < 36; i++) {
            mp.inventory.mainInventory[i] = new ItemStack(Items.paper, 64);
        }
        mp.inventory.currentItem = 0;
        mp.inventoryContainer.detectAndSendChanges();
        mp.setHealth(20f);
        mp.getFoodStats().addStats(20, 20f);
        if (real != null) {
            real.rim(mp);
            return;
        }
        mp.playerNetServerHandler.setPlayerLocation(45.5, 61, -686.5, 0f, 20f);
    }

    /** One in twelve is iron. The same ones every time, so that two goes can be compared. */
    private static void ore(WorldServer ws) {
        Random r = new Random(5);
        for (int y = TOP; y >= 42; y--) {
            for (int x = 34; x <= 55; x++) {
                for (int z = -685; z <= -683; z++) {
                    ws.setBlockState(new BlockPos(x, y, z),
                            (r.nextInt(12) == 0 ? Blocks.iron_ore : Blocks.cobblestone).getDefaultState(), 2);
                }
            }
        }
    }

    /** The bin: a chest that forgets what is put in it, as on the server. */
    @SubscribeEvent
    public void onClick(PlayerInteractEvent e) {
        if (real != null) {
            if (RealMine.clicked(e)) {
                e.setCanceled(true);
            }
            return;
        }
        if (e.world.isRemote || e.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || !BIN.equals(e.pos)) {
            return;
        }
        e.setCanceled(true);
        e.entityPlayer.displayGUIChest(new InventoryBasic("Skraldespand", true, 54));
    }

    /** Nobody goes hungry, and a mine that is empty fills up again with whoever is in it on the rim. */
    @SubscribeEvent
    public void onServer(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.player.worldObj.isRemote || !built || e.player.ticksExisted % 100 != 0) {
            return;
        }
        EntityPlayer p = e.player;
        p.getFoodStats().addStats(20, 1f);
        WorldServer ws = (WorldServer) p.worldObj;
        if (real != null) {
            for (RealMine m : RealMine.values()) {
                if (m.empty(ws)) {
                    m.rim((EntityPlayerMP) p);
                    m.fill(ws, m.top);
                }
            }
            return;
        }
        for (int x = 34; x <= 55; x++) {
            for (int z = -685; z <= -683; z++) {
                if (!ws.isAirBlock(new BlockPos(x, 42, z))) {
                    return;
                }
            }
        }
        ((EntityPlayerMP) p).playerNetServerHandler.setPlayerLocation(45.5, 61, -686.5, 0f, 20f);
        ore(ws);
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
}
