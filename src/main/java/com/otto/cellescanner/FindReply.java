package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The server's answer to "/ce find &lt;player&gt;", a line at a time:
 *
 *     [FVcells] Celler spilleren har add til
 *     ------------={ B364 }=------------
 *     Lokation: Hvid cellegang
 *     Ejer: somebody
 *
 * or "[FVcells] Spilleren har ikke add i nogle celler". Only these lines are
 * taken: somebody selling "apre396" in the chat is not a celle.
 */
final class FindReply {

    private static final Pattern HEADER = Pattern.compile("=\\{\\s*([A-Za-z]{1,6}[0-9]{1,6})\\s*\\}=");
    private static final int LISTED = 4;

    static final class Found {
        String id = "", gang = "", owner = "";
    }

    final List<Found> found = new ArrayList<Found>();
    /** It has begun to answer. */
    boolean started;
    /** It said something else than a list. */
    String other;

    /** Whether the line is part of the answer. */
    boolean line(String text) {
        String s = text.trim(), low = s.toLowerCase(Locale.ROOT);
        if (low.startsWith("[fvcells]")) {
            if (started) {
                return false;
            }
            started = true;
            if (!low.contains("har add til") && !low.contains("har ikke add")) {
                other = s.substring(9).trim();
            }
            return true;
        }
        if (!started || other != null) {
            return false;
        }
        Matcher h = HEADER.matcher(s);
        if (h.find()) {
            Found f = new Found();
            f.id = h.group(1).toUpperCase(Locale.ROOT);
            found.add(f);
            return true;
        }
        boolean gang = low.startsWith("lokation:"), owner = low.startsWith("ejer:");
        if (gang || owner) {
            if (!found.isEmpty()) {
                String value = s.substring(s.indexOf(':') + 1).trim();
                if (gang) {
                    found.get(found.size() - 1).gang = value;
                } else {
                    found.get(found.size() - 1).owner = value;
                }
            }
            return true;
        }
        return low.startsWith("blok:") || low.startsWith("tid:") || low.startsWith("medlemmer:");
    }

    /** All of it in one bubble. Danish: each line is translated on its own. */
    /** Every celle, with who owns it and the corridor: what the bubble shows when clicked open. */
    String[] allLines(String name) {
        if (!started || other != null || found.isEmpty()) {
            return lines(name);
        }
        List<String> out = new ArrayList<String>();
        out.add(name + " har add til " + (found.size() == 1 ? "1 celle:" : found.size() + " celler:"));
        for (Found f : found) {
            String line = f.owner.isEmpty() ? f.id : f.id + " hos " + f.owner;
            if (!f.gang.isEmpty()) {
                line += " (" + f.gang + ")";
            }
            out.add(line);
        }
        return out.toArray(new String[0]);
    }

    String[] lines(String name) {
        List<String> out = new ArrayList<String>();
        if (!started) {
            out.add("Serveren svarede ikke om " + name + ".");
        } else if (other != null) {
            out.add(other);
        } else if (found.isEmpty()) {
            out.add(name + " har ikke add til nogen celler.");
        } else {
            out.add(name + " har add til " + (found.size() == 1 ? "1 celle:" : found.size() + " celler:"));
            for (int i = 0; i < found.size() && i < LISTED; i++) {
                Found f = found.get(i);
                out.add(f.owner.isEmpty() ? f.id : f.id + " hos " + f.owner);
            }
            if (found.size() > LISTED) {
                out.add("og " + (found.size() - LISTED) + " mere.");
            }
        }
        return out.toArray(new String[0]);
    }
}
