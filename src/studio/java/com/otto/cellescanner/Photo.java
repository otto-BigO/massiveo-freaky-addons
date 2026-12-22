package com.otto.cellescanner;

import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.BufferedInputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Makes a picture for a theme out of a file somebody has: turned the right way
 * up, no larger than there is any use for, and only the pixels. Not on the
 * game's own thread, since a photo takes a moment.
 */
final class Photo {

    private static final long LARGEST_FILE = 120L << 20, LARGEST = 150000000L, AT_ONCE = 16000000L;
    /** The most pixels in all the frames of a moving one. */
    private static final int MOVING = 4000000, MOVING_SIDE = 640;

    /** For what is inside a box. The sky is the one that is larger. */
    private static final int USUAL = 2048;

    private Photo() {
    }

    static boolean mac() {
        return System.getProperty("os.name").toLowerCase().contains("mac");
    }

    static Film read(File f) throws IOException {
        return read(f, USUAL);
    }

    /** @param side no use for more pixels than this along a side */
    static Film read(File f, int side) throws IOException {
        if (!f.isFile() || f.length() > LARGEST_FILE) {
            throw new IOException("Filen er for stor.");
        }
        try {
            return open(f, turn(f), side);
        } catch (IOException | RuntimeException e) {
            if (!mac() || "Filen er for stor.".equals(e.getMessage())) {
                throw e instanceof IOException ? (IOException) e : new IOException(e);
            }
            File jpg = File.createTempFile("massiveo", ".jpg");
            try { // what a phone makes, which Java cannot read but the Mac can
                Process p = new ProcessBuilder("sips", "-Z", "" + side, "-s", "format", "jpeg", f.getPath(), "--out", jpg.getPath())
                        .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
                if (!p.waitFor(30, TimeUnit.SECONDS)) {
                    p.destroy();
                    throw new IOException("Kan ikke læse billedet.");
                }
                return open(jpg, turn(jpg), side);
            } catch (InterruptedException stopped) {
                throw new IOException(stopped);
            } finally {
                jpg.delete();
            }
        }
    }

    /** What was copied as a picture and not as a file. */
    static Film of(Image image) throws IOException {
        int w = image.getWidth(null), h = image.getHeight(null);
        if (w < 1 || h < 1 || (long) w * h > AT_ONCE * 4) {
            throw new IOException("Kan ikke læse billedet.");
        }
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return new Film(new Img[] {fit(img(b), USUAL)}, 1000);
    }

    static Film open(File f, int turn, int side) throws IOException {
        ImageInputStream in = ImageIO.createImageInputStream(f);
        if (in == null) {
            throw new IOException("Kan ikke læse billedet.");
        }
        try {
            Iterator<ImageReader> all = ImageIO.getImageReaders(in);
            if (!all.hasNext()) {
                throw new IOException("Kan ikke læse billedet.");
            }
            ImageReader r = all.next();
            try {
                boolean gif = r.getFormatName().equalsIgnoreCase("gif");
                r.setInput(in, false, false);
                int w = r.getWidth(0), h = r.getHeight(0);
                if (w < 1 || h < 1 || w > 30000 || h > 30000 || (long) w * h > LARGEST) {
                    throw new IOException("Filen er for stor.");
                }
                if (gif && r.getNumImages(true) > 1) {
                    return moving(r);
                }
                ImageReadParam how = r.getDefaultReadParam();
                int skip = (int) Math.ceil(Math.sqrt((double) w * h / Math.max(AT_ONCE, side > USUAL ? 2 * AT_ONCE : 0)));
                if (skip > 1) {
                    how.setSourceSubsampling(skip, skip, 0, 0);
                }
                return new Film(new Img[] {turned(fit(img(r.read(0, how)), side), turn)}, 1000);
            } finally {
                r.dispose();
            }
        } finally {
            in.close();
        }
    }

    private static Img img(BufferedImage b) {
        int w = b.getWidth(), h = b.getHeight();
        return new Img(w, h, b.getRGB(0, 0, w, h, null, 0, w), true);
    }

    private static Img fit(Img i, int side) {
        int most = side > USUAL ? Pictures.PIXELS : 6000000;
        double k = Math.min(1.0, Math.min(side / (double) Math.max(i.w, i.h), Math.sqrt(most / ((double) i.w * i.h))));
        return i.sized(Math.max(1, (int) (i.w * k)), Math.max(1, (int) (i.h * k)));
    }

    // ---- pictures that move ----------------------------------------------------------

