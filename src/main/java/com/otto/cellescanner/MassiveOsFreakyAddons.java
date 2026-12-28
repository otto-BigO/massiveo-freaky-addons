package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.EventHandler;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

@Mod(modid = MassiveOsFreakyAddons.MODID, name = MassiveOsFreakyAddons.NAME, version = MassiveOsFreakyAddons.VERSION, clientSideOnly = true)
public class MassiveOsFreakyAddons {

    // Mod id stays "cellescanner" so existing config/save files keep loading;
    // the display name is the new hub brand. See HubList.
    public static final String MODID = "cellescanner";
    public static final String NAME = "Massiveo's Freaky Addons";
    public static final String VERSION = "5.1.0";

    public static CelleConfig config;
    public static CelleScanner scanner;
    public static CelleHud hud;
    public static CelleEsp esp;

    /** True once the feature addons have been put on the event bus. */
    private static boolean addonsEnabled = false;
    public static KeyBinding openMenuKey;
    public static KeyBinding autoMineKey;
    public static KeyBinding freecamKey;

    /**
     * The entity the world is actually being drawn around.
     *
     * Every overlay this mod draws positions itself relative to a render
     * origin, and that origin has to be the same one the world used or
     * everything lands at an offset. That is the render view entity, not the
     * player. The two are the same thing almost always, which is why using the
     * player worked for years, and they come apart the moment Freecam detaches
     * the camera: the ESP boxes were left hanging in the sky, adrift by exactly
     * the distance the camera had flown.
     *
     * Falls back to the player, since a null view entity would take every
     * overlay down with it.
     */
    /**
     * Plays whichever alert sound the theme is set to.
     *
     * The setting had been sitting in the config unread, so every alert played
     * note.pling whatever it said. Pitch stays with the caller: the celle
     * countdown rises 1.0, 1.2, 1.5 as it gets closer, and that should keep
     * working whichever sound is chosen.
     *
     * Not every sound in the mod goes through here, on purpose. The tick in the
     * last ten seconds fires once a second and has to stay quiet and short, and
     * the level-up when a celle actually comes free is the payoff and is meant
     * to be its own thing. This is for the alerts.
     */
    public static void playAlert(float volume, float pitch) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || SoundGl.play(Feel.Use.ALARM, volume, pitch)) {
            return;
        }
        String sound = config != null && config.alertSound != null && !config.alertSound.isEmpty()
                ? config.alertSound : "note.pling";
        mc.thePlayer.playSound(sound, volume, pitch);
    }

    public static net.minecraft.entity.Entity renderViewer() {
        Minecraft mc = Minecraft.getMinecraft();
        net.minecraft.entity.Entity view = mc.getRenderViewEntity();
        return view != null ? view : mc.thePlayer;
    }
    public static KeyBinding aimAssistKey;
    public static KeyBinding autoArmourKey;
    public static KeyBinding profileKey;
    public static KeyBinding debugOverlayKey;

    /** Every key of the mod that this edition has. */
    static java.util.List<KeyBinding> keys() {
        java.util.List<KeyBinding> out = new java.util.ArrayList<KeyBinding>();
        for (KeyBinding k : new KeyBinding[] {openMenuKey, autoMineKey, freecamKey, aimAssistKey, autoArmourKey,
                debugOverlayKey, profileKey}) {
            if (k != null) {
                out.add(k);
            }
        }
        return out;
    }

    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        config = new CelleConfig(event.getSuggestedConfigurationFile());
        config.load();
        config.stopBotsUnlessKept();
        // Deletes the machine fingerprint an older build may have written into
        // the config, rather than waiting for some unrelated setting to change.
        config.purgeLicenceFields();
        // Only touches anything on a genuinely fresh install, where it turns
        // every addon off.
        config.applyFirstRun();
        CellePositions.init(event.getSuggestedConfigurationFile().getParentFile());
        StaffWatch.init(event.getSuggestedConfigurationFile().getParentFile());
        Profiles.init(event.getSuggestedConfigurationFile().getParentFile());
        if (!Edition.LITE) {
            ThemeStore.init(event.getSuggestedConfigurationFile().getParentFile());
            BlocksGl.hook();
        }
        MinecraftForge.EVENT_BUS.register(new StaffWatch());
        MinecraftForge.EVENT_BUS.register(new CelleTold());
        CelleTimingLog.init(event.getSuggestedConfigurationFile().getParentFile());
        ChestOrganizerPositions.init(event.getSuggestedConfigurationFile().getParentFile());
        if (!Edition.LITE) {
            ArmorSkins.registerVariants();
        }
    }

    @EventHandler
    public void init(FMLInitializationEvent event) {
        scanner = new CelleScanner();
        hud = new CelleHud();
        esp = new CelleEsp();

        // What both editions have: the key that opens the window, the Auto Mine
        // key, and /celler. The addons themselves go on the bus at the end, the
        // full set in enableAddons() or the Lite set in enableLite().
        MinecraftForge.EVENT_BUS.register(new KeyHandler());
        ClientCommandHandler.instance.registerCommand(new CommandCeller());

        openMenuKey = new KeyBinding("key.cellescanner.menu", Keyboard.KEY_B, "key.categories.cellescanner");
        ClientRegistry.registerKeyBinding(openMenuKey);

        autoMineKey = new KeyBinding("key.cellescanner.automine", Keyboard.KEY_NONE, "key.categories.cellescanner");
        ClientRegistry.registerKeyBinding(autoMineKey);

        if (Edition.LITE) {
            // Lite stops here: the window key, the Auto Mine key, and seven things
            // on the bus. No updater either. The full mod's updater takes the
            // first jar on the newest release, which would swap a Lite install
            // for the full mod; Lite needs releases of its own before it can
            // update itself.
            enableLite();
            return;
        }

        StudioAddon.init();
        MinecraftForge.EVENT_BUS.register(new AutoUpdater());
        ClientCommandHandler.instance.registerCommand(new CommandClearLogouts());
        ClientCommandHandler.instance.registerCommand(new CommandFollow());

        debugOverlayKey = new KeyBinding("key.cellescanner.debug", Keyboard.KEY_F12, "key.categories.cellescanner");
        ClientRegistry.registerKeyBinding(debugOverlayKey);

        // Unbound by default. It is not something to hit by accident, and the
        // keys it takes over while it is on are the ones you walk with.
        freecamKey = new KeyBinding("key.cellescanner.freecam", Keyboard.KEY_NONE, "key.categories.cellescanner");
        ClientRegistry.registerKeyBinding(freecamKey);

        aimAssistKey = new KeyBinding("key.cellescanner.aimassist", Keyboard.KEY_NONE, "key.categories.cellescanner");
        ClientRegistry.registerKeyBinding(aimAssistKey);

        autoArmourKey = new KeyBinding("key.cellescanner.autoarmour", Keyboard.KEY_NONE, "key.categories.cellescanner");
        ClientRegistry.registerKeyBinding(autoArmourKey);

        profileKey = new KeyBinding("key.cellescanner.profile", Keyboard.KEY_P, "key.categories.cellescanner");
        ClientRegistry.registerKeyBinding(profileKey);

        enableAddons();
    }

    /**
     * The Lite edition's addons: the ones in LiteFeatures and what they lean on.
     * Nothing else is put on the bus, so nothing else runs.
     */
    private static void enableLite() {
        if (addonsEnabled) {
            return;
        }
        addonsEnabled = true;

        MinecraftForge.EVENT_BUS.register(scanner);
        MinecraftForge.EVENT_BUS.register(hud);
        MinecraftForge.EVENT_BUS.register(esp);

        MinecraftForge.EVENT_BUS.register(new ChatClean.ChatCleanHandler());
        MinecraftForge.EVENT_BUS.register(new AutoMine());
        // Not in the list of seven, but one of Auto Mine's settings: without it
        // the bag fills with cobblestone and the bot walks to the bin instead.
        MinecraftForge.EVENT_BUS.register(AutoTrash.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new Background());
        MinecraftForge.EVENT_BUS.register(new BotHud());
        MinecraftForge.EVENT_BUS.register(new MineGuide());
        MinecraftForge.EVENT_BUS.register(new FastMine());
        MinecraftForge.EVENT_BUS.register(new AutoFish());
        MinecraftForge.EVENT_BUS.register(new AutoCrate());
        MinecraftForge.EVENT_BUS.register(new FarmBot());
        MinecraftForge.EVENT_BUS.register(new AntiAfk());
    }

    /**
     * Registers all the feature addons on the event bus. Called once at the end of
     * init(). Idempotent - the addonsEnabled guard makes repeat calls a no-op.
     */
    public static void enableAddons() {
        if (addonsEnabled) {
            return;
        }
        addonsEnabled = true;

        MinecraftForge.EVENT_BUS.register(scanner);
        MinecraftForge.EVENT_BUS.register(hud);
        MinecraftForge.EVENT_BUS.register(esp);

        MinecraftForge.EVENT_BUS.register(new ChatClean.ChatCleanHandler());
        MinecraftForge.EVENT_BUS.register(new AntiAfk());
        MinecraftForge.EVENT_BUS.register(new Esp());
        MinecraftForge.EVENT_BUS.register(new EspCape());
        MinecraftForge.EVENT_BUS.register(new SkyGl());
        MinecraftForge.EVENT_BUS.register(new BlocksGl());
        MinecraftForge.EVENT_BUS.register(new FallingGl());
        MinecraftForge.EVENT_BUS.register(new GameGl());
        MinecraftForge.EVENT_BUS.register(new OtherEsp());
        MinecraftForge.EVENT_BUS.register(new PlayerEsp());
        MinecraftForge.EVENT_BUS.register(BlockEsp.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new ChestAlarm());
        MinecraftForge.EVENT_BUS.register(new ArmorSkins());
        MinecraftForge.EVENT_BUS.register(AutoTrash.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new Background());
        MinecraftForge.EVENT_BUS.register(new BotHud());
        MinecraftForge.EVENT_BUS.register(new MineGuide());
        MinecraftForge.EVENT_BUS.register(new MineCeller());
        MinecraftForge.EVENT_BUS.register(new PlayerInfo());
        MinecraftForge.EVENT_BUS.register(new ItemPickupNotify());
        MinecraftForge.EVENT_BUS.register(new PvpMine());
        MinecraftForge.EVENT_BUS.register(new AutoMine());
        MinecraftForge.EVENT_BUS.register(new AutoFish());
        // The instance, not a new one: the key handler and the hub both
        // toggle it, and two of these would fight over the camera.
        MinecraftForge.EVENT_BUS.register(Freecam.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new CelleBuyer());
        MinecraftForge.EVENT_BUS.register(new AutoCrate());
        MinecraftForge.EVENT_BUS.register(AutoArmour.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new FastMine());
        MinecraftForge.EVENT_BUS.register(new ChestOrganizer());
        MinecraftForge.EVENT_BUS.register(PlayerLogger.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new FarmBot());
        MinecraftForge.EVENT_BUS.register(new PathWalker());
        MinecraftForge.EVENT_BUS.register(new AutoFollow());
        MinecraftForge.EVENT_BUS.register(new Look());
        MinecraftForge.EVENT_BUS.register(new ModSignal());
        MinecraftForge.EVENT_BUS.register(new ArmorHud());
        MinecraftForge.EVENT_BUS.register(new Toasts());
        MinecraftForge.EVENT_BUS.register(AimAssist.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new Hearts());
        MinecraftForge.EVENT_BUS.register(new GuiHub.Focus());
        MinecraftForge.EVENT_BUS.register(new BigItems());
        MinecraftForge.EVENT_BUS.register(new PrivateMessages());
        MinecraftForge.EVENT_BUS.register(KillEffects.INSTANCE);
    }
}
