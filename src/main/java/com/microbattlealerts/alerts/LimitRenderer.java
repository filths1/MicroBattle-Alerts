package com.microbattlealerts.alerts;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;
import net.weavemc.api.event.RenderWorldEvent;
import net.weavemc.api.event.SubscribeEvent;

/**
 * Draws the Micro Battles height kill barrier as a red, block-gridded ceiling,
 * an optional blue "safety" block layer a couple blocks below it, and a white,
 * beacon-like beam marking the map origin (0,0).
 *
 * The ceiling Y is seeded per-map from the chat-announced map name (see
 * {@link MapLimits}); it is cleared on world change and when the map has no
 * entry, so it only shows inside a matched Micro Battles round.
 *
 * The ceiling sits exactly on the kill Y (Towers 9999 roofY=31 => top face of
 * y=30 / bottom face of y=31). Everything here is depth-tested (terrain occludes
 * it) and fades in as you climb.
 *
 * GL note: the cached display lists are baked POSITION-only (no per-vertex color
 * element). That matters — a POSITION_COLOR list bakes a color array that
 * overrides GlStateManager.color, which would force the plane to its baked color
 * (white). POSITION-only lets the per-frame GlStateManager.color drive both the
 * tint and the fade alpha.
 *
 * Renders relative to the camera in RenderWorldEvent (== RenderWorldLastEvent).
 */
public class LimitRenderer {
    // How many blocks below the ceiling the plane fade-in begins.
    private static final double FADE_DIST = 18.0;

    // Blocks added to the seeded roofY so the ceiling plane lands on the real kill Y.
    private static final double CEILING_OFFSET = 2.0;

    // Safety layer radius cap (its geometry is world-anchored and rebuilt on move).
    private static final int SAFETY_RADIUS = 24;
    // Rebuild the cached safety geometry at least this often, so a block placed
    // into the layer is "taken over" (carved out) within ~this latency.
    private static final long SAFETY_REFRESH_MS = 750L;

    // Origin-beacon tuning.
    private static final double BEACON_BOTTOM = 0.0;   // world Y the beam starts.
    private static final double BEACON_TOP = 320.0;    // world Y the beam ends.
    private static final double BEACON_HALF = 0.30;    // half-width of the beam (blocks).
    private static final double BEACON_RANGE = 48.0;   // distance at which it's most solid.
    private static final float BEACON_MIN_A = 0.18f;   // alpha when standing on it.
    private static final float BEACON_MAX_A = 0.65f;   // alpha when far away.

    // Ceiling/grid lists: origin-centered, Y=0, POSITION-only. Keyed on radius.
    private int fillList = 0;
    private int lineList = 0;
    private int builtRad = Integer.MIN_VALUE;

    // Safety outline list: world-absolute coords (no per-frame translate), POSITION-only.
    // Rebuilt when the player crosses a block, the layer Y changes, or on a timer.
    private int safetyEdgeList = 0;
    private int sBuiltCx = Integer.MIN_VALUE;
    private int sBuiltCz = Integer.MIN_VALUE;
    private int sBuiltBlockY = Integer.MIN_VALUE;
    private int sBuiltRad = Integer.MIN_VALUE;
    private long sBuiltMs = 0L;

    @SubscribeEvent
    public void onRenderWorld(RenderWorldEvent event) {
        if (!ModConfig.masterEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) {
            return;
        }
        Entity view = mc.getRenderViewEntity();
        if (view == null) {
            view = mc.thePlayer;
        }
        if (view == null) {
            return;
        }

        boolean haveRoof = !Double.isNaN(ModConfig.roofY);
        boolean drawCeiling = ModConfig.limitsEnabled && haveRoof;
        boolean drawSafety = ModConfig.safetyPlaneEnabled && haveRoof;
        boolean drawBeacon = ModConfig.beaconEnabled && haveRoof;
        if (!drawCeiling && !drawSafety && !drawBeacon) {
            return;
        }

        float pt = event.getPartialTicks();
        double camX = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double camY = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double camZ = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;

        int cx = (int) Math.floor(camX);
        int cz = (int) Math.floor(camZ);

        GlStateManager.pushMatrix();
        GlStateManager.translate(-camX, -camY, -camZ);

        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableCull();
        GlStateManager.disableLighting();
        // Depth test stays ON so terrain occludes everything; don't write depth.
        GlStateManager.depthMask(false);

        if (drawCeiling) {
            // Plane sits 2 blocks above the seeded roofY -> lands on the real kill Y.
            double ceilingY = ModConfig.roofY + CEILING_OFFSET;
            // Inline fade so no float[] is allocated per frame.
            double t = 1.0 - ((ceilingY - camY) / FADE_DIST);
            if (t < 0.0) { t = 0.0; } else if (t > 1.0) { t = 1.0; }
            float fillA = (float) (0.05 + 0.45 * t);
            float lineA = (float) (0.25 + 0.70 * t);
            drawPlane(cx, cz, ceilingY, fillA, lineA, 1.0f, 0.12f, 0.12f);
        }
        if (drawSafety) {
            // Risky = 2 blocks below the ceiling, Safe = 3 blocks below. A layer of
            // blue cubes, minus any cell a real block now occupies (the placed block
            // takes that piece over).
            double safetyY = ModConfig.roofY - ModConfig.safetyOffset();
            drawSafety(mc.theWorld, cx, cz, safetyY, camY);
        }
        if (drawBeacon) {
            drawBeacon(camX, camZ);
        }

        GL11.glLineWidth(1.0f);
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableLighting();
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.popMatrix();
    }

