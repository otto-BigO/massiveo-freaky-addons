package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Armor HUD addon: draws your four equipped armor pieces (helmet down to boots)
 * with their durability next to each, and turns the number red when a piece
 * drops below the warn threshold. The vanilla item durability bar is drawn too.
 */
public class ArmorHud {

    public static int lastWidth = 70;
    public static int lastHeight = 80;

    private static boolean errorLogged = false;

    private static long lastWarnSoundTime = 0L;

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !MassiveOsFreakyAddons.config.armorHudEnabled) {
            return;
        }
        // A thrown exception in a render handler crashes the whole game, so it's
        // contained here: the HUD just goes dark and logs once instead.
        try {
            render(event);
        } catch (Throwable t) {
            if (!errorLogged) {
                errorLogged = true;
                System.err.println("[CelleScanner] Armor HUD render failed, disabling for this session: " + t);
            }
        }
    }

    private void render(RenderGameOverlayEvent.Post event) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.thePlayer.inventory == null || mc.gameSettings.showDebugInfo) {
            return;
        }

        // armorInventory: [0]=boots, [1]=leggings, [2]=chestplate, [3]=helmet.
        ItemStack[] armor = mc.thePlayer.inventory.armorInventory;
        FontRenderer fr = FontGl.now();
        int x = cfg.armorHudX;
        int y = cfg.armorHudY;

        boolean anyLowDurability = false;

        int pieces = 0;
        for (int i = 3; i >= 0; i--) {
            if (armor[i] != null) pieces++;
        }
        int high = Size.ARMOR_ROW.get(), wide = Size.ARMOR_W.get();
        lastHeight = Math.max(20, pieces * high);
        lastWidth = pieces > 0 ? wide : 20;
        HudSpots.seen("Rustning", x, y, x + Math.round(lastWidth * cfg.armorHudScale),
                y + Math.round(lastHeight * cfg.armorHudScale), (l, t) -> {
                    cfg.armorHudX = l;
                    cfg.armorHudY = t;
                });

        // As large as it was made in the editor, growing from its corner.
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0f);
        GlStateManager.scale(cfg.armorHudScale, cfg.armorHudScale, 1f);
        GlStateManager.translate(-x, -y, 0f);

        canvas.begin(fr, 1f);
        int row = 0;
        for (int i = 3; i >= 0; i--) {
            if (armor[i] == null) {
                continue;
            }
            row(canvas, armor[i], cfg.armorHudWarnPercent).draw(new Box(x, y + row * high, wide, high));
            anyLowDurability |= armor[i].isItemStackDamageable() && percent(armor[i]) <= cfg.armorHudWarnPercent;
            row++;
        }

        GlStateManager.popMatrix();
        GlStateManager.disableBlend();
        GlStateManager.enableDepth();
        GlStateManager.color(1f, 1f, 1f, 1f);

        // Flashing screen alert & sound warning for low durability
        if (anyLowDurability) {
            long now = System.currentTimeMillis();
            boolean flash = (now / 250) % 2 == 0;
            if (flash) {
                int cx = event.resolution.getScaledWidth() / 2;
                int cy = event.resolution.getScaledHeight() / 2 + 16;
                String alert = Lang.t("Din rustning er ved at gå i stykker");
                fr.drawStringWithShadow(alert, cx - fr.getStringWidth(alert) / 2, cy, ThemeKey.ARMOR_WARN.get());
            }

            if (now - lastWarnSoundTime > 8000L) { // Warn sound every 8 seconds
                lastWarnSoundTime = now;
                if (!SoundGl.play(Feel.Use.ALARM, 0.6f, 1f)) {
                    mc.thePlayer.playSound("random.orb", 0.6f, 0.5f);
                }
            }
        }
    }

    private final HubGl canvas = new HubGl();

    private static int percent(ItemStack s) {
        int max = s.getMaxDamage();
        return max > 0 ? (max - s.getItemDamage()) * 100 / max : 100;
    }

    /** One piece: the item, and exactly how much is left of it, red when that is low. */
    static Sheet row(HubCanvas c, ItemStack s, int warn) {
        Minecraft mc = Minecraft.getMinecraft();
        Sheet out = new Sheet(c, Surface.ARMOR).add(Part.ARMOR_ICON, 0, 0, b -> {
            GlStateManager.pushMatrix();
            GlStateManager.translate(b.x, b.y, 0f);
            GlStateManager.scale(b.w / 16f, b.h / 16f, 1f);
            RenderHelper.enableGUIStandardItemLighting();
            GlStateManager.enableDepth();
            mc.getRenderItem().renderItemAndEffectIntoGUI(s, 0, 0);
            mc.getRenderItem().renderItemOverlayIntoGUI(mc.fontRendererObj, s, 0, 0, null);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableLighting();
            GlStateManager.disableDepth(); // or writing moved over the item would end up behind it
            GlStateManager.popMatrix();
        });
        if (s.isItemStackDamageable()) {
            int max = s.getMaxDamage(), left = max - s.getItemDamage(), pct = percent(s);
            ThemeKey colour = pct <= warn ? ThemeKey.ARMOR_WARN : pct <= 25 ? ThemeKey.ARMOR_LOW : ThemeKey.ARMOR_OK;
            out.name("tilbage", "" + left).name("max", "" + max).name("procent", "" + pct)
                    .text(Part.ARMOR_TEXT, left + "/" + max, Sheet.solid(colour.get()));
        }
        return out;
    }
}
