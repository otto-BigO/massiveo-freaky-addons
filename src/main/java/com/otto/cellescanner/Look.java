package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Turns the camera for the walking bots, smoothly, every frame. The bots
 * decide where to look twenty times a second; set straight onto the player
 * that is a jump each tick, and when the aim changes its mind it shakes. Here
 * it eases toward the aim at the frame rate, and the step is put on the
 * previous yaw too (as the mouse does), so the frame does not blend it twice.
 */
public final class Look {

    /** Most it turns in a second, and how fast it closes the gap (per second). */
    private static final float MAX_SPEED = 720f, EASE = 16f;
    /** An aim not renewed for this long is let go. */
    private static final long HOLD_MS = 200L;

    private static float target;
    private static long aimedAt;
    private static long lastFrame;

    Look() {
    }

    /** Where to look this tick. Called every tick while a bot walks. */
    static void aim(float yaw) {
        target = yaw;
        aimedAt = System.currentTimeMillis();
        EntityPlayer p = Minecraft.getMinecraft().thePlayer;
        // No frames drawn (minimised, or the game is lagging): turn by the tick instead.
        if (p != null && aimedAt - lastFrame > 120L) {
            turn(p, 0.05f);
        }
    }

    /** Straight on, now: hanging on a ladder, or mid-jump, there is no time to ease. */
    static void snap(float yaw) {
        aim(yaw);
        EntityPlayer p = Minecraft.getMinecraft().thePlayer;
        if (p != null) {
            float d = MathHelper.wrapAngleTo180_float(yaw - p.rotationYaw);
            p.rotationYaw += d;
            p.prevRotationYaw += d;
        }
    }

    static boolean active() {
        return System.currentTimeMillis() - aimedAt < HOLD_MS;
    }

    @SubscribeEvent
    public void onFrame(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START) {
            return;
        }
        long now = System.currentTimeMillis();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        EntityPlayer p = Minecraft.getMinecraft().thePlayer;
        if (p == null || !active() || dt <= 0f) {
            return;
        }
        turn(p, dt);
    }

    private static void turn(EntityPlayer p, float dt) {
        float diff = MathHelper.wrapAngleTo180_float(target - p.rotationYaw);
        float step = diff * Math.min(1f, EASE * dt);
        float most = MAX_SPEED * dt;
        step = Math.max(-most, Math.min(most, step));
        if (Math.abs(diff) < 0.05f) {
            step = diff;
        }
        p.rotationYaw += step;
        p.prevRotationYaw += step;
    }
}
