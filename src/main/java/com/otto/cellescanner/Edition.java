package com.otto.cellescanner;

import java.io.InputStream;
import java.util.Properties;

/**
 * Which of the two editions this jar is.
 *
 * The full one is the hub with everything in it. Lite is the same code with
 * seven things switched on (the automation, and the celle scanner) behind one
 * small window, GuiLite. They are built from one set of sources on purpose:
 * a fix to Auto Mine is a fix to both, and there is no second copy to forget.
 *
 * The jar says which it is in edition.properties, written by the build
 * (./gradlew build -Pedition=lite). In the dev client the environment can
 * say otherwise (CELLE_EDITION=lite), so both can be run from one checkout.
 */
public final class Edition {

    public static final boolean LITE = read();

    private Edition() {
    }

    /** What the window calls itself. */
    public static String title() {
        return LITE ? "Freaky Addons Lite" : "Massiveo's Freaky Addons";
    }

    private static boolean read() {
        if (inDev()) {
            String env = System.getenv("CELLE_EDITION");
            if (env != null && !env.trim().isEmpty()) {
                return "lite".equalsIgnoreCase(env.trim());
            }
        }
        try {
            InputStream in = Edition.class.getResourceAsStream("/edition.properties");
            if (in == null) {
                return false;
            }
            try {
                Properties p = new Properties();
                p.load(in);
                return "lite".equalsIgnoreCase(p.getProperty("edition", "full").trim());
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return false; // a jar that cannot say is the full one, which is what it always was
        }
    }

    /** True in the dev client, where class names are not obfuscated. */
    private static boolean inDev() {
        try {
            Object dev = net.minecraft.launchwrapper.Launch.blackboard.get("fml.deobfuscatedEnvironment");
            return Boolean.TRUE.equals(dev);
        } catch (Throwable t) {
            return false;
        }
    }
}
