package com.otto.cellescanner;

import net.minecraft.util.ChatComponentText;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The mod in English. Everything is written in Danish in the code, and is
 * looked up here at the moment it is shown, so the language can be changed
 * without restarting anything.
 *
 * en.txt has a line for each text, {@code Danish => English}, with {0}, {1} and
 * so on where a name or a number goes. Colour codes and a [name] at the start
 * are left out of both. What is not in the file is shown as it is: names of
 * players and celler go through here too.
 */
final class Lang {

    static final String FILE = "/assets/cellescanner/en.txt";
    private static final Pattern START = Pattern.compile("^(?:§.|\\[[^\\]]+\\] |\\s)+");
    private static final Pattern HOLE = Pattern.compile("\\{(\\d)\\}");
    private static final int REMEMBERED = 1024;

    /** A text with holes in it. */
    private static final class Form {
        Pattern shape;
        /** The longest piece between the holes: most texts can be ruled out on that alone. */
        String longest = "";
        int fixed;
        String english;
        final List<Integer> holes = new ArrayList<Integer>();
    }

    private static Map<String, String> whole;
    private static List<Form> forms;
    private static final Map<String, String> DONE = new LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > REMEMBERED;
        }
    };

    private Lang() {
    }

    private static final List<String> FILES = new ArrayList<String>(Collections.singletonList(FILE));

    /** One more file of the same kind, for the addon's own texts. */
    static synchronized void also(String file) {
        FILES.add(file);
        whole = null;
        DONE.clear();
    }

    static boolean english() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        return c != null && "en".equals(c.language) && !Edition.LITE;
    }

    /** The text in the language that is chosen. */
    static String t(String danish) {
        return danish == null || danish.isEmpty() || !english() ? danish : toEnglish(danish);
    }

    static ChatComponentText chat(String danish) {
        return new ChatComponentText(t(danish));
    }

    /** Whether a search for this should find the text, in either language. */
    static boolean has(String danish, String search) {
        return danish.toLowerCase().contains(search) || english() && t(danish).toLowerCase().contains(search);
    }

    static synchronized String toEnglish(String danish) {
        String known = DONE.get(danish);
        if (known == null) {
            if (whole == null) {
                load();
            }
            Matcher m = START.matcher(danish);
            int from = m.find() ? m.end() : 0, to = danish.length();
            while (to > from && danish.charAt(to - 1) == ' ') {
                to--;
            }
            String core = danish.substring(from, to), english = find(core);
            known = english == null ? danish : danish.substring(0, from) + english + danish.substring(to);
            DONE.put(danish, known);
        }
        return known;
    }

    /** Null when there is nothing for it. */
    static synchronized String find(String core) {
        if (whole == null) {
            load();
        }
        String exact = whole.get(core);
        if (exact != null || core.length() < 3) {
            return exact;
        }
        for (Form f : forms) {
            if (!core.contains(f.longest)) {
                continue;
            }
            Matcher m = f.shape.matcher(core);
            if (!m.matches()) {
                continue;
            }
            Matcher hole = HOLE.matcher(f.english);
            StringBuffer out = new StringBuffer();
            while (hole.find()) {
                String part = m.group(f.holes.indexOf(Integer.valueOf(hole.group(1))) + 1);
                hole.appendReplacement(out, Matcher.quoteReplacement(toEnglish(part)));
            }
            return hole.appendTail(out).toString();
        }
        return null;
    }

    private static void load() {
        whole = new HashMap<String, String>();
        forms = new ArrayList<Form>();
        for (String file : FILES) {
            read(file);
        }
        // The one that says the most first, so "{0} celler" does not take what "Sporer {0} celler" is for.
        Collections.sort(forms, new Comparator<Form>() {
            @Override
            public int compare(Form a, Form b) {
                return b.fixed - a.fixed;
            }
        });
    }

    private static void read(String file) {
        InputStream in = Lang.class.getResourceAsStream(file);
        if (in == null) {
            return;
        }
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            try {
                for (String line = r.readLine(); line != null; line = r.readLine()) {
                    int at = line.indexOf(" => ");
                    if (at > 0 && !line.startsWith("#")) {
                        add(line.substring(0, at), line.substring(at + 4));
                    }
                }
            } finally {
                r.close();
            }
        } catch (IOException e) {
            System.err.println("[CelleScanner] No English: " + e);
        }
    }

    private static void add(String danish, String english) {
        Matcher hole = HOLE.matcher(danish);
        Form f = new Form();
        StringBuilder shape = new StringBuilder();
        int from = 0;
        while (hole.find()) {
            piece(f, shape, danish.substring(from, hole.start()));
            shape.append("(.+?)");
            f.holes.add(Integer.valueOf(hole.group(1)));
            from = hole.end();
        }
        if (from == 0) {
            whole.put(danish, english);
            return;
        }
        piece(f, shape, danish.substring(from));
        f.shape = Pattern.compile(shape.toString(), Pattern.DOTALL);
        f.english = english;
        forms.add(f);
    }

    private static void piece(Form f, StringBuilder shape, String text) {
        shape.append(Pattern.quote(text));
        f.fixed += text.length();
        if (text.length() > f.longest.length()) {
            f.longest = text;
        }
    }
}
