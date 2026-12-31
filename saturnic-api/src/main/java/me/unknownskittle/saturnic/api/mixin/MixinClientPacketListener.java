package me.unknownskittle.saturnic.api.mixin;

import me.unknownskittle.saturnic.api.contract.FeatureContractService;
import me.unknownskittle.saturnic.api.contract.feature.LatencyFeatureConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PingDebugMonitor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@Mixin(ClientPacketListener.class)
public abstract class MixinClientPacketListener {

    @Shadow
    private PingDebugMonitor pingDebugMonitor;

    @Inject(method = "tick", at = @At("TAIL"))
    private void tick(CallbackInfo ci) {
        LatencyFeatureConfig c = FeatureContractService.get(LatencyFeatureConfig.class);
        if (c == null || c.getMode() != LatencyFeatureConfig.Mode.NEW)
            return;

        if (!MC.getDebugOverlay().showNetworkCharts()) {
            this.pingDebugMonitor.tick();
        }
    }
}