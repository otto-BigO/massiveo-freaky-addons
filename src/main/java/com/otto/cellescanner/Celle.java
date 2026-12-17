package com.otto.cellescanner;

import net.minecraft.util.BlockPos;

/**
 * A celle (prison cell), as its sign said last time it was in sight, and what
 * can be worked out from that.
 *
 * The sign does not count seconds. It drops in steps of twenty minutes, and all
 * the signs of a block step together. So a time is kept as how much was left when
 * a step began (the anchor), never as a running clock.
 *
 * With a day or more left the sign leaves the minutes out: "9d 14t" is 9 days and
 * 14 hours, and 0, 20 or 40 minutes. So what is left is kept as a lowest and a
 * highest, and everything that is seen can only bring the two closer: steps
 * that go by without the sign changing, the hour changing, and what the server
 * answers when the sign is clicked. When something is seen that cannot be, the
 * celle was bought or paid for, and it starts over.
 */
public class Celle {

    /** Not read for this long and the sign is out of sight. A scan is at most a second. */
    static final long IN_SIGHT_MS = 2500L;
    /** A step this late was not late: what it was counted from is wrong. */
    static final long LATE_MS = 60000L;
    static final long DAY = 86400L;
    /** What the sign may leave out when it says a day or more. */
    private static final long HIDDEN = 2400L;
    /** A free celle out of sight is somebody's soon enough. */
    static final long FREE_UNSEEN_MS = 120000L;
    /** Longer than this and counting steps is no longer sure to land on the right one. */
    private static final long COUNTED_MS = 24L * 3600000L;
    /** The server may have started again since, a minute earlier or later than the day before. */
    private static final long RESTART_MS = 3L * 3600000L;

    public final BlockPos position;
    public CelleStatus status;
    public String celleId;
    public String owner;          // only set when status == SOLGT
    public long remainingSeconds; // as it stands on the sign
    public long lastSeen;         // System.currentTimeMillis() of the last scan that saw this sign
    /** When the step the sign is in began. 0 when it has never been read. */
    public long valueUpdatedAt;
    /** Whether valueUpdatedAt was seen to happen, to the second. */
    public boolean timerConfirmed;
    /** Seconds left when that step began: at least, and at most. The same when it is known. */
    long least, most;
    /** How far off valueUpdatedAt can be. */
    long offMs;
    /** The last step that was seen, what was left after it, and how long a step took since the one before, or 0. */
    private long sawAt, sawLeft;
    long stepMs;

    public long lastAlertSeconds = -1L; // the last second the countdown said out loud
    public boolean alert120Fired;
    public boolean alert60Fired;
    public boolean alert30Fired;
    /** Said to be free soon, with the others on the list. */
    boolean toldSoon;

    /** When this celle was last seen flip to TIL_SALG. Timing measurement only. */
    public long freeSince;

    public Celle(BlockPos position) {
        this.position = position;
    }

    /**
     * The sign says this much now.
     *
     * @param watched whether the sign was in sight right up to now, so a change is seen as it happens
     * @param wasFree whether it was for sale until now
     * @param lateMs  how long to wait for a step that is due before giving up on the anchor
     * @return true when the number on the sign just changed, and that was seen
     */
    boolean read(long sign, boolean watched, boolean wasFree, long now, long lateMs) {
        long before = remainingSeconds;
        boolean changed = watched && valueUpdatedAt > 0L && before != sign;
        remainingSeconds = sign;
        stepMs = 0L;
        if (changed && (before - sign == CelleGrid.STEP_SECONDS && before <= DAY
                || before - sign == 3600L && sign >= DAY)) {
            stepped(sign >= DAY ? sign + HIDDEN : sign, now);
            return true;
        }
        long hidden = sign >= DAY ? HIDDEN : 0L, wait = watched ? lateMs : CelleGrid.SWEEP_MS;
        listen(now);
        if (changed) {
            paid(sign, hidden, wasFree, now, wait);
            return true;
        }
        take(sign, sign + hidden, now, wait);
        return false;
    }

    /** The server says in the chat what is left, with the minutes. It moves in the same steps as the sign. */
    void told(long left, long now) {
        listen(now);
        if (!take(left, left, now, CelleGrid.SWEEP_MS) && !inSight(now)) {
            remainingSeconds = left >= DAY ? left - left % 3600L : left;
        }
    }

    /** The step itself, seen as it happened. */
    private void stepped(long left, long now) {
        long steps = (sawLeft - left) / CelleGrid.STEP_SECONDS;
        if (sawAt > 0L && steps > 0L && now - sawAt < RESTART_MS) {
            stepMs = (now - sawAt) / steps;
        }
        sawAt = now;
        sawLeft = left;
        least = most = left;
        valueUpdatedAt = now;
        timerConfirmed = true;
        offMs = 0L;
        CelleGrid.stepped(celleId, now);
    }

    /** The other signs in the block have been seen to step, which is better than the clock on the wall. */
    private void listen(long now) {
        long others = CelleGrid.seenStep(celleId, now);
        if (others > 0L && !timerConfirmed && offMs > CelleGrid.SWEEP_MS && now >= valueUpdatedAt) {
            long steps = Math.round((others - valueUpdatedAt) / (double) CelleGrid.periodMs());
            if (Math.abs(others - steps * CelleGrid.periodMs() - valueUpdatedAt) <= offMs + CelleGrid.SWEEP_MS) {
                valueUpdatedAt = others - steps * CelleGrid.periodMs();
                offMs = CelleGrid.SWEEP_MS;
            }
        }
    }

