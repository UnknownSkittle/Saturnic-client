package namidevelopment.kiriyaga.nami.impl.gui.component.panel;

import namidevelopment.kiriyaga.nami.impl.gui.Theme;
import namidevelopment.kiriyaga.nami.impl.gui.UiScale;
import namidevelopment.kiriyaga.nami.impl.gui.base.BasePanel;
import namidevelopment.kiriyaga.nami.impl.gui.component.panel.FeaturePanel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static namidevelopment.kiriyaga.api.NamiApi.FONT_SERVICE;
import static namidevelopment.kiriyaga.api.util.ColorUtils.toRGBA;

public class CategoryPanel {

    public static final int WIDTH = Theme.COLUMN_WIDTH;
    public static final int HEADER_HEIGHT = Theme.HEADER_HEIGHT;
    public static final int PANEL_SPACING = 0;
    private static final int BORDER = Theme.BORDER;

    private double scroll = 0;
    private double velocity = 0;
    private float currentHeight = HEADER_HEIGHT;
    private boolean expanded = true;
    private String filter = "";

    private final String name;
    private final List<BasePanel> panels = new ArrayList<>();

    public CategoryPanel(String name) {
        this.name = name;
    }

    public void addPanel(BasePanel panel) {
        panels.add(panel);
    }

    public List<BasePanel> getPanels() {
        return panels;
    }

    public void setFilter(String filter) {
        this.filter = filter == null ? "" : filter.toLowerCase(Locale.ROOT);
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
    }

    private boolean matchesFilter(BasePanel panel) {
        if (filter.isEmpty()) return true;
        if (panel instanceof FeaturePanel fp) {
            return fp.getFeature().getName().toLowerCase(Locale.ROOT).contains(filter);
        }
        return panel.getDisplayName().toLowerCase(Locale.ROOT).contains(filter);
    }

    private List<BasePanel> visiblePanels() {
        if (filter.isEmpty()) return panels;
        List<BasePanel> out = new ArrayList<>();
        for (BasePanel p : panels) {
            if (matchesFilter(p)) out.add(p);
        }
        return out;
    }

    private int getContentHeight(int screenHeight, int panelY) {
        int height = HEADER_HEIGHT;
        if (!expanded && filter.isEmpty())
            return height;

        List<BasePanel> visible = visiblePanels();
        for (BasePanel panel : visible)
            height += panel.getFullHeight() + PANEL_SPACING;

        int maxHeight = screenHeight - panelY;
        if (maxHeight < HEADER_HEIGHT) maxHeight = HEADER_HEIGHT;
        return Math.min(height, maxHeight);
    }

