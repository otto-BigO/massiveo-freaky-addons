package com.otto.cellescanner;

import java.util.HashMap;
import java.util.Map;

/**
 * Everything a theme can change, with what it is when nobody has changed it.
 * This is the only list: the drawing code reads it, the theme file is written
 * from it, and the tests go through it.
 *
 * The id is what stands in a theme file. It must never change, or themes people
 * have saved lose that colour.
 */
enum ThemeKey {

    // The window
    ACCENT("accent", Kind.SOLID, 0x7F9CC0),
    WINDOW("window.background", Kind.RGB, 0x14161B),
    OPACITY("window.opacity", Kind.PERCENT, 80),
    LINE("window.line", Kind.RGB, 0x343945),
    SHADE("window.shade", Kind.ARGB, 0x66000000),
    TEXT("text.main", Kind.SOLID, 0xF6F7FA),
    TEXT_DIM("text.dim", Kind.SOLID, 0xBAC0CC),
    TEXT_FAINT("text.faint", Kind.SOLID, 0x979EAC),
    TEXT_LIST("text.list", Kind.SOLID, 0xC9CDD7),
    TEXT_ITEM("text.item", Kind.SOLID, 0xDDE0E7),
    WARN("warning", Kind.SOLID, 0xC97B72),
    BUTTON("button.normal", Kind.SOLID, 0x2A2E38),
    BUTTON_HOVER("button.hover", Kind.SOLID, 0x383D4A),
    BUTTON_OFF("button.disabled", Kind.SOLID, 0x1A1C22),
    BUTTON_PRESS("button.pressed", Kind.SOLID, 0x565D6E),
    SWITCH_OFF("switch.off", Kind.SOLID, 0x363B47),
    SWITCH_DOT("switch.dot", Kind.SOLID, 0x8E94A2),
    SWITCH_DOT_ON("switch.dot-on", Kind.SOLID, 0xF2F3F6),
    FIELD("field.background", Kind.SOLID, 0x0E1014),
    FIELD_EDGE("field.edge", Kind.SOLID, 0x5A6070),
    GROUP_DOT("group.dot", Kind.SOLID, 0x6B7385),
    ICON("icon.normal", Kind.SOLID, 0xB0B0B8),
    ICON_HOVER("icon.hover", Kind.SOLID, 0xFFFFFF),
    ICON_HOLE("icon.hole", Kind.SOLID, 0x15151A),
    SCROLL("scrollbar", Kind.SOLID, 0x4A505E),
    SWATCH("swatch.background", Kind.RGB, 0x16151C),
    RISK_SHADE("risk.shade", Kind.ARGB, 0xB0000000),

    // The other screens
    CARD_TEXT("card.text", Kind.RGB, 0xFFFFFF),
    CARD_ITEM("card.item", Kind.RGB, 0xD0D0D0),
    CARD_DIM("card.dim", Kind.RGB, 0xAAAAAA),
    CARD_NOTE("card.note", Kind.RGB, 0x888888),
    CARD_SLOT("card.slot", Kind.RGB, 0x777777),
    CARD_FAINT("card.faint", Kind.RGB, 0x555555),
    CARD_HEAD("card.head", Kind.RGB, 0x4BE08C),
    CARD_UNKNOWN("card.unknown", Kind.RGB, 0xFF8888),
    CARD_DONE("card.done", Kind.RGB, 0x88FF88),
    MODEL("card.model", Kind.ARGB, 0x33000000),
    SLOT("slot.hover", Kind.RGB, 0xFFFFFF),
    SLOT_BACK("slot.background", Kind.ARGB, 0x55000000),
    REPLY_SHADE("reply.shade", Kind.ARGB, 0x55000000),
    REPLY_FIELD("reply.field", Kind.ARGB, 0x66000000),
    GUIDE("guide.line", Kind.RGB, 0xFFFFFF),
    GUIDE_LABEL("guide.label", Kind.ARGB, 0xE0101216),
    STEP("guide.step", Kind.ARGB, 0x40FFFFFF),

    // The boxes on the screen
    HUD_TEXT("hud.text", Kind.RGB, 0xFFFFFF),
    HUD_DIM("hud.dim", Kind.RGB, 0xAAAAAA),
    HUD_FAINT("hud.faint", Kind.RGB, 0x555555),
    HUD_ALARM("hud.alarm", Kind.RGB, 0xFF5555),
    ARMOR_OK("armor.ok", Kind.RGB, 0xE4E6EB),
    ARMOR_LOW("armor.low", Kind.RGB, 0xD9B36C),
    ARMOR_WARN("armor.warning", Kind.RGB, "WARN"),
    ITEM_BEST("items.best", Kind.RGB, 0xD9B36C),
    ITEM_RARE("items.rare", Kind.RGB, 0x8FB2D9),
    ITEM_GOOD("items.good", Kind.RGB, 0xC4C8D2),
    ITEM_PLAIN("items.plain", Kind.RGB, 0x9096A3),
    ITEM_LOST("items.lost", Kind.RGB, "WARN"),
    HEART_NUMBER("hearts.number", Kind.SOLID, 0xFFFFFF),

