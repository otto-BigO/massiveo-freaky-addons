package com.otto.cellescanner;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;

/**
 * A written record of what Player Logger decided and why.
 *
 * Logouts happen on a live server, in front of the person testing, and never
 * while a debugger is attached. Three attempts at this feature were reasoned out
 * from reading the code and all three were wrong somewhere, so this writes down
 * what the client actually saw at each decision: how far away the player was,
 * whether they counted as real, whether the tab list still had them.
 *
 * One line of JSON per event, in the same config folder as the timing log.
 */
public final class LoggerDebug {

    private static final String FILE_NAME = "cellescanner_logger_debug.jsonl";
    private static final int MAX_LINES = 2000;

    private static File file;
    private static int written = 0;

    private LoggerDebug() {
    }

    public static void init(File configDir) {
        if (configDir != null) {
            file = new File(configDir, FILE_NAME);
        }
    }

    /** A decision about one player, with the numbers behind it. */
    public static synchronized void log(String stage, String name,
                                        double x, double y, double z, String detail) {
        if (file == null || written >= MAX_LINES) {
            return;
        }
        PrintWriter writer = null;
        try {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            writer = new PrintWriter(new FileWriter(file, true));
            writer.println("{\"t\":" + System.currentTimeMillis()
                    + ",\"stage\":\"" + esc(stage) + "\""
                    + ",\"name\":\"" + esc(name) + "\""
                    + ",\"x\":" + round(x) + ",\"y\":" + round(y) + ",\"z\":" + round(z)
                    + ",\"detail\":\"" + esc(detail) + "\"}");
            written++;
        } catch (Exception ignored) {
            // A diagnostic that breaks the feature it is diagnosing is worse
            // than no diagnostic.
        } finally {
            if (writer != null) {
                writer.close();
            }
        }
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
