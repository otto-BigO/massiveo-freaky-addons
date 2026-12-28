package com.otto.cellescanner;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Interactive HUD Editor with real HUD previews and 4-corner desktop window resizing!
 * Renders the REAL HUD content inside each box so you see exactly how it looks while
 * moving and scaling it (0.4x - 3.0x).
 */
public class GuiHudEditor extends GuiScreen {

    private final ScreenIntro screenIntro = new ScreenIntro();

    private static final int ID_RESET = 0;
    private static final int ID_BACK = 1;

    private final HubGl canvas = new HubGl();
    private final List<Hud> huds = new ArrayList<Hud>();
    private int draggingHud = -1;
    private int dragOffX, dragOffY;

    // Resizing state
    private int resizingHud = -1;
    private int resizingCorner = -1; // 0=TopLeft, 1=TopRight, 2=BottomLeft, 3=BottomRight
    private int initialMouseX, initialMouseY;
    private float initialScale;

    private abstract class Hud {
        final String name;

        Hud(String name) {
            this.name = name;
        }

        /** What the box has in the game, with something made up in it, drawn by the same code. */
        abstract Sheet sample();

        /** Never narrower than this. */
        int least() { return 0; }

        int baseW() { return sample().needW(least()); }
        int baseH() { return sample().needH(0); }

        abstract float getScale();
        abstract void setScale(float s);

        int w() { return (int) Math.max(30, baseW() * getScale()); }
        int h() { return (int) Math.max(20, baseH() * getScale()); }

        abstract int cfgX();
        abstract int cfgY();

        abstract void setPos(int x, int y);
        abstract void resetPosAndScale();

        abstract int defX(int screenW);
        abstract int defY(int screenH);

        void drawContent(int x, int y) {
            sample().draw(new Box(x, y, baseW(), baseH()));
        }

        int x() {
            int c = cfgX();
            return c >= 0 ? c : defX(width);
        }

        int y() {
            int c = cfgY();
            return c >= 0 ? c : defY(height);
        }
    }

