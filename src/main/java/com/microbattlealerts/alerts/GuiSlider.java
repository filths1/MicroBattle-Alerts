package com.microbattlealerts.alerts;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;

/**
 * Minimal horizontal slider built on GuiButton (vanilla 1.8.9 has no usable
 * standalone slider). Reports an integer value in [min, max].
 */
public class GuiSlider extends GuiButton {
    private final String prefix;
    private final float min;
    private final float max;
    private float value; // normalized 0..1
    private boolean dragging;

    public GuiSlider(int id, int x, int y, int width, String prefix, int min, int max, int current) {
        super(id, x, y, width, 20, "");
        this.prefix = prefix;
        this.min = min;
        this.max = max;
        this.value = (float) (clampInt(current) - min) / (float) (max - min);
        updateDisplay();
    }

    public int getValue() {
        return Math.round(min + (max - min) * this.value);
    }

    public void setValue(int current) {
        this.value = (float) (clampInt(current) - min) / (float) (max - min);
        updateDisplay();
    }

    public boolean isDragging() {
        return this.dragging;
    }

    private int clampInt(int v) {
        return v < min ? (int) min : (v > max ? (int) max : v);
    }

    private void updateDisplay() {
        this.displayString = prefix + ": " + getValue();
    }

    @Override
    protected int getHoverState(boolean mouseOver) {
        return 0; // always draw the "disabled" track look
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!this.visible) {
            return;
        }
        if (this.dragging) {
            this.value = (mouseX - (this.xPosition + 4)) / (float) (this.width - 8);
            this.value = this.value < 0.0f ? 0.0f : (this.value > 1.0f ? 1.0f : this.value);
            updateDisplay();
        }
        mc.getTextureManager().bindTexture(buttonTextures);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        // track (use the disabled button texture row)
        this.drawTexturedModalRect(this.xPosition, this.yPosition, 0, 46, this.width / 2, this.height);
        this.drawTexturedModalRect(this.xPosition + this.width / 2, this.yPosition, 200 - this.width / 2, 46, this.width / 2, this.height);
        // handle
        int hx = this.xPosition + (int) (this.value * (this.width - 8));
        this.drawTexturedModalRect(hx, this.yPosition, 0, 66, 4, 20);
        this.drawTexturedModalRect(hx + 4, this.yPosition, 196, 66, 4, 20);
        this.drawCenteredString(mc.fontRendererObj, this.displayString,
                this.xPosition + this.width / 2, this.yPosition + (this.height - 8) / 2, 0xFFFFFF);
    }

    @Override
    public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
        if (super.mousePressed(mc, mouseX, mouseY)) {
            this.value = (mouseX - (this.xPosition + 4)) / (float) (this.width - 8);
            this.value = this.value < 0.0f ? 0.0f : (this.value > 1.0f ? 1.0f : this.value);
            updateDisplay();
            this.dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY) {
        this.dragging = false;
    }
}
