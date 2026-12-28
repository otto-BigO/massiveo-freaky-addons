package com.otto.cellescanner;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.opengl.GL11;

import java.io.IOException;

/**
 * On-join interactive update notification screen.
 * Displays when a newer release of Massiveo's Freaky Addons is available.
 */
public class GuiUpdateNotifier extends FitScreen {

    private static final int ID_UPDATE_NOW = 0;
    private static final int ID_DISMISS = 1;

    private static final int PANEL_W = 240;
    private static final int BTN_H = 20;

    private final AnimationValue panelAnim = new AnimationValue(0f);

    @Override
    public void initGui() {
        this.buttonList.clear();
        panelAnim.setValueInstant(0.0f);
        panelAnim.animateTo(1.0f, 260);

        int left = this.width / 2 - PANEL_W / 2;
        int y = this.height / 2 + 10;

        this.buttonList.add(new StyledButton(ID_UPDATE_NOW, left, y, PANEL_W, BTN_H, "Opdater"));
        y += BTN_H + 6;
        this.buttonList.add(new StyledButton(ID_DISMISS, left, y, PANEL_W, BTN_H, "Senere"));
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == ID_UPDATE_NOW) {
            CelleActions.openUpdate();
        } else if (button.id == ID_DISMISS) {
            this.mc.displayGuiScreen(null);
        }
    }

    @Override
    void drawFitted(int mouseX, int mouseY, float partialTicks) {
        drawRect(0, 0, this.width, this.height, ThemeKey.REPLY_SHADE.get());

        float pVal = panelAnim.getValue();
        float offsetY = (1.0f - pVal) * 12.0f;

        GL11.glPushMatrix();
        GL11.glTranslatef(0.0f, -offsetY, 0.0f);

        Style.card(this.width, this.height);

        int cx = this.width / 2;
        int cy = this.height / 2;
        int titleY = cy - 70;

        drawCenteredString(FontGl.now(), Lang.t("Der er en ny version"), cx, titleY + 22, ThemeKey.TEXT.get());

        String latest = AutoUpdater.getLatestVersion();

        drawCenteredString(FontGl.now(), Lang.t("Du har " + MassiveOsFreakyAddons.VERSION + (latest == null ? "." : ". Den nye er " + latest + ".")), cx, titleY + 38, ThemeKey.TEXT_DIM.get());

        buttons(mouseX, mouseY, partialTicks);

        GL11.glPopMatrix();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
