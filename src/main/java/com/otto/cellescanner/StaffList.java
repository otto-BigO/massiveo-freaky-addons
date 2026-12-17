package com.otto.cellescanner;

import com.google.gson.Gson;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Who is staff on FreakyVille right now. The list keeps itself.
 *
 * The staff page on the website needs a login, so it cannot be read from here.
 * It does not have to be: the server writes a person's rank in front of their
 * name in the chat. Somebody new is on the list the first time they say
 * something, and somebody who writes with an ordinary prisoner's rank after
 * having been a vagt has stopped.
 *
 * What the player has added or taken off by hand is never changed by that.
 *
 * This part knows nothing about the game, so it can be tested. StaffWatch
 * feeds it.
 */
final class StaffList {

    static final StaffList INSTANCE = new StaffList();

    static final class Person {
        String name;
        /** As the server writes it, "A Vagt", or empty when it is not known. */
        String rank = "";
        /** When that rank was last seen with the name, or 0. */
        long seen;
        /** When they were found, or 0 for those that were there from the start. */
        long found;
        /** Put there by the player. */
        boolean own;
    }

    /** Everything that is kept, as it is in the file. */
    static final class Data {
        Map<String, Person> on = new LinkedHashMap<String, Person>();
        /** Taken off by the player, and not to come back by themselves. */
        Map<String, Person> off = new LinkedHashMap<String, Person>();
        /** Stopped, by the look of it. */
        Map<String, Person> left = new LinkedHashMap<String, Person>();
    }

    private static final String[] GUARDS = {"direktør", "inspektør", "viceinspektør", "officer",
            "a vagt", "b vagt", "c vagt", "p vagt"};
    private static final Set<String> RANKS = new HashSet<String>(Arrays.asList(GUARDS));

    static {
        Collections.addAll(RANKS, "ejer", "hoved administrator", "head-admin", "administrator", "admin",
                "moderator", "mod", "hjælper", "vagt");
    }

