package com.otto.cellescanner;

import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * How a sky looks at one moment, worked out without the game: the colours, where
 * the pictures go and what is seen in any direction. The game draws from this,
 * and so does the picture of it in the Studio. x is east, y up and z south.
 */
final class SkyLook {

    /** A photo goes from a little under the horizon and up, and fades out at both ends. */
    static final float LOW = -8f, MOST_HIGH = 90f, FADE_LOW = 7f, FADE_HIGH = 0.3f;

    final Sky sky;
    /** How much of the night there is, 0 to 1, and how far the sun has gone round: 0 is noon. */
    final float night, angle;
    final int top, edge, under, fog;
    /** What the pictures are multiplied with. */
    final int dayTint, nightTint;
    final Film day, dark;
    final float starlight;
    /** A photo: how many times it goes round, and how far up it goes. */
    final int times;
    final float high;
    /** Where the middle of a picture is, in degrees from north. */
    final float turn;
    /** The light where the sun comes up or goes down, only for the ordinary sky. Null for none. */
    private final float[] glow;

    /** @param mcTop what the game would have used itself just now, also the next one */
    SkyLook(Sky s, float angle, float rain, int mcTop, int mcFog, float[] glow, long time) {
        sky = s;
        this.angle = angle;
        this.glow = s.kind == Sky.Kind.NORMAL ? glow : null;
        double sun = Math.cos(angle * 2 * Math.PI);
        night = 1f - clamp((float) sun * 2f + 0.5f);
        float stars = clamp(1f - ((float) sun * 2f + 0.25f));
        starlight = stars * stars * (1f - rain) * Math.min(1f, s.get(Sky.N.STARS) / 50f) * (s.get(Sky.N.STARS) == 0 ? 0f : 0.7f);
        boolean pictures = s.kind == Sky.Kind.PHOTO || s.kind == Sky.Kind.AROUND;
        day = pictures ? s.film(Sky.Slot.DAY) : null;
        dark = pictures ? s.film(Sky.Slot.NIGHT) : null;
        float wet = 1f - 0.45f * rain, dim = (1f - night * s.get(Sky.N.DARK) / 100f) * wet;
        int tint = s.get(Sky.Colour.TINT) == -1 ? -1 : 255 << 24 | s.get(Sky.Colour.TINT);
        boolean own = pictures && s.image(Sky.Slot.NIGHT) != null;
        dayTint = times(tint, own ? wet : dim);
        nightTint = times(tint, wet);
        if (s.kind == Sky.Kind.NORMAL) {
            top = mcTop;
            edge = under = mcFog;
        } else {
            int[] a = tones(s, day), b = tones(s, dark);
            int dayTop = pick(s, Sky.Colour.TOP, a == null ? TOP : Img.times(a[0], tint)), dayEdge = pick(s, Sky.Colour.EDGE, a == null ? EDGE : Img.times(a[1], tint));
            int nightTop = times(pick(s, Sky.Colour.NIGHT_TOP, b == null ? times(dayTop, 1f - s.get(Sky.N.DARK) / 100f) : Img.times(b[0], tint)), wet);
            int nightEdge = times(pick(s, Sky.Colour.NIGHT_EDGE, b == null ? times(dayEdge, 1f - s.get(Sky.N.DARK) / 100f) : Img.times(b[1], tint)), wet);
            top = Style.mix(times(dayTop, wet), nightTop, night);
            edge = Style.mix(times(dayEdge, wet), nightEdge, night);
            under = s.get(Sky.Colour.UNDER) == -1 ? edge : times(255 << 24 | s.get(Sky.Colour.UNDER), dim);
        }
        fog = s.get(Sky.Colour.FOG) == -1 ? edge : times(255 << 24 | s.get(Sky.Colour.FOG), dim);
        Img i = day == null ? dark == null ? null : dark.frames[0] : day.frames[0];
        float shape = i == null ? 1.5f : i.w / (float) i.h;
        int n = s.get(Sky.N.TIMES) == 0 ? Math.round(360f / (shape * 70f) / 2f) * 2 : (s.get(Sky.N.TIMES) + 1) / 2 * 2;
        times = Math.max(2, Math.min(12, n));
        high = Math.min(MOST_HIGH, LOW + 360f / times / shape);
        turn = (s.get(Sky.N.TURN) + (s.get(Sky.N.SPIN) == 0 ? 0f : (time % (3600000L / s.get(Sky.N.SPIN))) * s.get(Sky.N.SPIN) / 10000f)) % 360f;
    }

