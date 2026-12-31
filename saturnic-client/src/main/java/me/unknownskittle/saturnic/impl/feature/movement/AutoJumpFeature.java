package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.mixin.DuckKeyMapping;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.INPUT_SERVICE;

@RegisterFeature
public class AutoJumpFeature extends Feature {

    public final BoolSetting setbackStop = addSetting(new BoolSetting("SetbackStop", true));

    public AutoJumpFeature() {
        super("AutoJump", "Automatically makes you jump.", FeatureCategory.of("Movement"));
    }

    @Override
    public void onDisable() {
        if (MC.player == null || MC.level == null)
            return;

        INPUT_SERVICE.getClientHandler().clearOverride(this.name);
        INPUT_SERVICE.getInputCache().setJump(false);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null)
            return;

        if (setbackStop.get() && !SERVER_SERVICE.hasElapsedSinceSetback(5000))
            return;

        INPUT_SERVICE.getClientHandler().overrideEverything(this.name, false, false, false, false, true, false);
        INPUT_SERVICE.getInputCache().setJump(true);
    }
}
