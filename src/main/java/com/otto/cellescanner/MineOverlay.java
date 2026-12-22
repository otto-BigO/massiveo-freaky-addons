package com.otto.cellescanner;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.BlockPos;
import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * What Auto Mine draws in the world, and in which colours.
 *
 * It used to be three wire boxes: the mine in gold, the block in cyan or
 * green. Cyan and green are hard to tell apart at a glance, gold on sandstone
 * and cyan on lapis are hard to see at all, and the box round the whole mine
 * was the loudest thing on the screen. Lines are plain coloured strokes,
 * the same as the Celle Scanner boxes. Each thing
 * the bot knows about has its own colour, and the mine itself is drawn
 * quietly: faint edges, bright corners.
 *
 * The colours come in sets (THEMES), picked in the Auto Mine settings.
 */
final class MineOverlay {

    /** One set of colours: a colour for each thing drawn. */
    static final class Colours {
        final String name;
        /** The mine and the places the bot walks to. */
        final int area;
        /** The block the bot is on its way to. */
        final int goal;
        /** The block it is breaking. */
        final int dig;
        /** Iron: ore in the layer, and pieces on the ground that are the bot's. */
        final int iron;
        /** The route it is walking. */
        final int path;
        /** A block it has given up on. */
        final int warn;
        /** The layer being dug, and the places it goes to: the same as others of these unless a theme says so. */
        final int layer, shop, bin, drop;

        Colours(String name, int area, int goal, int dig, int iron, int path, int warn) {
            this(name, area, goal, dig, iron, path, warn, area, path, warn, iron);
        }

        Colours(String name, int area, int goal, int dig, int iron, int path, int warn, int layer, int shop, int bin, int drop) {
            this.name = name;
            this.area = area;
            this.goal = goal;
            this.dig = dig;
            this.iron = iron;
            this.path = path;
            this.warn = warn;
            this.layer = layer;
            this.shop = shop;
            this.bin = bin;
            this.drop = drop;
        }

        /** Makes these the ones the theme has. */
        void into(Theme t) {
            t.set(ThemeKey.MINE_AREA, area);
            t.set(ThemeKey.MINE_GOAL, goal);
            t.set(ThemeKey.MINE_DIG, dig);
            t.set(ThemeKey.MINE_IRON, iron);
            t.set(ThemeKey.MINE_PATH, path);
            t.set(ThemeKey.MINE_GIVEN_UP, warn);
            t.reset(ThemeKey.MINE_LAYER);
            t.reset(ThemeKey.MINE_SHOP);
            t.reset(ThemeKey.MINE_BIN);
            t.reset(ThemeKey.MINE_DROP);
        }

        boolean same(Colours o) {
            return area == o.area && goal == o.goal && dig == o.dig && iron == o.iron && path == o.path && warn == o.warn
                    && layer == o.layer && shop == o.shop && bin == o.bin && drop == o.drop;
        }
    }

    static final Colours[] THEMES = {
            // Bright on dark: the one to see everything by.
            new Colours("Klar", 0xE6ECFF, 0xFFC83C, 0x5CFF7A, 0xFF8A3C, 0x5AC8FF, 0xFF4A4A),
            // Pen on paper, the colours of the Lite window: ink, blue and red.
            new Colours("Flipnote", 0x16151C, 0x0A39FF, 0x0A39FF, 0xFF2A2A, 0x0A39FF, 0x16151C),
            // Loud, the way a menu on a 1997 demo disc was.
            new Colours("PS1", 0x38E8D0, 0xFFE040, 0xFF4090, 0xFFA030, 0x8898FF, 0xFF3030),
            // What it looked like before.
            new Colours("Klassisk", 0xFFD14A, 0x4DE6FF, 0x4DFF59, 0xFFD14A, 0x59E6FF, 0xFF5555),
    };

    private MineOverlay() {
    }

    /** The ones to draw with: the theme's, or in Lite, which has no themes, the set picked there. */
    static Colours now(CelleConfig cfg) {
        return Edition.LITE ? theme(cfg.autoMineOutlineTheme) : new Colours("Egne", ThemeKey.MINE_AREA.get(),
                ThemeKey.MINE_GOAL.get(), ThemeKey.MINE_DIG.get(), ThemeKey.MINE_IRON.get(), ThemeKey.MINE_PATH.get(),
                ThemeKey.MINE_GIVEN_UP.get(), ThemeKey.MINE_LAYER.get(), ThemeKey.MINE_SHOP.get(), ThemeKey.MINE_BIN.get(),
                ThemeKey.MINE_DROP.get());
    }

