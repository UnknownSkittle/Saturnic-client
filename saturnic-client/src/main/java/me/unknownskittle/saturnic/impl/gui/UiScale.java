package me.unknownskittle.saturnic.impl.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Per-frame UI scaling for the ClickGUI.
 * Works in design units (1920x1080 reference) mapped to framebuffer pixels.
 */
public final class UiScale {
    private UiScale() {}

    private static float scale = 1f;
    private static float mcGuiScale = 1f;
    private static int framebufferW = 1920;
    private static int framebufferH = 1080;

    /** Call once per frame before rendering scaled UI. */
    public static float update() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            framebufferW = Theme.DESIGN_WIDTH;
            framebufferH = Theme.DESIGN_HEIGHT;
            mcGuiScale = 1f;
            scale = 1f;
            return scale;
        }

        framebufferW = Math.max(1, mc.getWindow().getScreenWidth());
        framebufferH = Math.max(1, mc.getWindow().getScreenHeight());
        mcGuiScale = (float) Math.max(0.001, mc.getWindow().getGuiScale());

        float ui = 1f;
        try {
            if (Theme.clickGui() != null) {
                ui = Theme.clickGui().getUiScale();
            }
        } catch (Exception ignored) {
        }
        ui = Theme.clamp(ui, 0.35f, 2.0f);

        float s = Math.min(framebufferW / (float) Theme.DESIGN_WIDTH, framebufferH / (float) Theme.DESIGN_HEIGHT) * ui;
        if (!Float.isFinite(s) || s <= 0f) s = 1f;

        // Never render text below 12 real pixels.
        try {
            int fh = me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE.getHeight();
            if (fh > 0) {
                float minScaleForText = 12f / (float) fh;
                if (s < minScaleForText) s = minScaleForText;
            }
        } catch (Exception ignored) {
        }

        scale = s;
        return scale;
    }

    public static float get() {
        return scale;
    }

    public static float getMcGuiScale() {
        return mcGuiScale;
    }

    public static int getFramebufferW() {
        return framebufferW;
    }

    public static int getFramebufferH() {
        return framebufferH;
    }

    /**
     * Applies transform: undo MC GUI scale, then apply our design-unit scale.
     * After this, draw in design units.
     */
    public static void apply(GuiGraphics context) {
        context.pose().pushMatrix();
        float toGui = 1f / mcGuiScale;
        context.pose().scale(toGui, toGui); // now in framebuffer pixels
        context.pose().scale(scale, scale);  // now in design units
    }

    public static void restore(GuiGraphics context) {
        context.pose().popMatrix();
    }

    /** Mouse X from GUI-scaled screen coords to design units. */
    public static int mouseX(double guiScaledMouseX) {
        return (int) Math.floor(guiScaledMouseX * mcGuiScale / scale);
    }

    /** Mouse Y from GUI-scaled screen coords to design units. */
    public static int mouseY(double guiScaledMouseY) {
        return (int) Math.floor(guiScaledMouseY * mcGuiScale / scale);
    }

    /** Design-unit length to framebuffer pixels (for scissor safety checks). */
    public static int toFramebuffer(double designUnits) {
        return (int) Math.round(designUnits * scale);
    }

    /** Convert design-unit rect to gui-scaled scissor coords if manual transform is needed. */
    public static int scissorX(int designX) {
        return (int) Math.floor(designX * scale / mcGuiScale);
    }

    public static int scissorY(int designY) {
        return (int) Math.floor(designY * scale / mcGuiScale);
    }

    public static int scissorX2(int designX) {
        return (int) Math.ceil(designX * scale / mcGuiScale);
    }

    public static int scissorY2(int designY) {
        return (int) Math.ceil(designY * scale / mcGuiScale);
    }

    public static int designWidth() {
        return Math.max(1, (int) Math.floor(framebufferW / scale));
    }

    public static int designHeight() {
        return Math.max(1, (int) Math.floor(framebufferH / scale));
    }

    /**
     * Enables scissor in design units. Because our pose matrix is already applied,
     * GuiGraphics will transform these coordinates; but to be robust across mappings
     * we pass design coords (which are in current pose space).
     */
    public static void enableScissor(GuiGraphics context, int x1, int y1, int x2, int y2) {
        // Ensure non-inverted rect
        int minX = Math.min(x1, x2);
        int minY = Math.min(y1, y2);
        int maxX = Math.max(x1, x2);
        int maxY = Math.max(y1, y2);
        if (maxX <= minX) maxX = minX + 1;
        if (maxY <= minY) maxY = minY + 1;
        context.enableScissor(minX, minY, maxX, maxY);
    }

    public static void disableScissor(GuiGraphics context) {
        context.disableScissor();
    }
}
