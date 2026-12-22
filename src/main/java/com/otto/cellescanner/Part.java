package com.otto.cellescanner;

import static com.otto.cellescanner.Place.Edge.BOTTOM;
import static com.otto.cellescanner.Place.Edge.TOP;
import static com.otto.cellescanner.Place.Side.FILL;
import static com.otto.cellescanner.Place.Side.LEFT;
import static com.otto.cellescanner.Place.Side.MIDDLE;
import static com.otto.cellescanner.Place.Side.RIGHT;

/**
 * Every part of the mod that can be moved, and where it is in the standard
 * look. The drawing code, the theme file, the Studio and the tests all read
 * this one list, as they do ThemeKey for the colours.
 */
enum Part {

    // Where the boxes that are not dragged sit on the screen.
    BUBBLES(Surface.SCREEN, "bubbles", Kind.AREA, at(RIGHT, 8, BOTTOM, 8, 0, 0)),
    GUIDE(Surface.SCREEN, "guide", Kind.AREA, at(MIDDLE, 0, TOP, 8, 0, 0)),

    WINDOW_CARD(Surface.WINDOW, "back", Kind.BOX, all(0, 0, 0, 0)),
    WINDOW_EDGE(Surface.WINDOW, "edge", Kind.BOX, all(0, 0, 0, 0)),
    HEAD(Surface.WINDOW, "head", Kind.CONTROL, at(FILL, 0, TOP, 0, 0, 24)),
    HEAD_LINE(Surface.WINDOW, "head.line", Kind.BOX, at(FILL, 1, TOP, 24, 1, 1)),
    LIST_LINE(Surface.WINDOW, "list.line", Kind.BOX, new Place(LEFT, 112, Place.Edge.FILL, 25, 1, 1)),
    LIST(Surface.WINDOW, "list", Kind.REGION, new Place(LEFT, 0, Place.Edge.FILL, 25, 112, 1)),
    PAGE(Surface.WINDOW, "page", Kind.REGION, all(123, 25, 10, 1)),

    HEAD_TABS(Surface.HEAD, "groups", Kind.CONTROL, at(LEFT, 10, TOP, 8, 0, 0)),
    HEAD_GEAR(Surface.HEAD, "gear", Kind.CONTROL, at(RIGHT, 28, TOP, 8, 9, 9)),
    HEAD_GITHUB(Surface.HEAD, "github", Kind.ICON, at(RIGHT, 11, TOP, 7, 11, 11)),
    HEAD_SEARCH(Surface.HEAD, "search", Kind.CONTROL, at(RIGHT, 46, TOP, 5, 94, 14)),

    LIST_ICON(Surface.LIST_ROW, "icon", Kind.ICON, at(LEFT, 5, TOP, 3, 12, 12).hidden()),
    LIST_NAME(Surface.LIST_ROW, "name", Kind.TEXT, at(FILL, 6, TOP, 5, 24, 0)),
    LIST_SWITCH(Surface.LIST_ROW, "switch", Kind.CONTROL, at(RIGHT, 5, TOP, 4, 16, 9)),

    PAGE_ICON(Surface.PAGE, "icon", Kind.ICON, at(LEFT, 0, TOP, 6, 12, 12).hidden()),
    PAGE_TITLE(Surface.PAGE, "title", Kind.TEXT, at(LEFT, 0, TOP, 9, 0, 0)),
    PAGE_SWITCH(Surface.PAGE, "switch", Kind.CONTROL, at(RIGHT, 0, TOP, 7, 24, 12)),
    PAGE_STATE(Surface.PAGE, "state", Kind.TEXT, at(RIGHT, 30, TOP, 9, 0, 0)),
    PAGE_STATUS(Surface.PAGE, "status", Kind.TEXT, at(FILL, 0, TOP, 0, 0, 0)),
    PAGE_PROGRESS(Surface.PAGE, "progress", Kind.AREA, at(FILL, 0, TOP, 0, 0, 2)),
    PAGE_TABS(Surface.PAGE, "tabs", Kind.CONTROL, at(LEFT, 0, TOP, 1, 0, 0)),
    PAGE_HINT(Surface.PAGE, "hint", Kind.TEXT, at(FILL, 0, BOTTOM, 4, 0, 0)),