    /** Which of the sets the theme has, or -1 for colours of its own. */
    static int inTheme() {
        Colours now = now(MassiveOsFreakyAddons.config);
        for (int i = 0; i < THEMES.length; i++) {
            if (THEMES[i].same(now)) {
                return i;
            }
        }
        return -1;
    }

    static Colours theme(Integer index) {
        int i = index == null ? 0 : index.intValue();
        return THEMES[i < 0 || i >= THEMES.length ? 0 : i];
    }

    private static StrokesGl gl;
    private static double vx, vy, vz;

    /** What draws a thing the theme has a style of its own for, seen from the viewer, or null for the mod's own way. */
    static Strokes pen(Mark m) {
        if (!Marks.live.own(m)) {
            return null;
        }
        if (gl == null) {
            gl = new StrokesGl();
        }
        return gl.pen;
    }

    /** A box of blocks in the style of the theme. False when it has none, and the usual one is wanted. */
    static boolean own(Mark m, int x0, int y0, int z0, int x1, int y1, int z1, int rgb, float alpha, float width, float fill) {
        Strokes pen = pen(m);
        if (pen != null) {
            double pad = 0.004;
            pen.box(m, x0 - vx - pad, y0 - vy - pad, z0 - vz - pad, x1 + 1 - vx + pad, y1 + 1 - vy + pad, z1 + 1 - vz + pad, rgb, alpha, width,
                    Marks.live.fill(m, fill));
        }
        return pen != null;
    }

    static boolean own(Mark m, BlockPos p, int rgb, float alpha, float width, float fill) {
        return own(m, p.getX(), p.getY(), p.getZ(), p.getX(), p.getY(), p.getZ(), rgb, alpha, width, fill);
    }

    /** Everything after this is drawn in world coordinates, through walls, until end(). */
    static void begin(double viewX, double viewY, double viewZ) {
        gl = null;
        vx = viewX;
        vy = viewY;
        vz = viewZ;
        GlStateManager.pushMatrix();
        GlStateManager.translate(-viewX, -viewY, -viewZ);
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
    }

    static void end() {
        GL11.glLineWidth(1.0f);
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
        if (gl != null) {
            gl.flush();
            gl = null;
        }
        GlStateManager.enableLighting();
    }

