package com.otto.cellescanner;

import com.google.gson.Gson;
import net.minecraft.util.MathHelper;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Random;

/**
 * Shared human motion model, built from Otto's own mining recording (see
 * tools/humanize/). The recording is distilled into src/main/resources/humanize/
 * episodes.json by tools/humanize/episodes.py.
 *
 * What it drives when "Menneskelig bevægelse" (config.autoMineHumanized) is on:
 * - yaw turns: a turn to a new aim is executed with the speed profile of one of
 *   his real turn episodes, scaled to the angle needed, never over his max step
 * - W, A and D key runs: held in bursts the same lengths as his
 * - sneak: long runs in the mine, dropped on ladders and travel legs
 *
 * The standard model is untouched when the setting is off.
 */
public final class HumanModel {

    /** Max yaw change in one tick, just under the largest step in the recording. */
    private static final float MAX_STEP = 58.5f;
    /** Turn episodes run quicker than the raw take: ours are shorter, and this lands on his speeds. */
    private static final float TURN_SPEED = 2f;
    /** Yaw error smaller than this is left alone (no jittering on a settled aim). */
    private static final float TURN_DEADBAND = 0.9f;
    /** With the block in hand still in the crosshair he lets it drift this far, then turns once. */
    private static final float DIG_DEADBAND = 6f;

    private static final Random rng = new Random();

    private static boolean triedLoad;
    private static boolean loaded;

    private static float[][] episodes;
    private static float[] episodeTotals;

    private static int[] wRuns, wGaps, aRuns, dRuns;

    private static float[] activeEpisode;
    private static float activeScale;
    private static float activeSign;
    private static int activePos;
    private static float activeRemaining;
    /** One in a while a long turn is broken by a short breath, like his. */
    private static boolean splitUsed;
    private static boolean splitThis;
    private static int pauseTicks;

    private static Rhythm wRhythm;
    private static Rhythm aRhythm;
    private static Rhythm dRhythm;
    /** Sneaking is a mood of his: minutes with, minutes without. Kept through trips and layers. */
    private static int[] sneakRuns, sneakGaps;
    private static boolean sneaking;
    private static int sneakLeft;

    /** Shape of the JSON written by tools/humanize/episodes.py. */
    private static final class Data {
        float[][] yawEpisodes;
        int[] wRuns;
        int[] wGaps;
        int[] aRuns;
        int[] dRuns;
        int[] sneakRuns;
        int[] sneakGaps;
    }

    private HumanModel() {
    }

