package com.otto.cellescanner;

import net.minecraft.client.settings.KeyBinding;

import java.util.HashSet;
import java.util.Set;

/**
 * The keys a bot holds down, kept apart from the ones you hold.
 *
 * The game has one flag for each key and does not say who set it. With the
 * camera out you fly with the same keys the bot walks with, so pressing W took
 * the bot's W away from it, and letting go of yours let go of the bot's.
 */
final class BotKeys {

    private static final Set<Integer> DOWN = new HashSet<Integer>();

    private BotKeys() {
    }

    /** How a bot presses a key or lets go of it. */
    static void set(int key, boolean pressed) {
        if (pressed) {
            DOWN.add(key);
        } else {
            DOWN.remove(key);
        }
        KeyBinding.setKeyBindState(key, pressed);
    }

    /** Whether a bot is holding this one. */
    static boolean holds(KeyBinding k) {
        return DOWN.contains(k.getKeyCode());
    }

    static boolean holds(int key) {
        return DOWN.contains(key);
    }

    /** Whether this key is moving the body: anybody's, or with the camera out only a bot's. */
    static boolean moves(KeyBinding k) {
        return Freecam.INSTANCE.isActive() ? holds(k) : k.isKeyDown();
    }

    /** A screen opened: the game lets go of every key then, the bot's too. */
    static void letGo() {
        DOWN.clear();
    }
}
