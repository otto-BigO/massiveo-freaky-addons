package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.EntityLightningBolt;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * An effect where a player stood when you kill them. Only drawn on your own
 * screen: nothing is sent to the server and nobody else sees it.
 *
 * A kill is somebody you have just hit whose health reaches zero, or who is
 * gone the moment after while they were low, or who a line in chat says you
 * killed. Servers differ in which of the three they show.
 */
public final class KillEffects {

    public static final KillEffects INSTANCE = new KillEffects();

    public static final String[] MODES = {"Sjæl", "Splinter", "Supernova", "Lyn", "Fyrværkeri", "Blod",
            "Hvirvel", "Sort hul", "Opløsning", "Konfetti", "Tilfældig"};
    private static final int RANDOM = MODES.length - 1;

    private static final long BANNER_MS = 1600;

    /** Somebody you have hit, as they were when last seen. */
    private static final class Hit {
        EntityPlayer p;
        double x, y, z;
        float health;
        long at;
        long seen;
    }

    private static final class Later {
        final long at;
        final Runnable run;

        Later(long at, Runnable run) {
            this.at = at;
            this.run = run;
        }
    }

    private final Map<String, Hit> hits = new HashMap<String, Hit>();
    private final Map<String, Long> killed = new HashMap<String, Long>();
    private final List<Later> later = new ArrayList<Later>();
    private World world;
    private long lastFrame = System.nanoTime();
    private String bannerName;
    private long bannerAt;
    private float shakeBy;
    private long shakeFrom, shakeMs = 1;

    private KillEffects() {
    }

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    private static int n(int base) {
        return Math.max(1, Math.round(base * cfg().killFxAmount / 100f * Marks.live.part(Mark.KILL, Marks.N.AMOUNT)));
    }

    // ------------------------------------------------------------ noticing a kill

