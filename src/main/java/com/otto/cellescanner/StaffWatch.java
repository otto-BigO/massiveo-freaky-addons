package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tells StaffList what there is to see in the game: the chat, and the list of players. */
public class StaffWatch {

    private static final int LOOK_TICKS = 100;
    private static final long SAVE_MS = 60000L;

    private int ticks;
    private long savedAt;
    /** Somebody has talked the way they do on FreakyVille, so ranks in the player list mean what they do there. */
    private boolean freaky;

    static void init(File configDir) {
        Map<String, String> start = new LinkedHashMap<String, String>();
        for (String name : MassiveOsFreakyAddons.config.staffList) {
            if (name != null) {
                VagtRoster.Rank rank = VagtRoster.rankOf(name);
                start.put(name.trim(), rank == null ? "" : rank.label());
            }
        }
        if (StaffList.INSTANCE.load(new File(configDir, "cellescanner_staff.json"), start)) {
            return;
        }
        final File logs = new File(Minecraft.getMinecraft().mcDataDir, "logs");
        Thread t = new Thread("CelleScanner staff from logs") {
            @Override
            public void run() {
                StaffList.INSTANCE.readLogs(logs, System.currentTimeMillis());
            }
        };
        t.setDaemon(true);
        t.start();
    }

    /** First of all, before anything takes the line away. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onChat(ClientChatReceivedEvent event) {
        if (event.message == null || event.type == 2 || !MassiveOsFreakyAddons.config.staffAuto) {
            return;
        }
        String line = event.message.getUnformattedText();
        if (StaffList.isSpeech(line)) {
            freaky = true;
            tell(StaffList.INSTANCE.heard(line, System.currentTimeMillis()));
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++ticks < LOOK_TICKS) {
            return;
        }
        ticks = 0;
        long now = System.currentTimeMillis();
        if (now - savedAt > SAVE_MS) {
            savedAt = now;
            StaffList.INSTANCE.saveIfDirty();
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.getNetHandler() == null) {
            freaky = false;
            StaffList.INSTANCE.saveIfDirty();
            return;
        }
        if (!freaky || !MassiveOsFreakyAddons.config.staffAuto) {
            return;
        }
        List<String> news = new ArrayList<String>();
        for (NetworkPlayerInfo info : mc.getNetHandler().getPlayerInfoMap()) {
            String name = info.getGameProfile() == null ? null : info.getGameProfile().getName();
            if (name == null || !StaffList.NAME.matcher(name).matches()) {
                continue; // the lines a server writes in the list are players too, with odd names
            }
            String shown = info.getDisplayName() != null ? info.getDisplayName().getFormattedText()
                    : ScorePlayerTeam.formatPlayerName(info.getPlayerTeam(), name);
            String rank = StaffList.rankIn(shown);
            if (rank != null) {
                String n = StaffList.INSTANCE.is(name, rank, now);
                if (n != null) {
                    news.add(n);
                }
            }
        }
        if (news.size() > 2) {
            tell(news.size() + " nye på listen");
        } else {
            for (String n : news) {
                tell(n);
            }
        }
    }

    private static void tell(String news) {
        if (news != null && MassiveOsFreakyAddons.config.staffTell) {
            Toasts.show("Staff", news);
        }
    }

    static void add(String name) {
        String n = name.trim();
        Toasts.show("Staff", StaffList.INSTANCE.add(n) ? n + " er tilføjet"
                : StaffList.INSTANCE.contains(n) ? n + " er der allerede" : "Det er ikke et spillernavn");
    }

    static void paste() {
        int n = StaffList.INSTANCE.readPage(GuiScreen.getClipboardString(), System.currentTimeMillis());
        StaffList.INSTANCE.saveIfDirty();
        Toasts.show("Staff", n == 0 ? "Ingen staff i det du har kopieret" : n + " læst fra hjemmesiden");
    }

    /** The window asks every frame, and sorting is not free. */
    private static List<String> on, gone;
    private static long askedAt;

    private static void ask() {
        long now = System.currentTimeMillis();
        if (on == null || now - askedAt > 200L || now < askedAt) {
            askedAt = now;
            on = StaffList.INSTANCE.names();
            gone = StaffList.INSTANCE.gone();
        }
    }

    static List<String> names() {
        ask();
        return on;
    }

    static List<String> gone() {
        ask();
        return gone;
    }

    static String note(String name) {
        return StaffList.INSTANCE.note(name, System.currentTimeMillis());
    }
}
