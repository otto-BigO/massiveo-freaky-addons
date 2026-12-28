package com.otto.cellescanner;

import net.minecraft.block.BlockDoor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;


/**
 * Mine Celler addon: runs "/ce find &lt;you&gt;" on demand, captures the celle ids
 * out of the server's chat reply (owned, co-owned and invited all show up
 * there), and remembers them. Your celler then get a violet id label floated
 * over their scanned sign (no box) so you can pick them out, and clicking one in
 * the GUI points the Celle Finder compass at it.
 */
public class MineCeller {

    private static final float LABEL_SCALE = 0.035F;

    /** Asks the server for your own. The answer comes back in {@link #add}. */
    public static void fetch() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) {
            PlayerInfo.lookupMine(mc.thePlayer.getName());
        }
    }

    static void add(Iterable<FindReply.Found> found) {
        boolean added = false;
        for (FindReply.Found f : found) {
            if (!MassiveOsFreakyAddons.config.isMyCelle(f.id)) {
                MassiveOsFreakyAddons.config.myCelleIds.add(f.id);
                added = true;
            }
        }
        if (added) {
            MassiveOsFreakyAddons.config.save();
        }
    }

    /** Whether this one has the violet label, and so nothing else on it. */
    static boolean labels(String id) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        return cfg.mineCellerEspEnabled && cfg.isMyCelle(id);
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        CelleConfig cfg = MassiveOsFreakyAddons.config;
        if (!cfg.mineCellerEspEnabled || cfg.myCelleIds.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        int dim = mc.theWorld.provider.getDimensionId();

        Entity viewer = MassiveOsFreakyAddons.renderViewer();
        float pt = event.partialTicks;
        double px = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * pt;
        double py = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * pt;
        double pz = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * pt;

        GlStateManager.pushMatrix();
        GlStateManager.translate(-px, -py, -pz);
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);

        GlStateManager.disableTexture2D();
        for (String id : cfg.myCelleIds) {
            CellePositions.Entry p = CellePositions.get(id);
            AxisAlignedBB door = p == null || !p.placed() || p.dimension != dim ? null : door(mc.theWorld, id, p);
            if (door != null) {
                PlayerLogger.drawOutlinedBox(door.minX, door.minY, door.minZ, door.maxX, door.maxY, door.maxZ, ThemeKey.CELLE_OWN.get(), 0.95f);
            }
        }
        GlStateManager.enableTexture2D();

        FontRenderer fr = FontGl.now();
        RenderManager rm = mc.getRenderManager();
        for (String id : cfg.myCelleIds) {
            CellePositions.Entry p = CellePositions.get(id);
            if (p == null || !p.placed() || p.dimension != dim) {
                continue;
            }
            String label = p.displayId != null && !p.displayId.isEmpty() ? p.displayId : id;
            drawLabel(fr, rm, label, p.x + 0.5, p.y + 1.2, p.z + 0.5, ThemeKey.CELLE_OWN.get());
        }

        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    /** The door of each of them, looked for again once a second: when, and what was found or null. */
    private final Map<String, Object[]> doors = new HashMap<String, Object[]>();

    private AxisAlignedBB door(World w, String id, CellePositions.Entry sign) {
        Object[] known = doors.get(id);
        long now = System.currentTimeMillis();
        if (known == null || now - (Long) known[0] > 1000L) {
            known = new Object[] {now, findDoor(w, new BlockPos(sign.x, sign.y, sign.z))};
            doors.put(id, known);
        }
        return (AxisAlignedBB) known[1];
    }

    /**
     * The door a celle's sign belongs to: the one straight under it, or else the
     * nearest. Both halves, as it stands now, open or closed. Null when there is none.
     */
    static AxisAlignedBB findDoor(World w, BlockPos sign) {
        BlockPos best = null;
        int least = Integer.MAX_VALUE;
        for (BlockPos p : BlockPos.getAllInBox(sign.add(-2, -4, -2), sign.add(2, 1, 2))) {
            if (!half(w, p, BlockDoor.EnumDoorHalf.LOWER)) {
                continue;
            }
            int dx = p.getX() - sign.getX(), dy = p.getY() - sign.getY(), dz = p.getZ() - sign.getZ();
            int far = (dx * dx + dz * dz) * 4 + dy * dy;
            if (far < least) {
                least = far;
                best = p;
            }
        }
        if (best == null) {
            return null;
        }
        AxisAlignedBB box = w.getBlockState(best).getBlock().getSelectedBoundingBox(w, best);
        if (half(w, best.up(), BlockDoor.EnumDoorHalf.UPPER)) {
            box = box.union(w.getBlockState(best.up()).getBlock().getSelectedBoundingBox(w, best.up()));
        }
        return box.expand(0.02, 0.02, 0.02);
    }

    private static boolean half(World w, BlockPos p, BlockDoor.EnumDoorHalf which) {
        IBlockState s = w.isBlockLoaded(p, false) ? w.getBlockState(p) : null;
        return s != null && s.getBlock() instanceof BlockDoor && s.getValue(BlockDoor.HALF) == which;
    }

    /** Billboarded id text over the sign - no box, just the id, for a calm look. */
    private void drawLabel(FontRenderer fr, RenderManager rm, String text, double x, double y, double z, int textColor) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        GlStateManager.rotate(-rm.playerViewY, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(rm.playerViewX, 1.0F, 0.0F, 0.0F);
        float size = LABEL_SCALE * Marks.size(Mark.CELLE_OWN);
        GlStateManager.scale(-size, -size, size);
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        int halfWidth = fr.getStringWidth(text) / 2;
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        fr.drawString(text, -halfWidth, 0, textColor, true);
        GlStateManager.popMatrix();
    }
}
