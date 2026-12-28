package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * GUI for searching and assigning an item icon to a chest.
 */
public class GuiChestOrganizer extends FitScreen {

    private static final String[] PLACEMENTS = {"FRONT", "BACK", "LEFT", "RIGHT", "TOP", "BOTTOM"};
    private static final String[] PLACEMENT_LABELS = {"Foran", "Bagved", "Venstre side", "Højre side", "Top", "Bund"};

    private final BlockPos targetPos;
    private GuiTextField searchField;
    private final List<ItemStack> searchResults = new ArrayList<ItemStack>();
    private ItemStack selectedStack = null;
    private int selectedPlacementIdx = 0;
    private boolean loaded;
    private int scroll;

    private int guiWidth = 220;
    private int guiHeight = 210;
    private int startX;
    private int startY;

    private GuiButton saveButton;
    private GuiButton deleteButton;
    private GuiButton placementButton;

    private final AnimationValue panelAnim = new AnimationValue(0f);

    public GuiChestOrganizer(BlockPos targetPos) {
        this.targetPos = targetPos;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        panelAnim.setValueInstant(0.0f);
        panelAnim.animateTo(1.0f, 260);

        this.startX = (this.width - this.guiWidth) / 2;
        this.startY = (this.height - this.guiHeight) / 2;

        if (!loaded) {
            loaded = true;
            loadSaved();
        }
        String typed = searchField == null ? "" : searchField.getText();

        this.searchField = new GuiTextField(0, FontGl.now(), startX + 15, startY + 35, 190, 20);
        this.searchField.setMaxStringLength(32);
        this.searchField.setFocused(true);
        this.searchField.setText(typed);

        this.buttonList.clear();
        this.saveButton = new StyledButton(1, startX + 15, startY + 175, 60, 20, "Gem");
        this.deleteButton = new StyledButton(2, startX + 80, startY + 175, 60, 20, "Slet");
        GuiButton cancelButton = new StyledButton(3, startX + 145, startY + 175, 60, 20, "Afbryd");

        this.placementButton = new StyledButton(4, startX + 15, startY + 115, 190, 20, getPlacementButtonLabel());

        this.buttonList.add(saveButton);
        this.buttonList.add(deleteButton);
        this.buttonList.add(cancelButton);
        this.buttonList.add(placementButton);

        updateSearch();
    }

