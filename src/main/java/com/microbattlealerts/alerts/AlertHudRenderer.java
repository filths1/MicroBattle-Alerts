package com.microbattlealerts.alerts;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.List;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.weavemc.api.event.RenderGameOverlayEvent;
import net.weavemc.api.event.SubscribeEvent;

public class AlertHudRenderer extends Gui {
    // Vanilla Minecraft has no "microbattlealerts" resource domain registered (no Forge),
    // so ResourceLocation lookups fail. Load the PNGs straight from the mod jar instead.
    private static final String BOW_PATH = "/assets/microbattlealerts/textures/gui/bow.png";
    private static final int BOW_TEX_PX = 16;

    private static DynamicTexture bowTex;

    // Cache the ScaledResolution; only rebuild when the framebuffer size changes
    // instead of allocating one every frame (this runs 60+ times/sec).
    private ScaledResolution cachedSr;
    private int srW = -1;
    private int srH = -1;

    private static DynamicTexture load(String path) {
        try (InputStream in = AlertHudRenderer.class.getResourceAsStream(path)) {
            if (in == null) {
                return null;
            }
            BufferedImage img = ImageIO.read(in);
            return new DynamicTexture(img);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private static DynamicTexture bow() {
        if (bowTex == null) {
            bowTex = load(BOW_PATH);
        }
        return bowTex;
    }

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (!ModConfig.masterEnabled || !ModConfig.bowAlertEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP self = mc.thePlayer;
        if (self == null) {
            return;
        }
        List<EntityPlayer> chargers = AlertTracker.bowChargers;
        if (chargers == null || chargers.isEmpty()) {
            return;
        }
        int dw = mc.displayWidth;
        int dh = mc.displayHeight;
        if (cachedSr == null || dw != srW || dh != srH) {
            cachedSr = new ScaledResolution(mc);
            srW = dw;
            srH = dh;
        }
        int w = cachedSr.getScaledWidth();
        int h = cachedSr.getScaledHeight();
        int size = ModConfig.bowSize;
        // Hoist loop-invariant geometry out of the per-charger path: these depend
        // only on w/h/size, which are constant across all chargers this frame.
        float cx = w / 2.0f;
        float cy = h / 2.0f;
        float margin = size * 0.5f + 6.0f;
        float halfW = w / 2.0f - margin;
        float halfH = h / 2.0f - margin;
        // Cache the local player's position/orientation once instead of re-reading
        // these fields for every charger.
        double selfX = self.posX;
        double selfZ = self.posZ;
        double selfYaw = (double) self.rotationYaw;
        // Bind the texture and set blend/color ONCE for the whole frame instead of
        // per icon. The bow texture is the only thing drawn here, so this GL state
        // is invariant across all chargers -> avoids redundant bind/enable churn.
        DynamicTexture tex = bow();
        if (tex == null) {
            return;
        }
        // Vanilla overlay code can leave the blend func / alpha test in an arbitrary
        // state; set known-good values so the (possibly translucent) icon actually
        // shows instead of being clipped or drawn opaque-black.
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0); // SRC_ALPHA, ONE_MINUS_SRC_ALPHA
        GlStateManager.disableAlpha();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.bindTexture(tex.getGlTextureId());
        // Indexed loop over the ArrayList avoids allocating an Iterator each frame.
        for (int i = 0, n = chargers.size(); i < n; i++) {
            drawDirectionalBow(chargers.get(i), selfX, selfZ, selfYaw, cx, cy, halfW, halfH, size);
        }
        // Leave GL state as vanilla GUI code expects it (alpha test on, blend off,
        // white color) so we don't corrupt the rest of the overlay.
        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
    }

    /**
     * Pins the bow icon to the screen edge in the direction of the charging
     * enemy, so it points where the shot is coming from and never clutters the
     * middle of the screen.
     */
    private void drawDirectionalBow(EntityPlayer t, double selfX, double selfZ, double selfYaw,
            float cx, float cy, float halfW, float halfH, int size) {
        double dx = t.posX - selfX;
        double dz = t.posZ - selfZ;
        if (dx * dx + dz * dz < 1.0e-4) {
            return;
        }
        // Bearing to the enemy relative to where the player is facing.
        double bearing = Math.toDegrees(Math.atan2(dz, dx)) - 90.0;
        double rel = MathHelper.wrapAngleTo180_double(bearing - selfYaw);
        double rad = Math.toRadians(rel);
        double sx = Math.sin(rad);   // +right
        double sy = -Math.cos(rad);  // -up (in front -> top of screen)

        // Project the direction ray onto the screen-edge rectangle.
        double tX = Math.abs(sx) < 1.0e-6 ? Double.MAX_VALUE : halfW / Math.abs(sx);
        double tY = Math.abs(sy) < 1.0e-6 ? Double.MAX_VALUE : halfH / Math.abs(sy);
        double tEdge = Math.min(tX, tY);

        int px = Math.round((float) (cx + sx * tEdge));
        int py = Math.round((float) (cy + sy * tEdge));
        // GL state (bind/blend/color) is set once per frame by the caller; emit
        // only the matrix transform + quad here.
        drawBowIcon(px - size / 2, py - size / 2, size);
    }

    /** Draws the bow quad, assuming texture/blend/color are already bound. */
    private static void drawBowIcon(int x, int y, int drawPx) {
        float scale = (float) drawPx / (float) BOW_TEX_PX;
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y, 0.0f);
        GlStateManager.scale(scale, scale, 1.0f);
        Gui.drawModalRectWithCustomSizedTexture(0, 0, 0.0f, 0.0f, BOW_TEX_PX, BOW_TEX_PX, (float) BOW_TEX_PX, (float) BOW_TEX_PX);
        GlStateManager.popMatrix();
    }

    /** Draws the bow icon with top-left at (x,y) scaled to drawPx. */
    public static void drawBow(int x, int y, int drawPx) {
        DynamicTexture tex = bow();
        if (tex == null) {
            return;
        }
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableAlpha();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.bindTexture(tex.getGlTextureId());
        drawBowIcon(x, y, drawPx);
        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
    }
}
