package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;
import static me.unknownskittle.saturnic.api.util.RotationUtils.alignYRot;

@RegisterFeature
public class YawFeature extends Feature {

    public final IntSetting directions = addSetting(new IntSetting("Directions", 8, 4, 16));

    public YawFeature() {
        super("Yaw", "Snap player yaw to nearest fixed angle.", FeatureCategory.of("Movement"));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        float s = 360f / directions.get();
        float targetYaw = Math.round(MC.player.getYRot() / s) * s;

        targetYaw = alignYRot(targetYaw, MC.player.getYRot());
        MC.player.setYRot(targetYaw);
    }

}