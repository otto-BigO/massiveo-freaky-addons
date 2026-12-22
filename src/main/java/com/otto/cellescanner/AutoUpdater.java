package com.otto.cellescanner;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;

/**
 * Checks the GitHub repo's latest release on launch and, if it's newer than the
 * running version, downloads the new jar into the mods folder and removes the
 * old one, so the next restart is on the new version. A mod can't relaunch
 * Minecraft itself, so it just tells the player to restart.
 *
 * On systems that lock the running jar (Windows), the old jar can't be deleted
 * while the game runs; in that case it falls back to telling the player where
 * to download the update manually rather than leaving two jars behind (which
 * would be a duplicate-mod crash on next launch).
 */
public class AutoUpdater {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String OWNER = "otto-BigO";
    private static final String REPO = "massiveo-freaky-addons";
    private static final String LATEST_URL = "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";
    // The full release list (newest first), including pre-releases - used when
    // the player has opted in to updating to pre-release (test) builds.
    private static final String RELEASES_URL = "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases?per_page=30";

    // Set by the background check, read/shown on the main thread.
    private static volatile String latestVersion = null;
    private static volatile String status = "ikke tjekket";
    private static volatile String pendingMessage = null;

    private static volatile boolean checking = false;

    /**
     * The version already fetched this session, waiting for a restart.
     *
     * VERSION is compiled in, so after an update the game still says it is the
     * old one. Without this every change of world looked like a new version and
     * downloaded the same jar again.
     */
    private static volatile String installedVersion = null;

    public static String getLatestVersion() {
        return latestVersion;
    }

    public static String getStatus() {
        return status;
    }

    /** Starts the version check on a background daemon thread. Called when the Opdatering screen opens; no-op if a check is already running. */
    public static void checkAsync() {
        runAsync(false);
    }

    /**
     * Fetches and installs the newest release whatever the version numbers say.
     *
     * For the case the normal check cannot help with: the jar on disk is the
     * right version but wrong, because a build was replaced under the same
     * number or a download landed damaged. A plain check just says "opdateret"
     * and does nothing. This also ignores the auto-update switch, since asking
     * for it by hand is a clearer answer than the setting.
     */
    public static void forceAsync() {
        runAsync(true);
    }

