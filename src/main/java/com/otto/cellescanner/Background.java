package com.otto.cellescanner;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.Display;

/**
 * Lets the bots run with the game in the background. When the window loses
 * focus the game opens the pause menu, and every bot stops while a menu is
 * open. So while any of them is on, that one menu is not opened. Pressing Esc
 * yourself still opens it: the window has focus then.
 *
 * It also tells you when a bot stops while you are tabbed out: a sound and a
 * note on the desktop, with the reason the bot gave if it gave one.
 */
public class Background {

    private final Map<String, Boolean> was = new LinkedHashMap<String, Boolean>();
    private long quietUntil = 0;

    /** The last line a bot said, and when: the reason it stopped, usually. */
    private static String lastSaid;
    private static long lastSaidAt;

    static void heard(String danish) {
        lastSaid = danish;
        lastSaidAt = System.currentTimeMillis();
    }

    /** True while some bot is doing something for you. */
    static boolean botRunning() {
        for (boolean on : bots().values()) {
            if (on) {
                return true;
            }
        }
        return false;
    }

    static Map<String, Boolean> bots() {
        Map<String, Boolean> m = new LinkedHashMap<String, Boolean>();
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null) {
            return m;
        }
        m.put("Auto Mine", c.autoMineEnabled);
        m.put("Farm Bot", c.farmBotEnabled);
        m.put("Auto Fish", c.autoFishEnabled);
        m.put("Auto Crate", c.autoCrateEnabled);
        m.put("Anti AFK", c.antiAfkEnabled);
        m.put("Celle Buyer", c.celleBuyerEnabled);
        m.put("Auto Følg", AutoFollow.isActive());
        m.put("Gå til celle", PathWalker.isActive() && !PathWalker.onErrand());
        return m;
    }

    @SubscribeEvent
    public void onDisconnect(net.minecraftforge.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        if (MassiveOsFreakyAddons.config != null) {
            MassiveOsFreakyAddons.config.stopBotsUnlessKept();
        }
    }

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent event) {
        if (event.gui instanceof GuiIngameMenu && !Display.isActive() && botRunning()) {
            event.setCanceled(true);
        }
        if (event.gui instanceof GuiDisconnected && !Display.isActive() && wasRunning()) {
            tell("Minecraft", "Du røg af serveren.");
            quietUntil = System.currentTimeMillis() + 5000;
        }
    }

    private boolean wasRunning() {
        for (boolean on : was.values()) {
            if (on) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        StopRules.tick(Minecraft.getMinecraft());
        Map<String, Boolean> now = bots();
        for (Map.Entry<String, Boolean> e : now.entrySet()) {
            Boolean before = was.get(e.getKey());
            if (Boolean.TRUE.equals(before) && !e.getValue() && !Display.isActive()
                    && System.currentTimeMillis() > quietUntil) {
                long ago = System.currentTimeMillis() - lastSaidAt;
                String why = lastSaid != null && ago < 3000 ? clean(Lang.t(lastSaid)) : Lang.t("Den er stoppet.");
                tell(e.getKey(), why);
            }
        }
        was.clear();
        was.putAll(now);
    }

    private static void tell(String title, String text) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null || !c.botStopAlert) {
            return;
        }
        sound();
        Desktop.notify(title, text);
    }

    private static void sound() {
        if (SoundGl.play(Feel.Use.STOPPED, 1f, 1f)) {
            return;
        }
        try {
            String s = MassiveOsFreakyAddons.config.alertSound;
            if (s == null || s.isEmpty()) {
                s = "note.pling";
            }
            Minecraft.getMinecraft().getSoundHandler()
                    .playSound(PositionedSoundRecord.create(new ResourceLocation(s), 1f));
        } catch (Throwable ignored) {
            // no sound is better than a crash
        }
    }

    /** Colour codes and the "Auto Mine:" in front are for the game, not the desktop. */
    static String clean(String s) {
        String t = s.replaceAll("§.", "").trim();
        int colon = t.indexOf(": ");
        if (colon > 0 && colon < 16) {
            t = t.substring(colon + 2);
        }
        return t;
    }
}
