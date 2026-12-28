package com.otto.cellescanner;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Simple JSON-backed config:
 * {
 *   "enabled": true,
 *   "minHours": 1,
 *   "maxHours": 10,
 *   "maxHudEntries": 10,
 *   "notify": true
 * }
 *
 * hudX/hudY are persisted too so the draggable HUD remembers its position.
 */
public class CelleConfig {

    private final transient File file;
    private final transient Gson gson = new GsonBuilder().setPrettyPrinting().create();

    /**
     * True until the first run has been handled. A fresh install starts with
     * every addon switched off, so nothing begins doing things to your game
     * before you have asked for it.
     *
     * Marked on the config rather than by changing each default, because the
     * defaults are also what an older config falls back to for a field that did
     * not exist when it was written. Flipping those to false would have
     * switched features off for people who already had them on.
     */
    public boolean firstRun = true;

    public boolean enabled = true;
    public int minHours = 1;
    public int maxHours = 10;
    public int maxHudEntries = 6;
    public boolean notify = true;
    public int hudX = 10;
    public int hudY = 10;
    public boolean espEnabled = true;

    // Optional HUD display info - configurable via the in-game Settings screen.
    public boolean showSeconds = true;
    public boolean showOwner = true;
    public boolean showStatusTag = true;
    public boolean showDistance = false;
    public boolean hideBuyableCeller = false;
    public boolean espLabels = true;
    public double espMaxDistance = 64.0;

    /** Passive timing measurement for the sign countdown. Records only. */
    public boolean timingLogEnabled = true;

    // Anti-AFK addon: periodically performs a tiny action so the server's
    // idle-timer never trips. Off by default. (Kept in this shared config file
    // - the mod id is still "cellescanner" - so all addons persist together.)
    public boolean antiAfkEnabled = false;
    public int antiAfkIntervalSeconds = 30;
    public boolean antiAfkSwing = true;
    public boolean antiAfkRotate = true;
    public boolean antiAfkJump = false;
    // Strafes a step to the right and back to the original spot - actually
    // moves the player, which stricter idle checks want, without drifting away.
    public boolean antiAfkStrafe = false;

    // ESP addon: draws an outline through walls around players, coloured by who
    // they are to you. Friends are a manual name list (bandeMembers, the old
    // name kept so saved lists carry over).
    public boolean espAddonEnabled = true;
    // When on, the ESP boxes EVERY player, not just friends and vagter.
    public boolean espAllPlayers = false;
    public String espMode = "2D"; // "2D", "Corners", "3D", "Outline", "Glow", "Figure"

    /**
     * The keys this addon used before it was renamed from Bande ESP to ESP.
     *
     * Boxed, so "the file does not have this" is distinguishable from "it is
     * set to false". They are read once and then set to null, which drops them
     * from the file on the next save, so an existing setup carries across
     * without the old names hanging around forever.
     *
     * Gson 2.2.4 ships with 1.8.9 and predates @SerializedName(alternate), so
     * this is done by hand rather than with an annotation.
     */
    public Boolean bandeEspEnabled;
    public String bandeEspMode;
    public Boolean bandeEspAll;
    public Boolean bandeAutoTeam;
    public List<String> bandeMembers = new ArrayList<String>();

    /** An older list of friends. Read once, into the one above. */
    public Set<String> friendsList;

    // Chest Alarm addon: watches chat for a keyword (the server's chest-alarm
    // line) and, when it appears, flashes a small on-screen notification and
    // plays a note-block sound.
    public boolean chestAlarmEnabled = true;
    public boolean chestAlarmToast = true;
    public boolean chestAlarmSound = true;
    public String chestAlarmKeyword = "CHEST-ALARM";

    // Armor Skins addon: shows the server's protection-level armor with the
    // MesterHolm-style textures so you can tell iron/diamond P1-P4 apart on
    // players, without the rest of that texture pack. Detected the same way the
    // pack does: the Protection enchant level (enchant id 0) on the armor.
    public boolean armorSkinsEnabled = true;
    // Which bundled texture set the armor skins use: "mesterholm" (FreakyVille)
    // or "hypixel" (SkyBlock-style). Both live under textures/models/armor/<pack>/.
    public String armorSkinPack = "mesterholm";

    // Mine Celler addon: your own/co-owned/invited celle ids, captured from the
    // server's "/ce find <you>" chat reply, highlighted with a gold ESP box so
    // you can find your celler among everything else.
    public boolean mineCellerEspEnabled = true;
    public List<String> myCelleIds = new ArrayList<String>();
    /** Say so a day and three hours before one of your own celler runs out. */
    public boolean myCelleWarn = true;
    /** How far that has been said, for each of your celler. See MyCelleWatch. */
    public java.util.Map<String, Integer> myCelleWarned = new java.util.HashMap<String, Integer>();
    /** The profile in use, or empty. */
    public String profile = "";
    /** Logout boxes: how long they stay, in minutes. */
    public int loggerKeepMinutes = 15;
    /** A bubble when somebody with a box comes back. */
    public boolean loggerBack = true;
    /** A bubble when somebody logs out near you. */
    public boolean loggerLeft = false;
    /** A sound when somebody whose figure is near, or looked at, is on again. */
    public boolean loggerSound = true;

    // Gange screen: quietly run "/ce info <id>" for scanned celler we don't yet
    // know the gang (corridor) of, learn it from the reply, and group every
    // remembered celle by gang with its live timer. The auto-queries are hidden
    // from chat and throttled; turning this off keeps the screen but stops it
    // filling in new gange on its own. Boxed Boolean so a config written before
    // this field existed loads as null (-> default on) rather than false.
    public Boolean gangAutoQuery = Boolean.TRUE;

    // Auto-update: on launch, check the GitHub repo's latest release and, if
    // newer, download the jar into the mods folder so a restart applies it.
    public boolean autoUpdateEnabled = true;

    // When on, the updater also considers pre-release (test) builds, not just
    // stable releases - so you can ride the test channel. Off by default; a
    // stable release always beats a pre-release of the same version number.
    public boolean autoUpdatePreRelease = false;

    // Player Info addon: shift + right-click a player to see their equipped
    // armor + enchants (and, later, command-derived info) in a popup menu.
    // Boxed Boolean so a config written before this field existed loads as null
    // (-> default on) rather than false.
    public Boolean playerInfoEnabled = Boolean.TRUE;
    /** Only the bubble in the corner, and not the window. */
    public boolean playerInfoBubble = false;

    // Item pickup log: a small "+N Item" notification that fades out when items
    // enter your inventory (SkyHanni style). Position is boxed so null = "use the
    // default spot (bottom-right)"; set once dragged in the HUD editor.
    public Boolean itemPickupEnabled = Boolean.TRUE;
    public Integer itemPickupX = null;
    public Integer itemPickupY = null;

    // PvP Mine watcher: a HUD with the drop-timer sign, and an alert when another
    // player is inside the mine area (in render distance). Position boxed the same
    // way (null = default, bottom-left).
    public boolean pvpMineEnabled = false;
    public Boolean pvpMineAlert = Boolean.TRUE;
    public Integer pvpMineX = null;
    public Integer pvpMineY = null;

    // Auto Mine addon: automation (like Anti-AFK). Off by default; use only where
    // the server allows it. Mines a fixed mine box, returns to a deposit point
    // when the inventory is full, and resumes when the mine resets.
    public boolean autoMineEnabled = false;

    // Custom Auto Mine area: two corners the player picks in-game (right-click
    // each). When mineAreaSet is true the bot mines this box instead of the
    // built-in default one, and the box outline is drawn in the world.
    /**
     * Named mines. Each one carries its own area and its own shop, deposit and
     * iron positions, so switching mine is picking a profile rather than
     * re-teaching the bot every location.
     */
    public List<MineProfile> mineProfiles = new ArrayList<MineProfile>();
    public int mineProfileIndex = 0;

    public boolean mineAreaSet = false;
    public int mineAreaX1, mineAreaY1, mineAreaZ1;
    public int mineAreaX2, mineAreaY2, mineAreaZ2;
    public int mineAreaDim = 0;

