package com.otto.cellescanner;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.opengl.GL11;

import java.io.IOException;

/** Control screen for Player Logger: the toggle, and clearing the boxes. */
public class GuiPlayerLogger extends GuiScreen {

    private static final int ID_TOGGLE = 0;
    private static final int ID_CLEAR = 1;
    private static final int ID_BACK = 2;
    private static final int PANEL_W = 220;
    private static final int BTN_H = 20;

    private GuiButton toggleButton;
    private GuiButton clearButton;

    private final AnimationValue panelAnim = new AnimationValue(0f);

    @Override
    public void initGui() {
        this.buttonList.clear();
        panelAnim.setValueInstant(0.0f);
        panelAnim.animateTo(1.0f, 260);

        int left = this.width / 2 - PANEL_W / 2;
        int y = this.height / 2 - 12;
        this.buttonList.add(toggleButton = new StyledButton(ID_TOGGLE, left, y, PANEL_W, BTN_H, toggleLabel()));
        y += BTN_H + 6;
        this.buttonList.add(clearButton = new StyledButton(ID_CLEAR, left, y, PANEL_W, BTN_H, clearLabel()));
        y += BTN_H + 6;
        this.buttonList.add(new StyledButton(ID_BACK, left, y, PANEL_W, BTN_H, "< Tilbage"));
    }

    private String toggleLabel() {
        boolean on = MassiveOsFreakyAddons.config.playerLoggerEnabled;
        return "Player Logger: " + (on ? Style.getAccentFormatting() + "[ TIL ]" : "§7[ FRA ]");
    }

    /**
     * Carries the count, so the button says what it is about to do and then
     * shows that it did it.
     */
    private String clearLabel() {
        int n = PlayerLogger.markerCount();
        if (n == 0) {
            return "§7Ryd markeringer (ingen)";
        }
        return "Ryd markeringer " + Style.getAccentFormatting() + "(" + n + ")";
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        switch (button.id) {
            case ID_TOGGLE:
                MassiveOsFreakyAddons.config.playerLoggerEnabled =
                        !MassiveOsFreakyAddons.config.playerLoggerEnabled;
                MassiveOsFreakyAddons.config.save();
                toggleButton.displayString = toggleLabel();
                break;
            case ID_CLEAR:
                PlayerLogger.clearLogouts();
                clearButton.displayString = clearLabel();
                break;
            case ID_BACK:
                CelleActions.openHub();
                break;
            default:
                break;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        float pVal = panelAnim.getValue();
        float offsetY = (1.0f - pVal) * 12.0f;

        GL11.glPushMatrix();
        GL11.glTranslatef(0.0f, -offsetY, 0.0f);

        Style.card(this.width, this.height);

        int cx = this.width / 2;
        int titleY = this.height / 2 - 68;
        drawCenteredString(this.fontRendererObj, EnumChatFormatting.BOLD + "Player Logger", cx, titleY,
                Style.getAccentColor());
        drawCenteredString(this.fontRendererObj,
                "Hvid kasse hvor en spiller loggede ud.", cx, titleY + 12, 0xAAAAAA);
        drawCenteredString(this.fontRendererObj,
                "Markeringer forsvinder af sig selv efter 15 minutter.", cx, titleY + 22, 0x888888);

        super.drawScreen(mouseX, mouseY, partialTicks);

        GL11.glPopMatrix();

        ClickParticleEngine.INSTANCE.renderAndUpdate();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
