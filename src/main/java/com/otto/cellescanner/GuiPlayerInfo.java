package com.otto.cellescanner;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * The player info menu (shift + right-click a player, or search by name): a
 * rotating 3D model on the left, and the player's bande, celle (from /ce info)
 * and armor with enchants on the right. Armor/skin/bande are captured on open;
 * the live entity is kept only to draw the model.
 */
public class GuiPlayerInfo extends GuiScreen {

    private final ScreenIntro screenIntro = new ScreenIntro();
    private final AnimationValue btnHover = new AnimationValue(0f);
    private int lastMouseX, lastMouseY;

    private static final int ID_BACK = 0;
    private static final int ID_FOLLOW = 1;
    private static final int CARD_W = 330;
    private static final int CARD_H = 186;
    private static final int MODEL_W = 96;
    private static final int ROW_H = 20;
    private static final int INFO_W = CARD_W - MODEL_W - 32;

    private static final String[] SLOT_NAMES = {"Støvler", "Bukser", "Brystplade", "Hjelm"};

    private final boolean offline;
    private final String playerName;
    private final String rawName;
    private final String bande;
    private final ItemStack[] armor = new ItemStack[4];
    private final boolean slim;
    private ResourceLocation skin;         // for the flat head/body fallback
    private boolean modelBroken = false;

    // Model rotation state
    private float yawRotation = 20f; // start at a slight premium angle
    private float pitchRotation = 0f;
    private int lastDragX = -1;
    private int lastDragY = -1;

    // "Alle celler" side panel + its inline toggle button bounds.
    private boolean showCeller = false;
    private int cellerScroll = 0;
    private int cbX, cbY, cbW, cbH;
    // Panel geometry (set during draw, read on click) + which celle is expanded.
    private String panelDetailId = null;
    private int panelX, panelW, panelTop, panelListTop, panelListBottom;
    private int panelLineH = 11;
    // A stable fake entity carrying the captured skin (+ armor when online) - the
    // 3D model always renders this, never the live entity, so it persists even
    // after the player walks away or unloads.
    private EntityPlayer modelEntity;

    /** Online / loaded player: full data, model built from the captured skin + armor. */
    public GuiPlayerInfo(EntityPlayer target) {
        this.offline = false;
        this.rawName = target.getName();
        String name;
        try {
            name = target.getDisplayName() != null ? target.getDisplayName().getFormattedText() : target.getName();
        } catch (Throwable t) {
            name = target.getName();
        }
        this.playerName = name;
        this.bande = null; // bande detection shelved - see Esp.bandeTag
        for (int i = 0; i < 4; i++) {
            ItemStack s = target.getCurrentArmor(i);
            armor[i] = s == null ? null : s.copy();
        }
        ResourceLocation sk = null;
        boolean sl = false;
        try {
            if (target instanceof AbstractClientPlayer) {
                AbstractClientPlayer acp = (AbstractClientPlayer) target;
                sk = acp.getLocationSkin();
                sl = "slim".equals(acp.getSkinType());
            }
        } catch (Throwable ignored) {
        }
        this.skin = sk;
        this.slim = sl;
        this.modelEntity = buildModel(sk, sl, armor);
    }

    /** Offline player (not loaded): skin fetched from Mojang, celle via /ce info, no live armor. */
    public GuiPlayerInfo(String username) {
        this.offline = true;
        this.rawName = username;
        this.playerName = username;
        this.bande = null;
        this.slim = false;
    }

    /** Somebody who logged out, as the Spiller Logger last saw them: skin, armour and health. */
    static GuiPlayerInfo of(PlayerLogger.LogoutMarker m) {
        GuiPlayerInfo g = m.body != null ? new GuiPlayerInfo(m.body) : new GuiPlayerInfo(m.name);
        g.gone = m;
        return g;
    }

    private PlayerLogger.LogoutMarker gone;
    private static final HubGl PEN = new HubGl();

    /** The small one beside the name: a friend or not. */
    private Box friendIcon() {
        return new Box(cardL() + 10 + FontGl.now().getStringWidth(playerName) + 5, cardT() + 5, 12, 12);
    }

