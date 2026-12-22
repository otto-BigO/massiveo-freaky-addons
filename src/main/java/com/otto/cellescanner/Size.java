package com.otto.cellescanner;

/** The measurements that are not the place of one part: how high a row is, how wide the window. */
enum Size {
    WINDOW_W("window.w", 400, HubUi.MIN_W, 520),
    WINDOW_H("window.h", 228, HubUi.MIN_H, 360),
    HEAD_GAP("head.gap", 14, 4, 40),
    LIST_ROW("list.row", 18, 14, 40),
    /** A list wider than two of these is set in columns. */
    LIST_COLUMN("list.column", 100, 80, 200),
    PAGE_HEAD("page.head", 25, 0, 80),
    PAGE_FOOT("page.foot", 15, 1, 60),
    ROW("row.h", 18, 16, 40),
    ITEM("item.h", 14, 11, 30),
    CARD_ROW("card.row", 12, 10, 24),
    BUBBLE_TEXT("bubble.text", 176, 80, 320),
    BUBBLE_MIN("bubble.min", 96, 40, 320),
    BUBBLE_LINE("bubble.line", 10, 8, 24),
    BUBBLE_GAP("bubble.gap", 4, 0, 30),
    BOT_ROW("bot.row", 21, 8, 60),
    BOT_GAP("bot.gap", 3, 0, 30),
    GUIDE_W("guide.w", 166, 60, 400),
    GUIDE_H("guide.h", 46, 20, 120),
    CELLE_W("celle.w", 98, 40, 300),
    CELLE_LINE("celle.line", 11, 8, 24),
    ARMOR_W("armor.w", 70, 16, 200),
    ARMOR_ROW("armor.row", 20, 10, 60),
    ITEMS_LINE("items.line", 10, 8, 24),
    PVP_LINE("pvp.line", 10, 8, 24),
    DEBUG_W("debug.w", 175, 60, 300);

    final String id;
    final int standard, min, max;

    Size(String id, int standard, int min, int max) {
        this.id = id;
        this.standard = standard;
        this.min = min;
        this.max = max;
    }

    int get() {
        return Layout.live.sizes[ordinal()];
    }

    static Size byId(String id) {
        for (Size s : values()) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return null;
    }
}
