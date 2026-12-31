package me.unknownskittle.saturnic.impl.gui.component.panel.settings;

import me.unknownskittle.saturnic.api.model.setting.ColorSetting;
import me.unknownskittle.saturnic.impl.gui.Theme;
import me.unknownskittle.saturnic.impl.gui.base.BasePanel;
import me.unknownskittle.saturnic.api.util.render.RectangleRenderState;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix3x2f;

import java.awt.*;

import static me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;

public class ColorSettingPanel extends BasePanel {

    private static final int HEADER_HEIGHT = Theme.ROW_HEIGHT;
    private static final int PADDING = Theme.ROW_PADDING_X;

    private final ColorSetting setting;
    private boolean pickerExpanded = false;

    private static final int HUE_HEIGHT = 8;
    private static final int ALPHA_WIDTH = 10;
    private static final int GAP = 4;

    private int lastSvX, lastSvY, lastSvW, lastSvH;
    private int lastHueX, lastHueY, lastHueW;
    private int lastAlphaX, lastAlphaY, lastAlphaH;

    private boolean draggingSV = false;
    private boolean draggingHue = false;
    private boolean draggingAlpha = false;

    public ColorSettingPanel(ColorSetting setting) {
        this.setting = setting;
        this.height = HEADER_HEIGHT;
    }

    @Override
    public void render(GuiGraphics context, Font font, int mouseX, int mouseY) {
        boolean hovered = isHoveredHeader(mouseX, mouseY);

        drawRowBackground(context, mouseX, mouseY, false);
        FONT_SERVICE.drawText(context, setting.getName(), x + PADDING, y + (HEADER_HEIGHT - FONT_SERVICE.getHeight()) / 2, toRGBA(Theme.text()), true);

        int colorSize = HEADER_HEIGHT - 10;
        int colorX = x + width - PADDING - colorSize;
        int colorY = y + 5;
        fillRect(context, colorX, colorY, colorX + colorSize, colorY + colorSize,
                toRGBA(new Color(setting.getRed(), setting.getGreen(), setting.getBlue(), setting.getAlpha())));
        // border
        int border = toRGBA(new Color(80, 80, 80, 200));
        context.fill(colorX, colorY, colorX + colorSize, colorY + 1, border);
        context.fill(colorX, colorY + colorSize - 1, colorX + colorSize, colorY + colorSize, border);
        context.fill(colorX, colorY, colorX + 1, colorY + colorSize, border);
        context.fill(colorX + colorSize - 1, colorY, colorX + colorSize, colorY + colorSize, border);

        if (pickerExpanded) {
            int innerX = x + PADDING;
            int innerW = width - PADDING * 2 - ALPHA_WIDTH - GAP;
            int svSize = Math.max(40, Math.min(innerW, 120));
            lastSvW = innerW;
            lastSvH = svSize;
            lastSvX = innerX;
            lastSvY = y + HEADER_HEIGHT + GAP;
            renderSVSquare(context, lastSvX, lastSvY, lastSvW, lastSvH);

            lastHueX = innerX;
            lastHueY = lastSvY + lastSvH + GAP;
            lastHueW = innerW;
            renderHueSlider(context, lastHueX, lastHueY, lastHueW, HUE_HEIGHT);

            lastAlphaX = innerX + innerW + GAP;
            lastAlphaY = lastSvY;
            lastAlphaH = lastSvH;
            renderAlphaSlider(context, lastAlphaX, lastAlphaY, ALPHA_WIDTH, lastAlphaH);
        }
    }

    private boolean isHoveredHeader(int mouseX, int mouseY) {
        return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + HEADER_HEIGHT;
    }

    @Override
    public void onRightClick() {
        pickerExpanded = !pickerExpanded;
        height = pickerExpanded ? HEADER_HEIGHT + GAP + Math.max(40, Math.min(width - PADDING * 2 - ALPHA_WIDTH - GAP, 120)) + GAP + HUE_HEIGHT + GAP : HEADER_HEIGHT;
    }

