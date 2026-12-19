package com.otto.cellescanner;

/** Opens a web page in the player's own browser. */
final class Links {

    static final String REPO = "https://github.com/otto-BigO/massiveo-freaky-addons";

    private Links() {
    }

    /**
     * On a Mac "open" is used, because java.awt.Desktop can hang next to the
     * game's window there. Elsewhere Desktop, the way vanilla opens its links,
     * and LWJGL's own as a last resort.
     */
    static void open(String url) {
        try {
            if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
                new ProcessBuilder("open", url).start();
                return;
            }
            Class<?> desktop = Class.forName("java.awt.Desktop");
            Object d = desktop.getMethod("getDesktop").invoke(null);
            desktop.getMethod("browse", java.net.URI.class).invoke(d, new java.net.URI(url));
        } catch (Throwable t) {
            try {
                org.lwjgl.Sys.openURL(url);
            } catch (Throwable ignored) {
                CelleActions.message("Kunne ikke åbne " + url);
            }
        }
    }
}
