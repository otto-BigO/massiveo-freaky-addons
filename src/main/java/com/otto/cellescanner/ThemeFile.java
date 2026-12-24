package com.otto.cellescanner;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * A theme as one file, to be sent to somebody: name.freaky, which is a zip with
 * theme.json, icons/, images/, sounds/ and fonts/ in it. It may come from anybody, so nothing in
 * it is trusted: only names that are known are looked at, everything is counted
 * as it is unpacked, and all of it is read before any of it is used.
 */
final class ThemeFile {

    /** What is wrong with it, in words that can be shown. */
    static final class Bad extends IOException {
        Bad(String danish) {
            super(danish);
        }
    }

    /** What a theme is made of, so somebody can share only some of it. */
    enum Piece { COLOURS, PLACES, ICONS, PICTURES, SKY, WORLD, GAME, FONT, SOUNDS, MOVES }

    static final String END = ".freaky";
    static final String LARGE = "Filen er for stor.", BROKEN = "Filen er i stykker.", OTHER = "Det er ikke et tema.",
            NEWER = "Temaet er fra en nyere version. Opdater modden.", GONE = "En af temaets filer mangler på disken.",
            MANY = "Der er for mange billeder i temaet til at dele det.";
    static final long PACKED = 40L << 20;
    /** Counts what is in the files, and what the pictures take when they are unpacked. */
    static final long UNPACKED = 150L << 20;
    static final int FILES = 500;
    private static final int TEXT = 2 << 20, ICON = 1 << 20, PICTURE = 30 << 20;

    final Theme theme;
    /** What was shared. All of it, unless somebody chose not to. */
    final Set<Piece> pieces;
    final long size;

    private ThemeFile(Theme theme, Set<Piece> pieces, long size) {
        this.theme = theme;
        this.pieces = pieces;
        this.size = size;
    }

    boolean whole() {
        return pieces.size() == Piece.values().length;
    }

