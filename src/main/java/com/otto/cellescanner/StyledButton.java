package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;

/**
 * A flat button. It gets a little lighter under the mouse, and when it stands
 * for something that is on it has a line of the theme colour down its left
 * side. Nothing else moves.
 */
public class StyledButton extends GuiButton {

    private final AnimationValue hover = new AnimationValue(0f);
    private float alpha = 1.0f;
    private boolean on;

    public StyledButton(int id, int x, int y, int width, int height, String text) {
        super(id, x, y, width, height, text);
    }

    public void setAlpha(float a) {
        this.alpha = a < 0f ? 0f : (a > 1f ? 1f : a);
    }

    /** Whether what this button switches is on. */
    public StyledButton on(boolean value) {
        this.on = value;
        return this;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!this.visible || alpha <= 0.01f) {
            return;
        }
        this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition
                && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
        hover.animateTo(this.enabled && this.hovered ? 1f : 0f, 120);

        int x1 = this.xPosition, y1 = this.yPosition;
        int x2 = x1 + this.width, y2 = y1 + this.height;
        int fill = this.enabled ? Style.mix(ThemeKey.BUTTON.get(), ThemeKey.BUTTON_HOVER.get(), hover.getValue()) : ThemeKey.BUTTON_OFF.get();
        Style.roundedRect(x1, y1, x2, y2, Style.fade(fill, alpha));
        if (on) {
            Gui.drawRect(x1, y1 + 2, x1 + 2, y2 - 2, Style.fade(Style.getAccentColor(), alpha));
        }
        String text = Lang.t(this.displayString);
        int w = mc.fontRendererObj.getStringWidth(text);
        mc.fontRendererObj.drawString(text, x1 + (this.width - w) / 2, y1 + (this.height - 8) / 2,
                Style.fade(this.enabled ? ThemeKey.TEXT.get() : ThemeKey.TEXT_FAINT.get(), alpha), false);
    }
}
