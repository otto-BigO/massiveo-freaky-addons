package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * The particles the kill effects are made of: sparks, shards, stars, rings,
 * beams, bolts and a ghost of the player. Moved along every frame and drawn
 * after the world. Nothing here knows why it is being drawn; see KillEffects.
 */
final class Fx {

    private Fx() {}

    static final Random R = new Random();
    private static final int MAX_PARTS = 2500;

    enum Shape { ORB, SPARK, SHARD, STAR }

    static final class P {
        double x, y, z, vx, vy, vz;
        float gravity, drag = 1.6f, size, life, age, rot, spin;
        int color;
        Shape shape;
        boolean own; // can be a picture of one's own
        float delay;
        // optional motion: pulled towards (ax, ay, az), or fluttering sideways like paper
        double ax, ay, az;
        float pull, flutter;
        // optional orbit around (ox, oy, oz): replaces physics while orbitW != 0
        double ox, oy, oz;
        float orbitR, orbitW, orbitRise, orbitShrink, ang0;
    }

    static final class Ring {
        double x, y, z;
        float radius, width, life, age, delay;
        int color;
        boolean implode; // shrinks from radius to nothing instead of growing
    }

    /** Camera-facing shockwave ring (reads as a sphere of air). */
    static final class Pulse {
        double x, y, z;
        float radius, width, life, age, delay;
        int color;
    }

    /** Electric arc / crack: a jagged glowing line. jitter > 0 makes it crackle every few frames. */
    static final class Arc {
        double[] pts; // x, y, z triples
        float life, age, delay, jitter;
        int color;
        long seed;
    }

    static final class Beam {
        double x, y, z;
        float height, width, life, age, delay;
        int color;
    }

    static final class Ghost {
        EntityPlayer p;
        double x, y, z;
        float life, age, rise, spin;
        int tint;
    }

    static final List<P> parts = new ArrayList<>();
    static final List<Ring> rings = new ArrayList<>();
    static final List<Beam> beams = new ArrayList<>();
    static final List<Ghost> ghosts = new ArrayList<>();
    static final List<Pulse> pulses = new ArrayList<>();
    static final List<Arc> arcs = new ArrayList<>();

    static void clear() {
        parts.clear(); rings.clear(); beams.clear(); ghosts.clear(); pulses.clear(); arcs.clear();
    }

    static int count() {
        return parts.size() + rings.size() + beams.size() + ghosts.size() + pulses.size() + arcs.size();
    }

    // ------------------------------------------------------------------ spawners

    static P part(Shape s, double x, double y, double z, double vx, double vy, double vz,
                  float size, float life, int color, float gravity) {
        if (parts.size() >= MAX_PARTS) parts.remove(0);
        P p = new P();
        float quick = Marks.live.part(Mark.KILL, Marks.N.SPEED);
        vx *= quick;
        vy *= quick;
        vz *= quick;
        gravity *= Marks.live.part(Mark.KILL, Marks.N.GRAVITY);
        // A flash is large and stands still: a picture of one's own is only for what flies about.
        p.own = s != Shape.SPARK && size <= 0.5f;
        size *= Marks.size(Mark.KILL);
        p.shape = s;
        p.x = x; p.y = y; p.z = z;
        p.vx = vx; p.vy = vy; p.vz = vz;
        p.size = size; p.life = life; p.color = color; p.gravity = gravity;
        p.rot = R.nextFloat() * 6.283f;
        p.spin = (R.nextFloat() - 0.5f) * 12f;
        parts.add(p);
        return p;
    }

    /** Particles flying out in a sphere (upBias lifts the cloud). */
    static void burst(Shape s, double x, double y, double z, int n, float speed, float size, float life,
                      int color, float gravity, float upBias) {
        for (int i = 0; i < n; i++) {
            double th = R.nextDouble() * Math.PI * 2;
            double ph = Math.acos(2 * R.nextDouble() - 1);
            float sp = speed * (0.45f + R.nextFloat() * 0.75f);
            double vx = Math.sin(ph) * Math.cos(th) * sp;
            double vy = Math.cos(ph) * sp + upBias;
            double vz = Math.sin(ph) * Math.sin(th) * sp;
            part(s, x, y, z, vx, vy, vz, size * (0.6f + R.nextFloat() * 0.8f), life * (0.7f + R.nextFloat() * 0.6f), color, gravity);
        }
    }

