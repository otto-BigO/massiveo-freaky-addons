package com.otto.cellescanner;

import org.lwjgl.opengl.GL11;

/**
 * The way a screen opens: it slides a few pixels into place. Call
 * {@link #restart()} from initGui, {@link #begin} before drawing the screen and
 * {@link #end()} after it.
 */
public final class ScreenIntro {

    private static final long DURATION_MS = 160L;
    private static final float SLIDE_PX = 6.0f;

    private final AnimationValue anim = new AnimationValue(0f);
    private boolean pushed = false;

    public void restart() {
        if (MassiveOsFreakyAddons.config != null && !MassiveOsFreakyAddons.config.hubMotion) {
            anim.setValueInstant(1.0f);
            return;
        }
        anim.setValueInstant(0.0f);
        anim.animateTo(1.0f, DURATION_MS);
    }

    public float progress() {
        return anim.getValue();
    }

    public void begin(int screenW, int screenH, int mouseX, int mouseY) {
        GL11.glPushMatrix();
        GL11.glTranslatef(0.0f, (1.0f - anim.getValue()) * SLIDE_PX, 0.0f);
        pushed = true;
    }

    public void end() {
        if (pushed) {
            GL11.glPopMatrix();
            pushed = false;
        }
    }
}
