package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Chest Alarm addon: watches incoming chat for the configured keyword (the
 * server's "CHEST-ALARM: ..." line) and, when it appears, shows a
 * message on the screen and plays a note-block sound, so you notice it even
 * if chat is scrolling fast.
 */
public class ChestAlarm {

    /** Shows the toast + plays the sound now, honoring the toast/sound toggles. Used by the chat trigger and the GUI test button. */
    public static void fire(String message) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (cfg.chestAlarmToast) {
            Toasts.warn("Chest Alarm", message.replaceFirst("(?i)^.*?chest-?alarm:?\\s*", ""));
        }
        if (cfg.chestAlarmSound) {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer != null) {
                MassiveOsFreakyAddons.playAlert(1.0F, 1.0F);
            }
        }
    }

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent event) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (!cfg.chestAlarmEnabled || event.message == null) {
            return;
        }
        String keyword = cfg.chestAlarmKeyword;
        if (keyword == null || keyword.isEmpty()) {
            return;
        }
        String text = EnumChatFormatting.getTextWithoutFormattingCodes(event.message.getUnformattedText());
        if (text == null) {
            return;
        }
        if (text.toLowerCase().contains(keyword.toLowerCase())) {
            fire(text.trim());
        }
    }
}
