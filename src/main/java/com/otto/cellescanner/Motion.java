package com.otto.cellescanner;

import java.util.HashMap;
import java.util.Map;

/**
 * The small movements in the window. Each thing that moves has a key and a
 * place to be; what was not on screen in the last frame goes straight there,
 * so nothing slides in from where it stood an hour ago.
 */
final class Motion {

    private static final class Moving {
        float at;
        long drawn;
    }

    private static final class Kick {
        long at;
        int way;
    }

    private static final float KICK_MS = 140f;

    private final Map<Object, Moving> moving = new HashMap<Object, Moving>();
    private final Map<Object, Kick> kicks = new HashMap<Object, Kick>();
    private long now, before;
    private boolean on = true;

    void frame(long time, boolean on) {
        before = now;
        now = time;
        this.on = on;
        if (moving.size() > 400) {
            moving.clear();
        }
    }

    /** Where this is drawn now, on its way to where it belongs. @param ms about how long the way feels */
    float to(Object key, float target, float ms) {
        Moving m = moving.get(key);
        if (m == null) {
            m = new Moving();
            m.drawn = -1;
            moving.put(key, m);
        }
        if (!on || m.drawn != before && m.drawn != now) {
            m.at = target;
        } else if (m.drawn != now) {
            m.at += (target - m.at) * (1f - (float) Math.exp(-Math.min(100, now - before) * 3f / ms));
            if (Math.abs(target - m.at) < 0.02f) {
                m.at = target;
            }
        }
        m.drawn = now;
        return m.at;
    }

    float to(Object key, boolean yes, float ms) {
        return to(key, yes ? 1f : 0f, ms);
    }

    /** This was just clicked. @param way which way it goes: 1 or -1 */
    void kick(Object key, int way) {
        Kick k = kicks.get(key);
        if (k == null) {
            k = new Kick();
            kicks.put(key, k);
        }
        k.at = now;
        k.way = way;
    }

    /** From 1, or -1, right after the click to 0 when it is over. */
    float kicked(Object key) {
        Kick k = kicks.get(key);
        if (!on || k == null || now - k.at >= KICK_MS) {
            return 0f;
        }
        return k.way * (1f - EaseUtils.easeOutCubic(Math.max(0f, (now - k.at) / KICK_MS)));
    }

    /** How far in something that began then is, from 0 to 1. */
    float since(long start, float ms) {
        return on ? EaseUtils.easeOutCubic(Math.max(0f, Math.min(1f, (now - start) / ms))) : 1f;
    }
}
