package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What stands on the canvas: each surface with something made up in it, drawn
 * by the same code as in the game. Every one has its corner in 0,0.
 */
final class StudioScenes {

    /** The armour shows real items, which only the game can draw. */
    interface Armour {
        void draw(ZoomCanvas c, int piece, Box at);
    }

    static final String[] MODES = {"Normal", "Lang tekst", "Engelsk", "Lille skærm"};
    static final int LONG = 1, ENGLISH = 2, SMALL = 3;

    private final HubUi hub = new HubUi(() -> { });
    private final Hub.Entry page;
    private final Armour armour;

    StudioScenes(Armour armour) {
        this.armour = armour;
        page = new Hub.Entry(0, "Auto Mine", () -> true, () -> { }).status(() -> "graver").progress(() -> 0.4f)
                .tab("Mine").with(new Hub.Toggle("Grav op af huller", () -> true, () -> { }))
                .with(new Hub.Toggle("Crazy mode", () -> false, () -> { }))
                .with(new Hub.Choice("Saml jern", () -> "Kun mit", d -> { }))
                .with(new Hub.Field("Navn", 16, () -> "Standard", s -> { }))
                .with(new Hub.Button("Guide", () -> "Start", () -> { }, false))
                .with(new Hub.Items("Ingen", () -> Arrays.asList("Mads"), s -> "", "", s -> { }))
                .tab("Gravning").tab("Hakke");
    }

    /** Those that are looked at together, because one is inside the other. */
    static Surface stage(Surface s) {
        return s == Surface.HEAD || s == Surface.LIST_ROW || s == Surface.PAGE || s == Surface.ROW ? Surface.WINDOW : s;
    }

    /** Whether the box becomes larger when something on it is moved out to the side, or down. */
    static boolean growsX(Surface s) {
        return s == Surface.CARD || s == Surface.BUBBLE || s == Surface.BOT || s == Surface.GUIDE || s == Surface.CELLE
                || s == Surface.ITEMS || s == Surface.PVP || s == Surface.DEBUG;
    }

    static boolean growsY(Surface s) {
        return growsX(s) && s != Surface.BOT;
    }

