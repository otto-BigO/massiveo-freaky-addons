package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Big Items: player heads, diamond blocks, enchanted armour and whatever is on
 * the player's own list are drawn several times as large when they lie on the
 * ground, so nobody walks past one. Only how they look.
 *
 * It goes round whatever draws dropped items already, the game's own or that
 * of another mod, and lets it do the drawing.
 */
public final class BigItems {

    static final int LEAST = 2, MOST = 5;
    private static final int PLAYER_HEAD = 3;

    static boolean big(ItemStack s) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (c == null || !c.bigItemsEnabled || s == null || s.getItem() == null) {
            return false;
        }
        return always(c, s) || BigList.has(c.bigItemsList, s);
    }

    /** Large because of one of the switches, whatever is on the player's own list. */
    static boolean always(CelleConfig c, ItemStack s) {
        return c.bigItemsHeads && s.getItem() == Items.skull && s.getMetadata() == PLAYER_HEAD
                || c.bigItemsDiamond && s.getItem() == Item.getItemFromBlock(Blocks.diamond_block)
                || c.bigItemsArmour && s.getItem() instanceof ItemArmor && CustomArmorLayer.read(s)[2] == 1;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        if (event.phase != TickEvent.Phase.END || c == null || !c.bigItemsEnabled) {
            return;
        }
        RenderManager rm = Minecraft.getMinecraft().getRenderManager();
        if (rm == null) {
            return;
        }
        Render<?> now = rm.entityRenderMap.get(EntityItem.class);
        if (now != null && !(now instanceof Large)) {
            @SuppressWarnings("unchecked") Render<EntityItem> own = (Render<EntityItem>) now;
            rm.entityRenderMap.put(EntityItem.class, new Large(rm, own));
        }
    }

    private static final class Large extends Render<EntityItem> {

        private final Render<EntityItem> own;

        Large(RenderManager rm, Render<EntityItem> own) {
            super(rm);
            this.own = own;
        }

        @Override
        public boolean shouldRender(EntityItem e, ICamera camera, double x, double y, double z) {
            if (own.shouldRender(e, camera, x, y, z)) {
                return true;
            }
            // Its box is that of a small one: large, it can still be half on the screen.
            double r = 0.5 * MassiveOsFreakyAddons.config.bigItemsSize;
            return big(e.getEntityItem()) && e.isInRangeToRender3d(x, y, z)
                    && camera.isBoundingBoxInFrustum(e.getEntityBoundingBox().expand(r, r, r));
        }

        @Override
        public void doRender(EntityItem e, double x, double y, double z, float yaw, float part) {
            if (!big(e.getEntityItem())) {
                own.doRender(e, x, y, z, yaw, part);
                return;
            }
            float k = MassiveOsFreakyAddons.config.bigItemsSize;
            GlStateManager.pushMatrix();
            GlStateManager.translate((float) x, (float) y, (float) z);
            GlStateManager.scale(k, k, k);
            own.doRender(e, 0, 0, 0, yaw, part);
            GlStateManager.popMatrix();
        }

        @Override
        public void doRenderShadowAndFire(net.minecraft.entity.Entity e, double x, double y, double z, float yaw, float part) {
            own.doRenderShadowAndFire(e, x, y, z, yaw, part);
        }

        @Override
        protected ResourceLocation getEntityTexture(EntityItem e) {
            return net.minecraft.client.renderer.texture.TextureMap.locationBlocksTexture;
        }
    }
}
