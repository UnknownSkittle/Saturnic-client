package namidevelopment.kiriyaga.nami.impl.gui.component.panel.settings;

import namidevelopment.kiriyaga.api.model.setting.WhitelistSetting;
import namidevelopment.kiriyaga.nami.impl.gui.Theme;
import namidevelopment.kiriyaga.nami.impl.gui.base.BasePanel;
import namidevelopment.kiriyaga.nami.impl.gui.screen.WhitelistScreen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import static namidevelopment.kiriyaga.api.NamiApi.*;
import static namidevelopment.kiriyaga.api.util.ColorUtils.toRGBA;

public class WhitelistSettingPanel extends BasePanel {

    public static final int HEIGHT = Theme.ROW_HEIGHT;
    private static final int PADDING = Theme.ROW_PADDING_X;

    private final WhitelistSetting setting;

    public WhitelistSettingPanel(WhitelistSetting setting) {
        this.setting = setting;
        this.height = HEIGHT;
    }

    @Override
    public void render(GuiGraphics context, Font font, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY);
        drawRowBackground(context, mouseX, mouseY, false);

        FONT_SERVICE.drawText(context, setting.getName(), x + PADDING, getTextY(), toRGBA(Theme.text()), true);

        String hint = setting.get() ? "ON" : "OFF";
        Color hintColor = setting.get() ? Theme.accent() : Theme.textSecondary();
        int hx = x + width - PADDING - FONT_SERVICE.getWidth(hint);
        FONT_SERVICE.drawText(context, hint, hx, getTextY(), toRGBA(hintColor), true);
    }

    @Override
    public void onLeftClick() {
        setting.toggle();
    }

    @Override
    public void onRightClick() {
        List<String> allIds = new ArrayList<>();

        BuiltInRegistries.ITEM.keySet().forEach(id -> allIds.add(id.toString()));
        BuiltInRegistries.BLOCK.keySet().forEach(id -> allIds.add(id.toString()));
        BuiltInRegistries.ENTITY_TYPE.keySet().forEach(id -> allIds.add(id.toString()));
        BuiltInRegistries.SOUND_EVENT.keySet().forEach(id -> allIds.add(id.toString()));
        BuiltInRegistries.PARTICLE_TYPE.keySet().forEach(id -> allIds.add(id.toString()));

        MC.setScreen(new WhitelistScreen(setting, allIds));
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
}
