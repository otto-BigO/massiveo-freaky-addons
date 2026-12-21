package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.util.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Takes Farm Bot from one place to the next: when nothing has been left to do for a
 * moment it walks to the nearest place not yet visited, and when all have been it
 * waits before the next round. It keeps harvesting where it stands meanwhile.
 */
final class FarmRound {

    private static final long NOTHING_FOR = 2500;
    /** Near enough to a place to be at it. */
    private static final double AT = 2.5;

    private final List<FarmSpot> left = new ArrayList<FarmSpot>();
    private FarmSpot going;
    private boolean begun;
    private long idleSince, restUntil;

    void forget() {
        if (going != null && PathWalker.onErrand()) {
            PathWalker.stop();
        }
        going = null;
        left.clear();
        begun = false;
        idleSince = restUntil = 0;
    }

    /** Where it is walking to, or null. */
    String goingTo() {
        return going == null ? null : going.name;
    }

    /** True while the walk has the keys, and Farm Bot must keep off them. */
    boolean walking(Minecraft mc) {
        if (going == null) {
            return false;
        }
        if (PathWalker.isActive()) {
            return true;
        }
        PathWalker.End how = PathWalker.end();
        String name = going.name;
        going = null;
        idleSince = 0;
        if (how == PathWalker.End.STUCK) {
            Toasts.say("§e[Farm Bot] Kan ikke komme til " + name + ". Er døren åben?");
        } else if (how == PathWalker.End.STOPPED) {
            // Hit, a menu, or another bot: the walk was called off, so this is too.
            CelleConfig c = MassiveOsFreakyAddons.config;
            c.farmBotEnabled = false;
            c.save();
            Toasts.say("§c[Farm Bot] Stoppet på vej til " + name + ".");
        }
        return false;
    }

    void busy() {
        idleSince = 0;
    }

    /** Called while there is nothing to do here. */
    void idle(Minecraft mc, long now) {
        List<FarmSpot> all = spots(mc);
        if (!on() || all.size() < 2) {
            begun = false;
            return;
        }
        if (idleSince == 0) {
            idleSince = now;
        }
        if (now - idleSince < NOTHING_FOR || !mc.thePlayer.onGround || now < restUntil) {
            return;
        }
        if (!begun || restUntil > 0) {
            begun = true;
            restUntil = 0;
            left.clear();
            left.addAll(all);
        }
        left.retainAll(all); // one may have been taken off the list
        FarmSpot next = null;
        for (FarmSpot s : new ArrayList<FarmSpot>(left)) {
            double d = dist(mc, s);
            if (d < AT) {
                left.remove(s); // here, and done
            } else if (next == null || d < dist(mc, next)) {
                next = s;
            }
        }
        if (next == null) {
            restUntil = now + pause() * 60000L;
            return;
        }
        left.remove(next);
        going = next;
        PathWalker.errandTo(next.pos());
    }

    private static boolean on() {
        return !Boolean.FALSE.equals(MassiveOsFreakyAddons.config.farmTravel);
    }

    static int pause() {
        int m = MassiveOsFreakyAddons.config.farmPauseMinutes;
        return m <= 0 ? 5 : m;
    }

    private static double dist(Minecraft mc, FarmSpot s) {
        double dx = s.x + 0.5 - mc.thePlayer.posX, dy = s.y - mc.thePlayer.posY, dz = s.z + 0.5 - mc.thePlayer.posZ;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The places in this world. */
    private static List<FarmSpot> spots(Minecraft mc) {
        List<FarmSpot> out = new ArrayList<FarmSpot>();
        String server = CelleScanner.server();
        for (FarmSpot s : MassiveOsFreakyAddons.config.farmSpots) {
            if (s.dimension == mc.thePlayer.dimension && server.equals(s.server)) {
                out.add(s);
            }
        }
        return out;
    }

    static void addHere() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        for (FarmSpot s : spots(mc)) {
            if (dist(mc, s) < AT) {
                Toasts.say("§e[Farm Bot] Du står allerede ved " + s.name + ".");
                return;
            }
        }
        BlockPos p = Pathfinder.startCell(mc.theWorld, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        CelleConfig c = MassiveOsFreakyAddons.config;
        String name = free(near(mc), c.farmSpots);
        c.farmSpots.add(new FarmSpot(name, p, mc.thePlayer.dimension, CelleScanner.server()));
        c.save();
        Toasts.say("§a[Farm Bot] " + name + " er tilføjet.");
    }

    /** The id of the celle whose sign is nearest, or "" with none within ten blocks. */
    private static String near(Minecraft mc) {
        String best = "";
        double bestD = 100;
        for (java.util.Map.Entry<String, CellePositions.Entry> e : CellePositions.snapshot().entrySet()) {
            CellePositions.Entry c = e.getValue();
            double dx = c.x + 0.5 - mc.thePlayer.posX, dy = c.y - mc.thePlayer.posY, dz = c.z + 0.5 - mc.thePlayer.posZ;
            double d = dx * dx + dy * dy + dz * dz;
            if (c.placed() && c.dimension == mc.thePlayer.dimension && d < bestD) {
                bestD = d;
                best = c.displayId == null ? e.getKey() : c.displayId;
            }
        }
        return best;
    }

    /** A name nobody has yet: "C61", "C61 (2)", or "Sted 1". */
    static String free(String celle, List<FarmSpot> taken) {
        for (int n = 1; ; n++) {
            String name = celle.isEmpty() ? "Sted " + n : n == 1 ? celle : celle + " (" + n + ")";
            boolean used = false;
            for (FarmSpot s : taken) {
                used |= name.equals(s.name);
            }
            if (!used) {
                return name;
            }
        }
    }

    static List<String> names() {
        List<String> out = new ArrayList<String>();
        for (FarmSpot s : MassiveOsFreakyAddons.config.farmSpots) {
            out.add(s.name);
        }
        return out;
    }

    static void remove(String name) {
        CelleConfig c = MassiveOsFreakyAddons.config;
        for (FarmSpot s : new ArrayList<FarmSpot>(c.farmSpots)) {
            if (s.name.equals(name)) {
                c.farmSpots.remove(s);
            }
        }
        c.save();
    }
}
