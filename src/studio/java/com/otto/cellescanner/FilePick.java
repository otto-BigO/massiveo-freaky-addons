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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pictures from outside the game. All of it waits,
 * so none of it belongs on the game's own thread.
 *
 * <p>LabyMod runs Java without its own windows ("headless"), and then Java has no
 * clipboard with pictures in it. So on a Mac and on Windows the computer is asked
 * instead, in a program of its own.
 */
final class FilePick {

    private FilePick() {
    }

    /** Null when nothing was chosen. */
    static File choose() throws IOException {
        return FileAsk.choose("Vælg et billede", "public.image", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp");
    }

    /** The picture that has been copied, or the file. Null when it is neither. */
    static Film pasted() throws Exception {
        if (FileAsk.mac() || FileAsk.windows()) {
            return asked(null);
        }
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

    /**
     * The same, asked of the computer. A copied file is answered with its own name,
     * a copied picture is first written to a file of ours, which is gone again after.
     *
     * @param board a Mac's clipboard by name, for trying it out; null for the usual one
     */
    static Film asked(String board) throws Exception {
        File picture = File.createTempFile("massiveo-paste", ".png");
        try {
            List<String> how = FileAsk.mac() ? mac(picture, board) : windows(picture);
            ProcessBuilder b = new ProcessBuilder(how);
            b.redirectError(new File(FileAsk.windows() ? "NUL" : "/dev/null"));
            Process p = b.start();
            p.getOutputStream().close();
            String line;
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
            try {
                line = r.readLine();
                while (r.readLine() != null) {
                    // to the end, or it waits for somebody to read it
                }
            } finally {
                r.close();
            }
            if (p.waitFor() != 0 || line == null || line.trim().isEmpty()) {
                return null;
            }
            return Photo.read(new File(line.trim()));
        } finally {
            if (!picture.delete()) {
                picture.deleteOnExit();
            }
        }
    }

    private static List<String> mac(File picture, String board) {
        // A file first: with a file there is a picture too, of its icon.
        String script = "ObjC.import('AppKit');"
                + "function run(a){"
                + "var p=a[1]?$.NSPasteboard.pasteboardWithName(a[1]):$.NSPasteboard.generalPasteboard;"
                + "var u=p.stringForType('public.file-url');"
                + "if(!u.isNil())return ObjC.unwrap($.NSURL.URLWithString(u).path);"
                + "var d=p.dataForType('public.png');"
                + "if(d.isNil()){var t=p.dataForType('public.tiff');if(t.isNil())return '';"
                + "d=$.NSBitmapImageRep.imageRepWithData(t).representationUsingTypeProperties(4,$.NSDictionary.dictionary);}"
                + "return d.writeToFileAtomically(a[0],true)?a[0]:'';}";
        List<String> how = new ArrayList<String>(Arrays.asList("osascript", "-l", "JavaScript", "-e", script,
                picture.getAbsolutePath()));
        if (board != null) {
            how.add(board);
        }
        return how;
    }

    private static List<String> windows(File picture) {
        String out = "'" + picture.getAbsolutePath().replace("'", "''") + "'";
        return Arrays.asList("powershell", "-NoProfile", "-STA", "-Command",
                "[Console]::OutputEncoding=[Text.Encoding]::UTF8;Add-Type -A System.Windows.Forms,System.Drawing;"
                        + "$c=[Windows.Forms.Clipboard];"
                        + "if($c::ContainsFileDropList()){$c::GetFileDropList()[0]}"
                        + "elseif($c::ContainsImage()){$c::GetImage().Save(" + out + ",[Drawing.Imaging.ImageFormat]::Png);" + out + "}");
    }
}
