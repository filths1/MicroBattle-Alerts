package com.microbattlealerts.alerts;

import java.awt.image.BufferedImage;
import java.io.InputStream;

import javax.imageio.ImageIO;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * Lazily-loaded kit icon textures, loaded straight from the mod jar (no Forge,
 * so the "microbattlealerts" resource domain isn't registered for
 * ResourceLocation lookups). Shared by the tab-list and in-world nametag
 * renderers.
 */
public final class KitIcons {
    private static final String BOW_PATH = "/assets/microbattlealerts/textures/gui/bow.png";
    private static final String STONE_PATH = "/assets/microbattlealerts/textures/gui/stone_pickaxe.png";
    private static final String WOOD_PATH = "/assets/microbattlealerts/textures/gui/wood_sword.png";

    private static DynamicTexture bowTex;
    private static DynamicTexture stoneTex;
    private static DynamicTexture woodTex;
    private static boolean bowTried;
    private static boolean stoneTried;
    private static boolean woodTried;

    private KitIcons() {
    }

    /** DynamicTexture for the given KitTracker.KIT_* constant, or null. */
    public static DynamicTexture texture(int kit) {
        switch (kit) {
            case KitTracker.KIT_BOW:
                if (!bowTried) { bowTex = load(BOW_PATH); bowTried = true; }
                return bowTex;
            case KitTracker.KIT_STONE:
                if (!stoneTried) { stoneTex = load(STONE_PATH); stoneTried = true; }
                return stoneTex;
            case KitTracker.KIT_WOOD:
                if (!woodTried) { woodTex = load(WOOD_PATH); woodTried = true; }
                return woodTex;
            default:
                return null;
        }
    }

    private static DynamicTexture load(String path) {
        try (InputStream in = KitIcons.class.getResourceAsStream(path)) {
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

    /**
     * Draws a kit icon as a square in 2D GUI space with its top-left at (x,y).
     * Sets and restores its own blend state; safe to call from overlay code.
     */
    public static void draw2D(int kit, int x, int y, int size) {
        DynamicTexture tex = texture(kit);
        if (tex == null) {
            return;
        }
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableAlpha();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.bindTexture(tex.getGlTextureId());
        // Map the whole texture (regardless of its pixel resolution) into size x size.
        Gui.drawModalRectWithCustomSizedTexture(x, y, 0.0f, 0.0f, size, size, (float) size, (float) size);
        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
    }
}
