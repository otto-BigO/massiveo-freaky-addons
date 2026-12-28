package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemPickaxe;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Auto Mine addon (automation - off by default, use only where the server
 * allows it). Mines a fixed mine box block by block, walks to a deposit point
 * when the inventory is full, then comes back. When the box is mined out it
 * just
 * idles until the mine resets and blocks reappear, so it resumes on its own.
 *
 * Movement and aiming are deliberately smooth and slightly varied (eased turns,
 * jitter, small pauses) rather than snappy, so it doesn't twitch like a bot.
 * v1: expect to tune the pattern in-game.
 *
 * NOTE: navigate() below and PathWalker.tickWalk() share the same path-follow
 * shape (waypoint advance, ladder climb, sprint gating) on purpose - each is
 * tuned separately and both are known-good, so the duplication is left alone.
 * See the matching note in PathWalker.
 */
public class AutoMine {

    public static AutoMine INSTANCE;

    public AutoMine() {
        INSTANCE = this;
    }

    // The default auto-mine box (Otto's two corners: 34 60 -683 and 55 42 -685).
    // Ladders at x=33 (33 41 -683 / 33 60 -685) let the bot climb out of the mine.
    // Used when the player hasn't set a custom area (config.mineAreaSet == false).
    private static final int[] DEFAULT_BOX = { 34, 55, 42, 60, -685, -683 }; // minX,maxX,minY,maxY,minZ,maxZ

    // The live box the bot mines. Filled from DEFAULT_BOX or the player's custom
    // area by refreshBox(), which runs before each plan build and each mine tick.
    private int MIN_X = DEFAULT_BOX[0], MAX_X = DEFAULT_BOX[1],
            MIN_Y = DEFAULT_BOX[2], MAX_Y = DEFAULT_BOX[3],
            MIN_Z = DEFAULT_BOX[4], MAX_Z = DEFAULT_BOX[5];
    // Where mining begins (top corner, first block of the plan). When we're outside
    // the box (e.g. the mine just reset) we walk here before mining.
    private BlockPos START = new BlockPos(MIN_X, MAX_Y, MIN_Z);

    // "Set area" mode: after the player clicks Set Area in the GUI, the next two
    // right-clicks on blocks become the two corners. Static so the GUI can flip it
    // on; the registered AutoMine instance reads it in onMouseInput.
    public static final int PICK_NONE = 0;
    public static final int PICK_AREA = 1;
    public static final int PICK_SHOP = 2;
    public static final int PICK_DEPOSIT = 3;
    public static final int PICK_IRON = 4;

    /**
     * What the next right-click is capturing, if anything. The GUI arms this and
     * the registered AutoMine instance reads it in onMouseInput.
     */
    public static int pickMode = PICK_NONE;
    private static BlockPos pendingCorner1 = null;

    private static final double REACH = 4.3;

    // IRON ORE is the prize, and it is fetched. Junk (cobble, sandstone, lapis)
    // never is: what the bot walks over is picked up and thrown out later.
    //
    // Whose iron: iron that appears where the bot has just broken a block is
    // the bot's, and is followed by entity id from then on, so iron another
    // player knocks loose beside it is left alone. It stays the bot's while the
    // bot is switched off and on again. Iron lying in the mine with nobody
    // anywhere near it can be taken too, but only when that is asked for (a
    // setting, off to begin with): it may be somebody's who is coming back.
    //
    // Fetching it: an item is picked up when it touches the player's box grown
    // by a block to each side and half a block up and down. What lands inside
    // that comes by itself. What lands outside it has to be walked to, and until
    // 2026-10-04 that only happened on the way to a block out of reach, which
    // while mining there hardly ever is. In the mine as it is, three blocks
    // wide, nearly all of it came anyway, by being walked over (none and two of
    // 19 pieces left, in two runs). In a wide mine 15 of 37 were left where
    // they fell (the "iron" courses in the game test).
    private static final double COLLECT_R = 9.0; // walk over to iron within this
    private static final double PICKUP_SIDE = 0.3 + 1.0 + 0.125 - 0.15; // sideways reach of a pickup, less a margin
    private static final double PICKUP_BELOW = 0.6; // an item further below the feet than this is not picked up
    private static final long BREAK_TTL = 5000; // keep recent breaks this long (for claiming)
    private static final long CLAIM_WINDOW = 3500; // an iron item must appear within this of the break
    private static final double CLAIM_MATCH = 2.2; // ...and this close to the broken block
    private static final double LOOSE_CLEAR = 8.0; // iron nobody is within this of is nobody's
    private static final int LOOSE_AGE = 40; // ...once it has lain there this many ticks
    private static final long FETCH_GIVE_UP = 5000; // a walk to one piece takes no longer than this
    private static final long FETCH_LEAVE = 20000; // and a piece given up on is left alone this long
    private final Set<Integer> seenItems = new HashSet<Integer>(); // item ids we've judged
    private final Set<Integer> ourIron = new HashSet<Integer>(); // iron item ids claimed as ours
    private static final long FETCH_PATIENCE = 8000; // iron ahead of the bot is given this long to be walked past
    private static final double FETCH_FAR = 5.0; // ...unless it is further off than this
    private static final double FETCH_LEVEL = 1.4; // iron more than this above or below the feet is not walked to
    private final Map<Integer, double[]> ironAt = new HashMap<Integer, double[]>(); // each piece: x, y, z, and since when it is ours
    private final Map<Integer, Long> ironLeft = new HashMap<Integer, Long>(); // pieces given up on, and until when
    private World ironWorld = null; // the world those ids belong to
    private EntityItem fetching = null; // the piece being walked to
    private long fetchSince = 0; // ...and since when
    /** Iron ore in the layer being mined, near the bot: for the outline. */
    private List<BlockPos> ironOre = new ArrayList<BlockPos>();
    private long startedAt = 0; // when it was last switched on
    private int blocksBroken = 0; // ...and how many blocks it has broken since

    // If we can't clear a planned block for this long (unreachable/stuck), skip it.
    private static final long SKIP_STUCK = 8000;

    private final Random rng = new Random();

    private enum Phase {
        DESTINATION,
        MINING
    }
    private Phase phase = Phase.DESTINATION;
    private long travelSince = 0; // when we last set off for a block (phase went to DESTINATION)
    private boolean climbingOut = false; // on the way out of a hole (for the log: said once going in, once coming out)

    private boolean holding = false; // whether we currently hold any keys
    private boolean humanSneakOn = false; // humanized sneak was set by us
    private float humanYawMoved = 0f; // yaw already turned this tick in humanized mode
    private boolean humanAttackBridge = false; // keep the attack key down for the tick after a break
    private BlockPos mining = null; // block being broken
    private net.minecraft.block.state.IBlockState miningWas = null; // what it was before we started on it
    private BlockPos target = null; // block we're heading for
    private float tYaw, tPitch; // smoothed rotation targets
    private int tick = 0; // tick counter, for throttling scans
    private EntityItem cachedDrop = null; // last found drop, re-scanned every few ticks

    // Fixed serpentine mining order (built once): forward along Z, step 1 in X,
    // back along Z, and down 1 in Y when a layer is done. Deterministic and
    // reliable, instead of scanning for the nearest block each tick.
    private List<BlockPos> plan = null;
    private int planIndex = 0;
    private long planIndexSince = 0; // when planIndex last changed (stuck detection)
    private boolean finished = false; // whole plan cleared - idle until the mine resets
    private final Set<BlockPos> unbreakableBlacklist = new HashSet<BlockPos>();
    private final Map<BlockPos, Long> unbreakableBlacklistTime = new HashMap<BlockPos, Long>();
    private int tempTargetIndex = 0;
    private double lastUnstuckX = 0;
    private double lastUnstuckY = 0;
    private double lastUnstuckZ = 0;
    private long lastUnstuckTime = 0;
    private long stuckTime = 0;

    // Blocks that did not stay broken (BlockEcho): how often each, and those to go back to.
    private static final int GHOST_TRIES = 3;
    private static int ghosts = 0; // since the game started
    private final BlockEcho echo = new BlockEcho();
    private final Map<BlockPos, Integer> cameBack = new HashMap<BlockPos, Integer>();
    private final Set<BlockPos> redo = new java.util.LinkedHashSet<BlockPos>();

    // Layer completeness: before descending to the next layer, make sure every
    // block
    // in the current layer is actually broken (the serpentine can skip stragglers).
    private int currentLayerY = MAX_Y;
    private int cleanupLayer = Integer.MIN_VALUE; // layer we're currently cleaning up
    private long cleanupSince = 0; // when cleanup of that layer started
    private BlockPos currentLeftover = null;
    private long leftoverStart = 0;

    // Positions of blocks we've broken recently, so we only collect our own drops.
    private final List<long[]> broken = new ArrayList<long[]>(); // {x, y, z, timeMillis}

    // Pickaxe upkeep: keep one equipped; when it breaks and there's no spare, walk
    // to the shop sign and buy a new one.
    /** Fallback when the active profile has no shop sign picked. */
    private static final BlockPos DEFAULT_SHOP_SIGN = new BlockPos(24, 62, -689);
    private boolean buying = false;
    // After a new pickaxe is bought, the worn one it replaces is thrown away.
    private boolean dropWorn = false;
    private long nextWornDrop = 0;
    private long lastSlotClickTime = 0;

    // Inventory jobs done the manual way: actually open the inventory GUI and
    // click,
    // so the server sees real inventory interactions (not slot pokes it might
    // block).
    // Dropping = click the item (pick up), then click outside to drop it.
    // Pickaxe = click the spare pickaxe (pick up), then click a hotbar slot.
    private boolean toggleKeyWasDown = false; // edge-detect the toggle key while a GUI is open

    // The mine resets every ~10 min and teleports us out. A teleport shows up as
    // the
    // position jumping far in a single tick - detect that, restart the pattern from
    // the top, and let the normal return loop walk us back into the mine.
    private static final double TELEPORT_DIST = 8.0;
    private double lastPosX, lastPosY, lastPosZ;
    private boolean lastPosSet = false;

    // A mine being filled up again is seen from the blocks (RefillWatch). What the
    // server says in the chat first only makes it look every tick for a while: it
    // comes in many wordings, and may be about another mine.
    private final RefillWatch refill = new RefillWatch();
    private long resetSaidFor = 0;
    private static final long RESET_LATE = 8000;
    private static final java.util.regex.Pattern RESET_SAID = java.util.regex.Pattern.compile(
            "resat|resett|genopret|nulstil|mine reset|minen er");
    private static final java.util.regex.Pattern RESET_IN = java.util.regex.Pattern.compile("\\b(?:in|om)\\s+(\\d{1,4})\\s+se[ck]");
    /** The shop's answer. Anchored, so a player saying the same in chat does nothing. */
    private static final java.util.regex.Pattern NO_MONEY = java.util.regex.Pattern.compile(
            "^(?:\\[FVcells\\] |\\| RANK \\| )?Du har ikke nok penge");
    /** Refills seen from the blocks since the game started. */
    static int refills = 0;

    // The bot turns at once where the walking needs it (a ladder: half a turn in a
    // tick). On screen that is a flick, so frames are drawn with a view that
    // follows at a limited speed, and the real yaw is put back after each frame.
    // Walking and aiming are not touched by it.
    private static final float SEEN_SPEED = 450f; // degrees a second
    private float seenYaw, realYaw, realPrevYaw;
    private long seenAt = 0;
    private net.minecraft.entity.player.EntityPlayer swapped = null;

