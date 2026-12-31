package me.unknownskittle.saturnic.impl.gui.component.panel.settings;

import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.impl.gui.Theme;
import me.unknownskittle.saturnic.impl.gui.base.BasePanel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.awt.*;

import static me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;

public class BoolSettingPanel extends BasePanel {

    public static final int HEIGHT = Theme.ROW_HEIGHT;
    private final BoolSetting setting;

    public BoolSettingPanel(BoolSetting setting) {
        this.setting = setting;
        this.height = HEIGHT;
    }

    @Override
    public void render(GuiGraphics context, Font font, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY);
        drawRowBackground(context, mouseX, mouseY, false);
        drawRowText(context, getName(), hovered);

        // toggle indicator
        int boxW = 24;
        int boxH = 12;
        int bx = x + width - Theme.ROW_PADDING_X - boxW;
        int by = y + (height - boxH) / 2;
        Color track = setting.get() ? Theme.accent() : new Color(70, 70, 70, 220);
        context.fill(bx, by, bx + boxW, by + boxH, toRGBA(track));
        // knob
        int knobW = 8;
        int knobX = setting.get() ? (bx + boxW - knobW - 2) : (bx + 2);
        context.fill(knobX, by + 2, knobX + knobW, by + boxH - 2, toRGBA(Theme.text()));
    }

    @Override
    protected String getName() {
        return setting.getName();
    }

    @Override
    protected boolean isEnabled() {
        return setting.get();
    }

    @Override
    protected Color getTextColor() {
        return setting.get() ? Theme.text() : Theme.textSecondary();
    }

    @Override
    public void onLeftClick() {
        setting.toggle();
    }
}
