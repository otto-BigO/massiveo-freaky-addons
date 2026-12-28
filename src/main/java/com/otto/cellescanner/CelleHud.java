package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Small draggable HUD listing upcoming celler - i.e. any celle (SOLGT or
 * TIL_SALG) whose remaining timer falls inside [minHours, maxHours] -
 * soonest first. A SOLGT celle inside the window is one that's about to
 * flip to TIL_SALG; a TIL_SALG celle inside the window is already
 * available. Both count as "upcoming" per the original spec.
 * Position is moved via /celler move (opens GuiCelleHudMover) and persisted
 * in CelleConfig.hudX / hudY. Which optional info (owner, status tag,
 * distance, seconds) is shown is configurable via the Settings screen.
 */
public class CelleHud {

    private static final int MIN_WIDTH = 90;

    // The actual on-screen rectangle drawn by the last render pass, in GUI
    // pixels: [lastBoxLeft, lastBoxTop] to [lastBoxRight, lastBoxBottom].
    // The HUD sizes itself to its content now, so the drag hitbox and the
    // on-screen clamp in GuiCelleHudMover read these instead of guessing at a
    // fixed size. Defaults cover the "nothing drawn yet" case.
    static int lastBoxLeft = 6;
    static int lastBoxTop = 6;
    static int lastBoxRight = 6 + MIN_WIDTH;
    static int lastBoxBottom = 6 + 40;

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) {
            return;
        }

        // Not in Lite: it has no key to switch the overlay off again with.
        if (!Edition.LITE && MassiveOsFreakyAddons.config != null && MassiveOsFreakyAddons.config.debugOverlayEnabled) {
            drawDebugOverlay(mc, FontGl.now());
        }

        boolean editing = mc.currentScreen instanceof GuiCelleHudMover;
        if (mc.gameSettings.showDebugInfo) {
            return;
        }
        if (!MassiveOsFreakyAddons.config.enabled && !editing) {
            return;
        }

        // Always draw the box (with a placeholder line if nothing currently
        // qualifies) so it's never ambiguous whether the mod is running.
        FontRenderer fr = FontGl.now();
        int x = MassiveOsFreakyAddons.config.hudX;
        int y = MassiveOsFreakyAddons.config.hudY;
        int lineHeight = fr.FONT_HEIGHT + 2;

        long now = System.currentTimeMillis();
        if (now - writtenAt >= WRITE_MS || now < writtenAt) {
            writtenAt = now;
            write(mc, fr, now);
        }
        List<String> nameLines = names;
        List<String> timeLines = times;
        int shown = nameLines.size();

        canvas.begin(fr, 1f);
        Sheet sheet = null;
        int unscaledWidth, unscaledHeight;
        if (Edition.LITE) {
            // The line that says there is nothing gets room of its own: on
            // paper, writing that runs over the edge of the box shows.
            int lines = 2 + (shown == 0 ? 1 : shown * 2) + (finderLine != null ? 1 : 0);
            unscaledWidth = Math.max(MIN_WIDTH, textWidth + 6) + 8;
            unscaledHeight = lines * lineHeight + 14;
        } else {
            sheet = sheet(canvas, nameLines, timeLines, finderLine, textWidth);
            unscaledWidth = sheet.needW(Size.CELLE_W.get());
            unscaledHeight = sheet.needH(0);
        }

        float scale = MassiveOsFreakyAddons.config != null ? MassiveOsFreakyAddons.config.hudFontScale : 1.0f;

        lastBoxLeft = x - 4;
        lastBoxTop = y - 4;
        lastBoxRight = x - 4 + (int) (unscaledWidth * scale);
        lastBoxBottom = y - 4 + (int) (unscaledHeight * scale);
        HudSpots.seen("Celle Scanner", lastBoxLeft, lastBoxTop, lastBoxRight, lastBoxBottom, (l, t) -> {
            MassiveOsFreakyAddons.config.hudX = l + 4;
            MassiveOsFreakyAddons.config.hudY = t + 4;
        });

        org.lwjgl.opengl.GL11.glPushMatrix();
        org.lwjgl.opengl.GL11.glScalef(scale, scale, 1.0f);

        int sx = (int) ((x - 4) / scale);
        int sy = (int) ((y - 4) / scale);
        int sw = unscaledWidth;
        int sh = unscaledHeight;

        if (Edition.LITE) {
            // The same box, on paper.
            LiteHud.list(fr, sx, sy, sw, sh, nameLines, timeLines, finderLine, lineHeight);
            org.lwjgl.opengl.GL11.glPopMatrix();
            return;
        }

        sheet.draw(new Box(sx, sy, sw, sh));
        org.lwjgl.opengl.GL11.glPopMatrix();
        GlStateManager.disableBlend();
    }

    private final HubGl canvas = new HubGl();

    /** @param widest how wide the widest line is */
    static Sheet sheet(HubCanvas c, List<String> names, List<String> times, String finder, int widest) {
        String title = Lang.t("Celle Scanner"), heading = Lang.t("Snart ledige");
        int line = Size.CELLE_LINE.get(), lines = names.size() * 2 + (finder != null ? 1 : 0);
        return new Sheet(c, Surface.CELLE).name("titel", title).name("overskrift", heading)
                .card(Part.CELLE_CARD, Style.hudBack())
                .text(Part.CELLE_TITLE, title, ThemeKey.TEXT.get())
                .text(Part.CELLE_HEADING, heading, ThemeKey.TEXT_DIM.get())
                .add(Part.CELLE_LIST, widest, lines * line - 3, b -> {
                    int y = b.y;
                    for (int i = 0; i < names.size(); i++) {
                        c.shadow(names.get(i), b.x, y, Sheet.solid(ThemeKey.HUD_TEXT.get()));
                        c.shadow(times.get(i), b.x, y + line, Sheet.solid(ThemeKey.HUD_DIM.get()));
                        y += line * 2;
                    }
                    if (finder != null) {
                        c.shadow(finder, b.x, y, ThemeKey.TEXT.get());
                    } else if (names.isEmpty()) {
                        c.shadow(Lang.t("(ingen lige nu)"), b.x, y, Sheet.solid(ThemeKey.HUD_DIM.get()));
                    }
                });
    }

    /** The lines are written ten times a second, not once for every frame. */
    private static final long WRITE_MS = 100L;
    private long writtenAt;
    private List<String> names = new ArrayList<String>(), times = new ArrayList<String>();
    private String finderLine;
    private int textWidth;

    private void write(Minecraft mc, FontRenderer fr, long now) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        List<Celle> entries = CelleFilter.collectUpcoming();
        int shown = Math.min(entries.size(), Math.max(cfg.maxHudEntries, 0));
        names = new ArrayList<String>();
        times = new ArrayList<String>();
        for (int i = 0; i < shown; i++) {
            Celle c = entries.get(i);
            StringBuilder name = new StringBuilder(c.celleId);
            if (cfg.showStatusTag) {
                name.append(Lang.t(c.status == CelleStatus.TIL_SALG ? " (til salg)" : " (solgt)"));
            }
            if (cfg.showOwner && c.owner != null && !c.owner.isEmpty()) {
                name.append(" - ").append(c.owner);
            }
            names.add(name.toString());
            String time = Lang.t(time(c, now));
            times.add(cfg.showDistance ? time + "  " + Math.round(distanceTo(mc.thePlayer, c)) + "m" : time);
        }

        // Shown whenever there is a finder target, whatever the hours say.
        finderLine = CelleFinder.hasTarget() ? CelleFinder.describeTarget(mc) : null;

        textWidth = Math.max(fr.getStringWidth(Lang.t("Celle Scanner")),
                Math.max(fr.getStringWidth(Lang.t("Snart ledige")), fr.getStringWidth(Lang.t("(ingen lige nu)"))));
        for (int i = 0; i < shown; i++) {
            textWidth = Math.max(textWidth, Math.max(fr.getStringWidth(names.get(i)), fr.getStringWidth(times.get(i))));
        }
        if (finderLine != null) {
            textWidth = Math.max(textWidth, fr.getStringWidth(finderLine));
        }
    }

    /** What the list says about when it is free. Never "0 seconds": then it is free, or the sign decides. */
    static String time(Celle c, long now) {
        if (c.status == CelleStatus.TIL_SALG) {
            return c.inSight(now) ? "Ledig nu" : "Var ledig for " + (now - c.lastSeen) / 1000L + " s siden";
        }
        if (c.latest() <= now) {
            return "Hvert øjeblik";
        }
        int how = MassiveOsFreakyAddons.config == null || Edition.LITE ? 0 : MassiveOsFreakyAddons.config.celleTime;
        String text = how == 1 ? "kl. " + clock(c, now) : left(c, now);
        if (how == 2) {
            text += "  kl. " + clock(c, now);
        }
        return now - c.lastSeen > 3600000L ? text + "  set for " + age((now - c.lastSeen) / 1000L) + " siden" : text;
    }

    /** No more than is known: seconds only when the step was seen, and no minutes when the sign has left them out. */
    private static String left(Celle c, long now) {
        long seconds = Math.max(0L, c.freeAt() - now) / 1000L;
        if (!c.toTheMinute()) {
            return seconds >= 7200L ? "~" + Math.round(seconds / 3600.0) + "h" : "~" + seconds / 60L + "m";
        }
        return c.timerConfirmed ? formatDuration(seconds) : String.format("~%dh %02dm", seconds / 3600L, seconds % 3600L / 60L);
    }

    private static final String[] DAYS = {"søn", "man", "tir", "ons", "tor", "fre", "lør"};
    private static final String[] DAYS_EN = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};

    /** The time on the clock when it is free, "21:31" or "ons 21:31", and from and to when the minutes are not known. */
    static String clock(Celle c, long now) {
        java.util.Calendar at = java.util.Calendar.getInstance(), today = java.util.Calendar.getInstance();
        today.setTimeInMillis(now);
        at.setTimeInMillis(Math.max(now, c.soonest()));
        boolean same = at.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR) && c.latest() - now < 2L * 86400000L;
        String text = same ? "" : (Lang.english() ? DAYS_EN : DAYS)[at.get(java.util.Calendar.DAY_OF_WEEK) - 1] + " ";
        if (c.latest() - now > 6L * 86400000L) {
            text += at.get(java.util.Calendar.DAY_OF_MONTH) + "/" + (at.get(java.util.Calendar.MONTH) + 1) + " ";
        }
        text += String.format("%02d:%02d", at.get(java.util.Calendar.HOUR_OF_DAY), at.get(java.util.Calendar.MINUTE));
        if (!c.toTheMinute()) {
            at.setTimeInMillis(c.latest());
            text += String.format("-%02d:%02d", at.get(java.util.Calendar.HOUR_OF_DAY), at.get(java.util.Calendar.MINUTE));
        }
        return text;
    }

    private static String age(long seconds) {
        return seconds < 172800L ? seconds / 3600L + "h" : seconds / 86400L + "d";
    }

    private static double distanceTo(EntityPlayer player, Celle celle) {
        double dx = player.posX - (celle.position.getX() + 0.5);
        double dy = player.posY - (celle.position.getY() + 0.5);
        double dz = player.posZ - (celle.position.getZ() + 0.5);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static String formatDuration(long seconds) {
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        if (MassiveOsFreakyAddons.config.showSeconds) {
            long s = seconds % 60;
            return String.format("%dh %02dm %02ds", h, m, s);
        }
        return String.format("%dh %02dm", h, m);
    }

    public static String formatDuration(Celle c) {
        return time(c, System.currentTimeMillis());
    }

    private void drawDebugOverlay(Minecraft mc, FontRenderer fr) {
        float dScale = MassiveOsFreakyAddons.config != null ? MassiveOsFreakyAddons.config.debugScale : 1.0f;
        int rawX = MassiveOsFreakyAddons.config != null ? MassiveOsFreakyAddons.config.debugX : 6;
        int rawY = MassiveOsFreakyAddons.config != null ? MassiveOsFreakyAddons.config.debugY : 6;

        org.lwjgl.opengl.GL11.glPushMatrix();
        org.lwjgl.opengl.GL11.glScalef(dScale, dScale, 1.0f);

        int x = (int) (rawX / dScale);
        int y = (int) (rawY / dScale);

        long totalMem = Runtime.getRuntime().totalMemory() / (1024 * 1024);
        long freeMem = Runtime.getRuntime().freeMemory() / (1024 * 1024);
        long usedMem = totalMem - freeMem;

        int fps = Minecraft.getDebugFPS();
        float renderMs = fps > 0 ? (1000.0f / fps) : 0f;
        int entities = mc.theWorld != null ? mc.theWorld.loadedEntityList.size() : 0;

        canvas.begin(fr, 1f);
        Sheet sheet = debug(canvas, String.format("FPS: %d (%.1f ms)", fps, renderMs),
                Lang.t("Hukommelse: " + usedMem + " / " + totalMem + " MB"), Lang.t("Ting i verden: " + entities));
        sheet.draw(new Box(x, y, sheet.needW(Size.DEBUG_W.get()), sheet.needH(0)));

        org.lwjgl.opengl.GL11.glPopMatrix();
        GlStateManager.disableBlend();
    }

    static Sheet debug(HubCanvas c, String fps, String memory, String things) {
        String title = Lang.t("Debug (F12)");
        return new Sheet(c, Surface.DEBUG).name("titel", title).name("fps", fps).name("hukommelse", memory).name("ting", things)
                .card(Part.DEBUG_CARD, Style.hudBack())
                .text(Part.DEBUG_TITLE, title, ThemeKey.TEXT.get())
                .text(Part.DEBUG_FPS, fps, ThemeKey.TEXT.get())
                .text(Part.DEBUG_MEMORY, memory, ThemeKey.TEXT_DIM.get())
                .text(Part.DEBUG_THINGS, things, ThemeKey.TEXT_DIM.get());
    }
}