    /** Draws it, and says how large it is. */
    Box draw(HubCanvas c, Surface s, int mode, long time) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        String was = cfg.language;
        if (mode == ENGLISH) {
            cfg.language = "en";
        }
        try {
            return scene(c, stage(s), mode == LONG, mode == SMALL, time);
        } finally {
            cfg.language = was;
        }
    }

    private Box scene(HubCanvas c, Surface s, boolean much, boolean small, long time) {
        switch (s) {
            case WINDOW: {
                Box at = new Box(0, 0, small ? Math.min(372, Size.WINDOW_W.get()) : Size.WINDOW_W.get(),
                        small ? Math.min(190, Size.WINDOW_H.get()) : Size.WINDOW_H.get());
                hub.sample(c, page, at, time);
                return at;
            }
            case CARD:
                return hub.sampleCard(c, 0, 0, time);
            case BUBBLE:
                return bubble(c, 0, 0, much);
            case BOT: {
                List<BotHud.Row> rows = new ArrayList<BotHud.Row>();
                rows.add(new BotHud.Row("Auto Mine", "42 min", Lang.t("graver") + ", 128 " + Lang.t("jern")
                        + (much ? ", " + Lang.t("hakke") + " 37%, " + Lang.t("på vej") : "")));
                rows.add(new BotHud.Row("Farm Bot", "2 min", "86 " + Lang.t("høstet")));
                int[] size = BotHud.size(c, rows);
                BotHud.draw(c, rows, 0, 0);
                return new Box(0, 0, size[0], size[1]);
            }
            case GUIDE: {
                Sheet g = guide(c);
                return put(g, Size.GUIDE_W.get(), Size.GUIDE_H.get());
            }
            case CELLE: {
                List<String> names = Arrays.asList("C12" + Lang.t(" (solgt)") + (much ? " - KongenAfBlokken" : ""), "C61" + Lang.t(" (til salg)"));
                List<String> times = Arrays.asList("0h 14m", Lang.t("Ledig nu"));
                int widest = 0;
                for (int i = 0; i < 2; i++) {
                    widest = Math.max(widest, Math.max(c.textWidth(names.get(i)), c.textWidth(times.get(i))));
                }
                return put(CelleHud.sheet(c, names, times, null, widest), Size.CELLE_W.get(), 0);
            }
            case ARMOR: {
                int w = Size.ARMOR_W.get(), h = Size.ARMOR_ROW.get();
                for (int i = 0; i < 4 && c instanceof ZoomCanvas; i++) {
                    armour.draw((ZoomCanvas) c, i, new Box(0, i * h, w, h));
                }
                return new Box(0, 0, w, 4 * h);
            }
            case ITEMS:
                return put(ItemPickupNotify.sheet(c, Arrays.asList(
                        ItemPickupNotify.Entry.sample(much ? "Diamond Chestplate" : "Diamond", 2, ThemeKey.ITEM_RARE),
                        ItemPickupNotify.Entry.sample("Cobblestone", -12, ThemeKey.ITEM_LOST),
                        ItemPickupNotify.Entry.sample("Iron Ore", 64, ThemeKey.ITEM_GOOD)), System.currentTimeMillis()), 0, 0);
            case PVP:
                return put(PvpMine.sheet(c, Lang.t("\u00a77Drop om: \u00a7f4:20"), much
                        ? Arrays.asList("Mads", "Freja_01", "KongenAfBlokken") : Arrays.asList("Mads", "Freja_01")), 0, 0);
            case DEBUG:
                return put(CelleHud.debug(c, "FPS: 144 (6.9 ms)", Lang.t("Hukommelse: 1024 / 4096 MB"), Lang.t("Ting i verden: 42")),
                        Size.DEBUG_W.get(), 0);
            case WORLD: // is drawn by WorldPage
            case BLOCKS: // and these by GamePage
            case PLAYING:
            case WORN:
            case HAND:
            case SKY: // is no box, and is drawn by SkyPage
                return new Box(0, 0, 1, 1);
            default:
                return screen(c, much, small ? new Box(0, 0, 384, 202) : new Box(0, 0, 427, 240));
        }
    }

    private static Box put(Sheet s, int leastW, int leastH) {
        Box at = new Box(0, 0, s.needW(leastW), s.needH(leastH));
        s.draw(at);
        return at;
    }

    private static Sheet guide(HubCanvas c) {
        return MineGuide.sheet(c, 1, new MineProfile("Ny"), false);
    }

    private static Box bubble(HubCanvas c, int x, int y, boolean much) {
        List<String> says = new ArrayList<String>();
        says.add(Lang.t(much ? "Skiltet ved 23 62 -688 svarer ikke." : "Slukket."));
        if (much) {
            says.add(Lang.t("Kunne ikke købe en ny hakke - slukket."));
        }
        return Bubbles.sample(c, x, y, "Auto Mine", says, (fx, fy, w, h) -> {
            // Where the game draws a player.
            int m = fx + w / 2, u = Math.max(1, Math.min(w / 6, h / 13)), top = fy + (h - 12 * u) / 2, grey = 0xFF6F7888;
            c.rect(m - u, top, 2 * u, 3 * u, grey);
            c.rect(m - 2 * u, top + 3 * u, 4 * u, 5 * u, grey);
            c.rect(m - u, top + 8 * u, 2 * u, 4 * u, grey);
        });
    }

    /** The whole screen, with what is not dragged about in the game. */
    private static Box screen(HubCanvas c, boolean much, Box all) {
        List<Sheet.Seen> watch = Sheet.watch;
        Sheet.watch = null; // what is in the boxes has surfaces of its own
        c.rect(0, 0, all.w, all.h, 0xFF2B313B);
        Sheet.frame(c, 0, 0, all.w, all.h, 0xFF4A5160);
        ZoomCanvas.Mute mute = new ZoomCanvas.Mute(c);
        Box size = bubble(mute, 0, 0, much);
        Place at = Part.BUBBLES.place();
        int x = at.on(new Box(0, 0, all.w, 1), size.w, 1, 1).x;
        int y = at.edge == Place.Edge.BOTTOM ? all.h - at.y - size.h : at.y;
        Box bubble = bubble(c, x, Math.max(0, Math.min(all.h - size.h, y)), much);
        Sheet g = guide(c);
        Box card = Part.GUIDE.on(all, g.needW(Size.GUIDE_W.get()), g.needH(Size.GUIDE_H.get()));
        g.draw(card);
        Sheet.watch = watch;
        if (watch != null) {
            watch.add(seen(Part.BUBBLES, bubble, all));
            watch.add(seen(Part.GUIDE, card, all));
        }
        return all;
    }

    private static Sheet.Seen seen(Part p, Box b, Box on) {
        Sheet.Seen s = new Sheet.Seen(p, null, b, on);
        s.w = b.w;
        s.h = b.h;
        s.order = p.ordinal();
        return s;
    }
}
