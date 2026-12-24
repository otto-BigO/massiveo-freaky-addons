package com.otto.cellescanner;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The files of a theme that are not pictures: sounds and letters. They are kept
 * the way {@link Pictures} are, in a folder of their own in each theme, under a
 * name that is made from what is in them, and read in the background.
 */
final class Extras {

    enum Kind {
        SOUND("sounds", ".ogg", 2 << 20) {
            @Override
            Object read(byte[] b) throws IOException {
                return Ogg.read(b);
            }

            @Override
            byte[] bytes(Object o) {
                return ((Ogg) o).bytes;
            }
        },
        FONT("fonts", ".ttf", 5 << 20) {
            @Override
            Object read(byte[] b) throws IOException {
                return new Letter(b);
            }

            @Override
            byte[] bytes(Object o) {
                return ((Letter) o).bytes;
            }
        };

        final String folder, end;
        final int most;

        Kind(String folder, String end, int most) {
            this.folder = folder;
            this.end = end;
            this.most = most;
        }

        abstract Object read(byte[] b) throws IOException;

        abstract byte[] bytes(Object o);
    }

    private static final class Letter {
        final byte[] bytes;
        final Ttf ttf;

        Letter(byte[] bytes) throws IOException {
            this.bytes = bytes;
            this.ttf = new Ttf(bytes);
        }
    }

    private static final Pattern NAME = Pattern.compile("[0-9a-f]{16}");
    private static final long AGAIN = 5000;
    /** All there is of them is small, so they are kept once they are read. */
    private static final Map<String, Object> READ = new HashMap<String, Object>();
    private static final Map<String, Long> ASKED = new HashMap<String, Long>();

    private Extras() {
    }

    /** Whether it could be the name of one, and nothing else such as a way out of the folder. */
    static boolean named(String s) {
        return s != null && NAME.matcher(s).matches();
    }

    static String name(byte[] b) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                s.append(String.format("%02x", d[i]));
            }
            return s.toString();
        } catch (NoSuchAlgorithmException never) {
            throw new IllegalStateException(never);
        }
    }

    /** Takes in a file, when it is what it should be. It takes a moment. @return what it is called from now on */
    static String add(Kind k, File f) throws IOException {
        if (f.length() > k.most) {
            throw new ThemeFile.Bad(ThemeFile.LARGE);
        }
        return add(k, Files.readAllBytes(f.toPath()));
    }

    static String add(Kind k, byte[] b) throws IOException {
        if (b.length > k.most) {
            throw new ThemeFile.Bad(ThemeFile.LARGE);
        }
        Object o = k.read(b);
        String name = name(k.bytes(o));
        synchronized (Extras.class) {
            READ.put(k.folder + name, o);
        }
        return name;
    }

    private static synchronized Object get(Kind k, String name) {
        Object o = READ.get(k.folder + name);
        long now = System.currentTimeMillis();
        Long asked = ASKED.get(k.folder + name);
        if (o == null && named(name) && (asked == null || now - asked > AGAIN)) {
            ASKED.put(k.folder + name, now);
            Pictures.later(() -> load(k, name));
        }
        return o;
    }

    private static void load(Kind k, String name) {
        File f = find(k, name);
        if (f == null) {
            return;
        }
        try {
            if (!add(k, f).equals(name)) {
                throw new IOException("it is another one now");
            }
        } catch (Throwable e) { // also when there is no memory for it
            System.err.println("[CelleScanner] Not read: " + f + ": " + e);
        }
    }

    /** Null while it is being read, and when there is no such one. */
    static Ogg sound(String name) {
        return (Ogg) get(Kind.SOUND, name);
    }

    static Ttf font(String name) {
        Letter l = (Letter) get(Kind.FONT, name);
        return l == null ? null : l.ttf;
    }

    static File file(Kind k, File theme, String name) {
        return new File(theme, k.folder + "/" + name + k.end);
    }

    static File find(Kind k, String name) {
        for (File t : Pictures.folders()) {
            File f = file(k, t, name);
            if (f.isFile()) {
                return f;
            }
        }
        return null;
    }

    /** All that is in it, wherever it is. Null when it is gone. */
    static byte[] bytes(Kind k, String name) throws IOException {
        Object o;
        synchronized (Extras.class) {
            o = READ.get(k.folder + name);
        }
        File f = o == null ? find(k, name) : null;
        return o != null ? k.bytes(o) : f == null || f.length() > k.most ? null : Files.readAllBytes(f.toPath());
    }

    /** Sees to it that a theme has its own in its own folder. */
    static void keep(Feel feel, File theme) {
        for (Kind k : Kind.values()) {
            Collection<String> names = feel.files(k);
            for (String name : names) {
                File to = file(k, theme, name);
                if (to.isFile()) {
                    continue;
                }
                Pictures.later(() -> {
                    try {
                        byte[] b = bytes(k, name);
                        if (b == null || to.isFile() || !theme.isDirectory()) {
                            return;
                        }
                        Files.createDirectories(to.getParentFile().toPath());
                        File tmp = new File(to.getPath() + ".tmp");
                        Files.write(tmp.toPath(), b);
                        Files.move(tmp.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    } catch (Throwable e) {
                        System.err.println("[CelleScanner] Not saved: " + to + ": " + e);
                    }
                });
            }
        }
    }

    /** Takes away those the theme no longer uses. @param json all of its file */
    static void tidy(File theme, String json) {
        for (Kind k : Kind.values()) {
            File[] all = new File(theme, k.folder).listFiles();
            for (File f : all == null ? new File[0] : all) {
                String name = f.getName().endsWith(k.end) ? f.getName().substring(0, f.getName().length() - k.end.length()) : "";
                if (named(name) && !json.contains(name)) {
                    f.delete();
                }
            }
        }
    }
}
