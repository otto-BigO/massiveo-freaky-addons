package com.otto.cellescanner;

import java.nio.ByteBuffer;
import java.security.MessageDigest;

/** A picture somebody has put in, or a moving one. It is called by what is in it, so the same picture is only kept once. */
final class Film {

    final String name;
    final Img[] frames;
    /** How long each frame is there, in milliseconds. */
    final int ms;
    private Img[] soft;
    private int softness;

    Film(Img[] frames, int ms) {
        this(name(frames, ms), frames, ms);
    }

    Film(String name, Img[] frames, int ms) {
        this.name = name;
        this.frames = frames;
        this.ms = Math.max(20, ms);
    }

    /** What it shows at this time. @param blur 0 to 20 */
    Img at(long time, int blur) {
        int i = (int) (time / ms % frames.length);
        if (blur <= 0) {
            return frames[i];
        }
        if (soft == null || softness != blur) {
            soft = new Img[frames.length];
            softness = blur;
        }
        if (soft[i] == null) {
            soft[i] = frames[i].blurred(blur);
        }
        return soft[i];
    }

    private static String name(Img[] frames, int ms) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            for (Img i : frames) {
                ByteBuffer b = ByteBuffer.allocate(8 + i.argb.length * 4);
                b.putInt(i.w).putInt(i.h).asIntBuffer().put(i.argb);
                d.update(b.array());
            }
            StringBuilder s = new StringBuilder();
            byte[] sum = d.digest();
            for (int i = 0; i < 8; i++) {
                s.append(String.format("%02x", sum[i]));
            }
            return frames.length == 1 ? s.toString() : s + "-" + frames.length + "-" + Math.max(20, Math.min(9999, ms));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
