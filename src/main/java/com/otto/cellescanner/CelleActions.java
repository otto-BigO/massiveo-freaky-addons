package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

import java.util.Iterator;

/**
 * Shared action logic used by BOTH the typed chat commands (/celler ...)
 * and the button GUI (GuiCelleMenu), so the two are always in sync and
 * every action - whether clicked or typed - produces the same chat
 * feedback (which also makes it show up in latest.log for debugging).
 */
public final class CelleActions {

    /** Every box on the screen back where it started, for one lost off the edge. */
    static void resetHudPlaces() {
        CelleConfig c = MassiveOsFreakyAddons.config;
        c.hudX = 10; // as in CelleConfig
        c.hudY = 10;
        c.armorHudX = 5;
        c.armorHudY = 140;
        c.pvpMineX = null;
        c.pvpMineY = null;
        c.itemPickupX = null;
        c.itemPickupY = null;
        c.save();
        message("Alle bokse er tilbage på deres plads.");
    }

    private CelleActions() {
    }

    public static void toggleEnabled() {
        MassiveOsFreakyAddons.config.enabled = !MassiveOsFreakyAddons.config.enabled;
        MassiveOsFreakyAddons.config.save();
        // In Lite this switch is the Celle Scanner's and nothing else's, so that is what it says.
        changed((Edition.LITE ? "Celle Scanner er nu " : "Massiveo's addons er nu ")
                + (MassiveOsFreakyAddons.config.enabled ? "aktiveret" : "deaktiveret") + ".");
    }

    public static void toggleFreecam() {
        Freecam.INSTANCE.toggle();
    }

    public static void toggleNotify() {
        MassiveOsFreakyAddons.config.notify = !MassiveOsFreakyAddons.config.notify;
        MassiveOsFreakyAddons.config.save();
        changed("Notifikationer er nu " + (MassiveOsFreakyAddons.config.notify ? "til" : "fra") + ".");
    }

    public static void reloadConfig() {
        MassiveOsFreakyAddons.config.load();
        GangRanges.load();
        PortalRouting.load();
        message("Konfiguration genindl\u00e6st. minHours=" + MassiveOsFreakyAddons.config.minHours
                + " maxHours=" + MassiveOsFreakyAddons.config.maxHours
                + " notify=" + (MassiveOsFreakyAddons.config.notify ? "til" : "fra")
                + ", gang-ranges=" + GangRanges.count());
    }

    static boolean unseen(String id) {
        CellePositions.Entry e = CellePositions.get(id);
        return e == null || !e.placed();
    }

    /** Everything that was found out about celler. The lists the player made are left alone. */
    public static void clearCache() {
        MassiveOsFreakyAddons.scanner.clear();
        int n = CellePositions.forget();
        CelleTimingLog.forget();
        CelleFinder.clearTarget();
        PlayerInfo.forget();
        pendingWalkCelleId = null;
        message("Glemte " + n + " celler.");
        if (MassiveOsFreakyAddons.config.enabled) {
            message("Skilte tæt på dig bliver læst igen.");
        }
    }

