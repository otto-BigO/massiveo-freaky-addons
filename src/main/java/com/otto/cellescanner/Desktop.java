package com.otto.cellescanner;

/**
 * A note on the computer's own desktop, for when the game is not in front.
 * macOS gets it from osascript, Windows from the tray. It runs on its own
 * thread, so a slow or missing desktop never holds up the game.
 */
final class Desktop {

    private Desktop() {
    }

    static void notify(final String title, final String text) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String os = System.getProperty("os.name", "").toLowerCase();
                    if (os.contains("mac")) {
                        mac(title, text);
                    } else if (os.contains("win")) {
                        windows(title, text);
                    }
                } catch (Throwable ignored) {
                    // the sound in the game is still there
                }
            }
        }, "freaky-notify");
        t.setDaemon(true);
        t.start();
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static void mac(String title, String text) throws Exception {
        String script = "display notification " + quote(text) + " with title " + quote(title)
                + " subtitle " + quote("Massiveo's Freaky Addons");
        new ProcessBuilder("osascript", "-e", script).start().waitFor();
    }

    private static java.awt.TrayIcon tray;

    private static synchronized void windows(String title, String text) throws Exception {
        if (!java.awt.SystemTray.isSupported()) {
            return;
        }
        if (tray == null) {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(16, 16,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            tray = new java.awt.TrayIcon(img, "Massiveo's Freaky Addons");
            tray.setImageAutoSize(true);
            java.awt.SystemTray.getSystemTray().add(tray);
        }
        tray.displayMessage(title, text, java.awt.TrayIcon.MessageType.INFO);
    }
}
