package com.otto.cellescanner;

/** Puts the Studio in the main mod's window. Only used when the main mod is there and fits. */
final class StudioStart {

    private StudioStart() {
    }

    static void start() {
        Lang.also("/assets/freakythemestudio/en.txt");
        StudioAddon.open = GuiStudio::open;
    }
}
