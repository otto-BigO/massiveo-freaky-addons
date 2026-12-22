package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;

/**
 * Nametag ESP: draws player names through walls and keeps them readable at a
 * distance. Also carries the LabyMod badge and VoiceChat speaker status.
 *
 * A distant nametag drawn at its normal size collapses into an unreadable
 * smudge, so the tag grows with distance and never shrinks below normal. How
 * fast it grows is the scale divisor in the settings.
 *
 * Names are tinted by who the player is, which is the part that makes this
 * useful in a crowd: bande and friends one colour, vagter another, everyone
 * else a third, sharing the ESP addon palette so the two agree.
 */
public class PlayerEsp {

    /** One name, waiting to be drawn when the world is done. */
    private static final class Tag {
        double x, y, z, dist;   // the base of the line, seen from the camera
        String text;
        int color;
        float scale;
        boolean laby;
        int voice;              // which speaker, or LabyTags.SILENT
    }

    private final java.util.List<Tag> tags = new java.util.ArrayList<Tag>();

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    /**
     * Names are taken over here and drawn last, after every entity, in
     * RenderWorldLast. Drawn where the game draws them, mid entity rendering,
     * anything drawn after (another player, a pet, a hologram) went over them
     * and they sank into the crowd.
     */
    @SubscribeEvent
    public void onRenderNameplate(RenderLivingEvent.Specials.Pre event) {
        CelleConfig cfg = cfg();
        Minecraft mc = Minecraft.getMinecraft();
        if (cfg == null || mc.thePlayer == null) {
            return;
        }
        if (cfg.heartsEnabled && event.entity instanceof EntityArmorStand
                && healthLine(((EntityArmorStand) event.entity).getCustomNameTag())
                && ownerOfTag((EntityArmorStand) event.entity) != null) {
            event.setCanceled(true); // our hearts say it already, and better
            return;
        }
        if (!cfg.playerEspEnabled && !cfg.nameEspAlways) {
            return;
        }
        // The server shows player names as invisible armour stands hovering above
        // them, not as the player's own nametag. An armour stand is only treated as
        // somebody's name when a player is actually standing under it, so
        // holograms and celle signs are left be.
        if (event.entity instanceof EntityArmorStand) {
            EntityArmorStand stand = (EntityArmorStand) event.entity;
            EntityPlayer owner = ownerOfTag(stand);
            if (owner == null || !cfg.playerEspEnabled || !wanted(mc, cfg, owner)) {
                return;
            }
            event.setCanceled(true);
            String label = plain(stand.getCustomNameTag());
            // Where the game puts a name: the top of the entity and half a block.
            // The server spaced its lines for names of the normal size, so these
            // keep that size: grown, they ran into each other.
            queue(event.x, event.y + stand.height + 0.5, event.z, label, nameColor(mc, owner), 1f, false, LabyTags.SILENT);
            return;
        }
        if (!(event.entity instanceof EntityPlayer) || event.entity == mc.thePlayer
                || !realPlayer((EntityPlayer) event.entity)) {
            return;
        }
        EntityPlayer player = (EntityPlayer) event.entity;
        boolean esp = cfg.playerEspEnabled && wanted(mc, cfg, player);
        if (!esp && !cfg.nameEspAlways) {
            return;
        }
        event.setCanceled(true);
        if (nameTop(player, 1f) > player.posY + player.height + 0.6) {
            return; // the server's own lines carry the name: one name is enough
        }
        // Sneaking is drawn as if standing: the game hides a sneaking name behind
        // walls and greys it, which is the point of "always".
        boolean own = esp && Boolean.TRUE.equals(cfg.nameEspColorByRelation);
        String name = own ? EnumChatFormatting.getTextWithoutFormattingCodes(player.getName())
                : player.getDisplayName().getFormattedText();
        double up = player.isSneaking() ? 0.125 : 0.0; // the game lowers a sneaking player by this
        queue(event.x, event.y + up + player.height + 0.5, event.z, name,
                esp ? nameColor(mc, player) : ThemeKey.NAME_TEXT.get(), esp ? grow(player.getDistanceToEntity(mc.thePlayer)) : 1f,
                LabyTags.badge(player.getUniqueID()), LabyTags.voice(player.getUniqueID()));
    }

