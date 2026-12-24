package com.otto.cellescanner;

import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.potion.Potion;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.client.IRenderHandler;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;

/**
 * The sky, clouds and fog of the theme, in the world. The time and the rain are
 * only something else while the picture is drawn: everything that asks for them
 * in between, the bots too, gets the server's.
 */
final class SkyGl {

    private static final ResourceLocation SUN = new ResourceLocation("textures/environment/sun.png"),
            MOON = new ResourceLocation("textures/environment/moon_phases.png"), CLOUDS = new ResourceLocation("textures/environment/clouds.png");
    private static final float FAR = 90f;

    /** What was drawn last. */
    static SkyLook look;
    private static int ball = -1, starList = -1, starCount;
    /** One for the world, and one for the Studio, where it may be another time of the day. */
    private static final int[] BACK = {-1, -1}, BACK_TONE = new int[2];
    /** One for the photo of the day, and one for the night's. The same two for the Studio. */
    private static final int[] STRIP = {-1, -1, -1, -1};
    private static final String[] STRIP_IS = {"", "", "", ""};

    SkyGl() {
        SkyView.game = SkyGl::read;
    }

    private static Img read(String name) {
        try {
            InputStream in = Minecraft.getMinecraft().getResourceManager()
                    .getResource(name.equals(SkyView.SUN) ? SUN : name.equals(SkyView.MOON) ? MOON : CLOUDS).getInputStream();
            try {
                BufferedImage b = ImageIO.read(in);
                boolean moon = name.equals(SkyView.MOON);
                int w = moon ? b.getWidth() / 4 : b.getWidth(), h = moon ? b.getHeight() / 2 : b.getHeight(); // the full one is the first
                return new Img(w, h, b.getRGB(0, 0, w, h, null, 0, w), false);
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        }
    }

    // ---- put in and taken out again ----------------------------------------------------

    private abstract static class Ours extends IRenderHandler {
        final IRenderHandler before;

        Ours(IRenderHandler before) {
            this.before = before;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST) // so everybody else's tick has the server's rain
    public void onTick(TickEvent.ClientTickEvent e) {
        World w = Minecraft.getMinecraft().theWorld;
        if (e.phase == TickEvent.Phase.START) {
            dry(w);
            return;
        }
        wet();
        if (w == null) {
            look = null;
            return;
        }
        Sky s = Sky.live;
        boolean here = w.provider.isSurfaceWorld();
        IRenderHandler sky = w.provider.getSkyRenderer(), clouds = w.provider.getCloudRenderer();
        if (s.own() && here && !(sky instanceof Ours)) {
            w.provider.setSkyRenderer(new Ours(sky) {
                @Override
                public void render(float pt, WorldClient world, Minecraft mc) {
                    sky(pt, world, mc);
                }
            });
        } else if (!(s.own() && here) && sky instanceof Ours) {
            w.provider.setSkyRenderer(((Ours) sky).before);
        }
        if (s.ownClouds() && here && !(clouds instanceof Ours)) {
            w.provider.setCloudRenderer(new Ours(clouds) {
                @Override
                public void render(float pt, WorldClient world, Minecraft mc) {
                    clouds(pt, world, mc);
                }
            });
        } else if (!(s.ownClouds() && here) && clouds instanceof Ours) {
            w.provider.setCloudRenderer(((Ours) clouds).before);
        }
    }

    // ---- the time and the rain -----------------------------------------------------------

    private static World timed, dried;
    private static long time;
    private static float rainBefore, rain;

    /** Also during the tick, where the drops on the ground and the sound of it are made. */
    private static void dry(World w) {
        wet();
        if (w != null && Sky.live.get(Sky.N.DRY) == 1 && w.provider.isSurfaceWorld()) {
            dried = w;
            rainBefore = w.getRainStrength(0f);
            rain = w.rainingStrength;
            w.setRainStrength(0f);
        }
    }

    private static void wet() {
        if (dried != null) {
            dried.setRainStrength(rainBefore);
            dried.rainingStrength = rain;
            dried = null;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onFrame(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START) {
            return;
        }
        World w = Minecraft.getMinecraft().theWorld;
        back();
        dry(w);
        int hour = Sky.HOURS[Sky.live.get(Sky.N.TIME)];
        if (w != null && hour >= 0 && w.provider.isSurfaceWorld()) {
            timed = w;
            time = w.getWorldTime();
            w.setWorldTime(Math.floorDiv(time, 24000L) * 24000L + hour); // the same day, or the moon would be another
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void afterFrame(TickEvent.RenderTickEvent e) {
        if (e.phase == TickEvent.Phase.END) {
            back();
        }
    }

    private static void back() {
        wet();
        if (timed != null) {
            timed.setWorldTime(time);
            timed = null;
        }
    }

    // ---- fog ---------------------------------------------------------------------------------

    private static boolean clear(Entity e, Material in) {
        return in != Material.water && in != Material.lava && !(e instanceof EntityLivingBase && ((EntityLivingBase) e).isPotionActive(Potion.blindness));
    }

    private static int argb(double r, double g, double b) {
        return SkyLook.rgb((int) Math.round(SkyLook.clamp((float) r) * 255), (int) Math.round(SkyLook.clamp((float) g) * 255), (int) Math.round(SkyLook.clamp((float) b) * 255));
    }

    @SubscribeEvent
    public void fogColour(EntityViewRenderEvent.FogColors e) {
        Sky s = Sky.live;
        World w = Minecraft.getMinecraft().theWorld;
        if (w == null || !w.provider.isSurfaceWorld() || !s.own() && s.get(Sky.Colour.FOG) == -1) {
            look = null;
            return;
        }
        float pt = (float) e.renderPartialTicks;
        Vec3 top = w.getSkyColor(e.entity, pt);
        look = new SkyLook(s, w.getCelestialAngle(pt), w.getRainStrength(pt), argb(top.xCoord, top.yCoord, top.zCoord), argb(e.red, e.green, e.blue),
                w.provider.calcSunriseSunsetColors(w.getCelestialAngle(pt), pt), Pictures.now());
        if (clear(e.entity, e.block.getMaterial()) && (s.kind != Sky.Kind.NORMAL || s.get(Sky.Colour.FOG) != -1)) {
            e.red = (look.fog >> 16 & 255) / 255f;
            e.green = (look.fog >> 8 & 255) / 255f;
            e.blue = (look.fog & 255) / 255f;
        }
    }

    /** Only called where the fog is the ordinary one. */
    @SubscribeEvent
    public void fogRange(EntityViewRenderEvent.RenderFogEvent e) {
        Sky s = Sky.live;
        World w = Minecraft.getMinecraft().theWorld;
        if (s.get(Sky.N.FOG) == 100 || w == null || !w.provider.isSurfaceWorld()) {
            return;
        }
        float end = e.farPlaneDistance * s.get(Sky.N.FOG) / 100f;
        GlStateManager.setFogStart(e.fogMode == -1 ? 0f : end * SkyView.start(s));
        GlStateManager.setFogEnd(end);
    }

    // ---- the sky -------------------------------------------------------------------------------

    private static void sky(float pt, WorldClient w, Minecraft mc) {
        SkyLook l = look;
        if (l != null) { // the next frame has one
            paint(l, 1f - w.getRainStrength(pt), w.getMoonPhase(), mc, false);
        }
    }

    /** All of it round the viewer. @param aside whether it is for the Studio */
    static void paint(SkyLook l, float dry, int phase, Minecraft mc, boolean aside) {
        int set = aside ? 1 : 0;
        Sky s = l.sky;
        GlStateManager.disableFog();
        GlStateManager.disableAlpha();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        if (!l.covered()) {
            GlStateManager.disableTexture2D();
            gradient(l, set);
            GlStateManager.enableTexture2D();
        }
        long now = Pictures.now();
        if (s.kind == Sky.Kind.SIDES) {
            for (Sky.Slot side : Sky.Slot.values()) {
                Film f = side.side() ? s.film(side) : null;
                if (f != null) {
                    side(l, side, f.at(now, 0));
                }
            }
        } else if (s.kind == Sky.Kind.PHOTO || s.kind == Sky.Kind.AROUND) {
            boolean covered = l.dark != null && l.night >= 1f && s.kind == Sky.Kind.AROUND;
            if (l.day != null && !covered) {
                picture(l, l.day.at(now, 0), l.dayTint, 1f, set * 2);
            }
            if (l.dark != null && l.night > 0f) {
                picture(l, l.dark.at(now, 0), l.nightTint, l.night, set * 2 + 1);
            }
        }
        GlStateManager.shadeModel(GL11.GL_FLAT);

        if (l.starlight > 0f && s.get(Sky.N.STARS) > 0) {
            stars(l, s);
        }
        body(l, false, s.film(Sky.Slot.SUN), now, dry, mc, 0);
        body(l, true, s.film(Sky.Slot.MOON), now, dry, mc, phase);

        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.disableBlend();
        GlStateManager.enableAlpha();
        GlStateManager.enableCull();
        GlStateManager.enableFog();
        GlStateManager.enableTexture2D();
        GlStateManager.depthMask(true);
    }

    private static final float[] BANDS = {-90, -25, -12, -4, 0, 4, 9, 15, 22, 30, 40, 52, 66, 75, 90};
    private static final int ROUND = 24;

    private static void vertex(SkyLook l, double yaw, float up) {
        double flat = Math.cos(Math.toRadians(up)), x = Math.sin(yaw);
        int c = l.behind(up, (float) x);
        GL11.glColor3ub((byte) (c >> 16), (byte) (c >> 8), (byte) c);
        GL11.glVertex3d(FAR * flat * x, FAR * Math.sin(Math.toRadians(up)), -FAR * flat * Math.cos(yaw));
    }

    /** Kept until the colours are others: by day and by night they are the same for many minutes. */
    private static void gradient(SkyLook l, int set) {
        if (BACK[set] < 0 || BACK_TONE[set] != l.tone()) {
            BACK[set] = BACK[set] < 0 ? GL11.glGenLists(1) : BACK[set];
            BACK_TONE[set] = l.tone();
            GL11.glNewList(BACK[set], GL11.GL_COMPILE);
            around(l);
            GL11.glEndList();
        }
        GL11.glCallList(BACK[set]);
        GlStateManager.resetColor(); // the list has changed it behind its back
    }

    private static void around(SkyLook l) {
        GL11.glBegin(GL11.GL_QUADS);
        for (int j = 0; j + 1 < BANDS.length; j++) {
            for (int i = 0; i < ROUND; i++) {
                double a = i * 2 * Math.PI / ROUND, b = (i + 1) * 2 * Math.PI / ROUND;
                vertex(l, a, BANDS[j]);
                vertex(l, b, BANDS[j]);
                vertex(l, b, BANDS[j + 1]);
                vertex(l, a, BANDS[j + 1]);
            }
        }
        GL11.glEnd();
    }

    private static void picture(SkyLook l, Img i, int tint, float much, int which) {
        HubGl.bind(i);
        GlStateManager.pushMatrix();
        GlStateManager.rotate(-l.turn, 0f, 1f, 0f);
        if (l.sky.kind == Sky.Kind.AROUND) {
            Style.gl(tint, much);
            if (ball < 0) {
                ball = ball();
            }
            GL11.glCallList(ball);
        } else {
            String is = l.times + " " + l.high + " " + tint + " " + Math.round(much * 255);
            if (!is.equals(STRIP_IS[which])) {
                STRIP[which] = STRIP[which] < 0 ? GL11.glGenLists(1) : STRIP[which];
                STRIP_IS[which] = is;
                GL11.glNewList(STRIP[which], GL11.GL_COMPILE);
                strip(l, tint, much);
                GL11.glEndList();
            }
            GL11.glCallList(STRIP[which]);
            GlStateManager.resetColor();
        }
        GlStateManager.popMatrix();
    }

    /** The whole way round. The middle of the picture is to the north. */
    private static int ball() {
        int list = GL11.glGenLists(1), across = 40, down = 20;
        GL11.glNewList(list, GL11.GL_COMPILE);
        for (int j = 0; j < down; j++) {
            GL11.glBegin(GL11.GL_QUAD_STRIP);
            for (int i = 0; i <= across; i++) {
                for (int k = 0; k < 2; k++) {
                    double v = (j + k) / (double) down, u = i / (double) across, up = Math.PI * (0.5 - v), yaw = 2 * Math.PI * (u - 0.5);
                    GL11.glTexCoord2d(u, v);
                    GL11.glVertex3d(FAR * Math.cos(up) * Math.sin(yaw), FAR * Math.sin(up), -FAR * Math.cos(up) * Math.cos(yaw));
                }
            }
            GL11.glEnd();
        }
        GL11.glEndList();
        return list;
    }

    /** One photo, there and back again until it is all the way round. */
    private static void strip(SkyLook l, int tint, float much) {
        int each = Math.max(4, 48 / l.times), rows = 12, r0 = tint >> 16 & 255, g0 = tint >> 8 & 255, b0 = tint & 255;
        GL11.glBegin(GL11.GL_QUADS);
        for (int j = 0; j < rows; j++) {
            float[] up = {row(l, j, rows), row(l, j + 1, rows)};
            for (int i = 0; i < l.times * each; i++) {
                for (int k = 0; k < 4; k++) {
                    int n = i + (k == 1 || k == 2 ? 1 : 0);
                    float e = up[k / 2], at = n / (float) each - i / each, u = (i / each & 1) == 0 ? at : 1f - at;
                    double yaw = 2 * Math.PI * (n / (double) (l.times * each) - 0.5), flat = Math.cos(Math.toRadians(e));
                    GL11.glColor4ub((byte) r0, (byte) g0, (byte) b0, (byte) Math.round(255 * l.solid(e) * much));
                    GL11.glTexCoord2f(u, (l.high - e) / (l.high - SkyLook.LOW));
                    GL11.glVertex3d(FAR * flat * Math.sin(yaw), FAR * Math.sin(Math.toRadians(e)), -FAR * flat * Math.cos(yaw));
                }
            }
        }
        GL11.glEnd();
    }

    /** Close together at the bottom, where it goes from nothing to all of it. */
    private static float row(SkyLook l, int j, int rows) {
        return j <= 2 ? SkyLook.LOW + SkyLook.FADE_LOW * j / 2f : SkyLook.LOW + SkyLook.FADE_LOW + (l.high - SkyLook.LOW - SkyLook.FADE_LOW) * (j - 2) / (rows - 2f);
    }

    private static void side(SkyLook l, Sky.Slot s, Img i) {
        // The corners as they are seen: top left, bottom left, bottom right, top right.
        double[][] at = s == Sky.Slot.NORTH ? new double[][] {{-1, 1, -1}, {-1, -1, -1}, {1, -1, -1}, {1, 1, -1}}
                : s == Sky.Slot.EAST ? new double[][] {{1, 1, -1}, {1, -1, -1}, {1, -1, 1}, {1, 1, 1}}
                : s == Sky.Slot.SOUTH ? new double[][] {{1, 1, 1}, {1, -1, 1}, {-1, -1, 1}, {-1, 1, 1}}
                : s == Sky.Slot.WEST ? new double[][] {{-1, 1, 1}, {-1, -1, 1}, {-1, -1, -1}, {-1, 1, -1}}
                : s == Sky.Slot.UP ? new double[][] {{-1, 1, 1}, {-1, 1, -1}, {1, 1, -1}, {1, 1, 1}}
                : new double[][] {{-1, -1, -1}, {-1, -1, 1}, {1, -1, 1}, {1, -1, -1}};
        HubGl.bind(i);
        Style.gl(l.dayTint, 1f);
        GlStateManager.pushMatrix();
        GlStateManager.rotate(-l.turn, 0f, 1f, 0f);
        Tessellator t = Tessellator.getInstance();
        WorldRenderer r = t.getWorldRenderer();
        r.begin(7, DefaultVertexFormats.POSITION_TEX);
        double k = FAR / Math.sqrt(3);
        for (int n = 0; n < 4; n++) {
            r.pos(at[n][0] * k, at[n][1] * k, at[n][2] * k).tex(n > 1 ? 1 : 0, n == 1 || n == 2 ? 1 : 0).endVertex();
        }
        t.draw();
        GlStateManager.popMatrix();
    }

    private static void stars(SkyLook l, Sky s) {
        if (starList < 0 || starCount != SkyLook.stars(s)) {
            starList = starList < 0 ? GL11.glGenLists(1) : starList;
            starCount = SkyLook.stars(s);
            GL11.glNewList(starList, GL11.GL_COMPILE);
            GL11.glBegin(GL11.GL_QUADS);
            for (int i = 0; i < starCount; i++) {
                double[] p = SkyLook.star(i);
                // Two ways that are across it, turned a little so they do not all stand the same.
                double flat = Math.sqrt(p[0] * p[0] + p[2] * p[2]), ax = flat < 1e-4 ? 1 : p[2] / flat, az = flat < 1e-4 ? 0 : -p[0] / flat;
                double bx = p[1] * az, by = p[2] * ax - p[0] * az, bz = -p[1] * ax, c = Math.cos(p[4]) * p[3], d = Math.sin(p[4]) * p[3];
                for (int k = 0; k < 4; k++) {
                    double u = k == 0 || k == 3 ? -1 : 1, v = k < 2 ? -1 : 1, g = u * c - v * d, h = u * d + v * c;
                    GL11.glVertex3d(FAR * (p[0] + ax * g + bx * h), FAR * (p[1] + by * h), FAR * (p[2] + az * g + bz * h));
                }
            }
            GL11.glEnd();
            GL11.glEndList();
        }
        GlStateManager.disableTexture2D();
        GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
        Style.gl(s.get(Sky.Colour.STARS) == -1 ? -1 : s.get(Sky.Colour.STARS), l.starlight);
        GlStateManager.pushMatrix();
        GlStateManager.rotate(-90f, 0f, 1f, 0f);
        GlStateManager.rotate(l.angle * 360f, 1f, 0f, 0f);
        GL11.glCallList(starList);
        GlStateManager.popMatrix();
        GlStateManager.enableTexture2D();
    }

    private static void body(SkyLook l, boolean moon, Film f, long now, float dry, Minecraft mc, int phase) {
        float size = l.size(moon);
        if (size <= 0f || f == null && l.sky.image(moon ? Sky.Slot.MOON : Sky.Slot.SUN) != null) {
            return;
        }
        double u0 = 0, v0 = 0, u1 = 1, v1 = 1;
        float[] shape = {1f, 1f};
        if (f != null) {
            Img i = f.at(now, 0);
            HubGl.bind(i);
            shape = SkyLook.shape(i);
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        } else {
            mc.getTextureManager().bindTexture(moon ? MOON : SUN);
            GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
            if (moon) {
                u0 = phase % 4 / 4.0;
                v0 = phase / 4 % 2 / 2.0;
                u1 = u0 + 0.25;
                v1 = v0 + 0.5;
            }
        }
        GlStateManager.color(1f, 1f, 1f, dry);
        double[][] b = l.body(moon);
        Tessellator t = Tessellator.getInstance();
        WorldRenderer r = t.getWorldRenderer();
        r.begin(7, DefaultVertexFormats.POSITION_TEX);
        for (int k = 0; k < 4; k++) {
            double x = (k > 1 ? 1 : -1) * size * shape[0], y = (k == 1 || k == 2 ? 1 : -1) * size * shape[1];
            r.pos(FAR * (b[0][0] + b[1][0] * x + b[2][0] * y), FAR * (b[0][1] + b[1][1] * x + b[2][1] * y), FAR * (b[0][2] + b[1][2] * x + b[2][2] * y))
                    .tex(k > 1 ? u1 : u0, k == 1 || k == 2 ? v1 : v0).endVertex();
        }
        t.draw();
    }

    // ---- clouds ---------------------------------------------------------------------------------

    /** Takes the picture of the clouds. How far it is across it in blocks, or 0 when there is none. */
    static double cloth(Sky s) {
        Film f = s.film(Sky.Slot.CLOUDS);
        if (f == null && s.image(Sky.Slot.CLOUDS) != null) {
            return 0;
        }
        if (f == null) {
            Minecraft.getMinecraft().getTextureManager().bindTexture(CLOUDS);
        } else {
            HubGl.bind(f.at(Pictures.now(), 0));
        }
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        return f == null ? SkyView.WIDE : SkyView.OWN_WIDE;
    }

    /** How far they have come now, in parts of the picture. The clock is taken round where they have come all the way round, so nothing jumps. */
    static double gone(Sky s, double wide, long ms) {
        long round = s.get(Sky.N.SPEED) == 0 ? 1 : Math.round(wide / 0.0006 * 100 / s.get(Sky.N.SPEED));
        return (ms % round) / (double) round;
    }

    /** Flat ones, at any height and in any colour. */
    private static void clouds(float pt, WorldClient w, Minecraft mc) {
        Sky s = Sky.live;
        Entity e = mc.getRenderViewEntity();
        if (s.get(Sky.N.CLOUDS) == 0 || e == null) {
            return;
        }
        double wide = cloth(s);
        if (wide == 0) {
            return;
        }
        double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * pt, y = e.lastTickPosY + (e.posY - e.lastTickPosY) * pt, z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt;
        double high = s.get(Sky.N.HEIGHT) - y + 0.33;
        double u = x / wide + gone(s, wide, System.currentTimeMillis()), v = z / wide;
        u -= Math.floor(u);
        v -= Math.floor(v);
        Vec3 light = w.getCloudColour(pt);
        int c = Img.times(argb(light.xCoord, light.yCoord, light.zCoord), s.get(Sky.Colour.CLOUDS) == -1 ? -1 : 255 << 24 | s.get(Sky.Colour.CLOUDS));
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        Style.gl(c, 0.8f * s.get(Sky.N.CLOUDS) / 100f);
        Tessellator t = Tessellator.getInstance();
        WorldRenderer r = t.getWorldRenderer();
        r.begin(7, DefaultVertexFormats.POSITION_TEX);
        for (int i = -256; i < 256; i += 32) {
            for (int j = -256; j < 256; j += 32) {
                r.pos(i, high, j + 32).tex(u + i / wide, v + (j + 32) / wide).endVertex();
                r.pos(i + 32, high, j + 32).tex(u + (i + 32) / wide, v + (j + 32) / wide).endVertex();
                r.pos(i + 32, high, j).tex(u + (i + 32) / wide, v + j / wide).endVertex();
                r.pos(i, high, j).tex(u + i / wide, v + j / wide).endVertex();
            }
        }
        t.draw();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.disableBlend();
        GlStateManager.enableCull();
    }
}
