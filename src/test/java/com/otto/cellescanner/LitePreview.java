package com.otto.cellescanner;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Draws the Lite window into picture files, without the game. The window is
 * written against LiteCanvas, so this is the same drawing code the game runs,
 * with the game's own font read out of its jar. It is how the look was worked
 * out: a second to draw a page, instead of a minute and a half to start the
 * client and open it.
 *
 *     ./gradlew litePreview        writes build/lite-preview/*.png
 */
public class LitePreview {

    /** A LiteCanvas that paints into an image, a pixel per GUI pixel. */
    static final class Picture implements LiteCanvas {
        final BufferedImage img;
        private final BufferedImage font;
        private final int[] width = new int[256];
        // The game's own table of which character sits where on its font sheet.
        private static final String SHEET = "ÀÁÂÈÊËÍÓÔÕÚßãõğİ"
                + "ıŒœŞşŴŵžȇ\u0000\u0000\u0000\u0000\u0000\u0000\u0000"
                + " !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u0000"
                + "ÇüéâäàåçêëèïîìÄÅ"
                + "ÉæÆôöòûùÿÖÜø£Ø×ƒ";

        Picture(int w, int h) throws Exception {
            img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            font = ImageIO.read(LitePreview.class.getResourceAsStream("/assets/minecraft/textures/font/ascii.png"));
            int cell = font.getWidth() / 16;
            for (int i = 0; i < 256; i++) {
                int cx = (i % 16) * cell, cy = (i / 16) * cell;
                int last = -1;
                for (int x = cell - 1; x >= 0 && last < 0; x--) {
                    for (int y = 0; y < cell; y++) {
                        if ((font.getRGB(cx + x, cy + y) >>> 24) != 0) {
                            last = x;
                            break;
                        }
                    }
                }
                width[i] = i == 32 ? 4 : (int) (0.5 + (last + 1) * (8.0 / cell)) + 1;
            }
        }

        private void dot(int x, int y, int rgb, int tone) {
            if (x < 0 || y < 0 || x >= img.getWidth() || y >= img.getHeight()) {
                return;
            }
            boolean ax = (x & 1) == 0, ay = (y & 1) == 0;
            boolean on = tone >= SOLID || (tone == QUARTER && ax && ay) || (tone == HALF && ax == ay)
                    || (tone == MOST && (ax || ay));
            if (on) {
                img.setRGB(x, y, rgb);
            }
        }

        public void rect(int x, int y, int w, int h, int rgb, int tone) {
            for (int i = 0; i < w; i++) {
                for (int j = 0; j < h; j++) {
                    dot(x + i, y + j, rgb, tone);
                }
            }
        }

