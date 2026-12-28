package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * A small box on the screen with the bots that are running and what each is
 * doing right now: what Auto Mine is busy with, how much Farm Bot has
 * harvested, how long each has been on. Only there while a bot runs. It can
 * be dragged from the mod's window like the other boxes.
 */
public class BotHud {

    /** When each bot was switched on, and its counter at that moment. */
    private static final Map<String, Long> since = new HashMap<String, Long>();
    private static final Map<String, Integer> base = new HashMap<String, Integer>();

    private static boolean errorLogged = false;

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || MassiveOsFreakyAddons.config == null) {
            return;
        }
        try {
            if (!MassiveOsFreakyAddons.config.botHudEnabled) {
                rows(); // still noting when each bot was switched on
                return;
            }
            render();
        } catch (Throwable t) {
            if (!errorLogged) {
                errorLogged = true;
                System.err.println("[CelleScanner] Bot HUD render failed: " + t);
            }
        }
    }

    static final class Row {
        final String name, time, status;

        Row(String name, String time, String status) {
            this.name = name;
            this.time = time;
            this.status = status;
        }
    }

    /** The counter a bot keeps, or -1 when it keeps none. */
    private static int counter(String bot) {
        if ("Farm Bot".equals(bot)) return FarmBot.harvested;
        if ("Auto Fish".equals(bot)) return AutoFish.caught;
        if ("Auto Crate".equals(bot)) return AutoCrate.opened;
        if ("Celle Buyer".equals(bot)) return CelleBuyer.getBoughtCount();
        return -1;
    }

    private static String status(String bot, int count) {
        if ("Auto Mine".equals(bot)) {
            int left = AutoMine.pickaxeLeft();
            return Lang.t(AutoMine.statusLine()) + ", " + AutoMine.ironInBag() + " " + Lang.t("jern")
                    + (left < 0 ? "" : ", " + Lang.t("hakke") + " " + left + "%");
        }
        if ("Farm Bot".equals(bot)) {
            String to = FarmBot.goingTo();
            return count + " " + Lang.t("høstet") + (to == null ? "" : ", " + Lang.t("på vej til") + " " + to);
        }
        if ("Auto Crate".equals(bot)) return count + " " + Lang.t("åbnet");
        if ("Auto Fish".equals(bot)) return count + " " + Lang.t("fanget");
        if ("Celle Buyer".equals(bot)) {
            String id = CelleBuyer.currentTargetId;
            String s = id == null ? Lang.t("leder efter en celle") : Lang.t("venter på") + " " + id;
            return count > 0 ? s + ", " + count + " " + Lang.t("købt") : s;
        }
        if ("Auto Følg".equals(bot)) return Lang.t("følger") + " " + AutoFollow.getTargetName();
        if ("Gå til celle".equals(bot)) return Lang.t("på vej");
        return Lang.t("kører");
    }

    private static String minutes(long ms) {
        long m = ms / 60000L;
        return m < 60 ? m + " min" : (m / 60) + " t " + (m % 60) + " min";
    }

    private static List<Row> rows() {
        List<Row> rows = new ArrayList<Row>();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Boolean> e : Background.bots().entrySet()) {
            String bot = e.getKey();
            if (!e.getValue()) {
                since.remove(bot);
                base.remove(bot);
                continue;
            }
            if (!since.containsKey(bot)) {
                since.put(bot, now);
                base.put(bot, counter(bot));
            }
            int count = Math.max(0, counter(bot) - base.get(bot));
            rows.add(new Row(Lang.t(bot), minutes(now - since.get(bot)), status(bot, count)));
        }
        return rows;
    }

    /** What a running bot is doing and for how long, for its page in the window. "" when it is off. */
    static String live(String bot) {
        for (Row r : rows()) {
            if (r.name.equals(Lang.t(bot))) {
                String missing = "Farm Bot".equals(bot) && FarmRound.names().size() < 2
                        && !Boolean.FALSE.equals(MassiveOsFreakyAddons.config.farmTravel)
                        ? ", " + Lang.t("tilføj to steder for at gå videre") : "";
                return r.status + ", " + r.time + missing;
            }
        }
        return "";
    }

    private final HubGl canvas = new HubGl();

    private void render() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.gameSettings.showDebugInfo) {
            return;
        }
        List<Row> rows = rows();
        if (rows.isEmpty()) {
            return;
        }
        ScaledResolution sr = new ScaledResolution(mc);
        canvas.begin(mc.fontRendererObj, sr.getScaleFactor());
        int[] size = size(canvas, rows);
        CelleConfig c = MassiveOsFreakyAddons.config;
        int x = c.botHudX != null ? c.botHudX : sr.getScaledWidth() - size[0] - 8;
        int y = c.botHudY != null ? c.botHudY : 8;
        x = Math.max(0, Math.min(x, sr.getScaledWidth() - size[0]));
        y = Math.max(0, Math.min(y, sr.getScaledHeight() - size[1]));
        HudSpots.seen("Bots", x, y, x + size[0], y + size[1], (l, t) -> {
            c.botHudX = l;
            c.botHudY = t;
        });
        draw(canvas, rows, x, y);
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** Round the rows. */
    private static final int EDGE = 5;

    private static Sheet sheet(HubCanvas c, Row r) {
        return new Sheet(c, Surface.BOT).name("navn", r.name).name("tid", r.time).name("status", r.status)
                .box(Part.BOT_STRIPE, Style.getAccentColor())
                .icon(Part.BOT_ICON, Icons.of(r.name), Icon.State.ON, 0)
                .text(Part.BOT_NAME, r.name, ThemeKey.TEXT.get(), 0, Icons.room(Part.BOT_ICON))
                .text(Part.BOT_TIME, r.time, ThemeKey.TEXT_DIM.get())
                .text(Part.BOT_STATUS, r.status, ThemeKey.TEXT_DIM.get(), 0, Icons.room(Part.BOT_ICON));
    }

    /** Width and height of the box for these rows. */
    static int[] size(HubCanvas c, List<Row> rows) {
        int w = 0;
        for (Row r : rows) {
            w = sheet(c, r).needW(w);
        }
        return new int[]{w, rows.size() * Size.BOT_ROW.get() + (rows.size() - 1) * Size.BOT_GAP.get() + EDGE * 2};
    }

    /** Drawn like the bubbles: the same dark card, a line in the accent colour per bot. */
    static void draw(HubCanvas c, List<Row> rows, int x, int y) {
        int[] size = size(c, rows);
        int w = size[0], h = size[1];
        int bg = 0xF0000000 | ThemeKey.WINDOW.get();
        c.rect(x + 1, y, w - 2, 1, bg);
        c.rect(x, y + 1, w, h - 2, bg);
        c.rect(x + 1, y + h - 1, w - 2, 1, bg);
        int ry = y + EDGE, high = Size.BOT_ROW.get();
        for (Row r : rows) {
            sheet(c, r).draw(new Box(x, ry, w, high));
            ry += high + Size.BOT_GAP.get();
        }
    }
}
