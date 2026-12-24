package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import org.lwjgl.input.Keyboard;

/**
 * Sets a mine up one place at a time, out in the world: the area, the pickaxe sign,
 * the bin, and where iron goes. AutoMine takes the clicks as it always has, and tells
 * this when a place has been picked. A small card at the top says what is next.
 */
public class MineGuide {

    private static final int[] MODES = {AutoMine.PICK_AREA, AutoMine.PICK_SHOP, AutoMine.PICK_DEPOSIT, AutoMine.PICK_IRON};
    private static final String[] NAMES = {"Område", "Hakke-skilt", "Skraldespand", "Jern-sted"};
    private static final String[] TELL = {"Højreklik et hjørne af minen.", "Højreklik skiltet hvor du køber hakker.",
            "Højreklik skraldespanden. Er der ingen, så spring over.", "Højreklik kisten eller stedet til jern."};

    /** Which of the four, or -1 when it is not running. */
    private static int at = -1;

    static boolean on() {
        return at >= 0;
    }

    static void start() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c.autoMineEnabled) {
            c.autoMineEnabled = false; // it would turn the view while you aim
            c.save();
        }
        Minecraft.getMinecraft().displayGuiScreen(null);
        go(0);
    }

    static void stop() {
        if (on()) {
            at = -1;
            AutoMine.cancelPick();
        }
    }

    private static void go(int step) {
        at = step;
        if (step < MODES.length) {
            AutoMine.cancelPick();
            AutoMine.pickMode = MODES[step];
            return;
        }
        at = -1;
        AutoMine.cancelPick();
        MineProfile p = MassiveOsFreakyAddons.config.activeMineProfile();
        Toasts.say("§a[Auto Mine] \"" + p.displayName() + "\" er klar. " + p.configuredCount() + " af 4 steder er sat.");
    }

    /** A place was picked in the world. */
    static void picked() {
        if (on()) {
            go(at + 1);
        }
    }

    private static boolean isSet(MineProfile p, int step) {
        return step == 0 ? p.areaSet : step == 1 ? p.shopSet : step == 2 ? p.depositSet : p.ironSet;
    }

    /** The area is the one thing a mine cannot do without. */
    static boolean canSkip(MineProfile p, int step) {
        return step != 0 || p.areaSet;
    }

    static void skip() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        MineProfile p = c.activeMineProfile();
        if (!on() || !canSkip(p, at)) {
            return;
        }
        if (at == 2 && !p.depositSet) {
            p.clearDeposit(); // no bin here: the junk goes on the ground
            c.save();
        }
        go(at + 1);
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent event) {
        if (!on() || !Keyboard.getEventKeyState() || Minecraft.getMinecraft().currentScreen != null) {
            return;
        }
        int key = Keyboard.getEventKey();
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            skip();
        } else if (key == Keyboard.KEY_BACK) {
            stop();
            Toasts.say("§e[Auto Mine] Guiden er stoppet. Det du har sat, er gemt.");
        }
    }

    private final HubGl canvas = new HubGl();

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !on() || mc.thePlayer == null
                || mc.currentScreen != null && Sheet.watch == null) {
            return;
        }
        if (AutoMine.pickMode != MODES[at]) {
            at = -1; // something else is being picked, from the window
            return;
        }
        ScaledResolution sr = new ScaledResolution(mc);
        canvas.begin(mc.fontRendererObj, sr.getScaleFactor());
        draw(canvas, sr.getScaledWidth(), sr.getScaledHeight(), at, MassiveOsFreakyAddons.config.activeMineProfile(), AutoMine.hasCorner());
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    static String[] lines(int step, MineProfile p, boolean corner) {
        String tell = step == 0 && corner ? "Højreklik det modsatte hjørne." : TELL[step];
        String keys = !canSkip(p, step) ? "Backspace: stop"
                : isSet(p, step) ? "Enter: behold det der er sat   Backspace: stop" : "Enter: spring over   Backspace: stop";
        return new String[] {Lang.t("Trin " + (step + 1) + " af 4") + "  " + Lang.t(NAMES[step]), Lang.t(tell), Lang.t(keys)};
    }

    static void draw(HubCanvas c, int screen, int tall, int step, MineProfile p, boolean corner) {
        Sheet card = sheet(c, step, p, corner);
        int w = card.needW(Size.GUIDE_W.get()), h = card.needH(Size.GUIDE_H.get());
        card.draw(Part.GUIDE.on(new Box(0, 0, screen, tall), w, h));
    }

    static Sheet sheet(HubCanvas c, int step, MineProfile p, boolean corner) {
        String[] s = lines(step, p, corner);
        return new Sheet(c, Surface.GUIDE).name("trin", s[0]).name("besked", s[1]).name("taster", s[2])
                .card(Part.GUIDE_CARD, 0xF0000000 | ThemeKey.WINDOW.get())
                .text(Part.GUIDE_STEP, s[0], ThemeKey.TEXT.get())
                .text(Part.GUIDE_TELL, s[1], ThemeKey.TEXT.get())
                .text(Part.GUIDE_KEYS, s[2], ThemeKey.TEXT_DIM.get())
                .add(Part.GUIDE_BAR, 0, 0, b -> {
                    int part = (b.w - 9) / 4;
                    for (int i = 0; i < 4; i++) {
                        c.rect(b.x + i * (part + 3), b.y, part, b.h, i <= step ? Style.getAccentColor() : ThemeKey.STEP.get());
                    }
                });
    }
}
