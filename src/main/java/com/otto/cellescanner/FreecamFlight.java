package com.otto.cellescanner;

/**
 * How the freecam flies: it gets up to speed and glides to a stop, and covers
 * the same distance whatever the frame rate. Pure maths, so it can be tested.
 */
final class FreecamFlight {

    /** Blocks a second at speed 1. */
    static final double UNIT = 7.0;
    static final double FAST = 2.5;
    /** How hard it pulls towards the wanted speed: Fra, Lidt, Meget. Higher is sharper. */
    private static final double[] PULL = {0, 14, 5};

    /** Blocks a second. */
    double vx, vy, vz;
    /** What the last step moved. */
    double dx, dy, dz;

    void stop() {
        vx = vy = vz = 0;
    }

    /**
     * @param forward 1, 0 or -1, and the same for the two others (left and up are positive)
     * @param follow  forwards is where the camera looks, up and down too. Otherwise it stays level.
     */
    void step(double forward, double strafe, double up, float yawDeg, float pitchDeg, boolean follow,
              double speed, int glide, double seconds) {
        double yaw = Math.toRadians(yawDeg), pitch = follow ? Math.toRadians(pitchDeg) : 0;
        double sin = Math.sin(yaw), cos = Math.cos(yaw), flat = Math.cos(pitch);
        double x = strafe * cos - forward * sin * flat;
        double y = up - forward * Math.sin(pitch);
        double z = forward * cos * flat + strafe * sin;
        // Two keys at once is a direction, not more speed.
        double length = Math.sqrt(x * x + y * y + z * z), k = length > 1 ? speed * UNIT / length : speed * UNIT;
        double pull = PULL[Math.max(0, Math.min(PULL.length - 1, glide))];
        vx = axis(0, vx, x * k, pull, seconds);
        vy = axis(1, vy, y * k, pull, seconds);
        vz = axis(2, vz, z * k, pull, seconds);
    }

    /** The exact path of a speed pulled towards another, so many small steps and one big one end in the same place. */
    private double axis(int which, double v, double to, double pull, double s) {
        double moved, after;
        if (pull <= 0) {
            moved = to * s;
            after = to;
        } else {
            double left = Math.exp(-pull * s);
            moved = to * s + (v - to) * (1 - left) / pull;
            after = to + (v - to) * left;
            if (to == 0 && Math.abs(after) < 0.02) {
                after = 0;
            }
        }
        if (which == 0) {
            dx = moved;
        } else if (which == 1) {
            dy = moved;
        } else {
            dz = moved;
        }
        return after;
    }
}