    /** Translucent fill + per-block grid, tinted (r,g,b) and alpha-scaled. */
    private void drawPlane(int cx, int cz, double y, float fillA, float lineA,
                           float r, float g, float b) {
        int rad = ModConfig.limitRadius;
        ensureLists(rad);

        // Geometry is baked at the origin (and Y=0); shift it under the player at Y.
        GlStateManager.translate(cx, y, cz);

        GlStateManager.color(r, g, b, fillA);
        GL11.glCallList(fillList);

        GL11.glLineWidth(1.5f);
        GlStateManager.color(r, g, b, lineA);
        GL11.glCallList(lineList);

        GlStateManager.translate(-cx, -y, -cz);
    }

    /**
     * Blue safety-layer outline. The plane itself is invisible: instead of a wall of
     * blue cubes filling the empty cells, we draw a blue wireframe box only around the
     * real blocks that sit on the selected safety Y level. So you see the safety layer
     * exactly where someone has placed a block at that height — nowhere else.
     *
     * The outline geometry is cached in a display list and rebuilt only when the player
     * crosses a block / the layer moves / a refresh timer elapses — never per frame —
     * so it costs one glCallList per frame instead of thousands of world lookups.
     */
    private void drawSafety(World world, int pcx, int pcz, double boundaryY, double camY) {
        if (world == null) {
            return;
        }
        int rad = Math.min(ModConfig.limitRadius, SAFETY_RADIUS);
        // Cube occupies [blockY, blockY+1]; its top face lands on boundaryY.
        int blockY = (int) Math.floor(boundaryY) - 1;
        ensureSafetyLists(world, pcx, pcz, blockY, rad);

        // Solid, distance-independent blue so the placed-block outline is always clear.
        final float r = 0.20f, g = 0.45f, b = 1.0f;
        GL11.glLineWidth(4.0f);
        GlStateManager.color(r, g, b, 0.95f);
        GL11.glCallList(safetyEdgeList);
    }

    /** (Re)bake the world-anchored safety outline list when stale. Render thread only. */
    private void ensureSafetyLists(World world, int pcx, int pcz, int blockY, int rad) {
        long now = System.currentTimeMillis();
        boolean valid = safetyEdgeList != 0
                && pcx == sBuiltCx && pcz == sBuiltCz
                && blockY == sBuiltBlockY && rad == sBuiltRad
                && (now - sBuiltMs) < SAFETY_REFRESH_MS;
        if (valid) {
            return;
        }
        if (safetyEdgeList != 0) {
            GL11.glDeleteLists(safetyEdgeList, 1);
        }

        // Outline only the cells that hold a real block on the safety Y level.
        // NOTE: we bake raw GL11 immediate-mode vertices (glBegin/glVertex/glEnd)
        // into the list rather than Tessellator.draw(). In 1.8.9 Tessellator.draw()
        // uses client vertex arrays (glVertexPointer + glDrawArrays); a display list
        // does NOT capture the client-state pointer setup, so a list built around
        // tess.draw() renders nothing (or garbage) when later called. Immediate-mode
        // vertices ARE fully captured by display lists, so this actually shows.
        safetyEdgeList = GL11.glGenLists(1);
        GL11.glNewList(safetyEdgeList, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_LINES);
        for (int x = pcx - rad; x <= pcx + rad; x++) {
            for (int z = pcz - rad; z <= pcz + rad; z++) {
                // Plain BlockPos: MutableBlockPos's class-init NPEs under Lunar's remap.
                // Scan is throttled (SAFETY_REFRESH_MS), so the alloc cost is trivial.
                if (world.getBlockState(new BlockPos(x, blockY, z)).getBlock() == Blocks.air) {
                    continue; // empty cell -> invisible, no outline.
                }
                addCubeEdges(x, blockY, z);
            }
        }
        GL11.glEnd();
        GL11.glEndList();

        sBuiltCx = pcx;
        sBuiltCz = pcz;
        sBuiltBlockY = blockY;
        sBuiltRad = rad;
        sBuiltMs = now;
    }

