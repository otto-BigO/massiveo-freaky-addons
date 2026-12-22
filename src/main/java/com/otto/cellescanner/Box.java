package com.otto.cellescanner;

/** A piece of the screen, in whole pixels. */
final class Box {

    final int x, y, w, h;

    Box(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    boolean has(int px, int py) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    @Override
    public String toString() {
        return x + "," + y + " " + w + "x" + h;
    }
}
