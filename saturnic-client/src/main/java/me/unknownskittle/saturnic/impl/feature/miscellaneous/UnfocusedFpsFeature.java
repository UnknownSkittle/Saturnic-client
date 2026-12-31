package me.unknownskittle.saturnic.impl.feature.miscellaneous;

import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;

@RegisterFeature
public class UnfocusedFpsFeature extends Feature {

    public final IntSetting limit = addSetting(new IntSetting("Limit", 15, 15, 30));

    public UnfocusedFpsFeature() {
        super("UnfocusedFPS", "Limits your frame generation while unfocused.", FeatureCategory.of("Miscellaneous"), "unfocusedcpu");
    }
}
