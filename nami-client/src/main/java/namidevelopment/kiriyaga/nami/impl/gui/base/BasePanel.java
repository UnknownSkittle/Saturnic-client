package namidevelopment.kiriyaga.nami.impl.gui.base;

import namidevelopment.kiriyaga.nami.impl.feature.client.ClickGuiFeature;
import namidevelopment.kiriyaga.nami.impl.feature.client.ColorFeature;
import namidevelopment.kiriyaga.nami.impl.gui.Theme;
import namidevelopment.kiriyaga.nami.impl.gui.component.panel.FeaturePanel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import static namidevelopment.kiriyaga.api.NamiApi.FEATURE_SERVICE;
import static namidevelopment.kiriyaga.api.NamiApi.FONT_SERVICE;
import static namidevelopment.kiriyaga.api.util.ColorUtils.toRGBA;

public abstract class BasePanel {

    public static final int ROW_HEIGHT = Theme.ROW_HEIGHT;

    protected int x;
    protected int y;
    protected int width;
    public int height = ROW_HEIGHT;
    public boolean expanded;

    private final List<BasePanel> subPanels = new ArrayList<>();

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public void addSubPanel(BasePanel panel) {
        subPanels.add(panel);
    }

    public List<BasePanel> getSubPanels() {
        return subPanels;
    }

    protected abstract String getName();

    public String getDisplayName() {
        return getName();
    }

    protected abstract boolean isEnabled();

    protected Color getTextColor() {
        return Theme.text();
    }

    protected ColorFeature getColorFeature() {
        return Theme.color();
    }

    protected ClickGuiFeature getClickGuiFeature() {
        return Theme.clickGui();
    }

    protected boolean isModuleRow() {
        return this instanceof FeaturePanel;
    }

    protected boolean hasExpandableContent() {
        return !subPanels.isEmpty();
    }

    protected int getTextX(boolean hovered) {
        return x + Theme.ROW_PADDING_X;
    }

    protected int getTextY() {
        return y + (height - FONT_SERVICE.getHeight()) / 2;
    }

    protected int getThreeDotAreaX() {
        return x + width - 24;
    }

    protected boolean isOverThreeDots(int mouseX, int mouseY) {
        return hasExpandableContent()
                && mouseX >= getThreeDotAreaX() && mouseX <= x + width
                && mouseY >= y && mouseY <= y + height;
    }

    public void render(GuiGraphics context, Font font, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY);
        boolean enabled = isEnabled();

        Color bg = enabled ? Theme.enabledRowBg() : Theme.rowBg();
        if (hovered) {
            bg = enabled ? Theme.enabledHoverBg() : Theme.hoverBg();
        }
        context.fill(x, y, x + width, y + height, toRGBA(bg));

        // Signature accent indicator (modern flat)
        if (enabled) {
            context.fill(x, y, x + 2, y + height, toRGBA(Theme.brighten(Theme.accent(), 35)));
        } else if (hovered) {
            context.fill(x, y, x + 2, y + height, toRGBA(Theme.withAlpha(Theme.accent(), 140)));
        }

        // separator line at bottom
        context.fill(x, y + height - Theme.SEPARATOR, x + width, y + height, toRGBA(Theme.separator()));

        int textY = getTextY();
        int textX = getTextX(hovered) + (isModuleRow() ? 2 : 0);
        FONT_SERVICE.drawText(context, getName(), textX, textY, toRGBA(Theme.text()), true);

        if (hasExpandableContent()) {
            drawThreeDots(context, x + width - 14, y + height / 2, toRGBA(enabled ? Theme.text() : Theme.textSecondary()));
        }