    /** What the chest has already, read once, before the buttons are made. */
    private void loadSaved() {
        Minecraft mc = Minecraft.getMinecraft();
        int dimension = mc.thePlayer != null ? mc.thePlayer.dimension : 0;
        String currentIcon = ChestOrganizerPositions.getIcon(targetPos, dimension);
        if (currentIcon != null && !currentIcon.isEmpty()) {
            String itemName = currentIcon;
            String placementName = "FRONT";
            if (currentIcon.contains(";")) {
                String[] parts = currentIcon.split(";");
                itemName = parts[0];
                placementName = parts[1];
            }
            Item item = Item.getByNameOrId(itemName);
            if (item != null) {
                this.selectedStack = new ItemStack(item);
            }
            for (int i = 0; i < PLACEMENTS.length; i++) {
                if (PLACEMENTS[i].equalsIgnoreCase(placementName)) {
                    this.selectedPlacementIdx = i;
                    break;
                }
            }
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    private void updateSearch() {
        this.searchResults.clear();
        String query = this.searchField.getText().trim().toLowerCase();

        for (Object obj : Item.itemRegistry) {
            Item item = (Item) obj;
            if (item == null) continue;
            
            ItemStack stack = new ItemStack(item);
            String displayName = stack.getDisplayName().toLowerCase();
            ResourceLocation loc = Item.itemRegistry.getNameForObject(item);
            String regName = loc != null ? loc.toString().toLowerCase() : "";

            if (query.isEmpty() || displayName.contains(query) || regName.contains(query)) {
                this.searchResults.add(stack);
            }
        }

        this.saveButton.enabled = (selectedStack != null);
        
        Minecraft mc = Minecraft.getMinecraft();
        int dimension = mc.thePlayer != null ? mc.thePlayer.dimension : 0;
        this.deleteButton.enabled = (ChestOrganizerPositions.getIcon(targetPos, dimension) != null);
    }

    private String getPlacementButtonLabel() {
        return "Placering: " + PLACEMENT_LABELS[selectedPlacementIdx];
    }

    @Override
    public void updateScreen() {
        this.searchField.updateCursorCounter();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (this.searchField.textboxKeyTyped(typedChar, keyCode)) {
            scroll = 0;
            updateSearch();
            return;
        }

        if (keyCode == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(null);
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = org.lwjgl.input.Mouse.getEventDWheel();
        if (wheel != 0) {
            int last = Math.max(0, (searchResults.size() + 8) / 9 - 2);
            scroll = Math.max(0, Math.min(last, scroll + (wheel > 0 ? -1 : 1)));
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        this.searchField.mouseClicked(mouseX, mouseY, mouseButton);

        int gridX = startX + 15;
        int gridY = startY + 65;

        for (int i = scroll * 9; i < Math.min(this.searchResults.size(), scroll * 9 + 18); i++) {
            int row = i / 9 - scroll;
            int col = i % 9;
            int slotX = gridX + col * 21;
            int slotY = gridY + row * 21;

            if (mouseX >= slotX && mouseX <= slotX + 18 && mouseY >= slotY && mouseY <= slotY + 18) {
                this.selectedStack = this.searchResults.get(i);
                this.saveButton.enabled = true;
                break;
            }
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        Minecraft mc = Minecraft.getMinecraft();
        int dimension = mc.thePlayer != null ? mc.thePlayer.dimension : 0;

        if (button.id == 1 && selectedStack != null) {
            ResourceLocation loc = Item.itemRegistry.getNameForObject(selectedStack.getItem());
            if (loc != null) {
                String val = loc.toString() + ";" + PLACEMENTS[selectedPlacementIdx];
                ChestOrganizerPositions.setIcon(targetPos, dimension, val);
                Toasts.say(EnumChatFormatting.GRAY + "[Kister] Ikon gemt.");
            }
            this.mc.displayGuiScreen(null);
        } else if (button.id == 2) {
            ChestOrganizerPositions.removeIcon(targetPos, dimension);
            Toasts.say(EnumChatFormatting.GRAY + "[Kister] Ikon slettet.");
            this.mc.displayGuiScreen(null);
        } else if (button.id == 3) {
            this.mc.displayGuiScreen(null);
        } else if (button.id == 4) {
            selectedPlacementIdx = (selectedPlacementIdx + 1) % PLACEMENTS.length;
            button.displayString = getPlacementButtonLabel();
        }
    }

    @Override
    void drawFitted(int mouseX, int mouseY, float partialTicks) {
        drawRect(0, 0, this.width, this.height, ThemeKey.REPLY_SHADE.get());

        float pVal = panelAnim.getValue();
        float offsetY = (1.0f - pVal) * 12.0f;

        GL11.glPushMatrix();
        GL11.glTranslatef(0.0f, -offsetY, 0.0f);

        Style.panel(startX, startY, startX + guiWidth, startY + guiHeight);

        drawCenteredString(FontGl.now(), Lang.t("Ikon på kisten"), startX + guiWidth / 2, startY + 10, ThemeKey.TEXT.get());
        drawString(FontGl.now(), Lang.t("Søg"), startX + 15, startY + 24, ThemeKey.TEXT_DIM.get());

        this.searchField.drawTextBox();

        int gridX = startX + 15;
        int gridY = startY + 65;

        RenderHelper.enableGUIStandardItemLighting();
        ItemStack hoveredStack = null;

        for (int i = scroll * 9; i < Math.min(this.searchResults.size(), scroll * 9 + 18); i++) {
            int row = i / 9 - scroll;
            int col = i % 9;
            int slotX = gridX + col * 21;
            int slotY = gridY + row * 21;

            boolean isHovered = mouseX >= slotX && mouseX <= slotX + 18 && mouseY >= slotY && mouseY <= slotY + 18;
            boolean isSelected = selectedStack != null && selectedStack.getItem() == this.searchResults.get(i).getItem();

            if (isSelected) {
                drawRect(slotX - 1, slotY - 1, slotX + 17, slotY + 17, Style.getAccentColor());
            } else if (isHovered) {
                drawRect(slotX - 1, slotY - 1, slotX + 17, slotY + 17, 0x55000000 | ThemeKey.SLOT.get());
            }

            drawRect(slotX, slotY, slotX + 16, slotY + 16, ThemeKey.SLOT_BACK.get());
            this.itemRender.renderItemIntoGUI(this.searchResults.get(i), slotX, slotY);

            if (isHovered) {
                hoveredStack = this.searchResults.get(i);
            }
        }

        if (selectedStack != null) {
            drawString(FontGl.now(), Lang.t("Valgt:"), startX + 15, startY + 150, ThemeKey.CARD_NOTE.get());
            this.itemRender.renderItemIntoGUI(selectedStack, startX + 50, startY + 147);
            drawString(FontGl.now(), selectedStack.getDisplayName(), startX + 72, startY + 151, ThemeKey.CARD_TEXT.get());
        } else {
            drawString(FontGl.now(), Lang.t("Intet ikon valgt"), startX + 15, startY + 150, ThemeKey.CARD_NOTE.get());
        }

        RenderHelper.disableStandardItemLighting();

        buttons(mouseX, mouseY, partialTicks);

        if (hoveredStack != null) {
            renderToolTip(hoveredStack, mouseX, mouseY);
        }

        GL11.glPopMatrix();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
