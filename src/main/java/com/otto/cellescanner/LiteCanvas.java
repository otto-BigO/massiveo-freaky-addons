package com.otto.cellescanner;

/**
 * What the Lite window draws on. Everything it draws is one of four things,
 * in the four colours a Flipnote has: a block of pixels, a block of pixels
 * in a dither pattern, a triangle, or a line of text. The game draws them
 * with OpenGL (GuiLite); the preview in src/test draws the same calls into a
 * picture, which is how the look was worked out without starting the game.
 *
 * Coordinates are GUI pixels, the same ones the game's font is drawn in, so a
 * pen stroke one unit wide is exactly as thick as a letter's stroke.
 */
public interface LiteCanvas {

    // The Flipnote palette: paper, and the three pens.
    int PAPER = 0xFDFCF5;
    int INK = 0x16151C;
    int BLUE = 0x0A39FF;
    int RED = 0xFF2A2A;

    // How much of a patch the pen covers. Shades are made the way a Flipnote
    // makes them, by dotting, since there is no grey to reach for.
    int QUARTER = 1;
    int HALF = 2;
    int MOST = 3;
    int SOLID = 4;

    void rect(int x, int y, int w, int h, int rgb, int tone);

    void tri(float ax, float ay, float bx, float by, float cx, float cy, int rgb, int tone);

    void text(String s, int x, int y, int rgb, int scale);

    int textWidth(String s);
}
