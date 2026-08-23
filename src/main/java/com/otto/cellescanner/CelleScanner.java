package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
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

/**
 * Scans every loaded TileEntitySign once a second and keeps a cache of
 * Celle objects built purely from sign text already loaded on the client.
 */
public class CelleScanner {

    private static final String LINE_SOLGT = "SOLGT!";
    private static final String LINE_TIL_SALG = "TIL SALG!";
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
    private static final long REPORT_COOLDOWN_MS = 15000L;
    // Same value/purpose as CelleScannerBot's state.js RENEWAL_SLACK_SECONDS -
    // ignore a tiny "increase" as reporting jitter rather than a genuine renewal.
    private static final long RENEWAL_SLACK_SECONDS = 30L;

    private final Map<BlockPos, Celle> cache = new HashMap<BlockPos, Celle>();
    private int tickCounter = 0;

    /**
     * Reused rather than allocated per scan. This runs every second, forever,
     * over every sign in the world.
     */
    private final Set<BlockPos> seenThisScan = new HashSet<BlockPos>();

    /** When the soonest step across everything tracked is due. 0 when unknown. */
    private long nextStepDueAt = 0L;

    // Recomputed once per scan (every ~1s), not per render frame. HUD and
    // ESP both read this directly instead of re-filtering/re-sorting the
    // whole cache 60+ times a second.
    private List<Celle> upcomingCache = Collections.emptyList();

    // Session cache: every celle we've seen this run, keyed by normalized id,
    // together with the dimension it was seen in. Unlike the live "cache"
    // above (which drops a celle the instant its chunk unloads), this is only
    // ever cleared when the game closes - so a celle you scanned stays on the
    // HUD/ESP through chunk unloads, relogs and deaths for the rest of the
    // session, its countdown still ticking down from the last real reading.
    // Static so it survives even if the scanner instance is ever recreated.
    private static final Map<String, Celle> SESSION_CACHE = new HashMap<String, Celle>();
    private static final Map<String, Integer> SESSION_DIM = new HashMap<String, Integer>();

    private String lastReportSignature = "";
    private long lastReportPushMillis = 0L;

    private static final Comparator<Celle> UPCOMING_COMPARATOR = new Comparator<Celle>() {
        @Override
        public int compare(Celle a, Celle b) {
            return Long.compare(a.liveRemainingSeconds(), b.liveRemainingSeconds());
        }
    };

