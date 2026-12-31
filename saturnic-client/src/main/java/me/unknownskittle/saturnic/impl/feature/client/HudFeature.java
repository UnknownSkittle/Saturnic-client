package me.unknownskittle.saturnic.impl.feature.client;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;

@RegisterFeature
public class HudFeature extends Feature {

    public final BoolSetting chatAnimation = addSetting(new BoolSetting("ChatAnimation", true));

    public HudFeature() {
        super("HUD", "Controls in-game HUD chat animation.", FeatureCategory.of("Client"));
    }
}