    @Override
    public void initGui() {
        screenIntro.restart();
        this.buttonList.clear();
        huds.clear();
        canvas.begin(this.fontRendererObj, 1f);
        final CelleConfig cfg = MassiveOsFreakyAddons.config;

        // 1. Celle Scanner HUD
        huds.add(new Hud("Celle Scanner") {
            Sheet sample() {
                List<String> names = Arrays.asList("C12" + Lang.t(" (solgt)"), "C61" + Lang.t(" (til salg)"));
                List<String> times = Arrays.asList("0h 14m", Lang.t("Ledig nu"));
                int widest = 0;
                for (String s : Arrays.asList(names.get(0), names.get(1), times.get(0), times.get(1))) {
                    widest = Math.max(widest, canvas.textWidth(s));
                }
                return CelleHud.sheet(canvas, names, times, null, widest);
            }
            int least() { return Size.CELLE_W.get(); }
            float getScale() { return cfg.hudFontScale; }
            void setScale(float s) { cfg.hudFontScale = s; }
            int cfgX() { return cfg.hudX; }
            int cfgY() { return cfg.hudY; }
            void setPos(int x, int y) { cfg.hudX = x; cfg.hudY = y; }
            void resetPosAndScale() { cfg.hudX = 10; cfg.hudY = 10; cfg.hudFontScale = 1.0f; }
            int defX(int sw) { return 10; }
            int defY(int sh) { return 10; }
        });

        // 3. Rustnings-HUD
        huds.add(new Hud("Rustnings-HUD") {
            private final Item[] worn = {Items.diamond_helmet, Items.diamond_chestplate, Items.diamond_leggings, Items.diamond_boots};
            Sheet sample() { return null; } // four of them, one for each piece
            int baseW() { return Size.ARMOR_W.get(); }
            int baseH() { return Size.ARMOR_ROW.get() * 4; }
            float getScale() { return cfg.armorHudScale; }
            void setScale(float s) { cfg.armorHudScale = s; }
            int cfgX() { return cfg.armorHudX; }
            int cfgY() { return cfg.armorHudY; }
            void setPos(int x, int y) { cfg.armorHudX = x; cfg.armorHudY = y; }
            void resetPosAndScale() { cfg.armorHudX = 5; cfg.armorHudY = 140; cfg.armorHudScale = 1.0f; }
            int defX(int sw) { return 5; }
            int defY(int sh) { return 140; }

            void drawContent(int x, int y) {
                for (int i = 0; i < worn.length; i++) {
                    ItemStack s = new ItemStack(worn[i]);
                    s.setItemDamage(s.getMaxDamage() * i * 31 / 100); // the last one is nearly gone
                    ArmorHud.row(canvas, s, cfg.armorHudWarnPercent).draw(
                            new Box(x, y + i * Size.ARMOR_ROW.get(), baseW(), Size.ARMOR_ROW.get()));
                }
            }
        });

        // 4. Item-log
        huds.add(new Hud("Item-log") {
            Sheet sample() {
                return ItemPickupNotify.sheet(canvas, Arrays.asList(ItemPickupNotify.Entry.sample("Diamond Block", 1, ThemeKey.ITEM_RARE),
                        ItemPickupNotify.Entry.sample("Iron Ore", 64, ThemeKey.ITEM_GOOD)), System.currentTimeMillis());
            }
            float getScale() { return cfg.itemPickupScale; }
            void setScale(float s) { cfg.itemPickupScale = s; }
            int cfgX() { return cfg.itemPickupX != null ? cfg.itemPickupX : -1; }
            int cfgY() { return cfg.itemPickupY != null ? cfg.itemPickupY : -1; }
            void setPos(int x, int y) { cfg.itemPickupX = x; cfg.itemPickupY = y; }
            void resetPosAndScale() { cfg.itemPickupX = null; cfg.itemPickupY = null; cfg.itemPickupScale = 1.0f; }
            int defX(int sw) { return sw - w() - 4; }
            int defY(int sh) { return sh - h() - 4; }
        });

        // 5. PvP Mine
        huds.add(new Hud("PvP Mine") {
            Sheet sample() {
                return PvpMine.sheet(canvas, Lang.t("\u00a77Drop om: \u00a7f4:20"), Arrays.asList("Mads", "Freja_01"));
            }
            float getScale() { return cfg.pvpMineScale; }
            void setScale(float s) { cfg.pvpMineScale = s; }
            int cfgX() { return cfg.pvpMineX != null ? cfg.pvpMineX : -1; }
            int cfgY() { return cfg.pvpMineY != null ? cfg.pvpMineY : -1; }
            void setPos(int x, int y) { cfg.pvpMineX = x; cfg.pvpMineY = y; }
            void resetPosAndScale() { cfg.pvpMineX = null; cfg.pvpMineY = null; cfg.pvpMineScale = 1.0f; }
            int defX(int sw) { return 4; }
            int defY(int sh) { return sh - h() - 4; }
        });

        // The running bots
        huds.add(new Hud("Bots") {
            private final List<BotHud.Row> made = Arrays.asList(
                    new BotHud.Row("Auto Mine", "42 min", Lang.t("kører")),
                    new BotHud.Row("Farm Bot", "7 min", Lang.t("kører")));
            Sheet sample() { return null; } // drawn by BotHud itself
            int baseW() { return BotHud.size(canvas, made)[0]; }
            int baseH() { return BotHud.size(canvas, made)[1]; }
            float getScale() { return 1f; }
            void setScale(float s) { } // the bot box has one size
            int cfgX() { return cfg.botHudX != null ? cfg.botHudX : -1; }
            int cfgY() { return cfg.botHudY != null ? cfg.botHudY : -1; }
            void setPos(int x, int y) { cfg.botHudX = x; cfg.botHudY = y; }
            void resetPosAndScale() { cfg.botHudX = null; cfg.botHudY = null; }
            int defX(int sw) { return sw - w() - 8; }
            int defY(int sh) { return 8; }
            void drawContent(int x, int y) { BotHud.draw(canvas, made, x, y); }
        });

        // 6. Debug Overlay (F12)
        huds.add(new Hud("Debug Overlay (F12)") {
            Sheet sample() {
                return CelleHud.debug(canvas, "FPS: 144 (6.9 ms)", Lang.t("Hukommelse: 1024 / 4096 MB"), Lang.t("Ting i verden: 42"));
            }
            int least() { return Size.DEBUG_W.get(); }
            float getScale() { return cfg.debugScale; }
            void setScale(float s) { cfg.debugScale = s; }
            int cfgX() { return cfg.debugX; }
            int cfgY() { return cfg.debugY; }
            void setPos(int x, int y) { cfg.debugX = x; cfg.debugY = y; }
            void resetPosAndScale() { cfg.debugX = 6; cfg.debugY = 6; cfg.debugScale = 1.0f; }
            int defX(int sw) { return 6; }
            int defY(int sh) { return 6; }
        });

        int bw = 90;
        this.buttonList.add(new StyledButton(ID_RESET, this.width / 2 - bw - 4, this.height - 24, bw, 20, "Nulstil"));
        this.buttonList.add(new StyledButton(ID_BACK, this.width / 2 + 4, this.height - 24, bw, 20, "Tilbage"));
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int mouseX = Mouse.getEventX() * this.width / this.mc.displayWidth;
            int mouseY = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;

            int targetIdx = draggingHud >= 0 ? draggingHud : getHoveredHud(mouseX, mouseY);
            if (targetIdx >= 0) {
                Hud hud = huds.get(targetIdx);
                float curScale = hud.getScale();
                float newScale = wheel > 0 ? curScale + 0.1f : curScale - 0.1f;
                newScale = Math.max(0.4f, Math.min(3.0f, Math.round(newScale * 10f) / 10f));
                hud.setScale(newScale);
                MassiveOsFreakyAddons.config.save();
            }
        }
    }

    private int getHoveredHud(int mouseX, int mouseY) {
        for (int i = 0; i < huds.size(); i++) {
            Hud hud = huds.get(i);
            int hx = hud.x();
            int hy = hud.y();
            if (mouseX >= hx && mouseX <= hx + hud.w() && mouseY >= hy && mouseY <= hy + hud.h()) {
                return i;
            }
        }
        return -1;
    }

    /** Returns 0=TopLeft, 1=TopRight, 2=BottomLeft, 3=BottomRight, or -1 if no corner hit. */
    private int getHoveredCorner(Hud hud, int mouseX, int mouseY) {
        int hx = hud.x();
        int hy = hud.y();
        int hw = hud.w();
        int hh = hud.h();
        int r = 12; // corner hit radius

        if (mouseX >= hx && mouseX <= hx + r && mouseY >= hy && mouseY <= hy + r) return 0; // Top-Left
        if (mouseX >= hx + hw - r && mouseX <= hx + hw && mouseY >= hy && mouseY <= hy + r) return 1; // Top-Right
        if (mouseX >= hx && mouseX <= hx + r && mouseY >= hy + hh - r && mouseY <= hy + hh) return 2; // Bottom-Left
        if (mouseX >= hx + hw - r && mouseX <= hx + hw && mouseY >= hy + hh - r && mouseY <= hy + hh) return 3; // Bottom-Right

        return -1;
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == ID_RESET) {
            for (Hud hud : huds) {
                hud.resetPosAndScale();
            }
            MassiveOsFreakyAddons.config.save();
        } else if (button.id == ID_BACK) {
            CelleActions.openHub();
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton != 0) return;

        // Check corner handle hits first
        for (int i = 0; i < huds.size(); i++) {
            Hud hud = huds.get(i);
            int corner = getHoveredCorner(hud, mouseX, mouseY);
            if (corner >= 0) {
                resizingHud = i;
                resizingCorner = corner;
                initialMouseX = mouseX;
                initialMouseY = mouseY;
                initialScale = hud.getScale();
                return;
            }
        }

        // Check HUD box drag hits
        int targetIdx = getHoveredHud(mouseX, mouseY);
        if (targetIdx >= 0) {
            Hud hud = huds.get(targetIdx);
            draggingHud = targetIdx;
            dragOffX = mouseX - hud.x();
            dragOffY = mouseY - hud.y();
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        super.mouseReleased(mouseX, mouseY, state);
        if (draggingHud >= 0 || resizingHud >= 0) {
            MassiveOsFreakyAddons.config.save();
            draggingHud = -1;
            resizingHud = -1;
            resizingCorner = -1;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawRect(0, 0, this.width, this.height, ThemeKey.REPLY_SHADE.get());

        // Handle active corner resizing drag (Corrected scale direction for all 4 corners)
        if (resizingHud >= 0 && Mouse.isButtonDown(0)) {
            Hud hud = huds.get(resizingHud);
            int dx = mouseX - initialMouseX;
            int dy = mouseY - initialMouseY;

            float delta = 0f;
            switch (resizingCorner) {
                case 0: delta = (-dx - dy) * 0.006f; break; // TopLeft: dragging left/up increases scale
                case 1: delta = (dx - dy) * 0.006f; break;  // TopRight: dragging right/up increases scale
                case 2: delta = (-dx + dy) * 0.006f; break; // BottomLeft: dragging left/down increases scale
                case 3: delta = (dx + dy) * 0.006f; break;  // BottomRight: dragging right/down increases scale
            }

            float newScale = initialScale + delta;
            newScale = Math.max(0.4f, Math.min(3.0f, Math.round(newScale * 20f) / 20f));
            hud.setScale(newScale);
        }

        int guideX = -1;
        int guideY = -1;

        if (draggingHud >= 0) {
            Hud hud = huds.get(draggingHud);
            int nx = mouseX - dragOffX;
            int ny = mouseY - dragOffY;
            int w = hud.w();
            int h = hud.h();

            boolean snappedX = false;
            boolean snappedY = false;

            // Snap to screen edges (4px padding)
            if (Math.abs(nx - 4) <= 6) { nx = 4; snappedX = true; }
            else if (Math.abs(nx - (this.width - w - 4)) <= 6) { nx = this.width - w - 4; snappedX = true; }

            if (Math.abs(ny - 4) <= 6) { ny = 4; snappedY = true; }
            else if (Math.abs(ny - (this.height - h - 4)) <= 6) { ny = this.height - h - 4; snappedY = true; }

            // Snap to screen centers
            int centerX = this.width / 2 - w / 2;
            if (!snappedX && Math.abs(nx - centerX) <= 6) { nx = centerX; snappedX = true; guideX = this.width / 2; }

            int centerY = this.height / 2 - h / 2;
            if (!snappedY && Math.abs(ny - centerY) <= 6) { ny = centerY; snappedY = true; guideY = this.height / 2; }

            nx = clamp(nx, 0, this.width - w);
            ny = clamp(ny, 0, this.height - h);
            hud.setPos(nx, ny);
        }

        // Draw guide lines
        if (guideX >= 0) drawRect(guideX, 0, guideX + 1, this.height, 0x66000000 | ThemeKey.GUIDE.get());
        if (guideY >= 0) drawRect(0, guideY, this.width, guideY + 1, 0x66000000 | ThemeKey.GUIDE.get());

        drawCenteredString(FontGl.now(), Lang.t("Træk en boks for at flytte den, og i et hjørne for at gøre den større."), this.width / 2, 8, ThemeKey.TEXT.get());

        int accent = Style.getAccentColor();

        for (int i = 0; i < huds.size(); i++) {
            Hud hud = huds.get(i);
            int hx = hud.x();
            int hy = hud.y();
            float scale = hud.getScale();

            boolean active = draggingHud == i || resizingHud == i
                    || (draggingHud < 0 && resizingHud < 0 && mouseX >= hx && mouseX <= hx + hud.w() && mouseY >= hy && mouseY <= hy + hud.h());

            int hoveredCorner = (active || resizingHud == i) ? getHoveredCorner(hud, mouseX, mouseY) : -1;

            // Render REAL SCALED HUD CONTENT PREVIEW
            GL11.glPushMatrix();
            GL11.glScalef(scale, scale, 1.0f);
            int sx = (int) (hx / scale);
            int sy = (int) (hy / scale);

            hud.drawContent(sx, sy);
            GL11.glPopMatrix();

            // The frame and its four corners, on top
            int hw = hud.w();
            int hh = hud.h();
            Style.drawOutline(hx, hy, hx + hw, hy + hh, active ? accent : 0x55000000 | ThemeKey.GUIDE.get());
            drawCornerBracket(hx, hy, hx + hw, hy + hh, active ? 0xFF000000 | ThemeKey.GUIDE.get() : 0xDD000000 | ThemeKey.GUIDE.get(), hoveredCorner);

            FontGl.now().drawStringWithShadow(Lang.t(hud.name), hx + 2, Math.max(2, hy - 10), ThemeKey.HUD_DIM.get());

            // Small scale badge at top-right
            String scaleStr = String.format("%.1fx", scale);
            FontGl.now().drawStringWithShadow(scaleStr, hx + hw - FontGl.now().getStringWidth(scaleStr) - 4, hy + 4, active ? accent : ThemeKey.HUD_DIM.get());
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
        }

    private void drawCornerBracket(int x1, int y1, int x2, int y2, int color, int hoveredCorner) {
        int l = 8; // Bracket leg length
        int accent = Style.getAccentColor();

        // Top-Left ⌜
        int c0 = hoveredCorner == 0 ? accent : color;
        drawRect(x1 - 1, y1 - 1, x1 + l, y1 + 1, c0);
        drawRect(x1 - 1, y1 - 1, x1 + 1, y1 + l, c0);
        if (hoveredCorner == 0) drawRect(x1 - 2, y1 - 2, x1 + 4, y1 + 4, accent);

        // Top-Right ⌝
        int c1 = hoveredCorner == 1 ? accent : color;
        drawRect(x2 - l, y1 - 1, x2 + 1, y1 + 1, c1);
        drawRect(x2 - 1, y1 - 1, x2 + 1, y1 + l, c1);
        if (hoveredCorner == 1) drawRect(x2 - 4, y1 - 2, x2 + 2, y1 + 4, accent);

        // Bottom-Left ⌞
        int c2 = hoveredCorner == 2 ? accent : color;
        drawRect(x1 - 1, y2 - 1, x1 + l, y2 + 1, c2);
        drawRect(x1 - 1, y2 - l, x1 + 1, y2 + 1, c2);
        if (hoveredCorner == 2) drawRect(x1 - 2, y2 - 4, x1 + 4, y2 + 2, accent);

        // Bottom-Right ⌟
        int c3 = hoveredCorner == 3 ? accent : color;
        drawRect(x2 - l, y2 - 1, x2 + 1, y2 + 1, c3);
        drawRect(x2 - 1, y2 - l, x2 + 1, y2 + 1, c3);
        if (hoveredCorner == 3) drawRect(x2 - 4, y2 - 4, x2 + 2, y2 + 2, accent);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