    /** Twelve edges of the unit cube at (x,y,z) emitted as GL_LINES immediate-mode verts. */
    private static void addCubeEdges(int x, int y, int z) {
        double x0 = x, x1 = x + 1, y0 = y, y1 = y + 1, z0 = z, z1 = z + 1;
        edge(x0, y0, z0, x1, y0, z0); edge(x1, y0, z0, x1, y0, z1);
        edge(x1, y0, z1, x0, y0, z1); edge(x0, y0, z1, x0, y0, z0);
        edge(x0, y1, z0, x1, y1, z0); edge(x1, y1, z0, x1, y1, z1);
        edge(x1, y1, z1, x0, y1, z1); edge(x0, y1, z1, x0, y1, z0);
        edge(x0, y0, z0, x0, y1, z0); edge(x1, y0, z0, x1, y1, z0);
        edge(x1, y0, z1, x1, y1, z1); edge(x0, y0, z1, x0, y1, z1);
    }

    private static void edge(double ax, double ay, double az,
                             double bx, double by, double bz) {
        GL11.glVertex3d(ax, ay, az);
        GL11.glVertex3d(bx, by, bz);
    }

    /**
     * White, beacon-like vertical beam centered on the map origin block (0,0).
     * Depth-tested, so terrain occludes it. Alpha rises with horizontal distance to
     * the origin — near-solid from afar, translucent up close — clamped so it never
     * fully disappears.
     */
    private void drawBeacon(double camX, double camZ) {
        double ox = 0.5;
        double oz = 0.5;
        double dx = camX - ox;
        double dz = camZ - oz;
        double dist = Math.sqrt(dx * dx + dz * dz);
        double t = dist / BEACON_RANGE;
        if (t > 1.0) {
            t = 1.0;
        }
        float a = BEACON_MIN_A + (BEACON_MAX_A - BEACON_MIN_A) * (float) t;

        double x0 = ox - BEACON_HALF;
        double x1 = ox + BEACON_HALF;
        double z0 = oz - BEACON_HALF;
        double z1 = oz + BEACON_HALF;
        double y0 = BEACON_BOTTOM;
        double y1 = BEACON_TOP;

        GlStateManager.color(1.0f, 1.0f, 1.0f, a);
        // Immediate mode (drawn directly each frame; not cached in a list).
        GL11.glBegin(GL11.GL_QUADS); // four sides.
        GL11.glVertex3d(x0, y0, z0);
        GL11.glVertex3d(x0, y0, z1);
        GL11.glVertex3d(x0, y1, z1);
        GL11.glVertex3d(x0, y1, z0);
        GL11.glVertex3d(x1, y0, z1);
        GL11.glVertex3d(x1, y0, z0);
        GL11.glVertex3d(x1, y1, z0);
        GL11.glVertex3d(x1, y1, z1);
        GL11.glVertex3d(x1, y0, z0);
        GL11.glVertex3d(x0, y0, z0);
        GL11.glVertex3d(x0, y1, z0);
        GL11.glVertex3d(x1, y1, z0);
        GL11.glVertex3d(x0, y0, z1);
        GL11.glVertex3d(x1, y0, z1);
        GL11.glVertex3d(x1, y1, z1);
        GL11.glVertex3d(x0, y1, z1);
        GL11.glEnd();
    }

    /**
     * Build (or rebuild) the ceiling fill + grid lists for the given radius, freeing
     * any previous pair. Geometry is origin-centered, Y=0, POSITION-only — the
     * per-frame GlStateManager.translate supplies the height and GlStateManager.color
     * supplies the tint + fade alpha. Render thread only.
     */
    private void ensureLists(int rad) {
        if (fillList != 0 && rad == builtRad) {
            return;
        }
        if (fillList != 0) {
            GL11.glDeleteLists(fillList, 1);
        }
        if (lineList != 0) {
            GL11.glDeleteLists(lineList, 1);
        }

        int x0 = -rad;
        int x1 = rad;
        int z0 = -rad;
        int z1 = rad;
        double y = 0.0;

        // Bake raw GL11 immediate-mode verts (NOT Tessellator.draw): a display list
        // does not capture the client vertex-array pointer setup that
        // Tessellator.draw() relies on in 1.8.9, so a list built around it draws
        // nothing. glBegin/glVertex/glEnd IS captured by the list.
        fillList = GL11.glGenLists(1);
        GL11.glNewList(fillList, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex3d(x0, y, z0);
        GL11.glVertex3d(x0, y, z1);
        GL11.glVertex3d(x1, y, z1);
        GL11.glVertex3d(x1, y, z0);
        GL11.glEnd();
        GL11.glEndList();

        lineList = GL11.glGenLists(1);
        GL11.glNewList(lineList, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_LINES);
        for (int x = x0; x <= x1; x++) {
            GL11.glVertex3d(x, y, z0);
            GL11.glVertex3d(x, y, z1);
        }
        for (int z = z0; z <= z1; z++) {
            GL11.glVertex3d(x0, y, z);
            GL11.glVertex3d(x1, y, z);
        }
        GL11.glEnd();
        GL11.glEndList();

        builtRad = rad;
    }
}
