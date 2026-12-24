package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * The game with a mouse: click a bubble, a box, a heart, a block or the sky, and
 * the Studio opens on exactly that. What the mod draws says itself where it is,
 * since all of it goes through {@link Sheet}.
 */
public final class PointMode extends GuiScreen {

    /** The bubble that is put up to be clicked. */
    private static final String MINE = "Peg på noget";

    /** Something that can be clicked, and where it is on the screen in GUI pixels. */
    static final class Target {
        final String name;
        final Surface on;
        final Part part;
        final Layout.Own own;
        /** A block or a part of the game's own screen, for those surfaces. */
        final String key;
        final Box at;

        private Target(String name, Surface on, Part part, Layout.Own own, String key, Box at) {
            this.name = name;
            this.on = on;
            this.part = part;
            this.own = own;
            this.key = key;
            this.at = at;
        }

        void open() {
            Toasts.drop(MINE);
            GuiStudio.open(this);
        }
    }

    /** Listens to what is drawn, one picture at a time. */
    private static final class Watch extends ArrayList<Sheet.Seen> {
        private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
        private static final IntBuffer CLIP = BufferUtils.createIntBuffer(16);
        final List<Target> all = new ArrayList<Target>();

        @Override
        public boolean add(Sheet.Seen s) {
            Surface on = s.part != null ? s.part.surface : s.own.on;
            Box b = screen(s.box);
            if (b != null) {
                all.add(new Target(StudioNames.of(on) + ": " + (s.part != null ? StudioNames.of(s.part) : Lang.t("Dit eget")), on, s.part, s.own, null, b));
            }
            return true;
        }