    @SubscribeEvent
    public void onFrame(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.phase == TickEvent.Phase.END) {
            if (swapped != null) {
                float mouse = swapped.rotationYaw - seenYaw; // turned by hand during the frame
                swapped.rotationYaw = realYaw + mouse;
                swapped.prevRotationYaw = realPrevYaw + mouse;
                seenYaw += mouse;
                swapped = null;
            }
            return;
        }
        net.minecraft.entity.player.EntityPlayer p = mc.thePlayer;
        if (p == null || !holding || !MassiveOsFreakyAddons.config.autoMineEnabled
                || MassiveOsFreakyAddons.config.autoMineCrazy) {
            seenAt = 0;
            return;
        }
        long now = System.currentTimeMillis();
        realYaw = p.rotationYaw;
        realPrevYaw = p.prevRotationYaw;
        float want = realPrevYaw + (realYaw - realPrevYaw) * event.renderTickTime;
        if (seenAt == 0) {
            seenYaw = want;
        } else {
            float most = SEEN_SPEED * Math.min(0.1f, (now - seenAt) / 1000f);
            seenYaw += clamp(MathHelper.wrapAngleTo180_float(want - seenYaw), -most, most);
        }
        seenAt = now;
        // The same way round as the real yaw, which is not kept within 360.
        seenYaw = want - MathHelper.wrapAngleTo180_float(want - seenYaw);
        p.rotationYaw = seenYaw;
        p.prevRotationYaw = seenYaw;
        swapped = p;
    }

    // A* path to a far target (shop/deposit/return). Straight-line walking can't
    // get
    // over a 2-high wall (auto-jump only clears 1), so we plan a route that only
    // steps up 1 at a time and follow it waypoint by waypoint.
    private static final int PATH_BUDGET = 20000; // A* node budget for shop/deposit/start routes
    private List<BlockPos> path = null;
    private int pathIndex = 0;
    private BlockPos pathGoal = null;
    private long pathProgressAt = 0;
    private long pathSearchAt = 0;
    private boolean pathMined = false; // the route digs through mine blocks, so solid ones on it are expected
    private boolean pathSound = false; // it was whole when planned, so a break in it now is news
    private int pathMisses = 0; // searches in a row that found no route (spaces out the retries)
    private BlockPos pathDigging = null; // the block in the way that is being dug right now
    private long pathDiggingSince = 0; // ...and since when
    private static final long DIG_GIVE_UP = 5000; // a block in the way that has not broken by now will not
    private double pathTighten = 0.0; // how much nearer than asked the route has to end (grows when "there" was not near enough)
    private long airFailedAt = 0; // when a search without digging last found no way (see planTravelPath)
    // A route the world has changed under is planned again at once, but no more often than this.
    private static final long REPLAN_BROKEN = 400;
    private boolean pathWalking = false; // forward held while following the path (hysteresis gate)
    private boolean pathSprinting = false; // sprinting along the path (so sprint doesn't flicker)

    // Deposit: when full, it walks to the Skraldespand, opens it, shift-clicks
    // what is on the drop list into it, closes it and carries on.
    /** Fallback when the active profile has no deposit sign picked. */
    private static final BlockPos DEFAULT_DEPOSIT_SIGN = new BlockPos(55, 61, -691);
    private boolean depositing = false;

    // Iron storage: when the bag is full of iron (no junk left to trash), walk to
    // the
    // old drop-off spot and ping the player to store it, then resume once there's
    // room.
    /** Fallback when the active profile has no iron drop-off picked. */
    private static final BlockPos DEFAULT_IRON_DROP = new BlockPos(20, 60, -684);
    private boolean storingIron = false;
    private long nextBlockDelayUntil = 0;
    private long lastStaffAlertTime = 0;

    // Only walk once we're roughly facing where we want to go. This is the single
    // most important anti-wander rule (MineBot/Baritone do the same): if we walk
    // while still turning, we drift off toward wherever we're half-facing and
    // circle forever instead of settling on the block.
    private static final float WALK_ANGLE = 30f;
    // Path-follow hysteresis: once moving along a planned path, keep walking
    // through the small 45-degree jogs between diagonal waypoints instead of
    // stuttering to a stop at each one. Only sharp turns stop to swing around.
    // In-mine block/drop approaches keep the strict WALK_ANGLE gate above.
    private static final float WALK_KEEP = 90f; // Pathfinder rule 43: W stays down through a turn
    private static final float HOP_ANGLE = 5f; // sprint-jump only when aimed this closely (Pathfinder rule 23)
    // Setting off along a planned route from a standstill, or after stopping to
    // turn: be lined up first. From 30 degrees off, the first block of walking
    // drifts a third of a block sideways, which in a passage one block wide is
    // into the wall.
    private static final float PATH_START = 15f;

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (leaving != null) {
            leave(mc);
            return;
        }

        // The Auto Mine key also works while a chest or the bag is open, so the bot
        // can be stopped at the bin. The game does not report keys there, so the
        // key is looked at here. Never where something is being written.
        if (Typing.keysWorkIn(mc.currentScreen)) {
            pollToggleKey();
        } else {
            toggleKeyWasDown = true; // held down from before it opened is not a press
        }

        if (!MassiveOsFreakyAddons.config.autoMineEnabled) {
            if (holding) {
                stopAll(mc);
            }
            return;
        }
        if (mc.thePlayer == null || mc.theWorld == null) {
            releaseKeys(mc);
            if (AutoEat.isEating()) {
                AutoEat.stop(mc);
            }
            return;
        }

        if (mc.currentScreen != null && !(mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiInventory)
                && !(mc.currentScreen instanceof net.minecraft.client.gui.GuiChat)) {
            // A screen is open (the deposit/shop, or the user's own) - stand still
            // and let the player do their thing. We never touch the inventory.
            releaseKeys(mc);
            if (AutoEat.isEating()) {
                AutoEat.stop(mc);
            }

            if (mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiContainer) {
                errandSince = System.currentTimeMillis(); // it opened: the trip is getting somewhere
                if (depositing) {
                    emptyInto(mc, false);
                } else if (storingIron && ironChest(mc) != null) {
                    emptyInto(mc, true);
                }
            }
            return;
        }
        if (!holding) {
            startedAt = System.currentTimeMillis();
            blocksBroken = 0;
            ironGot = 0;
            lastIron = -1;
        }
        holding = true;
        tick++;
        dugThisTick = false;
        humanAttackBridge = false;
        attackWasDown = humanAttackHeld;
        passingTick = false;
        if (humanAttackHeld) {
            BotKeys.set(mc.gameSettings.keyBindAttack.getKeyCode(), false);
            humanAttackHeld = false;
        }

        checkGhostBlocks(mc); // on errands too: the answer to the last block comes on the way out
        checkMineRefill(mc);
        countIron();

        // Teleported (mine reset also yanks us out)? Restart the pattern too; the
        // "outside the box" branch in doMine then walks us back to the start corner.
        if (lastPosSet) {
            double mdx = mc.thePlayer.posX - lastPosX;
            double mdy = mc.thePlayer.posY - lastPosY;
            double mdz = mc.thePlayer.posZ - lastPosZ;
            if (mdx * mdx + mdy * mdy + mdz * mdz > TELEPORT_DIST * TELEPORT_DIST) {
                restartPlan(mc);
            }
        }
        lastPosX = mc.thePlayer.posX;
        lastPosY = mc.thePlayer.posY;
        lastPosZ = mc.thePlayer.posZ;
        lastPosSet = true;

        applyRotation(mc); // every tick, for smooth turning
        checkStaffNearby(mc);
        if (leaving != null) {
            return;
        }

        if (AutoTrash.INSTANCE.isBusy()) {
            stopMining(mc); // it has something else in the hand until the next tick
            stopWalk(mc);
            return;
        }

        if (AutoEat.tick(mc)) {
            stopMining(mc);
            stopWalk(mc);
            return; // eating - hold still until we're fed, then resume
        }
        if (AutoEat.outOfFood(mc)) {
            leaveServer(mc, "§c[Auto Mine] Du har ikke mere mad i hotbaren! Disconnecter fra serveren.");
            return;
        }

        if (buying) {
            doBuy(mc);
            holdAttack(mc);
            return; // at the shop - hold off on mining
        }
        // Bought: a worn one picked up again there is thrown away too. Never down in the mine, where it is only picked up again.
        if (dropWorn && eyeDist(mc, shopSign()) > SHOP_NEAR) {
            dropWorn = false;
        }
        if (dropWorn && hasPickaxe(mc) && dropWornPickaxe(mc)) {
            stopMining(mc);
            stopWalk(mc);
            return; // throwing the old pickaxe away
        }
        // Keep a pickaxe in hand. Select a hotbar one if available, or automatically swap a whitelisted pickaxe from main inventory.
        if (!holdingPickaxe(mc) && !selectHotbarPickaxe(mc)) {
            if (swapMainInventoryPickaxe(mc)) {
                stopMining(mc);
                stopWalk(mc);
                return;
            }
            buying = true;
            newErrand();
            doBuy(mc);
            holdAttack(mc);
            return;
        }

        // Full-inventory routing: trash junk at the Skraldespand first (frees space,
        // keeps iron); once it's pure iron and full, put it where iron goes.
        //
        // A trip that has begun is finished. It used to be given up the moment a
        // slot came free, and taken up again when it filled, so walking over one
        // block on the way turned the bot round, again and again on the ladder.
        if (depositing) {
            if (hasJunk(mc)) {
                doDeposit(mc);
                holdAttack(mc);
                return;
            }
            depositing = false;
            target = null;
            clearPath();
        }
        if (storingIron) {
            if (ironInBag() > 0 && (ironChest(mc) != null || noRoomForIron(mc))) {
                doStoreIron(mc);
                holdAttack(mc);
                return;
            }
            storingIron = false;
            target = null;
            clearPath();
        }
        if (dumping || inventoryFull(mc) && hasJunk(mc) && noBin(mc)) {
            if (!dumping) {
                dumping = true;
                dropSince = 0;
                newErrand();
            }
            dropJunk(mc);
            holdAttack(mc);
        } else if (inventoryFull(mc) && hasJunk(mc)) {
            dropSince = 0;
            depositing = true;
            newErrand();
            doDeposit(mc);
            holdAttack(mc);
        } else if (noRoomForIron(mc)) {
            storingIron = true;
            newErrand();
            doStoreIron(mc);
            holdAttack(mc);
        } else {
            dropSince = 0;
            doMine(mc);
            applyHumanKeys(mc);
            holdTheEdge(mc);
        }
    }

    private long dropSince = 0;

    /**
     * Not every mine has a Skraldespand. With none picked for this mine (and the
     * built-in one far away) the junk is thrown on the ground, over at the sign
     * where pickaxes are bought. In the mine it would only be picked up again.
     */
    private boolean noBin(Minecraft mc) {
        MineProfile p = profile();
        if (p != null && p.depositSet) {
            return false;
        }
        return p != null && p.noDeposit || eyeDist(mc, DEFAULT_DEPOSIT_SIGN) > 64;
    }

    private static final double SHOP_NEAR = 7;
    private boolean dumping = false; // on the way to the pickaxe sign with junk, or throwing it there

    /** Is there a pickaxe sign to go to in this mine? */
    private boolean shopKnown(Minecraft mc) {
        MineProfile p = profile();
        return p != null && p.shopSet || eyeDist(mc, DEFAULT_SHOP_SIGN) <= 64;
    }

    /** Turned to the sign? What is thrown lands the way you look: there, and not where you walk back. */
    private boolean facesSign(Minecraft mc) {
        double dx = seen.xCoord - mc.thePlayer.posX, dz = seen.zCoord - mc.thePlayer.posZ;
        tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        tPitch = 0f;
        return System.currentTimeMillis() - readySince > 1500
                || Math.abs(MathHelper.wrapAngleTo180_float(tYaw - mc.thePlayer.rotationYaw)) < 15f;
    }

    private void dropJunk(Minecraft mc) {
        leftTheFace();
        stopMining(mc);
        long now = System.currentTimeMillis();
        if (dropSince == 0) {
            // No sign, or no way to it: here is better than standing still for ever.
            if (shopKnown(mc) && now - errandSince < ERRAND_GIVE_UP) {
                if (!walkToClick(mc, shopSign(), SignFinder.SHOP)) {
                    return;
                }
                if (!facesSign(mc)) {
                    return;
                }
            }
            dropSince = now;
            Pathfinder.log("[AutoMine] no Skraldespand here, dropping the junk at " + feetOf(mc) + ".");
        }
        stopWalk(mc);
        boolean more = AutoTrash.INSTANCE.makeRoom(mc);
        if (!more && !inventoryFull(mc) || more && now - dropSince > 20000 && !inventoryFull(mc)) {
            dumping = false;
            dropSince = 0;
            target = null;
            clearPath();
        } else if (!more || now - dropSince > 20000) {
            dumping = false;
            dropSince = 0;
            switchOff(mc);
            Toasts.say("§cAuto Mine: tasken er fuld, og skraldet kan ikke smides ud - slukket.");
            if (!SoundGl.play(Feel.Use.ALARM, 1f, 1f)) {
                mc.thePlayer.playSound("random.orb", 1f, 1f);
            }
        }
    }

    /**
     * Pathfinder rule 35: the short walks between one block and the next, at
     * the edge of a hole. On a planned route the route is trusted instead: it
     * has drops in it that are meant.
     */
    private void holdTheEdge(Minecraft mc) {
        if (path == null && mc.thePlayer.onGround
                && Pathfinder.overEdge(mc.theWorld, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ,
                        mc.thePlayer.motionX, mc.thePlayer.motionZ)) {
            BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), true);
            BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
        }
    }

    /**
     * Draw the bot's planned route (to the shop/deposit/start) as a line on the
     * floor.
     */
    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        boolean on = cfg.autoMineEnabled;
        if (!on && pickMode == PICK_NONE) {
            return;
        }
        // 0 everything, 1 only the block and the iron, 2 nothing. Picking a place
        // always shows what is being picked, whatever this says.
        int show = cfg.autoMineOutline == null ? 0 : cfg.autoMineOutline.intValue();
        MineOverlay.Colours t = MineOverlay.now(cfg);

        net.minecraft.entity.Entity viewer = MassiveOsFreakyAddons.renderViewer();
        float pt = event.partialTicks;
        double px = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * pt;
        double py = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * pt;
        double pz = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * pt;
        // A slow pulse, for the one thing on screen that is being worked on.
        float pulse = 0.5f + 0.5f * (float) Math.sin(Minecraft.getSystemTime() / 160.0);

        MineOverlay.begin(px, py, pz);

        // The mine: shown while it is being picked, or while the bot is on in
        // the dimension the mine is in. Quiet edges and bright corners, and a
        // frame at the height of the layer being worked.
        boolean customHere = cfg.mineAreaSet && mc.thePlayer.dimension == cfg.mineAreaDim;
        boolean mineHere = customHere || !cfg.mineAreaSet;
        if (pickMode == PICK_AREA || (on && mineHere && show == 0)) {
            int[] b = boxBounds();
            if (!MineOverlay.own(Mark.MINE_AREA, b[0], b[2], b[4], b[1], b[3], b[5], t.area, 0.95f, 2.5f, 0f)) {
                MineOverlay.edges(t, b[0], b[2], b[4], b[1], b[3], b[5], t.area, 0.28f, 1.5f);
                MineOverlay.corners(t, b[0], b[2], b[4], b[1], b[3], b[5], t.area, 0.95f, 2.5f);
            }
            if (on && currentLayerY >= b[2] && currentLayerY <= b[3]
                    && !MineOverlay.own(Mark.MINE_LAYER, b[0], currentLayerY, b[4], b[1], currentLayerY, b[5], t.layer, 0.7f, 2.0f, 0f)) {
                MineOverlay.frame(t, b[0], b[4], b[1], b[5], currentLayerY + 1.0, t.layer, 0.7f, 2.0f);
            }
        }

        if (on && mineHere && show == 0) {
            // Where it goes when it cannot mine: the shop sign, the bin, the place for iron.
            for (int i = 0; i < 3; i++) {
                BlockPos place = i == 0 ? shopSign() : (i == 1 ? depositSign() : ironDrop());
                int rgb = i == 0 ? t.shop : (i == 1 ? t.bin : t.drop);
                if (place.distanceSq(px, py, pz) < 64 * 64 && !MineOverlay.own(
                        i == 0 ? Mark.MINE_SHOP : i == 1 ? Mark.MINE_BIN : Mark.MINE_DROP, place, rgb, 0.9f, 2.5f, 0f)) {
                    MineOverlay.corners(t, place, rgb, 0.9f, 2.5f);
                }
            }
            Strokes pen = path == null || path.size() < 2 ? null : MineOverlay.pen(Mark.ROUTE_MINE);
            if (pen != null) {
                Pathfinder.route(pen, Mark.ROUTE_MINE, path, pathIndex, viewer, mc.thePlayer, pt, t.path, 0.9f, 3.0f, false);
            } else {
                MineOverlay.route(t, path, pathIndex - 1, t.path, 0.9f, 3.0f);
            }
            for (BlockPos given : unbreakableBlacklist) {
                if (Math.abs(given.getY() - currentLayerY) <= 1
                        && !MineOverlay.own(Mark.MINE_GIVEN_UP, given, t.warn, 0.6f, 1.5f, 0f)) {
                    MineOverlay.edges(t, given.getX(), given.getY(), given.getZ(), given.getX(), given.getY(),
                            given.getZ(), t.warn, 0.6f, 1.5f);
                }
            }
        }

        if (on && mineHere && show <= 1) {
            // Iron: the ore in the layer, faintly, and every piece on the ground
            // the bot counts as its own, with a line to the one it is fetching.
            for (BlockPos ore : ironOre) {
                if (!MineOverlay.own(Mark.MINE_IRON, ore, t.iron, 0.8f, 1.5f, 0f)) {
                    MineOverlay.topCorners(t, ore, t.iron, 0.8f, 1.5f);
                }
            }
            for (Integer id : ourIron) {
                net.minecraft.entity.Entity e = mc.theWorld.getEntityByID(id.intValue());
                if (e == null || e.isDead) {
                    continue;
                }
                double ex = e.lastTickPosX + (e.posX - e.lastTickPosX) * pt;
                double ey = e.lastTickPosY + (e.posY - e.lastTickPosY) * pt + 0.25;
                double ez = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt;
                boolean going = e == fetching;
                MineOverlay.diamond(t, ex, ey, ez, 0.22, t.iron, going ? 0.6f + 0.4f * pulse : 0.85f, going ? 3.0f : 2.0f);
                if (going) {
                    MineOverlay.line(t, px, py + 0.1, pz, ex, ey, ez, t.iron, 0.75f, 2.0f);
                }
            }

            // The block: the one it is walking to, or the one it is breaking.
            // (What it breaks is not always the one it is after: a block in the
            // way goes first.)
            BlockPos goal = target;
            BlockPos hit = mining;
            if (goal != null && !goal.equals(hit)) {
                boolean travelling = phase == Phase.DESTINATION;
                if (!MineOverlay.own(Mark.MINE_GOAL, goal, t.goal, travelling ? 0.95f : 0.6f, travelling ? 3.0f : 2.0f,
                        travelling ? 0.16f : 0.08f)) {
                    MineOverlay.fill(goal, t.goal, travelling ? 0.16f : 0.08f);
                    MineOverlay.edges(t, goal.getX(), goal.getY(), goal.getZ(), goal.getX(), goal.getY(), goal.getZ(),
                            t.goal, travelling ? 0.95f : 0.6f, travelling ? 3.0f : 2.0f);
                }
            }
            if (hit != null && !MineOverlay.own(Mark.MINE_DIG, hit, t.dig, 0.95f, 3.0f, 0.10f + 0.14f * pulse)) {
                MineOverlay.fill(hit, t.dig, 0.10f + 0.14f * pulse);
                MineOverlay.edges(t, hit.getX(), hit.getY(), hit.getZ(), hit.getX(), hit.getY(), hit.getZ(),
                        t.dig, 0.95f, 3.0f);
            }
        }

        // Picking: the first corner and the box it would make, or the block the
        // next right-click would take.
        MovingObjectPosition over = mc.objectMouseOver;
        BlockPos aimed = over != null && over.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                ? over.getBlockPos() : null;
        if (pickMode == PICK_AREA && pendingCorner1 != null) {
            BlockPos c = pendingCorner1;
            MineOverlay.fill(c, t.goal, 0.2f);
            MineOverlay.edges(t, c.getX(), c.getY(), c.getZ(), c.getX(), c.getY(), c.getZ(), t.goal, 0.95f, 3.0f);
            if (aimed != null) {
                MineOverlay.edges(t, Math.min(c.getX(), aimed.getX()), Math.min(c.getY(), aimed.getY()),
                        Math.min(c.getZ(), aimed.getZ()), Math.max(c.getX(), aimed.getX()),
                        Math.max(c.getY(), aimed.getY()), Math.max(c.getZ(), aimed.getZ()), t.goal, 0.9f, 2.5f);
            }
        } else if (pickMode != PICK_NONE && aimed != null) {
            MineOverlay.fill(aimed, t.goal, 0.12f + 0.12f * pulse);
            MineOverlay.edges(t, aimed.getX(), aimed.getY(), aimed.getZ(), aimed.getX(), aimed.getY(), aimed.getZ(),
                    t.goal, 0.95f, 3.0f);
        }

        MineOverlay.end();
    }

    /** "cmine1 vil blive resat om 3 sekunder", "b will be resetting in 10 seconds", "Minen er genoprettet". */
    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent event) {
        if (!MassiveOsFreakyAddons.config.autoMineEnabled || event.message == null) {
            return;
        }
        String said = EnumChatFormatting.getTextWithoutFormattingCodes(event.message.getUnformattedText());
        if (buying && MassiveOsFreakyAddons.config.autoMineEnabled && NO_MONEY.matcher(said).find()) {
            leaveServer(Minecraft.getMinecraft(),
                    "§c[Auto Mine] Du har ikke nok penge til en ny hakke! Disconnecter fra serveren.");
            return;
        }
        long in = resetIn(event.message.getUnformattedText());
        if (in >= 0) {
            resetSaidFor = System.currentTimeMillis() + in * 1000L;
        }
    }

    /** In how many seconds this line says a mine is filled up, 0 for now, or -1 when it says nothing of the kind. */
    static long resetIn(String line) {
        String s = line == null ? "" : line.toLowerCase();
        if (!RESET_SAID.matcher(s).find()) {
            return -1;
        }
        java.util.regex.Matcher m = RESET_IN.matcher(s);
        return m.find() ? Long.parseLong(m.group(1)) : 0;
    }

    /**
     * While something is being picked, right-clicks on blocks capture positions
     * instead of using the held item. The area takes two clicks, the three single
     * positions take one.
     */
    @SubscribeEvent
    public void onMouseInput(MouseEvent event) {
        if (pickMode == PICK_NONE) {
            return;
        }
        // button 1 = right-click, buttonstate true = pressed
        if (event.button != 1 || !event.buttonstate) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null || !mc.inGameHasFocus) {
            return;
        }
        if (mc.objectMouseOver == null
                || mc.objectMouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return;
        }
        BlockPos pos = mc.objectMouseOver.getBlockPos();
        event.setCanceled(true); // don't also use the held item / place a block

        CelleConfig cfg = MassiveOsFreakyAddons.config;
        MineProfile prof = cfg.activeMineProfile();
        int dim = mc.thePlayer.dimension;

        if (pickMode == PICK_SHOP) {
            pos = SignFinder.find(mc.theWorld, pos, SignFinder.SHOP);
            prof.setShop(pos, dim);
            finishPick(mc, cfg, "Pikaxe-skilt", pos);
            return;
        }
        if (pickMode == PICK_DEPOSIT) {
            pos = SignFinder.find(mc.theWorld, pos, SignFinder.BIN);
            prof.setDeposit(pos, dim);
            finishPick(mc, cfg, "Skraldespand", pos);
            return;
        }
        if (pickMode == PICK_IRON) {
            prof.setIron(pos, dim);
            finishPick(mc, cfg, "Jern-aflevering", pos);
            return;
        }

        if (pendingCorner1 == null) {
            pendingCorner1 = pos;
            Toasts.say(EnumChatFormatting.GOLD
                    + "[Auto Mine] Hjørne 1: " + posStr(pos) + ". Højreklik det 2. hjørne.");
            return;
        }

        // Second corner - save the area and rebuild the plan against it.
        prof.setArea(pendingCorner1, pos, dim);
        // The pre-profile fields are kept in step so an older build reading the
        // same config still finds the area where it expects it.
        cfg.mineAreaX1 = pendingCorner1.getX();
        cfg.mineAreaY1 = pendingCorner1.getY();
        cfg.mineAreaZ1 = pendingCorner1.getZ();
        cfg.mineAreaX2 = pos.getX();
        cfg.mineAreaY2 = pos.getY();
        cfg.mineAreaZ2 = pos.getZ();
        cfg.mineAreaDim = dim;
        cfg.mineAreaSet = true;
        cfg.save();

        pickMode = PICK_NONE;
        pendingCorner1 = null;
        plan = null; // force a rebuild against the new box next mine tick

        int[] b = boxBounds();
        int vol = (b[1] - b[0] + 1) * (b[3] - b[2] + 1) * (b[5] - b[4] + 1);
        Toasts.say(EnumChatFormatting.GREEN
                + "[Auto Mine] Mine-område sat for \"" + prof.displayName()
                + "\" (" + vol + " blokke). Start botten for at mine her.");
        MineGuide.picked();
    }

    private void finishPick(Minecraft mc, CelleConfig cfg, String what, BlockPos pos) {
        cfg.save();
        pickMode = PICK_NONE;
        pendingCorner1 = null;
        Toasts.say(EnumChatFormatting.GREEN
                + "[Auto Mine] " + what + " sat til " + posStr(pos)
                + " for \"" + cfg.activeMineProfile().displayName() + "\".");
        MineGuide.picked();
    }

    private static String posStr(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    /**
     * Restart the mining pattern from the top and drop any stale travel/target
     * state.
     */
    private void restartPlan(Minecraft mc) {
        stopMining(mc);
        planIndex = 0;
        orderedY = Integer.MIN_VALUE;
        finished = false;
        planIndexSince = System.currentTimeMillis();
        currentLayerY = MAX_Y;
        target = null;
        cachedDrop = null;
        phase = Phase.DESTINATION;
        echo.forget();
        cameBack.clear();
        redo.clear();
        currentLeftover = null;
        leftoverStart = 0;
        cleanupLayer = Integer.MIN_VALUE;
        unbreakableBlacklist.clear();
        unbreakableBlacklistTime.clear();
        idleTried = false;
        clearPath();
    }

    private void checkMineRefill(Minecraft mc) {
        long now = System.currentTimeMillis();
        boolean said = resetSaidFor > 0 && now > resetSaidFor - 2000 && now < resetSaidFor + RESET_LATE;
        if (!said && tick % 10 != 0) {
            return;
        }
        List<BlockPos> single = new ArrayList<BlockPos>(cameBack.keySet());
        single.addAll(unbreakableBlacklist);
        if (!refill.look(mc.theWorld, boxBounds(), single, now)) {
            return;
        }
        refills++;
        Pathfinder.log("[AutoMine-Reset] the mine was filled up, " + refill.came + " blocks seen coming back, "
                + (said ? now - resetSaidFor + " ms after the chat said" : "nothing in the chat")
                + ". From the top again.");
        resetSaidFor = 0;
        restartPlan(mc);
    }

    /**
     * Blocks that are not as gone as they look. Either the server put one back, or
     * it never broke there and is only missing on this screen (BlockEcho says which,
     * and has put that one back). Both are dug again straight away if in reach, else
     * in the sweep of the layer. One that will not stay broken is left alone: a
     * protected block kept the bot on the same spot for good, since every "break"
     * counted as getting somewhere.
     */
    private void checkGhostBlocks(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        for (BlockEcho.Verdict v : echo.tick(mc)) {
            ghosts++;
            closeOffUntil = tick + CLOSE_REST; // blocks that are not gone are not to be walked up to
            blocksBroken = Math.max(0, blocksBroken - 1);
            if (!inBox(v.pos)) {
                continue;
            }
            int times = cameBack.containsKey(v.pos) ? cameBack.get(v.pos) + 1 : 1;
            boolean give = times >= GHOST_TRIES;
            Pathfinder.log("[AutoMine-Ghost] " + v.pos + (v.ghost ? " was only gone here, not on the server" : " was put back by the server")
                    + ", " + times + " of " + GHOST_TRIES + (give ? ", leaving it." : ", again."));
            if (give) {
                cameBack.remove(v.pos);
                redo.remove(v.pos);
                unbreakableBlacklist.add(v.pos);
                unbreakableBlacklistTime.put(v.pos, now);
                if (v.pos.equals(target)) {
                    target = null;
                    stopMining(mc);
                }
                if (v.pos.equals(currentLeftover)) {
                    currentLeftover = null;
                    leftoverStart = 0;
                    cleanupSince = now;
                }
                planIndexSince = now;
            } else {
                cameBack.put(v.pos, times);
                redo.add(v.pos);
                finished = false;
            }
        }
    }

    /** A block that will not break at all: 2.8 seconds of digging and still there. */
    private void checkStalled(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (phase == Phase.MINING && target != null && !mc.theWorld.isAirBlock(target)) {
            long startTime = (target.equals(currentLeftover) && leftoverStart > 0) ? leftoverStart : planIndexSince;
            // Turning like a person and sneaking up to the block both take longer, and
            // they are not the block's fault: more time, and another go in half a minute.
            boolean human = HumanModel.isHumanized();
            if (startTime > 0 && now - startTime > (human ? 5000 : 2800)) {
                Pathfinder.log("[AutoMine-Ghost] Mining target stalled >" + (human ? "5" : "2.8") + "s at " + target + ", blacklisting ghost block.");
                unbreakableBlacklist.add(target);
                unbreakableBlacklistTime.put(target, human ? now - 90000 : now);
                if (target.equals(currentLeftover)) {
                    currentLeftover = null;
                    leftoverStart = 0;
                    cleanupSince = now;
                }
                target = null;
                planIndexSince = now;
            }
        }
    }

    /** A block that came back and is still to be dug: the nearest in reach, or any that no sweep will get to. */
    private BlockPos redoTarget(Minecraft mc, BlockPos feet) {
        BlockPos best = null;
        double near = Double.MAX_VALUE;
        for (Iterator<BlockPos> it = redo.iterator(); it.hasNext();) {
            BlockPos p = it.next();
            if (mc.theWorld.isAirBlock(p) || unbreakableBlacklist.contains(p)) {
                it.remove();
                continue;
            }
            double d = closestDist(mc, p);
            boolean reached = d <= MassiveOsFreakyAddons.config.autoMineReach && Math.abs(p.getY() - feet.getY()) <= 1
                    && p.getY() >= currentLayerY;
            if ((reached || p.getY() > currentLayerY || plan != null && planIndex >= plan.size()) && d < near) {
                near = d;
                best = p;
            }
        }
        return best;
    }

    private void doMine(Minecraft mc) {
        refreshBox(); // keep the live box (and START) in sync with the configured area
        recordBroken(mc); // note blocks we just finished breaking (for our-drop matching)
        claimDrops(mc); // claim iron that came out of our breaks

        BlockPos feet = new BlockPos(MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posY), MathHelper.floor_double(mc.thePlayer.posZ));

        checkStalled(mc);
        if (tick % 10 == 0) {
            findOre(mc, feet);
        }

        if (tick % 100 == 0) {
            findMissed(mc, feet);
        }

        if (target == null || mc.theWorld.isAirBlock(target)) {
            target = redoTarget(mc, feet);
            if (target != null) {
                planIndexSince = System.currentTimeMillis();
            } else {
                target = planTarget(mc);
            }
        }

        // Player Obstacle Avoidance: if another player is standing on target, skip it to avoid body conflict
        if (target != null && isPlayerOccupying(mc, target)) {
            Pathfinder.log("[AutoMine-Detour] Player standing on target " + target + ", skipping block for now.");
            advanceIndex();
            target = planTarget(mc);
        }

        // Stuck Detection and Recovery
        double px = mc.thePlayer.posX;
        double py = mc.thePlayer.posY;
        double pz = mc.thePlayer.posZ;
        // Standing still to dig a way through is work, not being stuck.
        // Close mine leans on the block it is digging: that is not being stuck either.
        boolean walking = ((path != null) || BotKeys.moves(mc.gameSettings.keyBindForward)) && pathDigging == null
                && !(closeMine() && mining != null);

        if (walking) {
            double distSq = (px - lastUnstuckX) * (px - lastUnstuckX)
                    + (py - lastUnstuckY) * (py - lastUnstuckY)
                    + (pz - lastUnstuckZ) * (pz - lastUnstuckZ);
            if (distSq > 0.05 * 0.05) { // we are moving
                lastUnstuckX = px;
                lastUnstuckY = py;
                lastUnstuckZ = pz;
                stuckTime = System.currentTimeMillis();
            } else { // we are not moving significantly
                if (System.currentTimeMillis() - stuckTime > 3000) { // stuck for 3 seconds!
                    // Trigger unstuck action!
                    if (System.currentTimeMillis() - lastUnstuckTime > 5000) {
                        Toasts.say(EnumChatFormatting.RED + "[Auto Mine] Sidder fast! Prøver at hoppe/rekalkulere...");
                        // 1. Try to jump
                        BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), true);
                        // 2. Clear path and target to force pathfinder recalculation
                        clearPath();
                        target = null;
                        lastUnstuckTime = System.currentTimeMillis();
                    }
                }
            }
        } else {
            stuckTime = System.currentTimeMillis();
            lastUnstuckX = px;
            lastUnstuckY = py;
            lastUnstuckZ = pz;
        }

        // Release jump after 200-400ms
        if (lastUnstuckTime > 0 && System.currentTimeMillis() - lastUnstuckTime > 200
                && System.currentTimeMillis() - lastUnstuckTime < 400) {
            BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
        }

        if (target == null) {
            // Whole plan cleared - idle. Every second, if the mine reset (blocks are
            // back), start the pattern over from the top. Checked from anywhere, so
            // it resumes even when we're standing outside the box on a reset.
            // With nothing left to mine, what is lying about is still worth having.
            if (nearBox(mc, 1.0) && fetchIron(mc, feet, true)) {
                return;
            }
            // The mine is empty until it is filled up again. Time to empty the bag,
            // rather than leave in the middle of the next round to do it.
            if (!idleTried && finished && startIdleTrip(mc)) {
                return;
            }
            stopMining(mc);
            stopWalk(mc);
            if (tick % 20 == 0 && mineIsFull(mc)) {
                planIndex = 0;
        orderedY = Integer.MIN_VALUE;
                idleTried = false;
                finished = false;
                planIndexSince = System.currentTimeMillis();
                currentLayerY = MAX_Y;
            }
            return;
        }

        // Layer completeness: before descending to a lower layer, sweep the layer we
        // just finished for any straggler blocks (skipped ones, or left by a player)
        // and clear them first. Gives up on a layer after timeout so we can't get wedged.
        int ty = target.getY();
        if (ty < currentLayerY) {
            BlockPos leftover = leftoverInLayer(mc, currentLayerY);
            if (leftover != null && !cleanupTimedOut(currentLayerY) && !onlyFarStrays(mc, currentLayerY)) {
                if (!leftover.equals(currentLeftover)) {
                    long now = System.currentTimeMillis();
                    currentLeftover = leftover;
                    leftoverStart = now;
                    cleanupSince = now; // reset layer cleanup timeout per block
                }
                target = leftover; // mine the closest unmined straggler on current layer
            } else {
                Pathfinder.log("[AutoMine-Layer] Layer " + currentLayerY + " clean! Descending to layer " + ty);
                currentLayerY = ty; // layer clean (or timed out) - descend
                currentLeftover = null;
                leftoverStart = 0;
            }
        } else if (ty > currentLayerY) {
            currentLayerY = ty; // went up (e.g. after a reset)
            currentLeftover = null;
            leftoverStart = 0;
        }

        // HOLES. A hole is ground lower than the floor of the layer being mined:
        // a pit somebody else dug. Three things are done about them.
        //
        // 1. Not walking in. Every straight walk the bot takes, to a block, to its
        //    iron, or the last step closer while mining, is first followed over the
        //    ground (groundHolds), and if it would step down into a hole the walk
        //    is not taken: the block is mined from where the bot stands, or the
        //    pathfinder finds the way round. A layer with pits in it still gets
        //    mined right through.
        // 2. Not making one under itself (wouldDropMe).
        // 3. Getting out. This used to be "join their layer": start a new layer
        //    at the bottom, which meant widening the pit from inside it and
        //    leaving everything above unmined, and before that could even start
        //    the old escape held the jump key down for good. With "Hul-udbrud" on
        //    (the default) the layer stays the layer and the block stays the
        //    target. That block is now two or more above, so the travel code
        //    below plans a route up to it; there is none on foot out of a pit,
        //    so the route is dug: a staircase (Pathfinder rule 19). With it off,
        //    the old joining of the layer is what happens.
        // (This sits after the layer has been settled above, not before: straight
        // after a restart the layer still reads as the top one for a tick, and
        // from down in the mine that looked like the deepest hole there is.)
        boolean down = inHole(mc, feet) && feet.getY() < currentLayerY - 1 && mc.thePlayer.onGround;
        if (down && !escapesHoles()) {
            skipToLayer(feet.getY());
            currentLayerY = feet.getY();
            target = planTarget(mc);
            if (target == null) {
                stopMining(mc);
                stopWalk(mc);
                return; // nothing left down here: the idle branch above takes over next tick
            }
            down = false;
        }
        if (down) {
            // Climbing out is not being stuck on a block: do not let the block be
            // given up on while we are on our way back to it.
            planIndexSince = System.currentTimeMillis();
            if (!climbingOut) {
                climbingOut = true;
                Pathfinder.log("[AutoMine-Hole] in a hole at " + feet + ", layer is " + currentLayerY + ". Climbing out.");
            }
        } else if (climbingOut && !inHole(mc, feet)) {
            climbingOut = false;
            Pathfinder.log("[AutoMine-Hole] out of the hole at " + feet + ".");
        }

        // Outside the mine outline (e.g. after buying a pickaxe, depositing, or a
        // reset teleport) - pathfind back to the start corner (routes around walls
        // it can't just jump).
        if (!nearBox(mc, 1.0)) {
            if (phase != Phase.DESTINATION) {
                travelSince = System.currentTimeMillis();
            }
            phase = Phase.DESTINATION;
            stopMining(mc);
            // Straight to the block, not by way of the first corner: that was often the
            // far end of the mine. The corner is for when there is no way to the
            // block, or the mine is too far off to have been sent to us.
            boolean direct = mc.theWorld.isBlockLoaded(target, false) && target.distanceSq(feet) < 48 * 48
                    && (pathMisses < 2 || !target.equals(pathGoal)) && System.currentTimeMillis() > cornerUntil;
            if (!direct && System.currentTimeMillis() > cornerUntil) {
                cornerUntil = System.currentTimeMillis() + 10000;
            }
            navigate(mc, direct ? target : START, direct ? 2.0 : 1.0);
            return;
        }

        // Phase decision: ARRIVAL wins. Close enough (right layer + within range)
        // means station and mine, no matter what leftover travel state exists.
        // The old check kept DESTINATION alive just because a path object still
        // existed - but navigate() re-plans a 1-waypoint path forever when you
        // stand at the goal, so the bot arrived and never started mining until
        // the stuck-timer kicked it. The path is cleared on entering MINING.
        double distToTarget = closestDist(mc, target);
        boolean verticalOff = (target.getY() > feet.getY() + 1) || (target.getY() < feet.getY() - 1);
        double reach = MassiveOsFreakyAddons.config.autoMineReach;
        if (HumanModel.isHumanized()) {
            // The real crosshair has to be on it, and from the eyes that is further
            // than from the feet. At 4.4 blocks it never was, and the block was
            // given up on. A person walks up to it anyway.
            // Unless something the screen does not show is in the way (heldBack).
            reach = Math.min(reach, tick >= closeOffUntil ? HUMAN_REACH : HUMAN_FAR);
        }
        // Still hanging on a ladder is not arriving, however near the block is.
        // Arriving drops the route, and with it everything that knows about
        // ladders: the bot let go, slid past the layer to the bottom of the
        // shaft, climbed back up to the block, "arrived", and slid down again.
        boolean hanging = mc.thePlayer.isOnLadder() && !mc.thePlayer.onGround;
        if (!verticalOff && distToTarget <= reach && !hanging) {
            if (phase != Phase.MINING && System.currentTimeMillis() - travelSince > 1000) {
                // The stall timers count time spent MINING a block, and they were
                // started when the block was picked. After a trip to the deposit the
                // walk back had used them up, so the first block was written off as a
                // ghost the moment we arrived, unmined. Start them on arrival. Only
                // after a real walk, though: flicking in and out of reach of a block
                // that will not break must not keep it alive.
                long now = System.currentTimeMillis();
                planIndexSince = now;
                if (leftoverStart > 0) {
                    leftoverStart = now;
                }
            }
            phase = Phase.MINING;
        } else {
            if (phase != Phase.DESTINATION) {
                travelSince = System.currentTimeMillis();
            }
            phase = Phase.DESTINATION;
        }
        // Within DESTINATION, a live path (or a level gap, or a hole in the
        // straight line) means follow the planner; otherwise walk straight at
        // the target. The hole check is what keeps the bot OUT of player-dug
        // pits without skipping the layer: the A* routes around drops.
        boolean needPath = (path != null) || verticalOff || hanging
                || (phase == Phase.DESTINATION && !straightWalkSafe(mc, feet, target));

        if (fetchIron(mc, feet, phase == Phase.DESTINATION)) {
            return;
        }

        if (phase == Phase.DESTINATION) {
            // --- DESTINATION PHASE (Travel & Navigation Only) ---
            stopMining(mc); // strictly no mining mid-travel

            if (needPath) {
                navigate(mc, target, 2.0); // navigate aims along the path (aimAlong)
            } else {
                clearPath();
                // Track the block we're walking to (look AT it, pitch down) instead
                // of staring at the horizon and only looking down on arrival - the
                // crosshair is already settled when we get in reach, so mining
                // starts instantly. Same walk direction (both aim at target x,z),
                // so no fight with the movement. Applies in normal and crazy mode.
                aimTrack(mc, target);
                approach(mc, target.getX() + 0.5, target.getZ() + 0.5);
            }
            return;
        }

        // --- MINING PHASE (Arrived in Reach, Mining Active) ---
        clearPath();
        
        // Mine-afstand: walk closer to the target block if farther than autoMineApproachDist,
        // otherwise halt movement keys and remain stationed at the configured distance.
        double approachDist = MassiveOsFreakyAddons.config.autoMineApproachDist;
        Vec3 past = null; // where to look to see the target past a block that is left alone
        boolean hidden = false; // ...or there is nowhere from here: go closer
        {
            Vec3 from = mc.thePlayer.getPositionEyes(1f);
            BlockPos first = firstHit(mc, from, new Vec3(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5));
            if (first != null && !first.equals(target) && unbreakableBlacklist.contains(first)) {
                past = seenPart(mc, from, target);
                hidden = past == null;
            }
        }
        boolean needCloser = distToTarget > approachDist;
        if (closeMine() && !hidden && tick >= closeOffUntil) {
            // 0.8 from the middle of a block is touching its side.
            double cdx = target.getX() + 0.5 - mc.thePlayer.posX;
            double cdz = target.getZ() + 0.5 - mc.thePlayer.posZ;
            needCloser = Math.sqrt(cdx * cdx + cdz * cdz) > 0.85;
            checkCloseWalk(mc, needCloser);
        } else if (HumanModel.isHumanized() && !hidden) {
            // Humanized: walk up to the block like a person does, about one block
            // from it (his median offset from the block while looking at it is 0.9).
            double hdx = target.getX() + 0.5 - mc.thePlayer.posX;
            double hdz = target.getZ() + 0.5 - mc.thePlayer.posZ;
            needCloser = Math.sqrt(hdx * hdx + hdz * hdz) > 1.1;
        }
        if ((needCloser || hidden) && groundHolds(mc, target.getX() + 0.5, target.getZ() + 0.5, 1.5)) {
            approach(mc, target.getX() + 0.5, target.getZ() + 0.5);
        } else {
            // Near enough, or the way nearer is over a hole: the block is within
            // reach either way, so it is mined from here.
            stopWalk(mc);
        }
        if (closeMine()) {
            // Shift once it stands there. Not on the way: shift will not step off
            // any edge, and the bot was left hanging by the pits in a layer.
            BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), !BotKeys.holds(mc.gameSettings.keyBindForward));
            BotKeys.set(mc.gameSettings.keyBindSprint.getKeyCode(), false);
        }

        MovingObjectPosition mop = mc.objectMouseOver;
        BlockPos looked = mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                ? mop.getBlockPos()
                : null;
        double distToLooked = looked != null ? closestDist(mc, looked) : Double.MAX_VALUE;
        // Hard layer guard: NEVER break a block below the working layer.
        boolean belowLayer = looked != null && looked.getY() < currentLayerY;

        // Check for Y-axis / line-of-sight block obstructions between player eyes and target
        BlockPos effectiveTarget = target;
        Vec3 eyes = new Vec3(mc.thePlayer.posX, mc.thePlayer.posY + mc.thePlayer.getEyeHeight(), mc.thePlayer.posZ);
        boolean human = HumanModel.isHumanized();
        Vec3 tVec = new Vec3(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
        MovingObjectPosition losHit = mc.theWorld.rayTraceBlocks(eyes, tVec, false, true, false);
        if (losHit != null && losHit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            BlockPos blocker = losHit.getBlockPos();
            if (blocker != null && !blocker.equals(target) && inBox(blocker)
                    && blocker.getY() >= currentLayerY && !mc.theWorld.isAirBlock(blocker)
                    && !unbreakableBlacklist.contains(blocker)) {
                effectiveTarget = blocker;
            }
        }

        // Smooth camera aim at effective target block (clearing any Y-axis obstruction first)
        aimAt(mc, effectiveTarget);
        if (past == null) {
            if (!human || nearlyThrough(mc, effectiveTarget)) {
                leanToNext(mc, eyes, effectiveTarget);
            }
        } else if (effectiveTarget.equals(target)) {
            double dx = past.xCoord - eyes.xCoord, dy = past.yCoord - eyes.yCoord, dz = past.zCoord - eyes.zCoord;
            tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            tPitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        }
        if (human && needCloser && mining == null && !dugThisTick && gettingNearer(mc)) {
            // Still walking up to the block: look ahead like when walking, look
            // down at the block once standing by it. Or once something is in the
            // way: with the eyes up it was never dug, and the bot stood there.
            tPitch = clamp(tPitch, 14f, 24f);
        }

        // Raytrace bypass: if aimed towards effective target within reach but raytrace hit non-box block or missed
        if (!human) {
            float yawDiff = Math.abs(MathHelper.wrapAngleTo180_float(tYaw - mc.thePlayer.rotationYaw));
            float pitchDiff = Math.abs(tPitch - mc.thePlayer.rotationPitch);
            boolean lookingAtTarget = yawDiff < 30f && pitchDiff < 30f;
            if (lookingAtTarget && distToTarget <= reach + 0.3) {
                if (looked == null || !inBox(looked)) {
                    looked = effectiveTarget;
                    distToLooked = distToTarget;
                }
            }
        }

        if (looked != null && inBox(looked) && !belowLayer && !unbreakableBlacklist.contains(looked)
                && !mc.theWorld.isAirBlock(looked) && distToLooked <= (reach + 0.25)
                && (!human || looked.equals(effectiveTarget))) {
            if (isPlayerOccupying(mc, looked)) {
                // Somebody is standing on or over it: leave it be.
                if (tick % 10 == 0) {
                    Pathfinder.log("[AutoMine-Mine] Skipping " + looked + " - player on block");
                }
                stopMining(mc);
                return;
            }
            if (tick % 10 == 0) {
                Pathfinder.log("[AutoMine-Mine] target=" + effectiveTarget + " looked=" + looked
                        + " layerY=" + currentLayerY + " feetY=" + feet.getY()
                        + " distT=" + String.format("%.2f", distToTarget)
                        + " distL=" + String.format("%.2f", distToLooked) + " reach=" + reach);
            }
            if (wouldDropMe(mc, looked)) {
                // The block under our feet, with nothing beneath it. Leave it for
                // two minutes: by then we are standing somewhere else.
                if (unbreakableBlacklist.add(looked)) {
                    Pathfinder.log("[AutoMine-Hole] " + looked + " is all that is holding us up, leaving it.");
                }
                unbreakableBlacklistTime.put(looked, System.currentTimeMillis());
                stopMining(mc);
                if (looked.equals(target)) {
                    target = null;
                }
                return;
            }
            mineLookedAt(mc, looked, (mop != null && looked.equals(mop.getBlockPos())) ? mop.sideHit : EnumFacing.UP);
        } else {
            if (belowLayer && tick % 10 == 0) {
                Pathfinder.log("[AutoMine-Mine] REFUSED below-layer block looked=" + looked
                        + " layerY=" + currentLayerY + " (target=" + effectiveTarget + ")");
            }
            // Stationed at destination, waiting for crosshair to settle on target
            stopMining(mc);
        }
    }

    /**
     * Go and get a piece of our iron, if there is one that needs going after
     * (see the note at COLLECT_R). True when this tick was spent on that.
     *
     * While mining it waits for the block in hand to break: walking off in the
     * middle of one throws away the work already done on it. {@code leaving}
     * says the bot is about to walk away from here anyway, so anything of ours
     * still on the ground is fetched first.
     */
    private boolean fetchIron(Minecraft mc, BlockPos feet, boolean leaving) {
        boolean crazy = MassiveOsFreakyAddons.config.autoMineCrazy;
        boolean collect = crazy || (MassiveOsFreakyAddons.config.autoMineCollectDrops == null || MassiveOsFreakyAddons.config.autoMineCollectDrops);
        EntityItem drop = collect ? currentDrop(mc, leaving || crazy) : null;
        if (drop != null && !dropWorthTheWalk(mc, feet, drop)) {
            drop = null;
        }
        boolean betweenBlocks = leaving || mining == null;
        // Never from a ladder: there, forward is up.
        boolean hanging = mc.thePlayer.isOnLadder() && !mc.thePlayer.onGround;
        if (drop == null || hanging || !(crazy || betweenBlocks || drop == fetching)) {
            fetching = null;
            return false;
        }
        long now = System.currentTimeMillis();
        if (drop != fetching) {
            fetching = drop;
            fetchSince = now;
        }
        if (now - fetchSince > (crazy ? 3000 : FETCH_GIVE_UP)) {
            Pathfinder.log(String.format("[AutoMine-Iron] could not get to the iron at %.1f %.1f %.1f, leaving it for now.",
                    drop.posX, drop.posY, drop.posZ));
            ironLeft.put(drop.getEntityId(), now + FETCH_LEAVE);
            fetching = null;
            cachedDrop = null;
            return false;
        }
        // Walking off for iron is not being stuck on the block: its clocks wait.
        planIndexSince = now;
        if (leftoverStart > 0) {
            leftoverStart = now;
        }
        stopMining(mc);
        aimAtEntity(mc, drop);
        approach(mc, drop.posX, drop.posZ, crazy); // crazy mode sprints for it
        return true;
    }

    /**
     * Walk toward (x,z) but only once we're roughly facing that direction, and
     * auto-jump when we bump a wall. Rotating-while-walking is what makes a bot
     * drift and circle, so we gate movement on the yaw being close first.
     */
    private void approach(Minecraft mc, double x, double z) {
        approach(mc, x, z, false);
    }

    /**
     * As approach, but sprint + sprint-jump (bunny-hop) on a long straight stretch.
     */
    private void approach(Minecraft mc, double x, double z, boolean sprint) {
        double dx = x - mc.thePlayer.posX;
        double dz = z - mc.thePlayer.posZ;
        float wantYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        boolean crazy = MassiveOsFreakyAddons.config.autoMineCrazy;
        if (crazy) {
            mc.thePlayer.rotationYaw = wantYaw; // crazy mode: snap and go
        }
        float diff = Math.abs(MathHelper.wrapAngleTo180_float(wantYaw - mc.thePlayer.rotationYaw));

        BlockPos feet = new BlockPos(MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posY), MathHelper.floor_double(mc.thePlayer.posZ));
        boolean onLadder = Pathfinder.isLadder(mc.theWorld, feet) || Pathfinder.isLadder(mc.theWorld, feet.up())
                || Pathfinder.isLadder(mc.theWorld, feet.down());

        // Inside the mine a human keeps walking and strafes round a 90 degree turn
        // instead of stopping to swing round. The strict gate stays everywhere else.
        float gate = WALK_ANGLE;
        if (HumanModel.isHumanized() && !onLadder && inMineForHuman(mc)) {
            gate = 115f;
        }

        // Not "or on a ladder", as it was: beside the shaft that pushed at whatever
        // the bot happened to face, and pushing from a ladder cell is climbing.
        if (diff < gate) {
            walkForward(mc);
            boolean sprinting = sprint && diff < 12f && !onLadder; // only sprint when well-lined-up and not on ladder
            BotKeys.set(mc.gameSettings.keyBindSprint.getKeyCode(), sprinting);
            if (sprinting) {
                BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(),
                        mc.thePlayer.onGround || Pathfinder.shouldSwimUp(mc.thePlayer));
            }
        } else {
            stopWalk(mc);
        }
    }

    /**
     * As approach(), but for following a planned path: once moving, the facing gate
     * widens to WALK_KEEP so we walk straight through the small 45-degree jogs
     * between diagonal waypoints instead of stuttering to a stop at each one. The
     * strict WALK_ANGLE gate still applies from a standstill, and approach() keeps
     * it for in-mine block/drop moves where drifting matters more than flow.
     */
    private void approachPath(Minecraft mc, double x, double z, boolean sprint, boolean hop, boolean climbs, boolean stepUp) {
        double dx = x - mc.thePlayer.posX;
        double dz = z - mc.thePlayer.posZ;
        float wantYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        boolean crazy = MassiveOsFreakyAddons.config.autoMineCrazy;
        if (crazy) {
            mc.thePlayer.rotationYaw = wantYaw; // crazy mode: snap and go
        }
        float diff = Math.abs(MathHelper.wrapAngleTo180_float(wantYaw - mc.thePlayer.rotationYaw));
        float gate = pathWalking ? WALK_KEEP : PATH_START;

        BlockPos feet = new BlockPos(MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posY), MathHelper.floor_double(mc.thePlayer.posZ));
        boolean onLadder = Pathfinder.isLadder(mc.theWorld, feet) || Pathfinder.isLadder(mc.theWorld, feet.up())
                || Pathfinder.isLadder(mc.theWorld, feet.down());

        if (onLadder || diff < gate) {
            pathWalking = true;
            walkForward(mc);
            if (!climbs && !Pathfinder.shouldSwimUp(mc.thePlayer)) {
                // Pathfinder rule 24: walkForward jumps at any bump, which in the mine
                // is right, there is always a block to get onto. On a planned route a
                // bump with nothing to climb is a wall beside us: no hop on the spot.
                BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
            }
            if (stepUp && !onLadder) {
                BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), true); // Pathfinder rule 30
            }
            boolean sprinting = sprint && diff < 12f && !onLadder; // only sprint when well-lined-up and not on ladder
            BotKeys.set(mc.gameSettings.keyBindSprint.getKeyCode(), sprinting);
            // A hop cannot be steered, so it wants the aim closer than a sprint does.
            if (sprinting && hop && diff < HOP_ANGLE && Pathfinder.passable(mc.theWorld, feet.up().up())) {
                BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), true);
            }
            pathSprinting = sprinting;
        } else {
            // Stopped to swing round. Pathfinder rule 25: and stop, rather than coast on.
            stopWalk(mc);
            BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), Pathfinder.shouldBrake(mc.thePlayer));
        }
    }

    /**
     * Travel aim: yaw toward the waypoint, but pitch held near the horizon (about
     * head height over the waypoint) instead of staring down at the floor block
     * like aimAt() would. aimAt() stays for mining, where the crosshair has to be
     * on the block; this is just for walking, where the floor-stare looked janky.
     */
    private void aimAlong(Minecraft mc, BlockPos step) {
        double dx = (step.getX() + 0.5) - mc.thePlayer.posX;
        double dy = (step.getY() + 1.5) - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = (step.getZ() + 0.5) - mc.thePlayer.posZ;
        double dh = Math.sqrt(dx * dx + dz * dz);
        tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        tPitch = (float) (-Math.toDegrees(Math.atan2(dy, dh)));
        if (HumanModel.isHumanized()) {
            // Walk looking ahead, not down at the waypoint by the feet.
            tPitch = clamp(tPitch, -20f, 24f);
        }
    }

    /**
     * Plan a travel route, from the kindest kind to the roughest, and take the
     * first that gets there:
     *
     *  1. On foot and by ladder, dropping no further than costs nothing.
     *  2. The same, digging through mine blocks where it has to (a staircase
     *     out of a pit, a step up the far side of a trench).
     *  3. With drops that hurt, as far as the health allows.
     *  4. Those, and digging.
     *
     * Mining is a last resort, not an equal option - otherwise the bot would
     * mine toward the goal instead of detouring to the ladder, i.e. "never use
     * the ladder". And a fall that hurts comes after even that: it used to be
     * the first choice, so every trip back from the shop ended in a 14 block
     * jump into the mine past the ladder standing next to it.
     */
    private List<BlockPos> planTravelPath(Minecraft mc, World w, BlockPos feet, BlockPos goal, double reach) {
        int hurt = Pathfinder.safeFall(mc.thePlayer);
        int free = Math.min(hurt, Pathfinder.FREE_FALL);
        long now = System.currentTimeMillis();
        pathMined = false;

        // A search that fails has looked at everywhere it could get to. Inside
        // the mine the digging search finds every route the plain one would, so
        // when the plain one has just failed from here there is no point asking
        // it again for the block next door.
        List<BlockPos> air = null;
        boolean skipAir = inBox(goal) && now - airFailedAt < 3000;
        if (!skipAir) {
            air = Pathfinder.findPath(w, feet, goal, reach, PATH_BUDGET, free, false);
            if (arrives(air, goal, reach) && !Pathfinder.endsHanging(w, air)) {
                return air;
            }
            airFailedAt = now;
        }
        List<BlockPos> mined = Pathfinder.findPath(w, feet, goal, reach, PATH_BUDGET, free, true);
        if (arrives(mined, goal, reach) && (!Pathfinder.endsHanging(w, mined) || arrives(air, goal, reach))) {
            if (Pathfinder.endsHanging(w, mined)) {
                return air; // nothing to stand on near it either way: no reason to dig
            }
            pathMined = true;
            return mined;
        }
        if (hurt > free) {
            List<BlockPos> fall = Pathfinder.findPath(w, feet, goal, reach, PATH_BUDGET, hurt, false);
            if (arrives(fall, goal, reach)) {
                Pathfinder.log("[AutoMine-Path] no way to " + goal + " without a fall that hurts, taking it.");
                return fall;
            }
            List<BlockPos> fallMined = Pathfinder.findPath(w, feet, goal, reach, PATH_BUDGET, hurt, true);
            if (arrives(fallMined, goal, reach)) {
                pathMined = true;
                return fallMined;
            }
        }
        // Nothing gets there. Take whichever of the gentle two ends nearest, as
        // long as it does not end at the bottom of a hole: "as near as I can get"
        // is no reason to climb into one.
        if (endsInHole(air)) {
            air = null;
        }
        if (endsInHole(mined)) {
            mined = null;
        }
        if (mined == null || mined.isEmpty()) {
            return air;
        }
        if (air != null && !air.isEmpty() && endDistSq(air, goal) <= endDistSq(mined, goal)) {
            return air;
        }
        pathMined = true;
        return mined;
    }

    /** True if this path's last waypoint is where the search counts the goal as reached. */
    private static boolean arrives(List<BlockPos> path, BlockPos goal, double reach) {
        return path != null && !path.isEmpty() && endDistSq(path, goal) <= reach * reach;
    }

    private boolean endsInHole(List<BlockPos> path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        BlockPos end = path.get(path.size() - 1);
        return inFootprint(end.getX(), end.getZ()) && end.getY() < currentLayerY && end.getY() >= MIN_Y;
    }

    private static double endDistSq(List<BlockPos> path, BlockPos goal) {
        BlockPos end = path.get(path.size() - 1);
        return end.distanceSq(goal.getX(), goal.getY(), goal.getZ());
    }

    /** Plan the route to {@code goal} afresh from where the player stands. */
    private void replan(Minecraft mc, World w, BlockPos feet, BlockPos goal, double reach, long now) {
        long began = System.nanoTime();
        // Mid-hop, on a slab, against a fence: plan from the cell really stood in (Pathfinder rule 38).
        feet = Pathfinder.startCell(w, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        path = planTravelPath(mc, w, feet, goal, reach);
        pathIndex = 0;
        pathSearchAt = now;
        boolean found = path != null && !path.isEmpty();
        // One line per search, so the log shows what each one cost in the real game.
        Pathfinder.log("[AutoMine-Path] " + feet + " -> " + goal + ": "
                + (found ? path.size() + " waypoints" + (pathMined ? ", digging" : "") : "no route")
                + ", " + Pathfinder.lastExpanded + " nodes, " + (System.nanoTime() - began) / 1000000 + " ms");
        if (!found) {
            pathMisses++;
            pathSound = false;
            return;
        }
        pathMisses = 0;
        pathProgressAt = now;
        pathSound = Pathfinder.pathWhole(w, path, pathMined);
    }

    /**
     * Route to within {@code reach} of {@code goal} using a planned path (so it
     * goes
     * around/over 2-high walls and up ladders), following it waypoint by waypoint.
     * While no path is found yet it stands still and keeps searching - it never
     * walks
     * blindly straight at the goal.
     */
    private void navigate(Minecraft mc, BlockPos goal, double reach) {
        if (BaritoneIntegration.isAvailable()) {
            boolean goalMoved = pathGoal == null || !pathGoal.equals(goal);
            if (goalMoved) {
                BaritoneIntegration.walkTo(goal);
                pathGoal = goal;
            }
            return;
        }
        World w = mc.theWorld;
        BlockPos feet = new BlockPos(MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posY), MathHelper.floor_double(mc.thePlayer.posZ));

        long now = System.currentTimeMillis();
        if (pathGoal == null || !pathGoal.equals(goal)) {
            // New destination - search right away.
            pathGoal = goal;
            pathMisses = 0;
            pathTighten = 0.0;
            replan(mc, w, feet, goal, reach, now);
        }
        double asked = reach;
        reach = asked - pathTighten; // see the end-of-route case below
        if (path == null) {
            // No route yet. A search that finds nothing has run its whole budget, and
            // the world rarely changes in a second: retry after 1s, then 2s, then 4s.
            if (now - pathSearchAt >= 1000L << Math.min(Math.max(pathMisses - 1, 0), 2)) {
                replan(mc, w, feet, goal, reach, now);
            }
        } else if (now - pathProgressAt > 3000) {
            // Stuck - re-search (throttled so the A* isn't run every tick).
            if (now - pathSearchAt >= 1000) {
                replan(mc, w, feet, goal, reach, now);
            }
        } else if (pathSound && now - pathSearchAt >= REPLAN_BROKEN
                && Pathfinder.pathBroken(w, path, pathIndex, pathMined)) {
            // Pathfinder rule 20: the mine refilled, or someone dug the floor out
            // from under the route. Plan again now, not after 3s of being stuck.
            Pathfinder.log("[AutoMine-Replan] route broken ahead of waypoint " + pathIndex + ", planning again.");
            replan(mc, w, feet, goal, reach, now);
        } else if (now - pathSearchAt >= REPLAN_BROKEN
                && Pathfinder.offRoute(w, feet, mc.thePlayer.onGround, path, pathIndex)) {
            Pathfinder.log("[AutoMine-Replan] on a ladder the route does not use, planning again.");
            replan(mc, w, feet, goal, reach, now);
        }

        if (path == null || path.isEmpty()) {
            // No route yet - stand still and keep searching, don't walk blindly.
            stopWalk(mc);
            return;
        }

        // Drop waypoints we've reached (looking a few ahead, so overshooting a
        // corner recaptures the path instead of walking back to it).
        int reached = Pathfinder.consumeWaypoints(w, path, pathIndex,
                mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        if (reached != pathIndex) {
            pathIndex = reached;
            pathProgressAt = System.currentTimeMillis();
        }
        if (pathIndex >= path.size()) {
            BlockPos end = path.get(path.size() - 1);
            double ex = end.getX() + 0.5 - mc.thePlayer.posX, ez = end.getZ() + 0.5 - mc.thePlayer.posZ;
            if (endDistSq(path, goal) > reach * reach) {
                // Reached the end of a partial path but not the goal yet - re-plan from
                // here right away (new chunks loaded as we walked), like PathWalker does,
                // instead of standing frozen for the re-search throttle. But not every
                // tick: when the next route ends here as well, that is a whole search
                // twenty times a second.
                if (now - pathSearchAt < REPLAN_BROKEN) {
                    stopWalk(mc);
                    return;
                }
                replan(mc, w, feet, goal, reach, now);
            } else if (ex * ex + ez * ez > 0.35 * 0.35) {
                // A whole route, and its last waypoint was ticked off from up to 0.8
                // away like any other. Walk it out: planning again from here only
                // hands back "you are there" while the caller, who measures from the
                // eyes, says not quite, every tick.
                pathIndex = path.size() - 1;
            } else if (now - pathSearchAt >= 1000) {
                // Standing on the end of a whole route and still being sent on: the
                // caller wants us nearer than the reach it asked for. Ask for less.
                double tighter = Math.min(pathTighten + 0.5, Math.max(0.0, asked - 1.0));
                if (tighter > pathTighten) {
                    Pathfinder.log("[AutoMine-Path] at the end of the route and not there yet, planning "
                            + tighter + " closer.");
                }
                pathTighten = tighter;
                reach = asked - pathTighten;
                replan(mc, w, feet, goal, reach, now);
            } else {
                stopWalk(mc);
                return;
            }
            if (path == null || path.isEmpty()) {
                stopWalk(mc);
                return; // no route from here - the throttled re-search above retries
            }
        }
        BlockPos step = Pathfinder.getLineOfSightTarget(w, feet, path, pathIndex,
                mc.thePlayer.posX, mc.thePlayer.posZ);
        BlockPos ladderPos = Pathfinder.getClimbableLadder(w, feet, step);

        // A block in the way of the next move (Pathfinder rule 19): the step itself,
        // the ceiling over us for a hop up, the column down to a lower step.
        BlockPos toBreak = Pathfinder.obstruction(w, feet, step, pathMined);
        if (toBreak != null) {
            stopWalk(mc);
            if (!isMinableBlock(w, toBreak)) {
                // Not ours to dig: it is outside the mine, so the route is stale.
                // Punching at it got us nowhere and looked like a bot doing it.
                if (now - pathSearchAt >= REPLAN_BROKEN) {
                    Pathfinder.log("[AutoMine-Replan] " + toBreak + " is in the way and not a mine block, planning again.");
                    replan(mc, w, feet, goal, reach, now);
                }
                return;
            }
            if (ladderPos != null) {
                BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), true);
            }
            if (!toBreak.equals(pathDigging)) {
                // On to the next block: that is progress, even though no waypoint
                // has been ticked off.
                pathDigging = toBreak;
                pathDiggingSince = now;
                pathProgressAt = now;
            } else if (now - pathDiggingSince > DIG_GIVE_UP) {
                // It will not break: protected, or the server keeps putting it back.
                // Mark it and plan a way that does not go through it, or the bot
                // stands here hitting it until someone notices.
                Pathfinder.log("[AutoMine-Replan] " + toBreak + " will not break, planning a way round it.");
                unbreakableBlacklist.add(toBreak);
                unbreakableBlacklistTime.put(toBreak, now);
                pathDigging = null;
                stopMining(mc);
                replan(mc, w, feet, goal, reach, now);
                return;
            }
            aimAt(mc, toBreak);
            mineLookedAt(mc, toBreak, EnumFacing.UP);
            return;
        }
        pathDigging = null;

        // A gap to jump, or a ladder: which keys is settled in Pathfinder (rules 11,
        // 27, 32 to 34), the same for all three bots, so they cannot drift apart.
        Pathfinder.Keys keys = Pathfinder.leapKeys(w, mc.thePlayer, feet, path, pathIndex);
        boolean leaping = keys != null;
        if (keys == null) {
            keys = Pathfinder.ladderKeys(w, mc.thePlayer, feet, path, pathIndex, step);
        }
        if (keys != null) {
            if (tick % 5 == 0 || leaping && keys.jump) {
                Pathfinder.log(String.format("[AutoMine-%s] at %.2f %.2f %.2f step=%s%s%s", leaping ? "Leap" : "Ladder",
                        mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, step,
                        keys.forward ? " forward" : "", keys.jump ? " jump" : ""));
            }
            // At once, never eased: on a ladder a tick spent turning is a tick of sliding down.
            // Humanized mode still caps a single tick at his largest step. What is seen
            // on screen is smoothed apart from this (onFrame).
            if (HumanModel.isHumanized()) {
                humanSnap(mc, keys.yaw);
            } else {
                mc.thePlayer.rotationYaw = keys.yaw;
            }
            tYaw = keys.yaw;
            tPitch = leaping ? 20f : 0f;
            stopWalk(mc);
            BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), keys.forward);
            BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), keys.jump);
            return;
        }

        aimAlong(mc, step);
        if (Pathfinder.isLadder(w, feet) && !mc.thePlayer.onGround) {
            // Stepping off a ladder sideways. Forward is held all the while on a
            // ladder, so turn at once: eased round from facing the wall, the first
            // half second of "forward" was into the wall, which is climbing.
            if (HumanModel.isHumanized()) {
                humanSnap(mc, tYaw);
            } else {
                mc.thePlayer.rotationYaw = tYaw;
            }
        }
        // Pathfinder rule 23: run only where there is room to stop. More room is
        // asked to start a sprint than to keep one, so the FOV doesn't pump.
        double px = mc.thePlayer.posX, pz = mc.thePlayer.posZ;
        boolean sprint = Pathfinder.sprintRoom(step, px, pz, pathSprinting);
        approachPath(mc, step.getX() + 0.5, step.getZ() + 0.5, sprint,
                sprint && Pathfinder.hopRoom(w, feet, step, px, pz), Pathfinder.routeClimbs(w, feet, step),
                Pathfinder.hopStep(w, mc.thePlayer, feet, step));
    }

    private void clearPath() {
        if (BaritoneIntegration.isAvailable()) {
            BaritoneIntegration.cancel();
        }
        path = null;
        pathGoal = null;
        pathIndex = 0;
        pathMined = false;
        pathSound = false;
    }

    /** Ticks the block in hand has been dug. Nothing is, for five ticks after one breaks. */
    private int dug;
    /** True on ticks a valid mine block was worked, so the real attack key is held on those. */
    private boolean dugThisTick;
    /** Whether the attack key is down because we pressed it. */
    private boolean humanAttackHeld;
    /** The same, for the tick before this one. */
    private boolean attackWasDown;
    /** The key stays down this tick though nothing of ours is under the crosshair yet. */
    private boolean passingTick;

    private void mineLookedAt(Minecraft mc, BlockPos pos, EnumFacing side) {
        if (mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiInventory
                || mc.currentScreen instanceof net.minecraft.client.gui.GuiChat) {
            return;
        }
        boolean humanDelays = !MassiveOsFreakyAddons.config.autoMineCrazy
                && (MassiveOsFreakyAddons.config.autoMineHumanizedDelays == null || MassiveOsFreakyAddons.config.autoMineHumanizedDelays);
        if (humanDelays && System.currentTimeMillis() < nextBlockDelayUntil) {
            return;
        }
        if (side == null) {
            side = EnumFacing.UP;
        }
        // Only when a block really was being dug. On the way to the next one the
        // crosshair passes others, and each of those counted as a change of mind.
        if (mining != null && !mining.equals(pos) && humanDelays && dug > 1) {
            nextBlockDelayUntil = System.currentTimeMillis() + (HumanModel.isHumanized() ? 2 + rng.nextInt(16) : 45 + rng.nextInt(65));
        }
        mining = pos;
        if (HumanModel.isHumanized()) {
            // Real attack key held (set in applyHumanKeys): the game digs vanilla way.
            // Only dig by hand when the game will not, e.g. the window lost focus.
            dugThisTick = true;
            net.minecraft.block.state.IBlockState was = mc.theWorld.getBlockState(pos);
            miningWas = was;
            boolean there = !mc.theWorld.isAirBlock(pos);
            if (mc.currentScreen != null || !mc.inGameHasFocus) {
                mc.playerController.onPlayerDamageBlock(pos, side);
                if (there && mc.theWorld.isAirBlock(pos)) {
                    echo.broke(pos, was);
                    miningWas = null; // said once, recordBroken need not say it again
                }
                mc.thePlayer.swingItem();
            }
            dug = mc.playerController.getIsHittingBlock() ? dug + 1 : 0;
            return;
        }
        net.minecraft.block.state.IBlockState was = mc.theWorld.getBlockState(pos);
        boolean there = !mc.theWorld.isAirBlock(pos);
        mc.playerController.onPlayerDamageBlock(pos, side);
        if (there && mc.theWorld.isAirBlock(pos)) {
            echo.broke(pos, was);
        }
        dug = mc.playerController.getIsHittingBlock() ? dug + 1 : 0;
        mc.thePlayer.swingItem();
    }

    /**
     * The humanized key pass for this tick, after the normal movement and aim code
     * has set what it wants to do: W in sampled bursts, A/D strafing through turns
     * in the mine, sneak in long runs in-mine, and the real attack key down on
     * exactly the ticks a valid block is being dug.
     */
    private void applyHumanKeys(Minecraft mc) {
        if (!HumanModel.isHumanized()) {
            if (humanAttackHeld) {
                BotKeys.set(mc.gameSettings.keyBindAttack.getKeyCode(), false);
                humanAttackHeld = false;
            }
            return;
        }
        EntityPlayer p = mc.thePlayer;
        boolean inMine = inMineForHuman(mc);
        boolean onLadder = p.isOnLadder();
        boolean swimming = p.isInWater();

        // Sneak in long runs in the mine, dropped on ladders and travel legs.
        boolean edge = path == null && p.onGround
                && Pathfinder.overEdge(mc.theWorld, p.posX, p.posY, p.posZ, p.motionX, p.motionZ);
        if (inMine && !onLadder && !swimming && phase == Phase.MINING && atWorkLayer(mc)) {
            BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), HumanModel.sneakTick(true) || edge || closeMine() && !BotKeys.holds(mc.gameSettings.keyBindForward));
            humanSneakOn = true;
        } else {
            HumanModel.sneakTick(false);
            if (humanSneakOn) {
                humanSneakOn = false;
                if (!edge) {
                    BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), false);
                }
            }
        }

        // W: hold in runs like his. While actually working a block he leans on W
        // (walking into the block, no hops) even though the path code stopped.
        // Only into the side of a block. Over one that is dug from above, W walks
        // past it, and then it has to turn round for it again and again.
        boolean humanW = inMine && !onLadder && !pathWalking && phase == Phase.MINING && atWorkLayer(mc);
        passingTick = humanW && !dugThisTick && !humanAttackBridge && attackWasDown && passingOver(mc);
        boolean digging = humanW && (dugThisTick || humanAttackBridge || passingTick)
                && target.getY() >= MathHelper.floor_double(p.posY + 0.01);
        double turn = Math.toRadians(p.rotationYaw);
        double ax = -Math.sin(turn), az = Math.cos(turn);
        boolean lean = digging && noHole(mc, ax, az) && (leaningOnTarget(mc)
                || groundHolds(mc, target.getX() + 0.5, target.getZ() + 0.5, 1.5));
        boolean wantForward = BotKeys.holds(mc.gameSettings.keyBindForward) || lean;
        if (humanW) {
            BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), HumanModel.wTick(wantForward));
        } else {
            HumanModel.wTick(false);
        }

        // Beside the block, he digs it from the side. Walking at anything hops, and
        // hopped onto it: dug from above there is no walking, and no big turns.
        if (humanW && p.onGround && !swimming && target.getY() == MathHelper.floor_double(p.posY + 0.01)) {
            BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
        }

        // Strafe through turns (A left, D right), also with the pickaxe going: he
        // walks round the block he digs. A run is held to its end once begun, for
        // the turn itself is over in a tick or two.
        float dyaw = MathHelper.wrapAngleTo180_float(tYaw - p.rotationYaw);
        boolean canStrafe = inMine && !onLadder && atWorkLayer(mc) && !edge
                && (digging || BotKeys.holds(mc.gameSettings.keyBindForward) && !dugThisTick);
        int side = Math.abs(dyaw) > 2.5f && Math.abs(dyaw) < 125f ? (dyaw > 0 ? -1 : 1) : 0;
        if (!canStrafe) {
            strafeSide = 0;
        } else if (side != 0) {
            strafeSide = side;
        }
        if (strafeSide != 0 && !noHole(mc, -az * strafeSide, ax * strafeSide)) {
            strafeSide = 0;
        }
        // Round the block, not away from it: without sneaking a step aside is quicker
        // than the turn, and it was two blocks past before the crosshair was there.
        if (strafeSide != 0 && humanW) {
            double tx = target.getX() + 0.5 - p.posX, tz = target.getZ() + 0.5 - p.posZ;
            if (tx * tx + tz * tz > 1.2 * 1.2 && (-az * tx + ax * tz) * strafeSide < 0) {
                strafeSide = 0;
            }
        }
        boolean strafing = HumanModel.strafeTick(strafeSide, strafeSide != 0);
        boolean left = strafing && strafeSide < 0;
        boolean right = strafing && strafeSide > 0;
        if (!strafing && side == 0) {
            strafeSide = 0;
        }
        BotKeys.set(mc.gameSettings.keyBindLeft.getKeyCode(), left);
        BotKeys.set(mc.gameSettings.keyBindRight.getKeyCode(), right);

        // Not into a block that may still be there for the server: its answer is a ping away.
        if (path == null && !echo.unsure(p.getEntityBoundingBox().offset(0, 0.05, 0))) {
            int to = left ? -1 : right ? 1 : 0;
            double sx = -az * to * 0.3, sz = ax * to * 0.3;
            boolean forward = BotKeys.holds(mc.gameSettings.keyBindForward);
            boolean aheadUnsure = forward && echo.unsure(p.getEntityBoundingBox().offset(ax * 0.3, 0.05, az * 0.3));
            if (to != 0 && (aheadUnsure || echo.unsure(p.getEntityBoundingBox().offset(sx, 0.05, sz))
                    || forward && echo.unsure(p.getEntityBoundingBox().offset(ax * 0.3 + sx, 0.05, az * 0.3 + sz)))) {
                BotKeys.set(mc.gameSettings.keyBindLeft.getKeyCode(), false);
                BotKeys.set(mc.gameSettings.keyBindRight.getKeyCode(), false);
            }
            if (aheadUnsure) {
                BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), false);
            }
        }
        if (heldBack(mc, edge)) {
            BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), false);
            BotKeys.set(mc.gameSettings.keyBindLeft.getKeyCode(), false);
            BotKeys.set(mc.gameSettings.keyBindRight.getKeyCode(), false);
            BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
            BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), true);
        }
        holdAttack(mc);
    }

    /**
     * Nothing to fall into just that way, shoulders included. A wall is fine. The
     * extra steps a person takes while digging are never worth a fall.
     */
    private boolean noHole(Minecraft mc, double ux, double uz) {
        World w = mc.theWorld;
        double px = mc.thePlayer.posX, pz = mc.thePlayer.posZ;
        int level = Pathfinder.groundLevel(w, new BlockPos(MathHelper.floor_double(px),
                MathHelper.floor_double(mc.thePlayer.posY), MathHelper.floor_double(pz)));
        int floor = Math.min(level, workFloor());
        for (double d = 0.4; d < 1; d += 0.4) {
            for (double across = -0.3; across < 0.4; across += 0.3) {
                int bx = MathHelper.floor_double(px + ux * d - uz * across);
                int bz = MathHelper.floor_double(pz + uz * d + ux * across);
                int next = Pathfinder.footing(w, bx, bz, level);
                if (next == Pathfinder.HOLE || next != Pathfinder.WALL && next < floor) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The side being strafed to: -1 left, 1 right, 0 none. */
    private int strafeSide;
    private int heldTicks, heldForward, backUntil;
    private double heldX, heldY, heldZ;

    /**
     * W down for a second, nothing in the way on the screen, and no nearer: the
     * server still has a block there and keeps moving us out of it. BlockEcho can
     * only put it back on the screen when nobody stands in it, so a step back.
     * Also in the middle of a block: to the server we are in the air meanwhile and
     * dig five times slower, so it put back whatever was dug from there.
     */
    private boolean heldBack(Minecraft mc, boolean edge) {
        if (tick < backUntil) {
            return true;
        }
        EntityPlayer p = mc.thePlayer;
        // Not onGround: being moved by the server clears that for a tick, every time.
        if (heldTicks == 0 || p.isCollidedHorizontally || edge || Math.abs(p.posY - heldY) > 0.1 || p.isOnLadder()) {
            heldTicks = 1;
            heldForward = 0;
            heldX = p.posX;
            heldY = p.posY;
            heldZ = p.posZ;
            return false;
        }
        if (BotKeys.holds(mc.gameSettings.keyBindForward)) {
            heldForward++;
        }
        if (++heldTicks <= 20) {
            return false;
        }
        heldTicks = 0;
        double dx = p.posX - heldX, dz = p.posZ - heldZ;
        if (heldForward < 14 || dx * dx + dz * dz > 0.3 * 0.3) {
            return false;
        }
        closeOffUntil = tick + CLOSE_REST;
        backUntil = tick + 6;
        Pathfinder.log("[AutoMine-Close] held back by something not on the screen, a step back.");
        return true;
    }

    /**
     * The real attack key, down while a valid block is being worked. After the
     * errands too: a way dug out of a pit is dug with the same key.
     */
    private void holdAttack(Minecraft mc) {
        if (!HumanModel.isHumanized()) {
            return;
        }
        boolean attack = dugThisTick || (humanAttackBridge && target != null
                && !isPlayerOccupying(mc, target) && !mc.thePlayer.isOnLadder());
        if (attack) {
            passing = null;
            passingFor = 0;
        } else {
            attack = passingTick;
        }
        if (attack || humanAttackHeld) {
            BotKeys.set(mc.gameSettings.keyBindAttack.getKeyCode(), attack);
            humanAttackHeld = attack;
        }
    }

    private BlockPos passing;
    private int passingFor;

    /**
     * On the way from one block to the next he never lets go of the key. The
     * crosshair passes other blocks, and the floor, too quickly to harm them:
     * after this many ticks on the same one the key is let go after all.
     */
    private boolean passingOver(Minecraft mc) {
        if (path != null || pathWalking || phase != Phase.MINING || target == null || !inMineForHuman(mc) || !atWorkLayer(mc)
                || mc.thePlayer.isOnLadder() || isPlayerOccupying(mc, target)) {
            return false;
        }
        MovingObjectPosition hit = mc.objectMouseOver;
        BlockPos at = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK ? hit.getBlockPos() : null;
        passingFor = at == null ? passing == null ? passingFor + 1 : 1 : at.equals(passing) ? passingFor + 1 : 1;
        passing = at;
        return passingFor <= PASSING;
    }

    private static final int PASSING = 5;

    /** Blocks from the feet: further off than this it walks nearer before it digs. */
    private static final double HUMAN_REACH = 3.0;
    /** As far as the crosshair is sure to get, for when it cannot walk nearer. */
    private static final double HUMAN_FAR = 3.8;

    /** Walking and more than an arm's length from the block, so there is no digging yet. */
    private boolean gettingNearer(Minecraft mc) {
        double dx = target.getX() + 0.5 - mc.thePlayer.posX, dz = target.getZ() + 0.5 - mc.thePlayer.posZ;
        double mx = mc.thePlayer.motionX, mz = mc.thePlayer.motionZ;
        return dx * dx + dz * dz > 2.2 * 2.2 && BotKeys.holds(mc.gameSettings.keyBindForward)
                && mx * mx + mz * mz > 0.02 * 0.02;
    }

    /** At the level of the block being worked, not still on the way down to it. */
    private boolean atWorkLayer(Minecraft mc) {
        if (mc.thePlayer == null || target == null) {
            return false;
        }
        double py = mc.thePlayer.posY;
        return py >= target.getY() - 0.6 && py <= target.getY() + 1.6;
    }

    /** Inside the mine area (where a human sneaks and walks close to the blocks). */
    private boolean inMineForHuman(Minecraft mc) {
        if (mc.thePlayer == null) {
            return false;
        }
        return nearBox(mc, 0.6) && mc.thePlayer.posY <= MAX_Y + 1.5;
    }

    private boolean inBox(BlockPos p) {
        return p.getX() >= MIN_X && p.getX() <= MAX_X && p.getY() >= MIN_Y && p.getY() <= MAX_Y
                && p.getZ() >= MIN_Z && p.getZ() <= MAX_Z;
    }

    public static boolean inMineBox(BlockPos p) {
        if (INSTANCE == null) {
            return false;
        }
        return INSTANCE.inBox(p);
    }

    public static boolean isMinableBlock(World w, BlockPos p) {
        if (!mayDig(p)) {
            return false;
        }
        net.minecraft.block.Block b = w.getBlockState(p).getBlock();
        return b != Blocks.air && b != Blocks.barrier && b != Blocks.bedrock;
    }

    /**
     * Inside the mine, and not a block that has already shown it will not
     * break. The route planner asks this before it plans to dig through one.
     */
    public static boolean mayDig(BlockPos p) {
        return INSTANCE != null && INSTANCE.inBox(p) && !INSTANCE.unbreakableBlacklist.contains(p);
    }

    /**
     * Whether this kind of pickaxe is switched on in the settings. Anything that
     * is a pickaxe but none of the five vanilla ones is allowed through, because
     * a server's custom pickaxe is usually the good one and refusing it would
     * leave the bot standing next to a working tool it will not pick up.
     */
    private static boolean typeAllowed(Item item) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null) {
            return item == Items.iron_pickaxe || item == Items.diamond_pickaxe
                    || item == Items.golden_pickaxe;
        }
        if (item == Items.wooden_pickaxe) return Boolean.TRUE.equals(c.autoMineUseWooden);
        if (item == Items.stone_pickaxe) return Boolean.TRUE.equals(c.autoMineUseStone);
        if (item == Items.iron_pickaxe) return Boolean.TRUE.equals(c.autoMineUseIron);
        if (item == Items.golden_pickaxe) return Boolean.TRUE.equals(c.autoMineUseGolden);
        if (item == Items.diamond_pickaxe) return Boolean.TRUE.equals(c.autoMineUseDiamond);
        return true;
    }

    /** True when every kind is switched off, which leaves the bot nothing to mine with. */
    public static boolean noPickaxeTypeAllowed() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null) {
            return false;
        }
        return !Boolean.TRUE.equals(c.autoMineUseWooden)
                && !Boolean.TRUE.equals(c.autoMineUseStone)
                && !Boolean.TRUE.equals(c.autoMineUseIron)
                && !Boolean.TRUE.equals(c.autoMineUseGolden)
                && !Boolean.TRUE.equals(c.autoMineUseDiamond);
    }

    private boolean isUsablePickaxe(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ItemPickaxe)) {
            return false;
        }
        Item item = stack.getItem();
        if (!typeAllowed(item)) {
            return false;
        }
        if (!stack.isItemStackDamageable()) {
            return true;
        }
        int maxDur = stack.getMaxDamage();
        int left = maxDur - stack.getItemDamage();
        if (left <= 0) {
            return false;
        }
        int pct = pickaxeMinPercent();
        if (pct <= 0) {
            return true;
        }
        // Measured against this pickaxe's own maximum rather than a flat number
        // of points. A flat threshold quietly rules out whole kinds of pickaxe:
        // a gold one only has 33 durability in total, so anything above 33 meant
        // gold could never be used at all, however fresh it was.
        return left * 100 >= maxDur * pct;
    }

    private static int pickaxeMinPercent() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null || c.autoMinePickaxeMinPercent == null) {
            return 0;
        }
        return Math.max(0, Math.min(90, c.autoMinePickaxeMinPercent.intValue()));
    }

    /**
     * Swaps a whitelisted usable pickaxe from main inventory (slots 9-35) into the current active hotbar slot.
     * Opens the inventory screen, sends the windowClick hotbar swap, and closes the inventory.
     */
    private boolean swapMainInventoryPickaxe(Minecraft mc) {
        if (mc.thePlayer == null || mc.playerController == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - lastSlotClickTime < 250) {
            return true; // Click throttled, retry next tick
        }
        ItemStack[] inv = mc.thePlayer.inventory.mainInventory;
        for (int i = 9; i < 36; i++) {
            if (isUsablePickaxe(inv[i])) {
                int currentHotbar = mc.thePlayer.inventory.currentItem; // 0..8

                // 1. Open player inventory GUI
                mc.displayGuiScreen(new net.minecraft.client.gui.inventory.GuiInventory(mc.thePlayer));

                // 2. Send the windowClick hotbar swap packet (mode 2)
                int windowId = mc.thePlayer.openContainer != null ? mc.thePlayer.openContainer.windowId : 0;
                mc.playerController.windowClick(windowId, i, currentHotbar, 2, mc.thePlayer);

                // 3. Close player inventory GUI
                mc.thePlayer.closeScreen();

                lastSlotClickTime = now;
                return true;
            }
        }
        return false;
    }

    private boolean holdingPickaxe(Minecraft mc) {
        ItemStack held = mc.thePlayer.inventory.getCurrentItem();
        return isUsablePickaxe(held);
    }

    /**
     * Select a hotbar slot that holds a pickaxe (just a held-item change), or
     * false.
     */
    private boolean selectHotbarPickaxe(Minecraft mc) {
        ItemStack[] inv = mc.thePlayer.inventory.mainInventory;
        for (int i = 0; i < 9; i++) {
            if (isUsablePickaxe(inv[i])) {
                mc.thePlayer.inventory.currentItem = i;
                return true;
            }
        }
        return false;
    }

    /**
     * A pickaxe of a kind that is switched on, worn below the limit but not yet
     * broken: the one a newly bought pickaxe replaces.
     */
    private boolean isWornPickaxe(ItemStack s) {
        return s != null && s.getItem() instanceof ItemPickaxe && typeAllowed(s.getItem())
                && s.isItemStackDamageable() && !isUsablePickaxe(s);
    }

    /**
     * Throw away the worn pickaxes, one per call, the same way the player would: Q on the hotbar, or Q over the slot in the
     * inventory. True while there is still one to throw.
     */
    private boolean dropWornPickaxe(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now < nextWornDrop) {
            return true;
        }
        net.minecraft.entity.player.InventoryPlayer inv = mc.thePlayer.inventory;
        for (int i = 0; i < 36; i++) {
            if (!isWornPickaxe(inv.mainInventory[i])) {
                continue;
            }
            if (mc.currentScreen != null) {
                return true; // wait until it is closed
            }
            if (i >= 9) {
                // 9 to 35 have the same number in the inventory window. Button 1 is the whole stack.
                mc.playerController.windowClick(0, i, 1, 4, mc.thePlayer);
            } else if (inv.currentItem != i) {
                inv.currentItem = i; // hold it first, throw it next time round
            } else {
                mc.thePlayer.dropOneItem(true);
                mc.thePlayer.swingItem();
                Pathfinder.log("[AutoMine] old pickaxe thrown away.");
            }
            nextWornDrop = now + 250;
            return true;
        }
        dropWorn = false;
        selectHotbarPickaxe(mc);
        return false;
    }

    private boolean hasWorn(Minecraft mc) {
        for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            if (isWornPickaxe(s)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasPickaxe(Minecraft mc) {
        for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            if (isUsablePickaxe(s)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Poll the Auto Mine keybind while a GUI is open, so it can be switched off
     * there.
     */
    private void pollToggleKey() {
        if (MassiveOsFreakyAddons.autoMineKey == null) {
            return;
        }
        int kc = MassiveOsFreakyAddons.autoMineKey.getKeyCode();
        boolean down = kc != 0 && Keyboard.isKeyDown(kc);
        if (down && !toggleKeyWasDown) {
            CelleActions.toggleAutoMine();
        }
        toggleKeyWasDown = down;
    }

    private void doBuy(Minecraft mc) {
        leftTheFace();
        stopMining(mc);

        if (hasPickaxe(mc)) {
            buying = false;
            dropWorn = true;
            target = null;
            clearPath();
            stopWalk(mc);
            return;
        }
        if (System.currentTimeMillis() - errandSince > ERRAND_GIVE_UP) {
            buying = false;
            giveUp(mc, "kunne ikke købe en ny hakke", shopSign());
            return;
        }
        if (!walkToClick(mc, shopSign(), SignFinder.SHOP)) {
            return;
        }
        if (clicks == 0 && hasWorn(mc)) {
            if (facesSign(mc)) {
                dropWornPickaxe(mc);
                readySince = System.currentTimeMillis(); // throwing is not waiting for an answer
            }
            return; // the old one is thrown away here, before a new one is bought
        }

        // The new pickaxe needs somewhere to go. This used to throw away whatever
        // was in the first slot, old pickaxe and all. Now an empty slot is held if
        // there is one, and only a full bag loses anything, from the drop list.
        if (inventoryFull(mc)) {
            if (!AutoTrash.INSTANCE.makeRoom(mc)) {
                buying = false;
                switchOff(mc);
                Toasts.say("§cAuto Mine: tasken er fuld, så der er ikke plads til en ny hakke - slukket.");
            }
            return;
        }
        for (int i = 0; i < 9; i++) {
            if (mc.thePlayer.inventory.mainInventory[i] == null) {
                mc.thePlayer.inventory.currentItem = i;
                break;
            }
        }

        click(mc, 800);
    }

    /**
     * Called by every errand that takes the bot away from the block it was
     * mining, so that coming back counts as arriving (and the stall timers
     * start afresh) rather than as having stood there mining all along.
     */
    private void leftTheFace() {
        if (phase != Phase.DESTINATION) {
            phase = Phase.DESTINATION;
            travelSince = System.currentTimeMillis();
        }
    }

    // ---- errands: the pickaxe sign, the bin, the chest for iron ------------------

    private static final long ERRAND_GIVE_UP = 75000; // no pickaxe and no bin after this long: something is wrong
    private static final long SPOT_GIVE_UP = 15000;   // a place to stand that takes longer than this to get to
    private static final int CLICKS_A_SPOT = 4;       // unanswered clicks before trying from another place
    private static final int IDLE_JUNK = 3;           // stacks of junk worth a trip while the mine is empty

    private BlockPos place = null;       // what is being clicked: the sign itself, not the block that was marked
    private BlockPos spot = null;        // where to stand to do it
    private Vec3 seen = null;            // the point on it that can be seen from here
    private final Set<BlockPos> badSpots = new HashSet<BlockPos>();
    private long errandSince, placeAt, spotAt, readySince, lastClick, cornerUntil;
    private int aimedTicks, clicks, clicksHere;
    private int leastLeft, refusals, fullTimes; // emptying the bag into a chest
    private boolean idleTrip = false;    // this trip is only because the mine is empty
    private boolean idleTried = false;

    private void newErrand() {
        place = null;
        spot = null;
        seen = null;
        badSpots.clear();
        errandSince = System.currentTimeMillis();
        placeAt = spotAt = readySince = 0;
        aimedTicks = clicks = clicksHere = 0;
        leastLeft = Integer.MAX_VALUE;
        refusals = fullTimes = 0;
        idleTrip = false;
        clearPath();
    }

    private static BlockPos feetOf(Minecraft mc) {
        return new BlockPos(MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posY + 0.01), MathHelper.floor_double(mc.thePlayer.posZ));
    }

    /**
     * Get to where {@code marked} can be clicked. True once it can be seen and
     * reached from here, and the bot is standing still.
     */
    private boolean walkToClick(Minecraft mc, BlockPos marked, String[] words) {
        World w = mc.theWorld;
        long now = System.currentTimeMillis();
        BlockPos feet = feetOf(mc);
        if (!w.isBlockLoaded(marked, false) || eyeDist(mc, marked) > 24) {
            navigate(mc, marked, 2.5); // too far off to see what is there
            return false;
        }
        if (place == null || clicks == 0 && now - placeAt > 2000) {
            BlockPos found = SignFinder.find(w, marked, words);
            if (!found.equals(place)) {
                Pathfinder.log("[AutoMine-Sign] marked " + marked + ", clicking " + found + " ("
                        + w.getBlockState(found) + ")");
                place = found;
                spot = null;
            }
            placeAt = now;
        }

        Vec3 eyes = new Vec3(mc.thePlayer.posX, mc.thePlayer.posY + mc.thePlayer.getEyeHeight(), mc.thePlayer.posZ);
        seen = mc.thePlayer.onGround && !badSpots.contains(feet) && eyeDist(mc, place) < SignFinder.REACH + 1
                ? SignFinder.aim(w, eyes, place) : null;
        if (seen != null) {
            stopWalk(mc);
            clearPath();
            if (readySince == 0) {
                readySince = now;
            }
            return true;
        }
        readySince = 0;
        aimedTicks = 0;

        if (spot != null && now - spotAt > SPOT_GIVE_UP) {
            Pathfinder.log("[AutoMine-Sign] never got to " + spot + ", trying another place.");
            badSpots.add(spot);
            spot = null;
            spotAt = 0;
        }
        if (spot == null && now - spotAt > 1500) {
            spotAt = now;
            spot = pickSpot(mc, w, feet);
        }
        if (spot != null) {
            navigate(mc, spot, 0.5);
        } else {
            navigate(mc, place, 2.5); // no way there on foot: let the route dig, and look again nearer by
        }
        return false;
    }

    /** The best place to click from that there is a way to. */
    private BlockPos pickSpot(Minecraft mc, World w, BlockPos feet) {
        BlockPos from = new BlockPos(feet.getX(), Pathfinder.groundLevel(w, feet), feet.getZ());
        List<BlockPos> all = SignFinder.spots(w, place, from, badSpots);
        if (all.isEmpty() && !badSpots.isEmpty()) {
            badSpots.clear(); // every place has been tried: start over
            all = SignFinder.spots(w, place, from, badSpots);
        }
        int fall = Math.min(Pathfinder.safeFall(mc.thePlayer), Pathfinder.FREE_FALL);
        for (int i = 0; i < all.size() && i < 5; i++) {
            if (arrives(Pathfinder.findPath(w, from, all.get(i), 0.5, PATH_BUDGET, fall, false), all.get(i), 0.5)) {
                Pathfinder.log("[AutoMine-Sign] standing at " + all.get(i) + " to click " + place + ", "
                        + all.size() + " places to choose from.");
                return all.get(i);
            }
        }
        Pathfinder.log("[AutoMine-Sign] " + all.size() + " places to click " + place + " from, no way to them from " + from);
        return null;
    }

    /**
     * Look at the point that was found and right-click, once the crosshair has
     * been on the sign itself for two ticks. Nothing else is ever clicked.
     */
    private void click(Minecraft mc, long pause) {
        long now = System.currentTimeMillis();
        double dx = seen.xCoord - mc.thePlayer.posX, dz = seen.zCoord - mc.thePlayer.posZ;
        double dy = seen.yCoord - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        tPitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));

        MovingObjectPosition hit = mc.thePlayer.rayTrace(4.5, 1f);
        boolean somebody = mc.objectMouseOver != null
                && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY;
        boolean on = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && place.equals(hit.getBlockPos()) && !somebody;
        aimedTicks = on ? aimedTicks + 1 : 0;

        boolean answered = now - lastClick > pause;
        if (clicksHere >= CLICKS_A_SPOT && answered || clicksHere == 0 && now - readySince > 4000) {
            // Four clicks and nothing, or somebody is standing in the way.
            BlockPos feet = feetOf(mc);
            Pathfinder.log("[AutoMine-Sign] no answer at " + feet + " after " + clicksHere + " clicks, trying another place.");
            badSpots.add(feet);
            spot = null;
            spotAt = 0;
            clicksHere = 0;
            readySince = 0;
            return;
        }
        if (aimedTicks >= 2 && answered) {
            mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld,
                    mc.thePlayer.getCurrentEquippedItem(), place, hit.sideHit, hit.hitVec);
            mc.thePlayer.swingItem();
            lastClick = now;
            clicks++;
            clicksHere++;
            Pathfinder.log("[AutoMine-Sign] click " + clicks + " on " + place + " " + hit.sideHit);
        }
    }

    /** Off, saying what went wrong, so it can be put right. */
    private void giveUp(Minecraft mc, String what, BlockPos marked) {
        BlockPos at = place == null ? marked : place;
        boolean sign = !mc.theWorld.isBlockLoaded(at, false)
                || SignFinder.isSign(mc.theWorld, at) || mc.theWorld.getTileEntity(at) != null;
        String why = !sign ? "Der er intet skilt ved " + posStr(at) + ". Vælg det igen under Mine."
                : clicks == 0 ? "Den kan ikke komme hen til " + posStr(at) + "."
                : "Skiltet ved " + posStr(at) + " svarer ikke.";
        Pathfinder.log("[AutoMine-Sign] gave up on " + at + " after " + clicks + " clicks.");
        switchOff(mc);
        Toasts.say("§cAuto Mine: " + what + " - slukket.");
        Toasts.say("§c[Auto Mine] " + why);
        if (!SoundGl.play(Feel.Use.ALARM, 1f, 1f)) {
            mc.thePlayer.playSound("random.orb", 1f, 1f);
        }
    }

    private void switchOff(Minecraft mc) {
        stopAll(mc);
        MassiveOsFreakyAddons.config.autoMineEnabled = false;
        MassiveOsFreakyAddons.config.save();
    }

    /** An errand that was only to use the time ends quietly. */
    private void endIdleTrip(Minecraft mc) {
        idleTrip = false;
        depositing = false;
        storingIron = false;
        clearPath();
        stopWalk(mc);
    }

    /** Walk to the Skraldespand and open it. Once it is open, {@link #emptyInto} does the rest. */
    private void doDeposit(Minecraft mc) {
        leftTheFace();
        stopMining(mc);
        boolean late = System.currentTimeMillis() - errandSince > ERRAND_GIVE_UP;
        if (late || fullTimes >= 3) {
            if (idleTrip) {
                idleTried = true;
                endIdleTrip(mc);
                return;
            }
            giveUp(mc, fullTimes >= 3 ? "skraldespanden tager ikke imod mere" : "kunne ikke åbne skraldespanden",
                    depositSign());
            return;
        }
        if (walkToClick(mc, depositSign(), SignFinder.BIN)) {
            click(mc, 1000);
        }
    }

    /**
     * Shift-click the junk, or the iron, into the chest that is open, a stack at
     * a time, and close it when there is no more. A chest that is full gives the
     * stack back, so when the pile has not got smaller for four clicks it is
     * closed as well. Before, it clicked the same stack for ever.
     */
    private void emptyInto(Minecraft mc, boolean iron) {
        long now = System.currentTimeMillis();
        if (now - lastSlotClickTime <= 250) {
            return;
        }
        net.minecraft.inventory.Container container = mc.thePlayer.openContainer;
        net.minecraft.inventory.Slot first = null;
        int left = 0;
        for (net.minecraft.inventory.Slot slot : container.inventorySlots) {
            if (slot != null && slot.inventory == mc.thePlayer.inventory && slot.getHasStack()
                    && (iron ? isIron(slot.getStack()) : isJunk(slot.getStack()))) {
                left += slot.getStack().stackSize;
                first = first == null ? slot : first;
            }
        }
        if (left < leastLeft) {
            leastLeft = left;
            refusals = 0;
        }
        if (first == null || refusals >= 4) {
            if (first != null) {
                fullTimes++;
                refusals = 0;
                Pathfinder.log("[AutoMine-Sign] it takes no more, " + left + " left over.");
            }
            mc.thePlayer.closeScreen();
            clicksHere = 0;  // it did answer
            lastClick = now; // give it a moment before it is opened again
            return;
        }
        refusals++;
        mc.playerController.windowClick(container.windowId, first.slotNumber, 0, 1, mc.thePlayer);
        lastSlotClickTime = now;
    }

    private static boolean isIron(ItemStack s) {
        return s != null && s.getItem() == Item.getItemFromBlock(Blocks.iron_ore);
    }

    /** The chest the player marked as the place for iron, or null when it is only a place. */
    private static BlockPos ironChest(Minecraft mc) {
        MineProfile p = profile();
        BlockPos b = p == null ? null : p.ironPos();
        return b != null && mc.theWorld.isBlockLoaded(b, false)
                && mc.theWorld.getTileEntity(b) instanceof net.minecraft.inventory.IInventory ? b : null;
    }

    /** Full, and not even a begun stack of ore with room in it. */
    private boolean noRoomForIron(Minecraft mc) {
        Item ore = Item.getItemFromBlock(Blocks.iron_ore);
        for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            if (s == null || s.getItem() == ore && s.stackSize < s.getMaxStackSize()) {
                return false;
            }
        }
        return true;
    }

    /**
     * The bag is full of iron. If the place for iron is a chest, put it in there
     * and go on mining. If not, walk to the place and stop, or leave the server.
     */
    private void doStoreIron(Minecraft mc) {
        leftTheFace();
        stopMining(mc);
        boolean late = System.currentTimeMillis() - errandSince > ERRAND_GIVE_UP;
        boolean chest = ironChest(mc) != null;
        if (chest && !late && fullTimes < 1) {
            if (walkToClick(mc, ironDrop(), new String[0])) {
                click(mc, 1000);
            }
            return;
        }
        if (idleTrip) {
            endIdleTrip(mc);
            return;
        }
        if (chest && !noRoomForIron(mc)) {
            storingIron = false; // the chest is full but the bag is not any more: mine on until it is
            clearPath();
            return;
        }
        // It used to give up walking after five seconds, wherever it had got to.
        MineProfile p = profile();
        if (p != null && p.ironPos() != null && !late && !chest) {
            double dx = (ironDrop().getX() + 0.5) - mc.thePlayer.posX;
            double dz = (ironDrop().getZ() + 0.5) - mc.thePlayer.posZ;
            if (Math.sqrt(dx * dx + dz * dz) > 2.2) {
                navigate(mc, ironDrop(), 2.0);
                return;
            }
        }
        Boolean off = MassiveOsFreakyAddons.config.autoMineFullLogOff;
        if (off == null || off.booleanValue()) {
            leaveServer(mc, "§c[Auto Mine] Inventaret er fuldt! Disconnecter fra serveren for at beskytte dine ting.");
            return;
        }
        switchOff(mc);
        Toasts.say("§eAuto Mine: tasken er fuld af jern - slukket.");
        if (!SoundGl.play(Feel.Use.ALARM, 1f, 1f)) {
            mc.thePlayer.playSound("random.orb", 1f, 1f);
        }
    }

    /** Why the server is to be left, until that has been done. */
    private String leaving;

    /**
     * Leaving takes the player and the world away, so it waits for the start of
     * the next tick. It used to happen on the spot, and the rest of the tick
     * went on to look in the bag of a player who was gone, which crashed the game.
     */
    private void leaveServer(Minecraft mc, String why) {
        switchOff(mc);
        leaving = why;
    }

    private void leave(Minecraft mc) {
        String why = leaving;
        leaving = null;
        if (mc.theWorld == null) {
            return;
        }
        mc.theWorld.sendQuittingDisconnectingPacket();
        mc.loadWorld((net.minecraft.client.multiplayer.WorldClient) null);
        // The reason stays on the screen. The main menu alone looked like a crash.
        mc.displayGuiScreen(new net.minecraft.client.gui.GuiDisconnected(
                new net.minecraft.client.gui.GuiMultiplayer(new net.minecraft.client.gui.GuiMainMenu()),
                "Auto Mine", Lang.chat(why)));
    }

    /** When the mine has run out: off to the bin or the chest if there is something to bring. */
    private boolean startIdleTrip(Minecraft mc) {
        int stacks = 0;
        for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            stacks += isJunk(s) ? 1 : 0;
        }
        boolean bin = stacks >= IDLE_JUNK && !noBin(mc) && eyeDist(mc, depositSign()) < 64;
        boolean iron = !bin && ironInBag() >= 64 && ironChest(mc) != null && eyeDist(mc, ironDrop()) < 64;
        idleTried = !bin; // after the bin, look again: there may be iron to bring as well
        if (!bin && !iron) {
            return false;
        }
        depositing = bin;
        storingIron = iron;
        newErrand();
        idleTrip = true;
        Pathfinder.log("[AutoMine-Idle] the mine is empty, " + (bin ? "emptying the bag." : "bringing the iron."));
        return true;
    }

    private int lastIron = -1;
    private int ironGot = 0; // since it was switched on

    private void countIron() {
        int n = ironInBag();
        if (lastIron >= 0 && n > lastIron) {
            ironGot += n - lastIron;
        }
        lastIron = n;
    }

    /** Iron an hour since it was switched on, or -1 while it is too early to say. */
    public static int ironPerHour() {
        int minutes = minutesRunning();
        return minutes < 3 ? -1 : INSTANCE.ironGot * 60 / minutes;
    }

    /**
     * Junk is what the player has put on the drop list, and never a pickaxe.
     */
    private boolean isJunk(ItemStack s) {
        return MassiveOsFreakyAddons.config.isTrash(s);
    }

    private boolean hasJunk(Minecraft mc) {
        for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            if (isJunk(s)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Build the serpentine mining order once: top layer to bottom (Y down), and
     * within each layer snake along Z, stepping 1 in X between rows. That gives
     * the "mine forward, step 1 to the side, mine back, drop a layer, repeat"
     * pattern.
     */
    /**
     * The active mine box as {minX,maxX,minY,maxY,minZ,maxZ} - custom area or
     * default.
     */
    static int[] boxBounds() {
        MineProfile p = profile();
        if (p != null) {
            int[] b = p.bounds();
            if (b != null) {
                return b;
            }
        }
        return DEFAULT_BOX.clone();
    }

    /** The mine the bot is set to, or null before the config has loaded. */
    private static MineProfile profile() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        return c == null ? null : c.activeMineProfile();
    }

    /**
     * The three places the bot walks to when it cannot keep mining. Each comes
     * from the active profile, falling back to the built-in position so an
     * existing setup keeps working until the profile is filled in.
     */
    private static BlockPos shopSign() {
        MineProfile p = profile();
        BlockPos b = p == null ? null : p.shopPos();
        return b != null ? b : DEFAULT_SHOP_SIGN;
    }

    private static BlockPos depositSign() {
        MineProfile p = profile();
        BlockPos b = p == null ? null : p.depositPos();
        return b != null ? b : DEFAULT_DEPOSIT_SIGN;
    }

    private static BlockPos ironDrop() {
        MineProfile p = profile();
        BlockPos b = p == null ? null : p.ironPos();
        return b != null ? b : DEFAULT_IRON_DROP;
    }

    /**
     * Load the live box (MIN_X..MAX_Z + START) from the custom area or the default.
     */
    private void refreshBox() {
        int[] b = boxBounds();
        MIN_X = b[0];
        MAX_X = b[1];
        MIN_Y = b[2];
        MAX_Y = b[3];
        MIN_Z = b[4];
        MAX_Z = b[5];
        START = new BlockPos(MIN_X, MAX_Y, MIN_Z);
    }

    /**
     * Called from the GUI: arm picking one of the single positions, so the next
     * right-click on a block records it against the active profile. Closes the
     * menu, since the block has to be clicked in the world.
     */
    public static void beginPick(int mode, String what) {
        MineGuide.stop();
        pickMode = mode;
        pendingCorner1 = null;
        Minecraft mc = Minecraft.getMinecraft();
        mc.displayGuiScreen(null);
        if (mc.thePlayer != null) {
            CelleConfig cfg = MassiveOsFreakyAddons.config;
            Toasts.say(EnumChatFormatting.GOLD
                    + "[Auto Mine] Højreklik " + what + " for \""
                    + cfg.activeMineProfile().displayName() + "\".");
        }
    }

    /**
     * Throws away the mining plan so the next tick rebuilds it. Needed whenever
     * the box changes under the bot, which switching profile does.
     */
    public static void invalidatePlan() {
        if (INSTANCE != null) {
            INSTANCE.plan = null;
        }
    }

    static boolean hasCorner() {
        return pendingCorner1 != null;
    }

    /** Iron ore that has come into the bag since it was switched on. */
    static int ironMined() {
        return INSTANCE == null ? 0 : INSTANCE.ironGot;
    }

    /** Cancels whatever was being picked. */
    public static void cancelPick() {
        pickMode = PICK_NONE;
        pendingCorner1 = null;
    }

    /**
     * Called from the GUI: arm "set area" mode so the next two right-clicks pick
     * corners.
     */
    public static void beginSetArea() {
        MineGuide.stop();
        pickMode = PICK_AREA;
        pendingCorner1 = null;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) {
            Toasts.say(EnumChatFormatting.GOLD + "[Auto Mine] Højreklik det 1. hjørne af mine-området.");
        }
    }

    private void buildPlan() {
        refreshBox();
        currentLayerY = MAX_Y;
        orderedY = Integer.MIN_VALUE;
        plan = new ArrayList<BlockPos>();
        boolean back = false;
        // Each layer runs the other way along x from the one above. They all used to
        // start at MIN_X, so a layer finished at one end of the mine and the next
        // began at the other: a walk the length of the mine, 19 times a mine.
        boolean east = true;
        for (int y = MAX_Y; y >= MIN_Y; y--, east = !east) {
            for (int i = 0; i <= MAX_X - MIN_X; i++) {
                int x = east ? MIN_X + i : MAX_X - i;
                if (!back) {
                    for (int z = MIN_Z; z <= MAX_Z; z++) {
                        plan.add(new BlockPos(x, y, z));
                    }
                } else {
                    for (int z = MAX_Z; z >= MIN_Z; z--) {
                        plan.add(new BlockPos(x, y, z));
                    }
                }
                back = !back; // snake: forward then back on the next row
            }
        }
    }

    /**
     * The current block to mine in plan order, skipping ones already cleared or
     * blacklisted.
     */
    private BlockPos planTarget(Minecraft mc) {
        if (plan == null) {
            buildPlan();
            planIndexSince = System.currentTimeMillis();
        }
        if (finished) {
            return null;
        }

        // If we've been stuck on one block too long (can't reach it), blacklist it and
        // skip past it.
        if (System.currentTimeMillis() - planIndexSince > SKIP_STUCK) {
            if (planIndex < plan.size()) {
                BlockPos p = plan.get(planIndex);
                unbreakableBlacklist.add(p);
                unbreakableBlacklistTime.put(p, System.currentTimeMillis());
            }
            advanceIndex();
        }

        // Clean up temporary blacklist of unbreakable blocks (clear older than 2
        // minutes)
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<BlockPos, Long>> it = unbreakableBlacklistTime.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> entry = it.next();
            if (now - entry.getValue() > 120000) {
                unbreakableBlacklist.remove(entry.getKey());
                it.remove();
            }
        }

        while (planIndex < plan.size()) {
            BlockPos p = plan.get(planIndex);
            if (p.getY() != orderedY) {
                orderedY = p.getY();
                if (onlyFarStrays(mc, orderedY)) {
                    // A block or two at the other end is not worth the walk.
                    while (planIndex < plan.size() && plan.get(planIndex).getY() == orderedY) {
                        advanceIndex();
                    }
                } else {
                    startAtNearEnd(mc, orderedY);
                }
                continue;
            }
            // A chunk that has not arrived yet reads as air. Counted as mined, the
            // whole plan was "done" in the tick after a teleport or a login, and
            // the bot stood idle until the next reset (unless the mine was more
            // than half full). A block not known yet is a block still to do.
            boolean unknown = !mc.theWorld.isBlockLoaded(p, false);
            if ((unknown || !mc.theWorld.isAirBlock(p)) && !unbreakableBlacklist.contains(p)) {
                // The layer is NOT moved on here. doMine does that, after sweeping
                // the layer just finished for blocks that were skipped. A line that
                // set currentLayerY at this point (added 2026-07-16) meant the layer
                // had always "already changed" by the time doMine looked, so the
                // sweep never ran once and skipped blocks stayed until the reset.
                return p;
            }
            advanceIndex();
        }

        finished = true;
        return null;
    }

    /** How many blocks, and how far off, are left lying rather than walked to. */
    private static final int STRAYS = 2;
    private static final double STRAY_FAR = 6.0;
    private int orderedY = Integer.MIN_VALUE; // the layer whose order has been settled

    /** Only a block or two left on the layer, all far away, and more to do below. */
    private boolean onlyFarStrays(Minecraft mc, int y) {
        if (y <= MIN_Y) {
            return false;
        }
        int left = 0;
        for (BlockPos p : plan) {
            if (p.getY() != y || unbreakableBlacklist.contains(p)) {
                continue;
            }
            if (!mc.theWorld.isBlockLoaded(p, false)) {
                return false;
            }
            if (!mc.theWorld.isAirBlock(p)) {
                double dx = p.getX() + 0.5 - mc.thePlayer.posX, dz = p.getZ() + 0.5 - mc.thePlayer.posZ;
                if (++left > STRAYS || dx * dx + dz * dz <= STRAY_FAR * STRAY_FAR) {
                    return false;
                }
            }
        }
        return left > 0;
    }

    /** Lay the snake of one layer out from the end the player is at. */
    private void startAtNearEnd(Minecraft mc, int y) {
        boolean east = Math.abs(mc.thePlayer.posX - MIN_X) <= Math.abs(mc.thePlayer.posX - (MAX_X + 1));
        boolean back = Math.abs(mc.thePlayer.posZ - MIN_Z) > Math.abs(mc.thePlayer.posZ - (MAX_Z + 1));
        int at = planIndex;
        for (int i = 0; i <= MAX_X - MIN_X; i++) {
            int x = east ? MIN_X + i : MAX_X - i;
            for (int j = 0; j <= MAX_Z - MIN_Z && at < plan.size() && plan.get(at).getY() == y; j++) {
                plan.set(at++, new BlockPos(x, y, back ? MAX_Z - j : MIN_Z + j));
            }
            back = !back;
        }
    }

    /**
     * Every five seconds: anything within reach that the plan has already gone
     * past, a block put back or one skipped, is dug next.
     */
    private void findMissed(Minecraft mc, BlockPos feet) {
        if (plan == null) {
            return;
        }
        double reach = MassiveOsFreakyAddons.config.autoMineReach;
        for (int i = 0; i < plan.size(); i++) {
            BlockPos p = plan.get(i);
            if ((i < planIndex || p.getY() > currentLayerY) && p.getY() >= currentLayerY
                    && Math.abs(p.getY() - feet.getY()) <= 1 && closestDist(mc, p) <= reach
                    && !unbreakableBlacklist.contains(p) && !mc.theWorld.isAirBlock(p)) {
                redo.add(p);
                finished = false;
            }
        }
    }

    /** The bump is the block being dug. Anything else in the way, a block put back, is hopped onto. */
    private boolean leaningOnTarget(Minecraft mc) {
        if (target == null) {
            return false;
        }
        double dx = target.getX() + 0.5 - mc.thePlayer.posX, dz = target.getZ() + 0.5 - mc.thePlayer.posZ;
        return dx * dx + dz * dz < 1.3 * 1.3;
    }

    private static final int CLOSE_REST = 600; // half a minute of the ordinary distance
    private int closeOffUntil = 0, closeWalked = 0;
    private double closeX, closeZ;

    /**
     * Walking closer and getting nowhere: something is there that the screen
     * does not show (a block the server kept). Mine from here for a while.
     */
    private void checkCloseWalk(Minecraft mc, boolean walking) {
        if (!walking) {
            closeWalked = 0;
            return;
        }
        if (closeWalked++ == 0) {
            closeX = mc.thePlayer.posX;
            closeZ = mc.thePlayer.posZ;
        } else if (closeWalked > 20) {
            double dx = mc.thePlayer.posX - closeX, dz = mc.thePlayer.posZ - closeZ;
            if (dx * dx + dz * dz < 0.3 * 0.3) {
                closeOffUntil = tick + CLOSE_REST;
                Pathfinder.log("[AutoMine-Close] cannot get nearer, mining from here.");
            }
            closeWalked = 0;
        }
    }

    private static boolean closeMine() {
        return MassiveOsFreakyAddons.config.autoMineClose;
    }

    private void advanceIndex() {
        planIndex++;
        planIndexSince = System.currentTimeMillis();
    }

    /**
     * Advance the plan (top-down) down to layer y, skipping the layers above it.
     */
    private void skipToLayer(int y) {
        while (planIndex < plan.size() && plan.get(planIndex).getY() > y) {
            advanceIndex();
        }
    }

    /**
     * Finds the closest non-air, non-blacklisted block on layer y (a straggler to clean up), or null.
     */
    private BlockPos leftoverInLayer(Minecraft mc, int y) {
        if (y < MIN_Y || y > MAX_Y || mc.theWorld == null || mc.thePlayer == null) {
            return null;
        }
        BlockPos closest = null;
        double minDist = Double.MAX_VALUE;

        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= MAX_Z; z++) {
                BlockPos p = new BlockPos(x, y, z);
                if (!mc.theWorld.isAirBlock(p) && !unbreakableBlacklist.contains(p)) {
                    double d = closestDist(mc, p);
                    if (d < minDist) {
                        minDist = d;
                        closest = p;
                    }
                }
            }
        }
        return closest;
    }

    /** True if another player is standing directly on or occupying block position p. */
    private boolean isPlayerOccupying(Minecraft mc, BlockPos p) {
        if (mc.theWorld == null || p == null) {
            return false;
        }
        AxisAlignedBB box = new AxisAlignedBB(p.getX(), p.getY(), p.getZ(),
                p.getX() + 1.0, p.getY() + 2.0, p.getZ() + 1.0);
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (player != null && player != mc.thePlayer && !player.isDead) {
                if (player.getEntityBoundingBox() != null && player.getEntityBoundingBox().intersectsWith(box)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True if another player is standing along the straight walking line to target. */
    private boolean isPathBlockedByPlayer(Minecraft mc, BlockPos feet, BlockPos target) {
        if (mc.theWorld == null || mc.thePlayer == null || target == null) {
            return false;
        }
        double dx = (target.getX() + 0.5) - mc.thePlayer.posX;
        double dz = (target.getZ() + 0.5) - mc.thePlayer.posZ;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.8) {
            return false;
        }

        int steps = (int) Math.ceil(len * 2);
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            double cx = mc.thePlayer.posX + dx * t;
            double cz = mc.thePlayer.posZ + dz * t;
            AxisAlignedBB stepBox = new AxisAlignedBB(cx - 0.35, feet.getY(), cz - 0.35,
                    cx + 0.35, feet.getY() + 1.8, cz + 0.35);

            for (EntityPlayer player : mc.theWorld.playerEntities) {
                if (player != null && player != mc.thePlayer && !player.isDead) {
                    if (player.getEntityBoundingBox() != null && player.getEntityBoundingBox().intersectsWith(stepBox)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * True when the straight beeline from the player to the target crosses no
     * hole and no standing player. When false, the caller routes with the
     * pathfinder instead to detour around.
     */
    private boolean straightWalkSafe(Minecraft mc, BlockPos feet, BlockPos target) {
        if (isPathBlockedByPlayer(mc, feet, target)) {
            Pathfinder.log("[AutoMine-Detour] Player in walking path to " + target + ", routing detour with pathfinder...");
            return false; // player standing in path - route around them
        }
        return groundHolds(mc, target.getX() + 0.5, target.getZ() + 0.5, 64.0);
    }

    private boolean inFootprint(int x, int z) {
        return x >= MIN_X && x <= MAX_X && z >= MIN_Z && z <= MAX_Z;
    }

    /**
     * The lowest feet level that is still "on the layer": standing on the layer
     * below the one being mined. Lower than this, inside the mine, is a hole
     * somebody dug.
     */
    private int workFloor() {
        return currentLayerY;
    }

    /** Standing in a hole: inside the mine, on ground lower than the floor of the working layer. */
    private boolean inHole(Minecraft mc, BlockPos feet) {
        return inFootprint(feet.getX(), feet.getZ()) && feet.getY() >= MIN_Y
                && Pathfinder.groundLevel(mc.theWorld, feet) < workFloor();
    }

    /**
     * Can the bot walk the first {@code far} blocks of the straight line to
     * (tx,tz) and keep its feet? The line is followed over the ground a column
     * at a time, up and down single steps as the half-mined layer has them. It
     * fails at a wall, at a drop of two or more, and at any step down below
     * the floor of the working layer, which is how a pit somebody else dug
     * looks from the edge. The columns either side of the line, where the
     * player's shoulders are, must not be holes either: a line is never walked
     * exactly.
     *
     * The old check only looked for drops three deep, on the line and nowhere
     * else, and only when travelling. The short walks between one block and the
     * next while mining had no check at all, and that is where the bot fell in.
     */
    private boolean groundHolds(Minecraft mc, double tx, double tz, double far) {
        World w = mc.theWorld;
        double px = mc.thePlayer.posX, pz = mc.thePlayer.posZ;
        BlockPos feet = new BlockPos(MathHelper.floor_double(px), MathHelper.floor_double(mc.thePlayer.posY),
                MathHelper.floor_double(pz));
        int level = Pathfinder.groundLevel(w, feet);
        // Already down a hole: it may walk about in it, just not further down.
        int floor = Math.min(level, workFloor());
        double dx = tx - px, dz = tz - pz;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.3) {
            return true;
        }
        dx /= len;
        dz /= len;
        double walk = Math.min(len, far);
        int lastX = feet.getX(), lastZ = feet.getZ();
        for (double d = 0.25; d <= walk + 0.01; d += 0.25) {
            double cx = px + dx * d, cz = pz + dz * d;
            int bx = MathHelper.floor_double(cx), bz = MathHelper.floor_double(cz);
            if (bx != lastX || bz != lastZ) {
                int next = Pathfinder.footing(w, bx, bz, level);
                if (next == Pathfinder.WALL || next == Pathfinder.HOLE || (next < floor && inFootprint(bx, bz))) {
                    return false;
                }
                level = next;
                lastX = bx;
                lastZ = bz;
            }
            for (int side = -1; side <= 1; side += 2) {
                int ox = MathHelper.floor_double(cx - dz * 0.3 * side), oz = MathHelper.floor_double(cz + dx * 0.3 * side);
                if (ox == bx && oz == bz) {
                    continue;
                }
                int beside = Pathfinder.footing(w, ox, oz, level);
                if (beside == Pathfinder.HOLE || (beside != Pathfinder.WALL && beside < floor && inFootprint(ox, oz))) {
                    return false; // a wall beside the line is only a wall; a hole is somewhere to fall
                }
            }
        }
        return true;
    }

    /**
     * Would breaking this block drop the bot down a hole? True for the block
     * it is standing on when that is all it is standing on and there is
     * nothing under it for two blocks or more: somebody has tunnelled beneath.
     */
    private boolean wouldDropMe(Minecraft mc, BlockPos block) {
        World w = mc.theWorld;
        double px = mc.thePlayer.posX, pz = mc.thePlayer.posZ;
        int under = MathHelper.floor_double(mc.thePlayer.posY - 0.01);
        if (!mc.thePlayer.onGround || block.getY() != under || Pathfinder.canWalkOn(w, block.down())) {
            return false;
        }
        boolean onIt = false;
        for (int cx = MathHelper.floor_double(px - 0.3); cx <= MathHelper.floor_double(px + 0.3); cx++) {
            for (int cz = MathHelper.floor_double(pz - 0.3); cz <= MathHelper.floor_double(pz + 0.3); cz++) {
                if (cx == block.getX() && cz == block.getZ()) {
                    onIt = true;
                } else if (Pathfinder.canWalkOn(w, new BlockPos(cx, under, cz))) {
                    return false; // another block under the feet would still hold
                }
            }
        }
        return onIt;
    }

    /**
     * True once we've been cleaning up layer y too long (probably an unreachable
     * straggler).
     */
    private boolean cleanupTimedOut(int y) {
        long now = System.currentTimeMillis();
        if (cleanupLayer != y) {
            cleanupLayer = y;
            cleanupSince = now;
        }
        return now - cleanupSince > 10000;
    }

    /**
     * True when the mine has clearly refilled (a reset), not just a few leftover
     * blocks we skipped. Requires at least half of the sampled positions to be
     * solid, so stray skipped blocks don't retrigger the pattern in a loop.
     */
    private boolean mineIsFull(Minecraft mc) {
        if (plan == null || plan.isEmpty()) {
            return false;
        }
        int step = Math.max(1, plan.size() / 12);
        int solid = 0, total = 0;
        for (int i = 0; i < plan.size(); i += step) {
            total++;
            if (!mc.theWorld.isAirBlock(plan.get(i))) {
                solid++;
            }
        }
        return total > 0 && solid >= (total + 1) / 2;
    }

    /**
     * Record blocks we finished breaking, and drop entries older than BREAK_TTL.
     */
    private void recordBroken(Minecraft mc) {
        if (mining != null && mc.theWorld.isAirBlock(mining)) {
            long broke = System.currentTimeMillis();
            if (HumanModel.isHumanized()) {
                if (miningWas != null) {
                    echo.broke(mining, miningWas);
                }
                if (inMineForHuman(mc) && !pathWalking) {
                    humanAttackBridge = true; // the next block starts on the very next tick
                }
            }
            broken.add(new long[] { mining.getX(), mining.getY(), mining.getZ(), broke });
            mining = null;
            miningWas = null;
            blocksBroken++;
            // A block broke: that is not a stall, whichever block it was. The block
            // in the way of the target gets mined first, and the target's own clock
            // ran on meanwhile, so a target three blocks in was written off as a
            // ghost after 2.8s without ever being touched, and stayed unmined.
            planIndexSince = broke;
            if (leftoverStart > 0) {
                leftoverStart = broke;
            }
        }
        long now = System.currentTimeMillis();
        for (Iterator<long[]> it = broken.iterator(); it.hasNext();) {
            if (now - it.next()[3] > BREAK_TTL) {
                it.remove();
            }
        }
    }

    /** Look for iron ore in the working layer, within a dozen blocks. Twice a second. */
    private void findOre(Minecraft mc, BlockPos feet) {
        List<BlockPos> found = new ArrayList<BlockPos>();
        for (int y = Math.max(MIN_Y, currentLayerY); y <= Math.min(MAX_Y, currentLayerY); y++) {
            for (int x = Math.max(MIN_X, feet.getX() - 12); x <= Math.min(MAX_X, feet.getX() + 12); x++) {
                for (int z = Math.max(MIN_Z, feet.getZ() - 12); z <= Math.min(MAX_Z, feet.getZ() + 12); z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (mc.theWorld.getBlockState(p).getBlock() == Blocks.iron_ore) {
                        found.add(p);
                    }
                }
            }
        }
        ironOre = found;
    }

    // ---- for the window ---------------------------------------------------------

    /** What the bot is doing right now, in a few words. */
    public static String statusLine() {
        AutoMine a = INSTANCE;
        if (!MassiveOsFreakyAddons.config.autoMineEnabled) {
            return "er slået fra";
        }
        Minecraft mc = a == null ? null : Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            return "venter på serveren";
        }
        if (a.buying) {
            return "henter ny hakke";
        }
        if (a.depositing || a.dumping) {
            return "går ud med skrald";
        }
        if (a.storingIron) {
            return "afleverer jern";
        }
        if (a.finished) {
            return "minen er tom";
        }
        if (a.fetching != null) {
            return "samler jern op";
        }
        if (a.climbingOut) {
            return "på vej op af et hul";
        }
        if (!a.nearBox(mc, 1.0)) {
            return "på vej til minen";
        }
        int layer = a.MAX_Y - a.currentLayerY + 1, layers = a.MAX_Y - a.MIN_Y + 1;
        return (a.phase == Phase.MINING ? "miner lag " : "går til lag ") + layer + " af " + layers;
    }

    /** How far down the mine it has got, from 0 at the top to 1 at the bottom. 0 when it is off. */
    public static Float progress() {
        AutoMine a = INSTANCE;
        if (a == null || !a.holding || a.plan == null || a.plan.isEmpty()) {
            return Float.valueOf(0f);
        }
        return Float.valueOf(Math.min(1f, a.planIndex / (float) a.plan.size()));
    }

    /** Blocks broken since it was last switched on. */
    public static int blocksBroken() {
        return INSTANCE == null ? 0 : INSTANCE.blocksBroken;
    }

    /** Minutes since it was last switched on, or 0 when it is off. */
    public static int minutesRunning() {
        if (INSTANCE == null || !INSTANCE.holding || INSTANCE.startedAt == 0) {
            return 0;
        }
        return (int) ((System.currentTimeMillis() - INSTANCE.startedAt) / 60000L);
    }

    /** Iron ore in the bag. */
    public static int ironInBag() {
        Minecraft mc = INSTANCE == null ? null : Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return 0;
        }
        int n = 0;
        Item ore = Item.getItemFromBlock(Blocks.iron_ore);
        for (ItemStack st : mc.thePlayer.inventory.mainInventory) {
            if (st != null && st.getItem() == ore) {
                n += st.stackSize;
            }
        }
        return n;
    }

    /** How worn the pickaxe in hand is: percent left, or -1 with none in hand. */
    public static int pickaxeLeft() {
        Minecraft mc = INSTANCE == null ? null : Minecraft.getMinecraft();
        ItemStack held = mc == null || mc.thePlayer == null ? null : mc.thePlayer.getHeldItem();
        if (held == null || !(held.getItem() instanceof net.minecraft.item.ItemPickaxe) || held.getMaxDamage() <= 0) {
            return -1;
        }
        return Math.round(100f * (held.getMaxDamage() - held.getItemDamage()) / held.getMaxDamage());
    }

    /** Iron ore (the prize). Vanilla 1.8.9 iron_ore block. */
    private static boolean isIronDrop(EntityItem e) {
        ItemStack s = e.getEntityItem();
        return s != null && s.getItem() == Item.getItemFromBlock(Blocks.iron_ore);
    }

    /**
     * An item entity reaches the client a moment before the packet that says
     * what it is, and until then it reads as stone. Judged in that moment,
     * iron was written off as not iron for good.
     */
    private static boolean stackKnown(EntityItem e) {
        return e.getDataWatcher().getWatchableObjectItemStack(10) != null;
    }

    private static boolean takesLooseIron() {
        return Boolean.TRUE.equals(MassiveOsFreakyAddons.config.autoMineCollectLoose);
    }

    /**
     * Iron lying in the mine with nobody near it: left by the bot before it
     * was last switched off, or by somebody who has gone. Not iron that has
     * only just appeared, which is somebody's who is still standing there.
     */
    private boolean lyingLoose(Minecraft mc, EntityItem it) {
        if (it.ticksExisted < LOOSE_AGE) {
            return false;
        }
        int x = MathHelper.floor_double(it.posX), z = MathHelper.floor_double(it.posZ);
        if (x < MIN_X - 1 || x > MAX_X + 1 || z < MIN_Z - 1 || z > MAX_Z + 1
                || it.posY < MIN_Y - 1 || it.posY > MAX_Y + 3) {
            return false;
        }
        for (EntityPlayer other : mc.theWorld.playerEntities) {
            if (other != null && other != mc.thePlayer && !other.isDead
                    && other.getDistanceSqToEntity(it) < LOOSE_CLEAR * LOOSE_CLEAR) {
                return false;
            }
        }
        return true;
    }

    private void claim(EntityItem it) {
        ourIron.add(it.getEntityId());
        ironAt.put(it.getEntityId(), new double[] { it.posX, it.posY, it.posZ, System.currentTimeMillis() });
    }

    /**
     * Decide which iron on the ground is ours. Iron that has just come out of
     * a block WE broke is claimed by entity id and followed by id after that,
     * so another player's iron near our spot is never taken. Also forgets the
     * ids of items that are gone.
     */
    private void claimDrops(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (mc.theWorld != ironWorld) {
            // Entity ids start again in every world: what was ours in the last one is nothing here.
            ironWorld = mc.theWorld;
            seenItems.clear();
            ourIron.clear();
            ironAt.clear();
            ironLeft.clear();
        }
        boolean loose = takesLooseIron();
        Set<Integer> present = new HashSet<Integer>();
        List<EntityItem> notOurs = new ArrayList<EntityItem>();
        for (Object o : mc.theWorld.loadedEntityList) {
            if (!(o instanceof EntityItem)) {
                continue;
            }
            EntityItem it = (EntityItem) o;
            int id = it.getEntityId();
            present.add(id);
            if (ourIron.contains(id)) {
                double[] at = ironAt.get(id);
                if (at != null) {
                    at[0] = it.posX;
                    at[1] = it.posY;
                    at[2] = it.posZ;
                }
                continue;
            }
            if (!stackKnown(it) || !isIronDrop(it)) {
                continue; // not known yet is judged next tick, not written off
            }
            boolean fresh = seenItems.add(id);
            if ((fresh && bornFromOurBreak(it, now)) || (loose && lyingLoose(mc, it))) {
                claim(it);
            } else {
                notOurs.add(it);
            }
        }
        // Two piles of the same thing lying together become one, and it is not
        // always ours that is left. Where one of ours has gone and there is still
        // iron on the spot, that iron is ours now.
        List<EntityItem> heirs = new ArrayList<EntityItem>();
        for (Iterator<Map.Entry<Integer, double[]>> i = ironAt.entrySet().iterator(); i.hasNext();) {
            Map.Entry<Integer, double[]> e = i.next();
            if (present.contains(e.getKey())) {
                continue;
            }
            double[] at = e.getValue();
            i.remove();
            for (EntityItem it : notOurs) {
                if (Math.abs(it.posX - at[0]) < 1.0 && Math.abs(it.posY - at[1]) < 1.0
                        && Math.abs(it.posZ - at[2]) < 1.0) {
                    heirs.add(it);
                }
            }
        }
        for (EntityItem it : heirs) {
            claim(it);
        }
        seenItems.retainAll(present);
        ourIron.retainAll(present);
        ironLeft.keySet().retainAll(present);
    }

    private boolean bornFromOurBreak(EntityItem it, long now) {
        boolean crazy = MassiveOsFreakyAddons.config.autoMineCrazy;
        long window = crazy ? 4000L : CLAIM_WINDOW;
        double match = crazy ? 2.8 : CLAIM_MATCH;
        for (long[] b : broken) {
            if (now - b[3] > window) {
                continue;
            }
            double dx = it.posX - (b[0] + 0.5);
            double dz = it.posZ - (b[2] + 0.5);
            double dy = it.posY - b[1];
            if (dx * dx + dz * dz <= match * match && Math.abs(dy) <= 3.0) {
                return true;
            }
        }
        return false;
    }

    /**
     * A drop to walk to, re-scanning only every 5 ticks (4x/sec). We only ever
     * detour
     * for iron we've claimed as ours; junk is never chased.
     */
    private EntityItem currentDrop(Minecraft mc, boolean leaving) {
        if (cachedDrop == null || cachedDrop.isDead || tick % 5 == 0) {
            cachedDrop = findItem(mc, leaving);
        }
        return cachedDrop;
    }

    /**
     * Iron is walked to in a straight line, so only when the line holds: not
     * out of a hole, not into one, and not after iron that has itself rolled
     * into one. The bot used to follow its iron over the edge.
     */
    private boolean dropWorthTheWalk(Minecraft mc, BlockPos feet, EntityItem drop) {
        if (inHole(mc, feet)) {
            return false;
        }
        // Below the floor of the working layer, in the mine or in the shaft beside it.
        if (drop.posY < workFloor() - 0.5) {
            return false;
        }
        return groundHolds(mc, drop.posX, drop.posZ, 16.0);
    }

    /**
     * True when the item is close enough to be picked up from where the bot
     * stands: walking to it would be walking on the spot.
     */
    private static boolean comesByItself(Minecraft mc, EntityItem it) {
        double dy = it.posY - mc.thePlayer.posY;
        return Math.abs(it.posX - mc.thePlayer.posX) < PICKUP_SIDE && Math.abs(it.posZ - mc.thePlayer.posZ) < PICKUP_SIDE
                && dy > -PICKUP_BELOW && dy < 2.0;
    }

    /**
     * Nearest of OUR iron drops that has to be walked to, or null.
     *
     * While mining, not every piece out of reach is gone after at once. The
     * bot works its way forward, and iron lying ahead of it is walked past in
     * a few seconds anyway: fetching each piece the moment it dropped cost 7
     * seconds a layer for iron that was coming regardless. A piece is fetched
     * when the bot has gone past it, when it has lain there longer than the
     * bot takes to come by, or when it is getting far off. {@code leaving}
     * takes them all.
     */
    private EntityItem findItem(Minecraft mc, boolean leaving) {
        if (ourIron.isEmpty()) {
            return null;
        }
        boolean crazy = MassiveOsFreakyAddons.config.autoMineCrazy;
        double maxR = crazy ? 12.0 : COLLECT_R;
        long now = System.currentTimeMillis();
        double px = mc.thePlayer.posX, py = mc.thePlayer.posY, pz = mc.thePlayer.posZ;
        EntityItem best = null;
        double bestD = maxR * maxR;
        for (Object o : mc.theWorld.loadedEntityList) {
            if (!(o instanceof EntityItem)) {
                continue;
            }
            EntityItem it = (EntityItem) o;
            if (!ourIron.contains(it.getEntityId()) || it.isDead) {
                continue;
            }
            Long left = ironLeft.get(it.getEntityId());
            if (left != null && now < left) {
                continue;
            }
            // Iron within the pickup box comes by itself: the old test for this was
            // a circle that took no account of height, so iron in the trench one
            // block below the bot counted as "right next to us" and was never
            // fetched and never picked up.
            if (comesByItself(mc, it)) {
                continue;
            }
            double dx = it.posX - px, dz = it.posZ - pz;
            double dy = it.posY - py;
            // Only iron on the level the bot is on, or the one it steps down to as
            // it works. Iron that has fallen further is not walked to, least of
            // all iron that has gone down the ladder shaft beside the mine:
            // walking "at" something straight below, on a ladder, is climbing the
            // ladder. The bot went up it until the iron was out of range, slid
            // back into range, and went up again, for as long as it was left on.
            if (dy < -FETCH_LEVEL || dy > FETCH_LEVEL
                    || Pathfinder.isLadder(mc.theWorld, new BlockPos(it))) {
                continue;
            }
            double d = dx * dx + dy * dy + dz * dz;
            if (!leaving && target != null && d < FETCH_FAR * FETCH_FAR) {
                double[] at = ironAt.get(it.getEntityId());
                boolean waited = at != null && now - (long) at[3] > FETCH_PATIENCE;
                double tx = target.getX() + 0.5 - px, tz = target.getZ() + 0.5 - pz;
                double tl = Math.sqrt(tx * tx + tz * tz);
                boolean passed = tl > 0.5 && (dx * tx + dz * tz) / tl < -0.3;
                if (!waited && !passed) {
                    continue; // ahead of us and fresh: we are on our way past it
                }
            }
            if (d < bestD) {
                bestD = d;
                best = it;
            }
        }
        return best;
    }

    private void aimAtEntity(Minecraft mc, EntityItem e) {
        double dx = e.posX - mc.thePlayer.posX;
        double dy = e.posY - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = e.posZ - mc.thePlayer.posZ;
        double dh = Math.sqrt(dx * dx + dz * dz);
        tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        tPitch = (float) (-Math.toDegrees(Math.atan2(dy, dh))); // item is below eye, so this looks down
        if (HumanModel.isHumanized()) {
            // Walking to iron: look ahead like when walking. The item is picked up by
            // itself once we are on top of it, no need to stare at the floor.
            tPitch = clamp(tPitch, -20f, 22f);
        }
    }

    private void stopMining(Minecraft mc) {
        if (mining != null) {
            mc.playerController.resetBlockRemoving();
            mining = null;
            miningWas = null;
        }
    }

    /** How far over, from the middle of a block towards the next. The side itself is at 0.5. */
    private static final double LEAN = 0.4;
    /**
     * Degrees to stay clear of the edge. Right at it the crosshair went to and
     * fro between two blocks, each change starts the digging over, and the block
     * was given up on as a ghost after three seconds.
     */
    private static final double LEAN_ROOM = 3;
    private static final double HUMAN_LEAN_ROOM = 7;

    private void aimAt(Minecraft mc, BlockPos pos) {
        double dx = (pos.getX() + 0.5) - mc.thePlayer.posX;
        double dy = (pos.getY() + 0.5) - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = (pos.getZ() + 0.5) - mc.thePlayer.posZ;
        double dh = Math.sqrt(dx * dx + dz * dz);
        if (HumanModel.isHumanized() && dh < 0.45) {
            // Standing over the block: straight down, keep the yaw so it does not spin.
            tPitch = (float) (-Math.toDegrees(Math.atan2(dy, 0.05)));
            return;
        }
        tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        tPitch = (float) (-Math.toDegrees(Math.atan2(dy, dh)));
        if (HumanModel.isHumanized()) {
            lookOver(mc, mc.thePlayer.getPositionEyes(1f), dx, dz, dh, pos);
        }
    }

    /** A little over the middle, as long as that is still the same block. */
    private void lookOver(Minecraft mc, Vec3 eyes, double dx, double dz, double dh, BlockPos pos) {
        float up = clamp(tPitch - 4.0f, -90f, 90f);
        double rise = -Math.tan(Math.toRadians(up)) * dh;
        if (pos.equals(firstHit(mc, eyes, eyes.addVector(dx, rise, dz)))) {
            tPitch = up;
        }
    }

    /**
     * Dig the block at the side that faces the one after it. Looked at in the
     * middle, every block was followed by a turn of 20 to 45 degrees, and the
     * first ticks of the next one went by with the crosshair on the floor. A
     * player recorded in the same mine was on the next block one tick after the
     * last one broke, the bot five. Only as far over as the crosshair still hits
     * the block being dug.
     */
    private void leanToNext(Minecraft mc, Vec3 eyes, BlockPos now) {
        BlockPos next = nextInPlan(mc, now);
        if (next == null || Math.abs(next.getX() - now.getX()) > 1 || Math.abs(next.getZ() - now.getZ()) > 1) {
            return;
        }
        // A person walks about while digging, so further from the edge.
        double room = HumanModel.isHumanized() ? HUMAN_LEAN_ROOM : LEAN_ROOM;
        for (double lean = LEAN; lean > 0.1; lean -= 0.12) {
            double x = now.getX() + 0.5 + (next.getX() - now.getX()) * lean;
            double z = now.getZ() + 0.5 + (next.getZ() - now.getZ()) * lean;
            double dx = x - eyes.xCoord, dy = now.getY() + 0.5 - eyes.yCoord, dz = z - eyes.zCoord;
            double dh = Math.sqrt(dx * dx + dz * dz);
            if (dh < 0.3) {
                return; // nearly straight below: the yaw would swing round
            }
            if (hits(mc, eyes, dx, dy, dz, 0, now) && hits(mc, eyes, dx, dy, dz, room, now)
                    && hits(mc, eyes, dx, dy, dz, -room, now)) {
                tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
                tPitch = (float) (-Math.toDegrees(Math.atan2(dy, dh)));
                if (HumanModel.isHumanized()) {
                    lookOver(mc, eyes, dx, dz, dh, now);
                }
                return;
            }
        }
    }

    /** He starts the turn to the next block a few ticks before this one breaks. */
    private boolean nearlyThrough(Minecraft mc, BlockPos at) {
        if (!at.equals(mining)) {
            return false;
        }
        float tick = mc.theWorld.getBlockState(at).getBlock().getPlayerRelativeBlockHardness(mc.thePlayer, mc.theWorld, at);
        return tick <= 0 || dug + 7 >= 1 / tick;
    }

    private static BlockPos firstHit(Minecraft mc, Vec3 from, Vec3 to) {
        // A little beyond, or a point on the surface is not hit.
        Vec3 on = to.addVector((to.xCoord - from.xCoord) * 0.05, (to.yCoord - from.yCoord) * 0.05, (to.zCoord - from.zCoord) * 0.05);
        MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(from, on, false, true, false);
        return hit == null ? null : hit.getBlockPos();
    }

    /** A point on this block that can be seen from here, well inside a side, or null. The top first. */
    private static Vec3 seenPart(Minecraft mc, Vec3 from, BlockPos b) {
        double[] across = {0.5, 0.2, 0.8};
        for (EnumFacing side : new EnumFacing[] {EnumFacing.UP, EnumFacing.WEST, EnumFacing.EAST, EnumFacing.NORTH, EnumFacing.SOUTH}) {
            for (double u : across) {
                for (double v : across) {
                    double x = side.getFrontOffsetX() == 0 ? u : side.getFrontOffsetX() > 0 ? 1 : 0;
                    double y = side.getFrontOffsetY() == 0 ? v : 1;
                    double z = side.getFrontOffsetZ() == 0 ? (side.getFrontOffsetX() == 0 ? v : u) : side.getFrontOffsetZ() > 0 ? 1 : 0;
                    Vec3 at = new Vec3(b.getX() + x, b.getY() + y, b.getZ() + z);
                    if (b.equals(firstHit(mc, from, at))) {
                        return at;
                    }
                }
            }
        }
        return null;
    }

    /** Would the crosshair, turned this many degrees off the line, be on that block? */
    private static boolean hits(Minecraft mc, Vec3 eyes, double dx, double dy, double dz, double degrees, BlockPos at) {
        double c = Math.cos(Math.toRadians(degrees)), n = Math.sin(Math.toRadians(degrees));
        MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(eyes,
                eyes.addVector(dx * c - dz * n, dy, dx * n + dz * c), false, true, false);
        return hit != null && at.equals(hit.getBlockPos());
    }

    /** The block the plan goes on to after this one, on the same layer, or null. */
    private BlockPos nextInPlan(Minecraft mc, BlockPos now) {
        for (int i = planIndex; plan != null && i < plan.size() && i < planIndex + 8; i++) {
            BlockPos p = plan.get(i);
            if (!p.equals(now) && !mc.theWorld.isAirBlock(p) && !unbreakableBlacklist.contains(p)) {
                return p.getY() == now.getY() ? p : null;
            }
        }
        return null;
    }

    /**
     * Track aim for the approach: look AT the target block (yaw + downward pitch)
     * while walking to it, so the crosshair is already on it by arrival instead
     * of the old walk-flat-then-snap-down. Guards the spin: when the block is
     * nearly straight below (tiny horizontal distance) the yaw is meaningless, so
     * we hold the current yaw and only pitch down. Pitch stays valid at any dh.
     */
    private void aimTrack(Minecraft mc, BlockPos pos) {
        double dx = (pos.getX() + 0.5) - mc.thePlayer.posX;
        double dy = (pos.getY() + 0.5) - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = (pos.getZ() + 0.5) - mc.thePlayer.posZ;
        double dh = Math.sqrt(dx * dx + dz * dz);
        if (dh > 0.6) {
            tYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        }
        tPitch = (float) (-Math.toDegrees(Math.atan2(dy, dh)));
        if (HumanModel.isHumanized()) {
            // Walk looking ahead, not down at the block by the feet.
            tPitch = clamp(tPitch, -20f, 24f);
        }
    }

    /** Turn at once toward yaw in humanized mode, never past the tick's yaw budget. */
    private void humanSnap(Minecraft mc, float targetYaw) {
        float left = HumanModel.maxStep() - humanYawMoved;
        if (left <= 0f) {
            return;
        }
        float step = HumanModel.snapStep(mc.thePlayer.rotationYaw, targetYaw, left);
        mc.thePlayer.rotationYaw += step;
        humanYawMoved += Math.abs(step);
    }

    /**
     * Ease the player's look toward the target with a capped step, so it turns
     * smoothly instead of snapping. No per-tick jitter: that made the crosshair
     * wobble across block edges every tick, which kept restarting the break on a
     * new block and spamming digging particles - the main auto-mine FPS killer.
     * The eased (non-linear, slightly randomised speed) turn is what keeps it from
     * looking snappy.
     */
    /** What the aim was on a tick ago, and the most it is followed in one tick. */
    private BlockPos alongTarget;
    private float alongYaw;
    private static final float ALONG_MOST = 15f;

    private void applyRotation(Minecraft mc) {
        // Crazy mode: 100% lock-on - snap straight to the target angles, no
        // humanized easing at all.
        if (MassiveOsFreakyAddons.config.autoMineCrazy) {
            mc.thePlayer.rotationYaw = tYaw;
            mc.thePlayer.rotationPitch = clamp(tPitch, -90f, 90f);
            return;
        }
        boolean jitterOn = MassiveOsFreakyAddons.config.autoMineAimJitter == null || MassiveOsFreakyAddons.config.autoMineAimJitter;
        if (HumanModel.isHumanized()) {
            // Yaw: sampled human turn episodes, capped and never overshooting.
            // Pitch: the same eased, capped step as the standard model.
            humanYawMoved = 0f;
            float dyaw = MathHelper.wrapAngleTo180_float(tYaw - mc.thePlayer.rotationYaw);
            // Walking round a block he keeps his eyes on it: the aim moves because we
            // do, and that much is turned along with. The episodes are for the rest.
            float along = 0f;
            float moved = MathHelper.wrapAngleTo180_float(tYaw - alongYaw);
            if (phase == Phase.MINING && target != null && target.equals(alongTarget) && moved * dyaw > 0) {
                along = Math.copySign(Math.min(Math.min(Math.abs(moved), Math.abs(dyaw)), ALONG_MOST), dyaw);
            }
            alongTarget = target;
            alongYaw = tYaw;
            float stepY = along + HumanModel.yawStep(mc.thePlayer.rotationYaw + along, tYaw, dugThisTick);
            // Looking ahead while walking is up to whoever set tPitch. Held to it here
            // as well, W kept the eyes off the block, and no block let go of W.
            float dp = tPitch - mc.thePlayer.rotationPitch;
            float stepP = dp * (0.28f + rng.nextFloat() * 0.12f);
            float capP = 11f + rng.nextFloat() * 5f;
            stepP = clamp(stepP, -capP, capP);
            if (jitterOn && Math.abs(dyaw) < 3.0f && Math.abs(dp) < 3.0f) {
                stepP += (float) Math.cos(tick * 0.35) * 0.25f + (rng.nextFloat() - 0.5f) * 0.15f;
            }
            mc.thePlayer.rotationYaw += stepY;
            humanYawMoved += Math.abs(stepY);
            mc.thePlayer.rotationPitch = clamp(mc.thePlayer.rotationPitch + stepP, -90f, 90f);
            return;
        }
        float dy = MathHelper.wrapAngleTo180_float(tYaw - mc.thePlayer.rotationYaw);
        float dp = tPitch - mc.thePlayer.rotationPitch;
        float stepY = dy * (0.28f + rng.nextFloat() * 0.12f);
        float stepP = dp * (0.28f + rng.nextFloat() * 0.12f);

        if (jitterOn && Math.abs(dy) < 3.0f && Math.abs(dp) < 3.0f) {
            float jitterY = (float) Math.sin(tick * 0.45) * 0.35f + (rng.nextFloat() - 0.5f) * 0.15f;
            float jitterP = (float) Math.cos(tick * 0.35) * 0.25f + (rng.nextFloat() - 0.5f) * 0.15f;
            stepY += jitterY;
            stepP += jitterP;
        }

        float cap = 11f + rng.nextFloat() * 5f;
        stepY = clamp(stepY, -cap, cap);
        stepP = clamp(stepP, -cap, cap);
        mc.thePlayer.rotationYaw += stepY;
        mc.thePlayer.rotationPitch = clamp(mc.thePlayer.rotationPitch + stepP, -90f, 90f);
    }

    private double eyeDist(Minecraft mc, BlockPos pos) {
        double dx = (pos.getX() + 0.5) - mc.thePlayer.posX;
        double dy = (pos.getY() + 0.5) - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = (pos.getZ() + 0.5) - mc.thePlayer.posZ;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private double closestDist(Minecraft mc, BlockPos pos) {
        double eyeX = mc.thePlayer.posX;
        double eyeY = mc.thePlayer.posY + mc.thePlayer.getEyeHeight();
        double eyeZ = mc.thePlayer.posZ;

        double minX = pos.getX();
        double maxX = pos.getX() + 1.0;
        double minY = pos.getY();
        double maxY = pos.getY() + 1.0;
        double minZ = pos.getZ();
        double maxZ = pos.getZ() + 1.0;

        double closestX = Math.max(minX, Math.min(eyeX, maxX));
        double closestY = Math.max(minY, Math.min(eyeY, maxY));
        double closestZ = Math.max(minZ, Math.min(eyeZ, maxZ));

        double dx = closestX - eyeX;
        double dy = closestY - eyeY;
        double dz = closestZ - eyeZ;

        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private boolean nearBox(Minecraft mc, double m) {
        double x = mc.thePlayer.posX, y = mc.thePlayer.posY, z = mc.thePlayer.posZ;
        return x >= MIN_X - m && x <= MAX_X + 1 + m && z >= MIN_Z - m && z <= MAX_Z + 1 + m
                && y >= MIN_Y - 3 && y <= MAX_Y + 3;
    }

    private boolean inventoryFull(Minecraft mc) {
        for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            if (s == null) {
                return false;
            }
        }
        return true;
    }

    private void walkForward(Minecraft mc) {
        BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), true);
        BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), false);
        // Auto-jump: if walking into something and on the ground, hop it (1.8.9 has
        // no auto-step). Walking down is just gravity once it can move off a ledge.
        BlockPos feet = new BlockPos(MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posY), MathHelper.floor_double(mc.thePlayer.posZ));
        boolean onLadder = Pathfinder.isLadder(mc.theWorld, feet) || Pathfinder.isLadder(mc.theWorld, feet.up())
                || Pathfinder.isLadder(mc.theWorld, feet.down());
        // Humanized: while mining, walking into the block is a lean, not a bump to hop.
        boolean jump = !onLadder && !((HumanModel.isHumanized() || closeMine()) && leaningOnTarget(mc) && phase == Phase.MINING)
                && mc.thePlayer.isCollidedHorizontally && mc.thePlayer.onGround;
        // Rule 13: swimming - hold space to float up/out of water (Baritone-style).
        jump = jump || Pathfinder.shouldSwimUp(mc.thePlayer);
        BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), jump);
        BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), false);
    }

    private void climbForward(Minecraft mc) {
        BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), true);
        BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), false);
    }

    private void stopWalk(Minecraft mc) {
        if (BaritoneIntegration.isAvailable()) {
            BaritoneIntegration.cancel();
        }
        BotKeys.set(mc.gameSettings.keyBindForward.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindBack.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindJump.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindSprint.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindSneak.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindLeft.getKeyCode(), false);
        BotKeys.set(mc.gameSettings.keyBindRight.getKeyCode(), false);
        pathWalking = false;
        pathSprinting = false;
    }

    private void releaseKeys(Minecraft mc) {
        stopWalk(mc);
        stopMining(mc);
        if (humanAttackHeld) {
            BotKeys.set(mc.gameSettings.keyBindAttack.getKeyCode(), false);
            humanAttackHeld = false;
        }
        HumanModel.reset();
        dugThisTick = false;
    }

    private void stopAll(Minecraft mc) {
        releaseKeys(mc);
        if (AutoEat.isEating()) {
            AutoEat.stop(mc);
        }
        target = null;
        cachedDrop = null;
        fetching = null;
        depositing = false;
        storingIron = false;
        dumping = false;
        buying = false;
        dropWorn = false;
        lastPosSet = false; // don't treat the next re-enable as a teleport
        clearPath();
        // Restart the pattern from the top next time it's switched on.
        planIndex = 0;
        orderedY = Integer.MIN_VALUE;
        finished = false;
        planIndexSince = System.currentTimeMillis();
        currentLayerY = MAX_Y;
        broken.clear();
        // Which iron is ours is NOT forgotten here. It used to be, so iron on
        // the ground when the bot was switched off was nobody's when it came
        // back on, and stayed where it lay.
        ironOre = new ArrayList<BlockPos>();
        holding = false;
    }

    private void checkStaffNearby(Minecraft mc) {
        if (mc.theWorld == null || mc.thePlayer == null) {
            return;
        }
        boolean alertOn = MassiveOsFreakyAddons.config.autoMineStaffAlert == null || MassiveOsFreakyAddons.config.autoMineStaffAlert;
        boolean dcOn = MassiveOsFreakyAddons.config.autoMineStaffDisconnect != null && MassiveOsFreakyAddons.config.autoMineStaffDisconnect;
        if (!alertOn && !dcOn) {
            return;
        }
        long now = System.currentTimeMillis();
        for (EntityPlayer other : mc.theWorld.playerEntities) {
            if (other == null || other == mc.thePlayer) {
                continue;
            }
            double distSq = mc.thePlayer.getDistanceSqToEntity(other);
            if (distSq > 64.0) { // > 8 blocks away
                continue;
            }
            String name = other.getName();
            String displayName = other.getDisplayName() != null ? other.getDisplayName().getUnformattedText() : name;
            boolean isStaff = StaffList.INSTANCE.contains(name) || !StaffList.INSTANCE.takenOff(name)
                    && other.getDisplayName() != null
                    && StaffList.rankIn(other.getDisplayName().getFormattedText()) != null;
            // Also detect spectator or invisible player hovering right nearby (< 6 blocks)
            if (!isStaff && (other.isInvisible() || other.isSpectator() || (other.posY > mc.thePlayer.posY + 2.0 && distSq < 16.0))) {
                isStaff = true;
            }

            if (isStaff) {
                if (dcOn) {
                    leaveServer(mc, "§c[Auto Mine] Staff tæt på: " + displayName);
                    return;
                } else if (now - lastStaffAlertTime > 10000) {
                    lastStaffAlertTime = now;
                    Toasts.say("§c[Auto Mine] Staff tæt på: " + displayName);
                    if (!SoundGl.play(Feel.Use.ALARM, 1f, 1.5f)) {
                        mc.thePlayer.playSound("note.pling", 1.0f, 1.5f);
                    }
                }
            }
        }
    }

    /**
     * The "Hul-udbrud" setting: get back out of a hole and carry on with the
     * layer, rather than start a new layer at the bottom of it.
     */
    private static boolean escapesHoles() {
        Boolean on = MassiveOsFreakyAddons.config.autoMineSmartScaffold;
        return on == null || on;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
