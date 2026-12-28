package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;

/**
 * The mod's window, in the game. HubUi decides what goes where; this gives it
 * the mouse, the keys and something to draw on. There is only one HubUi, so
 * the window comes back on the page it was left on.
 */
public class GuiHub extends GuiScreen {

    private static final HubUi UI = new HubUi(() -> Minecraft.getMinecraft().displayGuiScreen(null));
    private final HubGl canvas = new HubGl();

    /** Drawn in the standard look for as long as it is open. The theme is still the one that is chosen. */
    boolean plain;

    public GuiHub() {
        UI.opened();
    }

    /** Open on a feature: the name as it is written in the list. */
    public GuiHub(String feature) {
        this(feature, null);
    }

    public GuiHub(String feature, String tab) {
        this();
        UI.open(feature, tab);
    }

    static HubUi ui() {
        return UI;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        if (plain) {
            new Theme("Standard").use();
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        UI.blur();
        if (plain) {
            ThemeStore.now().use();
        }
    }

    /**
     * How much bigger than the rest of the game's GUI the window is drawn. Whole
     * pixels on the monitor only, or the letters go uneven. On a screen too
     * small for the window it is drawn smaller instead, so it all still fits.
     */
    private float fit() {
        int factor = new ScaledResolution(this.mc).getScaleFactor();
        float most = Math.min(this.mc.displayWidth / (Size.WINDOW_W.get() + 12f), this.mc.displayHeight / (Size.WINDOW_H.get() + 12f));
        int size = MassiveOsFreakyAddons.config.hubSize;
        int pixels = size == 0 ? factor : Math.max(factor, (int) (size == 1 ? most * 0.8f : most));
        return Math.min(pixels / (float) factor, Math.min(this.width / (HubUi.MIN_W + 12f), this.height / (HubUi.MIN_H + 12f)));
    }

    // ------------------------------------------------------------ dragging the boxes on the screen

    /** The box being dragged, while the button is held on it. */
    private HudSpots.Spot dragging;
    private int dragX, dragY;
    /** How far the window has gone down and out of the way: 0 is in place, 1 is gone. */
    private float away;
    private long lastFrame;

    private void slide() {
        long now = Minecraft.getSystemTime();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float target = dragging != null ? 1f : 0f;
        boolean motion = MassiveOsFreakyAddons.config.hubMotion && Feel.live.style != Feel.Style.NONE;
        away = !motion ? target : away + (target - away) * Math.min(1f, dt * 18f * Feel.live.part(Feel.N.SPEED));
        if (Math.abs(target - away) < 0.002f) {
            away = target;
        }
    }

    private void moveDragged(int mouseX, int mouseY) {
        int w = dragging.w(), h = dragging.h();
        int nx = mouseX - dragX, ny = mouseY - dragY;
        // Held to the edges and the middle when close, as in the box editor.
        if (Math.abs(nx - 4) <= 6) nx = 4;
        else if (Math.abs(nx - (this.width - w - 4)) <= 6) nx = this.width - w - 4;
        else if (Math.abs(nx - (this.width - w) / 2) <= 6) nx = (this.width - w) / 2;
        if (Math.abs(ny - 4) <= 6) ny = 4;
        else if (Math.abs(ny - (this.height - h - 4)) <= 6) ny = this.height - h - 4;
        else if (Math.abs(ny - (this.height - h) / 2) <= 6) ny = (this.height - h) / 2;
        nx = Math.max(0, Math.min(this.width - w, nx));
        ny = Math.max(0, Math.min(this.height - h, ny));
        dragging.mover.to(nx, ny);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long held) {
        if (dragging != null) {
            moveDragged(mouseX, mouseY);
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        super.mouseReleased(mouseX, mouseY, state);
        if (dragging != null) {
            moveDragged(mouseX, mouseY);
            dragging = null;
            MassiveOsFreakyAddons.config.save();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        slide();
        float k = fit();
        int hubX = (int) (mouseX / k), hubY = (int) (mouseY / k);
        HudSpots.Spot over = dragging != null ? dragging
                : away == 0f && !UI.insideAny(hubX, hubY) ? HudSpots.at(mouseX, mouseY) : null;
        UI.away = away;
        if (away >= 0.999f) {
            outline(over);
            return;
        }
        GlStateManager.pushMatrix();
        GlStateManager.scale(k, k, 1f);
        canvas.begin(this.fontRendererObj, k * new ScaledResolution(this.mc).getScaleFactor());
        try {
            UI.draw(canvas, Math.round(this.width / k), Math.round(this.height / k), (int) (mouseX / k),
                    (int) (mouseY / k), Minecraft.getSystemTime());
        } finally {
            canvas.unclip();
            GlStateManager.popMatrix();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
        outline(over);
    }

    /**
     * Shows that a box can be taken hold of: a thin line round it and its name
     * on a small tag. Held, the line takes the accent colour, and a faint line
     * marks the middle of the screen when the box sits on it.
     */
    private void outline(HudSpots.Spot over) {
        if (over == null) {
            return;
        }
        int accent = 0xFF000000 | Style.getAccentColor();
        boolean held = dragging != null;
        if (held) {
            int cx = over.left + over.w() / 2, cy = over.top + over.h() / 2;
            if (Math.abs(cx - this.width / 2) <= 1) {
                drawRect(this.width / 2, 0, this.width / 2 + 1, this.height, 0x44000000 | ThemeKey.GUIDE.get());
            }
            if (Math.abs(cy - this.height / 2) <= 1) {
                drawRect(0, this.height / 2, this.width, this.height / 2 + 1, 0x44000000 | ThemeKey.GUIDE.get());
            }
        }
        Style.drawOutline(over.left - 1, over.top - 1, over.right + 1, over.bottom + 1, held ? accent : 0x88000000 | ThemeKey.GUIDE.get());
        String label = Lang.t(over.name) + (held ? "" : "  " + Lang.t("Hold for at flytte"));
        int lw = FontGl.now().getStringWidth(label) + 8;
        int lx = Math.max(2, Math.min(this.width - lw - 2, over.left - 1));
        int ly = over.top - 14 >= 2 ? over.top - 14 : over.bottom + 3;
        Style.roundedRect(lx, ly, lx + lw, ly + 12, ThemeKey.GUIDE_LABEL.get());
        FontGl.now().drawString(label, lx + 4, ly + 2, held ? accent : ThemeKey.TEXT.get());
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        float k = fit();
        if (button == 0 && dragging == null && away == 0f && !UI.insideAny((int) (mouseX / k), (int) (mouseY / k))) {
            HudSpots.Spot s = HudSpots.at(mouseX, mouseY);
            if (s != null) {
                UI.blur();
                dragging = s;
                dragX = mouseX - s.left;
                dragY = mouseY - s.top;
                return; // the window goes down while it is moved, and comes back after
            }
        }
        if (dragging != null || away > 0f) {
            return;
        }
        if (button == 0 && UI.click((int) (mouseX / k), (int) (mouseY / k))) {
            SoundGl.click();
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            float k = fit();
            UI.wheel((int) (Mouse.getEventX() * this.width / this.mc.displayWidth / k),
                    (int) ((this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1) / k), wheel > 0 ? 1 : -1);
        }
    }

    @Override
    protected void keyTyped(char typed, int key) throws IOException {
        if (isCtrlKeyDown() && key == org.lwjgl.input.Keyboard.KEY_F) {
            UI.find();
            return;
        }
        if (isCtrlKeyDown() && key == org.lwjgl.input.Keyboard.KEY_A && UI.writing()) {
            UI.markAll();
            return;
        }
        if (UI.key(typed, key, isKeyComboCtrlV(key) ? getClipboardString() : null)) {
            return;
        }
        if (MassiveOsFreakyAddons.openMenuKey != null && key == MassiveOsFreakyAddons.openMenuKey.getKeyCode()) {
            this.mc.displayGuiScreen(null); // the key that opens it closes it
        } else if (isCtrlKeyDown() || !UI.typeToFind(typed, key)) {
            super.keyTyped(typed, key); // Esc
        }
    }

    /**
     * While the window is open, the chat and the scoreboard keep out of the way.
     * The scoreboard is taken out of its place on the side and put back after,
     * because LabyMod draws its own and pays no heed to the game's switch for it.
     */
    public static final class Focus {
        private net.minecraft.scoreboard.ScoreObjective saved;
        private net.minecraft.world.World savedIn;

        private static boolean hide() {
            Minecraft mc = Minecraft.getMinecraft();
            return mc.currentScreen instanceof GuiHub && MassiveOsFreakyAddons.config != null
                    && MassiveOsFreakyAddons.config.hubFocus;
        }

        private void sidebar() {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.theWorld == null) {
                saved = null;
                return;
            }
            net.minecraft.scoreboard.Scoreboard board = mc.theWorld.getScoreboard();
            if (hide()) {
                net.minecraft.scoreboard.ScoreObjective now = board.getObjectiveInDisplaySlot(1);
                if (now != null) {
                    saved = now; // the server may put up a new one while it is hidden
                    savedIn = mc.theWorld;
                    board.setObjectiveInDisplaySlot(1, null);
                }
            } else if (saved != null) {
                if (savedIn == mc.theWorld && board.getObjectiveInDisplaySlot(1) == null
                        && board.getObjective(saved.getName()) != null) {
                    board.setObjectiveInDisplaySlot(1, saved);
                }
                saved = null;
            }
        }

        @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
        public void onRenderTick(net.minecraftforge.fml.common.gameevent.TickEvent.RenderTickEvent e) {
            if (e.phase == net.minecraftforge.fml.common.gameevent.TickEvent.Phase.START) {
                try {
                    sidebar();
                } catch (Throwable ignored) {
                    saved = null;
                }
            }
        }

        @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
        public void onOverlay(net.minecraftforge.client.event.RenderGameOverlayEvent.Pre e) {
            if (e.type == net.minecraftforge.client.event.RenderGameOverlayEvent.ElementType.CHAT && hide()) {
                e.setCanceled(true);
            }
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
