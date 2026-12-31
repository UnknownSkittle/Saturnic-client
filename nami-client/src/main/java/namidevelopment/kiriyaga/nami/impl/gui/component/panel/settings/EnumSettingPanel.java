package namidevelopment.kiriyaga.nami.impl.gui.component.panel.settings;

import namidevelopment.kiriyaga.api.model.setting.EnumSetting;
import namidevelopment.kiriyaga.nami.impl.gui.Theme;
import namidevelopment.kiriyaga.nami.impl.gui.base.BasePanel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.awt.*;

import static namidevelopment.kiriyaga.api.NamiApi.FONT_SERVICE;
import static namidevelopment.kiriyaga.api.util.ColorUtils.toRGBA;

public class EnumSettingPanel extends BasePanel {

    public static final int HEIGHT = Theme.ROW_HEIGHT;
    private static final int PADDING = Theme.ROW_PADDING_X;
    private final EnumSetting<?> setting;

    public EnumSettingPanel(EnumSetting<?> setting) {
        this.setting = setting;
        this.height = HEIGHT;
    }

    @Override
    public void render(GuiGraphics context, Font font, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY);
        drawRowBackground(context, mouseX, mouseY, false);

        drawRowText(context, getName(), hovered);
        String valueStr = setting.get().toString();
        int valueX = x + width - PADDING - FONT_SERVICE.getWidth(valueStr);
        FONT_SERVICE.drawText(context, valueStr, valueX, getTextY(), toRGBA(Theme.textSecondary()), true);
    }

    @Override
    public void onLeftClick() {
        setting.cycle(false);
    }

    @Override
    public void onRightClick() {
        setting.cycle(true);
    }

    @Override
    protected String getName() {
        return setting.getName();
    }

    @Override
    protected boolean isEnabled() {
        return true;
    }

    @Override
    protected Color getTextColor() {
        return Theme.text();
    }
}
