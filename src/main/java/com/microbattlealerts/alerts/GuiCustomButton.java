package com.microbattlealerts.alerts;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

/**
 * Flat, custom-skinned button for the Micro Battle Alerts menu: a dark panel with
 * a gold border that brightens on hover, replacing the vanilla stone texture so
 * the menu matches the mod's banner. Geometry/hit-testing is inherited; only the
 * paint is overridden.
 */
public class GuiCustomButton extends GuiButton {
    private static final int BG = 0xF01A1A1E;
    private static final int BG_HOVER = 0xF02E2E36;
    private static final int BORDER = 0xFFFFD24A;
    private static final int BORDER_HOVER = 0xFFFFE693;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int TEXT_HOVER = 0xFFFFD24A;

    public GuiCustomButton(int id, int x, int y, String text) {
        super(id, x, y, text);
    }

    public GuiCustomButton(int id, int x, int y, int w, int h, String text) {
        super(id, x, y, w, h, text);
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!this.visible) {
            return;
        }
        this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition
                && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;

        int border = this.hovered ? BORDER_HOVER : BORDER;
        int bg = this.hovered ? BG_HOVER : BG;
        // 1px gold border, then the panel inset by one pixel.
        drawRect(this.xPosition - 1, this.yPosition - 1,
                this.xPosition + this.width + 1, this.yPosition + this.height + 1, border);
        drawRect(this.xPosition, this.yPosition,
                this.xPosition + this.width, this.yPosition + this.height, bg);

        int color = this.enabled ? (this.hovered ? TEXT_HOVER : TEXT) : 0xFF808080;
        this.drawCenteredString(mc.fontRendererObj, this.displayString,
                this.xPosition + this.width / 2, this.yPosition + (this.height - 8) / 2, color);
    }
}