    /** The middle of a clear day, for a sky of colours nobody has chosen yet. */
    private static final int TOP = rgb(74, 122, 205), EDGE = rgb(176, 205, 238);

    static int rgb(int r, int g, int b) {
        return 255 << 24 | r << 16 | g << 8 | b;
    }

    static float clamp(float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    private static int pick(Sky s, Sky.Colour c, int otherwise) {
        return s.get(c) == -1 ? otherwise : 255 << 24 | s.get(c);
    }

    /** Darker. */
    static int times(int argb, float k) {
        int l = Math.round(255 * clamp(k));
        return Img.times(argb, 255 << 24 | l << 16 | l << 8 | l);
    }

    // ---- what goes with a picture -----------------------------------------------------

    private static final Map<Film, int[][]> TONES = new WeakHashMap<Film, int[][]>();

    /** The colours at the top and at the horizon of a picture, so what is round it fits. Null without one. */
    private static synchronized int[] tones(Sky s, Film f) {
        if (s.kind == Sky.Kind.SIDES) {
            int n = 0, r = 0, g = 0, b = 0;
            for (Sky.Slot side : new Sky.Slot[] {Sky.Slot.NORTH, Sky.Slot.EAST, Sky.Slot.SOUTH, Sky.Slot.WEST}) {
                Film one = s.film(side);
                if (one != null) {
                    int c = two(one)[1][1];
                    r += c >> 16 & 255;
                    g += c >> 8 & 255;
                    b += c & 255;
                    n++;
                }
            }
            Film up = s.film(Sky.Slot.UP);
            int edge = n == 0 ? EDGE : rgb(r / n, g / n, b / n);
            return n == 0 && up == null ? null : new int[] {up == null ? edge : two(up)[1][1], edge};
        }
        return f == null ? null : two(f)[s.kind == Sky.Kind.PHOTO ? 0 : 1];
    }

    private static final Map<Film, Boolean> WHOLE = new WeakHashMap<Film, Boolean>();

    private static synchronized boolean whole(Film f) {
        Boolean is = f == null ? Boolean.FALSE : WHOLE.get(f);
        if (is == null) {
            is = true;
            for (Img i : f.frames) {
                for (int n = 0; n < i.argb.length && is; n++) {
                    is = i.argb[n] >>> 24 == 255;
                }
            }
            WHOLE.put(f, is);
        }
        return is;
    }

    /** Whether nothing can be seen of what is behind the pictures. */
    boolean covered() {
        if (sky.kind == Sky.Kind.AROUND) {
            return whole(day);
        }
        boolean all = sky.kind == Sky.Kind.SIDES;
        for (Sky.Slot side : Sky.Slot.values()) {
            all = all && (!side.side() || whole(sky.film(side)));
        }
        return all;
    }

    /** The same number as long as {@link #behind} gives the same colours. */
    int tone() {
        int h = (top * 31 + edge) * 31 + under;
        return glow == null ? h : (h * 31 + Arrays.hashCode(glow)) * 31 + (Math.sin(angle * 2 * Math.PI) > 0 ? 1 : 0);
    }

    /** As a photo that ends near the horizon, and as one that goes all the way down. */
    private static int[][] two(Film f) {
        int[][] t = TONES.get(f);
        if (t == null) {
            Img i = f.frames[0].sized(1, 16);
            t = new int[][] {{i.argb[0] | 255 << 24, i.argb[14] | 255 << 24}, {i.argb[0] | 255 << 24, Style.mix(i.argb[7], i.argb[8], 0.5f) | 255 << 24}};
            TONES.put(f, t);
        }
        return t;
    }

    // ---- where things are ---------------------------------------------------------------

    /** The colour behind the pictures. @param up degrees over the horizon @param x how far to the east it is, -1 to 1 */
    int behind(float up, float x) {
        int c;
        if (up < 0) {
            c = Style.mix(edge, under, clamp(-up / 25f));
        } else {
            float k = 1f - clamp(up / 75f);
            c = Style.mix(top, edge, k * k * (3f - 2f * k) * k);
        }
        if (glow != null) {
            float side = clamp(Math.sin(angle * 2 * Math.PI) > 0 ? -x : x), near = clamp(1f - Math.abs(up) / 35f);
            c = Style.mix(c, rgb(Math.round(glow[0] * 255), Math.round(glow[1] * 255), Math.round(glow[2] * 255)), glow[3] * side * side * near * near);
        }
        return c;
    }

    /** How much of a photo there is at this height. */
    float solid(float up) {
        return clamp((up - LOW) / FADE_LOW) * clamp((high - up) / ((high - LOW) * FADE_HIGH));
    }

    /** The sun or the moon: the middle of it, and which way right and down are on it. All are one long. */
    double[][] body(boolean moon) {
        double a = (angle + (moon ? 0.5 : 0)) * 2 * Math.PI, sin = Math.sin(a), cos = Math.cos(a);
        double[] at = {-sin, cos, 0}, right = {0, 0, -1}, down = {-cos, -sin, 0};
        if (sky.image(moon ? Sky.Slot.MOON : Sky.Slot.SUN) == null) {
            return new double[][] {at, right, moon ? new double[] {cos, sin, 0} : down};
        }
        // It rolls over on the way, or it would stand on its head when it comes up.
        double r = Math.PI / 2 * (1 - sin), c = Math.cos(r), s = Math.sin(r);
        return new double[][] {at, {down[0] * s, down[1] * s, -c}, {down[0] * c, down[1] * c, s}};
    }

    /** Half as wide as it is, one away. */
    float size(boolean moon) {
        return (moon ? 0.2f : 0.3f) * sky.get(moon ? Sky.N.MOON : Sky.N.SUN) / 100f;
    }

    /** How far up on each side a picture that is not square goes. */
    static float[] shape(Img i) {
        float most = Math.max(i.w, i.h);
        return new float[] {i.w / most, i.h / most};
    }

    /** Which side of the box is seen there, and where on it. */
    static Sky.Slot side(double x, double y, double z, double[] uv) {
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z), m = Math.max(ax, Math.max(ay, az)) * 2;
        Sky.Slot s;
        double u, v = 0.5 - y / m;
        if (ay >= ax && ay >= az) {
            s = y > 0 ? Sky.Slot.UP : Sky.Slot.DOWN;
            u = 0.5 + x / m;
            v = y > 0 ? 0.5 - z / m : 0.5 + z / m;
        } else if (az >= ax) {
            s = z < 0 ? Sky.Slot.NORTH : Sky.Slot.SOUTH;
            u = z < 0 ? 0.5 + x / m : 0.5 - x / m;
        } else {
            s = x > 0 ? Sky.Slot.EAST : Sky.Slot.WEST;
            u = x > 0 ? 0.5 + z / m : 0.5 - z / m;
        }
        uv[0] = u;
        uv[1] = v;
        return s;
    }