        /** Where it ends up, wherever what draws it has moved it to. Null when it is scrolled out of sight. */
        private static Box screen(Box b) {
            MATRIX.clear();
            GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX);
            float kx = MATRIX.get(0), ky = MATRIX.get(5), dx = MATRIX.get(12), dy = MATRIX.get(13);
            float x0 = b.x * kx + dx, y0 = b.y * ky + dy, x1 = (b.x + b.w) * kx + dx, y1 = (b.y + b.h) * ky + dy;
            if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) {
                Minecraft mc = Minecraft.getMinecraft();
                float f = new ScaledResolution(mc).getScaleFactor();
                CLIP.clear();
                GL11.glGetInteger(GL11.GL_SCISSOR_BOX, CLIP);
                float top = (mc.displayHeight - CLIP.get(1) - CLIP.get(3)) / f;
                x0 = Math.max(x0, CLIP.get(0) / f);
                x1 = Math.min(x1, (CLIP.get(0) + CLIP.get(2)) / f);
                y0 = Math.max(y0, top);
                y1 = Math.min(y1, top + CLIP.get(3) / f);
            }
            int l = Math.round(x0), t = Math.round(y0), r = Math.round(x1), u = Math.round(y1);
            return r - l < 1 || u - t < 1 ? null : new Box(l, t, r - l, u - t);
        }
    }

    /** The picture before this one, which is whole. The one being drawn is what is listened to. */
    private static Watch whole = new Watch();
    private static final HubGl CANVAS = new HubGl();

    /** A new picture begins. */
    private static void next() {
        whole = Sheet.watch instanceof Watch ? (Watch) Sheet.watch : new Watch();
        Sheet.watch = new Watch();
    }

    private static void stop() {
        Sheet.watch = null;
        whole = new Watch();
    }

    static void open() {
        Toasts.show(MINE, "Klik på mig, og ret boblerne.");
        Minecraft.getMinecraft().displayGuiScreen(new PointMode());
    }

    /** The one on top there of what the mod draws. */
    static Target drawn(int x, int y) {
        for (int i = whole.all.size() - 1; i >= 0; i--) {
            Target t = whole.all.get(i);
            if (t.at.has(x, y)) {
                return t;
            }
        }
        return null;
    }

    /** What is there, or null for something that cannot be changed. */
    Target at(int x, int y) {
        Target t = drawn(x, y);
        if (t == null) {
            t = slot(x, y);
        }
        if (t != null) {
            return t;
        }
        int f = new ScaledResolution(this.mc).getScaleFactor(), px = x * f + f / 2, py = this.mc.displayHeight - y * f - f / 2 - 1;
        List<String> block = GameThings.at(px, py);
        if (!block.isEmpty()) {
            return new Target(GamePage.name(block.get(0)), Surface.BLOCKS, null, null, block.get(0), null);
        }
        return GameThings.sky(px, py) ? new Target(StudioNames.of(Surface.SKY), Surface.SKY, null, null, null, null) : null;
    }

    /** The game's own things at the bottom and in the middle. */
    private Target slot(int x, int y) {
        int cx = this.width / 2, h = this.height;
        boolean alive = this.mc.playerController != null && this.mc.playerController.shouldDrawHUD();
        Target t = slot(Game.Slot.CROSSHAIR, new Box(cx - 8, h / 2 - 8, 16, 16), x, y);
        int on = this.mc.thePlayer == null ? 0 : this.mc.thePlayer.inventory.currentItem;
        t = t != null ? t : slot(Game.Slot.CHOSEN, new Box(cx - 92 + on * 20, h - 23, 24, 23), x, y);
        t = t != null ? t : slot(Game.Slot.HOTBAR, new Box(cx - 91, h - 22, 182, 22), x, y);
        if (alive && t == null) {
            t = slot(Game.Slot.XP_FULL, new Box(cx - 91, h - 29, 182, 5), x, y);
            t = t != null ? t : slot(Game.Slot.HEART, new Box(cx - 91, h - 39, 81, 9), x, y);
            t = t != null ? t : slot(Game.Slot.FOOD, new Box(cx + 10, h - 39, 81, 9), x, y);
            t = t != null || this.mc.thePlayer.getTotalArmorValue() == 0 ? t : slot(Game.Slot.ARMOUR, new Box(cx - 91, h - 49, 81, 9), x, y);
        }
        return t;
    }

    private static Target slot(Game.Slot s, Box at, int x, int y) {
        return at.has(x, y) ? new Target(StudioNames.of(s), Surface.PLAYING, null, null, s.key, at) : null;
    }

    // ---- the screen

    @Override
    public void initGui() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @Override
    public void setWorldAndResolution(Minecraft mc, int w, int h) {
        MinecraftForge.EVENT_BUS.unregister(this); // a window that changes size starts it once more
        super.setWorldAndResolution(mc, w, h);
    }

    @Override
    public void onGuiClosed() {
        MinecraftForge.EVENT_BUS.unregister(this);
        stop();
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Pre e) {
        if (e.type == RenderGameOverlayEvent.ElementType.ALL) {
            next();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        mark(this, at(mouseX, mouseY), mouseX, mouseY, Lang.t("Klik på det, du vil rette."),
                key() + ": " + Lang.t("menuen") + "   Esc: " + Lang.t("tilbage"));
    }

    private static String key() {
        return net.minecraft.client.settings.GameSettings.getKeyDisplayString(MassiveOsFreakyAddons.openMenuKey.getKeyCode());
    }

    /** A line round what the mouse is on, what it is called beside the mouse, and how it is done at the top. */
    private static void mark(GuiScreen on, Target t, int mx, int my, String how, String keys) {
        Minecraft mc = Minecraft.getMinecraft();
        CANVAS.begin(mc.fontRendererObj, new ScaledResolution(mc).getScaleFactor());
        List<Sheet.Seen> watch = Sheet.watch;
        Sheet.watch = null;
        GlStateManager.pushMatrix();
        GlStateManager.translate(0f, 0f, 400f); // over the bubbles too
        new Theme("Standard").during(() -> {
            if (t != null && t.at != null) {
                Sheet.frame(CANVAS, t.at.x - 2, t.at.y - 2, t.at.w + 4, t.at.h + 4, 0x90000000);
                Sheet.frame(CANVAS, t.at.x - 1, t.at.y - 1, t.at.w + 2, t.at.h + 2, 0xFF000000 | ThemeKey.TEXT.get());
            }
            int wide = Math.max(CANVAS.textWidth(how), CANVAS.textWidth(keys)) + 16, x = (on.width - wide) / 2;
            if (t == null || t.at == null || (on instanceof Menu ? t.at.y + t.at.h < on.height - 32 : t.at.y > 32)) {
                int y = on instanceof Menu ? on.height - 29 : 4; // what the window has at the top is of more use than its last line
                plate(x, y, wide, 25);
                CANVAS.text(how, x + (wide - CANVAS.textWidth(how)) / 2, y + 4, ThemeKey.TEXT.get());
                CANVAS.text(keys, x + (wide - CANVAS.textWidth(keys)) / 2, y + 14, ThemeKey.TEXT_DIM.get());
            }
            if (t != null) {
                int w = CANVAS.textWidth(t.name) + 13, tx = Math.max(2, Math.min(on.width - w - 2, mx + 10)), ty = my > on.height - 24 ? my - 20 : my + 8;
                plate(tx, ty, w, 14);
                CANVAS.rect(tx, ty, 2, 14, 0xFF000000 | Style.getAccentColor());
                CANVAS.text(t.name, tx + 7, ty + 3, ThemeKey.TEXT.get());
            }
        });
        GlStateManager.popMatrix();
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
        Sheet.watch = watch;
    }

    private static void plate(int x, int y, int w, int h) {
        CANVAS.rect(x, y, w, h, 0xE8000000 | ThemeKey.WINDOW.get() & 0xFFFFFF);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        Target t = button == 0 ? at(x, y) : null;
        if (t != null) {
            t.open();
        }
    }

    @Override
    protected void keyTyped(char typed, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            Toasts.drop(MINE);
            this.mc.displayGuiScreen(null);
        } else if (key == MassiveOsFreakyAddons.openMenuKey.getKeyCode()) {
            this.mc.displayGuiScreen(new Menu());
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /** The same with the mod's own window, as it was left. */
    static final class Menu extends GuiHub {

        @Override
        public void drawScreen(int x, int y, float partialTicks) {
            next();
            super.drawScreen(x, y, partialTicks);
            mark(this, drawn(x, y), x, y, Lang.t("Klik på det, du vil rette."), Lang.t("Højreklik: gå ind") + "   Esc: " + Lang.t("tilbage"));
        }

        @Override
        protected void mouseClicked(int x, int y, int button) throws IOException {
            boolean asking = !MassiveOsFreakyAddons.config.riskSeen; // that has to be answered first
            Target t = button == 0 && !asking ? drawn(x, y) : null;
            if (t != null) {
                t.open();
            } else if (button == 1 || asking) {
                super.mouseClicked(x, y, 0);
            }
        }

        @Override
        protected void keyTyped(char typed, int key) throws IOException {
            if (key == Keyboard.KEY_ESCAPE) {
                this.mc.displayGuiScreen(new PointMode());
            } else {
                super.keyTyped(typed, key);
            }
        }

        @Override
        public void onGuiClosed() {
            super.onGuiClosed();
            stop();
        }
    }
}
