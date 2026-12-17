package com.otto.cellescanner;

import net.minecraft.client.gui.Gui;
import net.minecraft.util.EnumChatFormatting;

/**
 * The look of every screen and HUD box in the full mod: flat, dark, and one
 * quiet colour that is only used for what is switched on.
 */
public final class Style {

    /** The colours there are to choose from, and what they are called. */
    public static final int[] PRESETS = {0x7F9CC0, 0x86AD90, 0xC6A36E, 0xB98A9C};
    public static final String[] PRESET_NAMES = {"Skifer", "Salvie", "Rav", "Rosa"};

    public static final int BG = 0x14161B;
    public static final int LINE = 0x343945;

    public static final int BTN_BG = 0xFF2A2E38;
    public static final int BTN_BG_HOVER = 0xFF383D4A;
    public static final int BTN_BG_DISABLED = 0xFF1A1C22;
    public static final int TEXT = 0xFFF6F7FA;
    public static final int TEXT_DIM = 0xFFBAC0CC;
    public static final int TEXT_DISABLED = 0xFF979EAC;
    public static final int WARN = 0xFFC97B72;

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

    static int presetIndex(int colour) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] == colour) {
                return i;
            }
        }
        return 0;
    }

    public static int getAccentColor() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        return 0xFF000000 | (c == null ? PRESETS[0] : c.themeAccentColor & 0xFFFFFF);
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
        CelleConfig c = MassiveOsFreakyAddons.config;
        float alpha = (c == null ? 0.9f : c.themeBgAlpha) * part;
        return Math.max(60, Math.min(255, (int) (alpha * 255)));
    }

    /** What a window is filled with. */
    public static int background() {
        return (bgAlpha(1f) << 24) | BG;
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
        drawOutline(x1, y1, x2, y2, (a << 24) | LINE);
        Gui.drawRect(x1 + 1, y1 + 1, x2 - 1, y2 - 1, (a << 24) | BG);
    }

    /** The box behind something that sits on the screen while you play: the same, but easier to see through. */
    public static void hudBox(int x1, int y1, int x2, int y2) {
        roundedRect(x1, y1, x2, y2, (bgAlpha(0.75f) << 24) | BG);
    }

    /** The card the content of a screen sits in, in the middle. */
    public static void card(int screenW, int screenH) {
        int cx = screenW / 2, cy = screenH / 2;
        int halfW = Math.min(screenW / 2 - 8, 170), halfH = Math.min(screenH / 2 - 8, 150);
        panel(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
    }
}
