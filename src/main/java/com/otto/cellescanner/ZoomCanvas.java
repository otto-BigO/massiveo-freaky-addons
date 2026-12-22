package com.otto.cellescanner;

/** A piece of another canvas that is moved and made larger or smaller. Nothing is drawn outside it. */
final class ZoomCanvas implements HubCanvas {

    private final HubCanvas to;
    private final Box view;
    /** Added to everything, in the units of what is drawn. */
    final int dx, dy;
    final float k;

    ZoomCanvas(HubCanvas to, Box view, int dx, int dy, float k) {
        this.to = to;
        this.view = view;
        this.dx = dx;
        this.dy = dy;
        this.k = k;
    }

    void run(Runnable drawing) {
        to.clip(view.x, view.y, view.w, view.h);
        to.scaled(0, 0, k, drawing);
        to.unclip();
    }

    /** Where something in here is on the other canvas. */
    Box out(Box b) {
        int x = Math.round((b.x + dx) * k), y = Math.round((b.y + dy) * k);
        return new Box(x, y, Math.round((b.x + b.w + dx) * k) - x, Math.round((b.y + b.h + dy) * k) - y);
    }

    float inX(float x) {
        return x / k - dx;
    }

    float inY(float y) {
        return y / k - dy;
    }

    @Override
    public void rect(int x, int y, int w, int h, int argb) {
        to.rect(x + dx, y + dy, w, h, argb);
    }

    @Override
    public void image(Img i, float fromX, float fromY, float fromW, float fromH, int x, int y, int w, int h, int argb) {
        to.image(i, fromX, fromY, fromW, fromH, x + dx, y + dy, w, h, argb);
    }

    @Override
    public void text(String s, int x, int y, int argb) {
        to.text(s, x + dx, y + dy, argb);
    }

    @Override
    public void shadow(String s, int x, int y, int argb) {
        to.shadow(s, x + dx, y + dy, argb);
    }

    @Override
    public int textWidth(String s) {
        return to.textWidth(s);
    }

    @Override
    public void scaled(float x, float y, float times, Runnable drawing) {
        to.scaled(x + dx, y + dy, times, drawing);
    }

    @Override
    public void turned(float x, float y, float degrees, Runnable drawing) {
        to.turned(x + dx, y + dy, degrees, drawing);
    }

    @Override
    public void fade(float f) {
        to.fade(f);
    }

    @Override
    public void clip(int x, int y, int w, int h) {
        Box b = out(new Box(x, y, w, h));
        int x0 = Math.max(view.x, b.x), y0 = Math.max(view.y, b.y);
        to.clip(x0, y0, Math.max(0, Math.min(view.x + view.w, b.x + b.w) - x0), Math.max(0, Math.min(view.y + view.h, b.y + b.h) - y0));
    }

    @Override
    public void unclip() {
        to.clip(view.x, view.y, view.w, view.h);
    }

    /** Only measures. */
    static final class Mute implements HubCanvas {
        private final HubCanvas letters;

        Mute(HubCanvas letters) {
            this.letters = letters;
        }

        public void rect(int x, int y, int w, int h, int argb) { }

        public void image(Img i, float fromX, float fromY, float fromW, float fromH, int x, int y, int w, int h, int argb) { }

        public void text(String s, int x, int y, int argb) { }

        public void shadow(String s, int x, int y, int argb) { }

        public int textWidth(String s) {
            return letters.textWidth(s);
        }

        public void scaled(float x, float y, float k, Runnable drawing) {
            drawing.run();
        }

        public void turned(float x, float y, float degrees, Runnable drawing) {
            drawing.run();
        }

        public void fade(float k) { }

        public void clip(int x, int y, int w, int h) { }

        public void unclip() { }
    }
}