    @Override
    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 1 && isHoveredHeader(mouseX, mouseY)) {
            onRightClick();
            return true;
        }

        if (button == 0 && isHoveredHeader(mouseX, mouseY) && !pickerExpanded) {
            // left click on header also opens picker for usability
            onRightClick();
            return true;
        }

        if (!pickerExpanded || button != 0) return false;

        if (mouseX >= lastHueX && mouseX <= lastHueX + lastHueW && mouseY >= lastHueY && mouseY <= lastHueY + HUE_HEIGHT) {
            updateHue(mouseX);
            draggingHue = true;
            return true;
        }

        if (mouseX >= lastSvX && mouseX <= lastSvX + lastSvW && mouseY >= lastSvY && mouseY <= lastSvY + lastSvH) {
            updateSV(mouseX, mouseY);
            draggingSV = true;
            return true;
        }

        if (mouseX >= lastAlphaX && mouseX <= lastAlphaX + ALPHA_WIDTH && mouseY >= lastAlphaY && mouseY <= lastAlphaY + lastAlphaH) {
            updateAlpha(mouseY);
            draggingAlpha = true;
            return true;
        }

        // consume clicks inside expanded area
        return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
    }

    @Override
    public void mouseDragged(int mouseX, int mouseY, int button) {
        if (draggingSV) updateSV(mouseX, mouseY);
        if (draggingHue) updateHue(mouseX);
        if (draggingAlpha) updateAlpha(mouseY);
    }

    @Override
    public boolean mouseReleased(int mouseX, int mouseY, int button) {
        if (button != 0) return false;
        boolean wasDragging = draggingHue || draggingSV || draggingAlpha;
        draggingHue = false;
        draggingSV = false;
        draggingAlpha = false;
        return wasDragging;
    }

    private void updateSV(double mouseX, double mouseY) {
        float[] hsb = Color.RGBtoHSB(setting.getRed(), setting.getGreen(), setting.getBlue(), null);
        float sat = (float) ((mouseX - lastSvX) / (float) Math.max(1, lastSvW));
        float bri = 1f - (float) ((mouseY - lastSvY) / (float) Math.max(1, lastSvH));
        sat = Math.max(0f, Math.min(1f, sat));
        bri = Math.max(0f, Math.min(1f, bri));

        int rgb = Color.HSBtoRGB(hsb[0], sat, bri);
        Color c = new Color(rgb, true);
        setting.setValue(c.getRed(), c.getGreen(), c.getBlue(), setting.getAlpha());
    }

    private void updateHue(double mouseX) {
        float[] hsb = Color.RGBtoHSB(setting.getRed(), setting.getGreen(), setting.getBlue(), null);
        float hue = (float) ((mouseX - lastHueX) / (float) Math.max(1, lastHueW));
        hue = Math.max(0f, Math.min(1f, hue));

        int rgb = Color.HSBtoRGB(hue, hsb[1], hsb[2]);
        Color c = new Color(rgb, true);
        setting.setValue(c.getRed(), c.getGreen(), c.getBlue(), setting.getAlpha());
    }

    private void updateAlpha(double mouseY) {
        float alpha = 1f - (float) ((mouseY - lastAlphaY) / (float) Math.max(1, lastAlphaH));
        alpha = Math.max(0f, Math.min(1f, alpha));
        setting.setValue(setting.getRed(), setting.getGreen(), setting.getBlue(), (int) (alpha * 255));
    }

    private void renderSVSquare(GuiGraphics context, int x, int y, int w, int h) {
        float[] hsb = Color.RGBtoHSB(setting.getRed(), setting.getGreen(), setting.getBlue(), null);
        float hue = hsb[0];
        // draw in small steps for performance
        int step = 2;
        for (int i = 0; i < w; i += step) {
            for (int j = 0; j < h; j += step) {
                float sat = i / (float) Math.max(1, w - 1);
                float bri = 1f - j / (float) Math.max(1, h - 1);
                int c = toRGBA(Color.getHSBColor(hue, sat, bri));
                fillRect(context, x + i, y + j, Math.min(x + i + step, x + w), Math.min(y + j + step, y + h), c);
            }
        }
    }

    private void renderHueSlider(GuiGraphics context, int x, int y, int width, int height) {
        int step = 2;
        for (int i = 0; i < width; i += step) {
            float hue = i / (float) Math.max(1, width - 1);
            int c = toRGBA(Color.getHSBColor(hue, 1f, 1f));
            fillRect(context, x + i, y, Math.min(x + i + step, x + width), y + height, c);
        }
    }

    private void renderAlphaSlider(GuiGraphics context, int x, int y, int width, int height) {
        int r = setting.getRed();
        int g = setting.getGreen();
        int b = setting.getBlue();
        int step = 2;
        for (int i = 0; i < height; i += step) {
            float alpha = 1f - ((float) i / Math.max(1, height - 1));
            int c = toRGBA(new Color(r, g, b, (int) (alpha * 255)));
            fillRect(context, x, y + i, x + width, Math.min(y + i + step, y + height), c);
        }
    }

    private void fillRect(GuiGraphics context, int x1, int y1, int x2, int y2, int color) {
        context.guiRenderState.submitGlyphToCurrentLayer(
                new RectangleRenderState(new Matrix3x2f(context.pose()), x1, y1, x2, y2, color, color, color, color, context.scissorStack.peek()));
    }

    @Override
    protected String getName() { return setting.getName(); }

    @Override
    protected boolean isEnabled() { return true; }

    @Override
    protected Color getTextColor() { return Theme.text(); }
}
