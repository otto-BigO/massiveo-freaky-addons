package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scans every loaded TileEntitySign once a second and keeps a cache of
 * Celle objects built purely from sign text already loaded on the client.
 */
public class CelleScanner {

    /**
     * How often signs are read, in ticks, when nothing is about to happen.
     *
     * A second is plenty for a display that only moves every twenty minutes,
     * and reading every sign in the world is the most expensive thing this
     * addon does.
     */
    private static final int SCAN_INTERVAL_TICKS = 20;

    /**
     * How often signs are read when a step is due, in ticks. Every one.
     *
     * This is the difference between an anchor that is right and an anchor that
     * is up to a second late. The countdown and the buyer are both built on the
     * moment a sign was seen to change, so a step noticed a second after it
     * happened moves everything downstream a second with it. Scanning flat out
     * for a couple of seconds either side of a due step costs almost nothing,
     * because celle signs all step together on the server's own schedule: it is
     * one short burst every twenty minutes, not a permanently faster loop.
     */
    private static final int FAST_SCAN_INTERVAL_TICKS = 1;

    /** How close a due step has to be before the fast rate kicks in. */
    private static final long FAST_SCAN_WINDOW_MS = 2500L;

    private final Map<BlockPos, Celle> cache = new HashMap<BlockPos, Celle>();
    private int tickCounter = 0;

    /**
     * Reused rather than allocated per scan. This runs every second, forever,
     * over every sign in the world.
     */
    private final Set<BlockPos> seenThisScan = new HashSet<BlockPos>();

    /** When the soonest step across everything tracked is due. 0 when unknown. */
    private long nextStepDueAt = 0L;

    /** What a sign said, kept until its text changes. Nearly all of them are shops, and reading one is the slow part. */
    static final class Read {
        Object a, b, c, d;
        CelleStatus status; // null: not a celle
        String id, key, owner;
        long remaining;
    }

    private final Map<TileEntitySign, Read> reads = new WeakHashMap<TileEntitySign, Read>();
    private static final Pattern ID = Pattern.compile("(?i)^(?:celle\\s+)?([a-z]{1,6}-?[0-9]{1,6})$");
    private long toldTrouble = 0L;
    private static String lastServer = null;

    // Session cache: every celle we've seen this run, keyed by normalized id,
    // together with the dimension it was seen in. Unlike the live "cache"
    // above (which drops a celle the instant its chunk unloads), these stay on
    // the list through chunk unloads, relogs and deaths, for as long as what is
    // known can still be true (Celle.known).
    private static final Map<String, Celle> SESSION_CACHE = new HashMap<String, Celle>();
    private static final Map<String, Integer> SESSION_DIM = new HashMap<String, Integer>();

    /** By when they come free, not by what is left: that moves while it is being sorted. */
    private static final Comparator<Celle> SOONEST = new Comparator<Celle>() {
        @Override
        public int compare(Celle a, Celle b) {
            return Long.compare(a.freeAt(), b.freeAt());
        }
    };

    /** Set once we have announced ourselves on this connection. */
    private boolean announcedThisJoin = false;

