package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Hearts over other players' heads, drawn with the game's own heart pictures,
 * the way the health bar at the bottom of your own screen looks.
 *
 * Done the way the heart indicator mods do it: a frame for every heart they
 * can have, full and half hearts inside, golden ones for absorption, green or
 * black for poison and wither, and rows of ten. Past four rows it is one heart
 * and a number instead, or a tank of a boss would be a wall of hearts. When
 * they are hit the frames blink white, and what was just lost shows white for
 * a moment, as it does on your own bar.
 *
 * The old Liv in the ESP was a thin line beside the box, and only for those
 * the ESP drew.
 */
final class Hearts {

    private static final ResourceLocation ICONS = new ResourceLocation("textures/gui/icons.png");
    /** One pixel of the hearts, in blocks: a row of ten is about as wide as a long name tag. */
    private static final float PIXEL = 0.016f;
    private static final int ROW = 10, MAX_ROWS = 4;
    /** How long hearts just lost stay white. */
    private static final long LOST_MS = 1000;

    /** Health a moment ago, for the white of what was just lost. */
    private final Map<UUID, Seen> before = new HashMap<UUID, Seen>();

    private static final class Seen {
        float last;     // health last frame
        float from;     // health before the hits of the last second
        long hitAt;     // when it last went down
    }

    /** What one heart is, left to right. */
    static final int EMPTY = 0, FULL = 1, HALF = 2, LOST_FULL = 3, LOST_HALF = 4, GOLD = 5, GOLD_HALF = 6;