    // Crazy mode: raw performance - instant snap aiming (no humanized easing)
    // and no wait-until-facing walk gate. Faster, but looks robotic.
    public boolean autoMineCrazy = false;

    // Humanized mode: use sampled turn episodes from Otto's recording to match
    // human mining behavior (median yaw change 10.9° vs bot 4.1°).
    public boolean autoMineHumanized = false;
    /** Right up against the block, sneaking, so what drops is picked up. */
    public boolean autoMineClose = false;

    // Auto Mine tunables (GUI: Auto Mine -> Indstillinger -> Finjustering).
    // How close (blocks) the bot walks to a block before it stops and mines it.
    public double autoMineApproachDist = 2.7;
    // Mining reach (blocks). Capped GUI-side to a legit value - do not exceed
    // vanilla or anti-cheat flags it.
    public double autoMineReach = 4.5;
    // Swap/discard a pickaxe once its remaining durability is <= this (0 = use
    // it until it breaks).
    /**
     * Swap the pickaxe once it drops below this share of its own durability.
     * Zero means use it until it breaks.
     *
     * This replaced a flat number of durability points, which quietly ruled out
     * whole kinds of pickaxe: gold only has 33 durability in total, so any
     * threshold above 33 meant a brand new gold pickaxe was never good enough.
     */
    public Integer autoMinePickaxeMinPercent = Integer.valueOf(0);
    /** Kept only to migrate the old points-based value across. */
    public int autoMinePickaxeMin = 0;
    // Whether to detour to pick up our own dropped iron while mining. Nullable
    // so an older config (key absent) defaults to ON, not the Gson-Unsafe false.
    /**
     * Which pickaxes the bot is allowed to mine with. These used to be fixed in
     * code: iron, gold and diamond in, wood and stone out. The defaults keep
     * that, so nothing changes until you say otherwise.
     */
    public Boolean autoMineUseWooden = Boolean.FALSE;
    public Boolean autoMineUseStone = Boolean.FALSE;
    public Boolean autoMineUseIron = Boolean.TRUE;
    public Boolean autoMineUseGolden = Boolean.TRUE;
    public Boolean autoMineUseDiamond = Boolean.TRUE;
    public Boolean autoMineCollectDrops = Boolean.TRUE;
    // Command sent to leave the mine when inventory is 100% full of iron ore.
    public String autoMineLeaveCommand = "/spawn";
    public Boolean autoMineHumanizedDelays = Boolean.TRUE;
    public Boolean autoMineAimJitter = Boolean.TRUE;
    public Boolean autoMineStaffAlert = Boolean.TRUE;
    public Boolean autoMineStaffDisconnect = Boolean.FALSE;
    public Boolean autoMineSmartScaffold = Boolean.TRUE;
    /**
     * Also fetch iron ore lying in the mine with nobody near it, not only what
     * the bot mined itself. Off unless asked for: the bot was built to leave
     * other players' iron alone, and iron somebody has walked away from may
     * still be iron they are coming back for.
     */
    public Boolean autoMineCollectLoose = Boolean.FALSE;
    /** The bag is full of iron and there is nowhere to put it: leave the server (true) or only stop. */
    public Boolean autoMineFullLogOff = Boolean.TRUE;
    /** What Auto Mine draws in the world: 0 everything, 1 only the block and the iron, 2 nothing. */
    public Integer autoMineOutline = Integer.valueOf(0);
    /** Switch off after this many minutes, or this much iron. 0 is never, as in the ones below. */
    public int autoMineStopMinutes = 0;
    public int autoMineStopIron = 0;
    /** The colours it is drawn in: an index into MineOverlay.THEMES. */
    public Integer autoMineOutlineTheme = Integer.valueOf(0);
    /** Only who to begin with. The list itself is StaffList, in a file of its own. */
    public List<String> staffList = new ArrayList<String>();
    /** Find new staff, and those who stop, by the ranks in the chat. */
    public boolean staffAuto = true;
    /** Say so when it does. */
    public boolean staffTell = true;
    /**
     * Guess at staff from rank words when the roster has no match. Off, because
     * it used to test the username for "vagt", "mod" and "admin" as plain
     * substrings and marked ordinary players as guards. With it on the guessing
     * only ever looks at a bracketed rank the server assigned.
     */
    public Boolean vagtGuessByRank = Boolean.FALSE;

    // Celle Buyer. Off by default, this only runs when switched on.
    public boolean celleBuyerEnabled = false;
    /** Rotation goes in the packet only, the camera does not move. */
    public boolean celleBuyerSilentAim = true;
    /** Unlocks reach past vanilla, so you can stand back out of the crowd. */
    public boolean celleBuyerExtendedReach = false;
    /** Only used when extended reach is on, otherwise reach is held at vanilla. */
    public float celleBuyerReach = 5.0f;
    /** Start clicking this long before the predicted flip. */
    public int celleBuyerPreClickMs = 250;
    public int celleBuyerClickIntervalMs = 100;
    /** How far ahead of a predicted expiry to start tracking a celle. */
    public int celleBuyerArmSeconds = 60;
    /**
     * Only predict from a countdown this client watched change. Without it the
     * sign may have been read partway through a step and the anchor is early by
     * up to a full twenty minutes.
     */
    public boolean celleBuyerOnlyConfirmed = true;
    /**
     * Only buy celler on the list. On by default, because an addon that claims
     * whatever happens to free up next to you is not something to leave running.
     * An empty list with this on buys nothing, which is the safe way round.
     */
    public boolean celleBuyerUseWhitelist = true;
    /** Picked celle ids, stored uppercase so the sign's own casing does not matter. */
    public List<String> celleBuyerWhitelist = new ArrayList<String>();
    public Boolean majesticaEnabled = Boolean.TRUE;
    public String majesticaSelectedWeaponId = "";
    public Boolean freecamEnabled = Boolean.TRUE;
    public double freecamSpeed = 1.5;
    /** 0 stops dead, 1 glides a little, 2 a lot. */
    public int freecamGlide = 1;
    /** Forwards is where you look, up and down too. */
    public boolean freecamFollowLook = true;
    /** The bots (Auto Mine, Auto Følg...) keep walking while the camera flies. */
    public boolean freecamBots = false;
    /** The small movements in the window. */
    public boolean hubMotion = true;


    // Debug: dumps the contents of the "Flip!" GUI to chat (for building the flip
    // case-opening addon). Off by default.
    public Boolean debugEnabled = Boolean.FALSE;
    // When debugEnabled is on, also mirror every debug message to massiveo_debug.log
    // in the config directory. Off by default so the file isn't created unless wanted.
    public Boolean debugLogEnabled = Boolean.FALSE;
    public boolean debugOverlayEnabled = false;
    public int debugX = 6;
    public int debugY = 6;


    // Granular HUD and Timer Alert Settings
    public float hudFontScale = 1.0f;
    public float debugScale = 1.0f;
    public float armorHudScale = 1.0f;
    public float itemPickupScale = 1.0f;
    public float pvpMineScale = 1.0f;
    public float mineTrackerScale = 1.0f;
    public boolean mineTrackerEnabled = true;
    public int mineTrackerX = 10;
    public int mineTrackerY = 120;
    public int ironPerDbRatio = 64;

    public boolean autoTrashEnabled = true;
    public boolean trashBlocks = true;
    public boolean alert2mEnabled = true;
    public boolean alert1mEnabled = true;
    public boolean alert30sEnabled = true;
    public boolean alert10sEnabled = true;

    /** The one line about playing for you has been read. Shown once, the first time the window opens. */
    public boolean riskSeen = false;

    /** Cards in the corner of the screen when something happens. */
    public boolean toastsEnabled = true;

    /** Gentagne beskeder i chatten samles paa en linje med et tal. */
    public Boolean compactChatEnabled = Boolean.TRUE;

    /** A sound and a desktop note when a bot stops while the game is in the background. */
    public boolean botStopAlert = true;

