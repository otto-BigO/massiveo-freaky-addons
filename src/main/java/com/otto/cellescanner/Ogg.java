package com.otto.cellescanner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A sound in an .ogg file, looked through before the game is asked to play it:
 * every page is whole, there is one sound in it, and it is as short as it says.
 */
final class Ogg {

    static final String OTHER = "Kun lyde i en .ogg-fil kan bruges.", LONG = "Lyden er længere end 10 sekunder.", BROKEN = "Lyden kan ikke læses.";
    static final int SECONDS = 10;

    final byte[] bytes;
    final int ms;

    private Ogg(byte[] bytes, int ms) {
        this.bytes = bytes;
        this.ms = ms;
    }

    private static final class Page {
        int flags, segments, from, size;
        long when;
        byte[] lengths, data;
    }

    private static final int[] CRC = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int r = i << 24;
            for (int n = 0; n < 8; n++) {
                r = r < 0 ? r << 1 ^ 79764919 : r << 1;
            }
            CRC[i] = r;
        }
    }

    private static int crc(byte[] b, int from, int n) {
        int r = 0;
        for (int i = 0; i < n; i++) {
            int one = i >= 22 && i < 26 ? 0 : b[from + i] & 255; // where the sum itself is written
            r = r << 8 ^ CRC[r >>> 24 & 255 ^ one];
        }
        return r;
    }

    private static int le(byte[] b, int at) {
        return b[at] & 255 | (b[at + 1] & 255) << 8 | (b[at + 2] & 255) << 16 | (b[at + 3] & 255) << 24;
    }

    private static List<Page> pages(byte[] b) throws IOException {
        List<Page> all = new ArrayList<Page>();
        int serial = 0;
        for (int at = 0; at < b.length; ) {
            if (b.length - at < 27 || b[at] != 'O' || b[at + 1] != 'g' || b[at + 2] != 'g' || b[at + 3] != 'S') {
                throw new ThemeFile.Bad(all.isEmpty() ? OTHER : BROKEN);
            }
            Page p = new Page();
            p.flags = b[at + 5];
            p.when = le(b, at + 6) & 0xFFFFFFFFL | (long) le(b, at + 10) << 32;
            p.segments = b[at + 26] & 255;
            p.from = at;
            if (b.length - at < 27 + p.segments) {
                throw new ThemeFile.Bad(BROKEN);
            }
            p.lengths = Arrays.copyOfRange(b, at + 27, at + 27 + p.segments);
            int body = 0;
            for (byte n : p.lengths) {
                body += n & 255;
            }
            p.size = 27 + p.segments + body;
            if (b.length - at < p.size || crc(b, at, p.size) != le(b, at + 22) || all.size() > 0 && le(b, at + 14) != serial) {
                throw new ThemeFile.Bad(BROKEN);
            }
            serial = le(b, at + 14);
            p.data = Arrays.copyOfRange(b, at + 27 + p.segments, at + p.size);
            all.add(p);
            at += p.size;
        }
        return all;
    }

    private static boolean is(byte[] packet, int kind) {
        return packet.length > 7 && packet[0] == kind && packet[1] == 'v' && packet[2] == 'o' && packet[3] == 'r' && packet[4] == 'b' && packet[5] == 'i' && packet[6] == 's';
    }

    /** Looks it through, and leaves out what it says about who made it. The same file comes out the same every time. */
    static Ogg read(byte[] b) throws IOException {
        try {
            return look(b);
        } catch (RuntimeException outside) {
            throw new ThemeFile.Bad(BROKEN);
        }
    }

    private static Ogg look(byte[] b) throws IOException {
        List<Page> pages = pages(b);
        byte[] first = pages.isEmpty() ? new byte[0] : pages.get(0).data;
        if (!is(first, 1) || first.length != 30) {
            throw new ThemeFile.Bad(OTHER);
        }
        int channels = first[11], rate = le(first, 12);
        if (channels < 1 || channels > 2 || rate < 8000 || rate > 96000) {
            throw new ThemeFile.Bad(BROKEN);
        }
        // The words and the setup, which end where a page ends.
        List<byte[]> heads = new ArrayList<byte[]>();
        ByteArrayOutputStream one = new ByteArrayOutputStream();
        int next = 1;
        while (heads.size() < 2) {
            Page p = pages.get(next++);
            int at = 0;
            for (byte n : p.lengths) {
                one.write(p.data, at, n & 255);
                at += n & 255;
                if ((n & 255) < 255) {
                    heads.add(one.toByteArray());
                    one.reset();
                }
            }
        }
        if (heads.size() != 2 || one.size() > 0 || !is(heads.get(0), 3) || !is(heads.get(1), 5)) {
            throw new ThemeFile.Bad(BROKEN);
        }
        if ((first[28] & 15) < 6 || (first[28] >> 4 & 15) > 13 || (first[28] & 15) > (first[28] >> 4 & 15)) {
            throw new ThemeFile.Bad(BROKEN);
        }
        tables(heads.get(1));
        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length);
        int serial = 1, seq = 0;
        page(out, 2, 0, serial, seq++, new byte[] {30}, first);
        byte[] words = {3, 'v', 'o', 'r', 'b', 'i', 's', 0, 0, 0, 0, 0, 0, 0, 0, 1};
        seq = heads(out, serial, seq, words, heads.get(1));
        for (Page p : pages.subList(next, pages.size())) {
            page(out, p.flags & 5, p.when, serial, seq++, p.lengths, p.data);
        }
        byte[] clean = out.toByteArray();
        return new Ogg(clean, length(clean, channels, rate));
    }

    /** What the game's own reader makes room for before it has checked anything, and more than any real sound needs. */
    private static final int WORDS = 1 << 16, NUMBERS = 1 << 21;

    /** The packet read bit by bit, the lowest first. Runs into the end of the array when there are no more. */
    private static final class Bits {
        private final byte[] b;
        private long at = 7 * 8;

        Bits(byte[] b) {
            this.b = b;
        }

        int next(int n) {
            int v = 0;
            for (int i = 0; i < n; i++, at++) {
                v |= (b[(int) (at >> 3)] >> (int) (at & 7) & 1) << i;
            }
            return v;
        }

        void skip(long n) {
            at += n;
            if (at > b.length * 8L) {
                throw new IndexOutOfBoundsException();
            }
        }
    }

    /**
     * The tables a sound is unpacked with. The game's own reader believes what
     * is said about how large they are, so a small file could use up all the
     * memory there is. Here that is found out before it gets it.
     */
    private static void tables(byte[] setup) throws IOException {
        Bits in = new Bits(setup);
        int n = in.next(8) + 1;
        int[] dims = new int[n], words = new int[n];
        long all = 0;
        for (int i = 0; i < n; i++) {
            if (in.next(24) != ('V' << 16 | 'C' << 8 | 'B')) {
                throw new ThemeFile.Bad(BROKEN);
            }
            int dim = dims[i] = in.next(16), many = words[i] = in.next(24);
            all += (long) dim * many;
            if (dim == 0 || many == 0 || many > WORDS || all > NUMBERS) {
                throw new ThemeFile.Bad(BROKEN);
            }
            if (in.next(1) == 1) { // the lengths in order
                int length = in.next(5) + 1;
                for (int got = 0; got < many; length++) {
                    got += in.next(32 - Integer.numberOfLeadingZeros(many - got));
                    if (got > many || length > 32) {
                        throw new ThemeFile.Bad(BROKEN);
                    }
                }
            } else {
                boolean some = in.next(1) == 1;
                for (int k = 0; k < many; k++) {
                    if (!some || in.next(1) == 1) {
                        in.skip(5);
                    }
                }
            }
            int kind = in.next(4);
            if (kind > 2) {
                throw new ThemeFile.Bad(BROKEN);
            }
            if (kind > 0) {
                in.skip(64);
                int bits = in.next(4) + 1;
                in.skip(1);
                in.skip((long) (kind == 1 ? root(many, dim) : many * dim) * bits);
            }
        }
        in.skip((in.next(6) + 1) * 16L);
        for (int i = in.next(6); i >= 0; i--) {
            floor(in);
        }
        for (int i = in.next(6); i >= 0; i--) {
            in.skip(16 + 72);
            int kinds = in.next(6) + 1, book = in.next(8), books = 0;
            for (int k = 0; k < kinds; k++) {
                books += Integer.bitCount(in.next(3));
                books += in.next(1) == 1 ? Integer.bitCount(in.next(5)) : 0;
            }
            in.skip(books * 8L);
            long ways = 1;
            for (int k = 0; book < n && k < dims[book] && ways <= WORDS; k++) {
                ways *= kinds;
            }
            if (book >= n || ways > words[book]) {
                throw new ThemeFile.Bad(BROKEN);
            }
        }
    }

    /** The largest that is no more than this many when it is multiplied by itself so many times. */
    private static int root(int many, int dim) {
        int r = 1;
        while (true) {
            long all = 1;
            for (int i = 0; i < dim && all <= many; i++) {
                all *= r + 1;
            }
            if (all > many) {
                return r;
            }
            r++;
        }
    }

    private static void floor(Bits in) throws IOException {
        int kind = in.next(16);
        if (kind == 0) {
            in.skip(8 + 16 + 16 + 6 + 8);
            in.skip((in.next(4) + 1) * 8L);
            return;
        }
        if (kind != 1) {
            throw new ThemeFile.Bad(BROKEN);
        }
        int[] of = new int[in.next(5)], dims = new int[16];
        int most = -1, points = 0;
        for (int i = 0; i < of.length; i++) {
            of[i] = in.next(4);
            most = Math.max(most, of[i]);
        }
        for (int i = 0; i <= most; i++) {
            dims[i] = in.next(3) + 1;
            int sub = in.next(2);
            in.skip((sub > 0 ? 8 : 0) + (8L << sub));
        }
        in.skip(2);
        int bits = in.next(4);
        for (int o : of) {
            points += dims[o];
        }
        in.skip((long) points * bits);
    }

    private static int heads(ByteArrayOutputStream out, int serial, int seq, byte[] a, byte[] b) {
        ByteArrayOutputStream lengths = new ByteArrayOutputStream(), data = new ByteArrayOutputStream();
        for (byte[] p : new byte[][] {a, b}) {
            for (int n = p.length; ; n -= 255) {
                lengths.write(Math.min(255, n));
                if (n < 255) {
                    break;
                }
            }
            data.write(p, 0, p.length);
        }
        byte[] l = lengths.toByteArray(), d = data.toByteArray();
        int at = 0;
        for (int from = 0; from < l.length; from += 255) {
            byte[] some = Arrays.copyOfRange(l, from, Math.min(l.length, from + 255));
            int n = 0;
            for (byte x : some) {
                n += x & 255;
            }
            boolean whole = (some[some.length - 1] & 255) < 255;
            page(out, from > 0 && (l[from - 1] & 255) == 255 ? 1 : 0, whole ? 0 : -1, serial, seq++, some, Arrays.copyOfRange(d, at, at + n));
            at += n;
        }
        return seq;
    }

    private static void page(ByteArrayOutputStream out, int flags, long when, int serial, int seq, byte[] lengths, byte[] data) {
        byte[] p = new byte[27 + lengths.length + data.length];
        p[0] = 'O';
        p[1] = p[2] = 'g';
        p[3] = 'S';
        p[5] = (byte) flags;
        for (int i = 0; i < 8; i++) {
            p[6 + i] = (byte) (when >>> 8 * i);
        }
        put(p, 14, serial);
        put(p, 18, seq);
        p[26] = (byte) lengths.length;
        System.arraycopy(lengths, 0, p, 27, lengths.length);
        System.arraycopy(data, 0, p, 27 + lengths.length, data.length);
        put(p, 22, crc(p, 0, p.length));
        out.write(p, 0, p.length);
    }

    private static void put(byte[] b, int at, int v) {
        for (int i = 0; i < 4; i++) {
            b[at + i] = (byte) (v >>> 8 * i);
        }
    }

    /** Played through once in silence, and stopped when it goes on for too long: what a file says about its own length is not to be believed. */
    private static int length(byte[] b, int channels, int rate) throws IOException {
        long samples;
        try {
            samples = OggPlay.samples(new ByteArrayInputStream(b), channels, (long) rate * SECONDS + rate / 5);
        } catch (LinkageError none) { // a game that plays them with something else: then what it says has to do
            samples = said(b);
        }
        if (samples < 0 || samples > (long) rate * SECONDS + rate / 5) {
            throw new ThemeFile.Bad(LONG);
        }
        if (samples == 0) {
            throw new ThemeFile.Bad(BROKEN);
        }
        return (int) (samples * 1000 / rate);
    }

    private static long said(byte[] b) throws IOException {
        List<Page> all = pages(b);
        return all.get(all.size() - 1).when;
    }
}