    private int cardL() {
        return this.width / 2 - CARD_W / 2;
    }

    private int cardT() {
        return this.height / 2 - CARD_H / 2;
    }

    @Override
    public void initGui() {
        screenIntro.restart();
        this.buttonList.clear();
        int btnW = CARD_W / 2 - 4;
        this.buttonList.add(new StyledButton(ID_BACK, cardL(), cardT() + CARD_H + 6, btnW, 20, "Luk"));

        String followText = "Følg";
        if (AutoFollow.isActive() && AutoFollow.getTargetName().equalsIgnoreCase(rawName)) {
            followText = "Stop Følg";
        }
        GuiButton followBtn = new StyledButton(ID_FOLLOW, cardL() + CARD_W / 2 + 4, cardT() + CARD_H + 6, btnW, 20, followText);
        followBtn.enabled = !offline && gone == null;
        this.buttonList.add(followBtn);

        if (asked) {
            asked = false; // opened from the bubble: the answer is in already
            showCeller = PlayerInfo.getCelleCount() > 0;
        } else if (!looked) {
            lookup();
        }
        looked = true;
    }

    /** Set when it is opened again from its bubble, so it does not ask the server a second time. */
    private boolean asked;
    /** initGui runs again at every resize; the server is only asked the first time. */
    private boolean looked;

    /** This window again, from the bubble, with the answer already in. */
    GuiPlayerInfo reopened() {
        asked = true;
        return this;
    }

