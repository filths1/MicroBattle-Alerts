package com.microbattlealerts.alerts;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;

/**
 * Drag-to-move editor for the "N Blocks Until Height" indicator. Click the
 * sample text and drag it anywhere; use the slider to size it. Saved on close.
 */
public class GuiHeightHudEditor extends GuiScreen {
    private static final int ID_SCALE = 1;
    private static final int ID_RESET = 2;
    private static final int ID_DONE = 3;

    // Preview uses a representative value so it reads like the live HUD.
    private static final int SAMPLE_BLOCKS = 10;

    private GuiSlider scaleSlider;
    private boolean dragging;
    private int dragOffsetX;
    private int dragOffsetY;

    // The preview text/color depend only on SAMPLE_BLOCKS (a constant), so they
    // never change while this editor is open. Resolve once instead of calling
    // into HeightIndicatorRenderer (and building a String) every frame/click.
    private String sample;
    private int sampleColor;

    @Override
    public void initGui() {
        this.buttonList.clear();
        int cx = this.width / 2 - 100;
        int y = this.height - 52;
        this.scaleSlider = new GuiSlider(ID_SCALE, cx, y, 200, "Size", 50, 300, ModConfig.heightHudScale);
        this.buttonList.add(this.scaleSlider);
        // Resolve the constant preview text/color once for this editor session.
        this.sample = HeightIndicatorRenderer.text(SAMPLE_BLOCKS);
        this.sampleColor = HeightIndicatorRenderer.color(SAMPLE_BLOCKS);
        this.buttonList.add(new GuiButton(ID_RESET, cx, y + 26, 95, 20, "Reset"));
        this.buttonList.add(new GuiButton(ID_DONE, cx + 105, y + 26, 95, 20, "Done"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case ID_RESET:
                ModConfig.heightHudX = 0.02;
                ModConfig.heightHudY = 0.25;
                ModConfig.heightHudScale = 100;
                this.scaleSlider.setValue(ModConfig.heightHudScale);
                ModConfig.save();
                break;
            case ID_DONE:
                this.mc.displayGuiScreen(new GuiAlertSettings());
                return;
            default:
                break;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        // Live-apply size from the slider.
        if (this.scaleSlider != null) {
            ModConfig.heightHudScale = this.scaleSlider.getValue();
        }

        String sample = this.sample;
        int color = this.sampleColor;
        ScaledResolution sr = new ScaledResolution(this.mc);

        // Follow the mouse while dragging, clamped so the text stays on screen.
        if (this.dragging) {
            int tw = HeightIndicatorRenderer.width(this.mc, sample);
            int th = HeightIndicatorRenderer.height(this.mc);
            int nx = mouseX - this.dragOffsetX;
            int ny = mouseY - this.dragOffsetY;
            ModConfig.heightHudX = clampFrac(nx, tw, sr.getScaledWidth());
            ModConfig.heightHudY = clampFrac(ny, th, sr.getScaledHeight());
        }

        // Box around the live preview so the grab area is obvious.
        int x = (int) (ModConfig.heightHudX * sr.getScaledWidth());
        int y = (int) (ModConfig.heightHudY * sr.getScaledHeight());
        int tw = HeightIndicatorRenderer.width(this.mc, sample);
        int th = HeightIndicatorRenderer.height(this.mc);
        drawRect(x - 2, y - 2, x + tw + 2, y + th + 2, 0x4055AAFF);
        HeightIndicatorRenderer.draw(this.mc, sr, sample, color);

        this.drawCenteredString(this.fontRendererObj, "Height Indicator Editor", this.width / 2, 16, 0xFFFFFF);
        this.drawCenteredString(this.fontRendererObj, "Drag the text to move it", this.width / 2, 30, 0xA0A0A0);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton == 0) {
            ScaledResolution sr = new ScaledResolution(this.mc);
            String sample = this.sample;
            int x = (int) (ModConfig.heightHudX * sr.getScaledWidth());
            int y = (int) (ModConfig.heightHudY * sr.getScaledHeight());
            int tw = HeightIndicatorRenderer.width(this.mc, sample);
            int th = HeightIndicatorRenderer.height(this.mc);
            if (mouseX >= x - 2 && mouseX <= x + tw + 2 && mouseY >= y - 2 && mouseY <= y + th + 2) {
                this.dragging = true;
                this.dragOffsetX = mouseX - x;
                this.dragOffsetY = mouseY - y;
                return; // don't let the click fall through to buttons
            }
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        if (this.dragging) {
            this.dragging = false;
            ModConfig.save();
        }
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    public void onGuiClosed() {
        ModConfig.save();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /** top-left pixel -> fraction, clamped so [pos, pos+size] stays within screen. */
    private static double clampFrac(int pos, int size, int screen) {
        int max = screen - size;
        if (max < 0) {
            max = 0;
        }
        if (pos < 0) {
            pos = 0;
        }
        if (pos > max) {
            pos = max;
        }
        return screen <= 0 ? 0.0 : (double) pos / (double) screen;
    }
}