    public void render(GuiGraphics context, Font font, int x, int y, int mouseX, int mouseY) {
        List<BasePanel> visible = visiblePanels();
        boolean effectiveExpanded = expanded || !filter.isEmpty();
        int designH = UiScale.designHeight();
        int contentHeight = getContentHeight(designH, y);

        float factor = 0.35f; // stable animation without FPS dependency
        currentHeight += (contentHeight - currentHeight) * factor;
        if (!Float.isFinite(currentHeight)) currentHeight = contentHeight;
        if (Math.abs(contentHeight - currentHeight) < 0.5f) currentHeight = contentHeight;

        int realContentHeight = HEADER_HEIGHT;
        if (effectiveExpanded) {
            for (BasePanel panel : visible)
                realContentHeight += panel.getFullHeight() + PANEL_SPACING;
        }

        int visibleHeight = (int) currentHeight - HEADER_HEIGHT;
        int maxScroll = Math.max(0, realContentHeight - HEADER_HEIGHT - visibleHeight);

        scroll += velocity;
        velocity *= 0.85;
        if (Math.abs(velocity) < 0.1) velocity = 0;

        if (scroll < 0) {
            scroll = 0;
            velocity = 0;
        }
        if (scroll > maxScroll) {
            scroll = maxScroll;
            velocity = 0;
        }

        int h = Math.max(HEADER_HEIGHT, (int) currentHeight);

        // Background (behind rows)
        context.fill(x, y, x + WIDTH, y + h, toRGBA(Theme.panelBg()));

        // Header (signature accent)
        Color accent = Theme.accent();
        context.fill(x, y, x + WIDTH, y + HEADER_HEIGHT, toRGBA(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), Math.max(180, Theme.guiAlpha()))));
        // top highlight + bottom accent line for modern flat look
        context.fill(x, y, x + WIDTH, y + 1, toRGBA(Theme.brighten(accent, 25)));
        context.fill(x, y + HEADER_HEIGHT - 1, x + WIDTH, y + HEADER_HEIGHT, toRGBA(Theme.accentDark()));

        String title = name.toUpperCase(Locale.ROOT);
        int tw = FONT_SERVICE.getWidth(title);
        int tx = x + (WIDTH - tw) / 2;
        int ty = y + (HEADER_HEIGHT - FONT_SERVICE.getHeight()) / 2;
        FONT_SERVICE.drawText(context, title, tx, ty, toRGBA(Theme.text()), true);

        // Border (signature-tinted, rectangular)
        int borderColor = toRGBA(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 120));
        context.fill(x, y, x + WIDTH, y + BORDER, borderColor);
        context.fill(x, y + h - BORDER, x + WIDTH, y + h, borderColor);
        context.fill(x, y, x + BORDER, y + h, borderColor);
        context.fill(x + WIDTH - BORDER, y, x + WIDTH, y + h, borderColor);

        if (effectiveExpanded) {
            int contentX = x + BORDER;
            int contentY = y + HEADER_HEIGHT;
            int contentW = WIDTH - BORDER * 2;
            int contentH = h - HEADER_HEIGHT - BORDER;
            if (contentH > 0) {
                UiScale.enableScissor(context, contentX, contentY, contentX + contentW, contentY + contentH);
                int currentY = contentY - (int) scroll;
                for (int i = 0; i < visible.size(); i++) {
                    BasePanel panel = visible.get(i);
                    panel.setBounds(contentX, currentY, contentW, panel.height);
                    panel.render(context, font, mouseX, mouseY);
                    currentY += panel.getFullHeight() + PANEL_SPACING;
                    // separator between top-level rows only when collapsed row ended (drawn by panel for simplicity)
                }
                UiScale.disableScissor(context);
            }
        }
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount, int x, int y) {
        if (!isHovered(mouseX, mouseY, x, y)) return false;
        velocity += -amount * 18;
        return true;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int x, int y) {
        List<BasePanel> visible = visiblePanels();
        boolean effectiveExpanded = expanded || !filter.isEmpty();
        if (effectiveExpanded) {
            for (BasePanel panel : visible) {
                if (panel.mouseClicked((int) mouseX, (int) mouseY, button)) return true;
            }
        }

        if (button == 1 && isHeaderHovered(mouseX, mouseY, x, y)) {
            expanded = !expanded;
            return true;
        }

        return false;
    }

    public void mouseDragged(double mouseX, double mouseY, int button, int x, int y) {
        for (BasePanel panel : visiblePanels()) {
            panel.mouseDragged((int) mouseX, (int) mouseY, button);
        }
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button, int x, int y) {
        for (BasePanel panel : visiblePanels()) {
            if (panel.mouseReleased((int) mouseX, (int) mouseY, button)) return true;
        }
        return false;
    }

    public boolean isHovered(double mouseX, double mouseY, int x, int y) {
        return mouseX >= x && mouseX <= x + WIDTH && mouseY >= y && mouseY <= y + currentHeight;
    }

    public boolean isHeaderHovered(double mouseX, double mouseY, int x, int y) {
        return mouseX >= x && mouseX <= x + WIDTH && mouseY >= y && mouseY <= y + HEADER_HEIGHT;
    }

    public void keyPressed(int keyCode) {
        for (BasePanel panel : panels) {
            panel.keyPressed(keyCode);
        }
    }
}