    private static final Comparator<Celle> REPORT_COMPARATOR = new Comparator<Celle>() {
        @Override
        public int compare(Celle a, Celle b) {
            if (a.celleId == null) {
                return b.celleId == null ? 0 : -1;
            }
            if (b.celleId == null) {
                return 1;
            }
            return a.celleId.compareTo(b.celleId);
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
        ReportWebhookClient.announcePresence();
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

        // Live expiry alerts checker
        if (MassiveOsFreakyAddons.config.celleExpiryAlertsEnabled) {
            for (Celle c : cache.values()) {
                if (c.status != CelleStatus.SOLGT) {
                    continue;
                }
                // Only alert for followed/tracked celler
                if (!MassiveOsFreakyAddons.config.myCelleIds.contains(c.celleId) && !MassiveOsFreakyAddons.config.specialCelleIds.contains(c.celleId)) {
                    continue;
                }
                long seconds = c.liveRemainingSeconds();
                
                // Reset fired flags if the timer has been extended/refreshed
                if (seconds > 120) {
                    c.alert120Fired = false;
                }
                if (seconds > 60) {
                    c.alert60Fired = false;
                }
                if (seconds > 30) {
                    c.alert30Fired = false;
                }
                if (seconds > 0) {
                    c.alert0Fired = false;
                }

                checkExpiryAlerts(c, seconds);
                c.lastAlertSeconds = seconds;
            }
        }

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
            // Deliberately quiet. It runs again in a second, and a message per
            // second would be worse than the fault.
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
        if (until <= FAST_SCAN_WINDOW_MS && until >= -FAST_SCAN_WINDOW_MS) {
            return FAST_SCAN_INTERVAL_TICKS;
        }
        return SCAN_INTERVAL_TICKS;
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
        } else if (seconds == 0 && !c.alert0Fired) {
            c.alert0Fired = true;
            mc.thePlayer.playSound("random.levelup", 1.0F, 1.0F);
            showTitle(mc, EnumChatFormatting.GREEN + "" + EnumChatFormatting.BOLD + c.celleId,
                    EnumChatFormatting.GREEN + "ER LEDIG NU!", 5, 60, 15);
        }

        // 2. Second-by-second countdown for the final 10 seconds
        if (MassiveOsFreakyAddons.config.alert10sEnabled && seconds > 0 && seconds <= 10 && seconds != c.lastAlertSeconds) {
            c.lastAlertSeconds = seconds;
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
        mc.ingameGUI.displayTitle(null, subtitle, 0, 0, 0);
        mc.ingameGUI.displayTitle(title, null, 0, 0, 0);
    }

    private void scan(World world) {
        Set<BlockPos> seen = seenThisScan;
        seen.clear();

        // Constant for the whole scan - no need to re-query it per sign.
        int dimensionId = world.provider.getDimensionId();

        for (Object obj : world.loadedTileEntityList) {
            if (!(obj instanceof TileEntitySign)) {
                continue;
            }

            TileEntitySign sign = (TileEntitySign) obj;
            if (sign.signText == null || sign.signText.length < 4) {
                continue;
            }

            /* Almost every sign in a loaded world is somebody's shop or a
               decoration, and this loop runs over all of them every second, so
               the cost that matters is the cost of saying no.

               Two things changed here. The upper cased copies are gone, since
               matching case-insensitively takes no allocation at all; and the
               second line is only read when the first has not already answered
               the question. A sign that is not a celle sign now costs at most
               two strings instead of four strings and two more upper cased
               copies of them. */
            String line1 = clean(sign.signText[0].getUnformattedText());

            boolean looksSold = has(line1, "SOLGT");
            boolean looksForSale = !looksSold
                    && (has(line1, "TIL SALG") || has(line1, "LEDIG"));

            String line2;
            if (looksSold || looksForSale) {
                line2 = clean(sign.signText[1].getUnformattedText());
            } else {
                line2 = clean(sign.signText[1].getUnformattedText());
                looksForSale = has(line2, "TIL SALG") || has(line2, "LEDIG");
            }
            if (!looksSold && !looksForSale) {
                continue;
            }

            String line3 = clean(sign.signText[2].getUnformattedText());
            String line4 = clean(sign.signText[3].getUnformattedText());

            CelleStatus status;
            String owner = null;
            String celleId;
            long remaining;

            if (isInfoSign(line1) || isInfoSign(line2) || isInfoSign(line3)) {
                continue;
            }

            if (looksSold) {
                status = CelleStatus.SOLGT;
                owner = line2;
                celleId = line3;
                remaining = TimerParser.parseSeconds(line4);
                if (remaining < 0) {
                    continue;
                }
            } else if (looksForSale) {
                status = CelleStatus.TIL_SALG;
                owner = null;
                remaining = 0;
                // Extract cell ID from whichever line holds it (e.g. "A-12", "Celle B-05")
                if (!line2.isEmpty() && !isForSaleText(line2)) {
                    celleId = line2;
                } else if (!line3.isEmpty() && !isForSaleText(line3)) {
                    celleId = line3;
                } else {
                    celleId = line1;
                }
            } else {
                continue;
            }

            if (celleId == null || celleId.isEmpty() || !hasDigit(celleId)) {
                continue;
            }

            BlockPos pos = sign.getPos();
            seen.add(pos);

            Celle celle = cache.get(pos);
            boolean isNew = celle == null;
            if (isNew) {
                celle = new Celle(pos);
                cache.put(pos, celle);
            }

            // A celle that just came back into range after being unloaded
            // (isNew) has lost all its in-memory timer state - the previous
            // Celle object (and its valueUpdatedAt anchor) was discarded the
            // moment the chunk unloaded, by the cleanup below. Without
            // rehydrating from CellePositions first, re-entering render
            // distance before the sign's own ~20-minute refresh cycle would
            // wrongly treat whatever stale value is STILL displayed as a
            // brand new "just seen right now" reading - making the live
            // countdown appear to jump back up (reset) until the sign's
            // real next refresh corrects it. This is the fix for that.
            CellePositions.Entry remembered = isNew ? CellePositions.get(celleId) : null;
            boolean sameDimension = remembered != null && remembered.dimension == dimensionId;

            boolean statusChanged = celle.status != status;
            boolean valueChanged;
            boolean renewed;

            if (isNew && sameDimension) {
                if (remaining == remembered.remainingSeconds) {
                    // Sign hasn't actually refreshed since we last saw it -
                    // a stale read, not new information. Rehydrate the old
                    // anchor instead of restarting it at "now".
                    valueChanged = false;
                    celle.valueUpdatedAt = remembered.valueUpdatedAt;
                    celle.timerConfirmed = remembered.timerConfirmed;
                    renewed = false;
                } else {
                    // The sign genuinely shows something different than the
                    // last time we saw it - either it ticked down for real
                    // while we were away, or the owner bought more time.
                    // Either way this is fresh, confirmed information.
                    valueChanged = true;
                    long elapsedSeconds = (System.currentTimeMillis() - remembered.valueUpdatedAt) / 1000L;
                    long expected = Math.max(0L, remembered.remainingSeconds - elapsedSeconds);
                    renewed = remaining > expected + RENEWAL_SLACK_SECONDS;
                }
            } else {
                // The sign's own text only changes roughly every ~20 minutes;
                // only reset the countdown's "live" anchor point when the
                // value we read actually moved, not on every 1s scan.
                valueChanged = isNew || celle.remainingSeconds != remaining;
                // A countdown only ever decreases on its own - any time it
                // goes UP, the owner must have just bought more time. If
                // we'd already notified about this celle being close, that
                // notification (and any Discord ping sent for it) is now
                // stale and wrong.
                renewed = !isNew && remaining > celle.remainingSeconds;
            }

            // Measurement only, before the old values are overwritten. This is
            // what tells us the sign's real cadence and how far a prediction
            // lands from the moment a celle actually frees up.
            if (valueChanged && !isNew) {
                /* This tick is a witnessed step, so the gap since the previous
                   one measures how long a step really takes. That is the number
                   everything else is built on, so it is learned from what the
                   server does rather than assumed. */
                if (CelleGrid.sample(System.currentTimeMillis() - celle.valueUpdatedAt,
                        celle.remainingSeconds - remaining)
                        && MassiveOsFreakyAddons.config != null) {
                    // Only when the estimate actually moved, so this is not a
                    // config write on every sign step.
                    MassiveOsFreakyAddons.config.gridPeriodMs = CelleGrid.periodMs();
                    MassiveOsFreakyAddons.config.save();
                }
                // This tick IS the witnessed change, so the anchor it creates is
                // exact. celle.timerConfirmed still holds the value from before
                // the update at this point, which is false the very first time,
                // and passing that would throw away the first anchor for every
                // celle. With signs refreshing every 20 minutes that would cost
                // a whole cycle per celle before any measurement could start.
                CelleTimingLog.tick(celleId, celle.remainingSeconds, remaining,
                        celle.valueUpdatedAt, true);
            }
            if (statusChanged && !isNew) {
                if (status == CelleStatus.TIL_SALG) {
                    CelleTimingLog.becameFree(celleId);
                    celle.freeSince = System.currentTimeMillis();
                } else if (celle.status == CelleStatus.TIL_SALG) {
                    CelleTimingLog.wasBought(celleId, owner, celle.freeSince);
                    celle.freeSince = 0L;
                    // A celle that was for sale and now has our name on it is one
                    // Celle Buyer won. Somebody else's name is somebody else's.
                    net.minecraft.entity.player.EntityPlayer self =
                            Minecraft.getMinecraft().thePlayer;
                    if (owner != null && self != null
                            && owner.equalsIgnoreCase(self.getName())) {
                        CelleBuyer.noteBought();
                    }
                }
            }

            celle.status = status;
            celle.celleId = celleId;
            celle.owner = owner;
            celle.remainingSeconds = remaining;
            celle.lastSeen = System.currentTimeMillis();

            if (valueChanged) {
                celle.valueUpdatedAt = celle.lastSeen;
                if (!isNew || sameDimension) {
                    // Either we were already tracking this celle and just
                    // caught its value actually move, or we just rehydrated
                    // and reconfirmed it against remembered state above -
                    // either way the anchor is now exact, not a guess.
                    celle.timerConfirmed = true;
                }
            }

            if (statusChanged) {
                // re-arm the in-game chat notification when the sign flips state
                celle.notified = false;
            }

            if (renewed) {
                // Re-arm so we'll notify again if/when it genuinely re-enters
                // the window later. (The equivalent "retract a stale Discord
                // alert" step now happens bot-side, since the bot - not this
                // client - decides when a special-celle alert fires; see
                // CelleScannerBot's state.js for the same renewal check.)
                celle.notified = false;
            }

            // Remember this celle's position AND timer state permanently (on
            // disk), independent of the live cache above - which drops both
            // entirely the moment this chunk unloads (see the cleanup
            // below). This is what lets Celle Finder point back to a celle
            // you scanned earlier, and what the rehydration above reads
            // from to avoid the countdown appearing to reset.
            CellePositions.record(celleId, pos, dimensionId, celle.remainingSeconds, celle.valueUpdatedAt, celle.timerConfirmed);

            // Remember this celle for the rest of the session (see SESSION_CACHE
            // above). Points at the freshest live object each scan, so a
            // currently-loaded celle stays live and an unloaded one keeps the
            // last object (frozen timer anchor) to extrapolate from.
            String sessionKey = celleId.trim().toLowerCase(java.util.Locale.ROOT);
            SESSION_CACHE.put(sessionKey, celle);
            SESSION_DIM.put(sessionKey, dimensionId);

            checkNotify(celle);
        }

        // drop anything we did not see this pass - sign unloaded or removed
        Iterator<Map.Entry<BlockPos, Celle>> it = cache.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Celle> entry = it.next();
            if (!seen.contains(entry.getKey())) {
                it.remove();
            }
        }

        recomputeUpcoming();
        invalidateUpcoming();
        recomputeNextStepDue();
        maybeReportToBot();
    }

