package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/** The Studio, in the game: StudioUi with a mouse, keys and something to draw on. There is one, so it comes back as it was left. */
public class GuiStudio extends GuiScreen {

    private static final Item[] WORN = {Items.diamond_helmet, Items.golden_chestplate, Items.diamond_leggings, Items.iron_boots};
    private static final int[] USED = {10, 60, 80, 95};
    private static final HubGl CANVAS = new HubGl();

    private static final SceneGl SCENE = new SceneGl();

    private static final StudioUi UI = new StudioUi(new StudioUi.Host() {
        @Override
        public void close() {
            Minecraft.getMinecraft().displayGuiScreen(new GuiHub());
        }

        @Override
        public StudioUi.Scene scene() {
            return SCENE;
        }

        @Override
        public void tryOut(Surface s) {
            Minecraft mc = Minecraft.getMinecraft();
            mc.displayGuiScreen(s == Surface.WINDOW || s == Surface.CARD ? new TryMenu() : new TryScreen());
        }

        @Override
        public List<StudioUi.Thing> things(String search) {
            return GameThings.find(search);
        }

        @Override
        public List<StudioUi.Thing> textures(String search) {
            return GameThings.textures(search);
        }

        @Override
        public void point() {
            PointMode.open();
        }

        @Override
        public void point(Consumer<List<String>> then) {
            Minecraft.getMinecraft().displayGuiScreen(new Pointing(then));
        }

        @Override
        public int coarse() {
            return BlocksGl.coarse();
        }

        @Override
        public void sharpen() {
            BlocksGl.sharpen();
        }

        @Override
        public File file() throws Exception {
            return FilePick.choose();
        }

        @Override
        public Film copied() throws Exception {
            return FilePick.pasted();
        }

        @Override
        public void folder(File f) {
            FileAsk.show(f);
        }

        @Override
        public File file(Extras.Kind k) throws Exception {
            return k == Extras.Kind.FONT ? FileAsk.choose("Vælg en skrift", "public.truetype-ttf-font", "*.ttf")
                    : FileAsk.choose("Vælg en lyd", FileAsk.OGG, "*.ogg");
        }

        @Override
        public void play(Feel.Use u) {
            SoundGl.hear(u);
        }
    }, GuiStudio::armour);

    private int lastX, lastY;
    private long lastClick;

    static void open() {
        UI.opened();
        if (ThemeStore.ids().size() == 1) {
            UI.start(); // the first time: something to choose from, and not an empty page
        }
        Minecraft.getMinecraft().displayGuiScreen(new GuiStudio());
    }

    /** On what has been clicked in the game. */
    static void open(PointMode.Target t) {
        UI.opened();
        int own = -1;
        Layout.Own[] put = Layout.live.own[t.on.ordinal()];
        for (int i = 0; i < put.length; i++) {
            own = put[i] == t.own ? i : own;
        }
        UI.at(t.on, t.part, own, t.key);
        Minecraft.getMinecraft().displayGuiScreen(new GuiStudio());
    }

    static StudioUi ui() {
        return UI;
    }

    /** Real items are drawn straight on the screen, and know nothing of the canvas. */
    private static void armour(ZoomCanvas c, int piece, Box at) {
        ItemStack s = new ItemStack(WORN[piece]);
        s.setItemDamage(s.getMaxDamage() * USED[piece] / 100);
        GlStateManager.pushMatrix();
        GlStateManager.translate(c.dx, c.dy, 0f);
        GlStateManager.color(1f, 1f, 1f, 1f);
        ArmorHud.row(CANVAS, s, 10).draw(at);
        GlStateManager.popMatrix();
    }

    /** How many pixels on the monitor one of the Studio's is: whole ones, and as large as leaves room for both sides. */
    private int pixels() {
        int most = Math.min(this.mc.displayWidth / StudioUi.WIDE, this.mc.displayHeight / 300);
        int least = this.mc.displayWidth >= 800 && this.mc.displayHeight >= 440 ? 2 : 1;
        return Math.max(least, Math.min(new ScaledResolution(this.mc).getScaleFactor(), most));
    }

    private int mouseX() {
        return Mouse.getEventX() / pixels();
    }

