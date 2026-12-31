package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.WorldTimeUpdateEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class ClientTimeFeature extends Feature {
    public final IntSetting value = addSetting(new IntSetting("Time", 25000, 0, 25000));

    public ClientTimeFeature() {
        super("ClientTime", "Sets game time client side.", FeatureCategory.of("Render"));
    }

    @SubscribeEvent
    private void onPacketReceiveEvent(WorldTimeUpdateEvent event) {
        event.cancel();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    private void onPreTickEvent(PreTickEvent event) {
        if (MC.level == null || MC.player == null)
            return;

        MC.level.getLevelData().setDayTime((long)value.get());
    }
}