package me.unknownskittle.saturnic.impl.gui;

import me.unknownskittle.saturnic.impl.feature.client.ClickGuiFeature;
import me.unknownskittle.saturnic.impl.feature.client.ColorFeature;

import java.awt.*;

import static me.unknownskittle.saturnic.api.SaturnicApi.FEATURE_SERVICE;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;

/**
 * Central UI theme for the ClickGUI overhaul.
 * All layout sizes are in design units (1920x1080 reference space).
 * Colors are read dynamically from {@link ColorFeature}.
 */
public final class Theme {
    private Theme() {}

    // Layout (design units)
    public static final int DESIGN_WIDTH = 1920;
    public static final int DESIGN_HEIGHT = 1080;

    public static final int COLUMN_WIDTH = 188;
    public static final int COLUMN_GAP = 2;
    public static final int COLUMN_TOP = 100;
    public static final int HEADER_HEIGHT = 26;
    public static final int ROW_HEIGHT = 26;
    public static final int BORDER = 1;
    public static final int ROW_PADDING_X = 8;
    public static final int SETTING_INDENT = 10;
    public static final int SETTING_BAR = 2;
    public static final int SEPARATOR = 1;

    public static final int TOP_BAR_Y = 0;
    public static final int TOP_BAR_HEIGHT = 28;
    public static final int TOP_BAR_PAD_X = 8;
    public static final int TOP_BAR_CHIP_GAP = 4;
    public static final int TOP_BAR_CHIP_PAD_X = 8;
    public static final int TOP_BAR_RADIUS = 6; // visual only (drawn as rect)

    public static final int DOCK_WIDTH = 54;
    public static final int DOCK_BUTTON_H = 44;
    public static final int DOCK_PAD = 6;
    public static final int DOCK_GAP = 6;
    public static final int DOCK_RIGHT_MARGIN = 8;

    public static final int FONT_SIZE_UNITS = 18; // target visual size in design units
    public static final int MIN_TEXT_PX = 12;

    // Colors
    public static ColorFeature color() {
        return FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class);
    }

    public static ClickGuiFeature clickGui() {
        return FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class);
    }

    public static Color accent() {
        Color o = ThemeOverrides.get("accent");
        return o != null ? o : color().getStyledGlobalColor();
    }

    public static Color accent(int alpha) {
        return color().getStyledGlobalColor(alpha);
    }

    public static Color accentDark() {
        Color o = ThemeOverrides.get("accent2");
        return o != null ? o : color().getStyledSecondColor();
    }

    public static int guiAlpha() {
        ClickGuiFeature gui = clickGui();
        return gui != null ? gui.guiAlpha.get() : 170;
    }

    public static Color panelBg() {
        Color o = ThemeOverrides.get("panel");
        if (o != null) return withAlpha(o, guiAlpha());
        return new Color(14, 14, 16, guiAlpha());
    }

    public static Color panelBgSolid() {
        return new Color(14, 14, 16, 255);
    }

    public static Color rowBg() {
        return panelBg();
    }

    public static Color hoverBg() {
        int a = Math.max(50, guiAlpha());
        // Accent-tinted hover for signature identity
        Color ac = accent();
        return new Color(
                clamp((int)(ac.getRed() * 0.18f + 28), 0, 255),
                clamp((int)(ac.getGreen() * 0.18f + 28), 0, 255),
                clamp((int)(ac.getBlue() * 0.18f + 28), 0, 255),
                a
        );
    }

    public static Color enabledRowBg() {
        Color ac = accent();
        return new Color(ac.getRed(), ac.getGreen(), ac.getBlue(), Math.max(150, guiAlpha()));
    }

    public static Color enabledHoverBg() {
        return brighten(enabledRowBg(), 20);
    }

    public static Color text() {
        Color o = ThemeOverrides.get("text");
        return o != null ? withAlpha(o, 255) : color().getStyledTextColor(255);
    }

    public static Color textSecondary() {
        Color o = ThemeOverrides.get("text2");
        return o != null ? withAlpha(o, 255) : color().getStyledTextSecondColor(255);
    }

    public static Color separator() {
        // Signature-tinted separator
        Color ac = accent();
        return new Color(ac.getRed(), ac.getGreen(), ac.getBlue(), 55);
    }

    public static Color settingBar() {
        return accent();
    }

    public static Color dockBg() {
        Color o = ThemeOverrides.get("dock");
        if (o != null) return withAlpha(o, Math.max(170, guiAlpha()));
        return new Color(12, 12, 14, Math.max(170, guiAlpha()));
    }

    public static Color topBarBg() {
        Color o = ThemeOverrides.get("topbar");
        if (o != null) return withAlpha(o, Math.max(180, guiAlpha()));
        return new Color(12, 12, 14, Math.max(180, guiAlpha()));
    }

    public static Color chipBg(boolean active) {
        if (active) return new Color(accent().getRed(), accent().getGreen(), accent().getBlue(), Math.max(170, guiAlpha()));
        return new Color(28, 28, 32, Math.max(140, guiAlpha()));
    }

    public static Color chipBgHover(boolean active) {
        if (active) return brighten(chipBg(true), 20);
        Color ac = accent();
        return new Color(
                clamp((int)(ac.getRed() * 0.15f + 36), 0, 255),
                clamp((int)(ac.getGreen() * 0.15f + 36), 0, 255),
                clamp((int)(ac.getBlue() * 0.15f + 36), 0, 255),
                Math.max(150, guiAlpha())
        );
    }

    public static int rgba(Color c) {
        return toRGBA(c);
    }

    public static Color brighten(Color c, int amount) {
        return new Color(
                Math.min(255, c.getRed() + amount),
                Math.min(255, c.getGreen() + amount),
                Math.min(255, c.getBlue() + amount),
                c.getAlpha()
        );
    }

    public static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), clamp(alpha, 0, 255));
    }

    public static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    public static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
