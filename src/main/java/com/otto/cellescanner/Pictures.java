package com.otto.cellescanner;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.ref.SoftReference;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pictures of the themes: png files in the folder "images" of each. One is
 * read in the background the first time it is drawn, and until it is there
 * nothing is. A moving one has its frames under each other in the same file.
 */
final class Pictures {

    /** The most there may be in one, counted before it is unpacked. */
    static final int SIDE = 4096, FRAMES = 120, PIXELS = 4096 * 2048;
    private static final Pattern NAME = Pattern.compile("[0-9a-f]{16}(?:-(\\d{1,3})-(\\d{2,4}))?");
    /** A file that was not there is looked for again after this long. */
    private static final long AGAIN = 5000;

    private static File root;
    private static boolean waits;
    private static final Map<String, SoftReference<Film>> READ = new HashMap<String, SoftReference<Film>>();
    /** Those that are not in a file yet, so they must not be forgotten. */
    private static final Map<String, Film> NEW = new HashMap<String, Film>();
    private static final Map<String, Long> ASKED = new HashMap<String, Long>();
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Massiveo-Pictures");
        t.setDaemon(true);
        return t;
    });

    private Pictures() {
    }

    static synchronized void init(File themes) {
        root = themes;
        READ.clear();
        ASKED.clear();
        if (!waits) {
            waits = true; // for a picture that was put in right before the game was closed
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    WORK.submit(() -> { }).get(5, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception late) {
                    System.err.println("[CelleScanner] Pictures not saved in time: " + late);
                }
            }));
        }
    }

    /** Whether it could be the name of one, and nothing else such as a way out of the folder. */
    static boolean named(String s) {
        return s != null && NAME.matcher(s).matches();
    }

    /** The clock moving pictures go by. It stands still when animations are switched off. */
    static long now() {
        return MassiveOsFreakyAddons.config != null && MassiveOsFreakyAddons.config.hubMotion ? System.currentTimeMillis() : 0L;
    }

    static synchronized String add(Film f) {
        if (get(f.name) == null) {
            NEW.put(f.name, f);
        }
        return f.name;
    }

    /** Null while it is being read, and when there is no such picture. */
    static synchronized Film get(String name) {
        Film f = NEW.get(name);
        SoftReference<Film> r = f == null ? READ.get(name) : null;
        f = r == null ? f : r.get();
        long now = System.currentTimeMillis();
        if (f == null && root != null && named(name) && (!ASKED.containsKey(name) || now - ASKED.get(name) > AGAIN)) {
            ASKED.put(name, now);
            WORK.execute(() -> load(name));
        }
        return f;
    }

    /** The same, but not before it is read. For when the game is on its way up, and has to have it now. */
    static Film wait(String name) {
        Film f = get(name);
        if (f == null && root != null && named(name)) {
            load(name);
            f = get(name);
        }
        return f;
    }

    private static void load(String name) {
        File file = find(name);
        if (file == null) {
            return;
        }
        try {
            Film f = read(file, name);
            synchronized (Pictures.class) {
                READ.put(name, new SoftReference<Film>(f));
                ASKED.remove(name);
            }
        } catch (Throwable e) { // also when there is no memory for it
            System.err.println("[CelleScanner] Picture not read: " + file + ": " + e);
        }
    }

    /** Those of all the themes. */
    static File[] folders() {
        File[] themes = root == null ? null : root.listFiles();
        return themes == null ? new File[0] : themes;
    }

    static File find(String name) {
        for (File t : folders()) {
            File f = new File(t, "images/" + name + ".png");
            if (f.isFile()) {
                return f;
            }
        }
        return null;
    }

    static Film read(File file, String name) throws IOException {
        Matcher m = NAME.matcher(name);
        if (!m.matches()) {
            throw new IOException("name");
        }
        int n = m.group(1) == null ? 1 : Integer.parseInt(m.group(1));
        Img all = png(file, SIDE, n);
        if (n < 1 || n > FRAMES || all.h % n != 0) {
            throw new IOException("frames");
        }
        Img[] frames = new Img[n];
        int h = all.h / n;
        for (int i = 0; i < n; i++) {
            frames[i] = n == 1 ? all : new Img(all.w, h, java.util.Arrays.copyOfRange(all.argb, i * h * all.w, (i + 1) * h * all.w), true);
        }
        return new Film(name, frames, n == 1 ? 1000 : Integer.parseInt(m.group(2)));
    }

    /** A png, which has to say that it is no larger than this before any of it is unpacked. */
    static Img png(File file, int side, int down) throws IOException {
        ImageInputStream in = ImageIO.createImageInputStream(file);
        if (in == null) {
            throw new IOException("no file");
        }
        try {
            Iterator<ImageReader> it = ImageIO.getImageReadersByFormatName("png");
            ImageReader r = it.next();
            try {
                r.setInput(in, true, true);
                int w = r.getWidth(0), h = r.getHeight(0);
                if (w < 1 || h < 1 || w > side || h > (long) side * down || (long) w * h > PIXELS) {
                    throw new IOException("too large: " + w + "x" + h);
                }
                BufferedImage img = r.read(0);
                return new Img(w, h, img.getRGB(0, 0, w, h, null, 0, w), true);
            } finally {
                r.dispose();
            }
        } catch (RuntimeException e) { // what the reader does with a file that is broken
            throw new IOException(e);
        } finally {
            in.close();
        }
    }

    /** Sees to it that a theme has its pictures in its own folder. In the background: a large one takes a while to pack. */
    static void keep(Collection<String> names, File theme) {
        for (String name : names) {
            File file = new File(theme, "images/" + name + ".png");
            if (!named(name) || file.isFile()) {
                continue;
            }
            WORK.execute(() -> {
                try {
                    Film f;
                    synchronized (Pictures.class) {
                        f = NEW.get(name);
                    }
                    File other = f == null ? find(name) : null;
                    if (file.isFile() || f == null && other == null || !theme.isDirectory()) {
                        return;
                    }
                    Files.createDirectories(file.getParentFile().toPath());
                    File tmp = new File(file.getPath() + ".tmp");
                    if (other != null) {
                        Files.copy(other.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    } else {
                        write(f.frames, tmp);
                    }
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    if (f != null) {
                        synchronized (Pictures.class) {
                            READ.put(name, new SoftReference<Film>(f));
                            NEW.remove(name);
                        }
                    }
                } catch (Throwable e) {
                    System.err.println("[CelleScanner] Picture not saved: " + file + ": " + e);
                }
            });
        }
    }

    /** After the pictures that are on their way to the disk are there. In the background too. */
    static void later(Runnable r) {
        WORK.execute(r);
    }

    /** Waits for what has been asked for so far. For the tests. */
    static void settle() throws Exception {
        WORK.submit(() -> { }).get();
    }

    /** Under each other in one png. Only the pixels: nothing of what the file it came from said about itself. */
    static void write(Img[] frames, File to) throws IOException {
        int w = frames[0].w, h = frames[0].h;
        BufferedImage img = new BufferedImage(w, h * frames.length, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < frames.length; i++) {
            img.setRGB(0, i * h, w, h, frames[i].argb, 0, w);
        }
        ImageIO.write(img, "png", to);
    }

    /** Takes away the pictures the theme no longer uses. @param json all of its file */
    static void tidy(File theme, String json) {
        File[] all = new File(theme, "images").listFiles();
        for (File f : all == null ? new File[0] : all) {
            String name = f.getName().replaceFirst("\\.png$", "");
            if (named(name) && !json.contains(name)) {
                f.delete();
            }
        }
    }
}
