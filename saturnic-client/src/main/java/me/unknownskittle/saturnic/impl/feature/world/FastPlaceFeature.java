package me.unknownskittle.saturnic.impl.feature.world;

import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.WhitelistSetting;

@RegisterFeature
public class FastPlaceFeature extends Feature {

    public final IntSetting delay = addSetting(new IntSetting("Delay", 1, 0, 5));
    public final IntSetting startDelay = addSetting(new IntSetting("StartDelay", 10, 0, 50));
    public final WhitelistSetting whitelist = addSetting(new WhitelistSetting("WhiteList", false, WhitelistSetting.Type.ANY));
    public final WhitelistSetting blacklist = addSetting(new WhitelistSetting("BlackList", false, WhitelistSetting.Type.ANY));

    public FastPlaceFeature() {
        super("FastPlace", "Decreases cooldown between any type of use.", FeatureCategory.of("World"), "fastplace");
    }
}
