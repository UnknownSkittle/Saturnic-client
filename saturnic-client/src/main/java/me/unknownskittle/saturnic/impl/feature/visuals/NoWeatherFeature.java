package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import net.minecraft.client.CameraType;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class NoWeatherFeature extends Feature {
    public NoWeatherFeature() {
        super("NoWeather", "Disables rendering of weather.", FeatureCategory.of("Render"), "noweather", "nowether", "nowather");
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    private void onUpdate (PreTickEvent ev){
        if (MC == null || MC.level == null || MC.player == null)
            return;
        this.clearDisplayInfo();

        String weather;

        if (MC.level.isRaining()) {
            if (MC.level.isThundering()) {
                weather = "thunder";
            } else {
                weather = "rain";
            }
        } else {
            weather = "clear";
        }

        this.addDisplayInfo(weather);
    }
}
