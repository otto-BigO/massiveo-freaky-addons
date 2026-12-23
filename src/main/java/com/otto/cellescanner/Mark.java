package com.otto.cellescanner;

import java.util.EnumSet;
import java.util.Set;

/** One thing that is drawn in the world: a route, a box, a line, a label. Its colour is a {@link ThemeKey}, how it is drawn is in {@link Marks}. */
enum Mark {
    ROUTE_WALK("route", Kind.ROUTE, ThemeKey.ROUTE),
    ROUTE_FOLLOW("route-follow", Kind.ROUTE, ThemeKey.ROUTE_FOLLOW),
    ROUTE_MINE("route-mine", Kind.ROUTE, ThemeKey.MINE_PATH),

    MINE_AREA("mine", Kind.BOX, ThemeKey.MINE_AREA),
    MINE_LAYER("mine-layer", Kind.BOX, ThemeKey.MINE_LAYER),
    MINE_GOAL("mine-goal", Kind.BOX, ThemeKey.MINE_GOAL),
    MINE_DIG("mine-dig", Kind.BOX, ThemeKey.MINE_DIG),
    MINE_IRON("mine-iron", Kind.BOX, ThemeKey.MINE_IRON),
    MINE_SHOP("mine-shop", Kind.BOX, ThemeKey.MINE_SHOP),
    MINE_BIN("mine-bin", Kind.BOX, ThemeKey.MINE_BIN),
    MINE_DROP("mine-drop", Kind.BOX, ThemeKey.MINE_DROP),
    MINE_GIVEN_UP("mine-given-up", Kind.BOX, ThemeKey.MINE_GIVEN_UP),

    FRIEND("friend", Kind.PLAYER, ThemeKey.ESP_FRIEND),
    STAFF("staff", Kind.PLAYER, ThemeKey.ESP_STAFF),
    OTHER("other", Kind.PLAYER, ThemeKey.ESP_OTHER),
    PLAYER_LINE("player-line", Kind.LINE, ThemeKey.ESP_LINE),
    PLAYER_ARROW("player-arrow", Kind.SIGN, ThemeKey.ESP_ARROW),
    NAME("name", Kind.SIGN, ThemeKey.NAME_TEXT),
    HEARTS("hearts", Kind.HEARTS, ThemeKey.HEART_NUMBER),

    MOBS("mobs", Kind.BOX, ThemeKey.ESP_MOB),
    ANIMALS("animals", Kind.BOX, ThemeKey.ESP_ANIMAL),
    ITEMS("items", Kind.BOX, ThemeKey.ESP_ITEM),

    BLOCKS("blocks", Kind.BOX, null),
    BLOCK_LINE("block-line", Kind.LINE, null),
    BLOCK_LABEL("block-label", Kind.SIGN, ThemeKey.BLOCK_LABEL),

    CELLE_FREE("celle-free", Kind.BOX, ThemeKey.CELLE_FREE),
    CELLE_SOLD("celle-sold", Kind.BOX, ThemeKey.CELLE_SOLD),
    CELLE_SOON("celle-soon", Kind.BOX, ThemeKey.CELLE_SOON),
    CELLE_FOUND("celle-found", Kind.BOX, ThemeKey.CELLE_FOUND),
    CELLE_PICKED("celle-picked", Kind.BOX, ThemeKey.CELLE_PICKED),
    CELLE_OWN("celle-own", Kind.SIGN, ThemeKey.CELLE_OWN),
    CELLE_LABEL("celle-label", Kind.SIGN, ThemeKey.CELLE_LABEL),

    LOGGER("logger", Kind.BOX, ThemeKey.LOGOUT),
    LOGGER_LABEL("logger-label", Kind.SIGN, ThemeKey.LOGOUT_LABEL),
    AIM_RING("aim-ring", Kind.RING, ThemeKey.AIM_RING),
    AIM_MARK("aim-mark", Kind.OUTLINE, ThemeKey.AIM_MARK),
    /** The game's own, round the block that is looked at. */
    AIMED_BLOCK("aimed-block", Kind.BOX, ThemeKey.AIMED_BLOCK),
    KILL("kill", Kind.KILL, null);

