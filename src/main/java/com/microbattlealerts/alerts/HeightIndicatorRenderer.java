package com.microbattlealerts.alerts;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.weavemc.api.event.RenderGameOverlayEvent;
import net.weavemc.api.event.SubscribeEvent;

/**
 * On-screen text showing how many blocks remain until the height kill barrier
 * (the same Y the {@link LimitRenderer} plane draws at: roofY + 1.5).
 *
 * Only shows inside a matched Micro Battles round (roofY set, limits enabled).
 * Position/scale come from {@link ModConfig} and are edited via
 * {@link GuiHeightHudEditor}.
 */
public class HeightIndicatorRenderer {
    // Same offset the kill-barrier plane is drawn at.
    public static final double BARRIER_OFFSET = 1.5;

    // Per-frame memo for the live HUD path. The text String and its color depend
    // only on the integer block count, which changes at most once per block of
    // vertical travel — so we rebuild the String/color only when the count flips,
    // not 60+ times/sec. Avoids the StringBuilder + char[] + Integer.toString +
    // boxing churn the "blocks + ... + Height" concat does every frame.
    private int cachedBlocks = Integer.MIN_VALUE;
    private String cachedText;
    private int cachedColor;

    // Cache the ScaledResolution; only rebuild when the framebuffer size changes
    // (window resize / GUI-scale change), instead of allocating one every frame.
    private ScaledResolution cachedSr;
    private int srW = -1;
    private int srH = -1;

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (!ModConfig.masterEnabled || !ModConfig.limitsEnabled || !ModConfig.heightHudEnabled) {
            return;
        }
        if (Double.isNaN(ModConfig.roofY)) {
            return; // no matched map -> nothing to show.
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP self = mc.thePlayer;
        if (self == null) {
            return;
        }
        int blocks = blocksUntil(self.posY);
        if (blocks != cachedBlocks) {
            cachedBlocks = blocks;
            cachedText = text(blocks);
            cachedColor = color(blocks);
        }
        // Reuse the ScaledResolution unless the actual framebuffer size changed.
        int w = mc.displayWidth;
        int h = mc.displayHeight;
        if (cachedSr == null || w != srW || h != srH) {
            cachedSr = new ScaledResolution(mc);
            srW = w;
            srH = h;
        }
        draw(mc, cachedSr, cachedText, cachedColor);
    }

    /** Blocks from the player's feet up to the kill barrier, clamped at 0. */
    public static int blocksUntil(double playerY) {
        double d = (ModConfig.roofY + BARRIER_OFFSET) - playerY;
        if (d < 0.0) {
            d = 0.0;
        }
        return (int) Math.round(d);
    }

    public static String text(int blocks) {
        return blocks + (blocks == 1 ? " Block Until Height" : " Blocks Until Height");
    }

    /** Green when far, yellow when closing, red when about to clip the ceiling. */
    public static int color(int blocks) {
        if (blocks <= 3) {
            return 0xFF5555;
        }
        if (blocks <= 8) {
            return 0xFFFF55;
        }
        return 0x55FF55;
    }

    /**
     * Draws the indicator text using the current config position/scale. Shared by
     * the live HUD and the editor preview so they line up exactly.
     */
    public static void draw(Minecraft mc, ScaledResolution sr, String text, int color) {
        FontRenderer fr = mc.fontRendererObj;
        int x = (int) (ModConfig.heightHudX * sr.getScaledWidth());
        int y = (int) (ModConfig.heightHudY * sr.getScaledHeight());
        float s = ModConfig.heightHudScale / 100.0f;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0.0f);
        GlStateManager.scale(s, s, 1.0f);
        // FontRenderer needs texturing on; make sure a prior renderer didn't leave
        // it disabled (would draw nothing) and reset color so the glyph tint doesn't
        // bleed into later overlay draws.
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        fr.drawStringWithShadow(text, 0.0f, 0.0f, color);
        GlStateManager.popMatrix();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
    }

    /** Pixel size of the rendered text at the current scale (for hit-testing). */
    public static int width(Minecraft mc, String text) {
        return (int) (mc.fontRendererObj.getStringWidth(text) * (ModConfig.heightHudScale / 100.0f));
    }

    public static int height(Minecraft mc) {
        return (int) (mc.fontRendererObj.FONT_HEIGHT * (ModConfig.heightHudScale / 100.0f));
    }
}
