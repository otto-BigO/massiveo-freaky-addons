package com.otto.cellescanner;

import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;

/**
 * Pictures from outside the game. The window to choose a file in is the
 * computer's own, in a program of its own: Java's can hang the game on a Mac.
 * All of it waits, so none of it belongs on the game's own thread.
 */
final class FilePick {

    private static final String PROMPT = "Vælg et billede";

    private FilePick() {
    }

    /** Null when nothing was chosen. */
    static File choose() throws IOException {
        ProcessBuilder b;
        if (Photo.mac()) {
            b = new ProcessBuilder("osascript", "-e", "activate", "-e",
                    "POSIX path of (choose file with prompt \"" + Lang.t(PROMPT) + "\" of type {\"public.image\"})");
        } else if (System.getProperty("os.name").toLowerCase().contains("win")) {
            b = new ProcessBuilder("powershell", "-NoProfile", "-STA", "-Command",
                    "[Console]::OutputEncoding=[Text.Encoding]::UTF8;Add-Type -A System.Windows.Forms;"
                            + "$o=New-Object Windows.Forms.Form;$o.TopMost=$true;$d=New-Object Windows.Forms.OpenFileDialog;"
                            + "$d.Filter='Billeder|*.png;*.jpg;*.jpeg;*.gif;*.bmp';if($d.ShowDialog($o) -eq 'OK'){$d.FileName}");
        } else {
            b = new ProcessBuilder("zenity", "--file-selection", "--file-filter=*.png *.jpg *.jpeg *.gif *.bmp");
        }
        // What it complains about is not the name of a file, and a Mac says something nearly every time.
        b.redirectError(new File(System.getProperty("os.name").toLowerCase().contains("win") ? "NUL" : "/dev/null"));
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

    /** The picture that has been copied, or the file. Null when it is neither. */
    static Film pasted() throws Exception {
        Clipboard c = Toolkit.getDefaultToolkit().getSystemClipboard();
        Transferable t = c.getContents(null);
        if (t == null) {
            return null;
        }
        if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) { // first: with a file there is a picture too, of its icon
            List<?> files = (List<?>) t.getTransferData(DataFlavor.javaFileListFlavor);
            return files.isEmpty() ? null : Photo.read((File) files.get(0));
        }
        return t.isDataFlavorSupported(DataFlavor.imageFlavor) ? Photo.of((Image) t.getTransferData(DataFlavor.imageFlavor)) : null;
    }

    /** Shows a folder in Finder, or what it is called where this is. */
    static void show(File folder) {
        try {
            new ProcessBuilder(Photo.mac() ? "open" : System.getProperty("os.name").toLowerCase().contains("win") ? "explorer" : "xdg-open",
                    folder.getAbsolutePath()).start();
        } catch (IOException e) {
            System.err.println("[Theme Studio] Folder not shown: " + e);
        }
    }
}