    /** What there is to change about something of this kind. */
    enum Kind {
        ROUTE(EnumSet.of(Marks.N.WIDTH, Marks.N.OPACITY, Marks.N.TYPE, Marks.N.PAINT, Marks.N.SPEED, Marks.N.HEIGHT, Marks.N.RANGE, Marks.N.WALLS)),
        BOX(EnumSet.of(Marks.N.WIDTH, Marks.N.OPACITY, Marks.N.FILL, Marks.N.TYPE, Marks.N.SHAPE, Marks.N.PAINT, Marks.N.SPEED, Marks.N.WALLS)),
        /** Its shape is a setting of the ESP, and a figure has one colour all over. */
        PLAYER(EnumSet.of(Marks.N.WIDTH, Marks.N.OPACITY, Marks.N.FILL, Marks.N.TYPE, Marks.N.PAINT, Marks.N.SPEED, Marks.N.WALLS)),
        LINE(EnumSet.of(Marks.N.WIDTH, Marks.N.OPACITY, Marks.N.TYPE, Marks.N.PAINT, Marks.N.SPEED)),
        RING(EnumSet.of(Marks.N.WIDTH, Marks.N.OPACITY, Marks.N.TYPE, Marks.N.PAINT, Marks.N.SPEED, Marks.N.WALLS)),
        OUTLINE(EnumSet.of(Marks.N.WIDTH, Marks.N.OPACITY)),
        SIGN(EnumSet.of(Marks.N.WIDTH, Marks.N.OPACITY)),
        HEARTS(EnumSet.of(Marks.N.WIDTH)),
        KILL(EnumSet.of(Marks.N.WIDTH, Marks.N.AMOUNT, Marks.N.SPEED, Marks.N.GRAVITY));

        final Set<Marks.N> has;

        Kind(Set<Marks.N> has) {
            this.has = has;
        }
    }

    final String id;
    final Kind kind;
    /** Null when it has a colour for each thing it is put on. */
    final ThemeKey key;

    Mark(String id, Kind kind, ThemeKey key) {
        this.id = id;
        this.kind = kind;
        this.key = key;
    }

    boolean has(Marks.N n) {
        return kind.has.contains(n) && !(this == CELLE_OWN && n == Marks.N.OPACITY); // that one has no plate
    }

    boolean has(Marks.C c) {
        return c == Marks.C.SECOND ? has(Marks.N.PAINT) : kind == Kind.ROUTE;
    }

    boolean has(Marks.Slot s) {
        return kind == Kind.HEARTS || s == Marks.Slot.PICTURE && (kind == Kind.ROUTE || kind == Kind.KILL || kind == Kind.OUTLINE);
    }

    /** How many there are to choose from in the types: a box has no way it goes. */
    int types() {
        return kind == Kind.ROUTE ? Marks.TYPES : 3;
    }

    int paints() {
        return kind == Kind.PLAYER ? Marks.FLOW - 1 : Marks.PAINTS;
    }

    /** What it is when nobody has changed it. */
    int plain(Marks.N n) {
        switch (n) {
            case WALLS: return kind == Kind.ROUTE && this != ROUTE_MINE ? Marks.FAINT : kind == Kind.RING || this == AIMED_BLOCK ? Marks.SEEN : Marks.THROUGH;
            case SHAPE: return this == MINE_AREA ? Marks.BOTH : this == MINE_LAYER ? Marks.FLAT : this == MINE_IRON ? Marks.TOP
                    : this == MINE_SHOP || this == MINE_BIN || this == MINE_DROP ? Marks.CORNERS : Marks.FULL;
            case FILL: return this == BLOCKS ? 24 : this == LOGGER ? 16 : this == MINE_GOAL ? 12 : this == MINE_DIG ? 17 : 0;
            default: return n.plain;
        }
    }
}
