package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything the mod has to say, in bubbles at the bottom right instead of in
 * the chat. With "Beskeder" switched off it is written in the chat after all,
 * so nothing that matters is lost. Only lists somebody typed a command to get
 * go straight to the chat (CelleActions.list).
 */
public final class Toasts {

    static final Bubbles UP = new Bubbles();
    private final HubGl canvas = new HubGl();
    private static int heard;

    private static boolean on() {
        return MassiveOsFreakyAddons.config != null && MassiveOsFreakyAddons.config.toastsEnabled;
    }

    /** Written like a line in the chat: a colour (red is a warning), "[name]" or "name:", and the text. */
    public static void say(String danish) {
        Background.heard(danish);
        if (on()) {
            UP.say(Lang.t(danish), System.currentTimeMillis());
        } else {
            chat(danish);
        }
    }

    static void chat(String danish) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(Lang.chat(danish));
        }
    }

    /** One bubble for this title: a new text replaces the one that is up. */
    public static void show(String title, String... texts) {
        if (on()) {
            put(title, false, texts);
            return;
        }
        StringBuilder line = new StringBuilder("§b[" + Lang.t(title) + "]§r");
        for (String s : texts) {
            line.append(' ').append(Lang.t(s));
        }
        chat(line.toString());
    }

    /** Takes that one away again. */
    static void drop(String title) {
        UP.drop(Lang.t(title));
    }

    /** The same, with a figure beside the text. */
    static void show(String title, Bubbles.Figure figure, String... texts) {
        if (!on()) {
            show(title, texts);
            return;
        }
        List<String> lines = new ArrayList<String>();
        for (String s : texts) {
            lines.add(Lang.t(s));
        }
        UP.show(Lang.t(title), lines, false, figure, System.currentTimeMillis());
    }

    /** The same, and with more lines that show when the bubble is clicked in a menu. */
    static void show(String title, Bubbles.Figure figure, String[] texts, String[] more) {
        if (!on()) {
            show(title, texts);
            return;
        }
        List<String> lines = new ArrayList<String>();
        for (String s : texts) {
            lines.add(Lang.t(s));
        }
        List<String> extra = new ArrayList<String>();
        for (String s : more) {
            extra.add(Lang.t(s));
        }
        UP.show(Lang.t(title), lines, false, figure, extra, System.currentTimeMillis());
    }

    /** A bubble that runs something when it is clicked, such as answering a message. */
    static void act(String title, String text, Runnable action) {
        UP.act(title, java.util.Collections.singletonList(text), action, 20000L, System.currentTimeMillis());
    }

    /** A message from somebody, with their head beside it. Answered with a click. */
    static void message(String title, Bubbles.Figure head, String text, Runnable action) {
        UP.act(title, java.util.Collections.singletonList(text), head, action, null, 20000L, System.currentTimeMillis());
    }

    /** A bubble with a figure that opens something when clicked in a menu. */
    static void act(String title, Bubbles.Figure figure, String[] texts, String hint, Runnable action) {
        if (!on()) {
            show(title, texts);
            return;
        }
        List<String> lines = new ArrayList<String>();
        for (String s : texts) {
            lines.add(Lang.t(s));
        }
        UP.act(Lang.t(title), lines, figure, action, Lang.t(hint), 30000L, System.currentTimeMillis());
    }

    /** Something to react to: it stays longer and is marked in the warning colour. */
    public static void warn(String title, String... texts) {
        if (on()) {
            put(title, true, texts);
            return;
        }
        StringBuilder line = new StringBuilder("§c[" + Lang.t(title) + "]§r");
        for (String s : texts) {
            line.append(' ').append(Lang.t(s));
        }
        chat(line.toString());
    }

    private static void put(String title, boolean warn, String[] texts) {
        List<String> lines = new ArrayList<String>();
        for (String s : texts) {
            lines.add(Lang.t(s));
        }
        UP.show(Lang.t(title), lines, warn, System.currentTimeMillis());
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        HubGl.sweep();
        if (UP.born != heard) { // however many there are, it is heard once
            heard = UP.born;
            if (on() && Feel.live.sound(Feel.Use.BUBBLE) != null) {
                SoundGl.play(Feel.Use.BUBBLE, 0.4f, 1f);
            }
        }
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || UP.isEmpty() || !on()
                || mc.currentScreen != null) {
            return;
        }
        UP.hintChat = Lang.t("Tryk T og klik for at svare");
        UP.clickable(false);
        drawAll(mc);
    }

    /**
     * With a menu open the bubbles go on top of it, where they can be clicked.
     * Under it they were dimmed by the menu's background, or hidden by it.
     */
    @SubscribeEvent
    public void onScreen(net.minecraftforge.client.event.GuiScreenEvent.DrawScreenEvent.Post event) {
        if (UP.isEmpty() || !on()) {
            return;
        }
        UP.hintMore = Lang.t("Klik for mere");
        UP.hintLess = Lang.t("Klik for mindre");
        UP.hintAnswer = Lang.t("Klik for at svare");
        UP.clickable(true);
        GlStateManager.pushMatrix();
        GlStateManager.translate(0f, 0f, 300f); // over items and tooltips the menu drew
        drawAll(Minecraft.getMinecraft());
        GlStateManager.popMatrix();
    }

    /** A click on a bubble while the mouse is free opens it, and the menu under it does not get the click. */
    @SubscribeEvent
    public void onMouse(net.minecraftforge.client.event.GuiScreenEvent.MouseInputEvent.Pre event) {
        if (Sheet.watch != null || UP.isEmpty() || !on() || org.lwjgl.input.Mouse.getEventButton() != 0
                || !org.lwjgl.input.Mouse.getEventButtonState()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution sr = new ScaledResolution(mc);
        int mx = org.lwjgl.input.Mouse.getEventX() * sr.getScaledWidth() / mc.displayWidth;
        int my = sr.getScaledHeight() - org.lwjgl.input.Mouse.getEventY() * sr.getScaledHeight() / mc.displayHeight - 1;
        if (UP.click(mx, my, System.currentTimeMillis())) {
            event.setCanceled(true);
        }
    }

    private void drawAll(Minecraft mc) {
        ScaledResolution sr = new ScaledResolution(mc);
        canvas.begin(mc.fontRendererObj, sr.getScaleFactor());
        int log = Part.BUBBLES.place().side == Place.Side.RIGHT ? ItemPickupNotify.space(sr) : 0;
        UP.draw(canvas, sr.getScaledWidth(), sr.getScaledHeight(), sr.getScaledHeight() - 8 - log, System.currentTimeMillis());
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }
}