    /**
     * A real player, not a shop NPC. NPC plugins give their figures a version 2
     * id and keep them out of the tab list, which no real player is.
     */
    static boolean realPlayer(EntityPlayer p) {
        Minecraft mc = Minecraft.getMinecraft();
        if (p == null || p.getUniqueID() == null || p.getUniqueID().version() == 2) {
            return false;
        }
        return mc.getNetHandler() == null || mc.getNetHandler().getPlayerInfo(p.getUniqueID()) != null;
    }

    private static boolean wanted(Minecraft mc, CelleConfig cfg, EntityPlayer p) {
        if (cfg.nameEspMaxDistance > 0 && p.getDistanceToEntity(mc.thePlayer) > cfg.nameEspMaxDistance) {
            return false;
        }
        return !(Boolean.TRUE.equals(cfg.nameEspOnlyKnown) && relationOf(mc, p) == REL_OTHER);
    }

    /** How much a name grows far off: never below normal, and at most two and a half times. */
    static float grow(double dist) {
        CelleConfig cfg = cfg();
        int divisor = Math.max(2, cfg == null ? 8 : cfg.nameEspScaleDivisor);
        return (float) Math.max(1.0, Math.min(dist / divisor, 2.5));
    }

    /** How big this player's own name is drawn, for what sits above it. */
    static float tagScale(EntityPlayer p) {
        CelleConfig cfg = cfg();
        Minecraft mc = Minecraft.getMinecraft();
        if (cfg == null || mc.thePlayer == null || !cfg.playerEspEnabled || !wanted(mc, cfg, p)) {
            return 1f;
        }
        return grow(p.getDistanceToEntity(mc.thePlayer)) * Marks.size(Mark.NAME);
    }

    /** How dark the card behind a name is. */
    private static float card(boolean solid) {
        return Math.min(1f, (solid ? 0.45F : 0.25F) * Marks.live.part(Mark.NAME, Marks.N.OPACITY));
    }

    private void queue(double x, double y, double z, String text, int color, float scale, boolean laby, int voice) {
        Tag t = new Tag();
        t.x = x;
        t.y = y;
        t.z = z;
        t.dist = Math.sqrt(x * x + y * y + z * z);
        t.text = text;
        t.color = color;
        t.scale = scale * Marks.size(Mark.NAME);
        t.laby = laby;
        t.voice = voice;
        tags.add(t);
    }

    // ------------------------------------------------------------- the name lines over a player

    private static final java.util.Map<EntityPlayer, Double> TOPS = new java.util.IdentityHashMap<EntityPlayer, Double>();
    private static long topsFrame = -1;

    /**
     * Where the highest name line over a player sits, in the world: the
     * server's armour-stand lines when it has them, else the game's own name
     * spot. Worked out once a frame for everybody, since it means looking at
     * every armour stand near.
     */
    static double nameTop(EntityPlayer p, float pt) {
        Minecraft mc = Minecraft.getMinecraft();
        long frame = mc.theWorld == null ? -1 : mc.theWorld.getTotalWorldTime() * 1000 + (long) (pt * 999);
        if (frame != topsFrame) {
            topsFrame = frame;
            TOPS.clear();
            if (mc.theWorld != null && mc.thePlayer != null) {
                for (Entity e : mc.theWorld.loadedEntityList) {
                    if (!(e instanceof EntityArmorStand) || !((EntityArmorStand) e).hasCustomName()
                            || e.getDistanceSqToEntity(mc.thePlayer) > 64 * 64) {
                        continue;
                    }
                    if (cfg() != null && cfg().heartsEnabled && healthLine(((EntityArmorStand) e).getCustomNameTag())) {
                        continue; // hidden while the hearts are on
                    }
                    EntityPlayer owner = ownerOfTag((EntityArmorStand) e);
                    if (owner == null) {
                        continue;
                    }
                    double y = e.lastTickPosY + (e.posY - e.lastTickPosY) * pt + e.height + 0.5
                            - (owner.lastTickPosY + (owner.posY - owner.lastTickPosY) * pt);
                    Double was = TOPS.get(owner);
                    if (was == null || y > was) {
                        TOPS.put(owner, y);
                    }
                }
            }
        }
        Double top = TOPS.get(p);
        double base = p.lastTickPosY + (p.posY - p.lastTickPosY) * pt;
        return base + (top != null ? top : p.height + 0.5);
    }

