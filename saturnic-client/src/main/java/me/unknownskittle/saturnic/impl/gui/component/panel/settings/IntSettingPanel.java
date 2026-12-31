package me.unknownskittle.saturnic.impl.gui.component.panel.settings;

import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.impl.feature.client.ColorFeature;
import me.unknownskittle.saturnic.impl.gui.base.BasePanel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.awt.*;

import static me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;

public class IntSettingPanel extends NumberSettingPanel<Integer> {

    private final IntSetting setting;

    public IntSettingPanel(IntSetting setting) {
        this.setting = setting;
    }

    @Override
    protected String getSettingName() {
        return setting.getName();
    }

    @Override
    protected double getValue() {
        return setting.get();
    }

    @Override
    protected double getMin() {
        return setting.getMin();
    }

    @Override
    protected double getMax() {
        return setting.getMax();
    }

    @Override
    protected void setValueFromDouble(double value) {
        setting.set((int) Math.round(value));
    }

    @Override
    protected String formatValue(double value) {
        return String.valueOf((int) value);
    }
}