    private int mouseY() {
        return (this.mc.displayHeight - Mouse.getEventY() - 1) / pixels();
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        UI.closed();
        SCENE.free();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        int px = pixels();
        float k = px / (float) new ScaledResolution(this.mc).getScaleFactor();
        GlStateManager.pushMatrix();
        GlStateManager.scale(k, k, 1f);
        CANVAS.begin(this.fontRendererObj, px);
        SCENE.px = px;
        if (Mouse.isButtonDown(0)) {
            UI.follow(Mouse.getX() / px, (this.mc.displayHeight - Mouse.getY() - 1) / px, isAltKeyDown());
        }
        try {
            UI.draw(CANVAS, (this.mc.displayWidth + px - 1) / px, (this.mc.displayHeight + px - 1) / px, Mouse.getX() / px,
                    (this.mc.displayHeight - Mouse.getY() - 1) / px, Minecraft.getSystemTime(), px);
        } finally {
            CANVAS.unclip();
            GlStateManager.popMatrix();
            GlStateManager.disableBlend();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) throws IOException {
        if (button != 0) {
            return;
        }
        int mx = mouseX(), my = mouseY();
        long now = Minecraft.getSystemTime();
        boolean twice = now - lastClick < 300 && Math.abs(mx - lastX) < 3 && Math.abs(my - lastY) < 3;
        lastClick = twice ? 0 : now;
        lastX = mx;
        lastY = my;
        UI.click(mx, my, twice);
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long held) {
        UI.drag(mouseX(), mouseY(), isAltKeyDown());
    }

    @Override
    protected void mouseReleased(int x, int y, int button) {
        if (button == 0) {
            UI.release(mouseX(), mouseY());
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            UI.wheel(mouseX(), mouseY(), wheel > 0 ? 1 : -1);
        }
    }

    @Override
    protected void keyTyped(char typed, int key) throws IOException {
        if (!UI.key(typed, key, isCtrlKeyDown(), isShiftKeyDown(), isKeyComboCtrlV(key) ? getClipboardString() : null)
                && key == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(null);
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private static void back() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiStudio());
    }

    /** The world with a mouse, to click a block in. */
    static final class Pointing extends GuiScreen {
        private final Consumer<List<String>> then;

        Pointing(Consumer<List<String>> then) {
            this.then = then;
        }

        @Override
        public void drawScreen(int mouseX, int mouseY, float partialTicks) {
            String s = Lang.t("Klik på en blok. Esc: tilbage.");
            this.fontRendererObj.drawStringWithShadow(s, (this.width - this.fontRendererObj.getStringWidth(s)) / 2, 20, 0xFFFFFFFF);
            List<String> at = GameThings.at(Mouse.getX(), Mouse.getY());
            if (!at.isEmpty()) {
                this.fontRendererObj.drawStringWithShadow(GamePage.name(at.get(0)), mouseX + 10, mouseY - 4, 0xFFFFFFFF);
            }
        }

        @Override
        protected void mouseClicked(int x, int y, int button) {
            if (button == 0) {
                List<String> at = GameThings.at(Mouse.getEventX(), Mouse.getEventY());
                back();
                then.accept(at);
            }
        }

        @Override
        protected void keyTyped(char typed, int key) {
            if (key == Keyboard.KEY_ESCAPE) {
                back();
            }
        }

        @Override
        public boolean doesGuiPauseGame() {
            return false;
        }
    }

    /** The real window, with Esc back to the Studio. */
    private static final class TryMenu extends GuiHub {
        @Override
        protected void keyTyped(char typed, int key) throws IOException {
            if (key == Keyboard.KEY_ESCAPE) {
                back();
            } else {
                super.keyTyped(typed, key);
            }
        }
    }

    /** The game itself, with the boxes that are on and a bubble. */
    private static final class TryScreen extends GuiScreen {
        @Override
        public void initGui() {
            Toasts.show("Auto Mine", "Sådan ser den ud.");
        }

        @Override
        public void drawScreen(int mouseX, int mouseY, float partialTicks) {
            String s = Lang.t("Esc: tilbage til Theme Studio");
            this.fontRendererObj.drawStringWithShadow(s, (this.width - this.fontRendererObj.getStringWidth(s)) / 2, this.height - 60, 0xFFFFFFFF);
        }

        @Override
        protected void keyTyped(char typed, int key) {
            if (key == Keyboard.KEY_ESCAPE) {
                back();
            }
        }

        @Override
        public boolean doesGuiPauseGame() {
            return false;
        }
    }
}