        if (expanded) {
            if (this instanceof FeaturePanel fPanel)
                fPanel.refreshSettings();
            renderSubPanels(context, font, mouseX, mouseY);
        }
    }

    protected void renderSubPanels(GuiGraphics context, Font font, int mouseX, int mouseY) {
        int currentY = y + height;
        int indent = Theme.SETTING_INDENT;
        int barW = Theme.SETTING_BAR;
        int subX = x + indent;
        int subW = width - indent;
        for (BasePanel panel : subPanels) {
            int panelH = panel.getFullHeight();
            // accent bar on left of setting block
            context.fill(x, currentY, x + barW, currentY + panelH, toRGBA(Theme.settingBar()));
            panel.setBounds(subX, currentY, subW, panel.height);
            panel.render(context, font, mouseX, mouseY);
            currentY += panelH;
        }
    }

    protected void drawThreeDots(GuiGraphics context, int cx, int cy, int color) {
        // vertical three dots
        context.fill(cx, cy - 4, cx + 2, cy - 2, color);
        context.fill(cx, cy - 1, cx + 2, cy + 1, color);
        context.fill(cx, cy + 2, cx + 2, cy + 4, color);
    }

    protected void drawRowBackground(GuiGraphics context, int mouseX, int mouseY, boolean enabled) {
        boolean hovered = isHovered(mouseX, mouseY);
        Color bg = enabled ? Theme.enabledRowBg() : Theme.rowBg();
        if (hovered) bg = enabled ? Theme.enabledHoverBg() : Theme.hoverBg();
        context.fill(x, y, x + width, y + height, toRGBA(bg));
        if (enabled) {
            context.fill(x, y, x + 2, y + height, toRGBA(Theme.brighten(Theme.accent(), 35)));
        } else if (hovered) {
            context.fill(x, y, x + 2, y + height, toRGBA(Theme.withAlpha(Theme.accent(), 120)));
        }
        context.fill(x, y + height - Theme.SEPARATOR, x + width, y + height, toRGBA(Theme.separator()));
    }

    protected void drawRowText(GuiGraphics context, String name, boolean hovered) {
        FONT_SERVICE.drawText(context, name, getTextX(hovered), getTextY(), toRGBA(Theme.text()), true);
    }

    protected void drawRowTextRight(GuiGraphics context, String value, boolean hovered) {
        int vx = x + width - Theme.ROW_PADDING_X - FONT_SERVICE.getWidth(value);
        FONT_SERVICE.drawText(context, value, vx, getTextY(), toRGBA(Theme.textSecondary()), true);
    }

    public int getFullHeight() {
        if (!expanded || subPanels.isEmpty()) return height;

        int full = height;
        for (BasePanel panel : subPanels) {
            full += panel.getFullHeight();
        }
        return full;
    }

    public void onLeftClick() {}
    public void onRightClick() {}
    public void onMiddleClick() {}

    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        if (expanded) {
            for (BasePanel sub : subPanels) {
                if (sub.mouseClicked(mouseX, mouseY, button)) return true;
            }
        }

        if (!isHovered(mouseX, mouseY)) return false;

        // Right click or three-dots click expands settings.
        if (button == 1) {
            onRightClick();
            return true;
        }
        if (button == 0 && isOverThreeDots(mouseX, mouseY)) {
            onRightClick();
            return true;
        }
        if (button == 0) {
            onLeftClick();
            return true;
        }
        if (button == 2) {
            onMiddleClick();
            return true;
        }

        return true;
    }

    public boolean isHovered(int mouseX, int mouseY) {
        return mouseX >= x && mouseX <= x + width &&
                mouseY >= y && mouseY <= y + height;
    }

    public boolean isSubPanelHovered(int mouseX, int mouseY) {
        if (expanded) {
            for (BasePanel subPanel : subPanels) {
                if (subPanel.isHovered(mouseX, mouseY)) return true;
            }
        }
        return false;
    }

    public boolean mouseReleased(int mouseX, int mouseY, int button) {
        if (expanded) {
            for (BasePanel sub : subPanels) {
                if (sub.mouseReleased(mouseX, mouseY, button)) return true;
            }
        }
        return false;
    }

    public void mouseDragged(int mouseX, int mouseY, int button) {
        if (expanded) {
            for (BasePanel sub : subPanels) {
                sub.mouseDragged(mouseX, mouseY, button);
            }
        }
    }

    public void keyPressed(int keyCode) {
        if (expanded) {
            for (BasePanel sub : subPanels) {
                sub.keyPressed(keyCode);
            }
        }
    }
}
