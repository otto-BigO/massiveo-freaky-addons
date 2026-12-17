package com.otto.cellescanner;

/** What the window is drawn on: the game, or a picture file (HubPreview), so it can be looked at without starting the game. */
interface HubCanvas {

    void rect(int x, int y, int w, int h, int argb);

    void text(String s, int x, int y, int argb);

    int textWidth(String s);

    /** Whatever is drawn in here comes out turned this many degrees round a point. */
    void turned(float x, float y, float degrees, Runnable drawing);

    /** Everything after this is this much there, from 0 to 1. */
    void fade(float k);

    /** Nothing is drawn outside this until {@link #unclip()}. */
    void clip(int x, int y, int w, int h);

    void unclip();
}
