package com.otto.cellescanner;

import java.util.Map;

/**
 * Says so when one of the player's own celler is about to run out: a day before
 * and three hours before, so there is time to pay. The alarms that count down
 * the last two minutes are for buying a celle, and are far too late for this.
 *
 * What was said is kept in the config, so a restart does not say it again, and
 * it is forgotten when the owner pays, so the next time is said too.
 */
final class MyCelleWatch {

    static final long HOUR = 3600000L;
    private static int ticks;

    private MyCelleWatch() {
    }

    static void tick() {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (++ticks < 100 || cfg == null || !cfg.myCelleWarn || Edition.LITE) {
            return;
        }
        ticks = 0;
        long now = System.currentTimeMillis();
        String before = cfg.myCelleWarned.toString();
        for (String id : cfg.myCelleIds) {
            Celle c = CelleScanner.lookup(id, now);
            if (c == null) {
                continue;
            }
            String said = check(id, c.soonest() - now, cfg.myCelleWarned);
            if (said != null) {
                Toasts.warn(id, "Løber ud om " + said, "Husk at betale.");
                MassiveOsFreakyAddons.playAlert(1.0F, 0.8F);
            }
        }
        if (!before.equals(cfg.myCelleWarned.toString())) {
            cfg.save();
        }
    }

    /**
     * What to say about a celle with this long left, or null.
     *
     * @param warned how far it has been said for each celle: 1 a day before, 2 three hours before
     */
    static String check(String id, long leftMs, Map<String, Integer> warned) {
        String key = id.toLowerCase();
        Integer was = warned.get(key);
        int before = was == null ? 0 : was.intValue();
        if (leftMs > 25L * HOUR) {
            warned.remove(key); // paid for, so next time is said again
            return null;
        }
        if (leftMs > 4L * HOUR && before > 1) {
            before = 1;
            warned.put(key, Integer.valueOf(1));
        }
        int now = leftMs <= 0L ? before : leftMs <= 3L * HOUR ? 2 : leftMs <= 24L * HOUR ? 1 : 0;
        if (now <= before) {
            return null;
        }
        warned.put(key, Integer.valueOf(now));
        return left(leftMs);
    }

    static String left(long ms) {
        long minutes = ms / 60000L;
        return minutes >= 300L ? "~" + Math.round(ms / (double) HOUR) + "h" : "~" + minutes / 60L + "h " + minutes % 60L + "m";
    }
}
