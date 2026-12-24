package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * The letters of the theme, for everything the mod writes. It passes for one of
 * the game's own, so whoever writes need not know which it is, and it asks the
 * graphics card how large it is going to be seen, so the letters are made in
 * just that size and are as sharp as the monitor is.
 */
final class FontGl extends FontRenderer {

    private static final int SIDE = 1024;
    /** How many sizes are kept at once. */
    private static final int SHEETS = 6;

    private static FontGl ours;
    private static boolean broken;

    private final Minecraft mc;
    private Letters letters;
    private final Letters.Spare spare = new Letters.Spare() {
        @Override
        public int width(char c) {
            return mc.fontRendererObj.getCharWidth(c);
        }
    };

    private FontGl(Minecraft mc) {
        super(mc.gameSettings, new ResourceLocation("textures/font/ascii.png"), mc.getTextureManager(), false);
        this.mc = mc;
    }

    /** What the mod is to write with now: the game's own, or that of the theme. */
    static FontRenderer now() {
        Minecraft mc = Minecraft.getMinecraft();
        FontGl own = own();
        return own == null ? mc.fontRendererObj : own;
    }

    /** Null when it is the game's own. */
    static FontGl own() {
        if (Feel.live.font == Feel.Font.GAME || broken) {
            return null;
        }
        Letters l = Letters.of(Feel.live);
        if (l == null) {
            return null;
        }
        try {
            if (ours == null) {
                ours = new FontGl(Minecraft.getMinecraft());
            }
        } catch (Throwable t) { // a game that has made its own changes to how it writes
            broken = true;
            System.err.println("[CelleScanner] The game's own letters are used: " + t);
            return null;
        }
        if (ours.letters != l) {
            ours.letters = l;
            ours.forget();
        }
        return ours;
    }

    /** One that was given: the game's own stands for whichever is on. */
    static FontRenderer of(FontRenderer f) {
        return f == Minecraft.getMinecraft().fontRendererObj ? now() : f;
    }

    // ---- what the letters are kept on ----------------------------------------------------------

    private static final class Cell {
        float u, v;
        Ttf.Pixels p;
    }

    /** One size of them, on the graphics card. */
    private static final class Sheet {
        final float scale;
        int id, x = 8, y = 1, row;
        boolean full;
        long used;
        final Map<Character, Cell> cells = new HashMap<Character, Cell>();

        Sheet(float scale) {
            this.scale = scale;
        }
    }

    private final Map<Integer, Sheet> sheets = new HashMap<Integer, Sheet>();
    /** When a size was asked for first, and last. One that comes and goes, as when something grows, is not worth a sheet. */
    private final Map<Integer, long[]> asked = new HashMap<Integer, long[]>();
    private ByteBuffer none;
    private final ByteBuffer bytes = BufferUtils.createByteBuffer(402 * 402 * 4);

    private void forget() {
        for (Sheet s : sheets.values()) {
            TextureUtil.deleteTexture(s.id);
        }
        sheets.clear();
        asked.clear();
    }

    private Sheet make(int key, float scale) {
        if (sheets.size() >= SHEETS) {
            int oldest = 0;
            long when = Long.MAX_VALUE;
            for (Map.Entry<Integer, Sheet> e : sheets.entrySet()) {
                if (e.getValue().used < when) {
                    when = e.getValue().used;
                    oldest = e.getKey();
                }
            }
            TextureUtil.deleteTexture(sheets.remove(oldest).id);
        }
        Sheet s = new Sheet(scale);
        s.id = TextureUtil.glGenTextures();
        GlStateManager.bindTexture(s.id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        if (none == null) { // white that cannot be seen, so the edges of the letters are not darker
            none = BufferUtils.createByteBuffer(SIDE * SIDE * 4);
            byte[] line = new byte[SIDE * 4];
            for (int i = 0; i < line.length; i++) {
                line[i] = (byte) (i % 4 == 3 ? 0 : -1);
            }
            for (int i = 0; i < SIDE; i++) {
                none.put(line);
            }
        }
        none.clear();
        store();
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, SIDE, SIDE, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, none);
        byte[] white = new byte[36];
        java.util.Arrays.fill(white, (byte) -1);
        put(white, 6, 6, 0, 0); // for lines, and for the card behind a name
        sheets.put(key, s);
        return s;
    }

    private static void store() {
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
    }

