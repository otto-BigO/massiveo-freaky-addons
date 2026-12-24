package com.otto.cellescanner;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * The computer's own window for choosing a file, in a program of its own:
 * Java's can hang the game on a Mac. It waits until somebody has chosen, so it
 * does not belong on the game's own thread.
 */
final class FileAsk {

    /** What a Mac calls a sound in an .ogg file. */
    static final String OGG = "org.xiph.ogg-audio";

    private FileAsk() {
    }

    static boolean mac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win") && !mac();
    }

    /**
     * Null when nothing was chosen.
     *
     * @param kind what a Mac calls the kind of file, or null for any
     * @param ends the endings elsewhere, such as *.png
     */
    static File choose(String prompt, String kind, String... ends) throws IOException {
        ProcessBuilder b;
        prompt = Lang.t(prompt).replaceAll("[\"'\\\\]", "");
        if (mac()) {
            b = new ProcessBuilder("osascript", "-e", "activate", "-e",
                    "POSIX path of (choose file with prompt \"" + prompt + "\"" + (kind == null ? "" : " of type {\"" + kind + "\"}") + ")");
        } else if (windows()) {
            b = new ProcessBuilder("powershell", "-NoProfile", "-STA", "-Command",
                    "[Console]::OutputEncoding=[Text.Encoding]::UTF8;Add-Type -A System.Windows.Forms;"
                            + "$o=New-Object Windows.Forms.Form;$o.TopMost=$true;$d=New-Object Windows.Forms.OpenFileDialog;"
                            + "$d.Filter='" + prompt + "|" + String.join(";", ends) + "';if($d.ShowDialog($o) -eq 'OK'){$d.FileName}");
        } else {
            b = new ProcessBuilder("zenity", "--file-selection", "--file-filter=" + String.join(" ", ends));
        }
        // What it complains about is not the name of a file, and a Mac says something nearly every time.
        b.redirectError(new File(windows() ? "NUL" : "/dev/null"));
        Process p = b.start();
        p.getOutputStream().close();
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
        try {
            String line = r.readLine();
            while (r.readLine() != null) {
                // to the end, or it waits for somebody to read it
            }
            return p.waitFor() != 0 || line == null || line.trim().isEmpty() ? null : new File(line.trim());
        } catch (InterruptedException e) {
            p.destroy();
            return null;
        } finally {
            r.close();
        }
    }

    /** Shows a folder, or a file in the folder it is in, in Finder or what it is called where this is. */
    static void show(File f) {
        String path = f.getAbsolutePath();
        String[] how = mac() ? f.isDirectory() ? new String[] {"open", path} : new String[] {"open", "-R", path}
                : windows() ? f.isDirectory() ? new String[] {"explorer", path} : new String[] {"explorer", "/select,", path}
                : new String[] {"xdg-open", f.isDirectory() ? path : f.getAbsoluteFile().getParent()};
        try {
            new ProcessBuilder(how).start();
        } catch (IOException e) {
            System.err.println("[CelleScanner] Not shown: " + f + ": " + e);
        }
    }
}