    /** The box with the running bots and what they are doing. */
    public boolean botHudEnabled = true;
    public Integer botHudX = null;
    public Integer botHudY = null;

    // Aim Assist: pulls the crosshair towards a player while you fight. Off by
    // default, and it takes a setting of its own to make it stronger.
    public boolean aimAssistEnabled = false;
    /** How wide a cone in front of you counts, in degrees. */
    public int aimAssistFov = 70;
    /** Blocks. */
    public double aimAssistRange = 4.0;
    /** 1 to 100. */
    public int aimAssistStrength = 35;
    public boolean aimAssistVertical = true;
    public boolean aimAssistOnlyClicking = true;
    public boolean aimAssistWeaponOnly = true;
    public boolean aimAssistPlayers = true;
    public boolean aimAssistMobs = false;
    /** Click assist: clicks along with you while the crosshair is on them. */
    public boolean aimAssistClicks = false;
    /** Clicks a second, yours and its own together. As many as you like. */
    public int aimAssistCps = 12;
    /** A short let-go of W after a hit, so the next hit has sprint knockback again. */
    public boolean aimAssistWTap = false;
    /** 1.8.9 block-hit: a short block with the sword after each hit that counts. */
    public boolean aimAssistBlockHit = false;
    /** With block-hit: also block when somebody swings at you. */
    public boolean aimAssistBlockWhenHit = true;

    /** Auto Armour: how fast, see AutoArmour.SPEEDS, and in which order, see AutoArmour.ORDERS. */
    public int autoArmourSpeed = 1, autoArmourOrder = 0;
    /** One piece for each press, instead of all of it. */
    public boolean autoArmourOnOne = false, autoArmourOffOne = false;
    /** Off into the bag, even with room in the hotbar. */
    public boolean autoArmourToBag = false;
    /** Back to what was held, and a bubble when it is done. */
    public boolean autoArmourBack = true, autoArmourTell = true;
    /** Locks on to somebody behind a wall too, not only who can be seen. */
    public boolean aimAssistThroughWalls = false;
    /** How who it is locked on to is shown: 0 not, 1 figure, 2 outline, 3 pulsing outline. */
    public int aimAssistMark = 1;
    /** A ring on the ground at the reach it locks on at. */
    public boolean aimAssistRing = true;

    /** Gå til celle and Auto Følg stop when a menu is opened, instead of waiting. */
    public boolean pathStopOnMenu = true;
    /** ...and when another player hits you. */
    public boolean pathStopOnHit = true;

    // Kill effects: drawn on your own screen only, nothing is sent.
    public boolean killFxEnabled = false;
    /** Index into KillEffects.MODES. */
    public int killFxMode = 0;
    /** How many particles, in percent of normal. */
    public int killFxAmount = 100;
    public boolean killFxSound = true;
    public boolean killFxBanner = true;
    public boolean killFxShake = false;

    /** The theme in use, a folder in massiveo_themes. Null until there has been a start with themes. */
    public String theme = null;

    // From before there were themes, read once to make one: this and the opacity below, the
    // ESP colours and glow, and (outside Lite, which still uses it) the Auto Mine set.
    public int themeAccentColor = Style.PRESETS[0];
    /** How solid windows and HUD boxes are. */
    public float themeBgAlpha = 0.80f;
    /** Set once the window has had the newer look: 80% background and small. */
    public boolean lookV2 = false;
    /** The window lists what is switched on, beside itself. */
    public boolean hubShowActive = true;
    /** The window hides the chat and the scoreboard while it is open. */
    public boolean hubFocus = true;
    /** A bubble for a private message, which can be clicked to answer. */
    public boolean privateMessages = true;
    /** Player heads, diamond blocks, enchanted armour and swords, and the list are drawn this many times as large on the ground. */
    public boolean bigItemsEnabled = false, bigItemsHeads = true, bigItemsDiamond = true, bigItemsArmour = true, bigItemsSwords = true;
    /** See {@link BigList}. */
    public List<String> bigItemsList = new ArrayList<String>();
    public int bigItemsSize = 3;
    /** How big the window and its text are: 0 small, 1 normal, 2 large. */
    public int hubSize = 0;
    /** "da" or "en". */
    public String language = "da";
    public String alertSound = "note.pling"; // note.pling, random.levelup, random.orb, random.click

    /**
     * The measured length of one celle countdown step, in milliseconds.
     *
     * Learned from steps this client watches happen, and saved so a new session
     * starts from what the last one worked out rather than from a guess. See
     * CelleGrid.
     */
    public long gridPeriodMs = CelleGrid.DEFAULT_PERIOD_MS;
    /** How far past each twenty minutes the signs step, when that is not what it was when this was written. */
    public long gridPhaseMs = CelleGrid.PHASE_MS;
    /** What the list says: 0 how long there is left, 1 what time it is then, 2 both. */
    public int celleTime = 2;
    /** Only celler from this block, "BPRE", or all of them when it is empty. */
    public String celleBlock = "";
    /** The alarm is for everything on the list, not only the celler the player follows. */
    public boolean celleAlarmAll = true;

    /**
     * How long Celle Buyer keeps clicking a sign that is overdue, in seconds.
     *
     * The predicted moment is when to *start*, never when to stop: only the
     * sign itself can say the celle is free. This is the backstop for a sign
     * that never flips at all, so the addon does not click one square forever.
     */
    public int celleBuyerMaxOverrunSeconds = 120;

    // Custom ESP Colors
    public int espColorBande = 0x00A2FF; // Blue
    public int espColorVagt = 0x00FF88;  // Green
    public int espColorOther = 0xFF3366; // Red

    // What the player ESP draws besides the box. Off until chosen.
    public boolean espChams = false;
    /** Hearts over other players' heads. */
    public boolean heartsEnabled = true;
    public boolean heartsThroughWalls = false;
    /** The amount as a number beside the hearts. */
    public boolean heartsNumber = false;
    public int heartsRange = 32;
    /** Auto Follow stops this many blocks from who it follows. */
    public int followDistance = 2;
    /** Gå til celle: a line on the ground along the route. */
    public boolean pathLine = true;
    /** Mod-brugere: blink a skin layer so others with the mod see you . On unless turned off. */
    public boolean modSignalSend = true;
    /** Whether the player has been told it is on, or has set it themselves. Nothing is sent before that. */
    public boolean modSignalTold = false;
    /** Mod-brugere: watch the others for it. */
    public boolean modSignalFind = true;
    /** Mod-brugere: a small mark over their name. */
    public boolean modSignalTag = true;
    public boolean espTracers = false;
    public boolean espArrows = false;
    public boolean espArmor = false;
    public boolean espFill = false;
    public int espGlowColor = -1; // -1 is the colour of the player
    public boolean espHurtFlash = false;
    public boolean espMobs = false;
    public boolean espAnimals = false;
    public boolean espItems = false;
    public boolean espOtherNames = true;
    public int espOtherRange = 48;

    // Blok ESP. The blocks are written like the entries on the drop list.
    public boolean blockEspEnabled = false;
    public List<String> blockEspBlocks = new ArrayList<String>(BlockEsp.DEFAULTS);
    public boolean blockEspItems = false;
    public boolean blockEspLabels = true;
    public boolean blockEspTracers = false;
    public int blockEspRadius = 48;


    // Armor HUD: shows your equipped armor pieces + durability on screen, with a
    // red warning when a piece drops below armorHudWarnPercent.
    public boolean armorHudEnabled = true;
    public int armorHudX = 5;
    public int armorHudY = 140;
    public int armorHudWarnPercent = 10;

    // Celle ids the user specifically wants watched/highlighted - reported
    // to the bot alongside every scan so it always shows them on the shared
    // dashboard regardless of the minHours/maxHours window, and can trigger
    // a separate one-off alert when one becomes available/imminent. Set via
    // /celler special or the GUI screen.
    public List<String> specialCelleIds = new ArrayList<String>();

