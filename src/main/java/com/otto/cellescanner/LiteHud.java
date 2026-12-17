package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

import java.util.List;

/**
 * The Lite edition's drawing on the game screen itself, outside its window:
 * the list of celler, and the screen for dragging that list somewhere else.
 * The same paper, pen and dots as the window, so the two belong together.
 */
final class LiteHud {

    private static final LiteGl CANVAS = new LiteGl();

    private LiteHud() {
    }

    /**
     * The list of celler that are coming up: a slip of paper with a strip of
     * the window's glass along its top. Laid out by CelleHud, which knows what
     * goes in it; this only draws it.
     */
    static void list(FontRenderer font, int x, int y, int w, int h, List<String> names, List<String> times,
            String finder, int lineHeight) {
        int frame = LiteSketch.frame(Minecraft.getSystemTime());
        LiteGl c = CANVAS;
        c.begin(font);
        c.rect(x + 3, y + 3, w, h, LiteCanvas.INK, LiteCanvas.HALF);
        c.rect(x, y, w, h, LiteCanvas.PAPER, LiteCanvas.SOLID);
        c.rect(x + 1, y + 1, w - 2, lineHeight + 4, LiteCanvas.BLUE, LiteCanvas.QUARTER);
        LiteSketch.box(c, x, y, w, h, LiteCanvas.INK, 900, frame);

        int dx = x + 4, dy = y + 4;
        LiteSketch.plate(c, "Celle Scanner", dx, dy, LiteCanvas.INK);
        dy += lineHeight + 2;
        c.text("KOMMER SNART", dx, dy, LiteCanvas.RED, 1);
        dy += lineHeight;
        if (names.isEmpty()) {
            c.text("(ingen lige nu)", dx, dy, LiteCanvas.INK, 1);
            dy += lineHeight;
        }
        for (int i = 0; i < names.size(); i++) {
            c.text(names.get(i), dx, dy, LiteCanvas.INK, 1);
            dy += lineHeight;
            c.text(times.get(i), dx, dy, LiteCanvas.BLUE, 1);
            dy += lineHeight;
        }
        if (finder != null) {
            c.text(finder, dx, dy, LiteCanvas.RED, 1);
        }
        c.end();
    }

    /** What the screen for moving the list says, and the two lines it snaps to while it is being dragged. */
    static void mover(FontRenderer font, int width, int height, boolean dragging, boolean snapX, boolean snapY) {
        int frame = LiteSketch.frame(Minecraft.getSystemTime());
        LiteGl c = CANVAS;
        c.begin(font);
        if (dragging) {
            LiteSketch.line(c, width / 2, 0, width / 2, height, snapX ? LiteCanvas.RED : LiteCanvas.BLUE, 910, frame);
            LiteSketch.line(c, 0, height / 2, width, height / 2, snapY ? LiteCanvas.RED : LiteCanvas.BLUE, 911, frame);
        }
        String text = "Træk listen med musen. Esc gemmer.";
        int tw = c.textWidth(text), tx = (width - tw) / 2, ty = 12;
        c.rect(tx - 4, ty - 2, tw + 12, 16, LiteCanvas.INK, LiteCanvas.HALF);
        c.rect(tx - 7, ty - 5, tw + 14, 17, LiteCanvas.PAPER, LiteCanvas.SOLID);
        LiteSketch.box(c, tx - 7, ty - 5, tw + 14, 17, LiteCanvas.INK, 920, frame);
        c.text(text, tx, ty, LiteCanvas.INK, 1);
        c.end();
    }
}
