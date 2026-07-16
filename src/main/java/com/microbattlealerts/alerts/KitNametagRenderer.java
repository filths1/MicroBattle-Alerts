package com.microbattlealerts.alerts;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.weavemc.api.event.RenderLivingEvent;
import net.weavemc.api.event.SubscribeEvent;

/**
 * Draws the detected kit icon as a small camera-facing billboard just above each
 * other player's nametag, using the same per-entity transform vanilla uses for
 * the nametag itself (RenderLivingEvent fires with the interpolated, camera-
 * relative x/y/z passed to the entity renderer).
 */
public class KitNametagRenderer {
    // Half-size of the icon quad in nametag-space units (the text is ~8 tall).
    private static final float HALF = 6.5f;
    // Height above the entity's feet to place the icon centre (a touch above the
    // nametag, which vanilla draws at height + 0.5). Raised to match the larger
    // icon so its bottom edge stays clear of the nametag text.
    private static final double Y_OFFSET = 1.05;
    // Same font->world scale vanilla's renderLivingLabel uses (0.016666668 * 1.6).
    private static final float SCALE = 0.026666669f;

    @SubscribeEvent
    public void onRenderLiving(RenderLivingEvent.Pre event) {
        if (!ModConfig.masterEnabled || !ModConfig.kitDetectorEnabled) {
            return;
        }
        EntityLivingBase entity = event.getEntity();
        if (!(entity instanceof EntityPlayer)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || entity == mc.thePlayer || entity.isInvisible()) {
            return;
        }
        int kit = KitTracker.kitFor(entity.getUniqueID());
        if (kit == KitTracker.KIT_NONE) {
            return;
        }
        DynamicTexture tex = KitIcons.texture(kit);
        if (tex == null) {
            return;
        }
        RenderManager rm = mc.getRenderManager();
        if (rm == null) {
            return;
        }

        GlStateManager.pushMatrix();
        GlStateManager.translate((float) event.getX(),
                (float) (event.getY() + entity.height + Y_OFFSET),
                (float) event.getZ());
        GL11.glNormal3f(0.0f, 1.0f, 0.0f);
        GlStateManager.rotate(-rm.playerViewY, 0.0f, 1.0f, 0.0f);
        GlStateManager.rotate(rm.playerViewX, 1.0f, 0.0f, 0.0f);
        GlStateManager.scale(-SCALE, -SCALE, SCALE);

        GlStateManager.disableLighting();
        GlStateManager.disableDepth();   // visible through terrain, like vanilla nametags.
        GlStateManager.depthMask(false);
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableAlpha();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.bindTexture(tex.getGlTextureId());

        // With scale(-,-,+): local +x -> screen left, local +y -> screen down. Map
        // the texture so it shows upright (u=0 left, v=0 top).
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0.0f, 0.0f); GL11.glVertex3f(HALF, -HALF, 0.0f);
        GL11.glTexCoord2f(1.0f, 0.0f); GL11.glVertex3f(-HALF, -HALF, 0.0f);
        GL11.glTexCoord2f(1.0f, 1.0f); GL11.glVertex3f(-HALF, HALF, 0.0f);
        GL11.glTexCoord2f(0.0f, 1.0f); GL11.glVertex3f(HALF, HALF, 0.0f);
        GL11.glEnd();

        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.enableLighting();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.popMatrix();
    }
}