    private static void colour(int rgb, float alpha) {
        GlStateManager.color(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    /** One plain coloured stroke, the same kind of line as the Celle Scanner boxes. */
    private interface Lines {
        void draw();
    }

    private static void stroke(Colours t, int rgb, float alpha, float width, Lines lines) {
        GL11.glLineWidth(width);
        colour(rgb, alpha);
        lines.draw();
    }

    /** The twelve edges of a box of blocks, corner block to corner block. */
    static void edges(Colours t, int x0, int y0, int z0, int x1, int y1, int z1, int rgb, float alpha, float width) {
        edges(t, x0, y0, z0, x1 + 1.0, y1 + 1.0, z1 + 1.0, rgb, alpha, width);
    }

    static void edges(Colours t, final double x0, final double y0, final double z0, final double x1, final double y1,
            final double z1, int rgb, float alpha, float width) {
        stroke(t, rgb, alpha, width, new Lines() {
            public void draw() {
                GL11.glBegin(GL11.GL_LINE_LOOP);
                GL11.glVertex3d(x0, y0, z0);
                GL11.glVertex3d(x1, y0, z0);
                GL11.glVertex3d(x1, y0, z1);
                GL11.glVertex3d(x0, y0, z1);
                GL11.glEnd();
                GL11.glBegin(GL11.GL_LINE_LOOP);
                GL11.glVertex3d(x0, y1, z0);
                GL11.glVertex3d(x1, y1, z0);
                GL11.glVertex3d(x1, y1, z1);
                GL11.glVertex3d(x0, y1, z1);
                GL11.glEnd();
                GL11.glBegin(GL11.GL_LINES);
                GL11.glVertex3d(x0, y0, z0);
                GL11.glVertex3d(x0, y1, z0);
                GL11.glVertex3d(x1, y0, z0);
                GL11.glVertex3d(x1, y1, z0);
                GL11.glVertex3d(x1, y0, z1);
                GL11.glVertex3d(x1, y1, z1);
                GL11.glVertex3d(x0, y0, z1);
                GL11.glVertex3d(x0, y1, z1);
                GL11.glEnd();
            }
        });
    }

    /** A block marked the way a camera marks a face: only its eight corners, three short strokes each. */
    static void corners(Colours t, BlockPos p, int rgb, float alpha, float width) {
        corners(t, p.getX(), p.getY(), p.getZ(), p.getX(), p.getY(), p.getZ(), rgb, alpha, width);
    }

    /** The same for a box of blocks: bright corners on something big, without a line across the whole view. */
    static void corners(Colours t, int bx0, int by0, int bz0, int bx1, int by1, int bz1, int rgb, float alpha,
            float width) {
        final double x0 = bx0, y0 = by0, z0 = bz0, x1 = bx1 + 1.0, y1 = by1 + 1.0, z1 = bz1 + 1.0;
        final double lx = Math.min(1.5, (x1 - x0) * 0.3), ly = Math.min(1.5, (y1 - y0) * 0.3),
                lz = Math.min(1.5, (z1 - z0) * 0.3);
        stroke(t, rgb, alpha, width, new Lines() {
            public void draw() {
                GL11.glBegin(GL11.GL_LINES);
                for (int i = 0; i < 8; i++) {
                    double cx = (i & 1) == 0 ? x0 : x1, cy = (i & 2) == 0 ? y0 : y1, cz = (i & 4) == 0 ? z0 : z1;
                    GL11.glVertex3d(cx, cy, cz);
                    GL11.glVertex3d(cx + ((i & 1) == 0 ? lx : -lx), cy, cz);
                    GL11.glVertex3d(cx, cy, cz);
                    GL11.glVertex3d(cx, cy + ((i & 2) == 0 ? ly : -ly), cz);
                    GL11.glVertex3d(cx, cy, cz);
                    GL11.glVertex3d(cx, cy, cz + ((i & 4) == 0 ? lz : -lz));
                }
                GL11.glEnd();
            }
        });
    }

    /**
     * The quietest mark there is: a small L in each corner of a block's top
     * face, like the corners that hold a photograph in an album. For things
     * there are many of.
     */
    static void topCorners(Colours t, BlockPos p, int rgb, float alpha, float width) {
        final double x0 = p.getX(), z0 = p.getZ(), x1 = x0 + 1.0, z1 = z0 + 1.0, y = p.getY() + 1.005;
        final double l = 0.28;
        stroke(t, rgb, alpha, width, new Lines() {
            public void draw() {
                GL11.glBegin(GL11.GL_LINES);
                for (int i = 0; i < 4; i++) {
                    double cx = (i & 1) == 0 ? x0 : x1, cz = (i & 2) == 0 ? z0 : z1;
                    GL11.glVertex3d(cx, y, cz);
                    GL11.glVertex3d(cx + ((i & 1) == 0 ? l : -l), y, cz);
                    GL11.glVertex3d(cx, y, cz);
                    GL11.glVertex3d(cx, y, cz + ((i & 2) == 0 ? l : -l));
                }
                GL11.glEnd();
            }
        });
    }

    /** A see-through fill on all six faces of a block. */
    static void fill(BlockPos p, int rgb, float alpha) {
        double x0 = p.getX() - 0.002, y0 = p.getY() - 0.002, z0 = p.getZ() - 0.002;
        double x1 = p.getX() + 1.002, y1 = p.getY() + 1.002, z1 = p.getZ() + 1.002;
        colour(rgb, alpha);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex3d(x0, y0, z0); GL11.glVertex3d(x1, y0, z0); GL11.glVertex3d(x1, y0, z1); GL11.glVertex3d(x0, y0, z1);
        GL11.glVertex3d(x0, y1, z0); GL11.glVertex3d(x0, y1, z1); GL11.glVertex3d(x1, y1, z1); GL11.glVertex3d(x1, y1, z0);
        GL11.glVertex3d(x0, y0, z0); GL11.glVertex3d(x0, y1, z0); GL11.glVertex3d(x1, y1, z0); GL11.glVertex3d(x1, y0, z0);
        GL11.glVertex3d(x0, y0, z1); GL11.glVertex3d(x1, y0, z1); GL11.glVertex3d(x1, y1, z1); GL11.glVertex3d(x0, y1, z1);
        GL11.glVertex3d(x0, y0, z0); GL11.glVertex3d(x0, y0, z1); GL11.glVertex3d(x0, y1, z1); GL11.glVertex3d(x0, y1, z0);
        GL11.glVertex3d(x1, y0, z0); GL11.glVertex3d(x1, y1, z0); GL11.glVertex3d(x1, y1, z1); GL11.glVertex3d(x1, y0, z1);
        GL11.glEnd();
    }

    /** A flat frame round a rectangle of blocks at one height: the layer being mined. */
    static void frame(Colours t, int bx0, int bz0, int bx1, int bz1, final double y, int rgb, float alpha, float width) {
        final double x0 = bx0, z0 = bz0, x1 = bx1 + 1.0, z1 = bz1 + 1.0;
        stroke(t, rgb, alpha, width, new Lines() {
            public void draw() {
                GL11.glBegin(GL11.GL_LINE_LOOP);
                GL11.glVertex3d(x0, y, z0);
                GL11.glVertex3d(x1, y, z0);
                GL11.glVertex3d(x1, y, z1);
                GL11.glVertex3d(x0, y, z1);
                GL11.glEnd();
            }
        });
    }

    /** A small diamond round a point: an item on the ground. */
    static void diamond(Colours t, final double x, final double y, final double z, final double r, int rgb, float alpha,
            float width) {
        Strokes pen = pen(Mark.MINE_IRON);
        if (pen != null) {
            double cx = x - vx, cy = y - vy, cz = z - vz;
            for (int i = 0; i < 4; i++) {
                double ax = i == 0 ? cx - r : i == 2 ? cx + r : cx, az = i == 1 ? cz - r : i == 3 ? cz + r : cz;
                double bx = i == 3 ? cx - r : i == 1 ? cx + r : cx, bz = i == 0 ? cz - r : i == 2 ? cz + r : cz;
                pen.line(Mark.MINE_IRON, ax, cy, az, bx, cy, bz, rgb, alpha, alpha, width);
                pen.line(Mark.MINE_IRON, ax, cy, az, cx, cy + r * 1.4, cz, rgb, alpha, alpha, width);
                pen.line(Mark.MINE_IRON, ax, cy, az, cx, cy - r * 1.4, cz, rgb, alpha, alpha, width);
            }
            return;
        }
        stroke(t, rgb, alpha, width, new Lines() {
            public void draw() {
                GL11.glBegin(GL11.GL_LINE_LOOP);
                GL11.glVertex3d(x - r, y, z);
                GL11.glVertex3d(x, y, z - r);
                GL11.glVertex3d(x + r, y, z);
                GL11.glVertex3d(x, y, z + r);
                GL11.glEnd();
                GL11.glBegin(GL11.GL_LINES);
                for (int i = 0; i < 4; i++) {
                    double ex = i == 0 ? x - r : (i == 2 ? x + r : x), ez = i == 1 ? z - r : (i == 3 ? z + r : z);
                    GL11.glVertex3d(ex, y, ez);
                    GL11.glVertex3d(x, y + r * 1.4, z);
                    GL11.glVertex3d(ex, y, ez);
                    GL11.glVertex3d(x, y - r * 1.4, z);
                }
                GL11.glEnd();
            }
        });
    }

    static void line(Colours t, final double x0, final double y0, final double z0, final double x1, final double y1,
            final double z1, int rgb, float alpha, float width) {
        Strokes pen = pen(Mark.MINE_IRON);
        if (pen != null) {
            pen.line(Mark.MINE_IRON, x0 - vx, y0 - vy, z0 - vz, x1 - vx, y1 - vy, z1 - vz, rgb, alpha, alpha, width);
            return;
        }
        stroke(t, rgb, alpha, width, new Lines() {
            public void draw() {
                GL11.glBegin(GL11.GL_LINES);
                GL11.glVertex3d(x0, y0, z0);
                GL11.glVertex3d(x1, y1, z1);
                GL11.glEnd();
            }
        });
    }

    /** The route, along the floor, from the waypoint the bot is on. */
    static void route(Colours t, final List<BlockPos> path, final int from, int rgb, float alpha, float width) {
        if (path == null || path.size() - from < 2) {
            return;
        }
        stroke(t, rgb, alpha, width, new Lines() {
            public void draw() {
                GL11.glBegin(GL11.GL_LINE_STRIP);
                for (int i = Math.max(0, from); i < path.size(); i++) {
                    BlockPos p = path.get(i);
                    GL11.glVertex3d(p.getX() + 0.5, p.getY() + 0.08, p.getZ() + 0.5);
                }
                GL11.glEnd();
            }
        });
    }
}