        public void tri(float ax, float ay, float bx, float by, float cx, float cy, int rgb, int tone) {
            int x0 = (int) Math.floor(Math.min(ax, Math.min(bx, cx))), x1 = (int) Math.ceil(Math.max(ax, Math.max(bx, cx)));
            int y0 = (int) Math.floor(Math.min(ay, Math.min(by, cy))), y1 = (int) Math.ceil(Math.max(ay, Math.max(by, cy)));
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    float px = x + 0.5f, py = y + 0.5f;
                    float d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
                    float d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
                    float d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
                    boolean neg = d1 < 0 || d2 < 0 || d3 < 0, pos = d1 > 0 || d2 > 0 || d3 > 0;
                    if (!(neg && pos)) {
                        dot(x, y, rgb, tone);
                    }
                }
            }
        }

        public void text(String s, int x, int y, int rgb, int scale) {
            int cell = font.getWidth() / 16;
            for (int n = 0; n < s.length(); n++) {
                int i = SHEET.indexOf(s.charAt(n));
                if (i < 0) {
                    i = '?';
                }
                int cx = (i % 16) * cell, cy = (i / 16) * cell;
                for (int gx = 0; gx < 8; gx++) {
                    for (int gy = 0; gy < 8; gy++) {
                        if ((font.getRGB(cx + gx * cell / 8, cy + gy * cell / 8) >>> 24) != 0) {
                            rect(x + gx * scale, y + gy * scale, scale, scale, rgb, SOLID);
                        }
                    }
                }
                x += width[i] * scale;
            }
        }

        public int textWidth(String s) {
            int w = 0;
            for (int n = 0; n < s.length(); n++) {
                int i = SHEET.indexOf(s.charAt(n));
                w += width[i < 0 ? '?' : i];
            }
            return w;
        }
    }

    /** Something like a mine behind the window, so the picture shows what it looks like over the game. */
    private static void world(Picture p) {
        Random rng = new Random(4);
        int w = p.img.getWidth(), h = p.img.getHeight();
        for (int by = 0; by < h; by += 16) {
            for (int bx = 0; bx < w; bx += 16) {
                int base = by < 96 ? 0x7FA8E0 : (rng.nextInt(9) == 0 ? 0xB0A090 : 0x777777);
                int shade = by < 96 ? 0 : rng.nextInt(28) - 14;
                int r = clamp(((base >> 16) & 255) + shade), g = clamp(((base >> 8) & 255) + shade), b = clamp((base & 255) + shade);
                for (int y = by; y < Math.min(h, by + 16); y++) {
                    for (int x = bx; x < Math.min(w, bx + 16); x++) {
                        p.img.setRGB(x, y, (r << 16) | (g << 8) | b);
                    }
                }
            }
        }
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    /** Every icon at one, two and four pixels to the square, side by side: for working on the drawings. */
    private static void iconSheet(File out) throws Exception {
        int zoom = 4;
        Picture p = new Picture(7 * 72 + 8, 124);
        p.rect(0, 0, p.img.getWidth(), p.img.getHeight(), LiteCanvas.PAPER, LiteCanvas.SOLID);
        for (int i = 0; i < 7; i++) {
            LiteIcons.draw(p, i, 8 + i * 72, 6, 1, 0);
            LiteIcons.draw(p, i, 8 + i * 72, 26, 2, 0);
            LiteIcons.draw(p, i, 4 + i * 72, 60, 4, 0);
        }
        BufferedImage big = new BufferedImage(p.img.getWidth() * zoom, p.img.getHeight() * zoom, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < big.getHeight(); y++) {
            for (int x = 0; x < big.getWidth(); x++) {
                big.setRGB(x, y, p.img.getRGB(x / zoom, y / zoom));
            }
        }
        ImageIO.write(big, "png", new File(out, "icons.png"));
    }

    /** Every model at six moments of its turn, large: for working on the models. */
    private static void models(File out) throws Exception {
        int cw = 118, ch = 92, zoom = 3;
        Picture p = new Picture(6 * (cw + 4) + 4, 7 * (ch + 4) + 4);
        p.rect(0, 0, p.img.getWidth(), p.img.getHeight(), LiteCanvas.PAPER, LiteCanvas.SOLID);
        for (int m = 0; m < 7; m++) {
            for (int k = 0; k < 6; k++) {
                LiteModel.draw(p, m, 4 + k * (cw + 4), 4 + m * (ch + 4), cw, ch, 2000L + k * 1900L, k % 2 == 0);
            }
        }
        BufferedImage big = new BufferedImage(p.img.getWidth() * zoom, p.img.getHeight() * zoom,
                BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < big.getHeight(); y++) {
            for (int x = 0; x < big.getWidth(); x++) {
                big.setRGB(x, y, p.img.getRGB(x / zoom, y / zoom));
            }
        }
        ImageIO.write(big, "png", new File(out, "models.png"));
    }

    /**
     * The Auto Mine page as a run of frames a fifteenth of a second apart, in
     * build/lite-preview/frames: one whole turn of the model. A still picture
     * shows the layout; the shiver of the pen and the wobble of the model only
     * show when it moves.
     */
    private static void frames(File out, LiteUi ui, int w, int h) throws Exception {
        File dir = new File(out, "frames");
        dir.mkdirs();
        ui.select(0);
        Picture p = new Picture(w, h);
        for (int i = 0; i < 64; i++) {
            world(p);
            p.rect(0, 0, w, h, LiteCanvas.INK, LiteCanvas.QUARTER);
            ui.draw(p, w, h, 0, 0, 1056L + i * 66L);
            ImageIO.write(p.img, "png", new File(dir, String.format("f%02d.png", i)));
        }
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "build/lite-preview");
        out.mkdirs();
        iconSheet(out);
        File cfgFile = File.createTempFile("lite-preview", ".json");
        cfgFile.delete();
        CelleConfig config = new CelleConfig(cfgFile);
        config.migrateMineProfiles();
        config.autoMineEnabled = true;
        config.antiAfkEnabled = true;
        config.activeMineProfile().name = "B-minen";
        config.activeMineProfile().areaSet = true;
        config.activeMineProfile().shopSet = true;
        MassiveOsFreakyAddons.config = config;

        // There is no bot running here to ask, so the Auto Mine page is given
        // something to show: what it says a little way into a mine.
        LiteFeatures.Feature mine = LiteFeatures.all().get(0);
        mine.status = () -> "miner lag 12 af 19";
        mine.progress = () -> Float.valueOf(0.61f);
        mine.stats = () -> new String[] {"Blokke", "412", "Jern", "37", "Hakke", "80%", "Tid", "12 min"};

        int w = 427, h = 240, zoom = 3;
        LiteUi ui = new LiteUi("Freaky Addons Lite", MassiveOsFreakyAddons.VERSION, null);
        int x0 = (w - LiteUi.W) / 2, y0 = (h - LiteUi.H) / 2;
        int n = 0;
        for (int i = 0; i < LiteFeatures.all().size(); i++) {
            LiteFeatures.Feature f = LiteFeatures.all().get(i);
            ui.select(i);
            for (int t = 0; t < Math.max(1, f.tabs.size()); t++) {
                Picture p = new Picture(w, h);
                world(p);
                p.rect(0, 0, w, h, LiteCanvas.INK, LiteCanvas.QUARTER); // the game dimmed behind the window
                // The mouse parked on something different each time, and a different moment of the turn.
                int mx = x0 + 150 + (n * 37) % 200, my = y0 + 100 + (n * 23) % 80;
                ui.draw(p, w, h, mx, my, 1000L + n * 430L);
                BufferedImage big = new BufferedImage(w * zoom, h * zoom, BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < h * zoom; y++) {
                    for (int x = 0; x < w * zoom; x++) {
                        big.setRGB(x, y, p.img.getRGB(x / zoom, y / zoom));
                    }
                }
                String tab = f.tabs.size() > 1 ? "-" + f.tabs.get(t).name.toLowerCase() : "";
                File out2 = new File(out, String.format("lite-%02d-%s%s.png", ++n,
                        f.name.toLowerCase().replace(' ', '-'), tab));
                ImageIO.write(big, "png", out2);
                System.out.println("wrote " + out2);
                ui.stepTab(1);
            }
        }
        models(out);
        frames(out, ui, w, h);
    }
}
