package com.otto.cellescanner;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.EnumChatFormatting;

/**
 * The look of every screen and HUD box in the full mod: flat, dark, and one
 * quiet colour that is only used for what is switched on.
 */
public final class Style {

    /** The colours there are to choose from, and what they are called. */
    public static final int[] PRESETS = {0x7F9CC0, 0x86AD90, 0xC6A36E, 0xB98A9C};
    public static final String[] PRESET_NAMES = {"Skifer", "Salvie", "Rav", "Rosa"};

    private Style() {
    }

    /** The nearest thing to this that can be chosen: itself if it is a preset, otherwise the first. */
    static int preset(int colour) {
        for (int p : PRESETS) {
            if (p == colour) {
                return p;
            }
        }
        return PRESETS[0];
    }

    /** Which of the ready-made ones it is, or -1 for a colour of somebody's own. */
    static int presetIndex(int colour) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] == (colour & 0xFFFFFF)) {
                return i;
            }
        }
        return -1;
    }

    public static int getAccentColor() {
        return ThemeKey.ACCENT.get();
    }

    /** For the part of a label that says what is chosen. Chat codes only have 16 colours, so it is white. */
    public static String getAccentFormatting() {
        return EnumChatFormatting.WHITE.toString();
    }

    /** Between two colours, alpha included. */
    static int mix(int a, int b, float t) {
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        int out = 0;
        for (int s = 0; s < 32; s += 8) {
            int x = (a >>> s) & 255, y = (b >>> s) & 255;
            out |= Math.round(x + (y - x) * t) << s;
        }
        return out;
    }

    /** The same colour, this much of it left. */
    static int fade(int argb, float f) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, f)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    private static int bgAlpha(float part) {
        float alpha = ThemeKey.OPACITY.get() / 100f * part;
        return Math.max(60, Math.min(255, (int) (alpha * 255)));
    }

    /** What a window is filled with. */
    public static int background() {
        return (bgAlpha(1f) << 24) | ThemeKey.WINDOW.get();
    }

    public static void drawOutline(int x1, int y1, int x2, int y2, int color) {
        Gui.drawRect(x1 + 1, y1, x2 - 1, y1 + 1, color);
        Gui.drawRect(x1 + 1, y2 - 1, x2 - 1, y2, color);
        Gui.drawRect(x1, y1 + 1, x1 + 1, y2 - 1, color);
        Gui.drawRect(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    /** A filled box with its four corner pixels left out. */
    public static void roundedRect(int x1, int y1, int x2, int y2, int color) {
        drawOutline(x1, y1, x2, y2, color);
        Gui.drawRect(x1 + 1, y1 + 1, x2 - 1, y2 - 1, color);
    }

    /** A window: dark, with one thin line round it. */
    public static void panel(int x1, int y1, int x2, int y2) {
        int a = bgAlpha(1f);
        drawOutline(x1, y1, x2, y2, (a << 24) | ThemeKey.LINE.get());
        Gui.drawRect(x1 + 1, y1 + 1, x2 - 1, y2 - 1, (a << 24) | ThemeKey.WINDOW.get());
    }

    /** The box behind something that sits on the screen while you play: the same, but easier to see through. */
    static int hudBack() {
        return (bgAlpha(0.75f) << 24) | ThemeKey.WINDOW.get();
    }

    /** The card the content of a screen sits in, in the middle. */
    public static void card(int screenW, int screenH) {
        int cx = screenW / 2, cy = screenH / 2;
        int halfW = Math.min(screenW / 2 - 8, 170), halfH = Math.min(screenH / 2 - 8, 150);
        panel(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
    }

    /** Text on a card. Grey and white written as chat codes are the theme's, not Minecraft's. */
    static void cardText(FontRenderer fr, String s, int x, int y, int colour) {
        PEN.begin(fr, 1f);
        coded(PEN, s, x, y, colour >>> 24 == 0 ? Sheet.solid(colour) : colour, ThemeKey.CARD_TEXT, ThemeKey.CARD_DIM, ThemeKey.CARD_FAINT, null);
    }

    /** The same for a box on the screen. */
    static void hudText(HubCanvas c, String s, int x, int y, int colour) {
        coded(c, s, x, y, colour, ThemeKey.HUD_TEXT, ThemeKey.HUD_DIM, ThemeKey.HUD_FAINT,
                ThemeKey.HUD_ALARM);
    }

    private static final HubGl PEN = new HubGl();

    private static void coded(HubCanvas c, String s, int x, int y, int colour, ThemeKey white, ThemeKey grey,
            ThemeKey dark, ThemeKey red) {
        int from = 0;
        for (int i = 0; i + 1 < s.length(); i++) {
            if (s.charAt(i) != '\u00a7') {
                continue;
            }
            char code = Character.toLowerCase(s.charAt(i + 1));
            ThemeKey k = code == 'f' ? white : code == '7' ? grey : code == '8' ? dark : code == 'c' ? red : null;
            if (k == null) {
                continue; // a colour that means something of its own, like the name of an item
            }
            String part = s.substring(from, i);
            c.shadow(part, x, y, colour);
            x += c.textWidth(part);
            colour = colour & 0xFF000000 | k.get() & 0xFFFFFF;
            from = i + 2;
        }
        c.shadow(s.substring(from), x, y, colour);
    }

    /** What is drawn next in the world has this colour, this solid. */
    static void gl(int rgb, float alpha) {
        GlStateManager.color((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    /** The same for a colour that says itself how solid it is. */
    static void gl(int argb) {
        gl(argb, (argb >>> 24) / 255f);
    }
}