    @SubscribeEvent
    public void onAttack(AttackEntityEvent e) {
        if (!cfg().killFxEnabled || e.entityPlayer != Minecraft.getMinecraft().thePlayer
                || !(e.target instanceof EntityPlayer) || !e.target.isEntityAlive()) {
            return;
        }
        EntityPlayer p = (EntityPlayer) e.target;
        Hit h = hits.get(p.getName());
        if (h == null) {
            h = new Hit();
            hits.put(p.getName(), h);
        }
        h.p = p;
        h.at = h.seen = System.currentTimeMillis();
        h.x = p.posX;
        h.y = p.posY;
        h.z = p.posZ;
        h.health = p.getHealth();
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        long now = System.currentTimeMillis();
        if (mc.theWorld != world) {
            world = mc.theWorld;
            hits.clear();
            later.clear();
            Fx.clear();
        }
        if (world == null || !cfg().killFxEnabled) {
            hits.clear();
            return;
        }
        Iterator<Map.Entry<String, Hit>> it = hits.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Hit> en = it.next();
            Hit h = en.getValue();
            boolean here = world.playerEntities.contains(h.p);
            if (here) {
                h.seen = now;
                h.x = h.p.posX;
                h.y = h.p.posY;
                h.z = h.p.posZ;
                h.health = h.p.getHealth();
            }
            // The server says it when somebody dies, also when it takes them away in the same moment.
            // Only being gone is no kill: they went through a portal, or too far off to be seen.
            boolean died = now - h.at < 4000 && (h.p.getHealth() <= 0f || h.p.deathTime > 0);
            if (died) {
                it.remove();
                kill(en.getKey(), h);
            } else if (now - h.at > 10000) {
                it.remove();
            }
        }
        Iterator<Long> old = killed.values().iterator();
        while (old.hasNext()) {
            if (now - old.next() > 4000) {
                old.remove();
            }
        }
    }

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!cfg().killFxEnabled || e.type == 2 || e.message == null || mc.thePlayer == null || hits.isEmpty()) {
            return;
        }
        String line = EnumChatFormatting.getTextWithoutFormattingCodes(e.message.getUnformattedText());
        String victim = killedInChat(line, mc.thePlayer.getName(), hits.keySet());
        if (victim != null) {
            kill(victim, hits.remove(victim));
        }
    }

    /**
     * Who of these a chat line says you killed, or null. "X blev dræbt af dig"
     * and "Du dræbte X" both count; the same line the other way round does not,
     * and neither does anything a player has written.
     */
    static String killedInChat(String line, String me, Iterable<String> names) {
        if (line == null || line.contains(":") || line.contains("»")) {
            return null;
        }
        String low = " " + line.toLowerCase().replaceAll("[^a-z0-9_æøå]+", " ") + " ";
        String self = me.toLowerCase();
        boolean meThere = low.contains(" " + self + " ") || low.contains(" du ") || low.contains(" dig ");
        boolean death = low.contains("dræb") || low.contains("ihjel") || low.contains(" killed ") || low.contains(" slain ");
        if (!meThere || !death) {
            return null;
        }
        for (String name : names) {
            String other = " " + name.toLowerCase() + " ";
            if (!low.contains(other) || name.equalsIgnoreCase(me)) {
                continue;
            }
            boolean byThem = low.contains(" af" + other) || low.contains(" by" + other);
            boolean byMe = low.contains(" af " + self + " ") || low.contains(" by " + self + " ") || low.contains(" af dig ");
            boolean first = low.indexOf(other) > Math.max(low.indexOf(" " + self + " "), low.indexOf(" du "));
            if (byMe || (!byThem && first)) {
                return name;
            }
        }
        return null;
    }

    private void kill(String name, Hit h) {
        long now = System.currentTimeMillis();
        if (killed.containsKey(name)) {
            return; // the same kill, noticed a second way
        }
        killed.put(name, now);
        play(h.p, h.x, h.y, h.z, name);
    }

    private void play(EntityPlayer p, double x, double y, double z, String name) {
        int mode = cfg().killFxMode;
        if (mode >= RANDOM) {
            mode = Fx.R.nextInt(RANDOM);
        }
        effect(mode, p, x, y, z, colourOf(p));
        shake(0.35f, 300);
        if (cfg().killFxBanner) {
            bannerName = name;
            bannerAt = System.currentTimeMillis();
        }
        if (cfg().killFxSound && ownSound()) {
            SoundGl.play(Feel.Use.KILL, 1f, 1f);
        } else if (cfg().killFxSound) {
            sound("note.pling", 1f, 0.5f);
            soundLater("note.pling", 1.26f, 0.5f, 70);
            soundLater("note.pling", 1.5f, 0.5f, 140);
        }
    }

    /** The colour ESP draws them in, so a vagt and a stranger do not look the same. */
    private static int colourOf(EntityPlayer p) {
        if (p == null || p == Minecraft.getMinecraft().thePlayer) {
            return Style.getAccentColor();
        }
        switch (PlayerEsp.relationOf(Minecraft.getMinecraft(), p)) {
            case PlayerEsp.REL_BANDE: return 0xFF000000 | ThemeKey.ESP_FRIEND.get();
            case PlayerEsp.REL_VAGT: return 0xFF000000 | ThemeKey.ESP_STAFF.get();
            default: return 0xFF000000 | ThemeKey.ESP_OTHER.get();
        }
    }

    /** Shows the chosen effect four blocks in front of you, as soon as the window is out of the way. */
    public static void test() {
        INSTANCE.schedule(350, () -> {
            EntityPlayer me = Minecraft.getMinecraft().thePlayer;
            if (me != null) {
                double yaw = Math.toRadians(me.rotationYaw);
                INSTANCE.play(me, me.posX - Math.sin(yaw) * 4, me.posY, me.posZ + Math.cos(yaw) * 4, "Test");
            }
        });
    }

    // ------------------------------------------------------------ the effects

    private void effect(int mode, EntityPlayer p, double x, double y, double z, int col) {
        Minecraft mc = Minecraft.getMinecraft();
        double cy = y + 1.0;
        boolean snd = cfg().killFxSound;
        final int white = ThemeKey.KILL_LIGHT.get();
        switch (mode) {
            case 0: { // Soul: the body floats up as a ghost while wisps spiral up around it
                if (p != null) Fx.ghost(p, x, y, z, Style.mix(col, white, 0.55f));
                for (int i = 0; i < n(30); i++) {
                    Fx.P q = Fx.part(Fx.Shape.ORB, x + (Fx.R.nextDouble() - 0.5) * 0.8, y + Fx.R.nextDouble() * 1.8, z + (Fx.R.nextDouble() - 0.5) * 0.8,
                            (Fx.R.nextDouble() - 0.5) * 0.4, 1.2 + Fx.R.nextDouble() * 1.4, (Fx.R.nextDouble() - 0.5) * 0.4,
                            0.12f + Fx.R.nextFloat() * 0.12f, 1.4f + Fx.R.nextFloat() * 0.8f, i % 3 == 0 ? white : col, -0.3f);
                    q.drag = 0.8f;
                }
                int wisps = n(26);
                for (int i = 0; i < wisps; i++) {
                    Fx.P q = Fx.orbit(Fx.Shape.ORB, x, y + 0.1 + Fx.R.nextDouble() * 0.3, z, 0.8f + Fx.R.nextFloat() * 0.2f,
                            i * 6.283f / wisps, 4.5f + Fx.R.nextFloat() * 2f, 1.5f + Fx.R.nextFloat() * 0.8f, 0.65f,
                            0.08f + Fx.R.nextFloat() * 0.05f, 1.4f + Fx.R.nextFloat() * 0.4f, i % 2 == 0 ? col : white);
                    q.delay = i * 0.015f;
                }
                Fx.burst(Fx.Shape.STAR, x, cy, z, n(10), 1.6f, 0.22f, 1.3f, white, -0.4f, 0.8f);
                Fx.ring(x, y + 0.05, z, 2.4f, 0.5f, 0.9f, col, 0f);
                Fx.pulse(x, cy, z, 1.8f, 0.3f, 0.6f, Style.mix(col, white, 0.4f), 0f);
                if (snd) soundLater("mob.endermen.portal", 1.6f, 0.3f, 60);
                break;
            }
            case 1: // Shatter
                Fx.burst(Fx.Shape.SHARD, x, cy, z, n(46), 6f, 0.09f, 1.2f, col, 14f, 3f);
                Fx.burst(Fx.Shape.SHARD, x, cy, z, n(18), 5f, 0.07f, 1.1f, white, 14f, 3f);
                Fx.burst(Fx.Shape.SPARK, x, cy, z, n(30), 11f, 0.035f, 0.45f, col, 6f, 1f);
                Fx.part(Fx.Shape.ORB, x, cy, z, 0, 0, 0, 1.6f, 0.35f, col, 0);
                Fx.ring(x, y + 0.05, z, 3.2f, 0.7f, 0.7f, col, 0f);
                Fx.pulse(x, cy, z, 2.6f, 0.4f, 0.4f, Style.mix(col, white, 0.3f), 0f);
                if (snd) sound("dig.glass", 0.9f, 0.7f);
                break;
            case 2: // Supernova: a quick implosion, then light everywhere
                Fx.implode(x, y + 0.05, z, 3f, 0.45f, 0.25f, col, 0f);
                Fx.beam(x, y, z, 9f, 0.55f, 1.3f, col, 0.12f);
                Fx.part(Fx.Shape.ORB, x, cy, z, 0, 0, 0, 2.4f, 0.5f, white, 0).delay = 0.12f;
                Fx.part(Fx.Shape.ORB, x, cy, z, 0, 0, 0, 3.4f, 0.8f, col, 0).delay = 0.12f;
                Fx.burst(Fx.Shape.STAR, x, cy, z, n(22), 5f, 0.3f, 1.4f, col, 0.5f, 0.5f);
                Fx.burst(Fx.Shape.SPARK, x, cy, z, n(40), 14f, 0.03f, 0.5f, white, 3f, 0f);
                Fx.ring(x, y + 0.05, z, 4.5f, 0.9f, 0.9f, col, 0.12f);
                Fx.ring(x, y + 0.05, z, 3f, 0.5f, 0.8f, white, 0.24f);
                Fx.pulse(x, cy, z, 4f, 0.6f, 0.6f, col, 0.12f);
                for (int i = 0; i < 5; i++) {
                    double a = i * Math.PI * 2 / 5 + Fx.R.nextDouble() * 0.5;
                    Fx.bolt(x, cy, z, x + Math.cos(a) * 2.6, cy + (Fx.R.nextDouble() - 0.3) * 1.5, z + Math.sin(a) * 2.6,
                            0.5f, 0.35f, Style.mix(col, white, 0.3f), 0.12f, 0.15f, 1);
                }
                break;
            case 3: { // Lightning: vanilla bolt plus forked arcs from the sky and cracks on the ground
                if (mc.theWorld != null) {
                    try {
                        mc.theWorld.addWeatherEffect(new EntityLightningBolt(mc.theWorld, x, y, z));
                    } catch (Throwable ignored) {}
                }
                int blue = ThemeKey.KILL_LIGHTNING.get();
                for (int i = 0; i < 2; i++) {
                    Fx.bolt(x + (Fx.R.nextDouble() - 0.5) * 4, y + 22, z + (Fx.R.nextDouble() - 0.5) * 4, x, y + 0.1, z,
                            2.4f, 0.5f, blue, i * 0.13f, 0.25f, 3);
                }
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI * 2 / 6 + Fx.R.nextDouble() * 0.6;
                    double len = 1.5 + Fx.R.nextDouble() * 1.5;
                    flatCrack(x, y + 0.03, z, a, len, 0.25f, 1.0f, blue);
                }
                Fx.burst(Fx.Shape.SPARK, x, y + 0.2, z, n(36), 9f, 0.04f, 0.5f, blue, 8f, 3f);
                Fx.part(Fx.Shape.ORB, x, y + 0.5, z, 0, 0, 0, 2.2f, 0.4f, blue, 0);
                Fx.ring(x, y + 0.05, z, 3.5f, 0.6f, 0.7f, blue, 0f);
                Fx.pulse(x, cy, z, 3f, 0.45f, 0.45f, blue, 0f);
                break;
            }
            case 4: // Fireworks
                fireworks(x, y + 1.5, z, col);
                Fx.burst(Fx.Shape.STAR, x, y + 1.5, z, n(14), 3f, 0.25f, 1.2f, col, 1f, 0.5f);
                Fx.pulse(x, y + 1.5, z, 2.2f, 0.35f, 0.5f, col, 0f);
                break;
            case 5: // Blood
                if (mc.theWorld != null) {
                    int st = net.minecraft.block.Block.getStateId(Blocks.redstone_block.getDefaultState());
                    for (int i = 0; i < n(70); i++) {
                        mc.theWorld.spawnParticle(EnumParticleTypes.BLOCK_CRACK,
                                x + (Fx.R.nextDouble() - 0.5) * 0.7, y + Fx.R.nextDouble() * 1.8, z + (Fx.R.nextDouble() - 0.5) * 0.7,
                                (Fx.R.nextDouble() - 0.5) * 0.4, Fx.R.nextDouble() * 0.4, (Fx.R.nextDouble() - 0.5) * 0.4, st);
                    }
                }
                Fx.burst(Fx.Shape.SHARD, x, cy, z, n(30), 4.5f, 0.07f, 1.0f, ThemeKey.KILL_BLOOD.get(), 14f, 2f);
                Fx.ring(x, y + 0.05, z, 2.2f, 0.5f, 0.7f, ThemeKey.KILL_BLOOD.get(), 0f);
                Fx.pulse(x, cy, z, 1.8f, 0.3f, 0.4f, ThemeKey.KILL_BLOOD_PULSE.get(), 0f);
                break;
            case 6: { // Vortex: everything spirals in and up, then erupts out of the top
                int m = n(70);
                for (int i = 0; i < m; i++) {
                    Fx.P q = Fx.orbit(i % 7 == 0 ? Fx.Shape.STAR : Fx.Shape.ORB, x, y + Fx.R.nextDouble() * 0.3, z,
                            1.6f + Fx.R.nextFloat() * 1.4f, Fx.R.nextFloat() * 6.283f, 7f + Fx.R.nextFloat() * 4f,
                            1.6f + Fx.R.nextFloat() * 1.2f, 0.9f, 0.07f + Fx.R.nextFloat() * 0.08f,
                            0.8f + Fx.R.nextFloat() * 0.25f, i % 4 == 0 ? white : col);
                    q.delay = Fx.R.nextFloat() * 0.12f;
                }
                Fx.implode(x, y + 0.05, z, 3.2f, 0.5f, 0.75f, col, 0f);
                Fx.beam(x, y, z, 10f, 0.45f, 1.0f, col, 0.72f);
                schedule(750, () -> {
                    Fx.burst(Fx.Shape.STAR, x, y + 1.8, z, n(18), 4f, 0.25f, 1.1f, col, 0.5f, 3f);
                    Fx.burst(Fx.Shape.SPARK, x, y + 1.6, z, n(30), 12f, 0.03f, 0.5f, white, 4f, 2f);
                    Fx.part(Fx.Shape.ORB, x, y + 1.4, z, 0, 0, 0, 2.2f, 0.4f, white, 0);
                    Fx.pulse(x, y + 1.4, z, 3f, 0.5f, 0.5f, col, 0f);
                    Fx.ring(x, y + 0.05, z, 3.5f, 0.6f, 0.7f, white, 0f);
                    if (cfg().killFxSound) {
                        sound("random.explode", 1.6f, 0.3f);
                        sound("fireworks.blast", 1.2f, 0.6f);
                    }
                });
                if (snd) sound("mob.endermen.portal", 0.8f, 0.4f);
                break;
            }
            case 7: { // Black Hole: dark matter gets sucked into a glowing core that bursts
                int purple = Style.mix(col, ThemeKey.KILL_HOLE.get(), 0.65f);
                int dark = ThemeKey.KILL_HOLE_CORE.get();
                for (int i = 0; i < n(60); i++) {
                    double th = Fx.R.nextDouble() * Math.PI * 2, ph = Math.acos(2 * Fx.R.nextDouble() - 1);
                    double r = 2.5 + Fx.R.nextDouble();
                    Fx.P q = Fx.part(Fx.Shape.SHARD, x + Math.sin(ph) * Math.cos(th) * r, cy + Math.cos(ph) * r * 0.7,
                            z + Math.sin(ph) * Math.sin(th) * r, 0, 0, 0, 0.06f + Fx.R.nextFloat() * 0.05f, 0.75f,
                            i % 3 == 0 ? purple : dark, 0);
                    q.ax = x; q.ay = cy; q.az = z; q.pull = 28f; q.drag = 3.5f;
                }
                int st = n(16);
                for (int i = 0; i < st; i++) {
                    Fx.orbit(Fx.Shape.STAR, x, cy - 0.3, z, 1.5f, i * 6.283f / st, 9f, 0.4f, 1f, 0.18f, 0.7f, purple);
                }
                Fx.implode(x, cy, z, 3.5f, 0.6f, 0.7f, purple, 0f);
                Fx.implode(x, y + 0.05, z, 4.5f, 0.8f, 0.7f, purple, 0.05f);
                Fx.part(Fx.Shape.ORB, x, cy, z, 0, 0, 0, 0.9f, 0.75f, purple, 0);
                schedule(720, () -> {
                    Fx.part(Fx.Shape.ORB, x, cy, z, 0, 0, 0, 3.2f, 0.45f, white, 0);
                    Fx.pulse(x, cy, z, 4.5f, 0.7f, 0.6f, purple, 0f);
                    Fx.pulse(x, cy, z, 3f, 0.4f, 0.5f, white, 0.08f);
                    Fx.burst(Fx.Shape.SPARK, x, cy, z, n(50), 16f, 0.03f, 0.55f, white, 3f, 0f);
                    Fx.burst(Fx.Shape.SHARD, x, cy, z, n(30), 7f, 0.07f, 1.0f, purple, 10f, 2f);
                    Fx.ring(x, y + 0.05, z, 5f, 0.9f, 0.8f, purple, 0f);
                    shake(0.25f, 250);
                    if (cfg().killFxSound) sound("random.explode", 1.4f, 0.45f);
                });
                if (snd) sound("mob.endermen.portal", 0.5f, 0.5f);
                break;
            }
            case 8: { // Dissolve: the body breaks apart into pixels, top first, drifting away
                if (p != null) {
                    Fx.Ghost g = Fx.ghost(p, x, y, z, Style.mix(col, white, 0.3f));
                    g.rise = 0.15f; g.spin = 0f; g.life = 0.75f;
                }
                double wa = Fx.R.nextDouble() * Math.PI * 2;
                double wx = Math.cos(wa) * 0.7, wz = Math.sin(wa) * 0.7;
                int m = n(120);
                for (int i = 0; i < m; i++) {
                    double hy = Fx.R.nextDouble() * 1.85;
                    int c = i % 5 == 0 ? white : i % 2 == 0 ? col : Style.mix(col, 0xFF000000, 0.3f);
                    Fx.P q = Fx.part(Fx.Shape.SHARD, x + (Fx.R.nextDouble() - 0.5) * 0.6, y + hy, z + (Fx.R.nextDouble() - 0.5) * 0.6,
                            (Fx.R.nextDouble() - 0.5) * 0.6 + wx, 0.4 + Fx.R.nextDouble() * 0.8, (Fx.R.nextDouble() - 0.5) * 0.6 + wz,
                            0.035f + Fx.R.nextFloat() * 0.035f, 1.1f + Fx.R.nextFloat() * 0.6f, c, -0.8f);
                    q.delay = (float) ((1.85 - hy) / 1.85 * 0.55);
                    q.drag = 1.0f;
                    q.flutter = 1.5f;
                }
                for (int i = 0; i < n(14); i++) {
                    Fx.P q = Fx.part(Fx.Shape.STAR, x + (Fx.R.nextDouble() - 0.5) * 0.7, y + Fx.R.nextDouble() * 1.8, z + (Fx.R.nextDouble() - 0.5) * 0.7,
                            wx * 0.5, 0.5, wz * 0.5, 0.15f + Fx.R.nextFloat() * 0.1f, 0.9f, white, 0);
                    q.delay = Fx.R.nextFloat() * 0.5f;
                }
                Fx.pulse(x, cy, z, 1.6f, 0.25f, 0.5f, col, 0.3f);
                if (snd) {
                    sound("mob.endermen.portal", 1.8f, 0.35f);
                    soundLater("random.fizz", 1.2f, 0.3f, 200);
                }
                break;
            }
            case 9: { // Confetti: a party popper of fluttering paper
                int[] cols = {ThemeKey.CONFETTI_1.get(), ThemeKey.CONFETTI_2.get(), ThemeKey.CONFETTI_3.get(),
                        ThemeKey.CONFETTI_4.get(), ThemeKey.CONFETTI_5.get(), ThemeKey.CONFETTI_6.get(), col};
                for (int i = 0; i < n(90); i++) {
                    double th = Fx.R.nextDouble() * Math.PI * 2;
                    double sp = 1 + Fx.R.nextDouble() * 3.5;
                    Fx.P q = Fx.part(Fx.Shape.SHARD, x, cy, z, Math.cos(th) * sp, 5 + Fx.R.nextDouble() * 4, Math.sin(th) * sp,
                            0.05f + Fx.R.nextFloat() * 0.04f, 2.2f + Fx.R.nextFloat() * 1.0f, cols[i % cols.length], 5f);
                    q.drag = 2.4f;
                    q.flutter = 5f;
                    q.spin *= 2f;
                }
                Fx.burst(Fx.Shape.STAR, x, cy + 0.5, z, n(10), 2f, 0.2f, 1f, white, 0f, 1f);
                Fx.pulse(x, cy, z, 1.8f, 0.3f, 0.45f, white, 0f);
                if (snd) {
                    sound("random.pop", 0.9f, 0.6f);
                    soundLater("random.pop", 1.2f, 0.6f, 60);
                    soundLater("random.pop", 1.5f, 0.6f, 120);
                    soundLater("fireworks.twinkle", 1.0f, 0.5f, 300);
                }
                break;
            }
            default:
                break;
        }
    }

    /** A crack along the ground from (x, y, z) in direction ang, drawn outwards. */
    private static void flatCrack(double x, double y, double z, double ang, double len, float jag, float life, int col) {
        Fx.Arc c = Fx.bolt(x, y, z, x + Math.cos(ang) * len, y, z + Math.sin(ang) * len, jag, life, col, 0f, 0f, 0);
        for (int k = 1; k < c.pts.length; k += 3) c.pts[k] = y;
    }

    private void fireworks(double x, double y, double z, int col) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) return;
        try {
            NBTTagCompound ex = new NBTTagCompound();
            ex.setByte("Type", (byte) 1);
            ex.setBoolean("Flicker", true);
            ex.setBoolean("Trail", true);
            ex.setIntArray("Colors", new int[]{col & 0xFFFFFF, Style.mix(col, ThemeKey.KILL_LIGHT.get(), 0.4f) & 0xFFFFFF});
            ex.setIntArray("FadeColors", new int[]{ThemeKey.KILL_LIGHT.get() & 0xFFFFFF});
            NBTTagList list = new NBTTagList();
            list.appendTag(ex);
            NBTTagCompound fw = new NBTTagCompound();
            fw.setTag("Explosions", list);
            mc.theWorld.makeFireworks(x, y, z, 0, 0, 0, fw);
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------ drawing

    @SubscribeEvent
    public void onWorld(RenderWorldLastEvent e) {
        long nano = System.nanoTime();
        float dt = Math.min(0.1f, (nano - lastFrame) / 1e9f);
        lastFrame = nano;
        runLater();
        if (Fx.count() == 0) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        Entity view = mc.getRenderViewEntity();
        if (view == null) {
            return;
        }
        float pt = e.partialTicks;
        Fx.update(dt);
        try {
            Fx.render(mc, view.lastTickPosX + (view.posX - view.lastTickPosX) * pt,
                    view.lastTickPosY + (view.posY - view.lastTickPosY) * pt,
                    view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt, pt);
        } catch (Throwable t) {
            Fx.clear();
            System.err.println("[CelleScanner] kill effect not drawn: " + t);
        }
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post e) {
        long age = System.currentTimeMillis() - bannerAt;
        if (e.type != RenderGameOverlayEvent.ElementType.ALL || bannerName == null || age > BANNER_MS) {
            return;
        }
        float in = Math.min(1f, age / 160f), out = Math.max(0f, (age - (BANNER_MS - 300)) / 300f);
        float a = in * (1f - out);
        if (a < 0.05f) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer fr = FontGl.now();
        ScaledResolution sr = new ScaledResolution(mc);
        String head = "KILL";
        float scale = 1.6f + 0.3f * (1f - EaseUtils.easeOutCubic(in));
        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.translate(sr.getScaledWidth() / 2f, sr.getScaledHeight() * 0.28f, 0f);
        GlStateManager.pushMatrix();
        GlStateManager.scale(scale, scale, 1f);
        fr.drawString(head, -fr.getStringWidth(head) / 2f, -4f, Style.fade(ThemeKey.TEXT.get(), a), true);
        GlStateManager.popMatrix();
        fr.drawString(bannerName, -fr.getStringWidth(bannerName) / 2f, 10f, Style.fade(ThemeKey.TEXT_DIM.get(), a), true);
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.popMatrix();
    }

    private void shake(float by, long ms) {
        if (cfg().killFxShake) {
            shakeBy = by;
            shakeFrom = System.currentTimeMillis();
            shakeMs = ms;
        }
    }

    /** Tilts the picture only. Where you look and what you hit stay as they were. */
    @SubscribeEvent
    public void onCamera(EntityViewRenderEvent.CameraSetup e) {
        long now = System.currentTimeMillis();
        float left = 1f - (now - shakeFrom) / (float) shakeMs;
        if (left <= 0f || left > 1f) {
            return;
        }
        float s = shakeBy * left * left;
        double t = (now - shakeFrom) / 1000.0;
        e.roll += (float) Math.sin(t * 47) * s * 1.8f;
        e.pitch += (float) Math.sin(t * 61 + 1.3) * s * 0.7f;
        e.yaw += (float) Math.sin(t * 53 + 2.1) * s * 0.7f;
    }

    // ------------------------------------------------------------ sound and timing

    /** Whether the theme has one that is to be heard alone, in place of all of these. */
    private static boolean ownSound() {
        Feel.Sound s = Feel.live.sound(Feel.Use.KILL);
        return s != null && s.from != null;
    }

    private static void sound(String name, float pitch, float volume) {
        Feel.Sound s = Feel.live.sound(Feel.Use.KILL);
        if (s != null) {
            volume = Math.min(1f, volume * s.volume / 100f);
            pitch *= s.pitch / 100f;
        }
        if (ownSound()) {
            return;
        }
        EntityPlayer me = Minecraft.getMinecraft().thePlayer;
        if (me != null) {
            Minecraft.getMinecraft().getSoundHandler().playSound(new PositionedSoundRecord(new ResourceLocation(name),
                    volume, pitch, (float) me.posX, (float) me.posY + me.getEyeHeight(), (float) me.posZ));
        }
    }

    private void soundLater(String name, float pitch, float volume, long ms) {
        schedule(ms, () -> sound(name, pitch, volume));
    }

    private void schedule(long ms, Runnable run) {
        later.add(new Later(System.currentTimeMillis() + ms, run));
    }

    private void runLater() {
        long now = System.currentTimeMillis();
        List<Later> due = new ArrayList<Later>();
        for (Later l : later) {
            if (l.at <= now) {
                due.add(l);
            }
        }
        later.removeAll(due);
        for (Later l : due) {
            l.run.run();
        }
    }
}