    /** Where on a photo that goes round this many times, every other time mirrored. @param round 0 to 1 */
    float across(float round) {
        float at = round * times;
        int n = (int) Math.floor(at);
        return (n & 1) == 0 ? at - n : 1f - (at - n);
    }

    private static final double[][] STARS = new double[6000][];

    static {
        Random r = new Random(10842L); // where the game has them
        for (int i = 0; i < STARS.length;) {
            double x = r.nextFloat() * 2f - 1f, y = r.nextFloat() * 2f - 1f, z = r.nextFloat() * 2f - 1f, size = 0.15f + r.nextFloat() * 0.1f;
            double d = x * x + y * y + z * z;
            if (d < 1 && d > 0.01) {
                d = 1 / Math.sqrt(d);
                STARS[i++] = new double[] {x * d, y * d, z * d, size / 100, r.nextDouble() * Math.PI * 2};
            }
        }
    }

    /** Where they are at noon: x, y, z, half as wide as it is one away, and how it is turned. */
    static double[] star(int i) {
        return STARS[i];
    }

    static int stars(Sky s) {
        return 15 * s.get(Sky.N.STARS);
    }

    // ---- a picture of it -------------------------------------------------------------------

    private static int over(int under, int c, float a) {
        return Style.mix(under, c | 255 << 24, a * (c >>> 24) / 255f);
    }

