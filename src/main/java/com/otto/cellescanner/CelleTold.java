package com.otto.cellescanner;

import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the server answers when the player clicks a celle sign or writes /ce info:
 *
 *   ------------={ bpre654 }=------------
 *   Ejer: ...
 *   Blok: bpre
 *   Tid: 9 dage, 14 timer, 20 minutter
 *
 * The sign leaves those minutes out. Nothing is ever asked for here, it only
 * reads what the player got to see anyway.
 */
public class CelleTold {

    private static final Pattern HEADER = Pattern.compile("^-{3,}=\\{ ?([A-Za-z]{1,6}-?[0-9]{1,6}) ?\\}=-{3,}$");
    private static final Pattern PART = Pattern.compile("(\\d+) (dag|time|minut)");
    private static final long BLOCK_MS = 3000L;

    private String id;
    private long idAt;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onChat(ClientChatReceivedEvent event) {
        if (event.message == null || event.type == 2 || !MassiveOsFreakyAddons.config.enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        long left = line(EnumChatFormatting.getTextWithoutFormattingCodes(event.message.getUnformattedText()), now);
        if (left >= 0L) {
            CelleScanner.told(id, left, now);
        }
    }

    /** Seconds left for the celle in id, or -1 when this line does not say. */
    long line(String raw, long now) {
        String text = raw == null ? "" : raw.trim();
        Matcher h = HEADER.matcher(text);
        if (h.matches()) {
            id = h.group(1);
            idAt = now;
            return -1L;
        }
        if (id == null || now - idAt > BLOCK_MS || !text.startsWith("Tid: ")) {
            return -1L;
        }
        return seconds(text);
    }

    String id() {
        return id;
    }

    static long seconds(String text) {
        Matcher m = PART.matcher(text.toLowerCase(Locale.ROOT));
        long sum = -1L;
        while (m.find()) {
            long n = Long.parseLong(m.group(1));
            sum = Math.max(0L, sum) + n * (m.group(2).equals("dag") ? 86400L : m.group(2).equals("time") ? 3600L : 60L);
        }
        return sum;
    }
}