    ROW_NAME(Surface.ROW, "name", Kind.TEXT, at(LEFT, 0, TOP, 5, 0, 0)),
    ROW_LINE(Surface.ROW, "line", Kind.BOX, at(FILL, 0, BOTTOM, 0, 0, 1)),
    ROW_SWITCH(Surface.ROW, "switch", Kind.CONTROL, at(RIGHT, 0, TOP, 3, 20, 11)),
    ROW_CHOICE(Surface.ROW, "choice", Kind.CONTROL, at(RIGHT, 0, TOP, 1, 96, 15)),
    ROW_BUTTON(Surface.ROW, "button", Kind.CONTROL, at(RIGHT, 0, TOP, 1, 0, 15)),
    ROW_FIELD(Surface.ROW, "field", Kind.CONTROL, at(RIGHT, 0, TOP, 2, 130, 14)),

    CARD_CARD(Surface.CARD, "back", Kind.BOX, all(0, 0, 0, 0)),
    CARD_EDGE(Surface.CARD, "edge", Kind.BOX, all(0, 0, 0, 0)),
    CARD_TITLE(Surface.CARD, "title", Kind.TEXT, at(LEFT, 8, TOP, 8, 0, 0)),
    CARD_COUNT(Surface.CARD, "count", Kind.TEXT, at(RIGHT, 8, TOP, 8, 0, 0)),
    CARD_LINE(Surface.CARD, "line", Kind.BOX, at(FILL, 1, TOP, 20, 1, 1)),
    CARD_LIST(Surface.CARD, "list", Kind.AREA, all(1, 21, 1, 1)),

    BUBBLE_CARD(Surface.BUBBLE, "back", Kind.BOX, all(0, 0, 0, 0)),
    BUBBLE_STRIPE(Surface.BUBBLE, "stripe", Kind.BOX, new Place(LEFT, 0, Place.Edge.FILL, 4, 2, 4)),
    BUBBLE_FIGURE(Surface.BUBBLE, "figure", Kind.ICON, new Place(LEFT, 5, Place.Edge.MIDDLE, 0, 34, 58)),
    BUBBLE_ICON(Surface.BUBBLE, "icon", Kind.ICON, at(LEFT, 8, TOP, 2, 12, 12).hidden()),
    BUBBLE_TITLE(Surface.BUBBLE, "title", Kind.TEXT, at(LEFT, 8, TOP, 5, 0, 0)),
    BUBBLE_TEXT(Surface.BUBBLE, "text", Kind.AREA, at(LEFT, 8, TOP, 16, 0, 0)),

    BOT_STRIPE(Surface.BOT, "stripe", Kind.BOX, at(LEFT, 0, TOP, 0, 2, 18)),
    BOT_ICON(Surface.BOT, "icon", Kind.ICON, at(LEFT, 8, TOP, 3, 12, 12).hidden()),
    BOT_NAME(Surface.BOT, "name", Kind.TEXT, at(LEFT, 8, TOP, 0, 0, 0)),
    BOT_TIME(Surface.BOT, "time", Kind.TEXT, at(RIGHT, 8, TOP, 0, 0, 0)),
    BOT_STATUS(Surface.BOT, "status", Kind.TEXT, at(LEFT, 8, TOP, 10, 0, 0)),

    GUIDE_CARD(Surface.GUIDE, "back", Kind.BOX, all(0, 0, 0, 0)),
    GUIDE_STEP(Surface.GUIDE, "step", Kind.TEXT, at(LEFT, 8, TOP, 6, 0, 0)),
    GUIDE_TELL(Surface.GUIDE, "tell", Kind.TEXT, at(LEFT, 8, TOP, 18, 0, 0)),
    GUIDE_KEYS(Surface.GUIDE, "keys", Kind.TEXT, at(LEFT, 8, TOP, 29, 0, 0)),
    GUIDE_BAR(Surface.GUIDE, "bar", Kind.AREA, at(FILL, 8, TOP, 41, 8, 2)),

