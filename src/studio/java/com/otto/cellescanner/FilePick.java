package com.otto.cellescanner;

import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Pictures from outside the game. All of it waits,
 * so none of it belongs on the game's own thread.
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
}
