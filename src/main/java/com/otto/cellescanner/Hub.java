package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * What the window can show: features in four groups, each with a switch and
 * some pages of settings. HubList fills it in and HubUi draws it, and neither
 * has to know the other, so a new feature is one entry in HubList.
 */
final class Hub {

    static final String[] GROUPS = {"Automatik", "Celler", "Spillere", "Skærm", "Opsætning"};
    /** The last group is the gear in the corner, not a word at the top. */
    static final int GEAR = GROUPS.length - 1;

    private Hub() {
    }

    /** One line on a page. */
    abstract static class Row {
        final String label;
        /** Said at the bottom while the mouse is on the line, where the label does not say it all. */
        String hint = "";
        BooleanSupplier when = () -> true;

        Row(String label) {
            this.label = label;
        }

        Row hint(String text) {
            this.hint = text;
            return this;
        }

        /** Only there while this is so. */
        Row when(BooleanSupplier shown) {
            this.when = shown;
            return this;
        }
    }

    /** On or off. */
    static final class Toggle extends Row {
        final BooleanSupplier on;
        final Runnable flip;

        Toggle(String label, BooleanSupplier on, Runnable flip) {
            super(label);
            this.on = on;
            this.flip = flip;
        }
    }

    /** A value with an arrow on each side. */
    static final class Choice extends Row {
        final Supplier<String> value;
        final IntConsumer move;
        /** The colour that is chosen, when it is a colour. Below 0 for none in particular. */
        java.util.function.IntSupplier swatch;
        /** The value is something the player wrote, and not a word of the window's. */
        boolean own;

        Choice(String label, Supplier<String> value, IntConsumer move) {
            super(label);
            this.value = value;
            this.move = move;
        }
    }

    /** A button. {@code closes}: the window goes away first, because the next thing happens in the world. */
    static final class Button extends Row {
        final Supplier<String> text;
        final Runnable press;
        final boolean closes;

        /** An X beside the button that takes the choice away again, or null. */
        Runnable clear;
        BooleanSupplier canClear = () -> false;

        Button(String label, Supplier<String> text, Runnable press, boolean closes) {
            super(label);
            this.text = text;
            this.press = press;
            this.closes = closes;
        }

        Button clearable(BooleanSupplier can, Runnable clear) {
            this.canClear = can;
            this.clear = clear;
            return this;
        }
    }

    /** Something to write. With a verb it is a box that is emptied when you press Enter; without, it is a value. */
    static final class Field extends Row {
        final Supplier<String> value;
        final Consumer<String> enter;
        final int max;

        Field(String label, int max, Supplier<String> value, Consumer<String> enter) {
            super(label);
            this.max = max;
            this.value = value;
            this.enter = enter;
        }
    }

    /** A line for each thing in a list, and what clicking one does to it. */
    static final class Items extends Row {
        final Supplier<List<String>> items;
        final Function<String, String> note;
        final String verb;
        final Consumer<String> click;

        Items(String whenEmpty, Supplier<List<String>> items, Function<String, String> note, String verb,
              Consumer<String> click) {
            super(whenEmpty);
            this.items = items;
            this.note = note;
            this.verb = verb;
            this.click = click;
        }
    }

    /** Something to read. */
    static final class Note extends Row {
        final Supplier<String> text;

        Note(Supplier<String> text) {
            super("");
            this.text = text;
        }
    }

    /** What the colours in the world stand for. The first colour is the edge round the others. */
    static final class Colours extends Row {
        final String[] words;
        final Supplier<int[]> colours;

        Colours(String[] words, Supplier<int[]> colours) {
            super("");
            this.words = words;
            this.colours = colours;
        }
    }

    /** A theme, as the window would look with it, and some lines about it beside that. */
    static final class Look extends Row {
        final Supplier<Theme> theme;
        final Supplier<List<String>> lines;

        Look(Supplier<Theme> theme, Supplier<List<String>> lines) {
            super("");
            this.theme = theme;
            this.lines = lines;
        }
    }

    static final class Tab {
        final String name;
        final List<Row> rows = new ArrayList<Row>();

        Tab(String name) {
            this.name = name;
        }
    }

    static final class Entry {
        final String name;
        final int group;
        /** Null for something that is not on or off, but only opened. */
        final Toggle power;
        final List<Tab> tabs = new ArrayList<Tab>();
        /** Said where the settings would be, for something that has none. */
        String about = "";
        Supplier<String> status;
        Supplier<Float> progress;
        /** Other words to find it by. */
        String also = "";

        Entry(int group, String name, BooleanSupplier on, Runnable flip) {
            this.group = group;
            this.name = name;
            this.power = on == null ? null : new Toggle(name, on, flip);
        }

        Entry about(String text) {
            this.about = text;
            return this;
        }

        Entry also(String words) {
            this.also = words;
            return this;
        }

        Entry status(Supplier<String> text) {
            this.status = text;
            return this;
        }

        Entry progress(Supplier<Float> part) {
            this.progress = part;
            return this;
        }

        Entry tab(String title) {
            tabs.add(new Tab(title));
            return this;
        }

        Entry with(Row row) {
            if (tabs.isEmpty()) {
                tabs.add(new Tab(""));
            }
            tabs.get(tabs.size() - 1).rows.add(row);
            return this;
        }

        /** Whether a search for this should find it: by its name, or by something on one of its pages. */
        boolean matches(String search) {
            String s = search.trim().toLowerCase();
            if (Lang.has(name, s) || also.toLowerCase().contains(s)) {
                return true;
            }
            for (Tab t : tabs) {
                if (Lang.has(t.name, s)) {
                    return true;
                }
                for (Row r : t.rows) {
                    if (!(r instanceof Items) && Lang.has(r.label, s)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }
}
