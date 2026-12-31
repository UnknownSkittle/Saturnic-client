package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import net.minecraft.world.phys.Vec3;

import static me.unknownskittle.saturnic.api.SaturnicApi.INPUT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class FastFallFeature extends Feature {

    public final DoubleSetting speed = addSetting(new DoubleSetting("Speed", 1.00, 0.10, 5.00));

    public FastFallFeature() {
        super("FastFall", "Fall from blocks faster.", FeatureCategory.of("Movement"), "fastfall");
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    private void onTick(PreTickEvent ev) {
        if (MC.level == null || MC.player == null) return;

        if (!INPUT_SERVICE.getInputCache().hasAnyInput() || INPUT_SERVICE.getInputCache().jump() || MC.player.isInPowderSnow || MC.player.isUnderWater() || MC.player.isInLava() || MC.player.isInWater() || MC.player.isFallFlying() || MC.player.isNoGravity())
            return;

        if (MC.player.onGround()) {
            Vec3 prev = MC.player.getDeltaMovement();
            MC.player.setDeltaMovement(prev.x, -speed.get(), prev.z);
        }
    }
}
