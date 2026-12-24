package com.otto.cellescanner;

/** Something parts are put on. The names are what a text on it can be written with, as {name}; {kl} works on all. */
enum Surface {
    SCREEN("screen", 0, 0),
    /** Nothing can be put on it. It is made of a {@link Sky}. */
    SKY("sky", 0, 0),
    /** The same. It is made of {@link Marks}. */
    WORLD("world", 0, 0),
    /** These four too. They are made of a {@link Game}. */
    BLOCKS("blocks", 0, 0),
    PLAYING("playing", 0, 0),
    WORN("worn", 0, 0),
    HAND("hand", 0, 0),
    /** And these, of a {@link Feel}. */
    FONT("font", 0, 0),
    SOUNDS("sounds", 0, 0),
    MOVES("moves", 0, 0),
    FALLS("falls", 0, 0),
    WINDOW("window", 0, 0),
    HEAD("head", 0, 0),
    LIST_ROW("listrow", 0, 0, "navn"),
    PAGE("page", 0, 0, "navn", "status"),
    ROW("row", 0, 0, "navn"),
    CARD("card", 10, 10, "titel", "antal"),
    BUBBLE("bubble", 8, 4, "titel"),
    BOT("bot", 8, 3, "navn", "tid", "status"),
    GUIDE("guide", 8, 3, "trin", "besked", "taster"),
    CELLE("celle", 10, 11, "titel", "overskrift"),
    ARMOR("armor", 0, 0, "tilbage", "max", "procent"),
    ITEMS("items", 4, 4),
    PVP("pvp", 3, 4, "titel", "timer"),
    DEBUG("debug", 6, 5, "titel", "fps", "hukommelse", "ting");

    /** Whether parts can be put on it at all. */
    boolean holds() {
        return ordinal() < SKY.ordinal() || ordinal() > FALLS.ordinal();
    }

    final String id;
    /** The room to the right of and under what is on it, when it is as large as that. */
    final int right, under;
    final String[] names;

    Surface(String id, int right, int under, String... names) {
        this.id = id;
        this.right = right;
        this.under = under;
        this.names = names;
    }
}
