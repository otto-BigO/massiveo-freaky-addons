package com.otto.cellescanner;

/** A view that is turned by hand. It follows the mouse softly, and slides a little on when it is let go of. */
final class Turn {

    private static final float HELD = 26f, FREE = 110f, SLIDE = 130f;

    /** Where it is going. */
    float yaw, pitch, far;
    /** Where it is seen from now. */
    float atYaw, atPitch, atFar;
    private final float low, high, near, most;
    private float fastYaw, fastPitch;
    private boolean was;
    private long before;

    Turn(float yaw, float pitch, float low, float high, float far, float near, float most) {
        this.low = low;
        this.high = high;
        this.near = near;
        this.most = most;
        set(yaw, pitch, far);
    }

    Turn(float yaw, float pitch, float most) {
        this(yaw, pitch, -most, most, 1, 1, 1);
    }

    /** Straight there. */
    void set(float yaw, float pitch, float far) {
        this.yaw = atYaw = yaw;
        this.pitch = atPitch = pitch;
        this.far = atFar = far;
        fastYaw = fastPitch = 0;
    }

    /** On the way there, the shortest one round. */
    void go(float yaw, float pitch) {
        this.yaw = yaw + Math.round((atYaw - yaw) / 360f) * 360f;
        this.pitch = Math.max(low, Math.min(high, pitch));
    }

    void to(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = Math.max(low, Math.min(high, pitch));
    }

    void zoom(int n) {
        far = Math.max(near, Math.min(most, far * (float) Math.pow(0.88, n)));
    }

    /** Once for each picture. @param held whether it is being turned right now */
    void step(long now, boolean held, boolean soft) {
        float dt = now - before;
        before = now;
        if (!soft || dt > 300) {
            atYaw = yaw;
            atPitch = pitch;
            atFar = far;
            fastYaw = fastPitch = 0;
            was = held;
            return;
        }
        if (was && !held) {
            yaw += fastYaw * SLIDE;
            pitch = Math.max(low, Math.min(high, pitch + fastPitch * SLIDE));
        }
        was = held;
        float k = 1f - (float) Math.exp(-dt / (held ? HELD : FREE)), y0 = atYaw, p0 = atPitch;
        atYaw = near(atYaw + (yaw - atYaw) * k, yaw);
        atPitch = near(atPitch + (pitch - atPitch) * k, pitch);
        atFar = near(atFar + (far - atFar) * (1f - (float) Math.exp(-dt / 80f)), far);
        if (dt > 0) {
            float part = Math.min(1f, dt / 50f);
            fastYaw += ((atYaw - y0) / dt - fastYaw) * part;
            fastPitch += ((atPitch - p0) / dt - fastPitch) * part;
        }
        if (!held && atYaw == yaw && Math.abs(yaw) > 360f) {
            atYaw = yaw = yaw % 360f;
        }
    }

    private static float near(float at, float to) {
        return Math.abs(to - at) < 0.01f ? to : at;
    }

    boolean still() {
        return atYaw == yaw && atPitch == pitch && atFar == far;
    }
}
