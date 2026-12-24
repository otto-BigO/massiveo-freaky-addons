package com.otto.cellescanner;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** A picture of a sky, as it is seen standing outside. Made anew only when something has changed. */
final class SkyView {

    /** The game's own sun, moon and clouds. Not there in a test. */
    static Function<String, Img> game = name -> null;
    static final String SUN = "sun", MOON = "moon", CLOUDS = "clouds";
    /** How far the clouds are from one side of the picture to the other, in blocks: the game's, and somebody's own. */
    static final float WIDE = 2048f, OWN_WIDE = 512f;
    static final float EYE = 72f;
    private static final float FAR = 160f;

    private static final Map<String, Img> KEPT = new HashMap<String, Img>();

    private Img last;
    private String lastKey = "";

    private static Img own(String name) {
        if (!KEPT.containsKey(name)) {
            KEPT.put(name, game.apply(name));
        }
        return KEPT.get(name);
    }

    /** How far the sun has gone round at this time of the day, as the game works it out. */
    static float angle(int time) {
        float f = time / 24000f - 0.25f;
        f = f < 0 ? f + 1 : f > 1 ? f - 1 : f;
        return f + (1f - (float) ((Math.cos(f * Math.PI) + 1) / 2) - f) / 3f;
    }

    /** What the game has at that time, in the plains. */
    static SkyLook look(Sky s, int time) {
        float a = angle(time), day = SkyLook.clamp((float) Math.cos(a * 2 * Math.PI) * 2f + 0.5f), c = (float) Math.cos(a * 2 * Math.PI);
        int top = SkyLook.rgb(Math.round(120 * day), Math.round(167 * day), Math.round(255 * day));
        int fog = SkyLook.rgb(Math.round(192 * (day * 0.94f + 0.06f)), Math.round(216 * (day * 0.94f + 0.06f)), Math.round(255 * (day * 0.91f + 0.09f)));
        float[] glow = null;
        if (c >= -0.4f && c <= 0.4f) {
            float k = c / 0.4f * 0.5f + 0.5f, much = 1f - (1f - (float) Math.sin(k * Math.PI)) * 0.99f;
            glow = new float[] {k * 0.3f + 0.7f, k * k * 0.7f + 0.2f, 0.2f, much * much};
        }
        return new SkyLook(s, a, 0f, top, fog, glow, Pictures.now());
    }

    /**
     * @param yaw   degrees from north, to the right
     * @param pitch degrees up
     * @param time  of the day, unless the sky says what it always is
     */
    Img get(Sky s, int w, int h, float yaw, float pitch, int time) {
        time = s.get(Sky.N.TIME) > 0 ? Sky.HOURS[s.get(Sky.N.TIME)] : time;
        StringBuilder key = new StringBuilder().append(s.hashCode()).append(' ').append(w).append(' ').append(h).append(' ').append(yaw).append(' ')
                .append(pitch).append(' ').append(time);
        for (Sky.Slot at : Sky.Slot.values()) {
            Film f = s.film(at);
            key.append(f == null ? " -" : " " + f.name + Pictures.now() / f.ms % f.frames.length);
        }
        if (s.get(Sky.N.SPIN) > 0) {
            key.append(' ').append(Pictures.now() / 100);
        }
        if (!key.toString().equals(lastKey)) {
            lastKey = key.toString();
            HubGl.forget(last);
            last = make(s, look(s, time), w, h, yaw, pitch);
        }
        return last;
    }