    /**
     * When the soonest step across everything tracked is expected.
     *
     * A celle's sign steps one period after it last stepped, so the next one is
     * simply the anchor plus a period. Only celler this client watched change
     * count: for anything else the anchor is a first sighting somewhere in the
     * middle of a step, and a due time computed from it would send the scanner
     * into its fast rate at an arbitrary moment.
     *
     * Anything already overdue is skipped once it is a whole period late, since
     * that means the step was missed and the next real one is unknowable until
     * the sign is seen to move again.
     */
    private void recomputeNextStepDue() {
        long now = System.currentTimeMillis();
        long period = CelleGrid.periodMs();
        long soonest = 0L;

        for (Celle c : cache.values()) {
            if (!c.timerConfirmed || c.valueUpdatedAt <= 0L || c.remainingSeconds <= 0L) {
                continue;
            }
            long due = c.valueUpdatedAt + period;
            if (due < now - period) {
                continue;
            }
            if (soonest == 0L || due < soonest) {
                soonest = due;
            }
        }
        nextStepDueAt = soonest;
    }

    private void recomputeUpcoming() {
        List<Celle> result = new ArrayList<Celle>();
        for (Celle c : cache.values()) {
            if (c.status == CelleStatus.TIL_SALG) {
                if (!MassiveOsFreakyAddons.config.hideBuyableCeller) {
                    result.add(c);
                }
                continue;
            }
            double hours = c.liveRemainingHours();
            if (hours < MassiveOsFreakyAddons.config.minHours || hours > MassiveOsFreakyAddons.config.maxHours) {
                continue;
            }
            result.add(c);
        }

        Collections.sort(result, UPCOMING_COMPARATOR);

        upcomingCache = result;
    }