    private void put(byte[] much, int w, int h, int x, int y) {
        bytes.clear();
        for (int i = 0; i < w * h; i++) {
            bytes.put((byte) -1).put((byte) -1).put((byte) -1).put(much[i]);
        }
        bytes.flip();
        store();
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, bytes);
    }

    /** Null when there is nothing to see. The sheet has to be bound. */
    private Cell cell(Sheet s, char c) {
        Cell is = s.cells.get(c);
        if (is == null && !s.cells.containsKey(c)) {
            Ttf.Pixels p = letters.draw(c, s.scale);
            if (p != null) {
                if (s.x + p.w + 1 > SIDE) {
                    s.x = 1;
                    s.y += s.row + 1;
                    s.row = 0;
                }
                if (s.y + p.h + 1 > SIDE) {
                    s.full = true; // begun again the next time something is written
                    return null;
                }
                is = new Cell();
                is.p = p;
                is.u = s.x;
                is.v = s.y;
                put(p.much, p.w, p.h, s.x, s.y);
                s.x += p.w + 1;
                s.row = Math.max(s.row, Math.max(7, p.h));
            }
            s.cells.put(c, is);
        }
        return is;
    }

    /** The one for letters seen this large. @param flat straight on, so every pixel counts */
    private Sheet sheet(float scale, boolean flat) {
        scale = Math.max(0.5f, Math.min(24f, scale));
        long now = System.currentTimeMillis();
        int key = Math.round(scale * 64);
        Sheet s = sheets.get(key);
        if (s == null) {
            boolean stays = false;
            if (flat) {
                long[] a = asked.get(key);
                if (a == null || now - a[1] > 250) {
                    if (asked.size() > 200) {
                        asked.clear();
                    }
                    asked.put(key, a = new long[] {now, now});
                }
                a[1] = now;
                stays = now - a[0] > 120;
            }
            if (!stays) { // the nearest there is one for, and rather too large
                scale = scale <= 4 ? (float) Math.ceil(scale * 1.999f) / 2f : scale <= 8 ? (float) Math.ceil(scale - 0.001f) : (float) Math.ceil(scale / 4 - 0.001f) * 4;
                key = Math.round(scale * 64);
                s = sheets.get(key);
            }
        }
        if (s != null && s.full) {
            TextureUtil.deleteTexture(s.id);
            sheets.remove(key);
            s = null;
        }
        if (s == null) {
            s = make(key, scale);
        }
        s.used = now;
        return s;
    }

    // ---- writing ---------------------------------------------------------------------------------

    private static final FloatBuffer SIXTEEN = BufferUtils.createFloatBuffer(16);
    private final float[] m = new float[16], p = new float[16];

    private static void read(int which, float[] into) {
        SIXTEEN.clear();
        GL11.glGetFloat(which, SIXTEEN);
        SIXTEEN.get(into);
    }

    /** Where the text begins on the monitor, and how many pixels one of its units is. */
    private float ax, ay, atX, atY;
    private boolean flat;

    private void look(float x, float y) {
        read(GL11.GL_MODELVIEW_MATRIX, m);
        read(GL11.GL_PROJECTION_MATRIX, p);
        float w = mc.displayWidth / 2f, h = mc.displayHeight / 2f;
        flat = p[15] == 1f && p[11] == 0f && Math.abs(m[1]) + Math.abs(m[4]) < 0.0001f && m[0] * p[0] > 0 && m[5] * p[5] < 0;
        if (flat) {
            ax = p[0] * m[0] * w;
            ay = -p[5] * m[5] * h;
            atX = (p[0] * (m[0] * x + m[12]) + p[12] + 1) * w;
            atY = (1 - p[5] * (m[5] * y + m[13]) - p[13]) * h;
        } else {
            float far = p[15] == 1f ? 1f : Math.max(0.05f, -(m[2] * x + m[6] * y + m[14]));
            ax = ay = (float) Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]) * Math.abs(p[5]) * h / far;
        }
    }

    private float draw(String s, float x, float y, int argb, boolean dark) {
        look(x, y + letters.base());
        Sheet sheet = sheet(ay, flat);
        GlStateManager.bindTexture(sheet.id);
        boolean same = flat && Math.abs(sheet.scale - ay) < 0.02f && Math.abs(ax - ay) < 0.02f;
        // The letters begin and stand on whole pixels.
        float fromX = same ? Math.round(atX) : 0, stand = same ? (Math.round(atY) - atY) / ay : 0;
        int alpha = argb >>> 24;
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        StringBuilder others = new StringBuilder();
        java.util.List<Float> where = new java.util.ArrayList<Float>();
        java.util.List<Integer> colours = new java.util.ArrayList<Integer>();
        float base = y + letters.base() + stand;
        float wide = letters.write(s, argb & 0xFFFFFF, spare, new Letters.Pen() {
            @Override
            public void letter(char c, float at, float w, boolean own, boolean bold, boolean slanted, int rgb) {
                rgb = dark ? shade(rgb) : rgb;
                if (!own) {
                    others.append(c);
                    where.add(x + at);
                    colours.add(rgb);
                    return;
                }
                Cell cell = cell(sheet, c);
                if (cell == null) {
                    return;
                }
                for (int n = 0; n < (bold ? 2 : 1); n++) {
                    float px = at + n * 0.7f, k = same ? 1 / ax : 1 / sheet.scale;
                    float left = same ? x + (fromX + Math.round(px * ax) - atX) * k + cell.p.left * k : x + px + cell.p.left * k;
                    float top = base - cell.p.top * (same ? 1 / ay : k);
                    quad(wr, left, top, cell.p.w * k, cell.p.h * (same ? 1 / ay : k), slanted ? base : Float.NaN,
                            cell.u, cell.v, cell.p.w, cell.p.h, rgb, alpha);
                }
            }

            @Override
            public void line(float at, float w, boolean under, int rgb) {
                quad(wr, x + at - (under ? 1 : 0), under ? base + 1 : base - letters.high / 2, w + (under ? 1 : 0), 1, Float.NaN, 2, 2, 1, 1, dark ? shade(rgb) : rgb, alpha);
            }
        });
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        if (!blend) {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        }
        GlStateManager.disableAlpha();
        Tessellator.getInstance().draw();
        GlStateManager.enableAlpha(); // as the game leaves it
        if (!blend) {
            GlStateManager.disableBlend();
        }
        for (int i = 0; i < others.length(); i++) {
            mc.fontRendererObj.drawString(others.substring(i, i + 1), where.get(i), y, alpha << 24 | colours.get(i), false);
        }
        Style.gl(argb);
        return x + wide;
    }

    static int shade(int rgb) {
        return (rgb >> 16 & 255) / 4 << 16 | (rgb >> 8 & 255) / 4 << 8 | (rgb & 255) / 4;
    }

    private static void quad(WorldRenderer wr, float x, float y, float w, float h, float slant, float u, float v, float uw, float vh, int rgb, int a) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        float top = Float.isNaN(slant) ? 0 : (slant - y) * 0.2f, low = Float.isNaN(slant) ? 0 : (slant - y - h) * 0.2f;
        float k = 1f / SIDE;
        wr.pos(x + top, y, 0).tex(u * k, v * k).color(r, g, b, a).endVertex();
        wr.pos(x + low, y + h, 0).tex(u * k, (v + vh) * k).color(r, g, b, a).endVertex();
        wr.pos(x + w + low, y + h, 0).tex((u + uw) * k, (v + vh) * k).color(r, g, b, a).endVertex();
        wr.pos(x + w + top, y, 0).tex((u + uw) * k, v * k).color(r, g, b, a).endVertex();
    }

    // ---- as part of a row of names ------------------------------------------------------------------

    /** Whether all of it can be written with these. */
    boolean takes(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\u00a7') {
                if (++i >= s.length() || "0123456789abcdefABCDEFlLrR".indexOf(s.charAt(i)) < 0) {
                    return false;
                }
            } else if (!letters.has(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private Sheet row;

    /** A row is about to begin: what it is written from is ready for it. */
    void begin() {
        row = sheet(Math.max(3, new net.minecraft.client.gui.ScaledResolution(mc).getScaleFactor()), false);
        GlStateManager.bindTexture(row.id);
    }

    /** One corner after the other of something in a row. */
    interface Corner {
        WorldRenderer at(float x, float y);
    }

    private static void corners(Corner to, float x, float y, float w, float h, float u, float v, float uw, float vh, int rgb, int a) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        float k = 1f / SIDE;
        to.at(x, y).tex(u * k, v * k).color(r, g, b, a).endVertex();
        to.at(x, y + h).tex(u * k, (v + vh) * k).color(r, g, b, a).endVertex();
        to.at(x + w, y + h).tex((u + uw) * k, (v + vh) * k).color(r, g, b, a).endVertex();
        to.at(x + w, y).tex((u + uw) * k, v * k).color(r, g, b, a).endVertex();
    }

    void card(Corner to, float x, float y, float w, float h, int rgb, int a) {
        corners(to, x, y, w, h, 2, 2, 1, 1, rgb, a);
    }

    void name(Corner to, String s, float x, int rgb) {
        float k = 1 / row.scale;
        letters.write(s, rgb, spare, new Letters.Pen() {
            @Override
            public void letter(char c, float at, float w, boolean own, boolean bold, boolean slanted, int now) {
                Cell cell = cell(row, c);
                for (int n = 0; cell != null && n < (bold ? 2 : 1); n++) {
                    corners(to, x + at + n * 0.7f + cell.p.left * k, letters.base() - cell.p.top * k, cell.p.w * k, cell.p.h * k,
                            cell.u, cell.v, cell.p.w, cell.p.h, now, 255);
                }
            }

            @Override
            public void line(float at, float w, boolean under, int now) { }
        });
    }

    // ---- everything the game can ask one of its own ---------------------------------------------------

    @Override
    public int drawString(String s, float x, float y, int argb, boolean shadow) {
        if (s == null) {
            return 0;
        }
        if ((argb & 0xFC000000) == 0) {
            argb = 0xFF000000 | argb; // the game's own does the same
        }
        if (s.isEmpty()) {
            return (int) x;
        }
        if (shadow) {
            draw(s, x + 0.75f, y + 0.75f, argb, true);
        }
        return (int) Math.ceil(draw(s, x, y, argb, false)) + (shadow ? 1 : 0);
    }

    @Override
    public int drawString(String s, int x, int y, int argb) {
        return drawString(s, (float) x, (float) y, argb, false);
    }

    @Override
    public int drawStringWithShadow(String s, float x, float y, int argb) {
        return drawString(s, x, y, argb, true);
    }

    @Override
    public int getStringWidth(String s) {
        return s == null ? 0 : letters.width(s, spare);
    }

    @Override
    public int getCharWidth(char c) {
        return c == '\u00a7' ? -1 : letters == null ? super.getCharWidth(c) : Math.round(letters.wide(c, spare));
    }

    @Override
    public String trimStringToWidth(String s, int w) {
        return trimStringToWidth(s, w, false);
    }

    @Override
    public String trimStringToWidth(String s, int w, boolean fromEnd) {
        int n = s.length();
        if (fromEnd) {
            int from = n;
            while (from > 0 && getStringWidth(s.substring(from - 1)) <= w) {
                from--;
            }
            return s.substring(from);
        }
        while (n > 0 && getStringWidth(s.substring(0, n)) > w) {
            n--;
        }
        return s.substring(0, n);
    }

    @Override
    public java.util.List<String> listFormattedStringToWidth(String s, int w) {
        java.util.List<String> all = new java.util.ArrayList<String>();
        for (String line : s.split("\n", -1)) {
            String now = "";
            for (String word : line.split(" ", -1)) {
                String longer = now.isEmpty() ? word : now + " " + word;
                if (!now.isEmpty() && getStringWidth(longer) > w) {
                    all.add(now);
                    longer = getFormatFromString(now) + word;
                }
                while (getStringWidth(longer) > w && longer.length() > 1) {
                    String part = trimStringToWidth(longer, w);
                    part = part.isEmpty() ? longer.substring(0, 1) : part;
                    all.add(part);
                    longer = getFormatFromString(part) + longer.substring(part.length());
                    if (longer.replaceAll("\u00a7.", "").isEmpty()) {
                        break;
                    }
                }
                now = longer;
            }
            all.add(now);
        }
        return all;
    }

    @Override
    public int splitStringWidth(String s, int w) {
        return FONT_HEIGHT * listFormattedStringToWidth(s, w).size();
    }

    @Override
    public void drawSplitString(String s, int x, int y, int w, int argb) {
        for (String line : listFormattedStringToWidth(s, w)) {
            drawString(line, (float) x, (float) y, argb, false);
            y += FONT_HEIGHT;
        }
    }
}