    /** Somebody bought time, or the celle. The step it is in is the same as before. */
    private void paid(long sign, long hidden, boolean wasFree, long now, long wait) {
        sawAt = 0L;
        long left = least == most ? least : -1L;
        if (valueUpdatedAt <= 0L || now < valueUpdatedAt || now - valueUpdatedAt > COUNTED_MS) {
            start(now);
        }
        long first = first(now, wait), last = last(now);
        least = sign + first * CelleGrid.STEP_SECONDS;
        most = sign + hidden + last * CelleGrid.STEP_SECONDS;
        if (wasFree && sign % DAY == 0L) {
            most -= hidden; // bought just now, for whole days
        } else if (!wasFree && left >= 0L) {
            // Time is sold by the day, and the minutes are the same after it.
            for (long t = least; t <= most; t += CelleGrid.STEP_SECONDS) {
                if (t > left && (t - left) % DAY == 0L) {
                    least = most = t;
                    break;
                }
            }
        }
        least = Math.max(0L, least);
        roll(first, now);
    }

    private void start(long now) {
        long others = CelleGrid.seenStep(celleId, now);
        valueUpdatedAt = others > 0L ? others : CelleGrid.clockStep(now);
        offMs = others > 0L ? CelleGrid.SWEEP_MS : CelleGrid.CLOCK_MS;
        timerConfirmed = false;
        sawAt = 0L;
        least = 0L;
        most = Long.MAX_VALUE / 4L;
    }

    /** The fewest steps there can have been since the anchor: a step that is due may not have come yet. */
    private long first(long now, long wait) {
        long since = now - valueUpdatedAt, steps = since / CelleGrid.periodMs();
        boolean due = since - steps * CelleGrid.periodMs() < wait + offMs;
        return due && !(steps == 0L && timerConfirmed) ? steps - 1L : steps;
    }

    /** And the most: the next one may have come early. */
    private long last(long now) {
        long since = now - valueUpdatedAt, steps = since / CelleGrid.periodMs();
        return (steps + 1L) * CelleGrid.periodMs() - since < offMs ? steps + 1L : steps;
    }

    /**
     * There is between these two left now.
     *
     * @return false when that does not go with what was known, which is then forgotten
     */
    private boolean take(long low, long high, long now, long wait) {
        boolean fits = valueUpdatedAt > 0L && now >= valueUpdatedAt && now - valueUpdatedAt <= COUNTED_MS
                && narrow(low, high, now, wait);
        if (!fits) {
            start(now);
            narrow(low, high, now, CelleGrid.SWEEP_MS);
        }
        return fits;
    }

    private boolean narrow(long low, long high, long now, long wait) {
        long first = first(now, wait);
        long a = Math.max(least, low + first * CelleGrid.STEP_SECONDS);
        long b = Math.min(most, high + last(now) * CelleGrid.STEP_SECONDS);
        if (a > b) {
            return false;
        }
        least = a;
        most = b;
        roll(first, now);
        return true;
    }

    /** Moves the anchor up to the step it is in now. */
    private void roll(long steps, long now) {
        if (steps <= 0L) {
            return;
        }
        if (now - valueUpdatedAt > RESTART_MS) {
            timerConfirmed = false;
            offMs = Math.max(offMs, CelleGrid.CLOCK_MS);
        }
        valueUpdatedAt += steps * CelleGrid.periodMs();
        least = Math.max(0L, least - steps * CelleGrid.STEP_SECONDS);
        most -= steps * CelleGrid.STEP_SECONDS;
    }

    /** As it was written down last time. Older files only have what the sign said. */
    void restore(CellePositions.Entry e) {
        celleId = e.displayId;
        owner = e.owner;
        status = e.free ? CelleStatus.TIL_SALG : CelleStatus.SOLGT;
        lastSeen = e.lastSeen;
        remainingSeconds = e.remainingSeconds;
        if (e.most > 0L) {
            valueUpdatedAt = e.valueUpdatedAt;
            timerConfirmed = e.timerConfirmed;
            least = e.least;
            most = e.most;
            offMs = e.offMs;
        } else if (!e.free && e.lastSeen > 0L) {
            take(remainingSeconds, remainingSeconds + (remainingSeconds >= DAY ? HIDDEN : 0L), e.lastSeen, CelleGrid.SWEEP_MS);
        }
    }

    /** Whether the minutes are known. */
    boolean toTheMinute() {
        return valueUpdatedAt > 0L && least == most;
    }

    public boolean inSight(long now) {
        return now - lastSeen <= IN_SIGHT_MS;
    }

    /** When it comes free, by what the sign said. */
    long freeAt() {
        return freeAt(least / 2L + most / 2L);
    }

    long soonest() {
        return freeAt(least);
    }

    long latest() {
        return freeAt(most);
    }

    private long freeAt(long left) {
        return status == CelleStatus.TIL_SALG ? 0L : valueUpdatedAt + left * CelleGrid.periodMs() / CelleGrid.STEP_SECONDS;
    }

    /**
     * Whether what is known can still be true. Out of sight, a celle that has run
     * out is either bought again or for sale, and nobody here knows which.
     */
    boolean known(long now) {
        if (inSight(now)) {
            return true;
        }
        return status == CelleStatus.TIL_SALG ? now - lastSeen <= FREE_UNSEEN_MS : latest() + offMs > now;
    }

    /** What is left, counted down to now. Never negative. */
    public long liveRemainingSeconds() {
        if (status == CelleStatus.TIL_SALG) {
            return 0L;
        }
        if (valueUpdatedAt <= 0L) {
            return Math.max(0L, remainingSeconds);
        }
        return Math.max(0L, freeAt() - System.currentTimeMillis()) / 1000L;
    }

    public double liveRemainingHours() {
        return liveRemainingSeconds() / 3600.0;
    }
}
