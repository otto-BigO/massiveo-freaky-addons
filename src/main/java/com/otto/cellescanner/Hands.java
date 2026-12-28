package com.otto.cellescanner;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Timing like that of a hand, in ticks. Not every number as likely as the
 * next: most are close to the usual one and a few are late, as people are more
 * often slow than quick. A tempo drifts slowly up and down underneath, so
 * several in a row are a little quick or a little slow together. And rarely
 * more than two alike in a row, so there is no beat.
 */
final class Hands {

    private final Random random;
    private final Map<String, int[]> last = new HashMap<String, int[]>();
    private double tempo = 1.0, clicking = 1.0;

    Hands(Random random) {
        this.random = random;
    }

    /** About this many ticks, never outside the two ends. */
    int pick(String what, double usual, int least, int most) {
        tempo = Math.max(0.75, Math.min(1.4, 1.0 + (tempo - 1.0) * 0.85 + random.nextGaussian() * 0.09));
        int[] was = last.get(what);
        if (was == null) {
            last.put(what, was = new int[] {-1, -1});
        }
        int n = least;
        for (int tries = 0; tries < 12; tries++) {
            n = (int) Math.round(usual * tempo * Math.exp(random.nextGaussian() * 0.45));
            n = Math.max(least, Math.min(most, n));
            if (n != was[0] || n != was[1]) {
                break;
            }
        }
        was[1] = was[0];
        was[0] = n;
        return n;
    }

    /**
     * How long until the next click, where 1 is the even beat. A finger is
     * never on it: each one is a little off, the speed wanders over a few
     * seconds, and now and then it catches. Over time it comes to 1.
     */
    double click() {
        clicking = Math.max(0.75, Math.min(1.3, 1.0 + (clicking - 1.0) * 0.96 + random.nextGaussian() * 0.035));
        double gap = clicking * Math.exp(random.nextGaussian() * 0.27) * 0.95;
        return Math.max(0.4, slips(0.025) ? gap + 1.0 : gap);
    }

    /** Now and then: a hand misses one. */
    boolean slips(double share) {
        return random.nextDouble() < share;
    }
}
