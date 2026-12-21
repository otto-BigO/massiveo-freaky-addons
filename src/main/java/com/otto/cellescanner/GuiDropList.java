package com.otto.cellescanner;

import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Choosing what gets thrown away. The bag is at the top, as it is right now, and
 * a click on something in it marks it red: that is thrown from then on. Below
 * are the usual suspects and whatever else is on the list, for setting it up
 * without having the things at hand.
 */
public class GuiDropList extends GuiScreen {

    private static final int ID_BACK = 1;
    private static final int COLS = 9;
    private static final int CELL = 20;
    private static final int LIST_ROWS = 2;

    private final ScreenIntro screenIntro = new ScreenIntro();
    /** Fixed while the window is open, so nothing moves out from under the mouse. */
    private final List<String> offered = new ArrayList<String>();
    private int scroll = 0;

    public GuiDropList() {
        for (String e : cfg().dropList) {
            if (DropList.stackOf(e) != null && !offered.contains(e)) {
                offered.add(e);
            }
        }
        for (String e : DropList.COMMON) {
            if (DropList.stackOf(e) != null && !offered.contains(e)) {
                offered.add(e);
            }
        }
    }

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    private int left() {
        return this.width / 2 - COLS * CELL / 2;
    }

    private int bagTop() {
        return this.height / 2 - 64;
    }

    private int listTop() {
        return this.height / 2 + 38;
    }

    @Override
    public void initGui() {
        screenIntro.restart();
        this.buttonList.clear();
        this.buttonList.add(new StyledButton(ID_BACK, left(), this.height / 2 + 92, COLS * CELL, 18, "Tilbage"));
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        CelleActions.openHub();
    }

    /** Slot 0 to 35 of the bag under the mouse, hotbar on the bottom row as in the inventory, or -1. */
    private int bagSlotAt(int mx, int my) {
        int i = cellAt(mx, my, bagTop(), 4);
        return i < 0 ? -1 : (i < 27 ? i + 9 : i - 27);
    }

    private int cellAt(int mx, int my, int top, int rows) {
        int dx = mx - left(), dy = my - top;
        if (dx < 0 || dy < 0 || dx >= COLS * CELL || dy >= rows * CELL) {
            return -1;
        }
        return dy / CELL * COLS + dx / CELL;
    }

    private String offeredAt(int mx, int my) {
        int i = cellAt(mx, my, listTop(), LIST_ROWS);
        i = i < 0 ? -1 : i + scroll * COLS;
        return i >= 0 && i < offered.size() ? offered.get(i) : null;
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        super.mouseClicked(mx, my, button);
        if (button != 0) {
            return;
        }
        int slot = bagSlotAt(mx, my);
        String entry = slot >= 0 ? DropList.key(this.mc.thePlayer.inventory.mainInventory[slot]) : offeredAt(mx, my);
        if (entry == null) {
            return; // nothing there, or a pickaxe
        }
        List<String> list = cfg().dropList;
        if (!list.remove(entry)) {
            list.add(entry);
        }
        cfg().save();
        this.mc.getSoundHandler().playSound(PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int rows = (offered.size() + COLS - 1) / COLS;
            scroll = Math.max(0, Math.min(Math.max(0, rows - LIST_ROWS), scroll + (wheel < 0 ? 1 : -1)));
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        screenIntro.begin(this.width, this.height, mouseX, mouseY);
        Style.card(this.width, this.height);

        int cx = this.width / 2;
        int cy = this.height / 2;
        drawCenteredString(this.fontRendererObj, Lang.t("Auto Drop"), cx, cy - 106, ThemeKey.TEXT.get());
        drawCenteredString(this.fontRendererObj, Lang.t("Klik på det der skal smides ud."), cx, cy - 93, ThemeKey.TEXT_DIM.get());
        drawString(this.fontRendererObj, Lang.t("Din taske"), left(), bagTop() - 11, ThemeKey.TEXT_DIM.get());
        drawString(this.fontRendererObj, Lang.t("Andre ting"), left(), listTop() - 11, ThemeKey.TEXT_DIM.get());
        int rows = (offered.size() + COLS - 1) / COLS;
        if (rows > LIST_ROWS) {
            String more = Lang.t("scroll for flere");
            drawString(this.fontRendererObj, more, left() + COLS * CELL - this.fontRendererObj.getStringWidth(more),
                    listTop() - 11, ThemeKey.TEXT_FAINT.get());
        }

        ItemStack[] bag = this.mc.thePlayer.inventory.mainInventory;
        for (int i = 0; i < 36; i++) {
            ItemStack s = bag[i < 27 ? i + 9 : i - 27];
            cell(s, DropList.key(s), left() + i % COLS * CELL, bagTop() + i / COLS * CELL, mouseX, mouseY, true);
        }
        for (int i = 0; i < LIST_ROWS * COLS; i++) {
            int n = i + scroll * COLS;
            String e = n < offered.size() ? offered.get(n) : null;
            cell(DropList.stackOf(e), e, left() + i % COLS * CELL, listTop() + i / COLS * CELL, mouseX, mouseY, false);
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
        screenIntro.end();
        tooltip(mouseX, mouseY, bag);
    }

    private void cell(ItemStack s, String entry, int x, int y, int mx, int my, boolean count) {
        boolean drop = entry != null && cfg().dropList.contains(entry);
        boolean hover = s != null && mx >= x && my >= y && mx < x + CELL && my < y + CELL;
        Gui.drawRect(x + 1, y + 1, x + CELL - 1, y + CELL - 1,
                drop ? Style.fade(ThemeKey.WARN.get(), 0.4f) : (hover ? 0x44000000 | ThemeKey.SLOT.get() : 0x22000000 | ThemeKey.SLOT.get()));
        if (s == null) {
            return;
        }
        GlStateManager.enableRescaleNormal();
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableDepth();
        this.itemRender.renderItemAndEffectIntoGUI(s, x + 2, y + 2);
        if (count) {
            this.itemRender.renderItemOverlays(this.fontRendererObj, s, x + 2, y + 2);
        }
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        if (drop) {
            Style.drawOutline(x + 1, y + 1, x + CELL - 1, y + CELL - 1, ThemeKey.WARN.get());
        }
        GlStateManager.enableDepth();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private void tooltip(int mx, int my, ItemStack[] bag) {
        int slot = bagSlotAt(mx, my);
        String entry = slot >= 0 ? DropList.key(bag[slot]) : offeredAt(mx, my);
        ItemStack s = slot >= 0 ? bag[slot] : DropList.stackOf(entry);
        if (s == null) {
            return;
        }
        List<String> lines = new ArrayList<String>();
        lines.add(s.getDisplayName());
        if (entry == null) {
            lines.add(EnumChatFormatting.GREEN + Lang.t("Hakker bliver aldrig smidt"));
        } else {
            lines.add(cfg().dropList.contains(entry) ? EnumChatFormatting.RED + Lang.t("Bliver smidt ud")
                    : EnumChatFormatting.GREEN + Lang.t("Bliver beholdt"));
            if (entry.endsWith("*")) {
                lines.add(EnumChatFormatting.GRAY + Lang.t("Kun dem med navn eller enchant"));
            }
        }
        drawHoveringText(lines, mx, my, this.fontRendererObj);
        GlStateManager.disableLighting();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