    static Ring ring(double x, double y, double z, float radius, float width, float life, int color, float delay) {
        Ring r = new Ring();
        r.x = x; r.y = y; r.z = z; r.radius = radius * Marks.size(Mark.KILL); r.width = width; r.life = life; r.color = color; r.delay = delay;
        rings.add(r);
        return r;
    }

    static Beam beam(double x, double y, double z, float height, float width, float life, int color, float delay) {
        Beam b = new Beam();
        b.x = x; b.y = y; b.z = z; b.height = height; b.width = width; b.life = life; b.color = color; b.delay = delay;
        beams.add(b);
        return b;
    }

    static Ghost ghost(EntityPlayer p, double x, double y, double z, int tint) {
        Ghost g = new Ghost();
        g.p = p; g.x = x; g.y = y; g.z = z; g.tint = tint;
        g.life = 1.8f; g.rise = 2.6f; g.spin = (R.nextBoolean() ? 1 : -1) * 70f;
        ghosts.add(g);
        return g;
    }

    /**
     * Particle circling (ox, oy, oz): starts at radius r and angle ang0, turns w rad/s, climbs rise
     * blocks/s and its radius shrinks by shrink (1 = reaches the centre at end of life, negative grows).
     */
    static P orbit(Shape s, double ox, double oy, double oz, float r, float ang0, float w, float rise, float shrink,
                   float size, float life, int color) {
        P p = part(s, ox + Math.cos(ang0) * r, oy, oz + Math.sin(ang0) * r, 0, 0, 0, size, life, color, 0);
        p.ox = ox; p.oy = oy; p.oz = oz;
        p.orbitR = r; p.ang0 = ang0; p.orbitW = w; p.orbitRise = rise; p.orbitShrink = shrink;
        return p;
    }

    static Ring implode(double x, double y, double z, float radius, float width, float life, int color, float delay) {
        Ring r = ring(x, y, z, radius, width, life, color, delay);
        r.implode = true;
        return r;
    }

    static Pulse pulse(double x, double y, double z, float radius, float width, float life, int color, float delay) {
        if (pulses.size() > 64) pulses.remove(0);
        Pulse p = new Pulse();
        p.x = x; p.y = y; p.z = z; p.radius = radius * Marks.size(Mark.KILL); p.width = width; p.life = life; p.color = color; p.delay = delay;
        pulses.add(p);
        return p;
    }

