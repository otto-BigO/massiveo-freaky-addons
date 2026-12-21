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
import java.util.Arrays;
import java.util.List;

/**
 * Choosing which blocks Blok ESP shows: click one to mark it. Any block can be
 * picked by having one in the bag when the window is opened.
 */
public class GuiBlockEsp extends GuiScreen {

    private static final int ID_BACK = 0;
    private static final int COLS = 9;
    private static final int ROWS = 8;
    private static final int CELL = 20;
    private static final int W = COLS * CELL;

    private final ScreenIntro screenIntro = new ScreenIntro();
    private final List<String> offered = new ArrayList<String>();
    private int scroll = 0;

    public GuiBlockEsp() {
        offer(cfg().blockEspBlocks);
        for (ItemStack s : net.minecraft.client.Minecraft.getMinecraft().thePlayer.inventory.mainInventory) {
            String k = BlockEsp.keyOf(s);
            if (k != null) {
                offer(Arrays.asList(k));
            }
        }
        offer(BlockEsp.COMMON);
    }

    private void offer(List<String> entries) {
        for (String e : entries) {
            if (DropList.stackOf(e) != null && !offered.contains(e)) {
                offered.add(e);
            }
        }
    }

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    private int left() {
        return this.width / 2 - W / 2;
    }

    private int top() {
        return this.height / 2 - 76;
    }

    @Override
    public void initGui() {
        screenIntro.restart();
        this.buttonList.clear();
        this.buttonList.add(new StyledButton(ID_BACK, left(), this.height / 2 + 92, W, 18, "Tilbage"));
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        CelleActions.openHub();
    }

    private String at(int mx, int my) {
        int dx = mx - left(), dy = my - top();
        if (dx < 0 || dy < 0 || dx >= W || dy >= ROWS * CELL) {
            return null;
        }
        int i = (dy / CELL + scroll) * COLS + dx / CELL;
        return i < offered.size() ? offered.get(i) : null;
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        super.mouseClicked(mx, my, button);
        String e = button == 0 ? at(mx, my) : null;
        if (e == null) {
            return;
        }
        if (!cfg().blockEspBlocks.remove(e)) {
            cfg().blockEspBlocks.add(e);
        }
        cfg().save();
        BlockEsp.INSTANCE.rescan();
        this.mc.getSoundHandler().playSound(PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int rows = (offered.size() + COLS - 1) / COLS;
            scroll = Math.max(0, Math.min(Math.max(0, rows - ROWS), scroll + (wheel < 0 ? 1 : -1)));
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        screenIntro.begin(this.width, this.height, mouseX, mouseY);
        Style.card(this.width, this.height);
        int cx = this.width / 2, cy = this.height / 2;
        drawCenteredString(this.fontRendererObj, Lang.t("Blok ESP"), cx, cy - 106, ThemeKey.TEXT.get());
        drawCenteredString(this.fontRendererObj, Lang.t("Klik på dem du vil se. Det i din taske er med."), cx, cy - 93, ThemeKey.TEXT_DIM.get());

        for (int i = 0; i < ROWS * COLS; i++) {
            int n = i + scroll * COLS;
            int x = left() + i % COLS * CELL, y = top() + i / COLS * CELL;
            String e = n < offered.size() ? offered.get(n) : null;
            boolean on = e != null && cfg().blockEspBlocks.contains(e);
            boolean hover = e != null && e.equals(at(mouseX, mouseY));
            ItemStack s = DropList.stackOf(e);
            int color = s == null || BlockEsp.blocksOf(s.getItem()).isEmpty() ? ThemeKey.SLOT.get()
                    : BlockEsp.colorOf(BlockEsp.blocksOf(s.getItem()).get(0));
            Gui.drawRect(x + 1, y + 1, x + CELL - 1, y + CELL - 1,
                    on ? 0x66000000 | color : (hover ? 0x44000000 | ThemeKey.SLOT.get() : 0x22000000 | ThemeKey.SLOT.get()));
            if (s == null) {
                continue;
            }
            GlStateManager.enableRescaleNormal();
            RenderHelper.enableGUIStandardItemLighting();
            GlStateManager.enableDepth();
            this.itemRender.renderItemAndEffectIntoGUI(s, x + 2, y + 2);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
            GlStateManager.disableLighting();
            GlStateManager.disableDepth();
            if (on) {
                // The same colour it has in the world.
                Style.drawOutline(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0xFF000000 | color);
            }
            GlStateManager.enableDepth();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        screenIntro.end();

        ItemStack s = DropList.stackOf(at(mouseX, mouseY));
        if (s != null) {
            boolean on = cfg().blockEspBlocks.contains(at(mouseX, mouseY));
            drawHoveringText(Arrays.asList(s.getDisplayName(), on ? EnumChatFormatting.GREEN + Lang.t("Bliver vist")
                    : EnumChatFormatting.GRAY + Lang.t("Klik for at vise den")), mouseX, mouseY, this.fontRendererObj);
            GlStateManager.disableLighting();
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
