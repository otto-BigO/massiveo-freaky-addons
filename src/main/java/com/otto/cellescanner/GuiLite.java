package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;

import java.io.IOException;

/**
 * The Lite edition's one window, in the game. All the deciding of what goes
 * where is in LiteUi; this hands it the mouse and the keys, and gives it
 * something to draw on.
 */
public class GuiLite extends GuiScreen {

    /** The page that was open last, and the tab on each page, so the window comes back where it was left. */
    private static int lastPage = 0;
    private static final int[] lastTabs = new int[LiteFeatures.all().size()];

    private final LiteUi ui = new LiteUi(Edition.title(), MassiveOsFreakyAddons.VERSION, lastTabs);
    private final LiteGl canvas = new LiteGl();

    public GuiLite() {
        ui.select(lastPage);
    }

    /** Open on a particular page: the name as it is written in the list. */
    public GuiLite(String page) {
        for (int i = 0; i < LiteFeatures.all().size(); i++) {
            if (LiteFeatures.all().get(i).name.equalsIgnoreCase(page)) {
                lastPage = i;
            }
        }
        ui.select(lastPage);
    }

    /**
     * The window has one size. On a screen too small for it (a large GUI scale
     * in a small game window, or a 5:4 monitor, where the game's own scaling
     * leaves only 320 across) everything is drawn smaller by this much, so
     * that it still all fits.
     */
    private float fit() {
        return Math.min(1f, Math.min(this.width / (float) (LiteUi.W + 10), this.height / (float) (LiteUi.H + 12)));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        float k = fit();
        // The game behind, dimmed the way a Flipnote would: by dotting over it.
        canvas.begin(this.fontRendererObj);
        canvas.rect(0, 0, this.width, this.height, LiteCanvas.INK, LiteCanvas.QUARTER);
        canvas.end();
        GlStateManager.pushMatrix();
        GlStateManager.scale(k, k, 1f);
        canvas.begin(this.fontRendererObj);
        ui.draw(canvas, (int) (this.width / k), (int) (this.height / k), (int) (mouseX / k), (int) (mouseY / k),
                Minecraft.getSystemTime());
        canvas.end();
        GlStateManager.popMatrix();
    }

    /**
     * Where something in the window is on the screen, by name (see
     * LiteUi.where). Null before the first frame has been drawn, and when
     * there is no such thing on show.
     */
    int[] where(String what) {
        if (!canvas.ready()) {
            return null;
        }
        float k = fit();
        int[] at = ui.where(canvas, (int) (this.width / k), (int) (this.height / k), what);
        return at == null ? null : new int[] {Math.round(at[0] * k), Math.round(at[1] * k)};
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        if (button != 0) {
            return;
        }
        float k = fit();
        LiteUi.Result r = ui.click(canvas, (int) (this.width / k), (int) (this.height / k), (int) (mouseX / k),
                (int) (mouseY / k));
        lastPage = ui.selected();
        if (r != LiteUi.Result.NOTHING) {
            this.mc.getSoundHandler().playSound(
                    PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
        }
        if (r == LiteUi.Result.CLOSE && this.mc.currentScreen == this) {
            // (Not when the button opened a screen of its own: that one stays.)
            this.mc.displayGuiScreen(null);
        }
    }

    @Override
    protected void keyTyped(char typed, int key) throws IOException {
        if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) {
            ui.select(ui.selected() + (key == Keyboard.KEY_UP ? -1 : 1));
            lastPage = ui.selected();
        } else if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            ui.stepTab(key == Keyboard.KEY_LEFT ? -1 : 1);
        } else if (key == Keyboard.KEY_SPACE || key == Keyboard.KEY_RETURN) {
            ui.toggleSelected();
        } else if (MassiveOsFreakyAddons.openMenuKey != null
                && key == MassiveOsFreakyAddons.openMenuKey.getKeyCode()) {
            this.mc.displayGuiScreen(null); // the key that opens it closes it
        } else {
            super.keyTyped(typed, key); // Esc
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