    /**
     * The hearts for this much health, absorption and health just lost, as the
     * game's own bar lays them out: a frame for each of max/2, filled from the
     * left, what was lost after that in white, and absorption after the frames.
     */
    static int[] layout(float health, float max, float absorb, float lost) {
        int frames = Math.max(1, (int) Math.ceil(max / 2f));
        int gold = (int) Math.ceil(Math.max(0f, absorb) / 2f);
        int[] out = new int[frames + gold];
        int hp = (int) Math.ceil(Math.max(0f, Math.min(health, max)));
        int was = (int) Math.ceil(Math.max(0f, Math.min(health + Math.max(0f, lost), max)));
        for (int i = 0; i < frames; i++) {
            int full = i * 2 + 1;
            if (full < hp) {
                out[i] = FULL;
            } else if (full == hp) {
                out[i] = HALF;
            } else if (full < was) {
                out[i] = LOST_FULL;
            } else if (full == was) {
                out[i] = LOST_HALF;
            } else {
                out[i] = EMPTY;
            }
        }
        int a = (int) Math.ceil(Math.max(0f, absorb));
        for (int i = 0; i < gold; i++) {
            out[frames + i] = i * 2 + 1 < a ? GOLD : GOLD_HALF;
        }
        return out;
    }

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    @SubscribeEvent
    public void onRender(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig c = cfg();
        if (c == null || !c.heartsEnabled || mc.theWorld == null || mc.thePlayer == null || mc.gameSettings.hideGUI) {
            return;
        }
        Entity view = MassiveOsFreakyAddons.renderViewer();
        float pt = e.partialTicks;
        double cx = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double cy = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double cz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;
        long now = System.currentTimeMillis();
        double range = c.heartsRange;

        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.depthMask(false);
            if (c.heartsThroughWalls) {
                GlStateManager.disableDepth();
            } else {
                GlStateManager.enableDepth();
            }
            for (EntityPlayer p : mc.theWorld.playerEntities) {
                if (p == mc.thePlayer || p == view || p.isInvisible() || p.isDead || p.isSpectator()
                        || p.getDistanceToEntity(view) > range || !PlayerEsp.realPlayer(p)) {
                    continue;
                }
                float lost = lost(p, now);
                double x = p.lastTickPosX + (p.posX - p.lastTickPosX) * pt - cx;
                // Just over the top name line, the server's own lines included,
                // so hearts and names never cover each other.
                double y = PlayerEsp.nameTop(p, pt) - cy + 0.08;
                double z = p.lastTickPosZ + (p.posZ - p.lastTickPosZ) * pt - cz;
                draw(mc, p, x, y, z, lost, c.heartsNumber);
            }
        } finally {
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.enableLighting();
            GlStateManager.color(1f, 1f, 1f, 1f);
            GlStateManager.popMatrix();
        }
        if (before.size() > 1024) {
            before.clear();
        }
    }

    /** Health lost in the last second, as the white part of the bar. */
    private float lost(EntityPlayer p, long now) {
        float hp = p.getHealth();
        Seen b = before.get(p.getUniqueID());
        if (b == null) {
            b = new Seen();
            b.last = b.from = hp;
            before.put(p.getUniqueID(), b);
            return 0f;
        }
        if (hp < b.last) {
            if (now - b.hitAt > LOST_MS) {
                b.from = b.last; // a new run of hits: count from before the first
            }
            b.hitAt = now;
        }
        b.last = hp;
        return now - b.hitAt <= LOST_MS && b.from > hp ? b.from - hp : 0f;
    }

    /** How far over the name the hearts of this player reach, or 0 when there are none. */
    static double reach(EntityPlayer p, Entity view) {
        CelleConfig c = cfg();
        if (c == null || !c.heartsEnabled || p.isInvisible() || p.isSpectator()
                || p.getDistanceToEntity(view) > c.heartsRange || !PlayerEsp.realPlayer(p)) {
            return 0;
        }
        int n = layout(p.getHealth(), Math.max(1f, p.getMaxHealth()), p.getAbsorptionAmount(), 0f).length;
        int rows = n > ROW * MAX_ROWS ? 1 : (n + ROW - 1) / ROW;
        return 0.08 + ((rows - 1) * 6 + 9) * PIXEL * Marks.size(Mark.HEARTS);
    }

    private static void draw(Minecraft mc, EntityPlayer p, double x, double y, double z, float lost, boolean number) {
        float max = Math.max(1f, p.getMaxHealth());
        float hp = Math.max(0f, p.getHealth());
        float absorb = p.getAbsorptionAmount();
        int[] hearts = layout(hp, max, absorb, lost);
        boolean compact = hearts.length > ROW * MAX_ROWS;
        int rows = compact ? 1 : (hearts.length + ROW - 1) / ROW;
        int perRow = compact ? 1 : Math.min(ROW, hearts.length);
        String text = number || compact ? amount(hp + absorb) : null;
        FontRenderer fr = mc.fontRendererObj;
        int textW = text == null ? 0 : fr.getStringWidth(text) + 2;
        int width = perRow * 8 + 1 + textW;

        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        GL11.glNormal3f(0f, 1f, 0f);
        GlStateManager.rotate(-mc.getRenderManager().playerViewY, 0f, 1f, 0f);
        GlStateManager.rotate(mc.getRenderManager().playerViewX, 1f, 0f, 0f);
        float size = PIXEL * Marks.size(Mark.HEARTS);
        GlStateManager.scale(-size, -size, size);
        GlStateManager.color(1f, 1f, 1f, 1f);

        // Which row of the icons: poison and wither tint the hearts as on your own bar.
        int kind = p.isPotionActive(Potion.poison) ? 36 : p.isPotionActive(Potion.wither) ? 72 : 0;
        boolean blink = p.hurtTime > 0 && p.hurtTime / 3 % 2 == 1;
        int left = -width / 2;
        int top = -(rows - 1) * 6 - 9;

        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        int shown = compact ? 1 : hearts.length;
        Img own = Marks.live.picture(Mark.HEARTS, Marks.Slot.PICTURE);
        if (own != null) {
            pictures(own, hearts, compact, shown, left, top);
            shown = 0;
        }
        mc.getTextureManager().bindTexture(ICONS);
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        for (int i = 0; i < shown; i++) {
            int hx = left + (i % ROW) * 8;
            int hy = top + (i / ROW) * 6;  // rows overlap a little, as the game's do
            int h = compact ? FULL : hearts[i];
            boolean golden = h == GOLD || h == GOLD_HALF;
            quad(wr, hx, hy, blink && !golden ? 25 : 16, 0);   // the frame
            switch (h) {
                case FULL: quad(wr, hx, hy, 52 + kind, 0); break;
                case HALF: quad(wr, hx, hy, 61 + kind, 0); break;
                case LOST_FULL: quad(wr, hx, hy, 70, 0); break;
                case LOST_HALF: quad(wr, hx, hy, 79, 0); break;
                case GOLD: quad(wr, hx, hy, 160, 0); break;
                case GOLD_HALF: quad(wr, hx, hy, 169, 0); break;
                default: break;
            }
        }
        t.draw();
        if (text != null) {
            fr.drawStringWithShadow(text, left + perRow * 8 + 3, top + 1, ThemeKey.HEART_NUMBER.get());
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
        GlStateManager.popMatrix();
    }

    /**
     * Pictures of one's own as hearts. Only a whole one is needed: half of it is
     * a half, and a dark one is one that is gone.
     */
    private static void pictures(Img full, int[] hearts, boolean compact, int shown, int left, int top) {
        Img half = Marks.live.picture(Mark.HEARTS, Marks.Slot.HALF), empty = Marks.live.picture(Mark.HEARTS, Marks.Slot.EMPTY);
        int white = 0xFFFFFFFF, gone = 0x99000000 | Style.mix(0, white, 0.2f) & 0xFFFFFF, lost = 0x80FFFFFF;
        int gold = 0xFF000000 | ThemeKey.BLOCK_GOLD.get();
        for (int i = 0; i < shown; i++) {
            int x = left + (i % ROW) * 8, y = top + (i / ROW) * 6, h = compact ? FULL : hearts[i];
            boolean whole = h == FULL || h == LOST_FULL || h == GOLD;
            int tint = h == GOLD || h == GOLD_HALF ? gold : h == LOST_FULL || h == LOST_HALF ? lost : white;
            if (h != FULL && h != GOLD) {
                StrokesGl.flat(empty == null ? full : empty, x, y, 9, 9, empty == null ? gone : white);
            }
            if (whole) {
                StrokesGl.flat(full, x, y, 9, 9, tint);
            } else if (h != EMPTY && half != null) {
                StrokesGl.flat(half, x, y, 9, 9, tint);
            } else if (h != EMPTY) {
                StrokesGl.flat(full, x, y, 9, 9, 0.5f, tint);
            }
        }
    }

    /** 17.5 as "8.8" hearts would read oddly: health in hearts, a half where there is one. */
    static String amount(float health) {
        float hearts = Math.round(health) / 2f;
        return (hearts == (int) hearts ? String.valueOf((int) hearts) : String.valueOf(hearts)) + "❤";
    }

    private static void quad(WorldRenderer wr, int x, int y, int u, int v) {
        float s = 1f / 256f;
        wr.pos(x, y + 9, 0).tex(u * s, (v + 9) * s).endVertex();
        wr.pos(x + 9, y + 9, 0).tex((u + 9) * s, (v + 9) * s).endVertex();
        wr.pos(x + 9, y, 0).tex((u + 9) * s, v * s).endVertex();
        wr.pos(x, y, 0).tex(u * s, v * s).endVertex();
    }
}
