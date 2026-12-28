package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.world.IWorldAccess;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class PlayerLogger {

    public static final PlayerLogger INSTANCE = new PlayerLogger();

    private static final long EXPIRATION_TIME = 15 * 60 * 1000; // 15 minutes
    /** Where players were last seen, kept until the server says they left. */
    private static final int MAX_LAST_KNOWN = 200;
    private final Map<String, PendingCheck> lastKnown = new java.util.LinkedHashMap<String, PendingCheck>();
    private static final double LABEL_SCALE = 0.02666667F;

    public static class LogoutMarker {
        public final String name;
        public final UUID uuid;
        public final double x, y, z;
        public final AxisAlignedBB boundingBox;
        public final long timestamp;
        /** Seen gone from the tab list, so being in it again means they are back. */
        boolean goneFromTab;
        /** The player as last seen, kept still: skin, armour and what they held. Null when never seen. */
        EntityPlayer body;
        /** Health as they left, golden hearts included, or -1 when it was never seen. */
        float health = -1f;

        public LogoutMarker(String name, UUID uuid, double x, double y, double z, AxisAlignedBB boundingBox) {
            this.name = name;
            this.uuid = uuid;
            this.x = x;
            this.y = y;
            this.z = z;
            this.boundingBox = boundingBox;
            this.timestamp = System.currentTimeMillis();
        }
    }

    public static class PendingCheck {
        public final String name;
        public final UUID uuid;
        public final double x, y, z;
        public final AxisAlignedBB boundingBox;
        public final long timestamp;
        EntityPlayer body;

        public PendingCheck(String name, UUID uuid, double x, double y, double z, AxisAlignedBB boundingBox) {
            this.name = name;
            this.uuid = uuid;
            this.x = x;
            this.y = y;
            this.z = z;
            this.boundingBox = boundingBox;
            this.timestamp = System.currentTimeMillis();
        }
    }

    public static class PlayerSnapshot {
        public final String name;
        public final double x, y, z;
        public final AxisAlignedBB boundingBox;
        EntityPlayer body;

        public PlayerSnapshot(String name, double x, double y, double z, AxisAlignedBB boundingBox) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.boundingBox = boundingBox;
        }
    }

    private final List<LogoutMarker> markers = new ArrayList<LogoutMarker>();
    private final List<PendingCheck> pendingChecks = new ArrayList<PendingCheck>();
    private final Set<UUID> realPlayers = new HashSet<UUID>();
    private final Set<UUID> lastPlayers = new HashSet<UUID>();
    private final Map<UUID, PlayerSnapshot> playerSnapshots = new HashMap<UUID, PlayerSnapshot>();
    /** What each player has on and in hand, and their skin, kept while they are in sight. */
    private final Map<UUID, Gear> gear = new HashMap<UUID, Gear>();

    /** Held item (0) and armour (1 to 4), as copies, and the skin: all that a logout marker shows. */
    static final class Gear {
        final ItemStack[] stacks = new ItemStack[5];
        long dressedAt;
        float health = -1f, max = 20f;
        net.minecraft.util.ResourceLocation skin;
        boolean slim;
    }

    /**
     * Keep a player's gear and skin up to date. Empty-handed and bare for a
     * moment just before they go is kept out: a server that takes the gear off
     * somebody who logs out would otherwise leave them bare on the marker.
     */
    private void dress(EntityPlayer p) {
        Gear g = gear.get(p.getUniqueID());
        if (g == null) {
            g = new Gear();
            gear.put(p.getUniqueID(), g);
        }
        if (p.getHealth() > 0f) {
            g.health = p.getHealth() + p.getAbsorptionAmount();
            g.max = p.getMaxHealth();
        }
        long now = System.currentTimeMillis();
        boolean any = false;
        for (int i = 0; i < 5; i++) {
            any |= p.getEquipmentInSlot(i) != null;
        }
        if (any || now - g.dressedAt > 5000L) {
            for (int i = 0; i < 5; i++) {
                ItemStack on = p.getEquipmentInSlot(i);
                if (!ItemStack.areItemStacksEqual(on, g.stacks[i])) {
                    g.stacks[i] = ItemStack.copyItemStack(on);
                }
            }
            if (any) {
                g.dressedAt = now;
            }
        }
        if (p instanceof net.minecraft.client.entity.AbstractClientPlayer
                && ((net.minecraft.client.entity.AbstractClientPlayer) p).hasSkin()) {
            g.skin = ((net.minecraft.client.entity.AbstractClientPlayer) p).getLocationSkin();
            g.slim = "slim".equals(((net.minecraft.client.entity.AbstractClientPlayer) p).getSkinType());
        }
    }

    /**
     * The player as the marker shows them: a copy that stands still where they
     * left, in their skin, gear and pose. The copy, not the player, because the
     * player is gone from the tab list and with that from their own skin.
     */
    private EntityPlayer still(EntityPlayer body, String name, UUID uuid, double x, double y, double z) {
        Minecraft mc = Minecraft.getMinecraft();
        Gear g = gear.get(uuid);
        if (mc.theWorld == null || (g == null && body == null)) {
            return body;
        }
        try {
            net.minecraft.util.ResourceLocation skin = g != null && g.skin != null ? g.skin
                    : body instanceof net.minecraft.client.entity.AbstractClientPlayer
                    ? ((net.minecraft.client.entity.AbstractClientPlayer) body).getLocationSkin()
                    : net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin(uuid);
            PlayerModelRenderer.FakeSkinPlayer copy = new PlayerModelRenderer.FakeSkinPlayer(mc.theWorld,
                    new com.mojang.authlib.GameProfile(uuid, name), skin, g != null && g.slim);
            copy.setPosition(x, y, z);
            copy.lastTickPosX = copy.prevPosX = x;
            copy.lastTickPosY = copy.prevPosY = y;
            copy.lastTickPosZ = copy.prevPosZ = z;
            if (body != null) {
                copy.rotationYaw = copy.prevRotationYaw = body.rotationYaw;
                copy.renderYawOffset = copy.prevRenderYawOffset = body.renderYawOffset;
                copy.rotationYawHead = copy.prevRotationYawHead = body.rotationYawHead;
                copy.rotationPitch = copy.prevRotationPitch = body.rotationPitch;
                copy.setSneaking(body.isSneaking());
            }
            for (int i = 0; i < 5; i++) {
                ItemStack on = g != null ? g.stacks[i] : body.getEquipmentInSlot(i);
                copy.setCurrentItemOrArmor(i, ItemStack.copyItemStack(on));
            }
            if (g != null && g.health > 0f) {
                copy.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.maxHealth).setBaseValue(Math.max(1f, g.max));
                copy.setHealth(Math.min(g.health, g.max));
            }
            return copy;
        } catch (RuntimeException e) {
            return body;
        }
    }

    /**
     * Leaves the server announced before this client noticed the entity go.
     *
     * Which is the normal way round, and the reason logouts in plain sight were
     * being missed. The chat packet is handled the moment it arrives; the entity
     * is only missed on the next client tick, when the player list is diffed. So
     * the announcement almost always won the race, found no remembered position,
     * and dropped the logout on the floor. The only case that ever worked was
     * somebody who had walked out of render distance first.
     *
     * A name lands here when the announcement arrives with nowhere to put it,
     * and the removal that follows a moment later picks it up.
     */
    private final Map<String, Long> announcedLeaves = new HashMap<String, Long>();

    /** When this client last arrived in a world. See {@link #WORLD_SETTLE_MS}. */
    private volatile long worldLoadedAt = 0L;

    /** How long an announced leave waits for its entity to disappear. */
    private static final long LEAVE_PAIRING_MS = 10000L;

    /**
     * How long to wait before deciding a vanished player really logged out.
     *
     * The entity going away and the tab list being updated are separate packets
     * and do not arrive together, so an immediate answer reads a tab list that
     * has not caught up yet.
     */
    private static final long CONFIRM_DELAY_MS = 1200L;

    /**
     * How long after arriving in a world to ignore players vanishing.
     *
     * Changing world drops every entity at once and positions have not synced
     * yet, which in the debug log produced one marker at 0.5, 68, 0.5 with a
     * distance of zero, followed by a crowd of players "vanishing" nine hundred
     * blocks away. None of it was a logout.
     */
    private static final long WORLD_SETTLE_MS = 5000L;

    /**
     * How close a player has to be, when their entity vanishes, for it to count
     * as a logout rather than them simply going out of range.
     *
     * The server stops sending a player's entity somewhere around 48 blocks out,
     * so somebody walking away always disappears near that boundary. Vanishing
     * well inside it is not something walking can do. Thirty two leaves a wide
     * margin below the tracking range while still covering anyone in sight.
     */
    private static final double LOGOUT_RADIUS = 32.0;

    public static void clearLogouts() {
        synchronized (INSTANCE.markers) {
            INSTANCE.markers.clear();
        }
        // The queued vanishings too. Clearing the boxes and then having one
        // appear a second later, from a check already in flight, would look
        // like the button had not worked.
        synchronized (INSTANCE.pendingChecks) {
            INSTANCE.pendingChecks.clear();
        }
    }

    /** How many logout boxes are showing. */
    public static int markerCount() {
        synchronized (INSTANCE.markers) {
            return INSTANCE.markers.size();
        }
    }

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (event.world.isRemote) {
            worldLoadedAt = System.currentTimeMillis();
            synchronized (markers) {
                markers.clear();
            }
            synchronized (pendingChecks) {
                pendingChecks.clear();
            }
            synchronized (realPlayers) {
                realPlayers.clear();
            }
            synchronized (lastPlayers) {
                lastPlayers.clear();
            }
            synchronized (playerSnapshots) {
                playerSnapshots.clear();
                synchronized (gear) {
                    gear.clear();
                }
            }
            synchronized (announcedLeaves) {
                announcedLeaves.clear();
            }
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (event.world.isRemote) {
            synchronized (markers) {
                markers.clear();
            }
            synchronized (pendingChecks) {
                pendingChecks.clear();
            }
            synchronized (realPlayers) {
                realPlayers.clear();
            }
            synchronized (lastPlayers) {
                lastPlayers.clear();
            }
            synchronized (playerSnapshots) {
                playerSnapshots.clear();
                synchronized (gear) {
                    gear.clear();
                }
            }
            synchronized (announcedLeaves) {
                announcedLeaves.clear();
            }
        }
    }

    private void handlePlayerAdded(EntityPlayer entity) {
        UUID uuid = entity.getUniqueID();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getNetHandler() != null && mc.getNetHandler().getPlayerInfo(uuid) != null) {
            synchronized (realPlayers) {
                realPlayers.add(uuid);
            }
        }

        synchronized (markers) {
            Iterator<LogoutMarker> it = markers.iterator();
            while (it.hasNext()) {
                LogoutMarker marker = it.next();
                if (marker.uuid.equals(uuid)) {
                    back(marker);
                    it.remove();
                    break;
                }
            }
        }
    }

    /**
     * A player's entity went away. That is not a disconnect.
     *
     * It happens every time somebody walks out of render distance, and this used
     * to report those as logouts. The tab list was meant to tell the two apart,
     * but this server drops distant players out of tab as well, so it confirmed
     * the false ones instead of filtering them. The only thing that reliably
     * means "disconnected" is the server saying so in chat, so the position is
     * remembered here and nothing is reported until that arrives.
     */
    /**
     * A player's entity went away, which is not by itself a disconnect.
     *
     * It was meant to be settled by the server announcing the leave in chat, but
     * this server has that turned off, so nothing ever confirmed a logout and no
     * marker was ever placed. Chat is still honoured below in case it comes
     * back; what decides it now is what the client can see for itself.
     *
     * Two things separate a logout from somebody walking off. **Distance:** the
     * server stops tracking a player's entity around 48 blocks out, so walking
     * away makes them vanish near that edge, never at ten blocks in plain sight.
     * **The tab list:** somebody still listed is still online, whatever their
     * entity is doing, so that is a reliable no.
     *
     * Neither is read immediately. The entity and the tab list arrive in
     * separate packets, so the call waits {@link #CONFIRM_DELAY_MS} and then
     * looks.
     */
    private void handlePlayerRemoved(UUID uuid, PlayerSnapshot snapshot) {
        /* If the server already said this one left, the entity going away is the
           other half of the same event and the marker can be placed now. This is
           the ordering that actually happens on a disconnect in plain sight. */
        Long announced;
        synchronized (announcedLeaves) {
            announced = announcedLeaves.remove(snapshot.name.toLowerCase());
        }
        if (announced != null
                && System.currentTimeMillis() - announced.longValue() <= LEAVE_PAIRING_MS) {
            addMarker(snapshot.name, uuid, snapshot.x, snapshot.y, snapshot.z, snapshot.boundingBox, snapshot.body);
            return;
        }

        /* Only ever a real player. NPCs are player shaped entities that are not
           on the server's player list, and one despawning a few blocks away
           looks exactly like a logout to everything below. */
        boolean isReal;
        synchronized (realPlayers) {
            isReal = realPlayers.contains(uuid);
        }

        // Close enough that walking cannot explain it. Hold it for a moment and
        // let the tab list have the final say.
        Minecraft mc = Minecraft.getMinecraft();
        double dist = mc.thePlayer == null ? -1.0
                : mc.thePlayer.getDistance(snapshot.x, snapshot.y, snapshot.z);
        boolean settling = worldLoadedAt > 0L
                && System.currentTimeMillis() - worldLoadedAt < WORLD_SETTLE_MS;

        if (!settling && isReal && mc.thePlayer != null
                && dist <= LOGOUT_RADIUS) {
            synchronized (pendingChecks) {
                PendingCheck check = new PendingCheck(snapshot.name, uuid,
                        snapshot.x, snapshot.y, snapshot.z, snapshot.boundingBox);
                check.body = snapshot.body;
                pendingChecks.add(check);
            }
            return;
        }

        /* Far enough out that they were probably just leaving tracking range.
           Remember where they were, in case a leave message ever does arrive. */
        synchronized (lastKnown) {
            PendingCheck seen = new PendingCheck(
                    snapshot.name, uuid, snapshot.x, snapshot.y, snapshot.z, snapshot.boundingBox);
            seen.body = snapshot.body;
            lastKnown.put(snapshot.name.toLowerCase(), seen);
            while (lastKnown.size() > MAX_LAST_KNOWN) {
                lastKnown.remove(lastKnown.keySet().iterator().next());
            }
        }
    }

    /**
     * Chat lines that mean somebody actually left. Kept broad because servers
     * word this differently, and matched against the plain text with the colour
     * codes stripped.
     */
    /**
     * Anything a server puts in front of the name: the plus or minus marker and
     * any number of rank tags.
     *
     * These stay anchored to the start of the line on purpose. Letting the name
     * float anywhere would match somebody typing "haha Otto forlod spillet" in
     * public chat and plant a marker on a player who is still standing there.
     */
    private static final String PREFIX = "^(?:[+\\-]\\s*)?(?:\\[[^\\]]*\\]\\s*)*";

    private static final java.util.regex.Pattern[] LEAVE_PATTERNS = {
            java.util.regex.Pattern.compile(PREFIX + "([A-Za-z0-9_]{3,16}) (?:har )?forlod spillet"),
            java.util.regex.Pattern.compile(PREFIX + "([A-Za-z0-9_]{3,16}) har forladt spillet"),
            java.util.regex.Pattern.compile(PREFIX + "([A-Za-z0-9_]{3,16}) (?:left the game|left the server|disconnected)"),
            java.util.regex.Pattern.compile(PREFIX + "([A-Za-z0-9_]{3,16}) gik offline"),
            // The bare "[-] Name" form. The marker is required here, unlike the
            // patterns above: without it this matches any single word somebody
            // types in chat and buries a marker under a player who never left.
            java.util.regex.Pattern.compile(
                    "^(?:\\[-\\]|-)\\s*(?:\\[[^\\]]*\\]\\s*)*([A-Za-z0-9_]{3,16})\\s*$"),
    };

    /** The matching join lines, so a rejoin clears the marker. */
    private static final java.util.regex.Pattern[] JOIN_PATTERNS = {
            java.util.regex.Pattern.compile(PREFIX + "([A-Za-z0-9_]{3,16}) (?:kom ind i spillet|joined the game|joined the server|gik online)"),
            java.util.regex.Pattern.compile("^\\[\\+\\]\\s*(?:\\[[^\\]]*\\]\\s*)*([A-Za-z0-9_]{3,16})\\s*$"),
    };

    /** The username in a leave line, or null when the line is not one. */
    static String usernameFromLeave(String plain) {
        return firstMatch(plain, LEAVE_PATTERNS);
    }

    /** The username in a join line, or null when the line is not one. */
    static String usernameFromJoin(String plain) {
        return firstMatch(plain, JOIN_PATTERNS);
    }

    private static String firstMatch(String plain, java.util.regex.Pattern[] patterns) {
        if (plain == null) {
            return null;
        }
        String t = plain.trim();
        if (t.isEmpty()) {
            return null;
        }
        for (java.util.regex.Pattern pat : patterns) {
            java.util.regex.Matcher m = pat.matcher(t);
            if (m.find()) {
                return m.group(1);
            }
        }
        return null;
    }

    /**
     * The server telling us somebody left. This is the only thing that produces
     * a logout marker now.
     */
    @SubscribeEvent
    public void onChat(net.minecraftforge.client.event.ClientChatReceivedEvent event) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (cfg == null || !cfg.playerLoggerEnabled || event.message == null) {
            return;
        }
        String plain = net.minecraft.util.EnumChatFormatting
                .getTextWithoutFormattingCodes(event.message.getUnformattedText());

        String left = usernameFromLeave(plain);
        if (left != null) {
            /* The entity is usually still standing there at this point, because
               the announcement beats the tick that notices it go. That makes the
               live entity both the first place to look and the most accurate: it
               is where they were standing as they left, not where they were when
               they last drifted out of range. */
            EntityPlayer live = findLivePlayer(left);
            if (live != null) {
                addMarker(live.getName(), live.getUniqueID(), live.posX, live.posY, live.posZ,
                        live.getEntityBoundingBox(), live);
                return;
            }

            PendingCheck seen;
            synchronized (lastKnown) {
                seen = lastKnown.remove(left.toLowerCase());
            }
            if (seen != null) {
                // They had already walked out of render distance. Older position,
                // but still worth a marker.
                addMarker(seen.name, seen.uuid, seen.x, seen.y, seen.z, seen.boundingBox, seen.body);
                return;
            }

            // Nothing to place yet. Hold the name so the removal a moment from
            // now can finish the job instead of being thrown away.
            synchronized (announcedLeaves) {
                announcedLeaves.put(left.toLowerCase(), Long.valueOf(System.currentTimeMillis()));
            }
            return;
        }

        String joined = usernameFromJoin(plain);
        if (joined != null) {
            synchronized (markers) {
                Iterator<LogoutMarker> it = markers.iterator();
                while (it.hasNext()) {
                    LogoutMarker marker = it.next();
                    if (marker.name.equalsIgnoreCase(joined)) {
                        back(marker);
                        it.remove();
                        break;
                    }
                }
            }
        }
    }

    /**
     * Settles the vanishings that were close enough to be suspicious.
     *
     * Still in the tab list means still online, so that is thrown away. So is
     * anyone whose entity came back, which is what a brief chunk reload looks
     * like. What is left vanished in plain sight and is not on the server any
     * more, and that is a logout.
     */
    private void confirmPendingLogouts() {
        List<PendingCheck> ready = new ArrayList<PendingCheck>();
        long now = System.currentTimeMillis();
        synchronized (pendingChecks) {
            Iterator<PendingCheck> it = pendingChecks.iterator();
            while (it.hasNext()) {
                PendingCheck c = it.next();
                if (now - c.timestamp >= CONFIRM_DELAY_MS) {
                    ready.add(c);
                    it.remove();
                }
            }
        }
        if (ready.isEmpty()) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        for (PendingCheck c : ready) {
            if (mc.getNetHandler() == null) {
                continue;
            }
            boolean inTab = mc.getNetHandler().getPlayerInfo(c.uuid) != null;
            boolean backInWorld = findLivePlayer(c.name) != null;

            // Listed means online. Nothing else needs checking.
            if (inTab || backInWorld) {
                continue;
            }
            addMarker(c.name, c.uuid, c.x, c.y, c.z, c.boundingBox, c.body);
        }
    }

    /** The loaded entity for this username, or null when they are out of range. */
    private static EntityPlayer findLivePlayer(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || name == null) {
            return null;
        }
        for (Object obj : mc.theWorld.playerEntities) {
            if (!(obj instanceof EntityPlayer)) {
                continue;
            }
            EntityPlayer p = (EntityPlayer) obj;
            if (p != mc.thePlayer && name.equalsIgnoreCase(p.getName())) {
                return p;
            }
        }
        return null;
    }

    private void addMarker(String name, UUID uuid, double x, double y, double z, AxisAlignedBB box, EntityPlayer body) {
        synchronized (markers) {
            for (LogoutMarker marker : markers) {
                if (marker.uuid.equals(uuid)) {
                    return;
                }
            }
            LogoutMarker made = new LogoutMarker(name, uuid, x, y, z, box);
            synchronized (gear) {
                Gear g = gear.get(uuid);
                made.health = g == null ? -1f : g.health;
                made.body = still(body, name, uuid, x, y, z);
            }
            markers.add(made);
        }
        // Remove from realPlayers list as they have officially logged out
        synchronized (realPlayers) {
            realPlayers.remove(uuid);
        }
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        Minecraft mc = Minecraft.getMinecraft();
        if (cfg != null && cfg.loggerLeft && mc.thePlayer != null) {
            Toasts.show("Logget af", name + "  " + Math.round(mc.thePlayer.getDistance(x, y, z)) + " m");
        }
    }

    /** Somebody with a box is on the server again. */
    private static void back(LogoutMarker marker) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (cfg != null && cfg.loggerBack) {
            Toasts.show("Online igen", marker.name + "  væk i " + since(System.currentTimeMillis() - marker.timestamp));
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (cfg != null && cfg.loggerSound && mc.thePlayer != null && (mc.thePlayer.getDistance(marker.x, marker.y, marker.z) <= NEAR
                || lookedAt(marker, SEEN) >= 0)) {
            sounds++;
            mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.create(
                    new net.minecraft.util.ResourceLocation("random.levelup"), 1.3f));
        }
    }

    /** Blocks from a figure that is near, and how far off one still counts as looked at. */
    private static final double NEAR = 12, SEEN = 64;
    private static final double REACH = 5;
    static int sounds; // played since the game started

    /** How far along your view this figure is, or -1 when you do not look at it. */
    private static double lookedAt(LogoutMarker m, double range) {
        Minecraft mc = Minecraft.getMinecraft();
        net.minecraft.util.Vec3 eye = mc.thePlayer.getPositionEyes(1f), look = mc.thePlayer.getLook(1f);
        AxisAlignedBB box = boxOf(m).expand(0.1, 0.1, 0.1);
        if (box.isVecInside(eye)) {
            return 0;
        }
        net.minecraft.util.MovingObjectPosition hit = box.calculateIntercept(eye,
                eye.addVector(look.xCoord * range, look.yCoord * range, look.zCoord * range));
        return hit == null ? -1 : hit.hitVec.distanceTo(eye);
    }

    /** Where they stood. One the size of a player when that was never seen. */
    private static AxisAlignedBB boxOf(LogoutMarker m) {
        return m.boundingBox != null ? m.boundingBox
                : new AxisAlignedBB(m.x - 0.3, m.y, m.z - 0.3, m.x + 0.3, m.y + 1.8, m.z + 0.3);
    }

    /** The figures there are to aim at. */
    static List<EntityPlayer> figures() {
        List<EntityPlayer> out = new ArrayList<EntityPlayer>();
        if (MassiveOsFreakyAddons.config.playerLoggerEnabled) {
            synchronized (INSTANCE.markers) {
                for (LogoutMarker m : INSTANCE.markers) {
                    if (m.body != null) {
                        out.add(m.body);
                    }
                }
            }
        }
        return out;
    }

    static boolean isFigure(Entity e) {
        return e != null && figures().contains(e);
    }

    /** Shift + right-click on a figure is Spiller Info, as it is on somebody who is there. */
    @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
    public void onUse(net.minecraftforge.event.entity.player.PlayerInteractEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (e.action == net.minecraftforge.event.entity.player.PlayerInteractEvent.Action.LEFT_CLICK_BLOCK || e.entityPlayer != mc.thePlayer
                || !cfg.playerLoggerEnabled || !Boolean.TRUE.equals(cfg.playerInfoEnabled) || !mc.thePlayer.isSneaking()) {
            return;
        }
        net.minecraft.util.MovingObjectPosition at = mc.objectMouseOver;
        if (at != null && at.typeOfHit == net.minecraft.util.MovingObjectPosition.MovingObjectType.ENTITY) {
            return;
        }
        // Not through a wall: what stands in front is what is clicked.
        double best = at == null || at.typeOfHit != net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK ? REACH
                : Math.min(REACH, at.hitVec.distanceTo(mc.thePlayer.getPositionEyes(1f)));
        LogoutMarker who = null;
        synchronized (markers) {
            for (LogoutMarker m : markers) {
                double far = lookedAt(m, REACH);
                if (far >= 0 && far <= best) {
                    best = far;
                    who = m;
                }
            }
        }
        if (who != null) {
            e.setCanceled(true);
            PlayerInfo.openGone(who);
        }
    }

    /** "8.5❤", or nothing when it was never seen. */
    static String hearts(LogoutMarker m) {
        return m.health <= 0f ? "" : Hearts.amount(m.health);
    }

    /** "4m", "1t 20m". */
    static String since(long ms) {
        long m = Math.max(0L, ms) / 60000L;
        return m < 60L ? m + "m" : m / 60L + "t " + m % 60L + "m";
    }

    /** The names with a box, newest first. */
    static List<String> names() {
        List<String> out = new ArrayList<String>();
        synchronized (INSTANCE.markers) {
            for (int i = INSTANCE.markers.size() - 1; i >= 0; i--) {
                out.add(INSTANCE.markers.get(i).name);
            }
        }
        return out;
    }

    static String note(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        synchronized (INSTANCE.markers) {
            for (LogoutMarker m : INSTANCE.markers) {
                if (m.name.equals(name)) {
                    String far = mc.thePlayer == null ? "" : ", " + Math.round(mc.thePlayer.getDistance(m.x, m.y, m.z)) + " m";
                    return since(System.currentTimeMillis() - m.timestamp) + " siden" + far + (m.health <= 0f ? "" : ", " + hearts(m));
                }
            }
        }
        return "";
    }

    static void forget(String name) {
        synchronized (INSTANCE.markers) {
            Iterator<LogoutMarker> it = INSTANCE.markers.iterator();
            while (it.hasNext()) {
                if (it.next().name.equals(name)) {
                    it.remove();
                }
            }
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !MassiveOsFreakyAddons.config.playerLoggerEnabled) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.getNetHandler() == null) {
            synchronized (lastPlayers) {
                lastPlayers.clear();
            }
            synchronized (playerSnapshots) {
                playerSnapshots.clear();
                synchronized (gear) {
                    gear.clear();
                }
            }
            return;
        }

        // 1. Gather all active player UUIDs and update snapshots
        Set<UUID> currentPlayers = new HashSet<UUID>();
        List<EntityPlayer> addedPlayers = new ArrayList<EntityPlayer>();

        for (Object obj : mc.theWorld.playerEntities) {
            if (obj instanceof EntityPlayer) {
                EntityPlayer p = (EntityPlayer) obj;
                if (p == mc.thePlayer) continue;
                UUID uuid = p.getUniqueID();
                currentPlayers.add(uuid);

                // Update snapshot
                synchronized (playerSnapshots) {
                    PlayerSnapshot shot = new PlayerSnapshot(p.getName(), p.posX, p.posY, p.posZ, p.getEntityBoundingBox());
                    shot.body = p;
                    playerSnapshots.put(uuid, shot);
                }
                synchronized (gear) {
                    dress(p);
                }

                /* Kept up to date rather than decided once when the entity
                   appeared. The tab list is not always populated at that moment,
                   and a player missed then was treated as an NPC for as long as
                   they stayed in sight. */
                if (mc.getNetHandler() != null && mc.getNetHandler().getPlayerInfo(uuid) != null) {
                    synchronized (realPlayers) {
                        realPlayers.add(uuid);
                    }
                }

                synchronized (lastPlayers) {
                    if (!lastPlayers.contains(uuid)) {
                        addedPlayers.add(p);
                    }
                }
            }
        }

        // 2. Detect removed players
        List<UUID> removedPlayerUuids = new ArrayList<UUID>();
        synchronized (lastPlayers) {
            for (UUID uuid : lastPlayers) {
                if (!currentPlayers.contains(uuid)) {
                    removedPlayerUuids.add(uuid);
                }
            }
        }

        // 3. Process removals (logouts / went out of render distance)
        for (UUID uuid : removedPlayerUuids) {
            PlayerSnapshot snapshot;
            synchronized (playerSnapshots) {
                snapshot = playerSnapshots.remove(uuid);
            }
            if (snapshot != null) {
                handlePlayerRemoved(uuid, snapshot);
            }
        }

        // 4. Process additions (logins / entered render distance)
        for (EntityPlayer p : addedPlayers) {
            handlePlayerAdded(p);
        }

        // 5. Update lastPlayers
        synchronized (lastPlayers) {
            lastPlayers.clear();
            lastPlayers.addAll(currentPlayers);
        }

        // Periodically verify and cache active players from the tab list to ensure
        // they are marked as real players (helps cover cases where the tab list entry
        // is received shortly after the player entity is loaded).
        for (Object obj : mc.theWorld.playerEntities) {
            if (obj instanceof EntityPlayer && obj != mc.thePlayer) {
                EntityPlayer p = (EntityPlayer) obj;
                if (mc.getNetHandler().getPlayerInfo(p.getUniqueID()) != null) {
                    synchronized (realPlayers) {
                        realPlayers.add(p.getUniqueID());
                    }
                }
            }
        }

        long now = System.currentTimeMillis();

        // Last-known positions are not kept forever, or a player who left while
        // we were away would be reported the moment their name came up.
        synchronized (lastKnown) {
            Iterator<Map.Entry<String, PendingCheck>> it = lastKnown.entrySet().iterator();
            while (it.hasNext()) {
                if (now - it.next().getValue().timestamp > EXPIRATION_TIME) {
                    it.remove();
                }
            }
        }

        confirmPendingLogouts();

        // An announced leave whose entity never went away. Either they were out
        // of range the whole time or the name was not a real player, and either
        // way it must not sit waiting to attach itself to somebody later.
        synchronized (announcedLeaves) {
            Iterator<Map.Entry<String, Long>> it = announcedLeaves.entrySet().iterator();
            while (it.hasNext()) {
                if (now - it.next().getValue().longValue() > LEAVE_PAIRING_MS) {
                    it.remove();
                }
            }
        }

        long keep = Math.max(5, MassiveOsFreakyAddons.config.loggerKeepMinutes) * 60000L;
        synchronized (markers) {
            Iterator<LogoutMarker> it = markers.iterator();
            while (it.hasNext()) {
                LogoutMarker marker = it.next();
                // Out of the tab list and then in it again: back on the server, wherever they are.
                boolean listed = mc.getNetHandler().getPlayerInfo(marker.uuid) != null;
                if (!listed) {
                    marker.goneFromTab = true;
                } else if (marker.goneFromTab) {
                    back(marker);
                    it.remove();
                    continue;
                }
                if (now - marker.timestamp > keep) {
                    it.remove();
                }
            }
        }
    }

    @SubscribeEvent
    public void onRenderWorld(RenderWorldLastEvent event) {
        if (!MassiveOsFreakyAddons.config.playerLoggerEnabled) {
            return;
        }

        List<LogoutMarker> activeMarkers;
        synchronized (markers) {
            if (markers.isEmpty()) return;
            activeMarkers = new ArrayList<LogoutMarker>(markers);
        }

        Minecraft mc = Minecraft.getMinecraft();
        Entity viewer = MassiveOsFreakyAddons.renderViewer();
        if (viewer == null) return;

        float pt = event.partialTicks;
        double px = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * pt;
        double py = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * pt;
        double pz = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * pt;

        GlStateManager.pushMatrix();
        GlStateManager.translate(-px, -py, -pz);
        GlStateManager.disableLighting();
        GlStateManager.disableTexture2D();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);

        FontRenderer fr = FontGl.now();
        RenderManager rm = mc.getRenderManager();
        long now = System.currentTimeMillis();
        StrokesGl own = Marks.live.own(Mark.LOGGER) ? new StrokesGl() : null;

        for (LogoutMarker marker : activeMarkers) {
            /* A missing bounding box used to mean nothing was drawn at all, which
               is the wrong way round: the whole point of the marker is to show
               the spot. One the size of a player is built around the position
               instead. */
            AxisAlignedBB box = boxOf(marker);

            // The player as they stood, like the figure ESP: skin, armour and what
            // they held, seen through walls. A box only when they were never seen.
            boolean figure = marker.body != null && EspModels.drawStill(mc, marker.body, marker.x, marker.y, marker.z, pt);
            if (own != null) {
                own.pen.box(Mark.LOGGER, box.minX - px, box.minY - py, box.minZ - pz, box.maxX - px, box.maxY - py, box.maxZ - pz,
                        ThemeKey.LOGOUT.get(), 0.95F, 2.5F, Marks.live.fill(Mark.LOGGER, figure ? 0f : 0.16F));
            } else if (!figure) {
                // Solid enough to read as a box rather than a wireframe:
                // faint faces for the volume, a bright edge for the shape.
                drawFilledBox(box, ThemeKey.LOGOUT.get(), 0.16F);
                drawOutlinedBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                        ThemeKey.LOGOUT.get(), 0.95F);
            }

            long elapsedMin = (now - marker.timestamp) / 60000;
            String elapsedStr = elapsedMin == 0 ? Lang.t("lige nu") : Lang.t(since(now - marker.timestamp) + " siden");
            String label = marker.name + " (" + elapsedStr + ")" + (marker.health <= 0f ? "" : "  " + hearts(marker));

            drawLabel(fr, rm, label, marker.x, box.maxY + 0.4, marker.z, ThemeKey.LOGOUT.get());
        }

        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.popMatrix();
        if (own != null) {
            own.flush();
        }
        GlStateManager.enableLighting();
    }

    /** The six faces, faint, so the marker reads as a solid volume. */
    private void drawFilledBox(AxisAlignedBB b, int rgb, float a) {
        Style.gl(rgb, a);
        GL11.glBegin(GL11.GL_QUADS);
        // bottom and top
        GL11.glVertex3d(b.minX, b.minY, b.minZ); GL11.glVertex3d(b.maxX, b.minY, b.minZ);
        GL11.glVertex3d(b.maxX, b.minY, b.maxZ); GL11.glVertex3d(b.minX, b.minY, b.maxZ);
        GL11.glVertex3d(b.minX, b.maxY, b.minZ); GL11.glVertex3d(b.minX, b.maxY, b.maxZ);
        GL11.glVertex3d(b.maxX, b.maxY, b.maxZ); GL11.glVertex3d(b.maxX, b.maxY, b.minZ);
        // the four sides
        GL11.glVertex3d(b.minX, b.minY, b.minZ); GL11.glVertex3d(b.minX, b.maxY, b.minZ);
        GL11.glVertex3d(b.maxX, b.maxY, b.minZ); GL11.glVertex3d(b.maxX, b.minY, b.minZ);
        GL11.glVertex3d(b.minX, b.minY, b.maxZ); GL11.glVertex3d(b.maxX, b.minY, b.maxZ);
        GL11.glVertex3d(b.maxX, b.maxY, b.maxZ); GL11.glVertex3d(b.minX, b.maxY, b.maxZ);
        GL11.glVertex3d(b.minX, b.minY, b.minZ); GL11.glVertex3d(b.minX, b.minY, b.maxZ);
        GL11.glVertex3d(b.minX, b.maxY, b.maxZ); GL11.glVertex3d(b.minX, b.maxY, b.minZ);
        GL11.glVertex3d(b.maxX, b.minY, b.minZ); GL11.glVertex3d(b.maxX, b.maxY, b.minZ);
        GL11.glVertex3d(b.maxX, b.maxY, b.maxZ); GL11.glVertex3d(b.maxX, b.minY, b.maxZ);
        GL11.glEnd();
    }

    static void drawOutlinedBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, int rgb, float a) {
        GL11.glLineWidth(2.5F);
        Style.gl(rgb, a);

        GL11.glBegin(GL11.GL_LINE_STRIP);
        GL11.glVertex3d(minX, minY, minZ);
        GL11.glVertex3d(maxX, minY, minZ);
        GL11.glVertex3d(maxX, minY, maxZ);
        GL11.glVertex3d(minX, minY, maxZ);
        GL11.glVertex3d(minX, minY, minZ);
        GL11.glEnd();

        GL11.glBegin(GL11.GL_LINE_STRIP);
        GL11.glVertex3d(minX, maxY, minZ);
        GL11.glVertex3d(maxX, maxY, minZ);
        GL11.glVertex3d(maxX, maxY, maxZ);
        GL11.glVertex3d(minX, maxY, maxZ);
        GL11.glVertex3d(minX, maxY, minZ);
        GL11.glEnd();

        GL11.glBegin(GL11.GL_LINES);
        GL11.glVertex3d(minX, minY, minZ);
        GL11.glVertex3d(minX, maxY, minZ);

        GL11.glVertex3d(maxX, minY, minZ);
        GL11.glVertex3d(maxX, maxY, minZ);

        GL11.glVertex3d(maxX, minY, maxZ);
        GL11.glVertex3d(maxX, maxY, maxZ);

        GL11.glVertex3d(minX, minY, maxZ);
        GL11.glVertex3d(minX, maxY, maxZ);
        GL11.glEnd();
    }

    private void drawLabel(FontRenderer fr, RenderManager rm, String text, double x, double y, double z, int textColor) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        GlStateManager.rotate(-rm.playerViewY, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(rm.playerViewX, 1.0F, 0.0F, 0.0F);
        double size = LABEL_SCALE * Marks.size(Mark.LOGGER_LABEL);
        GlStateManager.scale(-size, -size, size);

        int halfWidth = fr.getStringWidth(text) / 2;
        Gui.drawRect(-halfWidth - 2, -2, halfWidth + 2, 10, Marks.plate(Mark.LOGGER_LABEL, ThemeKey.LOGOUT_LABEL.get()));
        
        fr.drawString(text, -halfWidth, 0, textColor, true);
        GlStateManager.popMatrix();
    }
}
