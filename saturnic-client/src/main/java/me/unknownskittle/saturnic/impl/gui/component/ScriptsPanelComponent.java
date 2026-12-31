package me.unknownskittle.saturnic.impl.gui.component;

import me.unknownskittle.saturnic.api.util.render.ScissorUtil;
import me.unknownskittle.saturnic.impl.feature.client.ColorFeature;
import me.unknownskittle.saturnic.impl.gui.base.PanelRenderer;
import me.unknownskittle.saturnic.impl.gui.widget.ButtonWidget;
import me.unknownskittle.saturnic.impl.script.LuaScript;
import me.unknownskittle.saturnic.impl.script.LuaScriptManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public class ScriptsPanelComponent {
    private final PanelRenderer panelRenderer = new PanelRenderer();
    private final String name;
    private int x, y, width, height;
    private boolean dragging = false;
    private int dragOffsetX, dragOffsetY;
    private double scrollOffset = 0;
    private double targetScrollOffset = 0;
    private final int headerHeight = 20;
    private final int footerHeight = 24;

    private final ButtonWidget reloadBtn;
    private final ButtonWidget openBtn;

    public ScriptsPanelComponent(String name, int x, int y, int width, int height) {
        this.name = name; this.x = x; this.y = y; this.width = width; this.height = height;
        this.reloadBtn = new ButtonWidget("Reload", x + 4, y + height - 20, 60, 16, true, () -> LuaScriptManager.get().reloadAll());
        this.openBtn = new ButtonWidget("Open Folder", x + 68, y + height - 20, 80, 16, true, () -> LuaScriptManager.get().openFolder());
    }

    public void render(GuiGraphics context, Font textRenderer, int mouseX, int mouseY) {
        panelRenderer.renderPanel(context, x, y, width, height, headerHeight);
        panelRenderer.renderHeaderText(context, textRenderer, name, x, y, headerHeight, 4);

        List<LuaScript> scripts = LuaScriptManager.get().getScripts();
        int contentY = y + headerHeight + 4;
        int lineHeight = FONT_SERVICE.getHeight() + 6;
        int contentHeight = height - headerHeight - footerHeight - 8;
        int maxVisible = Math.max(1, contentHeight / lineHeight);

        scrollOffset += (targetScrollOffset - scrollOffset) * 0.3;
        double maxScroll = Math.max(0, scripts.size() - maxVisible);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));

        int start = (int) Math.floor(scrollOffset);
        double partialOffset = scrollOffset - start;

        ScissorUtil.enable(context, x, contentY, x + width, contentY + contentHeight);
        int drawY = contentY - (int) (partialOffset * lineHeight);
        for (int i = start; i < Math.min(scripts.size(), start + maxVisible + 1); i++) {
            LuaScript s = scripts.get(i);
            boolean hovered = mouseX >= x + 2 && mouseX <= x + width - 4 && mouseY >= drawY && mouseY <= drawY + lineHeight - 1;
            if (hovered) context.fill(x + 2, drawY - 1, x + width - 2, drawY + lineHeight - 2, 0x22FFFFFF);

            // toggle box
            int boxX = x + 6;
            int boxY = drawY + 1;
            int boxS = 8;
            int border = s.isEnabled() ? FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class).getStyledGlobalColor().getRGB() : 0xFF777777;
            context.fill(boxX, boxY, boxX + boxS, boxY + boxS, 0xFF101010);
            // border
            context.fill(boxX, boxY, boxX + boxS, boxY + 1, border);
            context.fill(boxX, boxY + boxS - 1, boxX + boxS, boxY + boxS, border);
            context.fill(boxX, boxY, boxX + 1, boxY + boxS, border);
            context.fill(boxX + boxS - 1, boxY, boxX + boxS, boxY + boxS, border);
            if (s.isEnabled()) context.fill(boxX + 2, boxY + 2, boxX + boxS - 2, boxY + boxS - 2, border);

            String label = s.getName();
            if (s.getLastError() != null && !s.getLastError().isEmpty() && !s.isEnabled()) label = label + " §c[err]";
            FONT_SERVICE.drawText(context, label, boxX + boxS + 6, drawY, s.isEnabled() ? 0xFFFFFFFF : 0xFFBBBBBB, true);
            drawY += lineHeight;
        }
        ScissorUtil.disable(context);

        // scrollbar
        if (scripts.size() > maxVisible) {
            int barX = x + width - 3;
            int barY = contentY;
            int barHeight = contentHeight;
            context.fill(barX, barY, barX + 1, barY + barHeight, FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class).getStyledSecondColor().getRGB());
            float ratio = (float) maxVisible / scripts.size();
            int whiteHeight = Math.max((int)(barHeight * ratio), 2);
            double denom = Math.max(1, scripts.size() - maxVisible);
            int whiteY = barY + (int)(scrollOffset / denom * (barHeight - whiteHeight));
            context.fill(barX, whiteY, barX + 1, whiteY + whiteHeight, FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class).getStyledGlobalColor().getRGB());
        }

        // footer buttons
        reloadBtn.setPosition(x + 4, y + height - 20);
        openBtn.setPosition(x + 68, y + height - 20);
        reloadBtn.render(context, textRenderer, mouseX, mouseY);
        openBtn.render(context, textRenderer, mouseX, mouseY);

        // hint
        String hint = LuaScriptManager.get().getScriptsDir().toAbsolutePath().toString();
        // don't draw long path; draw count
        String info = scripts.size() + " scripts";
        FONT_SERVICE.drawText(context, info, x + width - 4 - FONT_SERVICE.getWidth(info), y + height - 16, 0xFFAAAAAA, true);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (reloadBtn.mouseClicked((int) mouseX, (int) mouseY, button)) return true;
        if (openBtn.mouseClicked((int) mouseX, (int) mouseY, button)) return true;

        if (button == 0 && isHeaderHovered(mouseX, mouseY)) {
            dragging = true;
            dragOffsetX = (int) (mouseX - x);
            dragOffsetY = (int) (mouseY - y);
            return true;
        }

        if (button == 0 && isInside(mouseX, mouseY)) {
            List<LuaScript> scripts = LuaScriptManager.get().getScripts();
            int contentY = y + headerHeight + 4;
            int lineHeight = FONT_SERVICE.getHeight() + 6;
            int contentHeight = height - headerHeight - footerHeight - 8;
            int maxVisible = Math.max(1, contentHeight / lineHeight);
            int start = (int) Math.floor(scrollOffset);
            double partialOffset = scrollOffset - start;
            int drawY = contentY - (int) (partialOffset * lineHeight);
            for (int i = start; i < Math.min(scripts.size(), start + maxVisible + 1); i++) {
                if (mouseY >= drawY && mouseY <= drawY + lineHeight - 1 && mouseX >= x + 2 && mouseX <= x + width - 4) {
                    LuaScriptManager.get().toggle(scripts.get(i));
                    return true;
                }
                drawY += lineHeight;
            }
        }
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (dragging) {
            x = (int) (mouseX - dragOffsetX);
            y = (int) (mouseY - dragOffsetY);
            return true;
        }
        return false;
    }

    public void mouseReleased(double mouseX, double mouseY, int button) { dragging = false; }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollDelta) {
        int contentY = y + headerHeight + 4;
        int contentHeight = height - headerHeight - footerHeight - 8;
        if (mouseX >= x && mouseX <= x + width && mouseY >= contentY && mouseY <= contentY + contentHeight) {
            int lineHeight = FONT_SERVICE.getHeight() + 6;
            int maxVisible = Math.max(1, contentHeight / lineHeight);
            double maxScroll = Math.max(0, LuaScriptManager.get().getScripts().size() - maxVisible);
            targetScrollOffset -= scrollDelta * 1.5;
            targetScrollOffset = Math.max(0, Math.min(targetScrollOffset, maxScroll));
            return true;
        }
        return false;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) { return false; }
    public boolean charTyped(char chr, int modifiers) { return false; }

    protected boolean isHeaderHovered(double mouseX, double mouseY) {
        return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + headerHeight;
    }

    public boolean isInside(double mouseX, double mouseY) {
        return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
    }

    public int getX() { return x; }
    public int getY() { return y; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public void setX(int x) { this.x = x; }
    public void setY(int y) { this.y = y; }
}