    /** Asks the server for the player's celler. The answer comes in a bubble with the figure in it. */
    void lookup() {
        PlayerInfo.lookup(rawName, this::drawInBubble);
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == ID_BACK) {
            this.mc.displayGuiScreen(null);
        } else if (button.id == ID_FOLLOW) {
            if (AutoFollow.isActive() && AutoFollow.getTargetName().equalsIgnoreCase(rawName)) {
                AutoFollow.stop();
            } else {
                AutoFollow.start(rawName);
            }
            this.mc.displayGuiScreen(null);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton != 0 && mouseButton != 1) {
            return;
        }
        if (mouseButton == 0 && friendIcon().has(mouseX, mouseY)) {
            SoundGl.click();
            if (MassiveOsFreakyAddons.config.isBandeMember(rawName)) {
                CelleActions.removeBandeMember(rawName);
            } else {
                CelleActions.addBandeMember(rawName);
            }
            return;
        }
        // Inline toggle button (left-click).
        if (mouseButton == 0 && mouseX >= cbX && mouseX <= cbX + cbW && mouseY >= cbY && mouseY <= cbY + cbH) {
            showCeller = !showCeller;
            cellerScroll = 0;
            panelDetailId = null;
            return;
        }
        if (!showCeller) {
            return;
        }
        // Detail view: "< Tilbage" region (left-click).
        if (panelDetailId != null) {
            if (mouseButton == 0 && mouseX >= panelX + 4 && mouseX <= panelX + panelW - 4
                    && mouseY >= panelTop + 4 && mouseY <= panelTop + 16) {
                panelDetailId = null;
            }
            return;
        }
        // List view: left-click a celle row = copy its id + open details; right-click = walk to it.
        if (mouseX >= panelX && mouseX <= panelX + panelW && mouseY >= panelListTop && mouseY <= panelListBottom) {
            int idx = (mouseY - (panelListTop - cellerScroll)) / panelLineH;
            List<String> ids = PlayerInfo.getCellerList();
            if (idx >= 0 && idx < ids.size()) {
                String id = ids.get(idx);
                if (mouseButton == 1) {
                    CelleActions.walkToCelle(id);
                } else {
                    CelleActions.copyCelleId(id);
                    panelDetailId = id;
                    cellerScroll = 0;
                    PlayerInfo.selectCelle(id);
                }
            }
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        if (showCeller) {
            int d = Mouse.getDWheel();
            if (d > 0) {
                cellerScroll = Math.max(0, cellerScroll - 12);
            } else if (d < 0) {
                cellerScroll += 12;
            }
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        // The same dim as behind the mod's window, not the game's grey gradient.
        drawRect(0, 0, this.width, this.height, ThemeKey.SHADE.get());
        screenIntro.begin(this.width, this.height, mouseX, mouseY);
        Minecraft mc = Minecraft.getMinecraft();
        int cardL = cardL();
        int cardT = cardT();

        int mx0 = cardL + 8;
        int my0 = cardT + 26;
        int mh = CARD_H - 34;

        // Handle drag to rotate 3D model
        if (Mouse.isButtonDown(0)) {
            boolean inPanel = mouseX >= mx0 && mouseX <= mx0 + MODEL_W
                    && mouseY >= my0 && mouseY <= my0 + mh;
            if (inPanel || lastDragX != -1) {
                if (lastDragX != -1) {
                    float dx = mouseX - lastDragX;
                    float dy = mouseY - lastDragY;
                    yawRotation -= dx * 1.5f;
                    pitchRotation = Math.max(-45f, Math.min(45f, pitchRotation - dy * 1.5f));
                }
                lastDragX = mouseX;
                lastDragY = mouseY;
            }
        } else {
            lastDragX = -1;
            lastDragY = -1;
            yawRotation += 0.5f; // continuous slow idle spin
        }

        // As the mod's window: one flat card, a header with the name on the
        // left and what this is on the right, and a thin line under it.
        int line = 0xFF000000 | ThemeKey.LINE.get();
        Gui.drawRect(cardL, cardT, cardL + CARD_W, cardT + CARD_H, Style.background());
        Style.drawOutline(cardL, cardT, cardL + CARD_W, cardT + CARD_H, line);
        Gui.drawRect(cardL + 1, cardT + 1, cardL + 4, cardT + 20, 0xFF000000 | Style.getAccentColor());
        FontGl.now().drawString(playerName, cardL + 10, cardT + 7, ThemeKey.TEXT.get());
        boolean friend = MassiveOsFreakyAddons.config.isBandeMember(rawName);
        Box icon = friendIcon();
        PEN.begin(FontGl.now(), 1f);
        Icons.draw(PEN, "venner", icon, friend ? Icon.State.ON : icon.has(mouseX, mouseY) ? Icon.State.NORMAL : Icon.State.OFF, 1f);
        String what = Lang.t(offline ? "Spiller Info, offline" : "Spiller Info");
        if (icon.has(mouseX, mouseY)) {
            what = Lang.t(friend ? "Fjern ven" : "Tilføj ven");
        } else if (gone != null) {
            String hearts = PlayerLogger.hearts(gone);
            what = Lang.t("Logget af") + " " + Lang.t(PlayerLogger.since(System.currentTimeMillis() - gone.timestamp) + " siden")
                    + (hearts.isEmpty() ? "" : ", " + hearts);
        }
        FontGl.now().drawString(what, cardL + CARD_W - 10 - FontGl.now().getStringWidth(what), cardT + 7,
                ThemeKey.TEXT_FAINT.get());
        Gui.drawRect(cardL + 1, cardT + 20, cardL + CARD_W - 1, cardT + 21, line);

        // Left: the figure, on a slightly darker floor of its own.
        Gui.drawRect(mx0, my0, mx0 + MODEL_W, my0 + mh, ThemeKey.MODEL.get());
        Style.drawOutline(mx0, my0, mx0 + MODEL_W, my0 + mh, 0x66000000 | ThemeKey.LINE.get());
        drawModel(mc, mx0, my0, MODEL_W, mh, mouseX, mouseY);

        // Right: info column.
        int x = mx0 + MODEL_W + 12;
        int y = cardT + 28;

        // Bande line shelved (detection unreliable) - see Esp.bandeTag.
        y = drawCelle(x, y);
        y += 6;

        FontGl.now().drawString(Lang.t("Rustning"), x, y, ThemeKey.TEXT_DIM.get());
        y += 12;
        if (offline) {
            Style.cardText(FontGl.now(), Lang.t(EnumChatFormatting.DARK_GRAY + "Ikke tilg\u00e6ngelig (offline)"), x + 4, y, ThemeKey.CARD_SLOT.get());
        } else {
            drawArmor(mc, x, y);
        }

        if (showCeller) {
            drawCellerPanel();
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
            screenIntro.end();
    }

    private void drawCellerPanel() {
        int px = cardL() + CARD_W + 6;
        int pw = 152;
        if (px + pw > this.width - 2) {
            px = this.width - 2 - pw;
        }
        int py = cardT();
        int pbottom = cardT() + CARD_H;
        Gui.drawRect(px, py, px + pw, pbottom, Style.background());
        Style.drawOutline(px, py, px + pw, pbottom, 0xFF000000 | ThemeKey.LINE.get());
        panelX = px;
        panelW = pw;
        panelTop = py;

        FontRenderer fr = FontGl.now();
        if (panelDetailId == null) {
            fr.drawString(Lang.t("Alle celler (" + PlayerInfo.getCelleCount() + ")"), px + 6, py + 6, ThemeKey.TEXT_DIM.get());
            drawRect(px + 6, py + 17, px + pw - 6, py + 18, 0xFF000000 | ThemeKey.LINE.get());

            List<String> ids = PlayerInfo.getCellerList();
            int listTop = py + 22;
            int listBottom = pbottom - 6;
            panelListTop = listTop;
            panelListBottom = listBottom;
            if (ids.isEmpty()) {
                Style.cardText(fr, Lang.t(EnumChatFormatting.GRAY + (PlayerInfo.isFindLoading() ? "henter..." : "ingen")), px + 6, listTop + 2, ThemeKey.CARD_DIM.get());
                return;
            }
            int lineH = 11;
            panelLineH = lineH;
            int max = Math.max(0, ids.size() * lineH - (listBottom - listTop));
            if (cellerScroll > max) {
                cellerScroll = max;
            }
            int y = listTop - cellerScroll;
            for (String id : ids) {
                if (y + lineH >= listTop && y <= listBottom) {
                    Style.cardText(fr, EnumChatFormatting.WHITE + id + EnumChatFormatting.GRAY + "  >", px + 8, y + 1, ThemeKey.CARD_TEXT.get());
                    String where = PlayerInfo.whereIs(id);
                    where = trimToWidth(where, pw - 30 - fr.getStringWidth(id));
                    fr.drawString(where, px + pw - 8 - fr.getStringWidth(where), y + 1, ThemeKey.CARD_FAINT.get());
                }
                y += lineH;
            }
            return;
        }

        // Detail view for the clicked celle.
        fr.drawString(Lang.t("< Tilbage"), px + 6, py + 6, 0xFF000000 | Style.getAccentColor());
        drawRect(px + 6, py + 17, px + pw - 6, py + 18, 0xFF000000 | ThemeKey.LINE.get());
        int dy = py + 22;
        fr.drawString(panelDetailId, px + 6, dy, ThemeKey.TEXT.get());
        dy += 12;

        PlayerInfo.Celle c = PlayerInfo.getSelectedCelle();
        if (c == null) {
            Style.cardText(fr, Lang.t(EnumChatFormatting.GRAY + (PlayerInfo.isSelectedLoading() ? "henter..." : "ingen info")), px + 8, dy, ThemeKey.CARD_DIM.get());
            return;
        }
        if (c.block != null && !c.block.isEmpty()) {
            Style.cardText(fr, Lang.t(EnumChatFormatting.GRAY + "Blok: " + EnumChatFormatting.WHITE + c.block), px + 8, dy, ThemeKey.CARD_TEXT.get());
            dy += 10;
        }
        if (c.gang != null) {
            Style.cardText(fr, Lang.t(EnumChatFormatting.GRAY + "Gang: " + EnumChatFormatting.WHITE + trimToWidth(c.gang, pw - 40)), px + 8, dy, ThemeKey.CARD_TEXT.get());
            dy += 10;
        }
        if (c.owner != null) {
            Style.cardText(fr, Lang.t(EnumChatFormatting.GRAY + "Ejer: " + EnumChatFormatting.WHITE + trimToWidth(c.owner, pw - 40)), px + 8, dy, ThemeKey.CARD_TEXT.get());
            dy += 10;
        }
        if (c.tid != null) {
            Style.cardText(fr, Lang.t(EnumChatFormatting.GRAY + "Tid: " + EnumChatFormatting.WHITE + trimToWidth(c.tid, pw - 34)), px + 8, dy, ThemeKey.CARD_TEXT.get());
            dy += 10;
        }
        if (!c.members.isEmpty()) {
            Style.cardText(fr, Lang.t(EnumChatFormatting.GRAY + "Medlemmer:"), px + 8, dy, ThemeKey.CARD_DIM.get());
            dy += 10;
            int room = Math.max(1, (pbottom - 4 - dy) / 11);
            cellerScroll = Math.min(cellerScroll, 12 * Math.max(0, c.members.size() - room)); // one notch of the wheel is one name
            for (int i = cellerScroll / 12; i < c.members.size() && room-- > 0; i++) {
                Heads.draw(c.members.get(i), px + 10, dy, 9);
                Style.cardText(fr, EnumChatFormatting.WHITE + trimToWidth(c.members.get(i), pw - 32), px + 23, dy + 1, ThemeKey.CARD_TEXT.get());
                dy += 11;
            }
        }
    }

    private void drawModel(Minecraft mc, int mx0, int my0, int mw, int mh, int mouseX, int mouseY) {
        // Offline: build the model lazily once the skin has been fetched.
        if (modelEntity == null && offline && !modelBroken) {
            SkinFetcher.Entry sk = SkinFetcher.get(rawName);
            if (sk.location == null) {
                String msg = "fejl".equals(sk.status) ? "Ingen skin fundet" : "Henter skin...";
                drawCenteredString(FontGl.now(), Lang.t(msg), mx0 + mw / 2, my0 + mh / 2 - 4, ThemeKey.CARD_DIM.get());
                return;
            }
            this.skin = sk.location;
            modelEntity = buildModel(sk.location, sk.slim, null);
        }

        if (modelEntity != null && !modelBroken
                && renderEntity3D(mc, modelEntity, mx0, my0, mw, mh, mouseX, mouseY)) {
            return;
        }

        // Fallbacks if the model couldn't build/render.
        if (offline && skin != null) {
            SkinFetcher.Entry sk = SkinFetcher.get(rawName);
            int s = Math.max(2, (mh - 20) / 32);
            drawSkinBody(mc, skin, mx0 + mw / 2, my0 + (mh - 32 * s) / 2, s, sk.slim, sk.legacy);
        } else {
            drawHead(mc, mx0 + mw / 2 - 16, my0 + 16, 32);
        }
    }

    /** The same figure, small, in the bubble with the answer. It turns slowly. */
    private void drawInBubble(int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getMinecraft();
        if (modelEntity == null && offline) {
            SkinFetcher.Entry sk = SkinFetcher.get(rawName);
            if (sk.location != null) {
                modelEntity = buildModel(sk.location, sk.slim, null);
            }
        }
        if (modelEntity == null || modelBroken || modelEntity.worldObj != mc.theWorld) {
            return;
        }
        boolean hide = mc.gameSettings.hideGUI;
        mc.gameSettings.hideGUI = true; // no name over it
        GlStateManager.pushMatrix();
        try {
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.color(1f, 1f, 1f, 1f);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240.0F, 240.0F);
            drawCustomEntityOnScreen(x + w / 2, y + h - 2, (int) (h / 2.15f),
                    20f + (float) Math.sin(System.currentTimeMillis() / 900.0) * 25f, 0f, modelEntity);
        } catch (Throwable t) {
            modelBroken = true;
        } finally {
            mc.gameSettings.hideGUI = hide;
            GlStateManager.popMatrix();
            GlStateManager.enableTexture2D();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.enableAlpha();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }

    /** Renders a living entity as the rotating 3D model in the panel. Returns false (and sets modelBroken) if it throws. */
    private boolean renderEntity3D(Minecraft mc, EntityLivingBase ent, int mx0, int my0, int mw, int mh, int mouseX, int mouseY) {
        try {
            ScaledResolution sr = new ScaledResolution(mc);
            int sf = sr.getScaleFactor();
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(mx0 * sf, mc.displayHeight - (my0 + mh) * sf, mw * sf, mh * sf);
            boolean prevHide = mc.gameSettings.hideGUI;
            // hideGUI makes Minecraft.isGuiEnabled() false, which the entity name
            // render checks - so this hides the floating name + health hearts.
            mc.gameSettings.hideGUI = true;
            try {
                int cx = mx0 + mw / 2;
                int feet = my0 + mh - 8;
                int scale = (int) (mh / 2.5);
                // Full-bright lightmap so the model isn't dark in dim areas.
                GlStateManager.color(1f, 1f, 1f, 1f);
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240.0F, 240.0F);
                drawCustomEntityOnScreen(cx, feet, scale, yawRotation, -pitchRotation, ent);
            } finally {
                mc.gameSettings.hideGUI = prevHide;
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            return true;
        } catch (Throwable t) {
            modelBroken = true;
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GlStateManager.color(1f, 1f, 1f, 1f);
            return false;
        }
    }

    private static void drawCustomEntityOnScreen(int posX, int posY, int scale, float yaw, float pitch, EntityLivingBase ent) {
        GlStateManager.enableColorMaterial();
        GlStateManager.pushMatrix();
        GlStateManager.translate((float)posX, (float)posY, 50.0F);
        GlStateManager.scale((float)(-scale), (float)scale, (float)scale);
        GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
        
        float f = ent.renderYawOffset;
        float f1 = ent.rotationYaw;
        float f2 = ent.rotationPitch;
        float f3 = ent.prevRotationYawHead;
        float f4 = ent.rotationYawHead;
        
        GlStateManager.rotate(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.rotate(-135.0F, 0.0F, 1.0F, 0.0F);
        
        GlStateManager.rotate(pitch, 1.0F, 0.0F, 0.0F);
        
        ent.renderYawOffset = yaw;
        ent.rotationYaw = yaw;
        ent.rotationPitch = pitch;
        ent.rotationYawHead = yaw;
        ent.prevRotationYawHead = yaw;
        
        net.minecraft.client.renderer.entity.RenderManager rendermanager = Minecraft.getMinecraft().getRenderManager();
        rendermanager.setPlayerViewY(180.0F);
        rendermanager.setRenderShadow(false);
        rendermanager.renderEntityWithPosYaw(ent, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F);
        rendermanager.setRenderShadow(true);
        
        ent.renderYawOffset = f;
        ent.rotationYaw = f1;
        ent.rotationPitch = f2;
        ent.prevRotationYawHead = f3;
        ent.rotationYawHead = f4;
        
        GlStateManager.popMatrix();
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.disableTexture2D();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    /** Builds the stable fake entity for the 3D model: the given skin, plus armor when supplied (online). */
    private EntityPlayer buildModel(ResourceLocation skinRL, boolean slimModel, ItemStack[] armorStacks) {
        if (skinRL == null) {
            return null;
        }
        try {
            World world = Minecraft.getMinecraft().theWorld;
            if (world == null) {
                return null;
            }
            GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("MassiveoInfo:" + rawName).getBytes()), rawName);
            FakeSkinPlayer f = new FakeSkinPlayer(world, profile, skinRL, slimModel);
            if (armorStacks != null) {
                // Equipment slots 1..4 = boots, leggings, chestplate, helmet.
                for (int i = 0; i < 4; i++) {
                    if (armorStacks[i] != null) {
                        f.setCurrentItemOrArmor(i + 1, armorStacks[i]);
                    }
                }
            }
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    static {
        try {
            net.minecraft.entity.EntityList.classToStringMapping.put(FakeSkinPlayer.class, "Player");
        } catch (Throwable ignored) {}
    }

    /** A minimal offline player entity that reports the fetched skin, so RenderPlayer draws it. */
    private static final class FakeSkinPlayer extends EntityOtherPlayerMP {
        private final ResourceLocation skinLoc;
        private final boolean slim;

        FakeSkinPlayer(World world, GameProfile profile, ResourceLocation skinLoc, boolean slim) {
            super(world, profile);
            this.skinLoc = skinLoc;
            this.slim = slim;
            try {
                this.getDataWatcher().updateObject(10, Byte.valueOf((byte) 127));
            } catch (Throwable ignored) {}
        }

        /** No name over the figure: LabyMod cannot make one for a player that is not in the world, and fails every frame. */
        @Override
        public boolean isInvisibleToPlayer(EntityPlayer viewer) {
            return true;
        }

        @Override
        public ResourceLocation getLocationSkin() {
            return skinLoc;
        }

        @Override
        public boolean hasSkin() {
            return skinLoc != null;
        }

        @Override
        public String getSkinType() {
            return slim ? "slim" : "default";
        }
    }

    private int drawCelle(int x, int y) {
        FontGl.now().drawString(Lang.t("Celle"), x, y, ThemeKey.TEXT_DIM.get());
        y += 11;
        int count = PlayerInfo.getCelleCount();
        String countStr = count > 0 ? String.valueOf(count) : (PlayerInfo.isFindLoading() ? "henter..." : "0");
        Style.cardText(FontGl.now(), Lang.t(EnumChatFormatting.GRAY + "Celler i alt: " + EnumChatFormatting.WHITE + countStr), x + 4, y, ThemeKey.CARD_TEXT.get());
        y += 11;

        // Inline button to open the "all celler" side panel (click a celle there
        // for its details).
        cbX = x + 4;
        cbY = y;
        cbW = INFO_W - 8;
        cbH = 13;
        boolean overBtn = lastMouseX >= cbX && lastMouseX <= cbX + cbW && lastMouseY >= cbY && lastMouseY <= cbY + cbH;
        btnHover.animateTo(overBtn || showCeller ? 1f : 0f, 120);
        Style.roundedRect(cbX, cbY, cbX + cbW, cbY + cbH, Style.mix(ThemeKey.BUTTON.get(), ThemeKey.BUTTON_HOVER.get(), btnHover.getValue()));
        if (showCeller) {
            Gui.drawRect(cbX, cbY + 2, cbX + 2, cbY + cbH - 2, 0xFF000000 | Style.getAccentColor());
        }
        String cb = Lang.t((showCeller ? "v " : "> ") + "Vis alle celler");
        FontGl.now().drawString(cb, cbX + (cbW - FontGl.now().getStringWidth(cb)) / 2, cbY + 3, ThemeKey.TEXT.get());
        y += cbH + 4;
        return y;
    }

    private void drawArmor(Minecraft mc, int x, int y) {
        RenderItem ri = mc.getRenderItem();
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableDepth();
        for (int idx = 0; idx < 4; idx++) {
            ItemStack s = armor[3 - idx];
            if (s != null) {
                ri.renderItemAndEffectIntoGUI(s, x, y + idx * ROW_H);
                ri.renderItemOverlayIntoGUI(this.fontRendererObj, s, x, y + idx * ROW_H, null);
            }
        }
        RenderHelper.disableStandardItemLighting();

        GlStateManager.disableLighting();
        for (int idx = 0; idx < 4; idx++) {
            int slot = 3 - idx;
            ItemStack s = armor[slot];
            int ry = y + idx * ROW_H;
            if (s == null) {
                Style.cardText(FontGl.now(), Lang.t(SLOT_NAMES[slot] + ": " + EnumChatFormatting.DARK_GRAY + "ingen"), x + 22, ry + 4, ThemeKey.CARD_SLOT.get());
                continue;
            }
            try {
                List<String> tip = s.getTooltip(mc.thePlayer, false);
                String name = tip.isEmpty() ? s.getDisplayName() : tip.get(0);
                drawString(FontGl.now(), trimToWidth(name, INFO_W - 24), x + 22, ry, ThemeKey.CARD_TEXT.get());
                StringBuilder ench = new StringBuilder();
                for (int k = 1; k < tip.size(); k++) {
                    String line = tip.get(k) == null ? "" : EnumChatFormatting.getTextWithoutFormattingCodes(tip.get(k)).trim();
                    if (line.isEmpty()) {
                        continue;
                    }
                    if (ench.length() > 0) {
                        ench.append(", ");
                    }
                    ench.append(line);
                }
                String enchLine = ench.length() > 0 ? ench.toString() : Lang.t("ingen fortryllelser");
                Style.cardText(FontGl.now(), EnumChatFormatting.GRAY + trimToWidth(enchLine, INFO_W - 24), x + 22, ry + 10, ThemeKey.CARD_DIM.get());
            } catch (Throwable t) {
                drawString(FontGl.now(), s.getDisplayName(), x + 22, ry, ThemeKey.CARD_TEXT.get());
            }
        }
    }

    private void drawHead(Minecraft mc, int x, int y, int size) {
        if (skin == null) {
            return;
        }
        try {
            GlStateManager.color(1f, 1f, 1f, 1f);
            mc.getTextureManager().bindTexture(skin);
            Gui.drawScaledCustomSizeModalRect(x, y, 8, 8, 8, 8, size, size, 64, 64);
            Gui.drawScaledCustomSizeModalRect(x, y, 40, 8, 8, 8, size, size, 64, 64);
        } catch (Throwable ignored) {
        }
    }

    /** Draws a flat, front-facing render of a skin (head/body/arms/legs + overlays), scaled by s. */
    private void drawSkinBody(Minecraft mc, ResourceLocation loc, int centerX, int topY, int s, boolean slim, boolean legacy) {
        try {
            GlStateManager.color(1f, 1f, 1f, 1f);
            mc.getTextureManager().bindTexture(loc);
            float th = legacy ? 32f : 64f;
            int armW = slim ? 3 : 4;
            int x0 = centerX - (2 * armW + 8) * s / 2;
            int headX = x0 + armW * s;
            int bodyY = topY + 8 * s;
            int legsY = bodyY + 12 * s;
            int leftArmX = x0 + (armW + 8) * s;

            // Base layer.
            part(headX, topY, 8, 8, 8, 8, s, th);
            part(x0, bodyY, 44, 20, armW, 12, s, th);                                   // right arm
            part(headX, bodyY, 20, 20, 8, 12, s, th);                                   // body
            part(leftArmX, bodyY, legacy ? 44 : 36, legacy ? 20 : 52, armW, 12, s, th); // left arm (mirror on legacy)
            part(headX, legsY, 4, 20, 4, 12, s, th);                                    // right leg
            part(x0 + (armW + 4) * s, legsY, legacy ? 4 : 20, legacy ? 20 : 52, 4, 12, s, th); // left leg

            // Overlay (hat + jacket + sleeves + pants) - hat always, rest 64x64 only.
            part(headX, topY, 40, 8, 8, 8, s, th);                                      // hat
            if (!legacy) {
                part(x0, bodyY, 44, 36, armW, 12, s, th);                               // right sleeve
                part(headX, bodyY, 20, 36, 8, 12, s, th);                               // jacket
                part(leftArmX, bodyY, 52, 52, armW, 12, s, th);                         // left sleeve
                part(headX, legsY, 4, 36, 4, 12, s, th);                                // right pant
                part(x0 + (armW + 4) * s, legsY, 4, 52, 4, 12, s, th);                  // left pant
            }
        } catch (Throwable ignored) {
        }
    }

    private void part(int x, int y, int u, int v, int uw, int vh, int s, float tileH) {
        Gui.drawScaledCustomSizeModalRect(x, y, u, v, uw, vh, uw * s, vh * s, 64.0F, tileH);
    }

    private String trimToWidth(String text, int maxWidth) {
        if (FontGl.now().getStringWidth(text) <= maxWidth) {
            return text;
        }
        return FontGl.now().trimStringToWidth(text, maxWidth - FontGl.now().getStringWidth("...")) + "...";
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