    public List<Celle> getUpcoming() {
        return upcomingCache;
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
        List<Celle> result = new ArrayList<Celle>();
        for (Map.Entry<String, Celle> e : SESSION_CACHE.entrySet()) {
            Integer dim = SESSION_DIM.get(e.getKey());
            if (dim == null || dim.intValue() != dimension) {
                continue;
            }
            Celle c = e.getValue();
            if (c.status == CelleStatus.TIL_SALG) {
                if (!MassiveOsFreakyAddons.config.hideBuyableCeller) {
                    result.add(c);
                }
                continue;
            }
            double hours = c.liveRemainingHours();
            if (hours < MassiveOsFreakyAddons.config.minHours || hours > MassiveOsFreakyAddons.config.maxHours) {
                continue;
            }
            result.add(c);
        }
        Collections.sort(result, UPCOMING_COMPARATOR);
        return result;
    }

    private void checkNotify(Celle celle) {
        // Deliberately NOT filtered to TIL_SALG only: a SOLGT celle whose
        // timer is running low is exactly the "will become available soon"
        // case from the spec, and is the main real-world use case (most
        // celler are sold most of the time).
        if (!MassiveOsFreakyAddons.config.notify) {
            return;
        }
        if (celle.notified) {
            return;
        }

        double hours = celle.liveRemainingHours();
        if (hours >= MassiveOsFreakyAddons.config.minHours && hours <= MassiveOsFreakyAddons.config.maxHours) {
            celle.notified = true;
        }
    }