    /** True when the humanized model is selected and its data loaded. */
    public static boolean isHumanized() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        return c != null && c.autoMineHumanized && !c.autoMineCrazy && ensureLoaded();
    }

    private static synchronized boolean ensureLoaded() {
        if (triedLoad) {
            return loaded;
        }
        triedLoad = true;
        try {
            InputStream in = HumanModel.class.getResourceAsStream("/humanize/episodes.json");
            if (in == null) {
                System.err.println("[CelleScanner] HumanModel: /humanize/episodes.json not found");
                return false;
            }
            Data d;
            try (InputStreamReader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                d = new Gson().fromJson(r, Data.class);
            }
            if (d == null || d.yawEpisodes == null || d.yawEpisodes.length == 0) {
                System.err.println("[CelleScanner] HumanModel: episodes.json is empty");
                return false;
            }
            episodes = d.yawEpisodes;
            episodeTotals = new float[episodes.length];
            for (int i = 0; i < episodes.length; i++) {
                float total = 0f;
                for (float step : episodes[i]) {
                    total += step;
                }
                episodeTotals[i] = Math.max(total, 0.01f);
            }
            wRuns = d.wRuns;
            wGaps = d.wGaps;
            aRuns = d.aRuns;
            dRuns = d.dRuns;
            wRhythm = new Rhythm(wRuns, wGaps, 12, 0, 0);
            aRhythm = new Rhythm(aRuns, null, 0, 2, 7);
            dRhythm = new Rhythm(dRuns, null, 0, 2, 7);
            sneakRuns = d.sneakRuns;
            sneakGaps = d.sneakGaps;
            loaded = true;
            return true;
        } catch (Exception e) {
            System.err.println("[CelleScanner] HumanModel: failed to load episodes: " + e);
            return false;
        }
    }

    /** Fix the random stream (for repeatable practice runs). */
    public static void seed(long s) {
        rng.setSeed(s);
    }

    /** Forget the running state (when Auto Mine stops or the world changes). */
    public static void reset() {
        activeEpisode = null;
        activePos = 0;
        activeScale = 1f;
        activeSign = 1f;
        activeRemaining = 0f;
        splitUsed = false;
        splitThis = false;
        pauseTicks = 0;
        if (wRhythm != null) {
            wRhythm.reset();
            aRhythm.reset();
            dRhythm.reset();
            sneakLeft = 0;
        }
    }

    /**
     * Yaw change for this tick toward targetYaw (signed degrees to add to the
     * player's rotationYaw). Sampled turn episodes, clamped so it never overshoots
     * and never steps more than MAX_STEP in one tick.
     *
     * @param digging the crosshair is on the block being dug, so there is no hurry
     */
    public static float yawStep(float currentYaw, float targetYaw, boolean digging) {
        if (!ensureLoaded()) {
            return 0f;
        }
        float diff = MathHelper.wrapAngleTo180_float(targetYaw - currentYaw);
        float remaining = Math.abs(diff);
        if (remaining <= (digging && activeEpisode == null ? DIG_DEADBAND : TURN_DEADBAND)) {
            activeEpisode = null;
            splitUsed = false;
            splitThis = false;
            pauseTicks = 0;
            return 0f;
        }
        if (pauseTicks > 0) {
            pauseTicks--;
            return 0f;
        }
        float sign = diff > 0f ? 1f : -1f;
        if (activeEpisode != null && sign != activeSign) {
            activeEpisode = null; // target moved to the other side: start fresh
            splitUsed = false;
        }
        if (activeEpisode == null || activePos >= activeEpisode.length || activeRemaining <= 0.01f) {
            activeEpisode = null;
            startEpisodeFor(remaining, sign, TURN_SPEED);
        }
        if (activeEpisode == null || activePos >= activeEpisode.length) {
            return 0f;
        }
        float step = activeEpisode[activePos++] * activeScale;
        if (step > MAX_STEP) {
            step = MAX_STEP;
        }
        if (step > remaining) {
            step = remaining;
        }
        if (step > activeRemaining) {
            step = activeRemaining;
        }
        activeRemaining -= step;
        if (activePos >= activeEpisode.length || activeRemaining <= 0.01f) {
            activeEpisode = null;
            if (splitThis) {
                splitThis = false;
                pauseTicks = 1;
            }
        }
        return sign * step;
    }

    private static void startEpisode(float remaining, float sign, float speed) {
        if (episodes == null || episodes.length == 0) {
            return;
        }
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        int candidates = Math.min(8, episodes.length);
        for (int k = 0; k < candidates; k++) {
            int i = rng.nextInt(episodes.length);
            float score = Math.abs((float) Math.log(episodeTotals[i] / remaining));
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        activeEpisode = episodes[best];
        activeScale = speed * remaining / episodeTotals[best];
        activeSign = sign;
        activePos = 0;
    }

    private static void startEpisodeFor(float remaining, float sign, float speed) {
        float segment = remaining;
        splitThis = false;
        if (!splitUsed && remaining > 15f && rng.nextFloat() < 0.1f) {
            // A long turn gets a short first part and then a one tick breath; the
            // rest follows as his usual turn. Split episodes look like his, and it
            // keeps the first part from swallowing every small correction.
            segment = remaining * (0.15f + rng.nextFloat() * 0.10f);
            splitUsed = true;
            splitThis = true;
        }
        startEpisode(segment, sign, speed);
        activeRemaining = segment;
    }

    /** A bounded direct turn for ladders and jumps: at most limit degrees this tick. */
    public static float snapStep(float currentYaw, float targetYaw, float limit) {
        float diff = MathHelper.wrapAngleTo180_float(targetYaw - currentYaw);
        if (limit < 0f) {
            limit = 0f;
        }
        if (diff > limit) {
            return limit;
        }
        if (diff < -limit) {
            return -limit;
        }
        return diff;
    }

    /** The most yaw the model itself moves in one tick. */
    public static float maxStep() {
        return MAX_STEP;
    }

    /** Forward key for this tick: sampled W run lengths when wanted. */
    public static boolean wTick(boolean wanted) {
        if (!ensureLoaded()) {
            return wanted;
        }
        return wRhythm.tick(wanted);
    }

    /** Sneak key for this tick: as long at a time, and as seldom, as his. */
    public static boolean sneakTick(boolean wanted) {
        if (!ensureLoaded()) {
            return wanted;
        }
        if (!wanted || sneakRuns == null || sneakRuns.length == 0 || sneakGaps == null || sneakGaps.length == 0) {
            return false;
        }
        if (sneakLeft <= 0) {
            if (sneakLeft < 0) {
                sneaking = !sneaking;
            } else {
                // The first one: as likely sneaking as he is at any moment.
                long on = 0, all = 0;
                for (int v : sneakRuns) {
                    on += v;
                    all += v;
                }
                for (int v : sneakGaps) {
                    all += v;
                }
                sneaking = rng.nextInt((int) all) < on;
            }
            int[] from = sneaking ? sneakRuns : sneakGaps;
            sneakLeft = Math.max(1, from[rng.nextInt(from.length)]);
        }
        if (--sneakLeft == 0) {
            sneakLeft = -1;
        }
        return sneaking;
    }

    /**
     * Strafe key for this tick. side -1 = left (A), +1 = right (D), 0 = none.
     * The run length is drawn from A or D runs in the recording.
     */
    public static boolean strafeTick(int side, boolean wanted) {
        if (!ensureLoaded()) {
            return false;
        }
        if (!wanted || side == 0) {
            aRhythm.reset();
            dRhythm.reset();
            return false;
        }
        if (side < 0) {
            dRhythm.reset();
            return aRhythm.tick(true);
        }
        aRhythm.reset();
        return dRhythm.tick(true);
    }

    /** A key held on/off cycle sampled from the recording's run lengths. */
    private static final class Rhythm {
        private final int[] runs;
        private final int[] gaps;
        private final int gapCap;
        private final int gapLo, gapHi;
        private int runPos, gapPos;
        private boolean on;
        private int left;

        Rhythm(int[] runs, int[] gaps, int gapCap, int gapLo, int gapHi) {
            this.runs = balanced(runs);
            this.gaps = balanced(gaps);
            this.gapCap = gapCap;
            this.gapLo = gapLo;
            this.gapHi = gapHi;
            this.runPos = this.runs.length > 0 ? rng.nextInt(this.runs.length) : 0;
            this.gapPos = this.gaps.length > 0 ? rng.nextInt(this.gaps.length) : 0;
        }

        /** Sorted run lengths visited in even steps, so a short sample still has his spread. */
        private static int[] balanced(int[] vals) {
            if (vals == null || vals.length == 0) {
                return new int[0];
            }
            int[] sorted = vals.clone();
            java.util.Arrays.sort(sorted);
            int n = sorted.length;
            int step = Math.max(1, n / 6);
            while (gcd(step, n) != 1) {
                step++;
            }
            int offset = rng.nextInt(n);
            int[] deck = new int[n];
            for (int k = 0; k < n; k++) {
                deck[k] = sorted[(offset + k * step) % n];
            }
            return deck;
        }

        private static int gcd(int a, int b) {
            while (b != 0) {
                int t = a % b;
                a = b;
                b = t;
            }
            return a;
        }

        void reset() {
            on = false;
            left = 0;
        }

        boolean tick(boolean wanted) {
            if (!wanted) {
                return false; // the run goes on where it was: cut short every time, only the gaps were his
            }
            if (left <= 0) {
                if (on) {
                    on = false;
                    left = nextGap();
                } else {
                    on = true;
                    left = nextRun();
                }
            }
            left--;
            return on;
        }

        private int nextRun() {
            if (runs.length == 0) {
                return 8;
            }
            int v = runs[runPos];
            runPos = (runPos + 1) % runs.length;
            return Math.max(1, v);
        }

        private int nextGap() {
            if (gaps.length > 0) {
                for (int i = 0; i < 6; i++) {
                    int g = gaps[gapPos];
                    gapPos = (gapPos + 1) % gaps.length;
                    if (g <= gapCap) {
                        return Math.max(1, g);
                    }
                }
                return 8;
            }
            return gapLo + rng.nextInt(gapHi - gapLo + 1);
        }
    }
}
