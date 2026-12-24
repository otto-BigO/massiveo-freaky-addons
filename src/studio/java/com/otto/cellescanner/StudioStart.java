package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import org.lwjgl.input.Keyboard;

/** Puts the Studio in the main mod's window. Only used when the main mod is there and fits. */
public final class StudioStart {

    private StudioStart() {
    }

    /** Not on any key to begin with. */
    private static final KeyBinding POINT = new KeyBinding("key.freakythemestudio.point", Keyboard.KEY_NONE, "key.categories.cellescanner");

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent e) {
        if (POINT.isPressed() && Minecraft.getMinecraft().currentScreen == null) {
            PointMode.open();
        }
    }

    static void start() {
        Lang.also("/assets/freakythemestudio/en.txt");
        StudioAddon.open = GuiStudio::open;
        StudioAddon.point = PointMode::open;
        ClientRegistry.registerKeyBinding(POINT);
        MinecraftForge.EVENT_BUS.register(new StudioStart());
    }
}