    /** Each frame is only what has changed since the one before, so they are laid on top of each other. */
    private static Film moving(ImageReader r) throws IOException {
        int n = r.getNumImages(true), w = 0, h = 0;
        Node screen = child(r.getStreamMetadata() == null ? null : r.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
        if (screen != null) {
            w = number(screen, "logicalScreenWidth");
            h = number(screen, "logicalScreenHeight");
        }
        w = Math.max(w, r.getWidth(0));
        h = Math.max(h, r.getHeight(0));
        if ((long) w * h > AT_ONCE) {
            throw new IOException("Filen er for stor.");
        }
        int every = (n + Pictures.FRAMES - 1) / Pictures.FRAMES, kept = (n + every - 1) / every;
        double k = Math.min(1.0, Math.min(MOVING_SIDE / (double) Math.max(w, h), Math.sqrt(MOVING / ((double) w * h * kept))));
        int tw = Math.max(1, (int) (w * k)), th = Math.max(1, (int) (h * k));
        BufferedImage all = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = all.createGraphics();
        List<Img> out = new ArrayList<Img>();
        long time = 0;
        int seen = 0;
        try {
            for (int i = 0; i < n; i++) {
                BufferedImage one;
                Node about;
                try {
                    one = r.read(i);
                    about = r.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                } catch (IOException | RuntimeException broken) {
                    break; // those before it can still be used
                }
                Node at = child(about, "ImageDescriptor"), how = child(about, "GraphicControlExtension");
                int x = number(at, "imageLeftPosition"), y = number(at, "imageTopPosition"), wait = number(how, "delayTime");
                String after = how == null || how.getAttributes().getNamedItem("disposalMethod") == null ? ""
                        : how.getAttributes().getNamedItem("disposalMethod").getNodeValue();
                BufferedImage before = null;
                if (after.equals("restoreToPrevious")) {
                    before = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                    before.setData(all.getData());
                }
                g.drawImage(one, x, y, null);
                time += wait < 2 ? 100 : wait * 10; // what browsers do with one that says 0
                seen++;
                if (i % every == 0) {
                    out.add(img(all).sized(tw, th));
                }
                if (before != null) {
                    all.setData(before.getData());
                } else if (after.equals("restoreToBackgroundColor")) {
                    g.setComposite(AlphaComposite.Clear);
                    g.fillRect(x, y, one.getWidth(), one.getHeight());
                    g.setComposite(AlphaComposite.SrcOver);
                }
            }
        } finally {
            g.dispose();
        }
        if (out.isEmpty()) {
            throw new IOException("Kan ikke læse billedet.");
        }
        return new Film(out.toArray(new Img[0]), (int) Math.min(9999, time * every / Math.max(1, seen)));
    }

    private static Node child(Node of, String name) {
        for (Node n = of == null ? null : of.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeName().equals(name)) {
                return n;
            }
        }
        return null;
    }

    private static int number(Node n, String name) {
        Node a = n == null ? null : n.getAttributes().getNamedItem(name);
        try {
            return a == null ? 0 : Math.max(0, Math.min(100000, Integer.parseInt(a.getNodeValue())));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---- which way up ------------------------------------------------------------------

    /** What a camera has written about how it was held: 1 is straight. */
    static int turn(File f) {
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            try {
                if (in.readUnsignedShort() != 0xFFD8) {
                    return 1;
                }
                for (int i = 0; i < 40; i++) {
                    int mark = in.readUnsignedShort(), long2 = in.readUnsignedShort() - 2;
                    if (mark >>> 8 != 0xFF || mark == 0xFFDA || long2 < 0) {
                        return 1;
                    }
                    byte[] b = new byte[long2];
                    in.readFully(b);
                    if (mark == 0xFFE1 && long2 > 14 && b[0] == 'E' && b[1] == 'x' && b[2] == 'i' && b[3] == 'f') {
                        return turn(b);
                    }
                }
            } finally {
                in.close();
            }
        } catch (IOException | RuntimeException none) {
            // then it is as it is
        }
        return 1;
    }

    private static int turn(byte[] b) {
        boolean small = b[6] == 'I';
        int at = 6 + (at(b, 10, 2, small) << 16 | at(b, 12, 2, small));
        if (small) {
            at = 6 + (at(b, 12, 2, true) << 16 | at(b, 10, 2, true));
        }
        int n = at(b, at, 2, small);
        for (int i = 0; i < n; i++) {
            int e = at + 2 + i * 12;
            if (at(b, e, 2, small) == 0x112) {
                int v = at(b, e + 8, 2, small);
                return v >= 1 && v <= 8 ? v : 1;
            }
        }
        return 1;
    }

    private static int at(byte[] b, int i, int n, boolean small) {
        int x = b[i] & 255, y = b[i + 1] & 255;
        return small ? y << 8 | x : x << 8 | y;
    }

    static Img turned(Img i, int how) {
        if (how == 1) {
            return i;
        }
        boolean side = how > 4;
        int w = side ? i.h : i.w, h = side ? i.w : i.h;
        int[] a = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int sx = side ? y : x, sy = side ? x : y;
                if (how == 2 || how == 3 || how == 7 || how == 8) {
                    sx = i.w - 1 - sx;
                }
                if (how == 3 || how == 4 || how == 6 || how == 7) {
                    sy = i.h - 1 - sy;
                }
                a[y * w + x] = i.argb[sy * i.w + sx];
            }
        }
        return new Img(w, h, a, true);
    }
}