    CELLE_CARD(Surface.CELLE, "back", Kind.BOX, all(0, 0, 0, 0)),
    CELLE_TITLE(Surface.CELLE, "title", Kind.TEXT, at(LEFT, 4, TOP, 4, 0, 0).shadow()),
    CELLE_HEADING(Surface.CELLE, "heading", Kind.TEXT, at(LEFT, 4, TOP, 17, 0, 0).shadow()),
    CELLE_LIST(Surface.CELLE, "list", Kind.AREA, at(LEFT, 4, TOP, 28, 0, 0)),

    ARMOR_ICON(Surface.ARMOR, "icon", Kind.ICON, at(LEFT, 0, TOP, 0, 16, 16)),
    ARMOR_TEXT(Surface.ARMOR, "text", Kind.TEXT, at(LEFT, 20, TOP, 4, 0, 0).shadow()),

    ITEMS_CARD(Surface.ITEMS, "back", Kind.BOX, all(0, 0, 0, 0)),
    ITEMS_LIST(Surface.ITEMS, "list", Kind.AREA, at(LEFT, 4, TOP, 3, 0, 0)),

    PVP_CARD(Surface.PVP, "back", Kind.BOX, all(0, 0, 0, 0)),
    PVP_TITLE(Surface.PVP, "title", Kind.TEXT, at(LEFT, 3, TOP, 3, 0, 0).shadow()),
    PVP_TIMER(Surface.PVP, "timer", Kind.TEXT, at(LEFT, 3, TOP, 13, 0, 0).shadow()),
    PVP_LIST(Surface.PVP, "list", Kind.AREA, at(LEFT, 3, TOP, 23, 0, 0)),

    DEBUG_CARD(Surface.DEBUG, "back", Kind.BOX, all(0, 0, 0, 0)),
    DEBUG_TITLE(Surface.DEBUG, "title", Kind.TEXT, at(LEFT, 6, TOP, 5, 0, 0).shadow()),
    DEBUG_FPS(Surface.DEBUG, "fps", Kind.TEXT, at(LEFT, 6, TOP, 17, 0, 0).shadow()),
    DEBUG_MEMORY(Surface.DEBUG, "memory", Kind.TEXT, at(LEFT, 6, TOP, 28, 0, 0).shadow()),
    DEBUG_THINGS(Surface.DEBUG, "things", Kind.TEXT, at(LEFT, 6, TOP, 39, 0, 0).shadow());

    enum Kind {
        /** One line of writing. */
        TEXT(1),
        /** A filled shape. */
        BOX(1),
        ICON(4),
        /** A photo of somebody's own. */
        PICTURE(4),
        /** Lines or boxes the mod puts in by itself. */
        AREA(1),
        /** The same, and it needs room to be of use. It cannot be hidden. */
        REGION(60),
        /** Something to press. It can be moved but not hidden. */
        CONTROL(6);

        /** Never smaller than this. */
        final int least;

        Kind(int least) {
            this.least = least;
        }

        boolean canHide() {
            return this != REGION && this != CONTROL;
        }
    }

    final Surface surface;
    /** What it is called in a theme file. Never changed once it has been released. */
    final String id;
    final Kind kind;
    private final Place standard;

    Part(Surface surface, String id, Kind kind, Place standard) {
        this.surface = surface;
        this.id = surface.id + "." + id;
        this.kind = kind;
        this.standard = standard;
    }

    private static Place at(Place.Side side, int x, Place.Edge edge, int y, int w, int h) {
        return new Place(side, x, edge, y, w, h);
    }

    /** From edge to edge both ways, with this much room round it. */
    private static Place all(int left, int top, int right, int bottom) {
        return new Place(FILL, left, Place.Edge.FILL, top, right, bottom);
    }

    Place standard() {
        return standard.copy();
    }

    /** In the theme that is in use. Not to be changed: that is done on the theme's own Layout. */
    Place place() {
        return Layout.live.places[ordinal()];
    }

    Box on(Box surface, int w, int h) {
        return place().on(surface, w, h, kind.least);
    }

    /** Whether a picture can fill it: what is behind everything else on its surface. */
    boolean canCover() {
        return id.endsWith(".back");
    }

    static Part byId(String id) {
        for (Part p : values()) {
            if (p.id.equals(id)) {
                return p;
            }
        }
        return null;
    }
}
