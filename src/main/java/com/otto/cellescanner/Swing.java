package com.otto.cellescanner;

/**
 * How far the arm has come, when a theme makes it faster or slower. The game's
 * own swing goes on as always, and is what the mod and the server go by; this
 * only says what is drawn.
 */
final class Swing {

    /** The game's own takes six ticks. */
    private static final float USUAL = 300f;

    private boolean was;
    private int last;
    private long begun = Long.MIN_VALUE / 2;

    /**
     * @param swinging and what tick of it, as the game says
     * @param speed    1 for the usual
     * @return 0 to 1: how far it has come
     */
    float at(boolean swinging, int tick, float speed, long now) {
        boolean begins = swinging && (!was || tick < last);
        was = swinging;
        last = tick;
        float far = (now - begun) * speed / USUAL;
        if (begins && (far >= 0.5f || far < 0)) { // as the game: a new one begins no sooner than halfway
            begun = now;
            far = 0;
        }
        return far >= 0 && far < 1 ? far : 0f;
    }
}
