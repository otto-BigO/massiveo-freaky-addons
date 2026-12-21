package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What LabyMod puts beside a name: its badge and the voice chat's speaker.
 *
 * Our own name tags take the place of LabyMod's, so these have to be put back.
 * LabyMod is asked by name, since the mod also runs without it. The pictures
 * are LabyMod's own and it moves them about now and then: one that is gone is
 * left out, and never drawn as the game's pink and black square.
 */
final class LabyTags {

    private static final ResourceLocation BADGE =
            new ResourceLocation("labymod", "icon_packs/default/ingame/playerlist/rank_badge.png");
    private static final ResourceLocation SPEAKER = new ResourceLocation("voicechat", "textures/tag.png");

    /** No speaker beside the name. */
    static final int SILENT = -1;

    private static boolean badgeGone, voiceGone;
    private static Object users;
    private static Method user, usesLaby;
    private static Field voiceUsers, streams;
    private static Object addon;
    /** How many speakers lie under each other in the picture: one for each state the voice chat has. */
    private static int states = 10;

    /** Pictures looked for, and whether they were there. */
    private static final Map<ResourceLocation, Boolean> THERE = new HashMap<ResourceLocation, Boolean>();

    private LabyTags() {
    }

    static boolean badge(UUID id) {
        if (badgeGone || id == null || !there(BADGE)) {
            return false;
        }
        try {
            if (users == null) {
                Object api = Class.forName("net.labymod.api.Laby").getMethod("labyAPI").invoke(null);
                users = call(api, "gameUserService");
                user = method(users.getClass(), "gameUser", UUID.class);
            }
            Object u = user.invoke(users, id);
            if (u == null) {
                return false;
            }
            if (usesLaby == null || !usesLaby.getDeclaringClass().isInstance(u)) {
                usesLaby = method(u.getClass(), "isUsingLabyMod");
            }
            return Boolean.TRUE.equals(usesLaby.invoke(u));
        } catch (Throwable t) {
            badgeGone = true; // no LabyMod here, or one that answers to other names
            return false;
        }
    }

    /**
     * Which speaker to draw, or {@link #SILENT}. Shown by the voice chat's own
     * rule: for somebody who is talking or whose sound is coming in.
     */
    static int voice(UUID id) {
        if (voiceGone || id == null || !there(SPEAKER)) {
            return SILENT;
        }
        try {
            if (addon == null) {
                Class<?> c = Class.forName("net.labymod.addons.voicechat.core.VoiceChatAddon");
                voiceUsers = c.getDeclaredField("voiceUserRegistry");
                voiceUsers.setAccessible(true);
                streams = c.getDeclaredField("audioStreamRegistry");
                streams.setAccessible(true);
                addon = c.getField("INSTANCE").get(null);
                if (addon == null) {
                    return SILENT; // not started yet
                }
            }
            Object talkers = voiceUsers.get(addon), sounds = streams.get(addon);
            if (talkers == null || sounds == null) {
                return SILENT;
            }
            if (!yes(talkers, "isCommunicating", id) && !yes(sounds, "hasStream", id)) {
                return SILENT;
            }
            Enum<?> state = (Enum<?>) method(sounds.getClass(), "getState", UUID.class, boolean.class)
                    .invoke(sounds, id, false);
            if (state == null) {
                return SILENT;
            }
            states = state.getDeclaringClass().getEnumConstants().length;
            return state.ordinal();
        } catch (Throwable t) {
            voiceGone = true;
            return SILENT;
        }
    }

    static void drawBadge(int x, int y) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(BADGE);
        quad(x, y, 0, 1);
    }

    static void drawVoice(int state, int x, int y) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(SPEAKER);
        quad(x, y, (double) state / states, (state + 1.0) / states);
    }

    private static void quad(int x, int y, double top, double bottom) {
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_TEX);
        wr.pos(x, y + 8, 0).tex(0, bottom).endVertex();
        wr.pos(x + 8, y + 8, 0).tex(1, bottom).endVertex();
        wr.pos(x + 8, y, 0).tex(1, top).endVertex();
        wr.pos(x, y, 0).tex(0, top).endVertex();
        t.draw();
    }

    private static boolean there(ResourceLocation picture) {
        Boolean known = THERE.get(picture);
        if (known == null) {
            try {
                Minecraft.getMinecraft().getResourceManager().getResource(picture).getInputStream().close();
                known = true;
            } catch (Exception e) {
                known = false;
            }
            THERE.put(picture, known);
        }
        return known;
    }

    private static final Map<String, Method> METHODS = new HashMap<String, Method>();

    /** Looked up once for each class: asking for it again for every name in every frame is slow. */
    private static Method method(Class<?> c, String name, Class<?>... takes) throws NoSuchMethodException {
        String key = c.getName() + "." + name;
        Method m = METHODS.get(key);
        if (m == null) {
            m = c.getMethod(name, takes);
            m.setAccessible(true);
            METHODS.put(key, m);
        }
        return m;
    }

    private static Object call(Object on, String name) throws Exception {
        return method(on.getClass(), name).invoke(on);
    }

    private static boolean yes(Object on, String name, UUID id) throws Exception {
        return Boolean.TRUE.equals(method(on.getClass(), name, UUID.class).invoke(on, id));
    }
}
