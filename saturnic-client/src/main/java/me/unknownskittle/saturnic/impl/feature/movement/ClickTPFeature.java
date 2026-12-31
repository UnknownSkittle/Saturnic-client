package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.KeyBindSetting;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import static me.unknownskittle.saturnic.api.SaturnicApi.KEYBIND_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class ClickTPFeature extends Feature {
    public final KeyBindSetting useKey = addSetting(new KeyBindSetting("Use", KeyBindSetting.KEY_NONE));
    public final DoubleSetting range = addSetting(new DoubleSetting("Range", 64, 8, 256));

    public ClickTPFeature() {
        super("ClickTP", "Teleports to the block you are looking at when the key is pressed.", FeatureCategory.of("Movement"), "clickteleport");
    }

    @SubscribeEvent
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null || !KEYBIND_SERVICE.isPressedToggle(useKey)) {
            return;
        }
        if (!(MC.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }

        double x = hit.getBlockPos().getX() + 0.5;
        double y = hit.getBlockPos().getY() + 1.0;
        double z = hit.getBlockPos().getZ() + 0.5;
        if (MC.player.distanceToSqr(x, y, z) > range.get() * range.get()) {
            return;
        }

        MC.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, false));
        MC.player.setPos(x, y, z);
        MC.player.fallDistance = 0;
    }
}