    // Players and the rest, through walls
    ESP_FRIEND("esp.friend", Kind.RGB, 0x00A2FF),
    ESP_STAFF("esp.staff", Kind.RGB, 0x00FF88),
    ESP_OTHER("esp.other", Kind.RGB, 0xFF3366),
    /** -1 is the colour of the player. */
    ESP_GLOW("esp.glow", Kind.MAYBE, -1),
    ESP_HIT("esp.hit", Kind.RGB, 0xFF2A2A),
    /** The next three are as the player when they have none of their own. */
    ESP_FILL("esp.fill", Kind.MAYBE, -1),
    ESP_LINE("esp.line", Kind.MAYBE, -1),
    ESP_ARROW("esp.arrow", Kind.MAYBE, -1),
    ESP_EDGE("esp.edge", Kind.RGB, 0x000000),
    ESP_DISTANCE("esp.distance", Kind.RGB, 0xE6E6F0),
    HEALTH_HIGH("esp.health-high", Kind.RGB, 0x55DD55),
    HEALTH_HALF("esp.health-half", Kind.RGB, 0xFFB02E),
    HEALTH_LOW("esp.health-low", Kind.RGB, 0xF04040),
    ESP_MOB("esp.mob", Kind.RGB, 0xFF9A3D),
    ESP_ANIMAL("esp.animal", Kind.RGB, 0x4DFF88),
    ESP_ITEM("esp.item", Kind.RGB, 0x4DD8FF),
    LOGOUT("logger.marker", Kind.RGB, 0xFFFFFF),
    LOGOUT_LABEL("logger.label", Kind.ARGB, 0x88000000),
    NAME_TEXT("name.text", Kind.RGB, 0xFFFFFF),
    NAME_PLATE("name.plate", Kind.RGB, 0x000000),
    SIGNAL_LABEL("signal.label", Kind.ARGB, 0x59000000),
    AIM_MARK("aim.mark", Kind.RGB, 0xFF2A2A),
    AIM_BLINK("aim.blink", Kind.RGB, 0xFFFFFF),
    AIM_RING("aim.ring", Kind.ARGB, 0x73FFFFFF),
    AIM_LOCKED("aim.locked", Kind.ARGB, 0xD959FF73),

    // Blocks through walls
    BLOCK_CHEST("block.chest", Kind.RGB, 0xFFA64D),
    BLOCK_TRAPPED("block.trapped-chest", Kind.RGB, 0xFF7A4D),
    BLOCK_ENDER("block.ender-chest", Kind.RGB, 0xB34DFF),
    BLOCK_DIAMOND("block.diamond", Kind.RGB, 0x4DE8FF),
    BLOCK_EMERALD("block.emerald", Kind.RGB, 0x4DFF88),
    BLOCK_GOLD("block.gold", Kind.RGB, 0xFFD84D),
    BLOCK_IRON("block.iron", Kind.RGB, 0xE6C3A8),
    BLOCK_REDSTONE("block.redstone", Kind.RGB, 0xFF4040),
    BLOCK_LAPIS("block.lapis", Kind.RGB, 0x5C86FF),
    BLOCK_SPAWNER("block.spawner", Kind.RGB, 0xFF4DD2),
    BLOCK_OBSIDIAN("block.obsidian", Kind.RGB, 0x8A6BFF),
    BLOCK_PLAIN("block.plain", Kind.RGB, 0xC8C8D2),
    BLOCK_ITEM("block.item", Kind.RGB, 0xFFE27A),
    BLOCK_LABEL("block.label", Kind.RGB, 0x0A0A0E),
    BLOCK_DISTANCE("block.distance", Kind.SOLID, 0xCFCFDA),

    // Celler
    CELLE_FREE("celle.for-sale", Kind.RGB, 0x33FF4C),
    CELLE_SOLD("celle.sold", Kind.RGB, 0xFFA847),
    CELLE_SOON("celle.soon", Kind.RGB, "CELLE_SOLD"),
    CELLE_FOUND("celle.found", Kind.RGB, 0xF2F2F2),
    CELLE_PICKED("celle.picked", Kind.RGB, 0xA48BD0),
    CELLE_OWN("celle.own", Kind.RGB, 0xB273FF),
    CELLE_LABEL("celle.label", Kind.ARGB, 0xA6000000),