    // Auto Fish Addon
    public boolean autoFishEnabled = false;
    /** Ticks from a catch to the next cast. */
    public int autoFishCastTicks = 20;
    /** Seconds without a bite before it casts again. */
    public int autoFishWaitSeconds = 40;
    /** Leave a rod alone with this much of it left, in percent. 0 uses it up. */
    public int autoFishRodPercent = 0;
    public int autoFishStopMinutes = 0;
    public int autoFishStopCount = 0;
    public boolean autoFishStopFull = false;

    // Auto Crate Addon
    public boolean autoCrateEnabled = false;
    /** Ticks between one crate and the next. */
    public int autoCratePauseTicks = 0;
    public int autoCrateStopCount = 0;
    public boolean autoCrateStopFull = false;

    // Fast Mine Addon
    public boolean fastMineEnabled = false;

    // Celle Expiry Alerts Addon
    public boolean celleExpiryAlertsEnabled = true;

    // Player Nameplate ESP Addon
    /**
     * Nametag ESP. Off by default now that it is actually registered: it used
     * to default on while being dead code, so switching it on would have turned
     * tags on for everyone who had never asked for them.
     */
    public boolean playerEspEnabled = false;
    /** Draw tags through walls. Off means they behave like vanilla ones. */
    public Boolean nameEspThroughWalls = Boolean.TRUE;
    /** Colour the tag by whether they are bande, a vagt, or nobody in particular. */
    public Boolean nameEspColorByRelation = Boolean.TRUE;
    /** Only draw tags for people worth watching, rather than every player. */
    public Boolean nameEspOnlyKnown = Boolean.FALSE;
    /** Stop drawing past this many blocks. 0 means no limit. */
    public int nameEspMaxDistance = 0;
    /**
     * How fast the tag grows with distance, as a divisor: bigger means slower.
     * The tag never shrinks below its normal size, it only grows, which is what
     * keeps a far-off name readable instead of collapsing into a smudge.
     */
    public int nameEspScaleDivisor = 8;
    /** Every player's name shown, sneaking or not, also with the ESP tags off. */
    public boolean nameEspAlways = false;
    /** Names on a solid dark card with a coloured line under, so they never sink into the world. */
    public boolean nameEspSolid = true;

    // Chest Organizer Addon
    public boolean chestOrganizerEnabled = true;
    /** How a chest gets its icon: 0 shift + left click, 1 left click, 2 not at all. */
    public int chestPick = 0;
    /** Bots that were on stay on after a restart or a new server. */
    public boolean keepBots = true;

    /** Switches the bots off, unless they are to carry on. */
    void stopBotsUnlessKept() {
        if (keepBots) {
            return;
        }
        autoMineEnabled = false;
        farmBotEnabled = false;
        autoFishEnabled = false;
        autoCrateEnabled = false;
        antiAfkEnabled = false;
        celleBuyerEnabled = false;
        save();
    }

    // Player Logger Addon
    public boolean playerLoggerEnabled = true;

    // Farm Bot Addon
    public boolean farmBotEnabled = false;
    /** The rest can be null: from a config that did not have them. All on then. */
    public Boolean farmWheat = Boolean.TRUE;
    public Boolean farmCarrots = Boolean.TRUE;
    public Boolean farmPotatoes = Boolean.TRUE;
    public Boolean farmWart = Boolean.TRUE;
    public Boolean farmReplant = Boolean.TRUE;
    public Boolean farmPickUp = Boolean.TRUE;
    /** Walk between the places below when there is nothing left to do at one. */
    public Boolean farmTravel = Boolean.TRUE;
    /** Minutes between rounds. */
    public int farmPauseMinutes = 5;
    public List<FarmSpot> farmSpots = new ArrayList<FarmSpot>();
    public int farmStopMinutes = 0;
    public int farmStopCount = 0;
    public boolean farmStopFull = false;

    /* The licence key, and the machine fingerprint it was tied to, used to live
       here. The fingerprint was an MD5 of the OS name, the OS architecture, the
       account name and the MAC address of the first non-loopback interface, and
       it was sent to the licence server on every check.

       The licence gate is gone, so none of it is collected any more, and these
       fields are not merely unused: they are deleted from the config file on the
       next load, so a fingerprint written by an older build does not sit on
       somebody's disk forever. See purgeLicenceFields(). */

    /**
     * What may be thrown away, as DropList entries. Null until load() has run,
     * which is how a config from before it is told from an empty list.
     */
    public List<String> dropList = null;

    /** Before dropList: four Danish names. Only read, to carry a choice across. */
    private List<String> trashItems = null;

    public boolean isTrash(net.minecraft.item.ItemStack s) {
        return DropList.wants(dropList, s);
    }

    public boolean isSpecial(String celleId) {
        if (celleId == null) {
            return false;
        }
        for (String id : specialCelleIds) {
            if (id != null && id.equalsIgnoreCase(celleId.trim())) {
                return true;
            }
        }
        return false;
    }

    public boolean isBandeMember(String playerName) {
        if (playerName == null) {
            return false;
        }
        String trimmed = playerName.trim();
        for (String name : bandeMembers) {
            if (name != null && name.trim().equalsIgnoreCase(trimmed)) {
                return true;
            }
        }
        return false;
    }

    public boolean isMyCelle(String celleId) {
        if (celleId == null) {
            return false;
        }
        String trimmed = celleId.trim();
        for (String id : myCelleIds) {
            if (id != null && id.equalsIgnoreCase(trimmed)) {
                return true;
            }
        }
        return false;
    }

    public CelleConfig(File file) {
        this.file = file;
    }

