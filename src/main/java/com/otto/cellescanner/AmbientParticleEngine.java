package com.otto.cellescanner;

import net.minecraft.client.gui.Gui;

import java.util.Random;

/**
 * Slow drifting motes rendered behind the menu card, in the active theme colour.
 *
 * The field covers the whole screen but fades out as it approaches the card, so the
 * motion reads as atmosphere around the menu rather than clutter underneath the text.
 * Movement is in pixels per second off a wall clock, so the drift looks the same at
 * 30 fps and at 240 fps.
 */
public final class AmbientParticleEngine {

    public static final AmbientParticleEngine INSTANCE = new AmbientParticleEngine();

    private static final int COUNT = 54;

    /**
     * Peak opacity of a mote, before depth, twinkle and the panel mask take
     * their share.
     *
     * This was 0.42, which sounds reasonable and is not. The three factors
     * below it are all fractions, so the figure that actually reached the
     * screen was nearer 0.42 x 0.6 x 0.55, about 35 of 255, and the halo a
     * third of that again. An accent coloured dot at fourteen percent over the
     * menu's dark backdrop is a couple of values away from the background: it
     * was drawing the whole time, just not visibly.
     */
    private static final float PEAK_ALPHA = 0.85f;
    /** How far past the card edge the motes are still hidden, giving a soft gap. */
    private static final int PANEL_FEATHER = 26;
    private static final float MAX_STEP_SECONDS = 0.05f;

    private static final Random RANDOM = new Random();

    private static class Mote {
        float x, y;
        float driftX, driftY;
        float size;
        float depth;        // 0 far, 1 near. Drives parallax and brightness.
        float twinklePhase;
        float twinkleSpeed;
    }

    private final Mote[] motes = new Mote[COUNT];
    private long lastMs = 0L;
    private int lastW = -1, lastH = -1;

    private AmbientParticleEngine() {
        for (int i = 0; i < COUNT; i++) {
            motes[i] = new Mote();
        }
    }

    /** Scatters the field across a screen of this size. */
    private void seed(int screenW, int screenH) {
        for (Mote m : motes) {
            m.x = RANDOM.nextFloat() * screenW;
            m.y = RANDOM.nextFloat() * screenH;
            respawnMotion(m);
        }
        lastW = screenW;
        lastH = screenH;
    }

    private void respawnMotion(Mote m) {
        m.depth = 0.25f + RANDOM.nextFloat() * 0.75f;
        m.driftY = -(5f + RANDOM.nextFloat() * 13f) * m.depth;
        m.driftX = (RANDOM.nextFloat() - 0.5f) * 7f;
        m.size = 1f + m.depth * 1.6f;
        m.twinklePhase = RANDOM.nextFloat() * (float) Math.PI * 2f;
        m.twinkleSpeed = 0.7f + RANDOM.nextFloat() * 1.1f;
    }

    /**
     * Advances and draws the field. Call right after the background dim and before
     * the card, so the motes sit behind it.
     *
     * @param px1 card bounds, the region the motes fade away from
     */
    public void renderBehind(int screenW, int screenH,
                             int px1, int py1, int px2, int py2,
                             int mouseX, int mouseY) {
        if (screenW <= 0 || screenH <= 0) {
            return;
        }
        if (lastW != screenW || lastH != screenH) {
            seed(screenW, screenH);
        }

        long now = System.currentTimeMillis();
        if (lastMs == 0L) {
            lastMs = now;
        }
        float dt = (now - lastMs) / 1000f;
        lastMs = now;
        // A long pause (alt-tab, world load) must not teleport the whole field.
        if (dt > MAX_STEP_SECONDS) {
            dt = MAX_STEP_SECONDS;
        }
        if (dt < 0f) {
            dt = 0f;
        }

        int accent = Style.getAccentColor() & 0xFFFFFF;
        float seconds = now / 1000f;

        // Parallax: the field leans away from the pointer by a few pixels.
        float leanX = (mouseX - screenW * 0.5f) / Math.max(1f, screenW * 0.5f);
        float leanY = (mouseY - screenH * 0.5f) / Math.max(1f, screenH * 0.5f);

        for (Mote m : motes) {
            m.x += m.driftX * dt;
            m.y += m.driftY * dt;

            if (m.y < -6f) {
                m.y = screenH + 6f;
                m.x = RANDOM.nextFloat() * screenW;
                respawnMotion(m);
            }
            if (m.x < -6f) {
                m.x = screenW + 6f;
            } else if (m.x > screenW + 6f) {
                m.x = -6f;
            }

            float drawX = m.x - leanX * m.depth * 6f;
            float drawY = m.y - leanY * m.depth * 4f;

            float mask = panelMask(drawX, drawY, px1, py1, px2, py2);
            if (mask <= 0.01f) {
                continue;
            }

            /* The twinkle used to swing from 0.10 to 1.00, so a mote spent much
               of its cycle invisible and the field looked sparser than its count.
               A floor of 0.40 keeps the shimmer and keeps the mote on screen. */
            float twinkle = 0.70f + 0.30f * (float) Math.sin(seconds * m.twinkleSpeed + m.twinklePhase);
            float a = PEAK_ALPHA * m.depth * twinkle * mask;
            int alpha = (int) (a * 255f);
            if (alpha <= 2) {
                continue;
            }
            if (alpha > 255) {
                alpha = 255;
            }

            int cx = (int) drawX;
            int cy = (int) drawY;
            int s = Math.max(1, Math.round(m.size));

            // Dim halo, then a brighter core, which reads as a soft dot without textures.
            // The halo was a third of an already faint value, which rounded away
            // to nothing on most motes; half of a visible one actually reads.
            int halo = ((alpha / 2) << 24) | accent;
            Gui.drawRect(cx - s, cy - s, cx + s, cy + s, halo);
            // A single GUI pixel is a quarter of a physical one at scale 2, so the
            // core gets the same weight as the mote's size rather than a fixed dot.
            int core = (alpha << 24) | accent;
            int half = s > 1 ? 1 : 0;
            Gui.drawRect(cx - half, cy - half, cx + half + 1, cy + half + 1, core);
        }
    }

    /**
     * 0 inside the card, ramping to 1 once clear of it, so nothing draws over the
     * menu content and the motes do not pop as they cross the edge.
     */
    private static float panelMask(float x, float y, int px1, int py1, int px2, int py2) {
        float dx = Math.max(Math.max(px1 - x, x - px2), 0f);
        float dy = Math.max(Math.max(py1 - y, y - py2), 0f);
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        if (dist >= PANEL_FEATHER) {
            return 1f;
        }
        return dist / PANEL_FEATHER;
    }
}
