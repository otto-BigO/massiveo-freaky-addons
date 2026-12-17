package com.otto.cellescanner;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.util.BlockPos;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers where every celle sign this client has ever scanned actually
 * is, AND its last known timer state, keyed by celle id, persisted to disk
 * so both survive relogging, restarting, and simply walking out of render
 * distance - unlike CelleScanner's live cache, which drops a celle
 * entirely the instant its chunk unloads (see the "drop anything we did
 * not see this pass" cleanup in CelleScanner.scan()).
 *
 * Two things depend on this surviving longer than the live cache does:
 *
 * 1. "Celle Finder" (GuiCelleFinder) - after a long session of scanning
 *    celler while walking around, you're left with a pile of ids and no
 *    idea where any of them physically are the moment you walk away.
 * 2. The countdown NOT appearing to reset when you leave and come back.
 *    Without remembering remainingSeconds/valueUpdatedAt/timerConfirmed
 *    here, re-entering a celle's render distance before its sign has done
 *    its own ~20-minute refresh would treat the same stale number still
 *    displayed as a brand new "just seen right now" reading - making the
 *    live countdown jump back up until the sign's real next refresh
 *    corrects it. CelleScanner.scan() rehydrates from here instead.
 *
 * Deliberately client-local and never reported to the bot or shared with
 * other players - a BlockPos only makes sense inside one specific
 * world/server, and a stale position on a mismatched server would be
 * actively misleading rather than merely unhelpful.
 */
public final class CellePositions {

    private static final Gson GSON = new GsonBuilder().create();

    // Hard cap on remembered celler so the map can't grow without bound over a
    // very long session. Far more than the Finder's quick-pick ever shows; when
    // exceeded, the least-recently-seen entries are dropped first.
    private static final int MAX_ENTRIES = 5000;

    private static File file;
    private static Map<String, Entry> known = new HashMap<String, Entry>();

    public static final class Entry {
        public int x;
        public int y;
        public int z;
        public int dimension;
        public long lastSeen;

        // The id exactly as it was read off the sign (original casing). The map
        // key is normalized (lowercased) for lookups, so this is kept separately
        // for display - e.g. the Finder's recent-celler picker. Null on entries
        // written by an older build; callers fall back to the key.
        public String displayId;

        // Last known REAL (raw, not live-extrapolated) timer state - see the
        // class doc above for why this needs to outlive the live cache.
        public long remainingSeconds;
        public long valueUpdatedAt;
        public boolean timerConfirmed;
        /** See Celle: seconds left when that step began, at least and at most, and how far off the step can be. */
        public long least, most, offMs;
        public String owner;
        /** Null in what was written before this was kept. */
        public String server;

        // Which "gang" (corridor) this celle sits on, e.g. "Hvid cellegang".
        // The sign doesn't show it; it's learned from the server's "/ce info"
        // reply (see GangInfo) and powers the Gange screen. Null until looked up.
        public String gang;

        /** For sale when it was last seen. */
        public boolean free;

        /** Its sign has been seen. Without that only the server's word for its gang is here, and no place. */
        public boolean placed() {
            return x != 0 || y != 0 || z != 0;
        }

        /** What is left, counted down to now, or -1 when that is not known: it has run out since, or was for sale. */
        public long liveRemainingSeconds() {
            if (free || lastSeen <= 0L || remainingSeconds <= 0L && most <= 0L) {
                return -1L;
            }
            Celle c = new Celle(new BlockPos(x, y, z));
            c.restore(this);
            long left = c.liveRemainingSeconds();
            return left > 0L ? left : -1L;
        }
    }

    private CellePositions() {
    }

    public static void init(File configDir) {
        file = new File(configDir, "cellescanner_positions.json");
        load();
        Runtime.getRuntime().addShutdownHook(new Thread("CelleScanner last save") {
            @Override
            public void run() {
                if (dirty) {
                    write(new HashMap<String, Entry>(known));
                }
            }
        });
    }

    private static void load() {
        if (file == null || !file.exists()) {
            return;
        }
        FileReader reader = null;
        try {
            reader = new FileReader(file);
            Type type = new TypeToken<HashMap<String, Entry>>() {
            }.getType();
            Map<String, Entry> loaded = GSON.fromJson(reader, type);
            if (loaded != null) {
                // Re-key everything through normalizeKey so a file written by
                // an older build (which keyed by the raw trimmed id) still
                // looks up correctly, and so any accidental case-duplicates
                // collapse into one entry.
                Map<String, Entry> normalized = new HashMap<String, Entry>();
                for (Map.Entry<String, Entry> e : loaded.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        normalized.put(normalizeKey(e.getKey()), e.getValue());
                    }
                }
                known = normalized;
            }
        } catch (Exception e) {
            // Broad catch: gson throws RuntimeExceptions on a truncated/mangled
            // file. Keep an empty map rather than crashing preInit.
            System.err.println("[CelleScanner] Kunne ikke læse positions-fil: " + e);
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /**
     * Records/updates where a celle id currently is and its latest known
     * real timer state. Cheap to call every scan tick for every
     * currently-loaded celle - only actually writes to disk when something
     * genuinely changed (a brand new id, a moved sign, or a real timer
     * update), not on every single repeated sighting of the same values.
     */
    static void record(String key, String id, BlockPos pos, int dimension, Celle c) {
        Entry e = known.get(key);
        boolean changed = false;
        if (e == null) {
            e = new Entry();
            known.put(key, e);
            changed = true;
        }
        boolean sold = c.status == CelleStatus.SOLGT;
        changed |= e.x != pos.getX() || e.y != pos.getY() || e.z != pos.getZ() || e.dimension != dimension
                || e.remainingSeconds != c.remainingSeconds || e.valueUpdatedAt != c.valueUpdatedAt
                || e.least != c.least || e.most != c.most || e.offMs != c.offMs
                || e.timerConfirmed != c.timerConfirmed || e.free == sold || !id.equals(e.displayId);
        e.displayId = id;
        e.x = pos.getX();
        e.y = pos.getY();
        e.z = pos.getZ();
        e.dimension = dimension;
        e.remainingSeconds = c.remainingSeconds;
        e.valueUpdatedAt = c.valueUpdatedAt;
        e.timerConfirmed = c.timerConfirmed;
        e.least = c.least;
        e.most = c.most;
        e.offMs = c.offMs;
        e.owner = c.owner;
        e.server = CelleScanner.server();
        e.free = !sold;
        e.lastSeen = c.lastSeen;
        if (changed) {
            dirty = true;
            if (known.size() > MAX_ENTRIES) {
                prune();
            }
        }
    }

    private static boolean dirty = false;
    private static long lastSaveTime = 0;
    private static final long SAVE_EVERY_MS = 10000L;
    private static final java.util.concurrent.ExecutorService SAVE_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
                @Override
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "CelleScanner save");
                    t.setDaemon(true);
                    return t;
                }
            });

    /**
     * Called after every scan. What changed is written within ten seconds, and it
     * is written: a change that came right after the last save used to wait for
     * the next one, and was lost when the game was closed first.
     */
    static void flushIfDue() {
        if (dirty && System.currentTimeMillis() - lastSaveTime > SAVE_EVERY_MS) {
            save();
        }
    }

    public static void save() {
        if (file == null) {
            return;
        }
        dirty = false;
        lastSaveTime = System.currentTimeMillis();
        final Map<String, Entry> snapshot = new HashMap<String, Entry>(known);
        SAVE_EXECUTOR.submit(new Runnable() {
            @Override
            public void run() {
                write(snapshot);
            }
        });
    }

    /** To a file next to it first, so a crash half way does not cost all of them. */
    private static synchronized void write(Map<String, Entry> celler) {
        File half = new File(file.getPath() + ".tmp");
        try {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            FileWriter writer = new FileWriter(half);
            try {
                GSON.toJson(celler, writer);
            } finally {
                writer.close();
            }
            java.nio.file.Files.move(half.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.err.println("[CelleScanner] Kunne ikke gemme celler: " + e);
        }
    }

    /** All of them, here and in the file. */
    static int forget() {
        int n = known.size();
        known = new HashMap<String, Entry>();
        recent = new java.util.ArrayList<String>();
        recentAt = 0L;
        blocksAt = 0L;
        save();
        return n;
    }

    private static void prune() {
        java.util.List<Map.Entry<String, Entry>> entries =
                new java.util.ArrayList<Map.Entry<String, Entry>>(known.entrySet());
        java.util.Collections.sort(entries, new java.util.Comparator<Map.Entry<String, Entry>>() {
            @Override
            public int compare(Map.Entry<String, Entry> a, Map.Entry<String, Entry> b) {
                return Long.compare(b.getValue().lastSeen, a.getValue().lastSeen);
            }
        });
        for (int i = MAX_ENTRIES * 9 / 10; i < entries.size(); i++) {
            known.remove(entries.get(i).getKey());
        }
    }

    /** Which gang a celle is on, from the server's answer. */
    public static void recordInfo(String celleId, String gang) {
        if (file == null || celleId == null) {
            return;
        }
        String key = normalizeKey(celleId);
        Entry e = known.get(key);
        boolean changed = e == null;
        if (e == null) {
            e = new Entry();
            e.displayId = celleId.trim();
            known.put(key, e);
        }
        if (gang != null && !gang.isEmpty() && !gang.equals(e.gang)) {
            e.gang = gang;
            changed = true;
        }
        if (changed) {
            save();
        }
    }

    private static final java.util.regex.Pattern BLOCK = java.util.regex.Pattern.compile("^([a-z]+)-?[0-9]+$");
    private static List<String> blocks = new ArrayList<String>();
    private static long blocksAt = 0L;

    /** "BPRE" for bpre104, or an empty text. */
    static String blockOf(String celleId) {
        java.util.regex.Matcher m = BLOCK.matcher(normalizeKey(celleId));
        return m.matches() ? m.group(1).toUpperCase(java.util.Locale.ROOT) : "";
    }

    /** The blocks there are celler from. */
    static List<String> blocks() {
        long now = System.currentTimeMillis();
        if (now - blocksAt > 2000L || now < blocksAt) {
            java.util.TreeSet<String> all = new java.util.TreeSet<String>();
            for (Map.Entry<String, Entry> e : known.entrySet()) {
                if (e.getValue().placed()) {
                    all.add(blockOf(e.getKey()));
                }
            }
            all.remove("");
            blocks = new ArrayList<String>(all);
            blocksAt = now;
        }
        return blocks;
    }

    /** A shallow copy of every remembered celle, for the grouping screens. */
    public static Map<String, Entry> snapshot() {
        return new HashMap<String, Entry>(known);
    }

    /** Case-insensitive lookup - null if this client has never scanned that id. */
    public static Entry get(String celleId) {
        if (celleId == null) {
            return null;
        }
        return known.get(normalizeKey(celleId));
    }

    /**
     * The canonical map key for a celle id: trimmed and lowercased, so record()
     * and get() always agree and ids that differ only in case can't create two
     * separate entries. Uses ROOT locale so behaviour never depends on the
     * client's system locale (e.g. the Turkish-i pitfall).
     */
    private static String normalizeKey(String celleId) {
        return celleId.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Up to {@code limit} celle ids this client has scanned, most recently seen
     * first - for the Finder's quick-pick list, so the player can tap a celle
     * instead of remembering and typing its id. Ids are returned in their
     * original casing (falling back to the normalized key for entries written
     * by an older build that didn't store it).
     */
    public static java.util.List<String> recentIds(int limit) {
        long now = System.currentTimeMillis();
        if (now - recentAt > 500L) { // the window asks every frame
            recent = findRecent(limit);
            recentAt = now;
        }
        return recent;
    }

    private static java.util.List<String> recent = new java.util.ArrayList<String>();
    private static long recentAt = 0L;

    private static java.util.List<String> findRecent(int limit) {
        java.util.List<Map.Entry<String, Entry>> entries =
                new java.util.ArrayList<Map.Entry<String, Entry>>(known.entrySet());
        java.util.Collections.sort(entries, new java.util.Comparator<Map.Entry<String, Entry>>() {
            @Override
            public int compare(Map.Entry<String, Entry> a, Map.Entry<String, Entry> b) {
                return Long.compare(b.getValue().lastSeen, a.getValue().lastSeen);
            }
        });
        java.util.List<String> result = new java.util.ArrayList<String>();
        for (Map.Entry<String, Entry> e : entries) {
            if (limit > 0 && result.size() >= limit) {
                break;
            }
            if (!e.getValue().placed()) {
                continue;
            }
            String display = e.getValue().displayId;
            result.add(display != null && !display.isEmpty() ? display : e.getKey());
        }
        return result;
    }
}
