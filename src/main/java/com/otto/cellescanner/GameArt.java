package com.otto.cellescanner;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** The pictures as they are without a theme: the game's, or those of the resource pack that is on. */
final class GameArt {

    private static final Map<String, Img> READ = new HashMap<String, Img>();
    /** Where they come from: null when there is no such picture. In a test it is the game's own jar. */
    static volatile Function<String, InputStream> source = path -> GameArt.class.getResourceAsStream(
            "/assets/" + (path.indexOf(':') < 0 ? "minecraft/" + path : path.replace(':', '/')));

    private GameArt() {
    }

    /** Another resource pack may be on. */
    static synchronized void forget() {
        READ.clear();
    }

    /** @param path "textures/gui/icons.png", or with "cellescanner:" before it. Null when it is not there */
    static synchronized Img get(String path) {
        if (READ.containsKey(path)) {
            return READ.get(path);
        }
        Img out = null;
        try {
            InputStream in = source.apply(path);
            if (in != null) {
                try {
                    BufferedImage b = ImageIO.read(in);
                    if (b != null) {
                        out = new Img(b.getWidth(), b.getHeight(), b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth()), false);
                    }
                } finally {
                    in.close();
                }
            }
        } catch (Exception e) {
            System.err.println("[CelleScanner] Not read: " + path + ": " + e);
        }
        READ.put(path, out);
        return out;
    }

    /** One from the sheet of blocks and items, by the game's name for it. One that moves has its frames under each other. */
    static Img sprite(String name) {
        int colon = name.indexOf(':');
        String of = colon < 0 ? "minecraft" : name.substring(0, colon);
        return get((of.equals("minecraft") ? "" : of + ":") + "textures/" + name.substring(colon + 1) + ".png");
    }

    /** The first frame of it. Null when there is no such one. */
    static Img tile(String name) {
        Img i = sprite(name);
        return i == null ? null : frame(i, 0);
    }

    static Img frame(Img strip, int n) {
        int side = Math.min(strip.w, strip.h), all = Math.max(1, strip.h / side);
        if (all == 1 && strip.w == side) {
            return strip;
        }
        int[] a = new int[side * side];
        for (int y = 0; y < side; y++) {
            System.arraycopy(strip.argb, (n % all * side + y) * strip.w, a, y * side, side);
        }
        return new Img(side, side, a, false);
    }

    /** What a set of armour looks like when it is worn, before a theme. @param pack the one that is chosen in the mod */
    static Img worn(String set, int layer, String pack) {
        int level = set.charAt(set.length() - 1) - '0';
        String of = set.substring(0, set.length() - 2);
        return get(level == 0 ? "textures/models/armor/" + of + "_layer_" + layer + ".png"
                : "cellescanner:textures/models/armor/" + pack + "/" + of + "_p" + level + "_layer_" + layer + ".png");
    }
}
