package me.unknownskittle.saturnic.impl.feature.client;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;

import java.util.ArrayDeque;
import java.util.Deque;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class LagSavantFeature extends Feature {

    public final IntSetting sampleWindow = addSetting(new IntSetting("SampleWindow", 20, 5, 100));
    public final IntSetting stableJitterMs = addSetting(new IntSetting("StableJitterMs", 35, 5, 200));
    public final IntSetting riskyJitterMs = addSetting(new IntSetting("RiskyJitterMs", 90, 10, 500));
    public final BoolSetting showAdvice = addSetting(new BoolSetting("ShowAdvice", true));

    private final Deque<Long> arrivals = new ArrayDeque<>();
    private long lastArrivalNs = 0;
    private double avgMs = 50.0;
    private double jitterMs = 0.0;
    private double bestOffsetMs = 0.0;

    public LagSavantFeature() {
        super("LagSavant", "Watches server tick timing rhythm and estimates safer action windows (heuristic).", FeatureCategory.of("Client"), "lagsavant", "ticktiming");
    }

    @Override
    protected void onEnable() {
        arrivals.clear();
        lastArrivalNs = 0;
        avgMs = 50.0;
        jitterMs = 0.0;
        bestOffsetMs = 0.0;
    }

    @Override
    protected void onDisable() {
        arrivals.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onPacket(PacketReceiveEvent event) {
        if (event == null) return;
        if (!(event.getPacket() instanceof ClientboundSetTimePacket)) return;
        long now = System.nanoTime();
        if (lastArrivalNs != 0) {
            long deltaMs = (now - lastArrivalNs) / 1_000_000L;
            // Ignore wild outliers (teleport/time jumps)
            if (deltaMs > 5 && deltaMs < 5000) {
                arrivals.addLast(deltaMs);
                while (arrivals.size() > sampleWindow.get()) arrivals.removeFirst();
                recompute();
            }
        }
        lastArrivalNs = now;
    }

    @SubscribeEvent
    public void onTick(PreTickEvent event) {
        this.clearDisplayInfo();
        String state;
        if (arrivals.size() < 3) {
            state = "WARMUP";
        } else if (jitterMs <= stableJitterMs.get()) {
            state = "SAFE";
        } else if (jitterMs <= riskyJitterMs.get()) {
            state = "RISKY";
        } else {
            state = "BAD";
        }
        this.addDisplayInfo(state);
        this.addDisplayInfo(String.format("avg %.0fms", avgMs));
        this.addDisplayInfo(String.format("jitter %.0fms", jitterMs));
        if (showAdvice.get() && arrivals.size() >= 3) {
            this.addDisplayInfo(String.format("offset ~%.0fms", bestOffsetMs));
        }
    }

    private void recompute() {
        if (arrivals.isEmpty()) return;
        double sum = 0;
        for (long v : arrivals) sum += v;
        avgMs = sum / arrivals.size();

        double var = 0;
        for (long v : arrivals) {
            double d = v - avgMs;
            var += d * d;
        }
        var /= arrivals.size();
        jitterMs = Math.sqrt(var);

        // Heuristic: when ticks are stable, act shortly after expected tick boundary;
        // when unstable, bias later to avoid catching a late/early server-side tick edge.
        double base = avgMs * 0.30;
        double penalty = Math.min(avgMs * 0.40, jitterMs * 0.50);
        bestOffsetMs = Math.max(0, Math.min(avgMs - 5, base + penalty));
    }
}
