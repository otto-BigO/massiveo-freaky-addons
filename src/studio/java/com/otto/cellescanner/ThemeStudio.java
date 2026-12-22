package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.lang.reflect.Method;

/**
 * The addon themes are made in. It is nothing by itself: it looks for the main
 * mod, asks whether the two were made for each other, and only then puts the
 * Studio in its window. This class must not name any of the main mod's, since
 * they may not be there. {@link StudioStart} does.
 */
@Mod(modid = ThemeStudio.MODID, name = "Freaky Theme Studio", version = ThemeStudio.VERSION, clientSideOnly = true,
        dependencies = "after:cellescanner")
public class ThemeStudio {

    static final String MODID = "freakythemestudio", VERSION = "@VERSION@";
    /** Which of the main mod's insides this was written for: StudioAddon.API there. */
    static final int API = 1;

    private String wrong;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        wrong = problem(Loader.isModLoaded("cellescanner"), ThemeStudio.class.getClassLoader());
        if (wrong == null) {
            StudioStart.start();
        } else {
            System.err.println("[Theme Studio] Not started: " + wrong);
            MinecraftForge.EVENT_BUS.register(this);
        }
    }

    /** Why it cannot start, or null. */
    static String problem(boolean there, ClassLoader from) {
        if (!there) {
            return "Freaky Addons mangler. Theme Studio virker kun sammen med den. (Freaky Addons is missing.)";
        }
        int main;
        try {
            Method m = Class.forName("com.otto.cellescanner.StudioAddon", true, from).getDeclaredMethod("api");
            m.setAccessible(true);
            main = (Integer) m.invoke(null);
        } catch (Throwable older) {
            main = 0; // from before there was a Studio
        }
        return main == API ? null : main == -1 ? "Theme Studio virker ikke med Freaky Addons Lite. (It does not work with Lite.)"
                : main < API ? "Opdater Freaky Addons, så passer den til Theme Studio. (Update Freaky Addons.)"
                : "Opdater Theme Studio: tryk B, tandhjulet, Udseende. (Update Theme Studio.)";
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.phase == TickEvent.Phase.END && mc.thePlayer != null) {
            MinecraftForge.EVENT_BUS.unregister(this);
            mc.thePlayer.addChatMessage(new ChatComponentText("\u00a7c[Theme Studio] \u00a7r" + wrong));
        }
    }
}