    // Exists only so Gson runs the field initializers above when deserializing.
    // Without a no-arg constructor Gson allocates via Unsafe and skips them, so
    // any field missing from an older config file would load as false/0/null
    // instead of its intended default (e.g. a new "enabled" toggle defaulting
    // to true). Not used directly by the mod.
    private CelleConfig() {
        this.file = null;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /**
     * A fresh install starts with everything off, so nothing plays for you that
     * you have not asked for. Two stay on: sharing celler is what feeds the
     * common list, and auto-update is how a new install stops being an old one.
     */
    void applyFirstRun() {
        if (!firstRun) {
            return;
        }
        enabled = false;
        celleExpiryAlertsEnabled = false;
        mineCellerEspEnabled = false;
        celleBuyerEnabled = false;
        chestOrganizerEnabled = false;
        autoMineEnabled = false;
        fastMineEnabled = false;
        autoFishEnabled = false;
        autoCrateEnabled = false;
        farmBotEnabled = false;
        autoTrashEnabled = false;
        antiAfkEnabled = false;
        espAddonEnabled = false;
        playerEspEnabled = false;
        playerInfoEnabled = Boolean.FALSE;
        playerLoggerEnabled = false;
        pvpMineEnabled = false;
        aimAssistEnabled = false;
        killFxEnabled = false;
        blockEspEnabled = false;
        chestAlarmEnabled = false;
        itemPickupEnabled = Boolean.FALSE;
        bigItemsEnabled = false;
        armorSkinsEnabled = false;
        armorHudEnabled = false;
        autoUpdateEnabled = true;
        firstRun = false;
        save();
    }

    public void load() {
        dropList = new ArrayList<String>(DropList.DEFAULTS);
        if (file == null || !file.exists()) {
            save();
            return;
        }

        FileReader reader = null;
        try {
            reader = new FileReader(file);
            // gson.fromJson throws JsonSyntaxException/JsonIOException (both
            // RuntimeExceptions) on a truncated or hand-mangled file, so catch
            // broadly and keep the in-memory defaults rather than letting it
            // propagate out of preInit and hard-crash the client at startup.
            CelleConfig loaded = gson.fromJson(reader, CelleConfig.class);
            if (loaded != null) {
                licenceFieldsFound = hasLicenceFields();
                this.enabled = loaded.enabled;
                this.minHours = loaded.minHours;
                this.maxHours = loaded.maxHours;
                this.maxHudEntries = loaded.maxHudEntries;
                this.notify = loaded.notify;
                this.hudX = loaded.hudX;
                this.hudY = loaded.hudY;
                this.espEnabled = loaded.espEnabled;
                this.showSeconds = loaded.showSeconds;
                this.showOwner = loaded.showOwner;
                this.showStatusTag = loaded.showStatusTag;
                this.showDistance = loaded.showDistance;
                this.espLabels = loaded.espLabels;
                this.espMaxDistance = loaded.espMaxDistance;
                this.timingLogEnabled = loaded.timingLogEnabled;
                this.hideBuyableCeller = loaded.hideBuyableCeller;

                this.antiAfkEnabled = loaded.antiAfkEnabled;
                // A config written before this field existed deserializes it as
                // 0; fall back to the sane default instead of an insane interval.
                this.antiAfkIntervalSeconds = loaded.antiAfkIntervalSeconds > 0 ? loaded.antiAfkIntervalSeconds : 30;
                this.antiAfkSwing = loaded.antiAfkSwing;
                this.antiAfkRotate = loaded.antiAfkRotate;
                this.antiAfkJump = loaded.antiAfkJump;
                this.antiAfkStrafe = loaded.antiAfkStrafe;
                // A pre-rename key wins when it is present, because that is the
                // only way the file could have been written before the new one
                // existed. Cleared afterwards so it never applies twice.
                this.espAddonEnabled = loaded.bandeEspEnabled != null
                        ? loaded.bandeEspEnabled.booleanValue() : loaded.espAddonEnabled;
                this.espAllPlayers = loaded.bandeEspAll != null
                        ? loaded.bandeEspAll.booleanValue() : loaded.espAllPlayers;
                if (loaded.bandeEspMode != null && !loaded.bandeEspMode.isEmpty()) {
                    this.espMode = loaded.bandeEspMode;
                } else {
                    this.espMode = loaded.espMode != null ? loaded.espMode : "2D";
                }
                this.bandeEspEnabled = null;
                this.bandeEspMode = null;
                this.bandeEspAll = null;
                this.bandeAutoTeam = null;
                this.bandeMembers = loaded.bandeMembers != null ? loaded.bandeMembers : new ArrayList<String>();
                this.chestAlarmEnabled = loaded.chestAlarmEnabled;
                this.chestAlarmToast = loaded.chestAlarmToast;
                this.chestAlarmSound = loaded.chestAlarmSound;
                this.chestAlarmKeyword = loaded.chestAlarmKeyword != null && !loaded.chestAlarmKeyword.isEmpty()
                        ? loaded.chestAlarmKeyword : "CHEST-ALARM";
                this.armorSkinsEnabled = loaded.armorSkinsEnabled;
                this.armorSkinPack = "hypixel".equals(loaded.armorSkinPack) ? "hypixel" : "mesterholm";
                this.mineCellerEspEnabled = loaded.mineCellerEspEnabled;
                this.myCelleIds = loaded.myCelleIds != null ? loaded.myCelleIds : new ArrayList<String>();
                this.myCelleWarn = loaded.myCelleWarn;
                this.myCelleWarned = loaded.myCelleWarned != null ? loaded.myCelleWarned : new java.util.HashMap<String, Integer>();
                this.profile = loaded.profile == null ? "" : loaded.profile;
                this.loggerKeepMinutes = Math.max(5, Math.min(24 * 60, loaded.loggerKeepMinutes));
                this.loggerBack = loaded.loggerBack;
                this.loggerLeft = loaded.loggerLeft;
                this.loggerSound = loaded.loggerSound;
                this.gangAutoQuery = loaded.gangAutoQuery == null ? Boolean.TRUE : loaded.gangAutoQuery;
                this.playerInfoEnabled = loaded.playerInfoEnabled == null ? Boolean.TRUE : loaded.playerInfoEnabled;
                this.itemPickupEnabled = loaded.itemPickupEnabled == null ? Boolean.TRUE : loaded.itemPickupEnabled;
                this.itemPickupX = loaded.itemPickupX;
                this.itemPickupY = loaded.itemPickupY;
                this.pvpMineEnabled = loaded.pvpMineEnabled;
                this.pvpMineAlert = loaded.pvpMineAlert == null ? Boolean.TRUE : loaded.pvpMineAlert;
                this.pvpMineX = loaded.pvpMineX;
                this.pvpMineY = loaded.pvpMineY;
                this.autoMineEnabled = loaded.autoMineEnabled;
                this.mineAreaSet = loaded.mineAreaSet;
                this.mineAreaX1 = loaded.mineAreaX1;
                this.mineAreaY1 = loaded.mineAreaY1;
                this.mineAreaZ1 = loaded.mineAreaZ1;
                this.mineAreaX2 = loaded.mineAreaX2;
                this.mineAreaY2 = loaded.mineAreaY2;
                this.mineAreaZ2 = loaded.mineAreaZ2;
                this.mineAreaDim = loaded.mineAreaDim;
                this.firstRun = loaded.firstRun;
                if (loaded.mineProfiles != null) {
                    this.mineProfiles = loaded.mineProfiles;
                }
                this.mineProfileIndex = loaded.mineProfileIndex;
                migrateMineProfiles();
                this.autoMineCrazy = loaded.autoMineCrazy;
                this.autoMineApproachDist = loaded.autoMineApproachDist > 0 ? loaded.autoMineApproachDist : 2.7;
                this.autoMineReach = loaded.autoMineReach > 0 ? loaded.autoMineReach : 4.5;
                this.autoMinePickaxeMin = loaded.autoMinePickaxeMin;
                if (loaded.autoMinePickaxeMinPercent != null) {
                    this.autoMinePickaxeMinPercent = Integer.valueOf(
                            Math.max(0, Math.min(90, loaded.autoMinePickaxeMinPercent.intValue())));
                } else if (loaded.autoMinePickaxeMin > 0) {
                    // A config from before the switch to percentages. Read the old
                    // points against an iron pickaxe, which is what it was almost
                    // certainly set for, and cap it well short of unusable.
                    int pct = (int) Math.round(loaded.autoMinePickaxeMin * 100.0 / 251.0);
                    this.autoMinePickaxeMinPercent = Integer.valueOf(Math.max(0, Math.min(50, pct)));
                } else {
                    this.autoMinePickaxeMinPercent = Integer.valueOf(0);
                }
                this.autoMineUseWooden = loaded.autoMineUseWooden != null ? loaded.autoMineUseWooden : Boolean.FALSE;
                this.autoMineUseStone = loaded.autoMineUseStone != null ? loaded.autoMineUseStone : Boolean.FALSE;
                this.autoMineUseIron = loaded.autoMineUseIron != null ? loaded.autoMineUseIron : Boolean.TRUE;
                this.autoMineUseGolden = loaded.autoMineUseGolden != null ? loaded.autoMineUseGolden : Boolean.TRUE;
                this.autoMineUseDiamond = loaded.autoMineUseDiamond != null ? loaded.autoMineUseDiamond : Boolean.TRUE;
                this.autoMineCollectDrops = loaded.autoMineCollectDrops != null ? loaded.autoMineCollectDrops : Boolean.TRUE;
                this.autoMineLeaveCommand = (loaded.autoMineLeaveCommand != null && !loaded.autoMineLeaveCommand.isEmpty()) ? loaded.autoMineLeaveCommand : "/spawn";
                this.autoMineHumanizedDelays = loaded.autoMineHumanizedDelays != null ? loaded.autoMineHumanizedDelays : Boolean.TRUE;
                this.autoMineHumanized = loaded.autoMineHumanized;
                this.autoMineClose = loaded.autoMineClose;
                this.autoMineAimJitter = loaded.autoMineAimJitter != null ? loaded.autoMineAimJitter : Boolean.TRUE;
                this.autoMineStaffAlert = loaded.autoMineStaffAlert != null ? loaded.autoMineStaffAlert : Boolean.TRUE;
                this.autoMineStaffDisconnect = loaded.autoMineStaffDisconnect != null ? loaded.autoMineStaffDisconnect : Boolean.FALSE;
                this.autoMineSmartScaffold = loaded.autoMineSmartScaffold != null ? loaded.autoMineSmartScaffold : Boolean.TRUE;
                this.autoMineCollectLoose = loaded.autoMineCollectLoose != null ? loaded.autoMineCollectLoose : Boolean.FALSE;
                this.autoMineFullLogOff = loaded.autoMineFullLogOff != null ? loaded.autoMineFullLogOff : Boolean.TRUE;
                this.autoMineOutline = loaded.autoMineOutline != null
                        ? Integer.valueOf(Math.max(0, Math.min(2, loaded.autoMineOutline.intValue()))) : Integer.valueOf(0);
                this.autoMineOutlineTheme = loaded.autoMineOutlineTheme != null
                        ? Integer.valueOf(Math.max(0, loaded.autoMineOutlineTheme.intValue())) : Integer.valueOf(0);
                this.staffList = loaded.staffList != null ? loaded.staffList : new ArrayList<String>();
                this.staffAuto = loaded.staffAuto;
                this.staffTell = loaded.staffTell;
                this.vagtGuessByRank = loaded.vagtGuessByRank != null ? loaded.vagtGuessByRank : Boolean.FALSE;
                this.celleBuyerEnabled = loaded.celleBuyerEnabled;
                this.celleBuyerSilentAim = loaded.celleBuyerSilentAim;
                this.celleBuyerExtendedReach = loaded.celleBuyerExtendedReach;
                this.celleBuyerReach = Math.max(CelleBuyer.VANILLA_REACH,
                        Math.min(CelleBuyer.MAX_REACH,
                                loaded.celleBuyerReach <= 0f ? 5.0f : loaded.celleBuyerReach));
                this.celleBuyerPreClickMs = Math.max(0,
                        Math.min(1000, loaded.celleBuyerPreClickMs));
                this.celleBuyerClickIntervalMs = Math.max(50,
                        loaded.celleBuyerClickIntervalMs <= 0 ? 100 : loaded.celleBuyerClickIntervalMs);
                this.celleBuyerArmSeconds = Math.max(5,
                        Math.min(600, loaded.celleBuyerArmSeconds <= 0 ? 60 : loaded.celleBuyerArmSeconds));
                this.celleBuyerOnlyConfirmed = loaded.celleBuyerOnlyConfirmed;
                this.celleBuyerUseWhitelist = loaded.celleBuyerUseWhitelist;
                if (loaded.celleBuyerWhitelist != null) {
                    this.celleBuyerWhitelist = loaded.celleBuyerWhitelist;
                }
                if (this.staffList.isEmpty()) {
                    String[] defaultStaff = {
                        "Direktør", "Inspektør", "Officer", "Vagt", "Ejer", "Hoved Administrator", "Administrator", "Moderator", "Hjælper",
                        "HiJnDK", "Lucas_AS", "Sykopingvin", "EmiiiloVich", "Gyymmr", "LegendenVoldby", "Slyqnn", "Svambz", "Sw1chhh", "V3gaaa", "Zeqnix",
                        "__Kn0x__", "_Annemette_v3", "_Flexiii_", "_G1ey", "_PinkBee_", "0ks3n", "123dipper", "3D4L", "90GRIMLOCK90", "AdamAbe2009",
                        "Al3xfsjensen", "Aleex3nder", "AndersTekkitv2", "Ant0n__", "AskeVII", "badensoe", "Bangebuks", "BetaBoris", "Blebman",
                        "BlockGaarAmok", "Bongo_Bent", "Buchwaldtnr2", "C4trineSejr", "Cubra", "D1ScReeTs", "Daniel_kongen", "DISNE7", "DoecProductions",
                        "ducks_o", "El_broero07", "ElChapo_AKAV2", "Forfatter", "FreddyForCarry", "GaardXD", "GirlBoost", "Idag_", "ItsVictorV2_",
                        "JasonInflation", "Jeg3lskerV4fler", "Juhll", "jullekrog", "jyttahXD", "K0CAA", "Kaho0t", "Kasper_Kejser", "KattenTheo",
                        "KevinKris", "Killerbody234", "Kio4567_", "L4uiseSejr", "LasseAaB", "LinusFrede", "luffegamerv4", "lugi0012", "Macaaaroni",
                        "Magnus_fed", "mathiaske", "mini_pleb", "molin18", "Muni_Jr", "Neeeeed", "NotMakker", "Nuddi_Gaming", "Oliber1337",
                        "OneGlitchs", "orkenrottendiego", "OskarFrede", "Ostepopss", "OzzyDK", "PapEske", "PizzaJarlen", "Platov1", "PokiPoscar",
                        "Pr1nglesMan", "R1ck99", "Rallemuzen", "ROMEO_BRIX", "Sanderhaj", "ShambyGod", "Siintro", "Skayerboy", "Skyperch_",
                        "Sparegrisenn", "Stilheden", "T1ldsen", "TechnoF1shQ", "TewrrV", "The_SnowTroll", "TheguubDX", "Tiske_TaskeV2", "Tobi_Cake",
                        "TruckerHD", "Tyenda", "Vengeld_", "ViktorFanzyMan", "WarpV2", "wikzzzz", "xPamgo", "yelruts", "freakdk", "aNdIrEas",
                        "OGreenC", "sumsar1812", "Asbjorn", "Yohanx", "Androte", "Bil3s", "DD_Was_Taken", "Fraxizz", "FredeJH", "FvForum",
                        "iiNilo", "JakobFogh", "SebFyren", "xSelmaa", "Zel0DK", "Zunit"
                    };
                    for (String name : defaultStaff) {
                        this.staffList.add(name);
                    }
                }
                this.majesticaEnabled = loaded.majesticaEnabled == null ? Boolean.TRUE : loaded.majesticaEnabled;
                this.majesticaSelectedWeaponId = loaded.majesticaSelectedWeaponId != null ? loaded.majesticaSelectedWeaponId : "";
                this.freecamEnabled = loaded.freecamEnabled == null ? Boolean.TRUE : loaded.freecamEnabled;
                this.freecamSpeed = loaded.freecamSpeed > 0 ? loaded.freecamSpeed : 1.5;
                this.freecamGlide = Math.max(0, Math.min(2, loaded.freecamGlide));
                this.freecamFollowLook = loaded.freecamFollowLook;
                this.freecamBots = loaded.freecamBots;
                this.hubMotion = loaded.hubMotion;
                this.playerInfoBubble = loaded.playerInfoBubble;
                this.debugEnabled = loaded.debugEnabled == null ? Boolean.FALSE : loaded.debugEnabled;
                this.debugLogEnabled = loaded.debugLogEnabled == null ? Boolean.FALSE : loaded.debugLogEnabled;
                this.debugOverlayEnabled = loaded.debugOverlayEnabled;
                this.debugX = loaded.debugX;
                this.debugY = loaded.debugY;
                this.hudFontScale = loaded.hudFontScale > 0.1f ? loaded.hudFontScale : 1.0f;
                this.debugScale = loaded.debugScale > 0.1f ? loaded.debugScale : 1.0f;
                this.armorHudScale = loaded.armorHudScale > 0.1f ? loaded.armorHudScale : 1.0f;
                this.itemPickupScale = loaded.itemPickupScale > 0.1f ? loaded.itemPickupScale : 1.0f;
                this.pvpMineScale = loaded.pvpMineScale > 0.1f ? loaded.pvpMineScale : 1.0f;
                this.mineTrackerScale = loaded.mineTrackerScale > 0.1f ? loaded.mineTrackerScale : 1.0f;
                this.mineTrackerEnabled = loaded.mineTrackerEnabled;
                this.mineTrackerX = loaded.mineTrackerX;
                this.mineTrackerY = loaded.mineTrackerY;
                this.ironPerDbRatio = loaded.ironPerDbRatio > 0 ? loaded.ironPerDbRatio : 64;
                this.autoTrashEnabled = loaded.autoTrashEnabled;
                this.trashBlocks = loaded.trashBlocks;
                this.alert2mEnabled = loaded.alert2mEnabled;
                this.alert1mEnabled = loaded.alert1mEnabled;
                this.alert30sEnabled = loaded.alert30sEnabled;
                this.alert10sEnabled = loaded.alert10sEnabled;
                // Any colour that is not one of the ready-made ones is from the old
                // colour picker, or the neon green it started on.
                this.theme = loaded.theme;
                this.themeAccentColor = Style.preset(loaded.themeAccentColor);
                this.riskSeen = loaded.riskSeen;
                this.toastsEnabled = loaded.toastsEnabled;
                this.compactChatEnabled = loaded.compactChatEnabled == null ? Boolean.TRUE : loaded.compactChatEnabled;
                this.botStopAlert = loaded.botStopAlert;
                this.botHudEnabled = loaded.botHudEnabled;
                this.botHudX = loaded.botHudX;
                this.botHudY = loaded.botHudY;
                this.aimAssistEnabled = loaded.aimAssistEnabled;
                this.aimAssistFov = clamp(loaded.aimAssistFov, 20, 180);
                this.aimAssistRange = Math.max(3.0, Math.min(6.0, loaded.aimAssistRange));
                this.aimAssistStrength = clamp(loaded.aimAssistStrength, 5, 100);
                this.aimAssistVertical = loaded.aimAssistVertical;
                this.aimAssistOnlyClicking = loaded.aimAssistOnlyClicking;
                this.aimAssistWeaponOnly = loaded.aimAssistWeaponOnly;
                this.aimAssistPlayers = loaded.aimAssistPlayers;
                this.aimAssistMobs = loaded.aimAssistMobs;
                this.aimAssistClicks = loaded.aimAssistClicks;
                this.aimAssistCps = loaded.aimAssistCps <= 0 ? 12 : loaded.aimAssistCps;
                this.aimAssistWTap = loaded.aimAssistWTap;
                this.aimAssistBlockHit = loaded.aimAssistBlockHit;
                this.aimAssistBlockWhenHit = loaded.aimAssistBlockWhenHit;
                this.autoArmourSpeed = clamp(loaded.autoArmourSpeed, 0, 2);
                this.autoArmourOrder = clamp(loaded.autoArmourOrder, 0, 2);
                this.autoArmourOnOne = loaded.autoArmourOnOne;
                this.autoArmourOffOne = loaded.autoArmourOffOne;
                this.autoArmourToBag = loaded.autoArmourToBag;
                this.autoArmourBack = loaded.autoArmourBack;
                this.autoArmourTell = loaded.autoArmourTell;
                this.aimAssistThroughWalls = loaded.aimAssistThroughWalls;
                this.aimAssistMark = clamp(loaded.aimAssistMark, 0, 3);
                this.aimAssistRing = loaded.aimAssistRing;
                this.pathStopOnMenu = loaded.pathStopOnMenu;
                this.pathStopOnHit = loaded.pathStopOnHit;
                this.killFxEnabled = loaded.killFxEnabled;
                this.killFxMode = clamp(loaded.killFxMode, 0, KillEffects.MODES.length - 1);
                this.killFxAmount = clamp(loaded.killFxAmount, 25, 150);
                this.killFxSound = loaded.killFxSound;
                this.killFxBanner = loaded.killFxBanner;
                this.killFxShake = loaded.killFxShake;
                // Clamp into the usable range instead of treating any non-positive
                // value as "unset", which silently threw away a saved setting.
                this.themeBgAlpha = loaded.themeBgAlpha <= 0f || loaded.themeBgAlpha == 0.65f ? 0.95f
                        : Math.max(0.20f, Math.min(1.0f, loaded.themeBgAlpha));
                this.hubSize = Math.max(0, Math.min(2, loaded.hubSize));
                this.lookV2 = loaded.lookV2;
                if (!this.lookV2) {
                    // Once: whoever still had the old look gets the new one.
                    if (Math.abs(this.themeBgAlpha - 0.95f) < 0.01f) {
                        this.themeBgAlpha = 0.80f;
                    }
                    if (this.hubSize == 1) {
                        this.hubSize = 0;
                    }
                    this.lookV2 = true;
                }
                this.hubShowActive = loaded.hubShowActive;
                this.hubFocus = loaded.hubFocus;
                this.privateMessages = loaded.privateMessages;
                this.bigItemsEnabled = loaded.bigItemsEnabled;
                this.bigItemsHeads = loaded.bigItemsHeads;
                this.bigItemsDiamond = loaded.bigItemsDiamond;
                this.bigItemsArmour = loaded.bigItemsArmour;
                this.bigItemsSwords = loaded.bigItemsSwords;
                this.bigItemsList = loaded.bigItemsList != null ? loaded.bigItemsList : new ArrayList<String>();
                this.bigItemsList.removeAll(java.util.Collections.singleton(null));
                this.bigItemsSize = Math.max(BigItems.LEAST, Math.min(BigItems.MOST, loaded.bigItemsSize));
                this.language = "en".equals(loaded.language) ? "en" : "da";
                this.alertSound = loaded.alertSound != null && !loaded.alertSound.isEmpty() ? loaded.alertSound : "note.pling";
                this.gridPeriodMs = loaded.gridPeriodMs;
                this.celleBuyerMaxOverrunSeconds = loaded.celleBuyerMaxOverrunSeconds > 0
                        ? loaded.celleBuyerMaxOverrunSeconds : 120;
                CelleGrid.load(this.gridPeriodMs);
                this.gridPeriodMs = CelleGrid.periodMs();
                this.gridPhaseMs = loaded.gridPhaseMs;
                CelleGrid.loadPhase(this.gridPhaseMs);
                this.celleTime = Math.max(0, Math.min(2, loaded.celleTime));
                this.celleBlock = loaded.celleBlock == null ? "" : loaded.celleBlock;
                this.celleAlarmAll = loaded.celleAlarmAll;
                this.espColorBande = loaded.espColorBande != 0 ? loaded.espColorBande : 0x00A2FF;
                this.espColorVagt = loaded.espColorVagt != 0 ? loaded.espColorVagt : 0x00FF88;
                this.espColorOther = loaded.espColorOther != 0 ? loaded.espColorOther : 0xFF3366;
                this.espChams = loaded.espChams;
                this.heartsEnabled = loaded.heartsEnabled;
                this.heartsThroughWalls = loaded.heartsThroughWalls;
                this.heartsNumber = loaded.heartsNumber;
                this.heartsRange = clamp(loaded.heartsRange == 0 ? 32 : loaded.heartsRange, 8, 64);
                this.followDistance = clamp(loaded.followDistance == 0 ? 2 : loaded.followDistance, 1, 6);
                this.pathLine = loaded.pathLine;
                // It used to be off from the start, and that was saved for everybody. Turned
                // on once; from then on it is whatever the player has set it to.
                this.modSignalSend = loaded.modSignalSend || !loaded.modSignalTold;
                this.modSignalTold = loaded.modSignalTold;
                this.modSignalFind = loaded.modSignalFind;
                this.modSignalTag = loaded.modSignalTag;
                this.espTracers = loaded.espTracers;
                this.espArrows = loaded.espArrows;
                this.espArmor = loaded.espArmor;
                this.espFill = loaded.espFill;
                this.espGlowColor = loaded.espGlowColor;
                this.espHurtFlash = loaded.espHurtFlash;
                this.espMobs = loaded.espMobs;
                this.espAnimals = loaded.espAnimals;
                this.espItems = loaded.espItems;
                this.espOtherNames = loaded.espOtherNames;
                this.espOtherRange = loaded.espOtherRange;
                this.blockEspEnabled = loaded.blockEspEnabled;
                if (loaded.blockEspBlocks != null) {
                    this.blockEspBlocks = loaded.blockEspBlocks;
                }
                this.blockEspItems = loaded.blockEspItems;
                this.blockEspLabels = loaded.blockEspLabels;
                this.blockEspTracers = loaded.blockEspTracers;
                this.blockEspRadius = loaded.blockEspRadius <= 0 ? 48 : Math.min(128, Math.max(16, loaded.blockEspRadius));
                this.autoUpdateEnabled = loaded.autoUpdateEnabled;
                this.autoUpdatePreRelease = loaded.autoUpdatePreRelease;
                this.armorHudEnabled = loaded.armorHudEnabled;
                this.armorHudX = loaded.armorHudX;
                this.armorHudY = loaded.armorHudY;
                this.armorHudWarnPercent = loaded.armorHudWarnPercent > 0 ? loaded.armorHudWarnPercent : 10;
                this.specialCelleIds = loaded.specialCelleIds != null ? loaded.specialCelleIds : new ArrayList<String>();
                this.autoFishEnabled = loaded.autoFishEnabled;
                this.autoFishCastTicks = loaded.autoFishCastTicks <= 0 ? 20 : Math.max(5, Math.min(100, loaded.autoFishCastTicks));
                this.autoFishWaitSeconds = loaded.autoFishWaitSeconds <= 0 ? 40 : Math.max(20, Math.min(90, loaded.autoFishWaitSeconds));
                this.autoFishRodPercent = Math.max(0, Math.min(50, loaded.autoFishRodPercent));
                this.autoFishStopMinutes = Math.max(0, loaded.autoFishStopMinutes);
                this.autoFishStopCount = Math.max(0, loaded.autoFishStopCount);
                this.autoFishStopFull = loaded.autoFishStopFull;
                this.autoMineStopMinutes = Math.max(0, loaded.autoMineStopMinutes);
                this.autoMineStopIron = Math.max(0, loaded.autoMineStopIron);
                this.autoCrateEnabled = loaded.autoCrateEnabled;
                this.autoCratePauseTicks = Math.max(0, Math.min(200, loaded.autoCratePauseTicks));
                this.autoCrateStopCount = Math.max(0, loaded.autoCrateStopCount);
                this.autoCrateStopFull = loaded.autoCrateStopFull;
                this.celleExpiryAlertsEnabled = loaded.celleExpiryAlertsEnabled;
                this.playerEspEnabled = loaded.playerEspEnabled;
                this.nameEspThroughWalls = loaded.nameEspThroughWalls != null ? loaded.nameEspThroughWalls : Boolean.TRUE;
                this.nameEspColorByRelation = loaded.nameEspColorByRelation != null ? loaded.nameEspColorByRelation : Boolean.TRUE;
                this.nameEspOnlyKnown = loaded.nameEspOnlyKnown != null ? loaded.nameEspOnlyKnown : Boolean.FALSE;
                this.nameEspMaxDistance = Math.max(0, Math.min(256, loaded.nameEspMaxDistance));
                this.nameEspAlways = loaded.nameEspAlways;
                this.nameEspSolid = loaded.nameEspSolid;
                this.nameEspScaleDivisor = Math.max(2, Math.min(40,
                        loaded.nameEspScaleDivisor <= 0 ? 8 : loaded.nameEspScaleDivisor));
                this.chestOrganizerEnabled = loaded.chestOrganizerEnabled;
                this.chestPick = Math.max(0, Math.min(2, loaded.chestPick));
                this.keepBots = loaded.keepBots;
                this.playerLoggerEnabled = loaded.playerLoggerEnabled;
                this.farmBotEnabled = loaded.farmBotEnabled;
                this.farmWheat = loaded.farmWheat != null ? loaded.farmWheat : Boolean.TRUE;
                this.farmCarrots = loaded.farmCarrots != null ? loaded.farmCarrots : Boolean.TRUE;
                this.farmPotatoes = loaded.farmPotatoes != null ? loaded.farmPotatoes : Boolean.TRUE;
                this.farmWart = loaded.farmWart != null ? loaded.farmWart : Boolean.TRUE;
                this.farmReplant = loaded.farmReplant != null ? loaded.farmReplant : Boolean.TRUE;
                this.farmPickUp = loaded.farmPickUp != null ? loaded.farmPickUp : Boolean.TRUE;
                this.farmTravel = loaded.farmTravel != null ? loaded.farmTravel : Boolean.TRUE;
                this.farmPauseMinutes = loaded.farmPauseMinutes <= 0 ? 5 : Math.min(120, loaded.farmPauseMinutes);
                this.farmSpots = loaded.farmSpots != null ? loaded.farmSpots : new ArrayList<FarmSpot>();
                this.farmStopMinutes = Math.max(0, loaded.farmStopMinutes);
                this.farmStopCount = Math.max(0, loaded.farmStopCount);
                this.farmStopFull = loaded.farmStopFull;
                this.fastMineEnabled = loaded.fastMineEnabled;
                if (loaded.friendsList != null) { // the list before this one: there is one for all of it now
                    for (String old : loaded.friendsList) {
                        if (old != null && !isBandeMember(old)) {
                            this.bandeMembers.add(old.trim());
                        }
                    }
                }
                this.dropList = loaded.dropList != null ? loaded.dropList
                        : DropList.migrate(loaded.trashItems, loaded.trashBlocks);
            }
        } catch (Exception e) {
            System.err.println("[CelleScanner] Kunne ikke læse config, bruger standardværdier: " + e);
            keepUnreadable();
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /**
     * Makes sure there is always at least one profile, and carries a pre-profile
     * config across. Someone who had already set a mine area keeps it as their
     * first profile rather than finding the bot pointed back at the built-in box.
     */
    public void migrateMineProfiles() {
        if (mineProfiles == null) {
            mineProfiles = new ArrayList<MineProfile>();
        }
        if (mineProfiles.isEmpty()) {
            MineProfile p = new MineProfile(mineAreaSet ? "Min mine" : "Standard");
            if (mineAreaSet) {
                p.areaSet = true;
                p.x1 = mineAreaX1; p.y1 = mineAreaY1; p.z1 = mineAreaZ1;
                p.x2 = mineAreaX2; p.y2 = mineAreaY2; p.z2 = mineAreaZ2;
                p.dimension = mineAreaDim;
            }
            mineProfiles.add(p);
        }
        if (mineProfileIndex < 0 || mineProfileIndex >= mineProfiles.size()) {
            mineProfileIndex = 0;
        }
    }

    /** The mine the bot is currently set to. Never null. */
    public MineProfile activeMineProfile() {
        migrateMineProfiles();
        return mineProfiles.get(mineProfileIndex);
    }

    /**
     * Whether the config on disk still carries the old licence fields.
     *
     * Gson drops keys with no matching field on load, so they would vanish on
     * the next save anyway. That is not good enough for a machine fingerprint:
     * a save only happens when something changes, and a user who never touches
     * a setting would keep it on disk indefinitely. So this triggers one.
     */
    private transient boolean licenceFieldsFound = false;

    private boolean hasLicenceFields() {
        FileReader r = null;
        try {
            r = new FileReader(file);
            com.google.gson.JsonElement root = new com.google.gson.JsonParser().parse(r);
            if (root == null || !root.isJsonObject()) {
                return false;
            }
            com.google.gson.JsonObject o = root.getAsJsonObject();
            return o.has("accessKey") || o.has("verifiedKey") || o.has("verifiedHwid");
        } catch (Exception e) {
            return false;
        } finally {
            if (r != null) {
                try {
                    r.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** Rewrites the file without the licence fields, if it still has them. */
    public void purgeLicenceFields() {
        if (licenceFieldsFound) {
            licenceFieldsFound = false;
            save();
        }
    }

    public void save() {
        if (file == null) {
            return;
        }
        try {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            // Written beside the real file and moved over it once it is whole. A
            // game that dies halfway through a save used to leave half a file,
            // and the next start then threw every setting away.
            File tmp = new File(file.getPath() + ".tmp");
            FileWriter writer = new FileWriter(tmp);
            try {
                gson.toJson(this, writer);
            } finally {
                writer.close();
            }
            java.nio.file.Files.move(tmp.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Puts a config that cannot be read aside, before the defaults are saved over it. */
    private void keepUnreadable() {
        try {
            java.nio.file.Files.copy(file.toPath(), new File(file.getPath() + ".broken").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
        }
    }
}
