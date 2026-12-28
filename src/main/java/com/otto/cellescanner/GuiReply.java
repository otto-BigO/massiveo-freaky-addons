package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * A small window for a private conversation: what has been said, newest at
 * the bottom, and a line to write the answer on. Enter sends it, Esc closes.
 */
public class GuiReply extends GuiScreen {

    private static final int W = 240, H = 150, PAD = 8, LINE = 10;
    private final String name;
    private GuiTextField field;
    private long openedAt;

    GuiReply(String name) {
        this.name = name;
    }

    boolean isWith(String other) {
        return name.equalsIgnoreCase(other);
    }

    /** Something new was said: an open window shows it at once. */
    static void refresh() {
        // It reads the conversation every frame, so there is nothing to do; kept
        // so the message reader does not need to know that.
    }

    private int left() {
        return (this.width - W) / 2;
    }

    private int top() {
        return (this.height - H) / 2;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        openedAt = Minecraft.getSystemTime();
        String was = field == null ? "" : field.getText();
        field = new GuiTextField(0, FontGl.now(), left() + PAD + 2, top() + H - PAD - 14, W - PAD * 2 - 4, 12);
        // The game sends at most 100 characters, "/msg name " included.
        field.setMaxStringLength(100 - ("/msg " + name + " ").length());
        field.setEnableBackgroundDrawing(false);
        field.setFocused(true);
        field.setText(was);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        float shown = Math.min(1f, (Minecraft.getSystemTime() - openedAt) / 140f);
        int x = left(), y = top() + Math.round(6 * (1f - shown));
        drawRect(0, 0, this.width, this.height, ThemeKey.REPLY_SHADE.get());
        Style.roundedRect(x, y, x + W, y + H, Style.background());
        int line = 0xFF000000 | ThemeKey.LINE.get();
        Style.drawOutline(x, y, x + W, y + H, line);

        int accent = 0xFF000000 | Style.getAccentColor();
        FontGl.now().drawString(Lang.t("Besked med") + " " + name, x + PAD + 14, y + PAD, ThemeKey.TEXT.get());
        Heads.draw(name, x + PAD, y + PAD - 1, 10);
        String close = Lang.t("Esc lukker");
        FontGl.now().drawString(close, x + W - PAD - FontGl.now().getStringWidth(close), y + PAD, ThemeKey.TEXT_DIM.get());
        drawRect(x + 1, y + PAD + 12, x + W - 1, y + PAD + 13, line);

        // The conversation, newest at the bottom, as much as there is room for.
        int bodyTop = y + PAD + 18, bodyBottom = y + H - PAD - 22;
        List<String> rows = new ArrayList<String>();
        List<Integer> colours = new ArrayList<Integer>();
        for (PrivateMessages.Line l : PrivateMessages.talk(name)) {
            String who = l.mine ? Lang.t("Dig") : name;
            for (String part : FontGl.now().listFormattedStringToWidth(who + ": " + l.text, W - PAD * 2)) {
                rows.add(part);
                colours.add(l.mine ? ThemeKey.TEXT_DIM.get() : ThemeKey.TEXT.get());
            }
        }
        int room = (bodyBottom - bodyTop) / LINE;
        int from = Math.max(0, rows.size() - room);
        int ty = bodyBottom - (rows.size() - from) * LINE;
        if (rows.isEmpty()) {
            FontGl.now().drawString(Lang.t("Intet endnu."), x + PAD, bodyTop, ThemeKey.TEXT_FAINT.get());
        }
        for (int i = from; i < rows.size(); i++) {
            FontGl.now().drawString(rows.get(i), x + PAD, ty, colours.get(i));
            ty += LINE;
        }

        // The line to write on.
        int fy = y + H - PAD - 18;
        drawRect(x + PAD, fy, x + W - PAD, fy + 16, ThemeKey.REPLY_FIELD.get());
        Style.drawOutline(x + PAD, fy, x + W - PAD, fy + 16, field.getText().isEmpty() ? line : accent);
        if (field.getText().isEmpty()) {
            FontGl.now().drawString(Lang.t("Skriv et svar og tryk Enter"), x + PAD + 3, fy + 4, ThemeKey.TEXT_FAINT.get());
        }
        field.yPosition = fy + 4;
        field.drawTextBox();
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void keyTyped(char typed, int key) throws IOException {
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            String text = field.getText().trim();
            if (!text.isEmpty()) {
                PrivateMessages.send(name, text);
                field.setText("");
            }
            return;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(null);
            return;
        }
        field.textboxKeyTyped(typed, key);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        super.mouseClicked(mouseX, mouseY, button);
        field.mouseClicked(mouseX, mouseY, button);
        field.setFocused(true);
    }

    @Override
    public void updateScreen() {
        field.updateCursorCounter();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
