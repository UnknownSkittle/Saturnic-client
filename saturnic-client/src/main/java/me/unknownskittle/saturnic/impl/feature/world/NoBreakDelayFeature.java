package me.unknownskittle.saturnic.impl.feature.world;

import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;

@RegisterFeature
public class NoBreakDelayFeature extends Feature {

    public NoBreakDelayFeature() {
        super("NoBreakDelay", "Removes vanilla break delay which increases break speed.", FeatureCategory.of("World"), "nobreakdelay");
    }
}
