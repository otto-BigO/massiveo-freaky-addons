package com.otto.cellescanner;

import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.Display;

/**
 * Lets the bots run with the game in the background. When the window loses
 * focus the game opens the pause menu, and every bot stops while a menu is
 * open. So while any of them is on, that one menu is not opened. Pressing Esc
 * yourself still opens it: the window has focus then.
 */
public class Background {

    /** True while some bot is doing something for you. */
    static boolean botRunning() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null) {
            return false;
        }
        return c.autoMineEnabled || c.farmBotEnabled || c.autoFishEnabled || c.autoCrateEnabled
                || c.antiAfkEnabled || c.celleBuyerEnabled || AutoFollow.isActive() || PathWalker.isActive();
    }

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent event) {
        if (event.gui instanceof GuiIngameMenu && !Display.isActive() && botRunning()) {
            event.setCanceled(true);
        }
    }
}
