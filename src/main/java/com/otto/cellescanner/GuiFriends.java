package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Your friends, each as a figure in their own skin. Every part of the mod goes by
 * this one list: Aim Assist leaves them alone, and the ESP and the name tags give
 * them their own colour. Click one for Spiller Info, or the cross to take them off.
 */
public class GuiFriends extends FitScreen {

    private static final int COLS = 4, ROWS = 2, CARD_W = 70, CARD_H = 88, GAP = 5;
    private static final int WIDE = COLS * CARD_W + (COLS - 1) * GAP, HIGH = ROWS * CARD_H + (ROWS - 1) * GAP;
    private static final int CROSS = 11;

    private final ScreenIntro intro = new ScreenIntro();
    private final Map<String, EntityOtherPlayerMP> figures = new HashMap<String, EntityOtherPlayerMP>();
    private GuiTextField name;
    private int scroll;

    private static List<String> list() {
        return MassiveOsFreakyAddons.config.bandeMembers;
    }

    private int left() {
        return this.width / 2 - WIDE / 2;
    }

    private int top() {
        return this.height / 2 - HIGH / 2;
    }

    @Override
    public void initGui() {
        intro.restart();
        Keyboard.enableRepeatEvents(true);
        String was = name == null ? "" : name.getText();
        name = new GuiTextField(0, FontGl.now(), left() + 5, top() - 18, WIDE - 80, 12);
        name.setEnableBackgroundDrawing(false);
        name.setMaxStringLength(40);
        name.setText(was);
        name.setFocused(true);
        this.buttonList.clear();
        this.buttonList.add(new StyledButton(0, left() + WIDE - 64, top() - 22, 64, 16, "Tilføj"));
        this.buttonList.add(new StyledButton(1, left() + WIDE - 64, top() + HIGH + 6, 64, 16, "Tilbage"));
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    private void add() {
        if (!name.getText().trim().isEmpty()) {
            CelleActions.addBandeMember(name.getText());
            name.setText("");
            scroll = most();
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == 0) {
            add();
        } else {
            CelleActions.openHub();
        }
    }

    @Override
    protected void keyTyped(char typed, int key) throws IOException {
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            add();
        } else if (key == Keyboard.KEY_ESCAPE) {
            super.keyTyped(typed, key);
        } else {
            name.textboxKeyTyped(typed, key);
        }
    }

    @Override
    public void updateScreen() {
        name.updateCursorCounter();
    }

    /** Rows past the last that is shown. */
    private int most() {
        return Math.max(0, (list().size() + COLS - 1) / COLS - ROWS);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        scroll = Math.max(0, Math.min(most(), scroll - Integer.signum(Mouse.getEventDWheel())));
    }

    /** Which friend is there, or -1. */
    private int at(int mx, int my) {
        int dx = mx - left(), dy = my - top();
        if (dx < 0 || dy < 0 || dx >= WIDE || dy >= HIGH || dx % (CARD_W + GAP) >= CARD_W || dy % (CARD_H + GAP) >= CARD_H) {
            return -1;
        }
        int i = (dy / (CARD_H + GAP) + scroll) * COLS + dx / (CARD_W + GAP);
        return i < list().size() ? i : -1;
    }

    private static boolean onCross(int dx, int dy) {
        return dx >= CARD_W - CROSS - 2 && dy < CROSS + 2;
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        super.mouseClicked(mx, my, button);
        int i = this.mc.currentScreen == this && button == 0 ? at(mx, my) : -1;
        if (i < 0) {
            return;
        }
        SoundGl.click();
        String who = list().get(i);
        if (onCross((mx - left()) % (CARD_W + GAP), (my - top()) % (CARD_H + GAP))) {
            CelleActions.removeBandeMember(who);
            scroll = Math.min(scroll, most());
        } else {
            EntityPlayer here = here(who);
            PlayerInfo.open(here != null ? new GuiPlayerInfo(here) : new GuiPlayerInfo(who.trim()));
        }
    }

    private static EntityPlayer here(String who) {
        Minecraft mc = Minecraft.getMinecraft();
        for (EntityPlayer p : mc.theWorld.playerEntities) {
            if (p != mc.thePlayer && p.getName().equalsIgnoreCase(who.trim())) {
                return p;
            }
        }
        return null;
    }

