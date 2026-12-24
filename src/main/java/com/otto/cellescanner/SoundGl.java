package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.ISoundEventAccessor;
import net.minecraft.client.audio.PositionedSound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundEventAccessorComposite;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.client.audio.SoundRegistry;
import net.minecraft.util.ResourceLocation;

import java.lang.reflect.Field;

/**
 * The sounds of the theme. One of somebody's own is put among the game's under
 * a name of ours, and the file is handed over by the pack in BlocksGl, so it is
 * played, and turned down, the way all others are.
 */
final class SoundGl {

    private static final String FOLDER = "sounds/theme/";

    private SoundGl() {
    }

    /** The same all round, wherever one stands. */
    private static final class Everywhere extends PositionedSound {
        Everywhere(ResourceLocation what, float volume, float pitch) {
            super(what);
            this.volume = volume;
            this.pitch = pitch;
            this.attenuationType = ISound.AttenuationType.NONE;
        }
    }

    /** What the mod plays when it is not up to a theme. */
    static String standard(Feel.Use u) {
        String alert = MassiveOsFreakyAddons.config == null ? null : MassiveOsFreakyAddons.config.alertSound;
        return u == Feel.Use.CLICK ? "gui.button.press" : u == Feel.Use.BUBBLE ? "random.pop"
                : u == Feel.Use.KILL || alert == null || alert.isEmpty() ? "note.pling" : alert;
    }

    /**
     * Plays what the theme has for this. False when it has nothing, and then it
     * is for the caller to do as it always has.
     *
     * @param volume how loud, and how high, it would have been without the theme
     */
    static boolean play(Feel.Use u, float volume, float pitch) {
        Feel.Sound s = Feel.live.sound(u);
        if (s == null) {
            return false;
        }
        String what = s.from == null ? standard(u) : s.from;
        ResourceLocation at = new ResourceLocation(what);
        if (s.own()) {
            at = own(what);
            if (at == null) {
                at = new ResourceLocation(standard(u)); // not read yet, or gone: an alarm is still an alarm
            }
        }
        try {
            Minecraft.getMinecraft().getSoundHandler().playSound(new Everywhere(at, Math.min(1f, volume * s.volume / 100f), pitch * s.pitch / 100f));
            return true;
        } catch (RuntimeException e) {
            System.err.println("[CelleScanner] Sound not played: " + what + ": " + e);
            return false;
        }
    }

    /** As it would be heard, also when there is nothing in the theme for it. */
    static void hear(Feel.Use u) {
        if (!play(u, 1f, 1f) && u != Feel.Use.BUBBLE) {
            Minecraft.getMinecraft().getSoundHandler().playSound(new Everywhere(new ResourceLocation(standard(u)), 1f, 1f));
        }
    }

    /** The click of the mod's buttons. */
    static void click() {
        if (!play(Feel.Use.CLICK, 0.25f, 1f)) {
            Minecraft.getMinecraft().getSoundHandler().playSound(
                    net.minecraft.client.audio.PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1f));
        }
    }

    /** One that is somebody's own, ready to be played. Null when it cannot be. */
    private static ResourceLocation own(String name) {
        if (Extras.sound(name) == null || !BlocksGl.hooked()) {
            return null;
        }
        ResourceLocation at = new ResourceLocation("cellescanner", "theme." + name);
        SoundHandler all = Minecraft.getMinecraft().getSoundHandler();
        if (all.getSound(at) == null) { // the first time, and when the game has loaded its own again
            try {
                SoundEventAccessorComposite s = new SoundEventAccessorComposite(at, 1, 1, SoundCategory.MASTER);
                s.addSoundToEventPool(new ISoundEventAccessor<SoundPoolEntry>() {
                    @Override
                    public int getWeight() {
                        return 1;
                    }

                    @Override
                    public SoundPoolEntry cloneEntry() { // a new one each time: the game writes in it
                        return new SoundPoolEntry(new ResourceLocation("cellescanner", FOLDER + name + ".ogg"), 1, 1, false);
                    }
                });
                for (Field f : SoundHandler.class.getDeclaredFields()) {
                    if (f.getType() == SoundRegistry.class) {
                        f.setAccessible(true);
                        ((SoundRegistry) f.get(all)).registerSound(s);
                    }
                }
            } catch (Exception e) {
                System.err.println("[CelleScanner] Own sounds cannot be used: " + e);
            }
        }
        return all.getSound(at) == null ? null : at;
    }

    /** What the game is to play when it asks for this file. Null when it is not one of these. */
    static byte[] file(ResourceLocation l) {
        String p = l.getResourcePath();
        if (!p.startsWith(FOLDER) || !p.endsWith(".ogg") || !l.getResourceDomain().equals("cellescanner")) {
            return null;
        }
        String name = p.substring(FOLDER.length(), p.length() - 4);
        Ogg o = Extras.named(name) ? Extras.sound(name) : null;
        return o == null ? null : o.bytes;
    }
}
