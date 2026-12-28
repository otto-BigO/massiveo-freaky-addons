package com.otto.cellescanner;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What else Big Items makes large. On the left what is large from the start,
 * then the bag, then every item in the game, and a line to search them. On the right the player's
 * own list, or, once an item is clicked, what it has to have on it: a
 * Sharpness of at least 5, any enchantment at all, a certain name.
 */
public class GuiBigItems extends FitScreen {

    private static final int SAVE = 1, BACK = 2;
    private static final int COLS = 9, ROWS = 9, CELL = 20, GRID = COLS * CELL;
    private static final int SIDE = 130, GAP = 14, LINE = 15, MAX_LEVEL = 10;

    private static final class Thing {
        final ItemStack stack;
        final String words;
        /** Which part of the grid it is in. */
        final int part;

        Thing(ItemStack stack, int part) {
            this.stack = stack;
            this.part = part;
            StringBuilder on = new StringBuilder();
            for (Map.Entry<String, Integer> e : BigList.enchants(stack).entrySet()) { // "protection 4" and "p4"
                on.append(' ').append(e.getKey().replace('_', ' ')).append(' ').append(e.getValue())
                        .append(' ').append(e.getKey().charAt(0)).append(e.getValue());
            }
            this.words = (EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName()) + " "
                    + String.valueOf(Item.itemRegistry.getNameForObject(stack.getItem())).replace('_', ' ') + on + (stack.isItemEnchanted() ? " enchanted" : "")).toLowerCase(Locale.ROOT);
        }
    }

    private static final int USUAL = 0, BAG = 1, REST = 2;

    private final ScreenIntro intro = new ScreenIntro();
    private final List<Thing> all = new ArrayList<Thing>();
    /** What the search leaves; null fills up the last row of a part. */
    private final List<Thing> found = new ArrayList<Thing>();
    private GuiTextField search;
    private int scroll, sideScroll;
    private boolean dragging;

    /** The item being set up, or null when the list is shown. */
    private ItemStack item;
    private String kind, name = "", editing;
    private boolean withName;
    private final Map<String, Integer> levels = new TreeMap<String, Integer>();
    private final List<String> offered = new ArrayList<String>();

    private static List<String> list() {
        return MassiveOsFreakyAddons.config.bigItemsList;
    }

    private int left() {
        return this.width / 2 - (GRID + GAP + SIDE) / 2;
    }

    private int side() {
        return left() + GRID + GAP;
    }

    private int gridTop() {
        return this.height / 2 - 80;
    }

    private int bottom() {
        return gridTop() + ROWS * CELL;
    }

    private int sideTop() {
        return gridTop() + (item == null ? 0 : 4);
    }

    /** How many lines there is room for on the right. */
    private int sideRows() {
        return (bottom() - 24 - sideTop()) / LINE;
    }

    @Override
    public void initGui() {
        intro.restart();
        Keyboard.enableRepeatEvents(true);
        if (all.isEmpty()) {
            gather();
        }
        String was = search == null ? "" : search.getText();
        search = new GuiTextField(0, FontGl.now(), left() + 5, gridTop() - 18, GRID - 10, 12);
        search.setEnableBackgroundDrawing(false);
        search.setMaxStringLength(40);
        search.setText(was);
        search.setFocused(true);
        look();
        buttons();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    private void gather() {
        for (ItemStack s : BigItems.usual()) {
            all.add(new Thing(s, USUAL));
        }
        Set<String> seen = new HashSet<String>();
        for (ItemStack s : this.mc.thePlayer.inventory.mainInventory) {
            String e = BigList.exact(s);
            if (e != null && seen.add(e)) {
                all.add(new Thing(s.copy(), BAG));
            }
        }
        seen.clear();
        IBakedModel missing = this.itemRender.getItemModelMesher().getModelManager().getMissingModel();
        for (Item i : Item.itemRegistry) {
            List<ItemStack> kinds = new ArrayList<ItemStack>();
            try {
                i.getSubItems(i, null, kinds);
                for (ItemStack s : kinds) {
                    String k = BigList.kind(s);
                    if (k != null && this.itemRender.getItemModelMesher().getItemModel(s) != missing && seen.add(k)) {
                        all.add(new Thing(s, REST));
                    }
                }
            } catch (RuntimeException e) {
                System.err.println("[CelleScanner] Big Items skips " + i + ": " + e);
            }
        }
    }

    private void look() {
        String[] words = search.getText().trim().toLowerCase(Locale.ROOT).replace('_', ' ').split("\\s+");
        found.clear();
        int part = USUAL;
        for (Thing t : all) {
            boolean fits = true;
            for (String w : words) {
                fits &= t.words.contains(w);
            }
            if (!fits) {
                continue;
            }
            if (part != t.part) {
                part = t.part;
                while (found.size() % COLS != 0) {
                    found.add(null);
                }
            }
            found.add(t);
        }
        scroll = 0;
    }

    private void buttons() {
        this.buttonList.clear();
        int y = bottom() - 18;
        if (item == null) {
            this.buttonList.add(new StyledButton(BACK, side(), y, SIDE, 18, "Tilbage"));
            return;
        }
        int w = (SIDE - 4) / 2;
        StyledButton save = new StyledButton(SAVE, side(), y, w, 18, editing != null ? "Gem" : "Gør stort");
        save.enabled = editing != null || list().size() < BigList.MOST;
        this.buttonList.add(save);
        this.buttonList.add(new StyledButton(BACK, side() + SIDE - w, y, w, 18, editing != null ? "Fjern" : "Fortryd"));
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (item == null) {
            CelleActions.openHub();
            return;
        }
        if (button.id == SAVE) {
            String now = BigList.entry(kind, levels, withName ? name : "");
            int at = editing == null ? -1 : list().indexOf(editing);
            if (at >= 0) {
                list().remove(at);
            }
            if (!list().contains(now)) {
                list().add(at >= 0 ? at : list().size(), now);
            }
            MassiveOsFreakyAddons.config.save();
        } else if (editing != null) {
            list().remove(editing);
            MassiveOsFreakyAddons.config.save();
        }
        choose(null, null);
    }

    /** Shows what an item can have on it. With an entry it is one from the list, to be changed. */
    private void choose(ItemStack s, String entry) {
        item = s;
        editing = entry;
        sideScroll = 0;
        levels.clear();
        offered.clear();
        if (s != null) {
            String[] p = entry == null ? null : entry.split("\\|", 3);
            kind = p == null ? BigList.kind(s) : p[0];
            name = p == null ? BigList.nameOf(s) : p.length > 2 ? p[2] : "";
            withName = !name.isEmpty();
            levels.putAll(p == null ? BigList.enchants(s) : p.length > 1 ? BigList.split(p[1]) : new TreeMap<String, Integer>());
            for (int pass = 0; pass < 3; pass++) { // what is on it, what fits it, the rest
                for (Map.Entry<Integer, String> e : new TreeMap<Integer, String>(BigList.names()).entrySet()) {
                    Enchantment of = Enchantment.getEnchantmentById(e.getKey());
                    int belongs = levels.containsKey(e.getValue()) ? 0 : of.type != null && of.type.canEnchantItem(s.getItem()) ? 1 : 2;
                    if (belongs == pass) {
                        offered.add(e.getValue());
                    }
                }
            }
        }
        buttons();
    }

    // The lines on the right for an item: any enchantment, its name if it has one, then each enchantment.

    private int before() {
        return name.isEmpty() ? 1 : 2;
    }

    private int lines() {
        return item == null ? list().size() : before() + offered.size();
    }

    private void press(int line, boolean up) {
        if (line == 0) {
            if (levels.remove(BigList.ANY) == null) {
                levels.put(BigList.ANY, 1);
            }
        } else if (line < before()) {
            withName = !withName;
        } else {
            String e = offered.get(line - before());
            int had = levels.containsKey(e) ? levels.get(e) : 0, top = Math.max(MAX_LEVEL, had);
            int now = had + (up ? 1 : -1);
            now = now < 0 ? top : now > top ? 0 : now;
            if (now == 0) {
                levels.remove(e);
            } else {
                levels.put(e, now);
            }
        }
    }

    private int lineAt(int mx, int my) {
        int top = sideTop() + (item == null ? 0 : 20), room = room();
        if (mx < side() || mx >= side() + SIDE || my < top || my >= top + room * LINE) {
            return -1;
        }
        int i = (my - top) / LINE + sideScroll;
        return i < lines() ? i : -1;
    }

    private int room() {
        return item == null ? sideRows() : sideRows() - 1;
    }

    private Thing at(int mx, int my) {
        int dx = mx - left(), dy = my - gridTop();
        if (dx < 0 || dy < 0 || dx >= GRID || dy >= ROWS * CELL) {
            return null;
        }
        int i = (dy / CELL + scroll) * COLS + dx / CELL;
        return i < found.size() ? found.get(i) : null;
    }

    private int most() {
        return Math.max(0, (found.size() + COLS - 1) / COLS - ROWS);
    }

    private void drag(int my) {
        scroll = Math.max(0, Math.min(most(), Math.round((my - gridTop() - 8) * most() / (float) (ROWS * CELL - 16))));
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        boolean had = item != null;
        super.mouseClicked(mx, my, button);
        if (had != (item != null) || this.mc.currentScreen != this) {
            return; // a button was pressed, and something else lies there now
        }
        search.setFocused(true);
        if (button == 0 && most() > 0 && mx >= left() + GRID && mx < left() + GRID + 8 && my >= gridTop() && my < bottom()) {
            dragging = true;
            drag(my);
            return;
        }
        Thing t = at(mx, my);
        int line = lineAt(mx, my);
        if (t != null) {
            choose(t.stack, null);
        } else if (line >= 0 && item == null) {
            String e = list().get(line);
            ItemStack s = BigList.stackOf(e);
            if (s == null) { // from a mod that is no longer here
                list().remove(line);
                MassiveOsFreakyAddons.config.save();
            } else {
                choose(s, e);
            }
        } else if (line >= 0) {
            press(line, button == 0 && mx >= side() + SIDE - 24 || button == 0 && line < before());
        } else {
            return;
        }
        SoundGl.click();
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long since) {
        if (dragging) {
            drag(my);
        }
    }

    @Override
    protected void mouseReleased(int mx, int my, int state) {
        super.mouseReleased(mx, my, state);
        dragging = false;
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Integer.signum(Mouse.getEventDWheel());
        if (wheel == 0) {
            return;
        }
        if (Mouse.getEventX() * this.width / this.mc.displayWidth >= left() + GRID + 8) {
            sideScroll = Math.max(0, Math.min(Math.max(0, lines() - room()), sideScroll - wheel));
        } else {
            scroll = Math.max(0, Math.min(most(), scroll - wheel * 2));
        }
    }

    @Override
    protected void keyTyped(char typed, int key) throws IOException {
        if (key == Keyboard.KEY_ESCAPE) {
            super.keyTyped(typed, key);
        } else if (search.textboxKeyTyped(typed, key)) {
            look();
        }
    }

    @Override
    public void updateScreen() {
        search.updateCursorCounter();
    }

    @Override
    void drawFitted(int mx, int my, float part) {
        drawRect(0, 0, this.width, this.height, ThemeKey.REPLY_SHADE.get());
        intro.begin(this.width, this.height, mx, my);
        int x = left(), y = gridTop(), sx = side();
        Style.panel(x - 7, y - 30, sx + SIDE + 7, bottom() + 8);

        drawRect(x, y - 22, x + GRID, y - 6, ThemeKey.REPLY_FIELD.get());
        Style.drawOutline(x, y - 22, x + GRID, y - 6, 0xFF000000 | (search.getText().isEmpty() ? ThemeKey.LINE.get() : ThemeKey.ACCENT.get()));
        if (search.getText().isEmpty()) {
            text(Lang.t("Søg i alle items"), x + 13, y - 18, GRID - 14, ThemeKey.TEXT_FAINT.get());
        }
        search.drawTextBox();

        Thing over = at(mx, my);
        for (int i = 0; i < ROWS * COLS; i++) {
            int n = i + scroll * COLS;
            Thing t = n < found.size() ? found.get(n) : null;
            if (t != null) {
                cell(t.stack, x + i % COLS * CELL, y + i / COLS * CELL, t == over, item != null && item == t.stack,
                        BigItems.always(MassiveOsFreakyAddons.config, t.stack) || BigList.has(list(), t.stack));
            }
        }
        if (found.isEmpty()) {
            text(Lang.t("Ingen items hedder det."), x, y + 4, GRID, ThemeKey.TEXT_DIM.get());
        }
        if (most() > 0) {
            int h = Math.max(16, ROWS * CELL * ROWS / (most() + ROWS)), by = y + (ROWS * CELL - h) * scroll / most();
            drawRect(x + GRID + 3, by, x + GRID + 6, by + h, 0xFF000000 | ThemeKey.SCROLL.get());
        }

        if (item == null) {
            text(Lang.t("Dine egne"), sx, y - 18, SIDE, ThemeKey.TEXT.get());
            mine(sx, sideTop(), lineAt(mx, my));
        } else {
            text(item.getDisplayName(), sx, y - 18, SIDE, ThemeKey.TEXT.get());
            asked(sx, sideTop(), mx, lineAt(mx, my));
        }
        if (lines() > room()) {
            int top = sideTop() + (item == null ? 0 : 20), high = room() * LINE, h = Math.max(10, high * room() / lines());
            int by = top + (high - h) * sideScroll / (lines() - room());
            drawRect(sx + SIDE + 2, by, sx + SIDE + 4, by + h, 0xFF000000 | ThemeKey.SCROLL.get());
        }
        buttons(mx, my, part);
        intro.end();
        if (over != null) {
            tip(over, mx, my);
        } else if (item == null && lineAt(mx, my) >= 0) {
            String e = list().get(lineAt(mx, my));
            ItemStack s = BigList.stackOf(e);
            if (s != null) {
                List<String> l = new ArrayList<String>();
                l.add(s.getDisplayName());
                for (String on : BigList.lines(e)) {
                    l.add(EnumChatFormatting.GRAY + on);
                }
                drawHoveringText(l, mx, my, FontGl.now());
                GlStateManager.disableLighting();
            }
        }
    }

    private void text(String s, int x, int y, int w, int colour) {
        String t = FontGl.now().getStringWidth(s) <= w ? s : FontGl.now().trimStringToWidth(s, w - 6) + "..";
        drawString(FontGl.now(), t, x, y, colour);
    }

    private void mine(int x, int y, int over) {
        if (list().isEmpty()) {
            int ty = y + 2;
            for (Object l : FontGl.now().listFormattedStringToWidth(Lang.t("Klik på et item for at gøre det stort."), SIDE)) {
                drawString(FontGl.now(), (String) l, x, ty, ThemeKey.TEXT_DIM.get());
                ty += 11;
            }
            return;
        }
        sideScroll = Math.max(0, Math.min(sideScroll, list().size() - room()));
        for (int i = sideScroll; i < Math.min(list().size(), sideScroll + room()); i++, y += LINE) {
            if (i == over) {
                drawRect(x - 2, y, x + SIDE, y + LINE - 1, Style.fade(ThemeKey.BUTTON.get(), 0.6f));
            }
            ItemStack s = BigList.stackOf(list().get(i));
            if (s == null) {
                text(list().get(i), x, y + 3, SIDE, ThemeKey.TEXT_FAINT.get());
                continue;
            }
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y + 1, 0);
            GlStateManager.scale(0.75f, 0.75f, 1f);
            icon(s, 0, 0);
            GlStateManager.popMatrix();
            List<String> on = BigList.lines(list().get(i));
            // The picture says what it is, so what it must have on it gets the room.
            text(on.isEmpty() ? s.getDisplayName() : on.get(0) + (on.size() > 1 ? " +" + (on.size() - 1) : ""), x + 16, y + 3, SIDE - 16, ThemeKey.TEXT_ITEM.get());
        }
    }

    private void asked(int x, int y, int mx, int over) {
        icon(item, x, y - 2);
        text(name.isEmpty() ? kind.substring(kind.indexOf(':') + 1).replace('_', ' ') : name, x + 20, y + 3, SIDE - 20, ThemeKey.TEXT_DIM.get());
        y += 20;
        for (int i = sideScroll; i < Math.min(lines(), sideScroll + room()); i++, y += LINE) {
            String label, value;
            boolean on;
            if (i < before()) {
                on = i == 0 ? levels.containsKey(BigList.ANY) : withName;
                label = Lang.t(i == 0 ? "Enchanted" : "Med navnet");
                value = Lang.t(on ? "Ja" : "Nej");
            } else {
                String e = offered.get(i - before());
                on = levels.containsKey(e);
                label = StatCollector.translateToLocal(Enchantment.getEnchantmentByLocation(e).getName());
                value = on ? levels.get(e) + "+" : "-";
            }
            if (i == over) {
                drawRect(x - 2, y, x + SIDE, y + LINE - 1, Style.fade(ThemeKey.BUTTON.get(), 0.6f));
            }
            text(label, x, y + 3, SIDE - 50, on ? ThemeKey.TEXT.get() : ThemeKey.TEXT_DIM.get());
            int mid = x + SIDE - 24, colour = on ? 0xFF000000 | ThemeKey.ACCENT.get() : ThemeKey.TEXT_FAINT.get();
            drawString(FontGl.now(), value, mid - FontGl.now().getStringWidth(value) / 2, y + 3, colour);
            if (i >= before()) {
                boolean up = i == over && mx >= mid, down = i == over && mx < mid;
                drawString(FontGl.now(), "<", mid - 21, y + 3, down ? ThemeKey.TEXT.get() : ThemeKey.TEXT_FAINT.get());
                drawString(FontGl.now(), ">", mid + 16, y + 3, up ? ThemeKey.TEXT.get() : ThemeKey.TEXT_FAINT.get());
            }
        }
    }

    private void cell(ItemStack s, int x, int y, boolean over, boolean chosen, boolean large) {
        drawRect(x + 1, y + 1, x + CELL - 1, y + CELL - 1,
                large ? Style.fade(ThemeKey.ACCENT.get(), 0.4f)
                        : over || chosen ? 0x44000000 | ThemeKey.SLOT.get() : 0x22000000 | ThemeKey.SLOT.get());
        icon(s, x + 2, y + 2);
        if (chosen) {
            GlStateManager.disableDepth();
            Style.drawOutline(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0xFF000000 | ThemeKey.ACCENT.get());
            GlStateManager.enableDepth();
        }
    }

    private void icon(ItemStack s, int x, int y) {
        GlStateManager.enableRescaleNormal();
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableDepth();
        this.itemRender.renderItemAndEffectIntoGUI(s, x, y);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.disableLighting();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private void tip(Thing t, int mx, int my) {
        List<String> l = new ArrayList<String>();
        l.add(t.stack.getDisplayName());
        for (Map.Entry<String, Integer> e : BigList.enchants(t.stack).entrySet()) {
            l.add(EnumChatFormatting.GRAY + Enchantment.getEnchantmentByLocation(e.getKey()).getTranslatedName(e.getValue()));
        }
        if (t.part == BAG) {
            l.add(EnumChatFormatting.DARK_GRAY + Lang.t("I din taske"));
        }
        if (BigItems.always(MassiveOsFreakyAddons.config, t.stack) || BigList.has(list(), t.stack)) {
            l.add(EnumChatFormatting.GREEN + Lang.t("Vises stort"));
        }
        drawHoveringText(l, mx, my, FontGl.now());
        GlStateManager.disableLighting();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