    private static Img make(Sky s, SkyLook l, int w, int h, float yaw, float pitch) {
        int[] out = new int[w * h];
        double sy = Math.sin(Math.toRadians(yaw)), cy = Math.cos(Math.toRadians(yaw)), sp = Math.sin(Math.toRadians(pitch)), cp = Math.cos(Math.toRadians(pitch));
        double wide = Math.tan(Math.toRadians(35)) * 2 / h;
        double[] ahead = {sy * cp, sp, -cy * cp}, right = {cy, 0, sy}, up = {-sy * sp, cp, cy * sp};
        double[][] sun = l.body(false), moon = l.body(true);
        Img plainSun = own(SUN), plainMoon = own(MOON);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double a = (x + 0.5 - w / 2.0) * wide, b = (h / 2.0 - y - 0.5) * wide, d = 1 / Math.sqrt(1 + a * a + b * b);
                double vx = (ahead[0] + right[0] * a + up[0] * b) * d, vy = (ahead[1] + right[1] * a + up[1] * b) * d, vz = (ahead[2] + right[2] * a + up[2] * b) * d;
                int c = l.at(vx, vy, vz);
                c = l.body(c, false, vx, vy, vz, sun, l.size(false), plainSun);
                c = l.body(c, true, vx, vy, vz, moon, l.size(true), plainMoon);
                out[y * w + x] = c;
            }
        }
        double t = l.angle * 2 * Math.PI, sin = Math.sin(t), cos = Math.cos(t);
        int star = s.get(Sky.Colour.STARS) == -1 ? -1 : 255 << 24 | s.get(Sky.Colour.STARS);
        for (int i = 0; i < SkyLook.stars(s) && l.starlight > 0.02f; i++) {
            double[] p = SkyLook.star(i);
            double x = -(p[1] * sin + p[2] * cos), y = p[1] * cos - p[2] * sin, z = p[0];
            double far = x * ahead[0] + y * ahead[1] + z * ahead[2];
            int at = (int) Math.floor((x * right[0] + y * right[1] + z * right[2]) / far / wide + w / 2.0);
            int down = (int) Math.floor(h / 2.0 - (x * up[0] + y * up[1] + z * up[2]) / far / wide);
            if (far > 0.1 && at >= 0 && at < w && down >= 0 && down < h) {
                out[down * w + at] = Style.mix(out[down * w + at], star, l.starlight);
            }
        }
        Film f = s.film(Sky.Slot.CLOUDS);
        Img clouds = f == null ? own(CLOUDS) : f.at(Pictures.now(), 0);
        float day = 1f - l.night * 0.9f, high = s.get(Sky.N.HEIGHT) - EYE, thick = s.get(Sky.N.CLOUDS) / 100f * 0.8f, wideCloud = f == null ? WIDE : OWN_WIDE;
        int white = SkyLook.times(s.get(Sky.Colour.CLOUDS) == -1 ? -1 : 255 << 24 | s.get(Sky.Colour.CLOUDS), day);
        int ground = SkyLook.times(SkyLook.rgb(98, 124, 74), 0.25f + 0.75f * day);
        float end = FAR * s.get(Sky.N.FOG) / 100f, start = end * start(s);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double a = (x + 0.5 - w / 2.0) * wide, b = (h / 2.0 - y - 0.5) * wide, d = 1 / Math.sqrt(1 + a * a + b * b);
                double vx = (ahead[0] + right[0] * a + up[0] * b) * d, vy = (ahead[1] + right[1] * a + up[1] * b) * d, vz = (ahead[2] + right[2] * a + up[2] * b) * d;
                int n = y * w + x;
                if (clouds != null && thick > 0 && vy * high > 0) {
                    double far = high / vy, u = (vx * far + 300) / wideCloud, v = (vz * far + 300) / wideCloud;
                    int p = clouds.at((float) ((u - Math.floor(u)) * clouds.w), (float) ((v - Math.floor(v)) * clouds.h));
                    out[n] = Style.mix(out[n], Img.times(p, white) | 255 << 24, thick * (p >>> 24) / 255f * SkyLook.clamp((float) (500 - far) / 350f));
                }
                if (vy < 0 && 12 / -vy < FAR) {
                    float far = (float) (12 / -vy);
                    out[n] = Style.mix(ground, l.fog, (far - start) / (end - start));
                }
            }
        }
        return new Img(w, h, out, true);
    }

    /** Where the fog starts, against where it is thickest. Near fog comes on slowly. */
    static float start(Sky s) {
        return s.get(Sky.N.FOG) >= 100 ? 0.75f : 0.1f + 0.65f * s.get(Sky.N.FOG) / 100f;
    }
}