    /** How far off they are, or whether they are on. */
    private static String where(String who) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer p = here(who);
        if (p != null) {
            return Math.round(mc.thePlayer.getDistanceToEntity(p)) + " m";
        }
        return mc.getNetHandler() != null && mc.getNetHandler().getPlayerInfo(who.trim()) != null ? "Online" : "Offline";
    }

    @Override
    void drawFitted(int mx, int my, float part) {
        drawRect(0, 0, this.width, this.height, ThemeKey.REPLY_SHADE.get());
        intro.begin(this.width, this.height, mx, my);
        int x = left(), y = top();
        Style.panel(x - 7, y - 30, x + WIDE + 7, y + HIGH + 28);

        drawRect(x, y - 22, x + WIDE - 70, y - 6, ThemeKey.REPLY_FIELD.get());
        Style.drawOutline(x, y - 22, x + WIDE - 70, y - 6, 0xFF000000 | (name.getText().isEmpty() ? ThemeKey.LINE.get() : ThemeKey.ACCENT.get()));
        if (name.getText().isEmpty()) {
            drawString(FontGl.now(), Lang.t("Skriv et navn"), x + 13, y - 18, ThemeKey.TEXT_FAINT.get());
        }
        name.drawTextBox();

        int over = at(mx, my);
        for (int k = 0; k < ROWS * COLS; k++) {
            int i = k + scroll * COLS;
            if (i < list().size()) {
                card(list().get(i), x + k % COLS * (CARD_W + GAP), y + k / COLS * (CARD_H + GAP), i == over, mx, my);
            }
        }
        if (list().isEmpty()) {
            String none = Lang.t("Ingen venner endnu.");
            drawString(FontGl.now(), none, x + (WIDE - FontGl.now().getStringWidth(none)) / 2, y + HIGH / 2 - 4, ThemeKey.TEXT_DIM.get());
        }
        if (most() > 0) {
            int h = HIGH * ROWS / (most() + ROWS), by = y + (HIGH - h) * scroll / most();
            drawRect(x + WIDE + 2, by, x + WIDE + 4, by + h, 0xFF000000 | ThemeKey.SCROLL.get());
        }
        drawString(FontGl.now(), Lang.t(list().size() == 1 ? "1 ven" : list().size() + " venner"), x, y + HIGH + 10, ThemeKey.TEXT_FAINT.get());
        buttons(mx, my, part);
        intro.end();
    }

    private void card(String who, int x, int y, boolean over, int mx, int my) {
        String state = where(who);
        boolean on = !"Offline".equals(state);
        Style.roundedRect(x, y, x + CARD_W, y + CARD_H, (over ? ThemeKey.BUTTON_HOVER : ThemeKey.BUTTON).get());
        if (on) {
            drawRect(x, y + 2, x + 2, y + CARD_H - 2, 0xFF000000 | ThemeKey.ESP_FRIEND.get());
        }

        String key = who.trim().toLowerCase(java.util.Locale.ROOT);
        EntityOtherPlayerMP figure = figures.get(key);
        if (figure == null || figure.worldObj != this.mc.theWorld) {
            figure = PlayerModelRenderer.buildEntity(who.trim(), SkinFetcher.get(who.trim()));
            figures.put(key, figure);
        }
        if (figure != null) {
            GlStateManager.enableDepth();
            PlayerModelRenderer.draw(this.mc, figure, x, y + 4, CARD_W, CARD_H - 22, mx, my, null);
        }
        GlStateManager.disableLighting();
        GlStateManager.disableDepth(); // the figure stands in front of the window
        middle(FontGl.now().trimStringToWidth(who.trim(), CARD_W - 6), x, y + CARD_H - 20, ThemeKey.TEXT.get());
        middle(Lang.t(state), x, y + CARD_H - 10, (on ? ThemeKey.TEXT_DIM : ThemeKey.TEXT_FAINT).get());
        if (over) {
            boolean cross = onCross(mx - x, my - y);
            drawString(FontGl.now(), "x", x + CARD_W - 9, y + 3, (cross ? ThemeKey.TEXT : ThemeKey.TEXT_FAINT).get());
        }
        GlStateManager.enableDepth();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private static void middle(String s, int x, int y, int colour) {
        FontGl.now().drawString(s, x + (CARD_W - FontGl.now().getStringWidth(s)) / 2, y, colour);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
