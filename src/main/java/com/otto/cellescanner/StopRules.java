package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/** Switches a bot off when it has run for as long, or got as much, as was asked for. */
final class StopRules {

    /** What the arrows in the window step through. 0 is never. */
    static final int[] MINUTES = {0, 5, 10, 15, 30, 45, 60, 90, 120, 180, 240, 360, 480};
    static final int[] AMOUNTS = {0, 5, 10, 16, 32, 64, 128, 256, 512, 1024, 2048};

    private static final Map<String, Long> SINCE = new HashMap<String, Long>();
    private static final Map<String, Integer> BASE = new HashMap<String, Integer>();

    private StopRules() {
    }

    static int step(int[] list, int now, int by) {
        int i = 0;
        while (i < list.length - 1 && list[i + 1] <= now) {
            i++;
        }
        return list[((i + by) % list.length + list.length) % list.length];
    }

    static void tick(Minecraft mc) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null || mc.thePlayer == null) {
            return;
        }
        // Not half way down a ladder: letting go there is a fall.
        boolean footing = mc.thePlayer.onGround || mc.thePlayer.isInWater() || mc.thePlayer.capabilities.isFlying;
        if (done("Auto Mine", c.autoMineEnabled, footing, c.autoMineStopMinutes, c.autoMineStopIron, AutoMine.ironMined(), "jern")) {
            c.autoMineEnabled = false;
            c.save();
        }
        boolean full = full(mc);
        if (done("Farm Bot", c.farmBotEnabled, footing, c.farmStopMinutes, c.farmStopCount, FarmBot.harvested, "høstet")
                || bag("Farm Bot", c.farmBotEnabled && c.farmStopFull && full)) {
            c.farmBotEnabled = false;
            c.save();
        }
        if (done("Auto Fish", c.autoFishEnabled, true, c.autoFishStopMinutes, c.autoFishStopCount, AutoFish.caught, "fanget")
                || bag("Auto Fish", c.autoFishEnabled && c.autoFishStopFull && full)) {
            c.autoFishEnabled = false;
            c.save();
        }
        if (done("Auto Crate", c.autoCrateEnabled, true, 0, c.autoCrateStopCount, AutoCrate.opened, "åbnet")
                || bag("Auto Crate", c.autoCrateEnabled && c.autoCrateStopFull && full)) {
            c.autoCrateEnabled = false;
            c.save();
        }
    }

    private static boolean bag(String bot, boolean stop) {
        if (stop) {
            Toasts.say("§e[" + bot + "] Tasken er fuld - slukket.");
        }
        return stop;
    }

    private static boolean done(String bot, boolean on, boolean now, int minutes, int amount, int count, String what) {
        if (!on) {
            SINCE.remove(bot);
            return false;
        }
        long time = System.currentTimeMillis();
        if (!SINCE.containsKey(bot)) {
            SINCE.put(bot, time);
            BASE.put(bot, count);
        }
        // Auto Mine starts its own count over when it is switched on, a tick after this.
        if (count < BASE.get(bot)) {
            BASE.put(bot, count);
        }
        int got = count - BASE.get(bot);
        String why = reached(time - SINCE.get(bot), got, minutes, amount);
        if (why == null || !now) {
            return false;
        }
        int ran = (int) ((time - SINCE.get(bot)) / 60000L);
        Toasts.say("§a[" + bot + "] " + ("time".equals(why) ? "Tiden er gået" : "Målet er nået") + " - slukket. "
                + got + " " + what + " på " + ran + " min.");
        return true;
    }

    /** "time", "amount" or null. */
    static String reached(long ranMs, int got, int minutes, int amount) {
        return minutes > 0 && ranMs >= minutes * 60000L ? "time" : amount > 0 && got >= amount ? "amount" : null;
    }

    /** No free place left in the bag. */
    static boolean full(Minecraft mc) {
        for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            if (s == null) {
                return false;
            }
        }
        return true;
    }
}
