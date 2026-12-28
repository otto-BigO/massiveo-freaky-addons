package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;

/**
 * The mod's keys: the window, and the few things worth a key of their own.
 */
public class KeyHandler {

    @SubscribeEvent
    public void onMouseKey(InputEvent.MouseInputEvent event) {
        handle();
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        handle();
    }

    private void handle() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.currentScreen != null) {
            // Forget the presses too, or they all go off when the screen closes.
            for (KeyBinding key : MassiveOsFreakyAddons.keys()) {
                while (key.isPressed()) {
                    // counted down to nothing
                }
            }
            return;
        }

        if (MassiveOsFreakyAddons.openMenuKey.isPressed()) {
            CelleActions.openHub();
        }
        if (MassiveOsFreakyAddons.autoMineKey != null && MassiveOsFreakyAddons.autoMineKey.isPressed()) {
            CelleActions.toggleAutoMine();
        }
        if (MassiveOsFreakyAddons.aimAssistKey != null && MassiveOsFreakyAddons.aimAssistKey.isPressed()) {
            AimAssist.toggle();
        }
        if (MassiveOsFreakyAddons.autoArmourKey != null && MassiveOsFreakyAddons.autoArmourKey.isPressed()) {
            AutoArmour.INSTANCE.press();
        }
        if (MassiveOsFreakyAddons.debugOverlayKey != null && MassiveOsFreakyAddons.debugOverlayKey.isPressed()) {
            if (MassiveOsFreakyAddons.config != null) {
                MassiveOsFreakyAddons.config.debugOverlayEnabled = !MassiveOsFreakyAddons.config.debugOverlayEnabled;
                MassiveOsFreakyAddons.config.save();
                if (mc.thePlayer != null) {
                    Toasts.say(net.minecraft.util.EnumChatFormatting.AQUA + "[Debug Overlay] " + (MassiveOsFreakyAddons.config.debugOverlayEnabled ? "TIL" : "FRA"));
                }
            }
        }
        if (MassiveOsFreakyAddons.profileKey != null && MassiveOsFreakyAddons.profileKey.isPressed()) {
            Profiles.next();
        }
        if (MassiveOsFreakyAddons.freecamKey != null && MassiveOsFreakyAddons.freecamKey.isPressed()) {
            Freecam.INSTANCE.toggle();
        }
    }
}
