package com.otto.cellescanner;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * How fast the server's celle countdown actually runs.
 *
 * A celle sign does not tick every second. It drops in whole twenty minute
 * steps, so a sign reading "4t" is one that will read "3t 40m" one step from
 * now, and the celle frees twelve steps from now. Everything about predicting
 * when a celle comes free is therefore a question of when the next step lands,
 * not of counting seconds.
 *
 * <h3>The length of a step is measured</h3>
 *
 * Near twenty minutes, but not on it, and what is off is multiplied by the
 * steps that are left. Every time a sign is seen to step twice, the time between
 * is a measurement, and the median of those is used. It is saved.
 *
 * <h3>When the steps come is known from the clock</h3>
 *
 * The server counts its twenty minutes from when it starts, and it starts at the
 * same time every night. In every sweep on record (14 of them, August and
 * December 2026) the signs stepped between 11:30 and 12:56 past the whole, past
 * twenty and past forty. So a sign that has never been seen to step is known to
 * the minute, where it used to be anybody's guess inside those twenty. Each of
 * the blocks A, B and C has a server of its own, and so a rhythm of its own.
 */
public final class CelleGrid {

    /** The size of one step, in the sign's own units. Not a measurement. */
    public static final long STEP_SECONDS = 1200L;

    /** Where to start: seven celler watched over up to eight steps. Five steps seen here, and it is this client's own. */
    public static final long DEFAULT_PERIOD_MS = 1200150L;
    /** What this used to start from. Found in a config it was not measured by anyone here. */
    private static final long OLD_DEFAULT_MS = 1200468L;

    /** How far past the whole twenty minutes the signs step, in the middle of what has been seen, and how far off that can be. */
    static final long PHASE_MS = 733000L;
    static final long CLOCK_MS = 60000L;
    private static final long TWENTY_MS = 1200000L;
    private static long phaseMs = PHASE_MS, oddMs = PHASE_MS;

    /**
     * How far from twenty minutes a sample may be and still be believed.
     *
     * A gap well outside this is not a slow step, it is a step this client
     * simply did not see, and averaging those in would drag the estimate
     * towards nonsense.
     */
    private static final long SAMPLE_SLACK_MS = 50000L;

    /** Enough to be steady, few enough to follow the server if it changes. */
    private static final int MAX_SAMPLES = 32;

    /** Below this the median is noisier than the value it would replace. */
    private static final int MIN_SAMPLES = 5;

    private static final Deque<Long> samples = new ArrayDeque<Long>();
    private static long periodMs = DEFAULT_PERIOD_MS;

    /** The server goes through all the signs in one go, and that takes it about twelve seconds. */
    static final long SWEEP_MS = 15000L;
    /** Longer ago than this the server may have been restarted since, and then the clock is as good. */
    private static final long FRESH_MS = 3L * 3600000L;
    /** When the signs of a block last stepped, by the first letter of the block. */
    private static final java.util.Map<Character, Long> steppedAt = new java.util.HashMap<Character, Long>();

    private static Character block(String celle) {
        return Character.valueOf(celle == null || celle.isEmpty() ? '?' : Character.toLowerCase(celle.charAt(0)));
    }

    /** A sign was seen to step. They all do in that block, so this is the rhythm of the ones nobody has watched too. */
    static void stepped(String celle, long now) {
        Long last = steppedAt.get(block(celle));
        if (last == null || now - last.longValue() > SWEEP_MS || now < last.longValue()) {
            steppedAt.put(block(celle), Long.valueOf(now));
            long phase = now % TWENTY_MS;
            if (apart(phase, PHASE_MS) <= CLOCK_MS) {
                phaseMs = PHASE_MS;
            } else if (apart(phase, oddMs) <= CLOCK_MS / 2L) {
                phaseMs = phase; // twice now: the computer's clock is off, or the server starts at another time
            }
            oddMs = phase;
        }
    }

    private static long apart(long a, long b) {
        long d = Math.abs(a - b) % TWENTY_MS;
        return Math.min(d, TWENTY_MS - d);
    }

    /** When the signs of this block last stepped, or 0 when that has not been seen lately. */
    static long seenStep(String celle, long now) {
        Long last = steppedAt.get(block(celle));
        if (last == null || now < last.longValue() || now - last.longValue() > FRESH_MS) {
            return 0L;
        }
        return last.longValue() + (now - last.longValue()) / periodMs * periodMs;
    }

    /** When they last stepped, by the clock on the wall. Right to within CLOCK_MS. */
    static long clockStep(long now) {
        return now - Math.floorMod(now - phaseMs, TWENTY_MS);
    }

    static long phaseMs() {
        return phaseMs;
    }

    static void loadPhase(long saved) {
        phaseMs = saved > 0L && saved < TWENTY_MS ? saved : PHASE_MS;
    }

    static void forgetSteps() {
        steppedAt.clear();
        phaseMs = oddMs = PHASE_MS;
    }

    private CelleGrid() {
    }

    /** The best current estimate of one step, in milliseconds. */
    public static long periodMs() {
        return periodMs;
    }

    public static int sampleCount() {
        return samples.size();
    }

    /** Restores what an earlier session learned. */
    public static synchronized void load(long savedPeriodMs) {
        if (isPlausible(savedPeriodMs) && savedPeriodMs != OLD_DEFAULT_MS) {
            periodMs = savedPeriodMs;
        }
    }

    private static boolean isPlausible(long ms) {
        return ms > 0 && Math.abs(ms - DEFAULT_PERIOD_MS) <= SAMPLE_SLACK_MS;
    }

    /**
     * Offers one witnessed step as a measurement.
     *
     * @param gapMs          wall clock between this step and the previous one
     * @param droppedSeconds how far the sign fell; only a single clean step counts
     * @return whether the estimate moved, which is only of interest to the log
     */
    public static synchronized boolean sample(long gapMs, long droppedSeconds) {
        // Exactly one step down. A bigger drop is a step that was missed while
        // out of range, and a rise is the owner buying more time.
        if (droppedSeconds != STEP_SECONDS) {
            return false;
        }
        if (!isPlausible(gapMs)) {
            return false;
        }

        samples.addLast(Long.valueOf(gapMs));
        while (samples.size() > MAX_SAMPLES) {
            samples.removeFirst();
        }
        if (samples.size() < MIN_SAMPLES) {
            return false;
        }

        List<Long> sorted = new ArrayList<Long>(samples);
        Collections.sort(sorted);
        long median = sorted.get(sorted.size() / 2).longValue();
        if (median == periodMs) {
            return false;
        }
        periodMs = median;
        return true;
    }

    /** How many whole steps are left when a sign reads this. */
    public static long stepsLeft(long remainingSeconds) {
        if (remainingSeconds <= 0L) {
            return 0L;
        }
        return remainingSeconds / STEP_SECONDS;
    }

    /**
     * How far out a prediction of this many steps could be.
     *
     * The per-step error is small and the count multiplies it, so a celle
     * twenty hours out is a much vaguer promise than one twenty minutes out.
     * The buyer uses this to start clicking earlier on the vague ones rather
     * than trusting them to the millisecond.
     */
    public static long uncertaintyMs(long remainingSeconds) {
        // Once the period has been measured here the spread between samples is
        // tens of milliseconds. Until then the figure is inherited from another
        // machine, so it deserves a good deal less trust.
        long perStep = samples.size() >= MIN_SAMPLES ? 40L : 250L;
        return Math.min(6000L, stepsLeft(remainingSeconds) * perStep);
    }
}
