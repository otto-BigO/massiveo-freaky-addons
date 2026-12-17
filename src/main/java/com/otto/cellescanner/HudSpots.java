package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.List;

/**
 * Where each box on the screen was last drawn, so the mod's window can let
 * them be dragged straight from the game, with no editor in between. Each box
 * says where it is every frame it is drawn, and how to put it somewhere else.
 */
final class HudSpots {

    interface Mover {
        /** Put the box's top left corner here, in GUI pixels. */
        void to(int left, int top);
    }

    static final class Spot {
        final String name;
        int left, top, right, bottom;
        long seen;
        final Mover mover;

        Spot(String name, Mover mover) {
            this.name = name;
            this.mover = mover;
        }

        int w() {
            return right - left;
        }

        int h() {
            return bottom - top;
        }
    }

    /** A box not drawn for this long is gone: switched off, or nothing to say. */
    private static final long GONE_MS = 300;
    private static final List<Spot> SPOTS = new ArrayList<Spot>();

    private HudSpots() {
    }

    static synchronized void seen(String name, int left, int top, int right, int bottom, Mover mover) {
        Spot s = null;
        for (Spot o : SPOTS) {
            if (o.name.equals(name)) {
                s = o;
            }
        }
        if (s == null) {
            s = new Spot(name, mover);
            SPOTS.add(s);
        }
        s.left = left;
        s.top = top;
        s.right = Math.max(left + 4, right);
        s.bottom = Math.max(top + 4, bottom);
        s.seen = System.currentTimeMillis();
    }

    /** The box under (x, y), or null. */
    static synchronized Spot at(int x, int y) {
        long now = System.currentTimeMillis();
        for (int i = SPOTS.size() - 1; i >= 0; i--) {
            Spot s = SPOTS.get(i);
            if (now - s.seen < GONE_MS && x >= s.left && x < s.right && y >= s.top && y < s.bottom) {
                return s;
            }
        }
        return null;
    }
}