    /**
     * Lightning bolt / crack from a to b: midpoint displacement gives the jagged shape, jag is
     * how far (in blocks) the middle may wander. branches > 0 adds short forks.
     */
    static Arc bolt(double x0, double y0, double z0, double x1, double y1, double z1,
                    float jag, float life, int color, float delay, float jitter, int branches) {
        if (arcs.size() > 80) arcs.remove(0);
        int depth = 5; // 33 points
        int n = (1 << depth) + 1;
        double[] p = new double[n * 3];
        p[0] = x0; p[1] = y0; p[2] = z0;
        p[(n - 1) * 3] = x1; p[(n - 1) * 3 + 1] = y1; p[(n - 1) * 3 + 2] = z1;
        double off = jag;
        for (int step = n - 1; step > 1; step /= 2, off *= 0.55) {
            for (int i = step / 2; i < n - 1; i += step) {
                int a = (i - step / 2) * 3, b = (i + step / 2) * 3, m = i * 3;
                p[m] = (p[a] + p[b]) / 2 + (R.nextDouble() - 0.5) * 2 * off;
                p[m + 1] = (p[a + 1] + p[b + 1]) / 2 + (R.nextDouble() - 0.5) * 2 * off * 0.6;
                p[m + 2] = (p[a + 2] + p[b + 2]) / 2 + (R.nextDouble() - 0.5) * 2 * off;
            }
        }
        Arc arc = new Arc();
        arc.pts = p; arc.life = life; arc.color = color; arc.delay = delay; arc.jitter = jitter;
        arc.seed = R.nextLong();
        arcs.add(arc);
        for (int k = 0; k < branches; k++) {
            int i = 4 + R.nextInt(n - 10);
            double bx = p[i * 3], by = p[i * 3 + 1], bz = p[i * 3 + 2];
            double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz) * (0.15 + R.nextDouble() * 0.2);
            double ex = bx + (R.nextDouble() - 0.5) * len * 1.6 + dx / Math.max(1, len) * 0.2;
            double ey = by + (dy < 0 ? -1 : 1) * len * (0.4 + R.nextDouble() * 0.5);
            double ez = bz + (R.nextDouble() - 0.5) * len * 1.6;
            bolt(bx, by, bz, ex, ey, ez, jag * 0.4f, life * 0.8f, color, delay, jitter, 0);
        }
        return arc;
    }

    // ------------------------------------------------------------------ update + draw

    static void update(float dt) {
        Iterator<P> it = parts.iterator();
        while (it.hasNext()) {
            P p = it.next();
            if (p.delay > 0) { p.delay -= dt; continue; }
            p.age += dt;
            if (p.age >= p.life) { it.remove(); continue; }
            if (p.orbitW != 0) {
                float k = Math.min(1f, p.age / p.life);
                float r = Math.max(0f, p.orbitR * (1f - p.orbitShrink * k));
                double ang = p.ang0 + p.orbitW * p.age;
                double nx = p.ox + Math.cos(ang) * r, ny = p.oy + p.orbitRise * p.age, nz = p.oz + Math.sin(ang) * r;
                if (dt > 1e-4f) { p.vx = (nx - p.x) / dt; p.vy = (ny - p.y) / dt; p.vz = (nz - p.z) / dt; }
                p.x = nx; p.y = ny; p.z = nz;
                p.rot += p.spin * dt;
                continue;
            }
            if (p.pull != 0) {
                double dx = p.ax - p.x, dy = p.ay - p.y, dz = p.az - p.z;
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz) + 0.05;
                p.vx += dx / dist * p.pull * dt;
                p.vy += dy / dist * p.pull * dt;
                p.vz += dz / dist * p.pull * dt;
            }
            if (p.flutter != 0) {
                p.vx += Math.sin(p.age * 7 + p.rot * 3) * p.flutter * dt;
                p.vz += Math.cos(p.age * 6 + p.rot * 2) * p.flutter * dt;
            }
            float d = (float) Math.exp(-p.drag * dt);
            p.vx *= d; p.vz *= d; p.vy = p.vy * d - p.gravity * dt;
            p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt;
            p.rot += p.spin * dt;
        }
        Iterator<Ring> ri = rings.iterator();
        while (ri.hasNext()) {
            Ring r = ri.next();
            if (r.delay > 0) { r.delay -= dt; continue; }
            r.age += dt;
            if (r.age >= r.life) ri.remove();
        }
        Iterator<Beam> bi = beams.iterator();
        while (bi.hasNext()) {
            Beam b = bi.next();
            if (b.delay > 0) { b.delay -= dt; continue; }
            b.age += dt;
            if (b.age >= b.life) bi.remove();
        }
        Iterator<Ghost> gi = ghosts.iterator();
        while (gi.hasNext()) {
            Ghost g = gi.next();
            g.age += dt;
            if (g.age >= g.life) gi.remove();
        }
        Iterator<Pulse> pi = pulses.iterator();
        while (pi.hasNext()) {
            Pulse p = pi.next();
            if (p.delay > 0) { p.delay -= dt; continue; }
            p.age += dt;
            if (p.age >= p.life) pi.remove();
        }
        Iterator<Arc> ai = arcs.iterator();
        while (ai.hasNext()) {
            Arc a = ai.next();
            if (a.delay > 0) { a.delay -= dt; continue; }
            a.age += dt;
            if (a.age >= a.life) ai.remove();
        }
    }

    static void render(Minecraft mc, double cx, double cy, double cz, float pt) {
        if (count() == 0) return;
        float rX = ActiveRenderInfo.getRotationX(), rZ = ActiveRenderInfo.getRotationZ();
        float rYZ = ActiveRenderInfo.getRotationYZ(), rXY = ActiveRenderInfo.getRotationXY(), rXZ = ActiveRenderInfo.getRotationXZ();

        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.disableCull();

        // ghosts first: they write depth so the glow sits nicely around them
        if (!ghosts.isEmpty()) {
            for (Ghost g : ghosts) {
                float t = g.age / g.life;
                float ease = 1f - (float) Math.pow(1f - t, 3);
                float a = t < 0.12f ? t / 0.12f : 1f - (t - 0.12f) / 0.88f;
                EspModels.drawGhost(g.p, g.x - cx, g.y - cy + ease * g.rise, g.z - cz,
                        ease * g.spin, 0.75f * a, g.tint, pt);
            }
        }

        Img own = Marks.live.picture(Mark.KILL, Marks.Slot.PICTURE);
        if (own != null) {
            pictures(own, cx, cy, cz, rX, rZ, rYZ, rXY, rXZ);
        }
        GlStateManager.disableTexture2D();
        GlStateManager.disableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.depthMask(false);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        Tessellator tes = Tessellator.getInstance();
        WorldRenderer wr = tes.getWorldRenderer();

        // ---- solid shards (normal blending)
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        boolean any = false;
        for (P p : parts) if (p.shape == Shape.SHARD && p.delay <= 0 && !(own != null && p.own)) { any = true; break; }
        if (any) {
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            for (P p : parts) {
                if (p.shape != Shape.SHARD || p.delay > 0 || own != null && p.own) continue;
                float t = p.age / p.life;
                float a = t > 0.7f ? 1f - (t - 0.7f) / 0.3f : 1f;
                float s = p.size;
                int pc = p.color;
                double x = p.x - cx, y = p.y - cy, z = p.z - cz;
                float c = (float) Math.cos(p.rot) * s, sn = (float) Math.sin(p.rot) * s;
                // rotated billboard square
                float ax = c, ay = sn, bx = -sn, by = c;
                vtx(wr, x + (-ax - bx) * rX + (-ay - by) * rXY, y + (-ay - by) * rZ, z + (-ax - bx) * rYZ + (-ay - by) * rXZ, pc, a);
                vtx(wr, x + (-ax + bx) * rX + (-ay + by) * rXY, y + (-ay + by) * rZ, z + (-ax + bx) * rYZ + (-ay + by) * rXZ, pc, a);
                vtx(wr, x + (ax + bx) * rX + (ay + by) * rXY, y + (ay + by) * rZ, z + (ax + bx) * rYZ + (ay + by) * rXZ, pc, a);
                vtx(wr, x + (ax - bx) * rX + (ay - by) * rXY, y + (ay - by) * rZ, z + (ax - bx) * rYZ + (ay - by) * rXZ, pc, a);
            }
            tes.draw();
        }

        // ---- everything glowing: additive
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, 1, 0);

        // rings
        if (!rings.isEmpty()) {
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            int seg = 56;
            for (Ring r : rings) {
                if (r.delay > 0) continue;
                float t = r.age / r.life;
                float e = 1f - (float) Math.pow(1f - t, 3);
                float rad = r.implode ? 0.05f + r.radius * (1f - e) : 0.3f + r.radius * e;
                float w = r.width * (1f - t * 0.6f);
                float a = (1f - t) * 0.9f;
                double x = r.x - cx, y = r.y - cy, z = r.z - cz;
                for (int i = 0; i < seg; i++) {
                    double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
                    double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
                    float ri = Math.max(0, rad - w), ro = rad + w * 0.35f;
                    // inner soft half
                    vtx(wr, x + c0 * ri, y, z + s0 * ri, r.color, 0f);
                    vtx(wr, x + c1 * ri, y, z + s1 * ri, r.color, 0f);
                    vtx(wr, x + c1 * rad, y, z + s1 * rad, r.color, a);
                    vtx(wr, x + c0 * rad, y, z + s0 * rad, r.color, a);
                    // crisp outer edge
                    vtx(wr, x + c0 * rad, y, z + s0 * rad, r.color, a);
                    vtx(wr, x + c1 * rad, y, z + s1 * rad, r.color, a);
                    vtx(wr, x + c1 * ro, y, z + s1 * ro, r.color, 0f);
                    vtx(wr, x + c0 * ro, y, z + s0 * ro, r.color, 0f);
                }
            }
            tes.draw();
        }

        // pulses: camera-facing rings
        if (!pulses.isEmpty()) {
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            int seg = 48;
            for (Pulse p : pulses) {
                if (p.delay > 0) continue;
                float t = p.age / p.life;
                float e = 1f - (float) Math.pow(1f - t, 3);
                float rad = 0.15f + p.radius * e;
                float w = p.width * (1f - t * 0.7f);
                float a = (1f - t) * (1f - t) * 0.85f;
                float ri = Math.max(0, rad - w), ro = rad + w * 0.4f;
                double x = p.x - cx, y = p.y - cy, z = p.z - cz;
                for (int i = 0; i < seg; i++) {
                    double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
                    float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                    bb(wr, x, y, z, c0 * ri, s0 * ri, rX, rZ, rYZ, rXY, rXZ, p.color, 0f);
                    bb(wr, x, y, z, c1 * ri, s1 * ri, rX, rZ, rYZ, rXY, rXZ, p.color, 0f);
                    bb(wr, x, y, z, c1 * rad, s1 * rad, rX, rZ, rYZ, rXY, rXZ, p.color, a);
                    bb(wr, x, y, z, c0 * rad, s0 * rad, rX, rZ, rYZ, rXY, rXZ, p.color, a);
                    bb(wr, x, y, z, c0 * rad, s0 * rad, rX, rZ, rYZ, rXY, rXZ, p.color, a);
                    bb(wr, x, y, z, c1 * rad, s1 * rad, rX, rZ, rYZ, rXY, rXZ, p.color, a);
                    bb(wr, x, y, z, c1 * ro, s1 * ro, rX, rZ, rYZ, rXY, rXZ, p.color, 0f);
                    bb(wr, x, y, z, c0 * ro, s0 * ro, rX, rZ, rYZ, rXY, rXZ, p.color, 0f);
                }
            }
            tes.draw();
        }

        // beams
        if (!beams.isEmpty()) {
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            float time = (System.currentTimeMillis() % 100000L) / 1000f;
            for (Beam b : beams) {
                if (b.delay > 0) continue;
                float t = b.age / b.life;
                float grow = Math.min(1f, b.age / 0.18f);
                float shrink = t > 0.55f ? 1f - (t - 0.55f) / 0.45f : 1f;
                float w = b.width * (0.4f + 0.6f * grow) * shrink;
                float h = b.height * (1f - (float) Math.pow(1f - grow, 3));
                double x = b.x - cx, y = b.y - cy, z = b.z - cz;
                for (int layer = 0; layer < 2; layer++) {
                    float lw = layer == 0 ? w : w * 0.35f;
                    float la = layer == 0 ? 0.45f * shrink : 0.95f * shrink;
                    int col = layer == 0 ? b.color : 0xFFFFFFFF;
                    for (int k = 0; k < 3; k++) {
                        double ang = time * 1.4 + k * Math.PI / 3;
                        double dx = Math.cos(ang) * lw, dz = Math.sin(ang) * lw;
                        vtx(wr, x - dx, y, z - dz, col, la);
                        vtx(wr, x + dx, y, z + dz, col, la);
                        vtx(wr, x + dx, y + h, z + dz, col, 0f);
                        vtx(wr, x - dx, y + h, z - dz, col, 0f);
                    }
                }
            }
            tes.draw();
        }

        // orbs + sparkles (triangles)
        wr.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_COLOR);
        for (P p : parts) {
            if (p.delay > 0 || own != null && p.own) continue;
            float t = p.age / p.life;
            double x = p.x - cx, y = p.y - cy, z = p.z - cz;
            if (p.shape == Shape.ORB) {
                float a = t < 0.1f ? t / 0.1f : 1f - (t - 0.1f) / 0.9f;
                float s = p.size * (1f - t * 0.4f);
                int seg = 10;
                // soft bloom around the core
                float bs = s * 2.4f;
                for (int i = 0; i < seg; i++) {
                    double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
                    float u0 = (float) Math.cos(a0) * bs, v0 = (float) Math.sin(a0) * bs;
                    float u1 = (float) Math.cos(a1) * bs, v1 = (float) Math.sin(a1) * bs;
                    vtx(wr, x, y, z, p.color, a * 0.22f);
                    vtx(wr, x + u0 * rX + v0 * rXY, y + v0 * rZ, z + u0 * rYZ + v0 * rXZ, p.color, 0f);
                    vtx(wr, x + u1 * rX + v1 * rXY, y + v1 * rZ, z + u1 * rYZ + v1 * rXZ, p.color, 0f);
                }
                for (int i = 0; i < seg; i++) {
                    double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
                    float u0 = (float) Math.cos(a0) * s, v0 = (float) Math.sin(a0) * s;
                    float u1 = (float) Math.cos(a1) * s, v1 = (float) Math.sin(a1) * s;
                    vtx(wr, x, y, z, p.color, a);
                    vtx(wr, x + u0 * rX + v0 * rXY, y + v0 * rZ, z + u0 * rYZ + v0 * rXZ, p.color, 0f);
                    vtx(wr, x + u1 * rX + v1 * rXY, y + v1 * rZ, z + u1 * rYZ + v1 * rXZ, p.color, 0f);
                }
            } else if (p.shape == Shape.STAR) {
                float tw = 0.65f + 0.35f * (float) Math.sin(p.age * 18 + p.rot * 3);
                float a = (t < 0.15f ? t / 0.15f : 1f - (t - 0.15f) / 0.85f) * tw;
                float s = p.size;
                float in = s * 0.16f;
                for (int k = 0; k < 4; k++) {
                    double ang = p.rot * 0.25 + k * Math.PI / 2;
                    float tu = (float) Math.cos(ang) * s, tv = (float) Math.sin(ang) * s;
                    float lu = (float) Math.cos(ang + Math.PI / 2) * in, lv = (float) Math.sin(ang + Math.PI / 2) * in;
                    vtx(wr, x + lu * rX + lv * rXY, y + lv * rZ, z + lu * rYZ + lv * rXZ, p.color, a);
                    vtx(wr, x + tu * rX + tv * rXY, y + tv * rZ, z + tu * rYZ + tv * rXZ, p.color, 0f);
                    vtx(wr, x - lu * rX - lv * rXY, y - lv * rZ, z - lu * rYZ - lv * rXZ, p.color, a);
                }
                // bright core
                float cs = s * 0.22f;
                for (int i = 0; i < 6; i++) {
                    double a0 = i * Math.PI / 3, a1 = (i + 1) * Math.PI / 3;
                    float u0 = (float) Math.cos(a0) * cs, v0 = (float) Math.sin(a0) * cs;
                    float u1 = (float) Math.cos(a1) * cs, v1 = (float) Math.sin(a1) * cs;
                    vtx(wr, x, y, z, 0xFFFFFFFF, a);
                    vtx(wr, x + u0 * rX + v0 * rXY, y + v0 * rZ, z + u0 * rYZ + v0 * rXZ, p.color, 0f);
                    vtx(wr, x + u1 * rX + v1 * rXY, y + v1 * rZ, z + u1 * rYZ + v1 * rXZ, p.color, 0f);
                }
            }
        }
        tes.draw();

        // sparks: streaks along their velocity
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        for (int pass = 0; pass < 2; pass++) {
            GL11.glLineWidth(pass == 0 ? 4f : 1.6f);
            wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
            for (P p : parts) {
                if (p.shape != Shape.SPARK || p.delay > 0) continue;
                float t = p.age / p.life;
                float a = (1f - t) * (pass == 0 ? 0.35f : 1f);
                double x = p.x - cx, y = p.y - cy, z = p.z - cz;
                double k = p.size;
                int tc = p.color;
                int col = pass == 0 ? tc : lighten(tc);
                vtx(wr, x, y, z, col, a);
                vtx(wr, x - p.vx * k, y - p.vy * k, z - p.vz * k, col, 0f);
            }
            tes.draw();
        }
        // arcs: wide dim glow, then a bright thin core
        if (!arcs.isEmpty()) {
            for (int pass = 0; pass < 3; pass++) {
                GL11.glLineWidth(pass == 0 ? 7f : pass == 1 ? 3.2f : 1.4f);
                wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
                for (Arc arc : arcs) {
                    if (arc.delay > 0) continue;
                    float t = arc.age / arc.life;
                    long frame = (long) (arc.age / 0.045f);
                    Random jr = arc.jitter > 0 ? new Random(arc.seed + frame * 7919L) : null;
                    float flick = jr == null ? 1f : 0.55f + 0.45f * jr.nextFloat();
                    float a = (1f - t) * flick * (pass == 0 ? 0.22f : pass == 1 ? 0.5f : 1f);
                    int col = pass == 2 ? lighten(arc.color) : arc.color;
                    double[] p = arc.pts;
                    int n = p.length / 3;
                    double px = 0, py = 0, pz = 0;
                    for (int i = 0; i < n; i++) {
                        double x = p[i * 3] - cx, y = p[i * 3 + 1] - cy, z = p[i * 3 + 2] - cz;
                        if (jr != null && i > 0 && i < n - 1) {
                            x += (jr.nextDouble() - 0.5) * arc.jitter;
                            y += (jr.nextDouble() - 0.5) * arc.jitter;
                            z += (jr.nextDouble() - 0.5) * arc.jitter;
                        }
                        // a crack draws itself outwards over its first 20%
                        if (jr == null && i / (float) (n - 1) > t * 5f) break;
                        if (i > 0) {
                            vtx(wr, px, py, pz, col, a);
                            vtx(wr, x, y, z, col, a);
                        }
                        px = x; py = y; pz = z;
                    }
                }
                tes.draw();
            }
        }
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(1f);

        // restore
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.disableBlend();
        GlStateManager.enableAlpha();
        GlStateManager.enableCull();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** What flies about, as a picture of one's own in its own colours. */
    private static void pictures(Img own, double cx, double cy, double cz, float rX, float rZ, float rYZ, float rXY, float rXZ) {
        GlStateManager.enableTexture2D();
        GlStateManager.disableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.depthMask(false);
        GlStateManager.color(1f, 1f, 1f, 1f);
        HubGl.bind(own);
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (P p : parts) {
            if (p.delay > 0 || !p.own) continue;
            float t = p.age / p.life, a = t > 0.6f ? 1f - (t - 0.6f) / 0.4f : 1f;
            float h = Math.max(0.09f * Marks.size(Mark.KILL), p.size), w = h * own.w / own.h, turn = (float) Math.sin(p.rot) * 0.5f;
            float c = (float) Math.cos(turn), s = (float) Math.sin(turn);
            double x = p.x - cx, y = p.y - cy, z = p.z - cz;
            for (int i = 0; i < 4; i++) {
                float u = i == 1 || i == 2 ? w : -w, v = i > 1 ? h : -h, uu = u * c - v * s, vv = u * s + v * c;
                wr.pos(x + uu * rX + vv * rXY, y + vv * rZ, z + uu * rYZ + vv * rXZ).tex(i == 1 || i == 2 ? 1 : 0, i > 1 ? 0 : 1)
                        .color(255, 255, 255, (int) (a * 255)).endVertex();
            }
        }
        Tessellator.getInstance().draw();
    }

    private static int lighten(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        r += (255 - r) * 2 / 3; g += (255 - g) * 2 / 3; b += (255 - b) * 2 / 3;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Billboard vertex: (u, v) in camera space around (x, y, z). */
    private static void bb(WorldRenderer wr, double x, double y, double z, float u, float v,
                           float rX, float rZ, float rYZ, float rXY, float rXZ, int c, float a) {
        vtx(wr, x + u * rX + v * rXY, y + v * rZ, z + u * rYZ + v * rXZ, c, a);
    }

    private static void vtx(WorldRenderer wr, double x, double y, double z, int c, float a) {
        int al = (int) (Math.max(0f, Math.min(1f, a)) * 255);
        wr.pos(x, y, z).color((c >> 16) & 255, (c >> 8) & 255, c & 255, al).endVertex();
    }
}
