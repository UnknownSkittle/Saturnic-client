package me.unknownskittle.saturnic.impl.feature.hud;

import me.unknownskittle.saturnic.api.model.feature.HudElementFeature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import net.minecraft.network.chat.Component;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
@RegisterFeature
public class WatermarkFeature extends HudElementFeature {
    public final BoolSetting plain = addSetting(new BoolSetting("Plain", false));

    public WatermarkFeature() {
        super("Watermark", "Displays client watermark.", 0, 0, 50, 9);
    }

    @Override
    public Component getDisplayText() {
        String v = "v"+VERSION;
        String watermarkStr = DISPLAY_NAME + " " + v;
        if (watermarkStr.isEmpty()) {
            return CAT_FORMAT.format("{global}NaN");
        }

        width = FONT_SERVICE.getWidth(watermarkStr);
        height = FONT_SERVICE.getHeight();

        return plain.get() ? CAT_FORMAT.format("{global}" + DISPLAY_NAME + v) : CAT_FORMAT.format("{global}" + DISPLAY_NAME + " {white}"+ v);
    }
}