    /**
     * Dumps the raw text of the celle sign you're looking at (or the nearest
     * sign if you're not looking at one), all four lines with their formatting
     * codes shown as '&'. Diagnostic: lets us see whether a sign carries any
     * gang/lokation info we aren't already parsing (it only has 4 lines:
     * status, owner, id, timer).
     */
    public static void dumpNearestSign() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            message("Ingen verden.");
            return;
        }
        net.minecraft.tileentity.TileEntitySign target = null;

        // Prefer the sign you're pointing at.
        if (mc.objectMouseOver != null && mc.objectMouseOver.getBlockPos() != null) {
            net.minecraft.tileentity.TileEntity te = mc.theWorld.getTileEntity(mc.objectMouseOver.getBlockPos());
            if (te instanceof net.minecraft.tileentity.TileEntitySign) {
                target = (net.minecraft.tileentity.TileEntitySign) te;
            }
        }
        // Otherwise the closest loaded sign.
        if (target == null) {
            double best = Double.MAX_VALUE;
            for (Object o : mc.theWorld.loadedTileEntityList) {
                if (!(o instanceof net.minecraft.tileentity.TileEntitySign)) {
                    continue;
                }
                net.minecraft.tileentity.TileEntitySign s = (net.minecraft.tileentity.TileEntitySign) o;
                double d = mc.thePlayer.getDistanceSq(s.getPos().getX() + 0.5, s.getPos().getY() + 0.5, s.getPos().getZ() + 0.5);
                if (d < best) {
                    best = d;
                    target = s;
                }
            }
        }
        if (target == null) {
            message("Ingen skilte i nærheden.");
            return;
        }

        list("Skilt @ " + target.getPos().getX() + "," + target.getPos().getY() + "," + target.getPos().getZ() + ":");
        for (int i = 0; i < target.signText.length; i++) {
            String raw = target.signText[i] == null ? "" : target.signText[i].getFormattedText();
            raw = raw.replace('§', '&');
            list("  [" + (i + 1) + "] \"" + raw + "\"");
        }
    }

    public static void debugDump() {
        int count = MassiveOsFreakyAddons.scanner.getCache().size();
        list("Sporer " + count + " celler. minHours=" + MassiveOsFreakyAddons.config.minHours
                + " maxHours=" + MassiveOsFreakyAddons.config.maxHours
                + " notify=" + (MassiveOsFreakyAddons.config.notify ? "til" : "fra"));
        for (Celle c : MassiveOsFreakyAddons.scanner.getCache().values()) {
            String ownerPart = c.owner != null ? " ejer=" + c.owner : "";
            list(" - " + c.celleId + " [" + c.status + "] "
                    + CelleHud.formatDuration(c)
                    + " (" + String.format("%.2f", c.liveRemainingHours()) + "t live, sidst læst fra skilt: "
                    + CelleHud.formatDuration(c.remainingSeconds) + ")"
                    + " bekræftet=" + c.timerConfirmed
                    + " special=" + MassiveOsFreakyAddons.config.isSpecial(c.celleId) + ownerPart);
        }
    }

    public static void adjustMinHours(int delta) {
        MassiveOsFreakyAddons.config.minHours = Math.max(0, Math.min(MassiveOsFreakyAddons.config.maxHours, MassiveOsFreakyAddons.config.minHours + delta));
        MassiveOsFreakyAddons.config.save();
        changed("Min timer: " + MassiveOsFreakyAddons.config.minHours);
    }

    public static void adjustMaxHours(int delta) {
        MassiveOsFreakyAddons.config.maxHours = Math.max(MassiveOsFreakyAddons.config.minHours, MassiveOsFreakyAddons.config.maxHours + delta);
        MassiveOsFreakyAddons.config.save();
        changed("Max timer: " + MassiveOsFreakyAddons.config.maxHours);
    }

    public static void setMinHours(int value) {
        MassiveOsFreakyAddons.config.minHours = Math.max(0, Math.min(MassiveOsFreakyAddons.config.maxHours, value));
        MassiveOsFreakyAddons.config.save();
        message("Min timer: " + MassiveOsFreakyAddons.config.minHours);
    }

    public static void setMaxHours(int value) {
        MassiveOsFreakyAddons.config.maxHours = Math.max(MassiveOsFreakyAddons.config.minHours, value);
        MassiveOsFreakyAddons.config.save();
        message("Max timer: " + MassiveOsFreakyAddons.config.maxHours);
    }

    public static void adjustMaxHudEntries(int delta) {
        MassiveOsFreakyAddons.config.maxHudEntries = Math.max(1, Math.min(50, MassiveOsFreakyAddons.config.maxHudEntries + delta));
        MassiveOsFreakyAddons.config.save();
        changed("Maks HUD-linjer: " + MassiveOsFreakyAddons.config.maxHudEntries);
    }

    public static void toggleEsp() {
        MassiveOsFreakyAddons.config.espEnabled = !MassiveOsFreakyAddons.config.espEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("ESP-outline er nu " + (MassiveOsFreakyAddons.config.espEnabled ? "til" : "fra") + ".");
    }

    public static void toggleShowSeconds() {
        MassiveOsFreakyAddons.config.showSeconds = !MassiveOsFreakyAddons.config.showSeconds;
        MassiveOsFreakyAddons.config.save();
        changed("Vis sekunder: " + (MassiveOsFreakyAddons.config.showSeconds ? "til" : "fra"));
    }

    public static void toggleShowOwner() {
        MassiveOsFreakyAddons.config.showOwner = !MassiveOsFreakyAddons.config.showOwner;
        MassiveOsFreakyAddons.config.save();
        changed("Vis ejernavn: " + (MassiveOsFreakyAddons.config.showOwner ? "til" : "fra"));
    }

    public static void toggleShowStatusTag() {
        MassiveOsFreakyAddons.config.showStatusTag = !MassiveOsFreakyAddons.config.showStatusTag;
        MassiveOsFreakyAddons.config.save();
        changed("Vis status-mærke: " + (MassiveOsFreakyAddons.config.showStatusTag ? "til" : "fra"));
    }

    public static void toggleShowDistance() {
        MassiveOsFreakyAddons.config.showDistance = !MassiveOsFreakyAddons.config.showDistance;
        MassiveOsFreakyAddons.config.save();
        changed("Vis afstand: " + (MassiveOsFreakyAddons.config.showDistance ? "til" : "fra"));
    }

    public static void toggleEspLabels() {
        MassiveOsFreakyAddons.config.espLabels = !MassiveOsFreakyAddons.config.espLabels;
        MassiveOsFreakyAddons.config.save();
        changed("ESP celle-id label: " + (MassiveOsFreakyAddons.config.espLabels ? "til" : "fra"));
    }

    public static void setEspMaxDistance(double value) {
        MassiveOsFreakyAddons.config.espMaxDistance = Math.max(8.0, value);
        MassiveOsFreakyAddons.config.save();
        message("ESP maks-afstand: " + String.format("%.0fm", MassiveOsFreakyAddons.config.espMaxDistance));
    }

    public static void addSpecialCelle(String id) {
        String trimmed = id == null ? "" : id.trim();
        if (trimmed.isEmpty()) {
            message("Ugyldigt celle-id.");
            return;
        }
        if (MassiveOsFreakyAddons.config.isSpecial(trimmed)) {
            message("Celle " + trimmed + " er allerede på special-listen.");
            return;
        }
        MassiveOsFreakyAddons.config.specialCelleIds.add(trimmed);
        MassiveOsFreakyAddons.config.save();
        message("Celle " + trimmed + " tilføjet som special.");
    }

    public static void removeSpecialCelle(String id) {
        String trimmed = id == null ? "" : id.trim();
        boolean removed = false;
        Iterator<String> it = MassiveOsFreakyAddons.config.specialCelleIds.iterator();
        while (it.hasNext()) {
            String existing = it.next();
            if (existing != null && existing.equalsIgnoreCase(trimmed)) {
                it.remove();
                removed = true;
            }
        }
        if (removed) {
            MassiveOsFreakyAddons.config.save();
            message("Celle " + trimmed + " fjernet fra special-listen.");
        } else {
            message("Celle " + trimmed + " var ikke på special-listen.");
        }
    }

    public static void clearSpecialCelles() {
        MassiveOsFreakyAddons.config.specialCelleIds.clear();
        MassiveOsFreakyAddons.config.save();
        message("Special-listen er ryddet.");
    }

    public static void listSpecialCelles() {
        if (MassiveOsFreakyAddons.config.specialCelleIds.isEmpty()) {
            message("Ingen special-celler sat. Brug /celler special add <id>.");
            return;
        }
        list("Special-celler (" + MassiveOsFreakyAddons.config.specialCelleIds.size() + "):");
        for (String id : MassiveOsFreakyAddons.config.specialCelleIds) {
            list(" - " + id);
        }
    }

    public static void openSpecialScreen() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiHub("Celle Scanner", "Alarm"));
    }

    public static void openMover() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiCelleHudMover());
    }

    /** Puts the debug log on the clipboard. */
    public static void copyLog() {
        java.io.File file = new java.io.File(DebugLog.getFilePath());
        if (!file.isFile() || file.length() == 0) {
            message("Loggen er tom.");
            return;
        }
        try {
            net.minecraft.client.gui.GuiScreen.setClipboardString(new String(
                    java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.Charset.forName("UTF-8")));
            message("Loggen er kopieret.");
        } catch (java.io.IOException e) {
            message("Loggen kunne ikke læses: " + e.getMessage());
        }
    }

    public static void openHudEditor() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiHudEditor());
    }

    public static void openHub() {
        if (Edition.LITE) {
            Minecraft.getMinecraft().displayGuiScreen(new GuiLite());
            return;
        }
        Minecraft.getMinecraft().displayGuiScreen(new GuiHub());
    }

    public static void openArmorSkins() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiArmorSkins());
    }

    public static void openGange() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiGange());
    }

    public static void togglePlayerInfo() {
        MassiveOsFreakyAddons.config.playerInfoEnabled = !MassiveOsFreakyAddons.config.playerInfoEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("Spiller Info: " + (MassiveOsFreakyAddons.config.playerInfoEnabled ? "til" : "fra"));
    }

    public static void openCelleBuyer() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiHub("Celle Buyer"));
    }

    public static void toggleAutoMine() {
        MassiveOsFreakyAddons.config.autoMineEnabled = !MassiveOsFreakyAddons.config.autoMineEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("Auto Mine: " + (MassiveOsFreakyAddons.config.autoMineEnabled ? "til" : "fra"));
    }

    public static void togglePvpMine() {
        MassiveOsFreakyAddons.config.pvpMineEnabled = !MassiveOsFreakyAddons.config.pvpMineEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("PvP Mine: " + (MassiveOsFreakyAddons.config.pvpMineEnabled ? "til" : "fra"));
    }


    /**
     * Diagnostic: dumps everywhere a bande could hide for a player - their
     * scoreboard team (name/prefix/suffix), the below-name tag, their tab-list
     * name, and the sidebar - so we can see where the bande name actually is.
     */
    public static void dumpScoreboard(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) {
            message("Ingen verden.");
            return;
        }
        net.minecraft.scoreboard.Scoreboard sc = mc.theWorld.getScoreboard();
        list("Scoreboard-dump for " + name + ":");

        net.minecraft.scoreboard.ScorePlayerTeam t = sc.getPlayersTeam(name);
        if (t == null) {
            list(" hold: (ingen)");
        } else {
            list(" hold.navn=" + t.getRegisteredName() + " visning=" + show(t.getTeamName()));
            list(" hold.prefix=\"" + amp(t.getColorPrefix()) + "\" suffix=\"" + amp(t.getColorSuffix()) + "\"");
        }

        net.minecraft.scoreboard.ScoreObjective below = sc.getObjectiveInDisplaySlot(2);
        if (below != null) {
            int v = sc.getValueFromObjective(name, below).getScorePoints();
            list(" underNavn: " + show(below.getDisplayName()) + " = " + v);
        } else {
            list(" underNavn: (ingen)");
        }

        try {
            net.minecraft.client.network.NetworkPlayerInfo npi = mc.getNetHandler().getPlayerInfo(name);
            if (npi != null && npi.getDisplayName() != null) {
                list(" tab-navn: \"" + amp(npi.getDisplayName().getFormattedText()) + "\"");
            }
        } catch (Throwable ignored) {
        }

        net.minecraft.scoreboard.ScoreObjective side = sc.getObjectiveInDisplaySlot(1);
        if (side != null) {
            list(" sidebar: " + show(side.getDisplayName()));
            int n = 0;
            for (Object o : sc.getSortedScores(side)) {
                net.minecraft.scoreboard.Score s = (net.minecraft.scoreboard.Score) o;
                String pn = s.getPlayerName();
                net.minecraft.scoreboard.ScorePlayerTeam st = sc.getPlayersTeam(pn);
                String line = st != null ? st.formatString(pn) : pn;
                list("  - \"" + amp(line) + "\" (" + s.getScorePoints() + ")");
                if (++n >= 15) {
                    break;
                }
            }
        } else {
            list(" sidebar: (ingen)");
        }

        net.minecraft.entity.player.EntityPlayer tp = null;
        for (Object o : mc.theWorld.playerEntities) {
            if (o instanceof net.minecraft.entity.player.EntityPlayer
                    && ((net.minecraft.entity.player.EntityPlayer) o).getName().equalsIgnoreCase(name)) {
                tp = (net.minecraft.entity.player.EntityPlayer) o;
                break;
            }
        }
        if (tp == null) {
            list(" (spiller ikke i nærheden - kan ikke tjekke hologrammer)");
            return;
        }
        list(" hologrammer nær " + name + ":");
        int n = 0;
        for (Object o : mc.theWorld.loadedEntityList) {
            if (!(o instanceof net.minecraft.entity.item.EntityArmorStand)) {
                continue;
            }
            net.minecraft.entity.Entity e = (net.minecraft.entity.Entity) o;
            if (!e.hasCustomName()) {
                continue;
            }
            double dx = e.posX - tp.posX;
            double dz = e.posZ - tp.posZ;
            double dy = e.posY - tp.posY;
            if (dx * dx + dz * dz > 6.0 || Math.abs(dy) > 4.0) {
                continue;
            }
            list("  - \"" + amp(e.getCustomNameTag()) + "\" dxz="
                    + String.format("%.2f", Math.sqrt(dx * dx + dz * dz)) + " dy=" + String.format("%.2f", dy));
            if (++n >= 8) {
                break;
            }
        }
        list(" -> bande: \"" + Esp.bandeTag(tp) + "\"  (navn: \"" + Esp.bandeName(tp) + "\")");
    }

    private static String show(String s) {
        return s == null ? "" : EnumChatFormatting.getTextWithoutFormattingCodes(s);
    }

    private static String amp(String s) {
        return s == null ? "" : s.replace('§', '&');
    }

    public static void toggleItemPickup() {
        MassiveOsFreakyAddons.config.itemPickupEnabled = !MassiveOsFreakyAddons.config.itemPickupEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("Item-log: " + (MassiveOsFreakyAddons.config.itemPickupEnabled ? "til" : "fra"));
    }

    public static void toggleGangAutoQuery() {
        MassiveOsFreakyAddons.config.gangAutoQuery = !MassiveOsFreakyAddons.config.gangAutoQuery;
        MassiveOsFreakyAddons.config.save();
        changed("Gange auto-hentning: " + (MassiveOsFreakyAddons.config.gangAutoQuery ? "til" : "fra"));
    }


    public static void openUpdate() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiHub("Opdatering"));
    }

    public static void toggleAutoUpdate() {
        MassiveOsFreakyAddons.config.autoUpdateEnabled = !MassiveOsFreakyAddons.config.autoUpdateEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("Auto-opdatering er nu " + (MassiveOsFreakyAddons.config.autoUpdateEnabled ? "til" : "fra") + ".");
    }


    public static void checkForUpdateNow() {
        AutoUpdater.checkAsync();
        message("Tjekker for opdatering...");
    }

    /**
     * Reinstalls the newest release even when the version numbers already match,
     * for a jar that is the right version but wrong: a build replaced under the
     * same number, or a download that landed damaged.
     */
    public static void forceUpdateNow() {
        AutoUpdater.forceAsync();
        message("Henter nyeste release igen, uanset version...");
    }



    public static void fetchMyCeller() {
        MineCeller.fetch();
    }


    public static void addMyCelle(String id) {
        String trimmed = id == null ? "" : id.trim();
        if (trimmed.isEmpty()) {
            message("Ugyldigt celle-id.");
            return;
        }
        if (MassiveOsFreakyAddons.config.isMyCelle(trimmed)) {
            message("Celle " + trimmed + " er allerede på listen.");
            return;
        }
        MassiveOsFreakyAddons.config.myCelleIds.add(trimmed);
        MassiveOsFreakyAddons.config.save();
        message("Celle " + trimmed + " tilføjet til mine celler.");
    }

    public static void clearMyCeller() {
        MassiveOsFreakyAddons.config.myCelleIds.clear();
        MassiveOsFreakyAddons.config.save();
        message("Mine celler-listen er ryddet.");
    }

    public static void toggleArmorSkins() {
        MassiveOsFreakyAddons.config.armorSkinsEnabled = !MassiveOsFreakyAddons.config.armorSkinsEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("Rustnings-skins er nu " + (MassiveOsFreakyAddons.config.armorSkinsEnabled ? "til" : "fra") + ".");
    }

    public static void toggleArmorHud() {
        MassiveOsFreakyAddons.config.armorHudEnabled = !MassiveOsFreakyAddons.config.armorHudEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("Rustnings-HUD er nu " + (MassiveOsFreakyAddons.config.armorHudEnabled ? "til" : "fra") + ".");
    }

    public static void adjustArmorHudWarn(int delta) {
        MassiveOsFreakyAddons.config.armorHudWarnPercent = Math.max(1, Math.min(90, MassiveOsFreakyAddons.config.armorHudWarnPercent + delta));
        MassiveOsFreakyAddons.config.save();
        changed("Rustnings-HUD advarsel: under " + MassiveOsFreakyAddons.config.armorHudWarnPercent + "%");
    }

    public static void toggleChestAlarm() {
        MassiveOsFreakyAddons.config.chestAlarmEnabled = !MassiveOsFreakyAddons.config.chestAlarmEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("Chest Alarm er nu " + (MassiveOsFreakyAddons.config.chestAlarmEnabled ? "til" : "fra") + ".");
    }



    public static void setChestAlarmKeyword(String keyword) {
        String trimmed = keyword == null ? "" : keyword.trim();
        if (trimmed.isEmpty()) {
            message("Ugyldigt nøgleord.");
            return;
        }
        MassiveOsFreakyAddons.config.chestAlarmKeyword = trimmed;
        MassiveOsFreakyAddons.config.save();
        message("Chest Alarm nøgleord sat til \"" + trimmed + "\".");
    }

    public static void testChestAlarm() {
        ChestAlarm.fire("CHEST-ALARM: TestSpiller låste den hemmelige chest op i PvP Minen!");
    }


    /** The player ESP addon. Not toggleEsp, which is the celle box outline. */
    public static void toggleEspAddon() {
        MassiveOsFreakyAddons.config.espAddonEnabled = !MassiveOsFreakyAddons.config.espAddonEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("ESP er nu " + (MassiveOsFreakyAddons.config.espAddonEnabled ? "til" : "fra") + ".");
    }



    public static void addBandeMember(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            message("Ugyldigt spillernavn.");
            return;
        }
        if (MassiveOsFreakyAddons.config.isBandeMember(trimmed)) {
            message(trimmed + " er allerede på bande-listen.");
            return;
        }
        MassiveOsFreakyAddons.config.bandeMembers.add(trimmed);
        MassiveOsFreakyAddons.config.save();
        message(trimmed + " tilføjet til banden.");
    }

    public static void removeBandeMember(String name) {
        String trimmed = name == null ? "" : name.trim();
        boolean removed = false;
        Iterator<String> it = MassiveOsFreakyAddons.config.bandeMembers.iterator();
        while (it.hasNext()) {
            String existing = it.next();
            if (existing != null && existing.equalsIgnoreCase(trimmed)) {
                it.remove();
                removed = true;
            }
        }
        if (removed) {
            MassiveOsFreakyAddons.config.save();
            message(trimmed + " fjernet fra banden.");
        } else {
            message(trimmed + " var ikke på bande-listen.");
        }
    }

    public static void clearBandeMembers() {
        MassiveOsFreakyAddons.config.bandeMembers.clear();
        MassiveOsFreakyAddons.config.save();
        message("Bande-listen er ryddet.");
    }

    public static void toggleAntiAfk() {
        MassiveOsFreakyAddons.config.antiAfkEnabled = !MassiveOsFreakyAddons.config.antiAfkEnabled;
        MassiveOsFreakyAddons.config.save();
        changed("Anti-AFK er nu " + (MassiveOsFreakyAddons.config.antiAfkEnabled ? "aktiveret" : "deaktiveret") + ".");
    }

    public static void toggleAntiAfkSwing() {
        MassiveOsFreakyAddons.config.antiAfkSwing = !MassiveOsFreakyAddons.config.antiAfkSwing;
        MassiveOsFreakyAddons.config.save();
        changed("Anti-AFK slag: " + (MassiveOsFreakyAddons.config.antiAfkSwing ? "til" : "fra"));
    }

    public static void toggleAntiAfkRotate() {
        MassiveOsFreakyAddons.config.antiAfkRotate = !MassiveOsFreakyAddons.config.antiAfkRotate;
        MassiveOsFreakyAddons.config.save();
        changed("Anti-AFK kig: " + (MassiveOsFreakyAddons.config.antiAfkRotate ? "til" : "fra"));
    }

    public static void toggleAntiAfkJump() {
        MassiveOsFreakyAddons.config.antiAfkJump = !MassiveOsFreakyAddons.config.antiAfkJump;
        MassiveOsFreakyAddons.config.save();
        changed("Anti-AFK hop: " + (MassiveOsFreakyAddons.config.antiAfkJump ? "til" : "fra"));
    }

    public static void toggleAntiAfkStrafe() {
        MassiveOsFreakyAddons.config.antiAfkStrafe = !MassiveOsFreakyAddons.config.antiAfkStrafe;
        MassiveOsFreakyAddons.config.save();
        changed("Anti-AFK skridt til siden: " + (MassiveOsFreakyAddons.config.antiAfkStrafe ? "til" : "fra"));
    }

    public static void adjustAntiAfkInterval(int delta) {
        MassiveOsFreakyAddons.config.antiAfkIntervalSeconds = Math.max(5, Math.min(300, MassiveOsFreakyAddons.config.antiAfkIntervalSeconds + delta));
        MassiveOsFreakyAddons.config.save();
        changed("Anti-AFK interval: " + MassiveOsFreakyAddons.config.antiAfkIntervalSeconds + "s");
    }

    public static void openMenu() {
        if (Edition.LITE) {
            Minecraft.getMinecraft().displayGuiScreen(new GuiLite("Celle Scanner"));
            return;
        }
        Minecraft.getMinecraft().displayGuiScreen(new GuiHub("Celle Scanner"));
    }

    public static void openSettings() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiHub("Celle Scanner", "Liste"));
    }

    public static void openFinderScreen() {
        Minecraft.getMinecraft().displayGuiScreen(new GuiHub("Celle Scanner", "Find"));
    }

    public static void setFinderTarget(String id) {
        CelleFinder.setTarget(id);
        message("Finder søger nu efter celle " + id + ".");
    }

    public static void clearFinderTarget() {
        CelleFinder.clearTarget();
        PathWalker.stop();
        message("Finder stoppet.");
    }

    /** Copy a celle id to the clipboard (left-click a celle id anywhere in the hub). */
    public static void copyCelleId(String id) {
        if (id == null || id.trim().isEmpty()) {
            return;
        }
        id = id.trim();
        GuiScreen.setClipboardString(id);
        message("Kopieret celle-id: " + id);
    }

    /** Pathfind and walk to a scanned celle by id (routes around walls, climbs ladders). */
    public static String pendingWalkCelleId = null;
    public static long pendingWalkCelleDeadline = 0L;

    public static void checkPendingWalk(final String id) {
        if (id == null || pendingWalkCelleId == null) {
            return;
        }
        if (id.equalsIgnoreCase(pendingWalkCelleId) && System.currentTimeMillis() <= pendingWalkCelleDeadline) {
            pendingWalkCelleId = null;
            Minecraft.getMinecraft().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    walkToCelle(id, true);
                }
            });
        }
    }

    public static void walkToCelle(String id) {
        walkToCelle(id, false);
    }

    private static void walkToCelle(String id, boolean asked) {
        if (id == null || id.trim().isEmpty()) {
            message("Indtast et celle-id f\u00f8rst.");
            return;
        }
        id = id.trim();
        CellePositions.Entry e = CellePositions.get(id);
        boolean hasCoords = e != null && !(e.x == 0 && e.y == 0 && e.z == 0);

        if (!hasCoords) {
            String gang = e != null ? e.gang : null;
            PortalRouting.Portal portal = gang != null ? PortalRouting.getPortalForGang(gang) : null;
            if (portal != null) {
                message("\u00a7eCelle " + id + " er ikke kortlagt endnu, men ligger i \"" + gang + "\".");
                message("\u00a7aNavigerer til portal \"" + portal.name + "\" f\u00f8rst...");
                CelleFinder.setTarget(id);
                PathWalker.walkTo(portal.getEntrance());
                Minecraft.getMinecraft().displayGuiScreen(null);
                return;
            }

            if (gang != null || asked) {
                message(gang != null ? "Celle " + id + " ligger i \"" + gang + "\", men er ikke kortlagt endnu."
                        : "Serveren kender ikke celle " + id + ".");
                return;
            }
            message("\u00a7eKender ikke cellens placering. Sp\u00f8rger serveren via /ce info...");
            pendingWalkCelleId = id;
            pendingWalkCelleDeadline = System.currentTimeMillis() + 4000L;
            Minecraft mc = Minecraft.getMinecraft();
            PlayerInfo.selectCelle(id); // asks, and keeps the answer out of the chat
            mc.displayGuiScreen(null);
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != null && mc.theWorld.provider.getDimensionId() != e.dimension) {
            message("Cellen er i en anden dimension - kan ikke g\u00e5 dertil herfra.");
            return;
        }
        CelleFinder.setTarget(id); // also show the finder ESP/HUD while walking
        PathWalker.walkTo(new net.minecraft.util.BlockPos(e.x, e.y, e.z));
        mc.displayGuiScreen(null); // close the menu so the walk can run
        message("G\u00e5r til celle " + id + "...");
    }

    private static final String NAME = EnumChatFormatting.AQUA
            + (Edition.LITE ? "[Freaky Lite] " : "[Massiveo's addons] ") + EnumChatFormatting.RESET;

    /** Says what something was changed to. Not while the window is open: it shows that itself. */
    private static void changed(String text) {
        if (!(Minecraft.getMinecraft().currentScreen instanceof GuiHub)) {
            message(text);
        }
    }

    /** A bubble in the corner. */
    public static void message(String text) {
        Toasts.say(NAME + text);
        DebugLog.log("CelleActions", text);
    }

    /** A line of a list that somebody typed a command to get: too long for a bubble, so it goes in the chat. */
    public static void list(String text) {
        Toasts.chat(NAME + text);
        DebugLog.log("CelleActions", text);
    }


    public static void auditMap() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) {
            return;
        }
        // Find closest scanned cell to determine the gang we are currently in
        CellePositions.Entry closest = null;
        double closestDist = Double.MAX_VALUE;
        for (CellePositions.Entry e : CellePositions.snapshot().values()) {
            double dx = e.x - mc.thePlayer.posX;
            double dy = e.y - mc.thePlayer.posY;
            double dz = e.z - mc.thePlayer.posZ;
            double dist = dx * dx + dy * dy + dz * dz;
            if (dist < closestDist) {
                closestDist = dist;
                closest = e;
            }
        }

        String currentGang = null;
        if (closest != null && closestDist < 10000.0) { // must be within 100 blocks
            currentGang = closest.gang;
        }

        if (currentGang == null) {
            message("§cKunne ikke bestemme din nuværende cellegang. Gå tæt på en kendt celle først.");
            return;
        }

        // Find the range matching this gang
        java.util.List<GangRanges.Range> ranges = GangRanges.getRanges();
        GangRanges.Range match = null;
        for (GangRanges.Range r : ranges) {
            if (currentGang.equals(r.gang)) {
                match = r;
                break;
            }
        }

        if (match == null) {
            message("§cDer er ingen defineret gang-range for \"" + currentGang + "\".");
            return;
        }

        list("§aKortlægning for: §f" + currentGang + " (" + match.prefix + match.from + " - " + match.prefix + match.to + ")");

        java.util.List<String> missing = new java.util.ArrayList<String>();
        for (long num = match.from; num <= match.to; num++) {
            String id = match.prefix + num;
            if (unseen(id)) {
                missing.add(id);
            }
        }

        if (missing.isEmpty()) {
            message("§aAlt kortlagt! Alle " + (match.to - match.from + 1) + " celler er gemt.");
        } else {
            list("§eMangler at scanne " + missing.size() + " celler:");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < missing.size(); i++) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(missing.get(i));
                if (sb.length() > 50 || i == missing.size() - 1) {
                    list("§7" + sb.toString());
                    sb = new StringBuilder();
                }
            }
        }
    }
}
