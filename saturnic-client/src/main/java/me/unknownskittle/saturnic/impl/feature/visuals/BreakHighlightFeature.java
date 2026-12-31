package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.core.breakprediction.PlayerBreakState;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;

import static me.unknownskittle.saturnic.api.SaturnicApi.BREAKPREDICT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class BreakHighlightFeature extends Feature {

    public final BoolSetting fill = addSetting(new BoolSetting("Fill", true));

    public BreakHighlightFeature() {
        super("BreakHighlight", "Highlights block being broken.", FeatureCategory.of("Render"));
    }

    @SubscribeEvent
    public void onRender3DEvent(Render3DEvent event) {
        if (MC.level == null || MC.player == null || BREAKPREDICT_SERVICE == null)
            return;

        for (PlayerBreakState state : BREAKPREDICT_SERVICE.all()) {
            state.render(event, fill.get());
        }
    }
}