    /** A tag, with the colour of what is in it. Gangs are grey (7), and can be called "Mod" for all anyone knows. */
    private static final Pattern TAG = Pattern.compile("\\[((?:§.)*)([^\\[\\]§]{1,24})(?:§.)*\\]");
    /** The name, at the end of everything in front of the colon. */
    private static final Pattern SPEAKER = Pattern.compile("^(?:§e[0-9:]{8} §8\\| §r)?(§8(?:\\[§7|§7§8).{0,180}?) (?:§.)*([A-Za-z0-9_]{2,16})§f: ");
    private static final Pattern PRISONER = Pattern.compile("[A-D][+-]?");
    static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,16}");

    private Data data = new Data();
    private File file;
    private boolean dirty;

    StaffList() {
    }

    // ------------------------------------------------------------ what it hears

    private static String low(String s) {
        return s.trim().toLowerCase(Locale.ROOT);
    }

    /** The staff ranks in a text with colour codes in it, "A Vagt, Mod", or null. */
    static String rankIn(String text) {
        StringBuilder out = null;
        Matcher m = TAG.matcher(text);
        while (m.find()) {
            if (!m.group(1).endsWith("7") && RANKS.contains(low(m.group(2)))) {
                out = out == null ? new StringBuilder() : out.append(", ");
                out.append(m.group(2).trim());
            }
        }
        return out == null ? null : out.toString();
    }

    private static String prisonerIn(String text) {
        Matcher m = TAG.matcher(text);
        while (m.find()) {
            if (!m.group(1).endsWith("7") && PRISONER.matcher(m.group(2)).matches()) {
                return m.group(2);
            }
        }
        return null;
    }

    /** Whether this line is somebody talking on FreakyVille. */
    static boolean isSpeech(String line) {
        return SPEAKER.matcher(line).find();
    }

    /**
     * A line from the chat, with its colour codes.
     *
     * @return news to tell the player, in Danish, or null
     */
    synchronized String heard(String line, long now) {
        Matcher m = SPEAKER.matcher(line);
        if (!m.find()) {
            return null;
        }
        String name = m.group(2), rank = rankIn(m.group(1));
        if (rank != null) {
            return is(name, rank, now);
        }
        Person p = data.on.get(low(name));
        String prisoner = prisonerIn(m.group(1));
        if (p == null || p.own || prisoner == null || now < p.seen) {
            return null;
        }
        // A vagt in A can be a prisoner in B. Anyone whose block is not known is taken to belong in A.
        if (p.rank.isEmpty() || isGuard(p.rank)) {
            char block = low(p.rank).matches("[a-d] vagt.*") ? low(p.rank).charAt(0) : 'a';
            if (Character.toLowerCase(prisoner.charAt(0)) != block) {
                return null;
            }
        }
        data.on.remove(low(name));
        p.found = now;
        data.left.put(low(name), p);
        dirty = true;
        return p.name + " er ikke staff mere";
    }

    /** This name was seen with this rank. */
    synchronized String is(String name, String rank, long now) {
        String key = low(name);
        if (data.off.containsKey(key)) {
            return null;
        }
        Person p = data.on.get(key);
        boolean fresh = p == null;
        if (fresh) {
            p = new Person();
            p.found = now;
            data.on.put(key, p);
            data.left.remove(key);
        }
        dirty |= fresh || now - p.seen > 60000L || !rank.equals(p.rank);
        p.name = name;
        p.rank = rank;
        p.seen = Math.max(p.seen, now);
        return fresh ? name + " er ny på listen (" + rank + ")" : null;
    }

    // ------------------------------------------------------------ the website, copied by the player

    /** Rank by name, from a copied "Vagter" or "Staff" page: the name is on the line above the rank. */
    static Map<String, String> page(String text) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        String above = "";
        for (String line : text.split("[\\r\\n]+")) {
            String s = line.trim();
            if (s.isEmpty()) {
                continue;
            }
            if (RANKS.contains(low(s)) && NAME.matcher(above).matches() && !RANKS.contains(low(above))) {
                out.put(above, s);
            }
            above = s;
        }
        return out;
    }

    /** The page is the truth: who is not on it any more has stopped. Returns how many it had, or 0 when it was no such page. */
    synchronized int readPage(String text, long now) {
        Map<String, String> page = page(text);
        if (page.size() < 5) {
            return 0;
        }
        boolean guards = isGuard(page.values().iterator().next());
        Set<String> here = new HashSet<String>();
        for (String name : page.keySet()) {
            here.add(low(name));
        }
        for (Person p : new ArrayList<Person>(data.on.values())) {
            if (!p.own && !here.contains(low(p.name)) && !p.rank.isEmpty() && isGuard(p.rank) == guards) {
                data.on.remove(low(p.name));
                p.found = now;
                data.left.put(low(p.name), p);
            }
        }
        for (Map.Entry<String, String> e : page.entrySet()) {
            is(e.getKey(), e.getValue(), now);
        }
        dirty = true;
        return page.size();
    }

    private static boolean isGuard(String rank) {
        return Arrays.asList(GUARDS).contains(low(rank.split(",")[0]));
    }

    // ------------------------------------------------------------ by hand

    /** False when it is no name, or they are there already. */
    synchronized boolean add(String name) {
        String key = low(name);
        if (!NAME.matcher(name.trim()).matches()) {
            return false;
        }
        Person p = data.on.get(key);
        if (p != null && p.own) {
            return false;
        }
        boolean had = p != null;
        if (p == null) {
            p = data.off.remove(key);
        }
        if (p == null) {
            p = data.left.remove(key);
        }
        if (p == null) {
            p = new Person();
            p.name = name.trim();
        }
        p.own = true;
        data.on.put(key, p);
        save();
        return !had;
    }

    synchronized void remove(String name) {
        Person p = data.on.remove(low(name));
        if (p != null) {
            p.own = false;
            data.off.put(low(name), p);
            save();
        }
    }

    // ------------------------------------------------------------ asking

    synchronized boolean contains(String name) {
        return name != null && data.on.containsKey(low(name));
    }

    /** Whether the player has said that this one is not staff, whatever the rank says. */
    synchronized boolean takenOff(String name) {
        return name != null && data.off.containsKey(low(name));
    }

    synchronized int size() {
        return data.on.size();
    }

    private static List<String> names(Map<String, Person> from) {
        List<Person> l = new ArrayList<Person>(from.values());
        Collections.sort(l, new Comparator<Person>() {
            @Override
            public int compare(Person a, Person b) {
                long x = Math.max(a.seen, a.found), y = Math.max(b.seen, b.found);
                return x != y ? Long.compare(y, x) : a.name.compareToIgnoreCase(b.name);
            }
        });
        List<String> out = new ArrayList<String>();
        for (Person p : l) {
            out.add(p.name);
        }
        return out;
    }

    /** Those seen last come first. */
    synchronized List<String> names() {
        return names(data.on);
    }

    /** Those taken off and those who stopped. */
    synchronized List<String> gone() {
        Map<String, Person> all = new LinkedHashMap<String, Person>(data.left);
        all.putAll(data.off);
        return names(all);
    }

    /** What is said after the name: the rank, and when it was last seen. */
    synchronized String note(String name, long now) {
        String key = low(name);
        if (data.off.containsKey(key)) {
            return "Fjernet af dig";
        }
        Person p = data.on.get(key);
        if (p == null) {
            return data.left.containsKey(key) ? "Sagt op" : "";
        }
        String rank = p.rank.isEmpty() ? "" : p.rank + "  ";
        if (p.seen <= 0) {
            return p.own ? rank + "Tilføjet af dig" : rank.trim();
        }
        long days = (now - p.seen) / 86400000L;
        return rank + (days <= 0 ? "Set i dag" : days == 1 ? "Set i går" : days + " dage siden");
    }

    // ------------------------------------------------------------ the file

    /** @param start who to begin with the first time, name by name, with a rank or an empty text */
    synchronized boolean load(File f, Map<String, String> start) {
        file = f;
        if (f.exists()) {
            try {
                Reader r = new InputStreamReader(new FileInputStream(f), "UTF-8");
                Data d;
                try {
                    d = new Gson().fromJson(r, Data.class);
                } finally {
                    r.close();
                }
                if (d != null && d.on != null && d.off != null && d.left != null) {
                    data = d;
                    return true;
                }
            } catch (Exception e) {
                System.err.println("[CelleScanner] The staff list could not be read: " + e);
            }
        }
        data = new Data();
        for (Map.Entry<String, String> e : start.entrySet()) {
            if (!RANKS.contains(low(e.getKey())) && NAME.matcher(e.getKey()).matches()) {
                Person p = new Person();
                p.name = e.getKey();
                p.rank = e.getValue();
                data.on.put(low(p.name), p);
            }
        }
        dirty = true;
        return false;
    }

    synchronized void saveIfDirty() {
        if (dirty) {
            save();
        }
    }

    synchronized void save() {
        dirty = false;
        if (file == null) {
            return;
        }
        try {
            File half = new File(file.getPath() + ".tmp");
            Writer w = new OutputStreamWriter(new FileOutputStream(half), "UTF-8");
            try {
                new Gson().toJson(data, w);
            } finally {
                w.close();
            }
            java.nio.file.Files.move(half.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.err.println("[CelleScanner] The staff list could not be saved: " + e);
        }
    }

    // ------------------------------------------------------------ the game's own logs

    private static final Pattern DAY = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})-(\\d+)\\.log\\.gz");
    /** Older than this and the one who was a vagt then may well have stopped. */
    private static final long LOG_DAYS = 60;

    /** What was said in the chat the last two months, oldest first. Run once, when the list is made. */
    void readLogs(File dir, long now) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        List<File> logs = new ArrayList<File>();
        for (File f : files) {
            if (DAY.matcher(f.getName()).matches()) {
                logs.add(f);
            }
        }
        Collections.sort(logs, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                Matcher x = DAY.matcher(a.getName()), y = DAY.matcher(b.getName());
                x.matches();
                y.matches();
                int day = x.group(1).compareTo(y.group(1));
                return day != 0 ? day : Integer.compare(Integer.parseInt(x.group(2)), Integer.parseInt(y.group(2)));
            }
        });
        for (File f : logs) {
            Matcher m = DAY.matcher(f.getName());
            m.matches();
            try {
                long day = java.sql.Date.valueOf(m.group(1)).getTime() + 43200000L;
                if (now - day > LOG_DAYS * 86400000L) {
                    continue;
                }
                InputStream in = new GZIPInputStream(new FileInputStream(f));
                BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                try {
                    for (String line; (line = r.readLine()) != null; ) {
                        int at = line.indexOf("[CHAT] ");
                        if (at >= 0) {
                            heard(line.substring(at + 7), Math.min(now, day));
                        }
                    }
                } finally {
                    r.close();
                }
            } catch (Exception e) {
                System.err.println("[CelleScanner] " + f.getName() + " was skipped: " + e);
            }
        }
        saveIfDirty();
    }
}
