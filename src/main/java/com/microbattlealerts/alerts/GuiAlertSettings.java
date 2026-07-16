package com.microbattlealerts.alerts;

import java.awt.image.BufferedImage;
import java.io.InputStream;

import javax.imageio.ImageIO;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;

public class GuiAlertSettings extends GuiScreen {
    private static final int ID_MASTER = 0;
    private static final int ID_BOW = 1;
    private static final int ID_BOW_SIZE = 5;
    private static final int ID_ENEMIES = 3;
    private static final int ID_LIMITS = 7;
    private static final int ID_HEIGHT_HUD = 8;
    private static final int ID_HEIGHT_EDIT = 9;
    private static final int ID_SAFETY = 10;
    private static final int ID_SAFETY_MODE = 11;
    private static final int ID_BEACON = 12;
    private static final int ID_KIT = 13;
    private static final int ID_DONE = 4;

    // Banner image shown at the top in place of the old text title. No
    // "microbattlealerts" resource domain exists (no Forge), so load from the jar.
    private static final String TITLE_PATH = "/assets/microbattlealerts/textures/gui/title.png";
    private static DynamicTexture titleTex;
    private static int titleW;
    private static int titleH;

    private GuiButton masterBtn;
    private GuiButton bowBtn;
    private GuiButton enemiesBtn;
    private GuiButton limitsBtn;
    private GuiButton heightHudBtn;
    private GuiButton safetyBtn;
    private GuiButton safetyModeBtn;
    private GuiButton beaconBtn;
    private GuiButton kitBtn;
    private GuiSlider bowSizeSlider;

    // Cache the footer info line; rebuilding it (with String.format) every frame
    // is wasted CPU/GC since it only changes when roofY changes. Keyed by roofY.
    private static final String INFO_SUFFIX = "  (auto-set per map; F4 toggles plane)";
    private String infoCache;
    private double infoCacheRoofY = Double.NaN;
    private boolean infoCacheValid;