    private static void runAsync(final boolean force) {
        if (checking) {
            return;
        }
        checking = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    check(force);
                    StudioAddon.follow(installedVersion == null ? MassiveOsFreakyAddons.VERSION : installedVersion);
                } catch (Exception e) {
                    status = "tjek fejlede: " + e.getMessage();
                    System.err.println("[CelleScanner] Update check failed: " + e);
                } finally {
                    checking = false;
                }
            }
        }, "Massiveo-AutoUpdater");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Whether the release says it must be installed.
     *
     * Marked by putting PAAKRAEVET in the release notes, which is a thing the
     * release already carries rather than a second file to keep in step. Any
     * client old enough not to know about it simply does not look, and falls
     * back to its own auto-update setting.
     */
    private static boolean isMandatory(JsonObject release) {
        if (release == null || !release.has("body") || release.get("body").isJsonNull()) {
            return false;
        }
        String body = release.get("body").getAsString();
        return body != null && body.toUpperCase().contains("PAAKRAEVET");
    }

    private static void check(boolean force) throws Exception {
        status = force ? "henter igen..." : "tjekker...";
        JsonObject release = fetchBestRelease();
        if (release == null || !release.has("tag_name")) {
            status = "ingen release fundet";
            return;
        }
        latestVersion = release.get("tag_name").getAsString();
        String current = MassiveOsFreakyAddons.VERSION;

        if (!force && compareVersions(latestVersion, current) <= 0) {
            status = "opdateret (" + current + ")";
            return;
        }
        if (!force && latestVersion.equals(installedVersion)) {
            status = "hentet " + latestVersion + " - genstart";
            return;
        }
        status = force ? "geninstallerer " + latestVersion : "ny version: " + latestVersion;

        /* A release can declare itself required, and then auto-update being
           switched off does not get a say.

           This only reaches clients running this version or newer. A client
           already out there decides with the code it was built with, so
           nothing here can reach back and change how 4.13.1 behaves; for those,
           the only lever is the auto-update setting they already have. */
        if (!force && !MassiveOsFreakyAddons.config.autoUpdateEnabled && isMandatory(release)) {
            pendingMessage = EnumChatFormatting.AQUA + "[Massiveo] " + EnumChatFormatting.RESET
                    + "Version " + latestVersion + " er påkrævet og bliver hentet, "
                    + "selvom auto-opdatering er slået fra.";
        } else if (!force && !MassiveOsFreakyAddons.config.autoUpdateEnabled) {
            pendingMessage = EnumChatFormatting.AQUA + "[Massiveo] " + EnumChatFormatting.RESET
                    + "Ny version " + latestVersion + " findes. Auto-opdatering er slået fra.";
            return;
        }

        JsonObject asset = findJarAsset(release);
        String assetUrl = asset == null ? null : asset.get("browser_download_url").getAsString();
        String assetName = asset == null ? null : new File(asset.get("name").getAsString()).getName();
        if (assetUrl == null || assetName == null) {
            pendingMessage = EnumChatFormatting.AQUA + "[Massiveo] " + EnumChatFormatting.RESET
                    + "Ny version " + latestVersion + " findes, men ingen jar i releasen.";
            return;
        }

        File self = runningJar();
        if (self == null) {
            // Dev environment (running from classes, not a jar) - nothing to swap.
            status = "ny version " + latestVersion + " (dev, springer download over)";
            return;
        }
        File modsDir = self.getParentFile();

        // Stage the download to a ".pending" file (not a .jar, so Forge never
        // loads a half-download or a second copy of the mod).
        File tmp = new File(modsDir, assetName + ".pending");
        tmp.delete();
        try {
            download(assetUrl, tmp);
            verifyJar(tmp, asset, "com/otto/cellescanner/MassiveOsFreakyAddons.class");
        } catch (Exception e) {
            tmp.delete(); // half a jar is worse than the old one
            throw e;
        }

        File dest = new File(modsDir, assetName);
        // Reinstalling the version already running means the target and the
        // running jar are the same file. Clearing "a leftover from a failed
        // update" would then delete the jar the game is using and leave the
        // mods folder empty until the next restart, so it is only cleared when
        // it is genuinely a different file.
        boolean sameFile = dest.getAbsolutePath().equals(self.getAbsolutePath());
        if (!sameFile) {
            dest.delete(); // a leftover from a previous failed update
        }
        // Fast path: where the OS doesn't lock the running jar (Linux/macOS) we
        // can swap them right now. The old one is moved aside rather than
        // deleted, so if the new one will not move into place it goes back
        // instead of leaving the mods folder with no mod in it.
        boolean swapped = false;
        File aside = new File(modsDir, self.getName() + ".old");
        aside.delete();
        if (self.renameTo(aside)) {
            swapped = tmp.renameTo(dest);
            if (swapped) {
                aside.delete();
            } else {
                aside.renameTo(self);
            }
        }
        if (swapped) {
            installedVersion = latestVersion;
            status = "hentet " + latestVersion + " - genstart";
            pendingMessage = EnumChatFormatting.GREEN + "[Massiveo] " + EnumChatFormatting.RESET
                    + "Opdateret til " + latestVersion + " - genstart spillet for at aktivere.";
            return;
        }

        // Locked (Windows/locked jar): the JVM still holds the jar open, so it can't be
        // replaced in place. Defer the swap to game-exit - a tiny detached
        // helper waits for the file lock to clear, deletes the old jar, moves
        // the staged one into place, then removes itself. The staged file stays
        // as ".pending" until then, so we never leave two loadable jars behind.
        if (scheduleSwapOnExit(self, tmp, dest)) {
            installedVersion = latestVersion;
            status = "hentet " + latestVersion + " - luk spillet helt";
            pendingMessage = EnumChatFormatting.GREEN + "[Massiveo] " + EnumChatFormatting.RESET
                    + "Opdatering til " + latestVersion + " hentet - luk spillet helt og åbn igen for at aktivere.";
        } else {
            tmp.delete();
            status = "kan ikke erstatte automatisk";
            pendingMessage = EnumChatFormatting.AQUA + "[Massiveo] " + EnumChatFormatting.RESET
                    + "Ny version " + latestVersion + " findes. Hent den her: " + releaseHtmlUrl(release);
        }
    }

    // The files a swap has been staged for, so re-checks don't register several hooks.
    private static final java.util.Set<String> SWAPS = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /**
     * Registers a JVM shutdown hook that, as the game exits, launches a small
     * detached OS helper which waits for the running jar's lock to clear,
     * deletes it, moves the staged download into its place, then deletes itself.
     * This is how the update applies on Windows, where the jar can't be replaced
     * while the game holds it open. Returns false if the helper couldn't be
     * written (the caller then falls back to a manual-download message).
     */
    static boolean scheduleSwapOnExit(final File oldJar, final File pending, final File dest) {
        if (SWAPS.contains(dest.getName())) {
            return true;
        }
        final boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        final File script;
        try {
            script = writeSwapScript(oldJar, pending, dest, windows);
            script.setExecutable(true); // Ensure script can run on Unix systems
        } catch (Exception e) {
            System.err.println("[CelleScanner] Could not stage update swap: " + e);
            return false;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ProcessBuilder pb = windows
                            ? new ProcessBuilder("cmd.exe", "/c", "start", "/min", "", script.getAbsolutePath())
                            : new ProcessBuilder("/bin/sh", "-c", "nohup /bin/sh \"" + script.getAbsolutePath() + "\" >/dev/null 2>&1 &");
                    pb.directory(dest.getParentFile());
                    pb.start();
                } catch (Exception e) {
                    System.err.println("[CelleScanner] Update swap launch failed: " + e);
                }
            }
        }, "Massiveo-UpdateSwap"));
        SWAPS.add(dest.getName());
        return true;
    }

    /** The addon has a helper of its own, since both can be waiting at once. */
    private static String mark(File dest) {
        return dest.getName().startsWith(StudioAddon.FILE) ? "-studio" : "";
    }

    private static File writeSwapScript(File oldJar, File pending, File dest, boolean windows) throws Exception {
        // The helper lives in the temp directory rather than next to the jar. It
        // is not a mod, it has no business in the mods folder, and if it ever
        // fails to remove itself the leftover is somewhere the OS already cleans.
        File dir = new File(System.getProperty("java.io.tmpdir", "."));
        if (!dir.isDirectory()) {
            dir = dest.getParentFile();
        }
        String old = oldJar.getAbsolutePath();
        String pend = pending.getAbsolutePath();
        String fin = dest.getAbsolutePath();
        File script;
        String content;
        if (windows) {
            // Wait for the old jar's lock to clear, i.e. for the JVM to have
            // exited, then move the staged jar into place.
            //
            // The last line is not a plain "del %~f0". cmd.exe reads a batch file
            // as it runs it, so a batch that deletes itself and then hands control
            // back leaves cmd looking for the next line of a file that is no
            // longer there, and it says "The batch file cannot be found". The
            // (goto) pops out of the batch first, which ends the script, and the
            // delete still runs because the whole line was already parsed.
            //
            // The wait is bounded. It used to loop forever, so a jar that could
            // never be deleted, for instance because of file permissions, left a
            // hidden process spinning until the machine was restarted.
            script = new File(dir, "massiveo-update" + mark(dest) + ".bat");
            content = "@echo off\r\n"
                    + "if not exist \"" + pend + "\" goto done\r\n"
                    + "set /a MASSIVEO_TRIES=0\r\n"
                    + ":wait\r\n"
                    + "del \"" + old + "\" >nul 2>&1\r\n"
                    + "if not exist \"" + old + "\" goto swap\r\n"
                    + "set /a MASSIVEO_TRIES+=1\r\n"
                    + "if %MASSIVEO_TRIES% GEQ 60 goto done\r\n"
                    + "ping -n 2 127.0.0.1 >nul\r\n"
                    + "goto wait\r\n"
                    + ":swap\r\n"
                    + "move /y \"" + pend + "\" \"" + fin + "\" >nul 2>&1\r\n"
                    + ":done\r\n"
                    + "(goto) 2>nul & del \"%~f0\"\r\n";
        } else {
            // Unix does not lock the running jar, so this is normally one pass.
            // Bounded for the same reason as above. Deleting the script while the
            // shell still has it open is fine here: the file stays readable
            // through the open descriptor until the shell is done with it.
            script = new File(dir, "massiveo-update" + mark(dest) + ".sh");
            content = "#!/bin/sh\n"
                    + "[ -f \"" + pend + "\" ] || exit 0\n"
                    + "i=0\n"
                    + "while [ $i -lt 60 ]; do\n"
                    + "  rm -f \"" + old + "\" 2>/dev/null && break\n"
                    + "  i=$((i+1))\n"
                    + "  sleep 1\n"
                    + "done\n"
                    + "mv -f \"" + pend + "\" \"" + fin + "\"\n"
                    + "rm -f -- \"$0\"\n";
        }
        OutputStream out = null;
        try {
            out = new FileOutputStream(script);
            out.write(content.getBytes(UTF8));
        } finally {
            if (out != null) {
                try { out.close(); } catch (IOException ignored) {}
            }
        }
        return script;
    }

    /**
     * The release to offer: the newest stable one normally, or - when the
     * player has opted in - the newest of ALL releases including pre-release
     * (test) builds. "Newest" is by version, so a stable release always wins a
     * tie against a pre-release of the same base (see compareVersions).
     */
    private static JsonObject fetchBestRelease() throws Exception {
        if (!MassiveOsFreakyAddons.config.autoUpdatePreRelease) {
            return fetchLatestRelease();
        }
        JsonElement el = fetchJson(RELEASES_URL);
        if (el == null || !el.isJsonArray()) {
            return null;
        }
        JsonArray arr = el.getAsJsonArray();
        JsonObject best = null;
        String bestTag = null;
        for (int i = 0; i < arr.size(); i++) {
            JsonObject r = arr.get(i).getAsJsonObject();
            if (r.has("draft") && r.get("draft").getAsBoolean()) {
                continue; // never offer an unpublished draft
            }
            if (!r.has("tag_name")) {
                continue;
            }
            String tag = r.get("tag_name").getAsString();
            if (best == null || compareVersions(tag, bestTag) > 0) {
                best = r;
                bestTag = tag;
            }
        }
        return best;
    }

    private static JsonObject fetchLatestRelease() throws Exception {
        JsonElement el = fetchJson(LATEST_URL);
        return el == null ? null : el.getAsJsonObject();
    }

    /** GETs a GitHub API URL and returns the parsed JSON, or null if there are no releases yet (404). */
    static JsonElement fetchJson(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "MassiveoFreakyAddons-Updater");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(15000);
        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        try {
            if (is == null) {
                throw new Exception("HTTP " + code);
            }
            InputStreamReader reader = new InputStreamReader(is, UTF8);
            JsonElement el = new JsonParser().parse(reader);
            reader.close();
            if (code == 404) {
                return null; // no releases yet
            }
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code);
            }
            return el;
        } finally {
            conn.disconnect();
        }
    }

    /** The full mod's jar on a release, or null. */
    private static JsonObject findJarAsset(JsonObject release) {
        if (!release.has("assets")) {
            return null;
        }
        JsonArray assets = release.getAsJsonArray("assets");
        for (int i = 0; i < assets.size(); i++) {
            JsonObject a = assets.get(i).getAsJsonObject();
            if (a.has("name") && a.has("browser_download_url") && isFullJar(a.get("name").getAsString())) {
                return a;
            }
        }
        return null;
    }

    /**
     * Whether a release file is the full mod: cellescanner-4.19.0.jar, and not
     * the Lite edition or a -sources jar beside it. This used to take the first
     * .jar it saw, whichever that was.
     */
    static boolean isFullJar(String name) {
        return name != null && name.toLowerCase().matches("cellescanner-v?[0-9][0-9.]*(-t[0-9]+)?\\.jar");
    }

    /**
     * Throws unless the download is whole and is this mod. GitHub gives a SHA-256
     * with each file; an older release without one is still opened and looked in.
     */
    static void verifyJar(File jar, JsonObject asset, String mustHave) throws Exception {
        if (asset.has("digest") && !asset.get("digest").isJsonNull()) {
            String want = asset.get("digest").getAsString();
            if (want.startsWith("sha256:") && !want.substring(7).equalsIgnoreCase(sha256(jar))) {
                throw new Exception("filen blev ikke hentet rigtigt");
            }
        }
        java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar);
        try {
            if (zip.getEntry(mustHave) == null) {
                throw new Exception("filen er ikke modden");
            }
        } finally {
            zip.close();
        }
    }

    static String sha256(File f) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(f);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
        } finally {
            in.close();
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }

    private static String releaseHtmlUrl(JsonObject release) {
        return release.has("html_url") ? release.get("html_url").getAsString()
                : "https://github.com/" + OWNER + "/" + REPO + "/releases";
    }

    /** The jar this mod is running from, or null if running from a classes dir (dev). */
    static File runningJar() {
        try {
            File f = new File(AutoUpdater.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (f.isFile() && f.getName().toLowerCase().endsWith(".jar")) {
                return f;
            }
        } catch (Exception ignored) {
        }

        // Fallback: search the mods directory for a cellescanner jar file
        try {
            File modsDir = new File(Minecraft.getMinecraft().mcDataDir, "mods");
            if (modsDir.isDirectory()) {
                File[] files = modsDir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        if (f.isFile() && f.getName().toLowerCase().endsWith(".jar") && f.getName().toLowerCase().contains("cellescanner")) {
                            return f;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        return null;
    }

    static void download(String url, File dest) throws Exception {
        String currentUrl = url;
        HttpURLConnection conn = null;
        InputStream in = null;
        int redirects = 0;

        while (redirects < 5) {
            conn = (HttpURLConnection) new URL(currentUrl).openConnection();
            conn.setRequestProperty("User-Agent", "MassiveoFreakyAddons-Updater");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(60000);

            int status = conn.getResponseCode();
            if (status == HttpURLConnection.HTTP_MOVED_TEMP
                    || status == HttpURLConnection.HTTP_MOVED_PERM
                    || status == HttpURLConnection.HTTP_SEE_OTHER
                    || status == 307
                    || status == 308) {
                String loc = conn.getHeaderField("Location");
                if (loc != null) {
                    currentUrl = loc;
                    redirects++;
                    conn.disconnect();
                    continue;
                }
            }
            if (status < 200 || status >= 300) {
                throw new Exception("HTTP " + status);
            }
            in = conn.getInputStream();
            break;
        }

        if (in == null) {
            throw new Exception("Too many redirects");
        }

        OutputStream out = null;
        try {
            out = new FileOutputStream(dest);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        } finally {
            if (out != null) {
                try { out.close(); } catch (IOException ignored) {}
            }
            if (in != null) {
                try { in.close(); } catch (IOException ignored) {}
            }
            conn.disconnect();
        }
    }

    /**
     * Positive if a &gt; b, negative if a &lt; b, 0 if equal. Ignores a leading
     * 'v'. Compares the numeric parts first (1.0.10 &gt; 1.0.9); on a tie, a
     * pre-release suffix ("-t1") ranks BELOW the plain release of the same base
     * (so 1.0.9 &gt; 1.0.9-t1), and two pre-releases compare by their suffix
     * number (1.0.9-t2 &gt; 1.0.9-t1). This is what lets the updater move between
     * test builds when pre-releases are enabled.
     */
    static int compareVersions(String a, String b) {
        int[] pa = parseVersion(a);
        int[] pb = parseVersion(b);
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length ? pa[i] : 0;
            int y = i < pb.length ? pb[i] : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return Integer.compare(preReleaseRank(a), preReleaseRank(b));
    }

    /**
     * Ordering rank of the pre-release suffix: a plain release (no "-suffix")
     * outranks every pre-release of the same base, so it returns MAX_VALUE.
     * "1.0.9-t2" returns 2, "1.0.9-t1" returns 1; a suffix with no number is 0.
     */
    private static int preReleaseRank(String v) {
        if (v == null) {
            return Integer.MAX_VALUE;
        }
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        int dash = s.indexOf('-');
        if (dash < 0) {
            return Integer.MAX_VALUE; // no pre-release suffix -> a plain release
        }
        String digits = s.substring(dash + 1).replaceAll("^[^0-9]*", "").replaceAll("[^0-9].*$", "");
        try {
            return digits.isEmpty() ? 0 : Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int[] parseVersion(String v) {
        if (v == null) {
            return new int[0];
        }
        v = v.trim();
        if (v.startsWith("v") || v.startsWith("V")) {
            v = v.substring(1);
        }
        String[] parts = v.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            int val = 0;
            String digits = parts[i].replaceAll("[^0-9].*$", "");
            try {
                val = digits.isEmpty() ? 0 : Integer.parseInt(digits);
            } catch (NumberFormatException ignored) {
            }
            out[i] = val;
        }
        return out;
    }

    private boolean initialCheckTriggered = false;
    private boolean notifierOpened = false;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) {
            initialCheckTriggered = false;
            notifierOpened = false;
            return;
        }

        // Trigger background update check on world/server join
        if (!initialCheckTriggered) {
            initialCheckTriggered = true;
            checkAsync();
        }

        // Each message once. It used to be one message per game, so "hentes nu"
        // was shown and "genstart spillet" never was.
        String message = pendingMessage;
        if (message != null) {
            pendingMessage = null;
            Toasts.say(message);
        }

        // Show update notification screen if a newer version exists
        if (!notifierOpened && installedVersion == null && latestVersion != null && compareVersions(latestVersion, MassiveOsFreakyAddons.VERSION) > 0) {
            if (mc.currentScreen == null) {
                notifierOpened = true;
                mc.displayGuiScreen(new GuiUpdateNotifier());
            }
        }
    }
}