    // Routes, and what Auto Mine draws
    ROUTE("route.line", Kind.SOLID, "ACCENT"),
    ROUTE_FOLLOW("route.follow", Kind.SOLID, "ROUTE"),
    MINE_AREA("mine.area", Kind.RGB, 0xE6ECFF),
    MINE_LAYER("mine.layer", Kind.RGB, "MINE_AREA"),
    MINE_GOAL("mine.goal", Kind.RGB, 0xFFC83C),
    MINE_DIG("mine.dig", Kind.RGB, 0x5CFF7A),
    MINE_IRON("mine.iron", Kind.RGB, 0xFF8A3C),
    MINE_PATH("mine.path", Kind.RGB, 0x5AC8FF),
    MINE_GIVEN_UP("mine.given-up", Kind.RGB, 0xFF4A4A),
    MINE_SHOP("mine.shop", Kind.RGB, "MINE_PATH"),
    MINE_BIN("mine.bin", Kind.RGB, "MINE_GIVEN_UP"),
    MINE_DROP("mine.drop", Kind.RGB, "MINE_IRON"),
    /** Round the block that is looked at. It is the game's own line until somebody changes it. */
    AIMED_BLOCK("world.outline", Kind.RGB, 0x000000),

    // Kill effects
    KILL_LIGHT("kill.light", Kind.SOLID, 0xFFFFFF),
    KILL_LIGHTNING("kill.lightning", Kind.SOLID, 0xB8D8FF),
    KILL_BLOOD("kill.blood", Kind.SOLID, 0xB01020),
    KILL_BLOOD_PULSE("kill.blood-pulse", Kind.SOLID, 0xD02030),
    KILL_HOLE("kill.hole", Kind.SOLID, 0x8A3CFF),
    KILL_HOLE_CORE("kill.hole-core", Kind.SOLID, 0x180A26),
    CONFETTI_1("kill.confetti-1", Kind.SOLID, 0xFF4D5E),
    CONFETTI_2("kill.confetti-2", Kind.SOLID, 0xFFC94D),
    CONFETTI_3("kill.confetti-3", Kind.SOLID, 0x5CFF7C),
    CONFETTI_4("kill.confetti-4", Kind.SOLID, 0x5CC8FF),
    CONFETTI_5("kill.confetti-5", Kind.SOLID, 0xB05CFF),
    CONFETTI_6("kill.confetti-6", Kind.SOLID, 0xFF8AC8);

    /** What {@link #get()} gives back. */
    enum Kind {
        /** 0xRRGGBB: whoever draws decides how much of it. */
        RGB,
        /** 0xFFRRGGBB. */
        SOLID,
        /** 0xAARRGGBB: how much of it is part of the theme. */
        ARGB,
        /** A colour like RGB, or -1 for none. */
        MAYBE,
        /** A number from 20 to 100. */
        PERCENT
    }

    private static final Map<String, ThemeKey> BY_ID = new HashMap<String, ThemeKey>();

    static {
        for (ThemeKey k : values()) {
            if (BY_ID.put(k.id, k) != null) {
                throw new IllegalStateException("Two theme keys are called " + k.id);
            }
        }
    }

    final String id;
    final Kind kind;
    private final int standard;
    private final String follows;

    ThemeKey(String id, Kind kind, int standard) {
        this.id = id;
        this.kind = kind;
        this.standard = standard;
        this.follows = null;
    }

    /** One that is the same as another until it is given a colour of its own. */
    ThemeKey(String id, Kind kind, String follows) {
        this.id = id;
        this.kind = kind;
        this.standard = 0;
        this.follows = follows;
    }

    /** The key it follows, or null. */
    ThemeKey follows() {
        return follows == null ? null : valueOf(follows);
    }

    int standard() {
        return fit(standard);
    }

    /** Whether it is the colour of something out in the world, and not of a box or a page. */
    boolean world() {
        return ordinal() >= ESP_FRIEND.ordinal() || this == HEART_NUMBER;
    }

    static ThemeKey byId(String id) {
        return BY_ID.get(id);
    }

    /** Any number made into one this key can have, so nothing in a file can be out of range. */
    int fit(int v) {
        switch (kind) {
            case RGB: return v & 0xFFFFFF;
            case SOLID: return v | 0xFF000000;
            case MAYBE: return v == -1 ? -1 : v & 0xFFFFFF;
            case PERCENT: return Math.max(20, Math.min(100, v));
            default: return v;
        }
    }

    /** What it is in the theme in use. */
    int get() {
        return Theme.value(this);
    }
}
