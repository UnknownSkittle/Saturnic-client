package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.LedgeClipEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.impl.feature.movement.component.SafeWalkComponent;
import me.unknownskittle.saturnic.mixin.DuckKeyMapping;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.awt.*;
import java.util.HashMap;
import java.util.Map;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class SneakFeature extends Feature {

    private final SafeWalkComponent safeWalk = new SafeWalkComponent();

    public SneakFeature() {
        super("Sneak", "Automatically makes you sneak.", FeatureCategory.of("Movement"));
        safeWalk.register(this);
    }

    @Override
    public void onDisable() {
        safeWalk.onDisable();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPreTickEvent(PreTickEvent event) {
        safeWalk.onTick();

        clearDisplayInfo();
        addDisplayInfo(safeWalk.mode.get().toString());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onLedgeClip(LedgeClipEvent event) {
        safeWalk.onLedgeClip(event);
    }
}