    /**
     * Reports this client's ENTIRE local cache (not just the time-windowed
     * "upcoming" subset) to the companion bot, so the shared dashboard can
     * be a genuinely complete list of every celle any connected client has
     * scanned - not limited to whatever's currently loaded/rendered on one
     * particular player's screen. Only actually POSTs when something in the
     * cache changed, and never more often than REPORT_COOLDOWN_MS, so the
     * once-a-second scan loop doesn't hammer the bot.
     */
    private void maybeReportToBot() {
        if (!MassiveOsFreakyAddons.config.botReportEnabled) {
            return;
        }
        // A report that was rate limited or errored never reached the bot, so
        // forget that we "sent" it and let the next scan offer it again.
        if (ReportWebhookClient.consumeFailure()) {
            lastReportSignature = "";
        }
        if (System.currentTimeMillis() - lastReportPushMillis < REPORT_COOLDOWN_MS) {
            return;
        }

        String signature = buildReportSignature(cache.values());
        if (signature.equals(lastReportSignature)) {
            return;
        }

        lastReportSignature = signature;
        lastReportPushMillis = System.currentTimeMillis();
        // Both lists are copied here on the client thread before the report
        // runs on its background thread: the special-id list can be mutated
        // live from the GUI (add/remove/clear) and iterating the shared
        // instance off-thread would throw ConcurrentModificationException.
        ReportWebhookClient.report(new ArrayList<Celle>(cache.values()),
                new ArrayList<String>(MassiveOsFreakyAddons.config.specialCelleIds));
    }

    /**
     * Minute-level granularity on purpose - second-level would change every
     * scan and never satisfy the cooldown. Includes timerConfirmed so a
     * confirmation-status flip (e.g. right after CellePositions rehydration
     * above resolves a previously-unconfirmed reading) pushes a fresh report
     * even in the rare case its remainingSeconds happens to land in the same
     * minute bucket as what was last sent.
     */
    private static String buildReportSignature(Collection<Celle> all) {
        List<Celle> sorted = new ArrayList<Celle>(all);
        Collections.sort(sorted, REPORT_COMPARATOR);
        StringBuilder sb = new StringBuilder();
        for (Celle c : sorted) {
            sb.append(c.celleId).append(':').append(c.status).append(':')
                    .append(c.liveRemainingSeconds() / 60).append(':')
                    .append(c.timerConfirmed).append(',');
        }
        return sb.toString();
    }

    /** Cheaper than celleId.matches(".*\\d+.*"), which compiled a Pattern per sign. */
    /** A line that is the "for sale" wording or a price, rather than the id. */
    private static boolean isForSaleText(String line) {
        return has(line, "TIL SALG") || has(line, "LEDIG") || has(line, "KR");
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

    private static boolean hasDigit(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '0' && ch <= '9') {
                return true;
            }
        }
        return false;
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

    public void clear() {
        cache.clear();
    }
}