    /**
     * Says hello to the bot when the player joins a world, so they appear on
     * the user list straight away rather than only after walking past a celle.
     * Reset on disconnect, so a reconnect announces again.
     */
    @SubscribeEvent
    public void onJoinWorld(net.minecraftforge.event.entity.EntityJoinWorldEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || event.entity != mc.thePlayer) {
            return;
        }
        if (announcedThisJoin) {
            return;
        }
        announcedThisJoin = true;
        net.minecraft.client.multiplayer.ServerData data = mc.getCurrentServerData();
        String server = data == null ? "" : data.serverIP;
        if (lastServer != null && !lastServer.equals(server)) {
            SESSION_CACHE.clear(); // the celler of another server are not here
            SESSION_DIM.clear();
            CelleGrid.forgetSteps();
            invalidateUpcoming();
        }
        lastServer = server;
        remember(System.currentTimeMillis());
    }

    static String server() {
        return lastServer == null ? "" : lastServer.toLowerCase(java.util.Locale.ROOT);
    }

    /** The celler from earlier, as far as they can still be true. The list used to start empty every time. */
    private static void remember(long now) {
        for (Map.Entry<String, CellePositions.Entry> e : CellePositions.snapshot().entrySet()) {
            CellePositions.Entry was = e.getValue();
            boolean here = was.server == null ? server().contains("freakyville") : was.server.equals(server());
            if (!here || !was.placed() || was.free || was.displayId == null || SESSION_CACHE.containsKey(e.getKey())) {
                continue;
            }
            Celle c = new Celle(new BlockPos(was.x, was.y, was.z));
            c.restore(was);
            if (c.valueUpdatedAt > 0L && c.known(now)) {
                SESSION_CACHE.put(e.getKey(), c);
                SESSION_DIM.put(e.getKey(), was.dimension);
            }
        }
        invalidateUpcoming();
    }

    /** What is known about this celle: as it was seen this time, or as it was written down. Null when nothing is. */
    static Celle lookup(String id, long now) {
        String key = id.trim().toLowerCase(java.util.Locale.ROOT);
        Celle c = SESSION_CACHE.get(key);
        if (c == null) {
            CellePositions.Entry e = CellePositions.get(id);
            if (e == null || e.free || e.lastSeen <= 0L) {
                return null;
            }
            c = new Celle(new BlockPos(e.x, e.y, e.z));
            c.restore(e);
        }
        return c.status == CelleStatus.SOLGT && c.valueUpdatedAt > 0L && c.known(now) ? c : null;
    }

    /** The server has said in the chat how much is left of this one. */
    static void told(String id, long left, long now) {
        String key = id.toLowerCase(java.util.Locale.ROOT);
        Celle c = SESSION_CACHE.get(key);
        if (c == null || c.status != CelleStatus.SOLGT) {
            return;
        }
        c.told(left, now);
        CellePositions.record(key, c.celleId, c.position, SESSION_DIM.get(key).intValue(), c);
        invalidateUpcoming();
    }

    @SubscribeEvent
    public void onDisconnect(net.minecraftforge.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        announcedThisJoin = false;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!MassiveOsFreakyAddons.config.enabled) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null) {
            return;
        }

        if (++alertTicks >= 5) {
            alertTicks = 0;
            followed();
        }
        MyCelleWatch.tick();

        tickCounter++;
        if (tickCounter < currentScanInterval()) {
            return;
        }
        tickCounter = 0;

        /* One bad sign, or the tile entity list being changed underneath the
           loop, used to take the whole scanner down with it: this handler would
           throw every tick and nothing would be tracked again until a relog.
           A scan that fails is worth losing. The addon is not. */
        try {
            scan(mc.theWorld);
        } catch (Throwable t) {
            // It runs again in a second, so it is written in the log once a minute.
            if (System.currentTimeMillis() - toldTrouble > 60000L) {
                toldTrouble = System.currentTimeMillis();
                System.err.println("[CelleScanner] A scan failed: " + t);
            }
        }
    }

    /**
     * Ticks between scans right now.
     *
     * Fast only while a step is actually due. Everything else in this addon
     * hangs off the moment a sign is seen to change, so that moment is worth
     * spending frames on, and nothing else is.
     */
    private int currentScanInterval() {
        if (nextStepDueAt <= 0L) {
            return SCAN_INTERVAL_TICKS;
        }
        long until = nextStepDueAt - System.currentTimeMillis();
        // Late as well as early: if a step was due and has not been seen yet,
        // it is about to land and this is exactly when to be looking.
        if (until <= FAST_SCAN_WINDOW_MS && until >= -FAST_SCAN_WINDOW_MS - CelleGrid.SWEEP_MS) {
            return FAST_SCAN_INTERVAL_TICKS;
        }
        return SCAN_INTERVAL_TICKS;
    }

    private int alertTicks = 0;

    private static boolean follows(CelleConfig cfg, Celle c) {
        return !(cfg.specialCelleIds.isEmpty() && cfg.myCelleIds.isEmpty())
                && (cfg.isSpecial(c.celleId) || cfg.isMyCelle(c.celleId));
    }

    private static boolean alarms(CelleConfig cfg) {
        return Edition.LITE ? cfg.notify : cfg.celleExpiryAlertsEnabled;
    }

    /** The countdown for the celler the player follows, in sight or not. */
    private void followed() {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (!alarms(cfg)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (cfg.celleAlarmAll && !Edition.LITE) {
            soon(cfg, now);
        }
        if (cfg.specialCelleIds.isEmpty() && cfg.myCelleIds.isEmpty()) {
            return;
        }
        for (Celle c : SESSION_CACHE.values()) {
            if (c.status != CelleStatus.SOLGT || !c.known(now) || !c.toTheMinute() || !follows(cfg, c)) {
                continue;
            }
            long seconds = c.liveRemainingSeconds();
            // Ready again when the owner has bought more time.
            if (seconds > 120) {
                c.alert120Fired = false;
            }
            if (seconds > 60) {
                c.alert60Fired = false;
            }
            if (seconds > 30) {
                c.alert30Fired = false;
            }
            checkExpiryAlerts(c, seconds);
            c.lastAlertSeconds = seconds;
        }
    }

    /** The ones on the list that are free within two minutes, in one bubble. They all go in the same step. */
    private static void soon(CelleConfig cfg, long now) {
        Minecraft mc = Minecraft.getMinecraft();
        List<Celle> next = new ArrayList<Celle>();
        boolean due = false;
        for (Celle c : upcomingForDimension(mc.theWorld.provider.getDimensionId())) {
            long left = c.freeAt() - now;
            if (left > 180000L) {
                c.toldSoon = false;
            }
            if (c.status == CelleStatus.SOLGT && c.toTheMinute() && !c.toldSoon && left > 0L && left <= 150000L && !follows(cfg, c)) {
                next.add(c);
                due |= left <= 120000L;
            }
        }
        if (!due) {
            return;
        }
        List<String> lines = new ArrayList<String>();
        for (Celle c : next) {
            c.toldSoon = true;
            if (lines.size() < 4) {
                lines.add(c.celleId + "  " + CelleHud.clock(c, now) + "  " + metres(mc, c));
            }
        }
        if (next.size() > lines.size()) {
            lines.add("og " + (next.size() - lines.size()) + " til");
        }
        Toasts.show("Snart ledige", lines.toArray(new String[0]));
        MassiveOsFreakyAddons.playAlert(1.0F, 1.0F);
    }

    private static String metres(Minecraft mc, Celle c) {
        return Math.round(Math.sqrt(mc.thePlayer.getDistanceSqToCenter(c.position))) + " m";
    }

    /** Only when the sign says so. The countdown reaching zero is a guess: the owner may have bought more time. */
    private static void free(Celle c) {
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (mc.thePlayer == null || !alarms(cfg)) {
            return;
        }
        if (!follows(cfg, c)) {
            if (cfg.celleAlarmAll && !Edition.LITE && inBlock(cfg, c)) {
                Toasts.show("Ledig nu", c.celleId + "  " + metres(mc, c));
                MassiveOsFreakyAddons.playAlert(1.0F, 1.4F);
            }
            return;
        }
        if (!SoundGl.play(Feel.Use.ALARM, 1f, 1f)) {
            mc.thePlayer.playSound("random.levelup", 1.0F, 1.0F);
        }
        showTitle(mc, EnumChatFormatting.GREEN + "" + EnumChatFormatting.BOLD + c.celleId,
                EnumChatFormatting.GREEN + "ER LEDIG NU!", 5, 60, 15);
        Toasts.warn(c.celleId, "Ledig nu");
    }

    private void checkExpiryAlerts(Celle c, long seconds) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || MassiveOsFreakyAddons.config == null) {
            return;
        }

        // 1. One-off threshold alerts (lag-proof)
        if (seconds <= 120 && seconds > 60 && !c.alert120Fired) {
            c.alert120Fired = true;
            if (MassiveOsFreakyAddons.config.alert2mEnabled) {
                MassiveOsFreakyAddons.playAlert(1.0F, 1.0F);
                showTitle(mc, EnumChatFormatting.GOLD + c.celleId,
                        EnumChatFormatting.YELLOW + "Ledig om 2 minutter!", 10, 40, 10);
            }
        } else if (seconds <= 60 && seconds > 30 && !c.alert60Fired) {
            c.alert60Fired = true;
            if (MassiveOsFreakyAddons.config.alert1mEnabled) {
                MassiveOsFreakyAddons.playAlert(1.0F, 1.2F);
                showTitle(mc, EnumChatFormatting.GOLD + c.celleId,
                        EnumChatFormatting.YELLOW + "Ledig om 1 minut!", 10, 40, 10);
            }
        } else if (seconds <= 30 && seconds > 10 && !c.alert30Fired) {
            c.alert30Fired = true;
            if (MassiveOsFreakyAddons.config.alert30sEnabled) {
                MassiveOsFreakyAddons.playAlert(1.0F, 1.5F);
                showTitle(mc, EnumChatFormatting.GOLD + c.celleId,
                        EnumChatFormatting.RED + "Ledig om 30 sekunder!", 10, 40, 10);
            }
        }

        // 2. Second-by-second countdown for the final 10 seconds
        if (MassiveOsFreakyAddons.config.alert10sEnabled && seconds > 0 && seconds <= 10 && seconds != c.lastAlertSeconds) {
            mc.thePlayer.playSound("random.click", 0.5F, 1.0F);
            showTitle(mc, EnumChatFormatting.RED + c.celleId,
                    EnumChatFormatting.GOLD + "Ledig om " + seconds + "s...", 0, 20, 5);
        }
    }

    /**
     * Shows a title + subtitle overlay. Vanilla's displayTitle() applies only ONE
     * thing per call (the title branch ignores both the subtitle argument and the
     * fade times), so it has to be called three times, times first, exactly like
     * the server's title packets do. A single combined call would show the title
     * with no subtitle and whatever fade times a previous title left behind.
     */
    private static void showTitle(Minecraft mc, String title, String subtitle, int fadeIn, int stay, int fadeOut) {
        mc.ingameGUI.displayTitle(null, null, fadeIn, stay, fadeOut);
        mc.ingameGUI.displayTitle(null, Lang.t(subtitle), 0, 0, 0);
        mc.ingameGUI.displayTitle(title, null, 0, 0, 0);
    }

    private void scan(World world) {
        Set<BlockPos> seen = seenThisScan;
        seen.clear();

        CelleConfig cfg = MassiveOsFreakyAddons.config;
        int dimensionId = world.provider.getDimensionId();
        long now = System.currentTimeMillis();
        // The buyer keeps clicking for a while after a step was due, so the anchor must last as long.
        long patience = cfg.celleBuyerEnabled
                ? Math.max(Celle.LATE_MS, cfg.celleBuyerMaxOverrunSeconds * 1000L) : Celle.LATE_MS;

        for (Object obj : world.loadedTileEntityList) {
            if (!(obj instanceof TileEntitySign)) {
                continue;
            }
            TileEntitySign sign = (TileEntitySign) obj;
            Read r = read(sign);
            if (r.status == null) {
                continue;
            }
            BlockPos pos = sign.getPos();
            seen.add(pos);
            update(r, pos, dimensionId, now, patience);
        }

        // Out of sight, or gone.
        Iterator<BlockPos> it = cache.keySet().iterator();
        while (it.hasNext()) {
            if (!seen.contains(it.next())) {
                it.remove();
            }
        }
        dropUntrue(world, dimensionId, now);

        invalidateUpcoming();
        recomputeNextStepDue();
        CellePositions.flushIfDue();
    }

    /** What the sign says. The text is only taken apart again when the server has sent a new one. */
    private Read read(TileEntitySign sign) {
        IChatComponent[] t = sign.signText;
        Read r = reads.get(sign);
        if (t == null || t.length < 4) {
            return r == null ? new Read() : r;
        }
        if (r != null && r.a == t[0] && r.b == t[1] && r.c == t[2] && r.d == t[3]) {
            return r;
        }
        r = parse(text(t[0]), text(t[1]), text(t[2]), text(t[3]));
        r.a = t[0];
        r.b = t[1];
        r.c = t[2];
        r.d = t[3];
        reads.put(sign, r);
        return r;
    }

    private static String text(IChatComponent line) {
        return line == null ? "" : clean(line.getUnformattedText());
    }

    /** The four lines of a sign. Not a celle: no status. */
    static Read parse(String line1, String line2, String line3, String line4) {
        Read r = new Read();
        if (has(line1, "SOLGT")) {
            // The owner is on the second line and can be called anything, "Infokongen" too.
            String id = id(line3);
            long remaining = TimerParser.parseSeconds(line4);
            if (id != null && remaining >= 0) {
                r.status = CelleStatus.SOLGT;
                r.id = id;
                r.owner = line2;
                r.remaining = remaining;
            }
        } else if (has(line1, "TIL SALG") || has(line1, "LEDIG") || has(line2, "TIL SALG") || has(line2, "LEDIG")) {
            if (isInfoSign(line1) || isInfoSign(line2) || isInfoSign(line3)) {
                return r;
            }
            String id = id(line2);
            id = id != null ? id : id(line3);
            id = id != null ? id : id(line1);
            if (id != null) {
                r.status = CelleStatus.TIL_SALG;
                r.id = id;
            }
        }
        r.key = r.id == null ? null : r.id.toLowerCase(java.util.Locale.ROOT);
        return r;
    }

    private static String id(String line) {
        Matcher m = ID.matcher(line);
        return m.matches() ? m.group(1) : null;
    }

    private void update(Read r, BlockPos pos, int dimensionId, long now, long patience) {
        Celle celle = cache.get(pos);
        if (celle != null && !r.id.equalsIgnoreCase(celle.celleId)) {
            celle = null; // another celle has this sign now
        }
        boolean watched = celle != null && celle.inSight(now);
        if (celle == null) {
            celle = SESSION_CACHE.get(r.key);
            Integer dim = SESSION_DIM.get(r.key);
            if (celle == null || !pos.equals(celle.position) || dim == null || dim.intValue() != dimensionId) {
                celle = new Celle(pos);
                CellePositions.Entry old = CellePositions.get(r.id);
                if (old != null && old.placed() && old.dimension == dimensionId && old.displayId != null) {
                    celle.restore(old);
                }
            }
            cache.put(pos, celle);
        }

        CelleStatus was = celle.status;
        long before = celle.remainingSeconds, anchor = celle.valueUpdatedAt;
        celle.status = r.status;
        celle.celleId = r.id;
        celle.owner = r.owner;
        celle.lastSeen = now;
        if (celle.read(r.remaining, watched, was == CelleStatus.TIL_SALG, now, patience)) {
            MassiveOsFreakyAddons.config.gridPhaseMs = CelleGrid.phaseMs();
            // Two steps were seen, so this is how long one takes.
            if (celle.stepMs > 0L && CelleGrid.sample(celle.stepMs, CelleGrid.STEP_SECONDS)) {
                MassiveOsFreakyAddons.config.gridPeriodMs = CelleGrid.periodMs();
                MassiveOsFreakyAddons.config.save();
            }
            CelleTimingLog.tick(r.id, before, r.remaining, anchor, celle.timerConfirmed);
        }

        if (watched && was != r.status) {
            if (r.status == CelleStatus.TIL_SALG) {
                CelleTimingLog.becameFree(r.id);
                celle.freeSince = now;
                free(celle);
            } else if (was == CelleStatus.TIL_SALG) {
                CelleTimingLog.wasBought(r.id, r.owner, celle.freeSince);
                celle.freeSince = 0L;
                net.minecraft.entity.player.EntityPlayer self = Minecraft.getMinecraft().thePlayer;
                if (r.owner != null && self != null && r.owner.equalsIgnoreCase(self.getName())) {
                    CelleBuyer.noteBought();
                }
            }
        }

        CellePositions.record(r.key, r.id, pos, dimensionId, celle);
        SESSION_CACHE.put(r.key, celle);
        SESSION_DIM.put(r.key, dimensionId);
    }

    /** Takes what can no longer be true off the list: run out while away, or the sign is gone. */
    private static void dropUntrue(World world, int dimensionId, long now) {
        Iterator<Map.Entry<String, Celle>> it = SESSION_CACHE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Celle> e = it.next();
            Celle c = e.getValue();
            if (c.inSight(now)) {
                continue;
            }
            Integer dim = SESSION_DIM.get(e.getKey());
            boolean gone = now - c.lastSeen > 10000L && dim != null && dim.intValue() == dimensionId
                    && world.isBlockLoaded(c.position, false)
                    && !(world.getBlockState(c.position).getBlock() instanceof net.minecraft.block.BlockSign);
            if (gone || !c.known(now)) {
                it.remove();
                SESSION_DIM.remove(e.getKey());
            }
        }
    }

    /**
     * When the soonest step across everything in sight is expected, so the scanner
     * can look every tick around it. Only from steps that were seen, here or on
     * another sign: the clock on the wall is a minute wide, and that is too long
     * to look that often. One that is overdue was missed, and is skipped.
     */
    private void recomputeNextStepDue() {
        long now = System.currentTimeMillis();
        long period = CelleGrid.periodMs();
        long soonest = 0L;

        for (Celle c : cache.values()) {
            if (c.valueUpdatedAt <= 0L || c.offMs > CelleGrid.SWEEP_MS || c.remainingSeconds <= 0L) {
                continue;
            }
            long due = c.valueUpdatedAt + period;
            if (due < now - FAST_SCAN_WINDOW_MS - c.offMs) {
                continue;
            }
            if (soonest == 0L || due < soonest) {
                soonest = due;
            }
        }
        nextStepDueAt = soonest;
    }

    /**
     * Cached because both the HUD overlay and the world ESP ask for this every
     * frame, and building it walks the whole session cache, does a map lookup and
     * a timer calculation per entry, then sorts. That was happening twice per
     * frame; now it happens a few times a second and the scan invalidates it so
     * fresh data still shows up immediately.
     */
    private static List<Celle> upcomingMemo = Collections.emptyList();
    private static int upcomingMemoDim = Integer.MIN_VALUE;
    private static long upcomingMemoAtMs = 0L;
    private static final long UPCOMING_MEMO_MS = 200L;

    /** Drops the cache so the next read rebuilds. Called when the data changes. */
    public static void invalidateUpcoming() {
        upcomingMemoAtMs = 0L;
    }

    public static List<Celle> upcomingForDimension(int dimension) {
        long now = System.currentTimeMillis();
        if (dimension == upcomingMemoDim && upcomingMemoAtMs != 0L
                && now - upcomingMemoAtMs < UPCOMING_MEMO_MS) {
            return upcomingMemo;
        }
        List<Celle> built = buildUpcomingForDimension(dimension);
        upcomingMemo = built;
        upcomingMemoDim = dimension;
        upcomingMemoAtMs = now;
        return built;
    }

    private static List<Celle> buildUpcomingForDimension(int dimension) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        long now = System.currentTimeMillis();
        List<Celle> result = new ArrayList<Celle>();
        for (Map.Entry<String, Celle> e : SESSION_CACHE.entrySet()) {
            Integer dim = SESSION_DIM.get(e.getKey());
            Celle c = e.getValue();
            if (dim != null && dim.intValue() == dimension && (inBlock(cfg, c) || follows(cfg, c)) && listed(c, now, cfg.minHours, cfg.maxHours,
                    cfg.hideBuyableCeller, follows(cfg, c))) {
                result.add(c);
            }
        }
        Collections.sort(result, SOONEST);
        return result;
    }

    static boolean inBlock(CelleConfig cfg, Celle c) {
        return Edition.LITE || cfg.celleBlock.isEmpty() || cfg.celleBlock.equals(CellePositions.blockOf(c.celleId));
    }

    /** Whether a celle belongs on the list right now. One the player follows does whatever the hours say. */
    static boolean listed(Celle c, long now, double minHours, double maxHours, boolean hideFree, boolean followed) {
        if (!c.known(now)) {
            return false;
        }
        if (followed) {
            return true;
        }
        if (c.status == CelleStatus.TIL_SALG) {
            return !hideFree;
        }
        double hours = Math.max(0L, c.freeAt() - now) / 3600000.0;
        return hours >= minHours && hours <= maxHours;
    }

    /**
     * Info boards, rule boards and shop signs that are not celler.
     *
     * Takes the line as it reads. It used to take an already upper cased copy,
     * which meant every sign in the world had two of those built for it on
     * every scan just in case it turned out to be one of these.
     */
    private static boolean isInfoSign(String line) {
        return has(line, "INFO") || has(line, "REGLER") || has(line, "SKILT")
                || has(line, "HJÆLP") || has(line, "PRIS") || has(line, "KLIK")
                || has(line, "VELKOMMEN") || has(line, "SPAWN");
    }

    /**
     * Case-insensitive contains, without building an upper cased copy first.
     *
     * Worth having because it is called several times for every sign in the
     * world, every second, and almost always to say no.
     */
    private static boolean has(String haystack, String needle) {
        if (haystack == null) {
            return false;
        }
        int n = needle.length();
        int max = haystack.length() - n;
        for (int i = 0; i <= max; i++) {
            if (haystack.regionMatches(true, i, needle, 0, n)) {
                return true;
            }
        }
        return false;
    }

    private static String clean(String text) {
        if (text == null) {
            return "";
        }
        return EnumChatFormatting.getTextWithoutFormattingCodes(text).trim();
    }

    public Map<BlockPos, Celle> getCache() {
        return cache;
    }

    /** As if no sign had ever been read. */
    public void clear() {
        cache.clear();
        reads.clear();
        SESSION_CACHE.clear();
        SESSION_DIM.clear();
        CelleGrid.forgetSteps();
        upcomingMemo = Collections.emptyList();
        invalidateUpcoming();
        nextStepDueAt = 0L;
    }
}