    private static int in(Img i, double u, double v) {
        return i.at((float) (u * i.w), (float) (v * i.h));
    }

    /** What is seen in this direction, without stars and clouds. The three make one that is one long. */
    int at(double x, double y, double z) {
        float up = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, y))));
        double flat = Math.sqrt(x * x + z * z);
        int c = behind(up, flat < 1e-6 ? 0f : (float) (x / flat));
        long now = Pictures.now();
        if (sky.kind == Sky.Kind.SIDES) {
            double t = Math.toRadians(turn), cos = Math.cos(t), sin = Math.sin(t);
            double[] uv = new double[2];
            Film f = sky.film(side(x * cos + z * sin, y, z * cos - x * sin, uv));
            if (f != null) {
                c = over(c, Img.times(in(f.at(now, 0), uv[0], uv[1]), dayTint), 1f);
            }
        } else if (day != null || dark != null) {
            float round = (float) (Math.toDegrees(Math.atan2(x, -z)) - turn) / 360f + 0.5f, u = round - (float) Math.floor(round), v = 0.5f - up / 180f, much = 1f;
            if (sky.kind == Sky.Kind.PHOTO) {
                u = across(u);
                v = (high - up) / (high - LOW);
                much = solid(up);
            }
            if (much > 0f && day != null) {
                c = over(c, Img.times(in(day.at(now, 0), u, v), dayTint), much);
            }
            if (much > 0f && dark != null && night > 0f) {
                c = over(c, Img.times(in(dark.at(now, 0), u, v), nightTint), much * night);
            }
        }
        return c;
    }

    /** A body on top of what is there. @param plain what the game has. It is lit up, and has no edges to be seen */
    int body(int c, boolean moon, double x, double y, double z, double[][] b, float size, Img plain) {
        double front = x * b[0][0] + y * b[0][1] + z * b[0][2];
        if (front <= 0.05 || size <= 0) {
            return c;
        }
        Film f = sky.film(moon ? Sky.Slot.MOON : Sky.Slot.SUN);
        Img i = f == null ? plain : f.at(Pictures.now(), 0);
        if (i == null || f == null && sky.image(moon ? Sky.Slot.MOON : Sky.Slot.SUN) != null) {
            return c;
        }
        float[] shape = f == null ? new float[] {1, 1} : shape(i);
        double u = 0.5 + (x * b[1][0] + y * b[1][1] + z * b[1][2]) / front / (2 * size * shape[0]);
        double v = 0.5 + (x * b[2][0] + y * b[2][1] + z * b[2][2]) / front / (2 * size * shape[1]);
        if (u < 0 || u >= 1 || v < 0 || v >= 1) {
            return c;
        }
        int p = in(i, u, v);
        if (f != null) {
            return over(c, p, 1f);
        }
        int out = 255 << 24;
        for (int s = 0; s < 24; s += 8) {
            out |= Math.min(255, (c >> s & 255) + (p >> s & 255) * (p >>> 24) / 255) << s;
        }
        return out;
    }
}