    /** As it is written where files are listed. */
    static String size(long bytes) {
        if (bytes < 1 << 20) {
            return Math.max(1, bytes >> 10) + " KB";
        }
        String s = String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (double) (1 << 20));
        return Lang.english() ? s : s.replace('.', ',');
    }

    // ---- reading -----------------------------------------------------------------

    /** @param into an own folder for what is in it. It is emptied first, and again when the file is refused */
    static ThemeFile read(File f, File into) throws IOException {
        clear(into);
        try {
            return new Reading(into).read(f);
        } catch (Bad e) {
            clear(into);
            throw e;
        } catch (OutOfMemoryError e) {
            clear(into);
            throw new Bad(LARGE);
        } catch (IOException | RuntimeException | StackOverflowError e) {
            clear(into);
            System.err.println("[CelleScanner] Theme file not read: " + e);
            throw new Bad(BROKEN);
        }
    }

    /** Takes away what was unpacked. */
    static void clear(File folder) {
        for (String in : new String[] {"icons", "images", "sounds", "fonts"}) {
            File[] all = new File(folder, in).listFiles();
            for (File f : all == null ? new File[0] : all) {
                f.delete();
            }
            new File(folder, in).delete();
        }
        new File(folder, "new.tmp").delete();
        folder.delete();
    }

    private static final class Reading {
        private final File into, tmp;
        private long unpacked;

        Reading(File into) {
            this.into = into;
            this.tmp = new File(into, "new.tmp");
        }

        private void count(long n) throws Bad {
            unpacked += n;
            if (unpacked > UNPACKED) {
                throw new Bad(LARGE);
            }
        }

        ThemeFile read(File f) throws IOException {
            if (!f.isFile()) {
                throw new Bad(OTHER);
            }
            if (f.length() > PACKED) {
                throw new Bad(LARGE);
            }
            Files.createDirectories(new File(into, "icons").toPath());
            Files.createDirectories(new File(into, "images").toPath());
            JsonObject json = null;
            Set<String> seen = new HashSet<String>();
            int files = 0;
            ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(f)));
            try {
                for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                    String name = e.getName();
                    if (++files > FILES) {
                        throw new Bad(LARGE);
                    }
                    String icon = inside(name, "icons/", ".png"), picture = inside(name, "images/", ".png");
                    Extras.Kind extra = null;
                    for (Extras.Kind k : Extras.Kind.values()) {
                        extra = Extras.named(inside(name, k.folder + "/", k.end)) ? k : extra;
                    }
                    boolean text = name.equals("theme.json");
                    boolean known = text || Icons.named(icon) || Pictures.named(picture) || extra != null;
                    byte[] b = bytes(in, text ? TEXT : extra != null ? extra.most : Icons.named(icon) ? ICON : PICTURE, known);
                    if (!known) {
                        continue; // something a newer version has, or that has no business here
                    }
                    if (!seen.add(name)) {
                        throw new Bad(BROKEN);
                    }
                    if (text) {
                        json = json(b);
                    } else if (extra != null) {
                        // Only as it is when it has been looked through, and that is what its name is made from.
                        byte[] clean = extra.bytes(extra.read(b));
                        if (!Extras.name(clean).equals(inside(name, extra.folder + "/", extra.end))) {
                            throw new Bad(BROKEN);
                        }
                        Files.createDirectories(new File(into, extra.folder).toPath());
                        Files.write(new File(into, name).toPath(), clean);
                    } else {
                        Files.write(tmp.toPath(), png(b));
                        if (Pictures.named(picture)) {
                            Film film = Pictures.read(tmp, picture);
                            if (!new Film(film.frames, film.ms).name.equals(picture)) {
                                throw new Bad(BROKEN); // it would be shown in place of the one that is called this
                            }
                        }
                        Files.move(tmp.toPath(), new File(into, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            } finally {
                in.close();
            }
            if (json == null) {
                throw new Bad(OTHER);
            }
            Theme t = Theme.fromJson(json, into);
            if (t == null) {
                throw new Bad(BROKEN);
            }
            JsonElement icons = json.get("icons");
            if (icons != null && icons.isJsonObject() && icons.getAsJsonObject().entrySet().size() != t.icons.size()) {
                throw new Bad(BROKEN);
            }
            Set<String> images = t.images();
            for (String s : images) {
                if (!seen.contains("images/" + s + ".png")) {
                    throw new Bad(BROKEN);
                }
            }
            Set<String> used = new HashSet<String>();
            for (Extras.Kind k : Extras.Kind.values()) {
                for (String s : t.feel.files(k)) {
                    used.add(k.folder + "/" + s + k.end);
                }
            }
            if (!seen.containsAll(used)) {
                throw new Bad(BROKEN);
            }
            for (String s : seen) {
                String picture = inside(s, "images/", ".png");
                if (picture != null ? !images.contains(picture) : (s.startsWith("sounds/") || s.startsWith("fonts/")) && !used.contains(s)) {
                    new File(into, s).delete();
                }
            }
            return new ThemeFile(t, pieces(json.get("only")), f.length());
        }

        /** All of the one that is next, counted while it is unpacked: what it says about its own size is not to be believed. */
        private byte[] bytes(ZipInputStream in, int most, boolean keep) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            long all = 0;
            for (int n = in.read(b); n >= 0; n = in.read(b)) {
                count(n);
                all += n;
                if (keep && all > most) {
                    throw new Bad(LARGE);
                }
                if (keep) {
                    out.write(b, 0, n);
                }
            }
            return out.toByteArray();
        }

        private byte[] png(byte[] b) throws IOException {
            byte[] only = pixels(b);
            ByteBuffer head = ByteBuffer.wrap(only);
            long w = head.getInt(16), h = head.getInt(20);
            if (w < 1 || h < 1 || w * h > Pictures.PIXELS) {
                throw new Bad(LARGE);
            }
            count(w * h * 4);
            return only;
        }
    }

    /** What the file is called without the folder and the ending. Null when it is not in there. */
    private static String inside(String name, String folder, String end) {
        return name.startsWith(folder) && name.endsWith(end) ? name.substring(folder.length(), Math.max(folder.length(), name.length() - end.length())) : null;
    }

    private static JsonObject json(byte[] b) throws IOException {
        JsonElement e;
        try {
            e = new JsonParser().parse(new String(b, "UTF-8"));
        } catch (RuntimeException notJson) {
            throw new Bad(BROKEN);
        }
        if (!e.isJsonObject() || !e.getAsJsonObject().has("format") || !e.getAsJsonObject().has("values")) {
            throw new Bad(OTHER);
        }
        numbers(e);
        JsonObject o = e.getAsJsonObject();
        if (Place.number(o, "format", 0) > Theme.FORMAT) {
            throw new Bad(NEWER);
        }
        return o;
    }

    /** Only ordinary ones: making 1e999999999 into a whole number takes the rest of the day. */
    private static void numbers(JsonElement e) throws Bad {
        if (e.isJsonObject()) {
            for (Map.Entry<String, JsonElement> one : e.getAsJsonObject().entrySet()) {
                numbers(one.getValue());
            }
        } else if (e.isJsonArray()) {
            for (JsonElement one : e.getAsJsonArray()) {
                numbers(one);
            }
        } else if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() && !e.getAsString().matches("-?\\d{1,10}(\\.\\d{1,10})?")) {
            throw new Bad(BROKEN);
        }
    }

    private static Set<Piece> pieces(JsonElement e) {
        Set<Piece> some = EnumSet.noneOf(Piece.class);
        for (JsonElement one : e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray()) {
            for (Piece p : Piece.values()) {
                if (one.isJsonPrimitive() && p.name().equalsIgnoreCase(one.getAsString())) {
                    some.add(p);
                }
            }
        }
        return some.isEmpty() ? EnumSet.allOf(Piece.class) : some;
    }

    /** A png with nothing in it but the picture: no words, no place, no date. */
    static byte[] pixels(byte[] b) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length);
        if (b.length < 33 || !new String(b, 0, 16, "ISO-8859-1").matches("(?s)\u0089PNG\r\n\u001a\n....IHDR")) {
            throw new Bad(BROKEN);
        }
        out.write(b, 0, 8);
        for (int at = 8; at + 12 <= b.length;) {
            int n = ByteBuffer.wrap(b).getInt(at);
            if (n < 0 || n > b.length - at - 12) {
                throw new Bad(BROKEN);
            }
            String kind = new String(b, at + 4, 4, "ISO-8859-1");
            if (kind.equals("IHDR") || kind.equals("PLTE") || kind.equals("tRNS") || kind.equals("IDAT") || kind.equals("IEND")) {
                out.write(b, at, n + 12);
            }
            if (kind.equals("IEND")) {
                return out.toByteArray();
            }
            at += n + 12;
        }
        throw new Bad(BROKEN);
    }

    // ---- writing -----------------------------------------------------------------

    /**
     * Not until it has been read again and looks the same is the file put in
     * place, so nobody sends one that cannot be opened. It takes a moment.
     */
    static void write(Theme all, Set<Piece> pieces, File to) throws IOException {
        Theme t = all.only(pieces);
        JsonObject json = t.toJson();
        if (pieces.size() < Piece.values().length) {
            JsonArray only = new JsonArray();
            for (Piece p : pieces) {
                only.add(new JsonPrimitive(p.name().toLowerCase(java.util.Locale.ROOT)));
            }
            json.add("only", only);
        }
        Files.createDirectories(to.getAbsoluteFile().getParentFile().toPath());
        File tmp = new File(to.getPath() + ".tmp"), again = new File(to.getPath() + ".check"), one = new File(to.getPath() + ".png");
        try {
            ZipOutputStream z = new ZipOutputStream(new FileOutputStream(tmp));
            try {
                put(z, "theme.json", json.toString().getBytes("UTF-8"));
                for (Map.Entry<String, Icon> e : t.icons.entrySet()) {
                    e.getValue().write(one);
                    put(z, "icons/" + e.getKey() + ".png", pixels(Files.readAllBytes(one.toPath())));
                }
                for (String name : t.images()) {
                    File f = Pictures.find(name);
                    if (f == null) {
                        throw new Bad(GONE);
                    }
                    put(z, "images/" + name + ".png", pixels(Files.readAllBytes(f.toPath())));
                }
                for (Extras.Kind k : Extras.Kind.values()) {
                    for (String name : t.feel.files(k)) {
                        byte[] b = Extras.bytes(k, name);
                        if (b == null) {
                            throw new Bad(GONE);
                        }
                        put(z, k.folder + "/" + name + k.end, b);
                    }
                }
            } finally {
                z.close();
            }
            try {
                if (!read(tmp, again).theme.sameLook(t)) {
                    throw new Bad(BROKEN);
                }
            } catch (Bad e) {
                throw LARGE.equals(e.getMessage()) ? new Bad(MANY) : e;
            }
            Files.move(tmp.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            tmp.delete();
            one.delete();
            clear(again);
        }
    }

    private static void put(ZipOutputStream z, String name, byte[] b) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setTime(500000000000L); // when somebody made it is nobody's business
        z.putNextEntry(e);
        z.write(b);
        z.closeEntry();
    }
}