    /** A server line that is only a health bar: hearts, maybe a number, nothing else. */
    static boolean healthLine(String raw) {
        if (raw == null) {
            return false;
        }
        Boolean known = HEALTH.get(raw);
        if (known == null) {
            if (HEALTH.size() > 2000) {
                HEALTH.clear();
            }
            known = onlyHealth(plain(raw));
            HEALTH.put(raw, known);
        }
        return known;
    }

    // The same few hundred lines are asked about several times a frame.
    private static final java.util.Map<String, Boolean> HEALTH = new java.util.HashMap<String, Boolean>();
    private static final java.util.Map<String, String> PLAIN = new java.util.HashMap<String, String>();

    /** A line without its colours. */
    private static String plain(String raw) {
        String s = PLAIN.get(raw);
        if (s == null) {
            if (PLAIN.size() > 2000) {
                PLAIN.clear();
            }
            s = EnumChatFormatting.getTextWithoutFormattingCodes(raw).trim();
            PLAIN.put(raw, s);
        }
        return s;
    }

    private static boolean onlyHealth(String s) {
        if (s.isEmpty() || (s.indexOf('\u2764') < 0 && s.indexOf('\u2665') < 0)) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (!(ch == '\u2764' || ch == '\u2665' || ch == '\u2661' || ch == '\u2763' || Character.isDigit(ch)
                    || ch == '.' || ch == ',' || ch == '/' || ch == ' ' || ch == '|' || ch == '\ufe0f')) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------- drawing them

    @SubscribeEvent
    public void onRenderWorldLast(net.minecraftforge.client.event.RenderWorldLastEvent event) {
        if (tags.isEmpty()) {
            return;
        }
        CelleConfig cfg = cfg();
        Minecraft mc = Minecraft.getMinecraft();
        // The furthest first, so a near name ends up on top.
        java.util.Collections.sort(tags, new java.util.Comparator<Tag>() {
            @Override
            public int compare(Tag a, Tag b) {
                return Double.compare(b.dist, a.dist);
            }
        });
        boolean through = cfg == null || Boolean.TRUE.equals(cfg.nameEspThroughWalls);
        boolean solid = cfg == null || cfg.nameEspSolid;
        try {
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.depthMask(false);
            if (through) {
                GlStateManager.disableDepth();
            } else {
                GlStateManager.enableDepth();
            }
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            TagBatch.face(mc.getRenderManager());
            for (Tag t : tags) {
                if (through && TagBatch.takes(mc.fontRendererObj, t.text)) {
                    int half = mc.fontRendererObj.getStringWidth(t.text) / 2;
                    int left = -half - (t.laby ? 10 : 1), right = half + (t.voice != LabyTags.SILENT ? 10 : 1);
                    if (TagBatch.add(mc, t.x, t.y, t.z, 0.016666668F * 1.6F * t.scale, t.text, left, right, -half,
                            t.color, card(solid))) {
                        if (t.laby || t.voice != LabyTags.SILENT) {
                            TagBatch.flush();
                            marks(mc, t, half);
                        }
                        continue;
                    }
                }
                TagBatch.flush();
                draw(mc, t, solid, through);
            }
        } finally {
            TagBatch.flush();
            tags.clear();
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.enableTexture2D();
            GlStateManager.disableBlend();
            GlStateManager.enableLighting();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }

    /** LabyMod's badge and speaker beside a name that went in the row. */
    private static void marks(Minecraft mc, Tag t, int half) {
        RenderManager rm = mc.getRenderManager();
        float f1 = 0.016666668F * 1.6F * t.scale;
        GlStateManager.pushMatrix();
        GlStateManager.translate(t.x, t.y, t.z);
        GlStateManager.rotate(-rm.playerViewY, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(rm.playerViewX, 1.0F, 0.0F, 0.0F);
        GlStateManager.scale(-f1, -f1, f1);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        if (t.laby) {
            LabyTags.drawBadge(-half - 9, 0);
        }
        if (t.voice != LabyTags.SILENT) {
            LabyTags.drawVoice(t.voice, half + 1, 0);
        }
        GlStateManager.popMatrix();
    }

    /**
     * One name line, drawn the way the game draws a nametag: same size, same
     * card, no shadow. Nem at læse only darkens the card.
     */
    private void draw(Minecraft mc, Tag t, boolean solid, boolean through) {
        FontRenderer fr = mc.fontRendererObj;
        RenderManager rm = mc.getRenderManager();
        float f1 = 0.016666668F * 1.6F * t.scale;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(t.x, t.y, t.z);
            GL11.glNormal3f(0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(-rm.playerViewY, 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(rm.playerViewX, 1.0F, 0.0F, 0.0F);
            GlStateManager.scale(-f1, -f1, f1);

            int half = fr.getStringWidth(t.text) / 2;
            int left = -half - (t.laby ? 10 : 1), right = half + (t.voice != LabyTags.SILENT ? 10 : 1);
            // The game's own card: black, a quarter see-through, one pixel round
            // the text. Nem at læse only makes it a little darker.
            GlStateManager.disableTexture2D();
            Tessellator tess = Tessellator.getInstance();
            WorldRenderer wr = tess.getWorldRenderer();
            wr.begin(7, DefaultVertexFormats.POSITION_COLOR);
            float a = card(solid);
            int plate = ThemeKey.NAME_PLATE.get();
            float r = (plate >> 16 & 255) / 255f, g = (plate >> 8 & 255) / 255f, b = (plate & 255) / 255f;
            wr.pos(left, -1.0D, 0.0D).color(r, g, b, a).endVertex();
            wr.pos(left, 8.0D, 0.0D).color(r, g, b, a).endVertex();
            wr.pos(right, 8.0D, 0.0D).color(r, g, b, a).endVertex();
            wr.pos(right, -1.0D, 0.0D).color(r, g, b, a).endVertex();
            tess.draw();
            GlStateManager.enableTexture2D();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

            if (t.laby) {
                LabyTags.drawBadge(-half - 9, 0);
            }
            if (t.voice != LabyTags.SILENT) {
                LabyTags.drawVoice(t.voice, half + 1, 0);
            }
            // As the game does it: no shadow. Through walls the name is drawn in
            // full; otherwise a faint copy shows through and the real one sits
            // in the world, so a wall in front dims it just like a normal tag.
            String text = t.text;
            if (through) {
                fr.drawString(text, -half, 0, 0xFF000000 | t.color);
            } else {
                GlStateManager.disableDepth();
                fr.drawString(text, -half, 0, 0x20000000 | t.color);
                GlStateManager.enableDepth();
                fr.drawString(text, -half, 0, 0xFF000000 | t.color);
            }
        } finally {
            GlStateManager.popMatrix();
        }
    }

    /**
     * How bright a name has to be to read on the dark backing card. Set just
     * below the shipped palette so those colours pass through untouched, and
     * only a genuinely dark custom colour gets lifted.
     */
    private static final double MIN_TEXT_LUM = 115.0;

    /**
     * The player an armour-stand nametag belongs to, or null when it is not a
     * player's name at all. Same reach the bande tag lookup uses, so the two
     * agree on which stand belongs to whom.
     */
    static EntityPlayer ownerOfTag(EntityArmorStand stand) {
        if (stand == null || !stand.hasCustomName()) {
            return null;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) {
            return null;
        }
        // Nobody moves between two ticks, and it is asked several times a frame.
        if (mc.theWorld != ownersWorld || mc.thePlayer == null || mc.thePlayer.ticksExisted != ownersTick) {
            OWNERS.clear();
            ownersWorld = mc.theWorld;
            ownersTick = mc.thePlayer == null ? -1 : mc.thePlayer.ticksExisted;
        }
        EntityPlayer owner = OWNERS.get(stand);
        if (owner == null && !OWNERS.containsKey(stand)) {
            owner = findOwner(mc, stand);
            OWNERS.put(stand, owner);
        }
        return owner;
    }

    private static final java.util.Map<EntityArmorStand, EntityPlayer> OWNERS =
            new java.util.IdentityHashMap<EntityArmorStand, EntityPlayer>();
    private static net.minecraft.world.World ownersWorld;
    private static int ownersTick = -1;

    private static EntityPlayer findOwner(Minecraft mc, EntityArmorStand stand) {
        String label = plain(stand.getCustomNameTag());
        if (label.isEmpty()) {
            return null;
        }
        EntityPlayer best = null;
        double bestH = 1.3 * 1.3;
        for (Object o : mc.theWorld.playerEntities) {
            if (!(o instanceof EntityPlayer)) continue;
            EntityPlayer p = (EntityPlayer) o;
            if (p == mc.thePlayer) continue;
            double dx = stand.posX - p.posX;
            double dz = stand.posZ - p.posZ;
            double h = dx * dx + dz * dz;
            if (h > bestH || Math.abs(stand.posY - p.posY) > 3.0 || !realPlayer(p)) continue;
            bestH = h;
            best = p;
        }
        return best;
    }

    static final int REL_BANDE = 0;
    static final int REL_VAGT = 1;
    static final int REL_OTHER = 2;

    /**
     * Who this player is to you. Shares the ESP addon's idea of bande, friends
     * and vagter so the two addons never disagree about someone's colour.
     */
    static int relationOf(Minecraft mc, EntityPlayer p) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (cfg == null || p == null || p.getName() == null) {
            return REL_OTHER;
        }
        String name = p.getName();
        if (cfg.isBandeMember(name)) {
            return REL_BANDE;
        }
        if (cfg.friendsList != null) {
            for (String f : cfg.friendsList) {
                if (f != null && f.equalsIgnoreCase(name)) {
                    return REL_BANDE;
                }
            }
        }
        if (StaffList.INSTANCE.contains(name)) {
            return REL_VAGT;
        }
        return REL_OTHER;
    }

    /** Tag colour for a player, or plain white when colouring is switched off. */
    private static int nameColor(Minecraft mc, EntityPlayer p) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (cfg == null || !Boolean.TRUE.equals(cfg.nameEspColorByRelation)) {
            return 0xFF000000 | ThemeKey.NAME_TEXT.get();
        }
        switch (relationOf(mc, p)) {
            case REL_BANDE: return 0xFF000000 | readable(ThemeKey.ESP_FRIEND.get());
            case REL_VAGT:  return 0xFF000000 | readable(ThemeKey.ESP_STAFF.get());
            default:        return 0xFF000000 | readable(ThemeKey.ESP_OTHER.get());
        }
    }

    /**
     * Lifts a colour until it is bright enough to read as text.
     *
     * The palette is shared with the ESP boxes, where a dark colour is still a
     * perfectly visible outline against the world. Text has no such luxury: the
     * same colour on a dark backing card is a smudge. This scales the channels
     * up together, so the hue is kept and only the brightness moves.
     */
    static int readable(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        double lum = lumOf(r, g, b);
        if (lum >= MIN_TEXT_LUM) {
            return rgb;
        }

        // First scale the channels together, which lifts brightness while
        // keeping the hue exactly.
        if (lum > 0.0) {
            double f = MIN_TEXT_LUM / lum;
            r = (int) Math.min(255, Math.round(r * f));
            g = (int) Math.min(255, Math.round(g * f));
            b = (int) Math.min(255, Math.round(b * f));
            lum = lumOf(r, g, b);
        }
        if (lum >= MIN_TEXT_LUM) {
            return (r << 16) | (g << 8) | b;
        }

        // Scaling alone cannot always get there. A saturated hue has a hard
        // ceiling: pure blue tops out at a luminance of 29 however bright the
        // channel goes, because blue barely registers to an eye. Past that the
        // only way up is toward white, so mix in exactly as much as is needed
        // and no more, which keeps the colour recognisable.
        double t = (MIN_TEXT_LUM - lum) / (255.0 - lum);
        r = (int) Math.round(r + (255 - r) * t);
        g = (int) Math.round(g + (255 - g) * t);
        b = (int) Math.round(b + (255 - b) * t);
        return (r << 16) | (g << 8) | b;
    }

    private static double lumOf(int r, int g, int b) {
        // Green-weighted, the way an eye actually judges brightness.
        return 0.299 * r + 0.587 * g + 0.114 * b;
    }

    /* The orange bounding boxes used to be drawn here.

       They are gone on purpose. This addon is Navne ESP: names through walls,
       and nothing else. Boxes are the other addon's job, and having both meant
       every player got outlined twice over with a special case in here to stop
       bande members being double-boxed. That special case went with them.

       The name drawing is untouched and lives further up this file. */
}
