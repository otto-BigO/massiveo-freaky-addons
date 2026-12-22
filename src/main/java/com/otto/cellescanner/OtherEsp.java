package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntityGolem;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityAmbientCreature;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.passive.EntityWaterMob;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Boxes round what is not a player: monsters, animals and things on the ground. From FastPlace. */
public class OtherEsp {

    private static final int MOST = 200, MOST_NAMES = 32;

    private static final class Found {
        Entity e;
        Mark mark;
        int color;
        double dist;
        AxisAlignedBB box;
    }

    /** What it is drawn as, or null for something that is not shown. */
    private static Mark markOf(CelleConfig cfg, Entity e) {
        if (e instanceof EntityItem) {
            return cfg.espItems ? Mark.ITEMS : null;
        }
        if (e instanceof IMob) {
            return cfg.espMobs ? Mark.MOBS : null;
        }
        boolean animal = e instanceof EntityAnimal || e instanceof EntityWaterMob || e instanceof EntityAmbientCreature
                || e instanceof EntityVillager || e instanceof EntityGolem;
        return animal && cfg.espAnimals ? Mark.ANIMALS : null;
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        Minecraft mc = Minecraft.getMinecraft();
        if (cfg == null || !cfg.espAddonEnabled || !(cfg.espMobs || cfg.espAnimals || cfg.espItems)
                || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        float pt = event.partialTicks;
        Entity view = MassiveOsFreakyAddons.renderViewer();
        double cx = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double cy = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double cz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;

        List<Found> found = new ArrayList<Found>();
        for (Entity e : mc.theWorld.loadedEntityList) {
            Mark mark = markOf(cfg, e);
            if (mark == null || e.isDead || e instanceof EntityLivingBase && ((EntityLivingBase) e).deathTime > 0) {
                continue;
            }
            double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * pt - cx;
            double y = e.lastTickPosY + (e.posY - e.lastTickPosY) * pt - cy;
            double z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt - cz;
            double d = Math.sqrt(x * x + y * y + z * z);
            if (d > cfg.espOtherRange) {
                continue;
            }
            Found f = new Found();
            f.e = e;
            f.mark = mark;
            f.color = Marks.live.named(Marks.Of.KIND, kindOf(e), mark.key.get());
            f.dist = d;
            double half = e.width / 2.0 + 0.05;
            f.box = new AxisAlignedBB(x - half, y - 0.05, z - half, x + half, y + e.height + 0.05, z + half);
            found.add(f);
        }
        if (found.isEmpty()) {
            return;
        }
        Collections.sort(found, new Comparator<Found>() {
            @Override
            public int compare(Found a, Found b) {
                return Double.compare(a.dist, b.dist);
            }
        });
        if (found.size() > MOST) {
            found = found.subList(0, MOST);
        }

        StrokesGl gl = null;
        for (Found f : found) {
            if (Marks.live.own(f.mark)) {
                gl = gl == null ? new StrokesGl() : gl;
                gl.pen.box(f.mark, f.box.minX, f.box.minY, f.box.minZ, f.box.maxX, f.box.maxY, f.box.maxZ, f.color, 220 / 255.0, 2,
                        cfg.espFill ? Marks.live.fill(f.mark, 45 / 255f) : 0);
            }
        }
        if (gl != null) {
            gl.flush();
        }
        Esp.begin();
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        if (cfg.espFill) {
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            for (Found f : found) {
                if (!Marks.live.own(f.mark)) {
                    BlockEsp.fillBox(wr, f.box, f.color, 45);
                }
            }
            Tessellator.getInstance().draw();
        }
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(2f);
        wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
        for (Found f : found) {
            if (!Marks.live.own(f.mark)) {
                BlockEsp.outlineBox(wr, f.box, f.color, 220);
            }
        }
        Tessellator.getInstance().draw();
        GL11.glLineWidth(1f);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        if (cfg.espOtherNames) {
            for (int i = 0; i < Math.min(MOST_NAMES, found.size()); i++) {
                Found f = found.get(i);
                BlockEsp.label(mc.getRenderManager(), mc.fontRendererObj, f.box, f.dist, nameOf(f.e), f.color);
            }
        }
        Esp.end();
    }

    /** What a theme calls it: "creeper", or "minecraft:diamond" for something on the ground. */
    static String kindOf(Entity e) {
        if (Marks.live.names.isEmpty()) {
            return null;
        }
        if (e instanceof EntityItem) {
            ItemStack s = ((EntityItem) e).getEntityItem();
            Object name = s == null ? null : net.minecraft.item.Item.itemRegistry.getNameForObject(s.getItem());
            return name == null ? null : name.toString();
        }
        return net.minecraft.entity.EntityList.getEntityString(e);
    }

    private static String nameOf(Entity e) {
        ItemStack s = e instanceof EntityItem ? ((EntityItem) e).getEntityItem() : null;
        if (s != null) {
            return s.getDisplayName() + (s.stackSize > 1 ? " x" + s.stackSize : "");
        }
        return e.getName();
    }
}
