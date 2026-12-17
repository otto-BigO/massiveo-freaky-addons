package com.otto.cellescanner;

import net.minecraft.client.gui.GuiRepair;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import org.lwjgl.input.Keyboard;

/**
 * Whether a key pressed now is a letter in something being written. The mod's
 * keys are off in the chat, on a sign, in a book, at the anvil and in any
 * search field.
 */
final class Typing {

    private Typing() {
    }

    /**
     * True for a chest or the bag, the only screens where a key of the mod may
     * do anything. Every other screen counts as a place to write. It used to be
     * the other way round, everything but the chat, and then a sign, an anvil
     * or a chat that LabyMod had swapped for its own switched Auto Mine on.
     */
    static boolean keysWorkIn(GuiScreen screen) {
        return screen != null && !writes(screen.getClass()) && !repeats();
    }

    static boolean writes(Class<? extends GuiScreen> screen) {
        return !GuiContainer.class.isAssignableFrom(screen) || GuiRepair.class.isAssignableFrom(screen)
                || GuiContainerCreative.class.isAssignableFrom(screen);
    }

    /** A screen with a text field asks for held keys to repeat, whoever made it. */
    private static boolean repeats() {
        try {
            return Keyboard.areRepeatEventsEnabled();
        } catch (Throwable t) {
            return false; // a launcher with another keyboard library
        }
    }
}
