package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;

/** The face of a player, as in the player list: from the server when they are on, else looked up by name. */
final class Heads {

    private Heads() {
    }

    static void draw(String name, int x, int y, int size) {
        Minecraft mc = Minecraft.getMinecraft();
        ResourceLocation skin = null;
        int high = 64;
        if (mc.getNetHandler() != null) {
            for (NetworkPlayerInfo i : mc.getNetHandler().getPlayerInfoMap()) {
                if (i.getGameProfile().getName() != null && i.getGameProfile().getName().equalsIgnoreCase(name)) {
                    skin = i.getLocationSkin();
                    break;
                }
            }
        }
        if (skin == null) {
            SkinFetcher.Entry e = SkinFetcher.get(name);
            skin = e.location;
            high = e.legacy ? 32 : 64;
        }
        if (skin == null) {
            skin = DefaultPlayerSkin.getDefaultSkinLegacy();
            high = 64;
        }
        mc.getTextureManager().bindTexture(skin);
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1f, 1f, 1f, 1f);
        Gui.drawScaledCustomSizeModalRect(x, y, 8f, 8f, 8, 8, size, size, 64f, high);
        Gui.drawScaledCustomSizeModalRect(x, y, 40f, 8f, 8, 8, size, size, 64f, high); // the hat
    }
}