    @Override
    public void initGui() {
        this.buttonList.clear();
        int cx = this.width / 2 - 100;
        int y = this.height / 4;
        int gap = 24;
        this.masterBtn = new GuiCustomButton(ID_MASTER, cx, y, label("Alerts", ModConfig.masterEnabled));
        this.bowBtn = new GuiCustomButton(ID_BOW, cx, y + gap, label("Bow Charge Alert", ModConfig.bowAlertEnabled));
        this.bowSizeSlider = new GuiSlider(ID_BOW_SIZE, cx, y + gap * 2, 200, "Bow Size", 16, 200, ModConfig.bowSize);
        this.enemiesBtn = new GuiCustomButton(ID_ENEMIES, cx, y + gap * 3, label("Enemies Only", ModConfig.enemiesOnly));
        this.limitsBtn = new GuiCustomButton(ID_LIMITS, cx, y + gap * 4, 95, 20, label("Height Limit", ModConfig.limitsEnabled));
        this.beaconBtn = new GuiCustomButton(ID_BEACON, cx + 105, y + gap * 4, 95, 20, label("Origin Beacon", ModConfig.beaconEnabled));
        this.heightHudBtn = new GuiCustomButton(ID_HEIGHT_HUD, cx, y + gap * 5, 95, 20, label("Height HUD", ModConfig.heightHudEnabled));
        GuiButton heightEditBtn = new GuiCustomButton(ID_HEIGHT_EDIT, cx + 105, y + gap * 5, 95, 20, "Edit Position");
        this.safetyBtn = new GuiCustomButton(ID_SAFETY, cx, y + gap * 6, 95, 20, label("Safety Plane", ModConfig.safetyPlaneEnabled));
        this.safetyModeBtn = new GuiCustomButton(ID_SAFETY_MODE, cx + 105, y + gap * 6, 95, 20, safetyModeLabel());
        this.kitBtn = new GuiCustomButton(ID_KIT, cx, y + gap * 7, label("Kit Detector", ModConfig.kitDetectorEnabled));
        this.buttonList.add(this.masterBtn);
        this.buttonList.add(this.bowBtn);
        this.buttonList.add(this.bowSizeSlider);
        this.buttonList.add(this.enemiesBtn);
        this.buttonList.add(this.limitsBtn);
        this.buttonList.add(this.beaconBtn);
        this.buttonList.add(this.heightHudBtn);
        this.buttonList.add(heightEditBtn);
        this.buttonList.add(this.safetyBtn);
        this.buttonList.add(this.safetyModeBtn);
        this.buttonList.add(this.kitBtn);
        this.buttonList.add(new GuiCustomButton(ID_DONE, cx, y + gap * 8 + 8, "Done"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case ID_MASTER:
                ModConfig.masterEnabled = !ModConfig.masterEnabled;
                this.masterBtn.displayString = label("Alerts", ModConfig.masterEnabled);
                break;
            case ID_BOW:
                ModConfig.bowAlertEnabled = !ModConfig.bowAlertEnabled;
                this.bowBtn.displayString = label("Bow Charge Alert", ModConfig.bowAlertEnabled);
                break;
            case ID_ENEMIES:
                ModConfig.enemiesOnly = !ModConfig.enemiesOnly;
                this.enemiesBtn.displayString = label("Enemies Only", ModConfig.enemiesOnly);
                break;
            case ID_LIMITS:
                ModConfig.limitsEnabled = !ModConfig.limitsEnabled;
                this.limitsBtn.displayString = label("Height Limit", ModConfig.limitsEnabled);
                break;
            case ID_BEACON:
                ModConfig.beaconEnabled = !ModConfig.beaconEnabled;
                this.beaconBtn.displayString = label("Origin Beacon", ModConfig.beaconEnabled);
                break;
            case ID_HEIGHT_HUD:
                ModConfig.heightHudEnabled = !ModConfig.heightHudEnabled;
                this.heightHudBtn.displayString = label("Height HUD", ModConfig.heightHudEnabled);
                break;
            case ID_HEIGHT_EDIT:
                ModConfig.save();
                this.mc.displayGuiScreen(new GuiHeightHudEditor());
                return;
            case ID_SAFETY:
                ModConfig.safetyPlaneEnabled = !ModConfig.safetyPlaneEnabled;
                this.safetyBtn.displayString = label("Safety Plane", ModConfig.safetyPlaneEnabled);
                break;
            case ID_SAFETY_MODE:
                ModConfig.safetyPlaneMode = ModConfig.safetyPlaneMode == 0 ? 1 : 0;
                this.safetyModeBtn.displayString = safetyModeLabel();
                break;
            case ID_KIT:
                ModConfig.kitDetectorEnabled = !ModConfig.kitDetectorEnabled;
                this.kitBtn.displayString = label("Kit Detector", ModConfig.kitDetectorEnabled);
                break;
            case ID_DONE:
                this.mc.displayGuiScreen(null);
                return;
            default:
                return;
        }
        ModConfig.save();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        // Live-apply bow size from the slider.
        if (this.bowSizeSlider != null) {
            ModConfig.bowSize = this.bowSizeSlider.getValue();
        }
        drawTitle();
        double roofY = ModConfig.roofY;
        // Rebuild the footer only when roofY changes (NaN-safe compare).
        if (!this.infoCacheValid
                || Double.compare(roofY, this.infoCacheRoofY) != 0) {
            this.infoCache = "Ceiling Y=" + yStr(roofY) + INFO_SUFFIX;
            this.infoCacheRoofY = roofY;
            this.infoCacheValid = true;
        }
        this.drawCenteredString(this.fontRendererObj, this.infoCache, this.width / 2, this.height - 40, 0xA0A0A0);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    /** Draws the banner image centered above the first button (or a text fallback). */
    private void drawTitle() {
        DynamicTexture tex = title();
        int targetH = 72;
        if (tex == null) {
            this.drawCenteredString(this.fontRendererObj, "Micro Battle Alerts", this.width / 2,
                    this.height / 4 - 30, 0xFFD24A);
            return;
        }
        int w = titleW * targetH / titleH;
        int x = (this.width - w) / 2;
        int yTop = this.height / 4 - targetH - 6;
        GlStateManager.enableBlend();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.bindTexture(tex.getGlTextureId());
        Gui.drawModalRectWithCustomSizedTexture(x, yTop, 0.0f, 0.0f, w, targetH, (float) w, (float) targetH);
    }

    private static DynamicTexture title() {
        if (titleTex == null) {
            try (InputStream in = GuiAlertSettings.class.getResourceAsStream(TITLE_PATH)) {
                if (in == null) {
                    return null;
                }
                BufferedImage img = ImageIO.read(in);
                titleW = img.getWidth();
                titleH = img.getHeight();
                titleTex = new DynamicTexture(img);
            } catch (Exception e) {
                e.printStackTrace();
                return null;
            }
        }
        return titleTex;
    }

    @Override
    public void onGuiClosed() {
        ModConfig.save();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private static String yStr(double v) {
        return Double.isNaN(v) ? "?" : String.format("%.1f", v);
    }

    private static String safetyModeLabel() {
        // 0 = Risky (2 below), 1 = Safe (3 below).
        String mode = ModConfig.safetyPlaneMode == 0 ? "§eRisky" : "§aSafe";
        return "Mode: " + mode;
    }

    private static String label(String name, boolean on) {
        return name + ": " + (on ? "§aON" : "§cOFF");
    }
}
