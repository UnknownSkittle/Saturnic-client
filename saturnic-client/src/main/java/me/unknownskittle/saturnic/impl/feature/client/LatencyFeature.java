package me.unknownskittle.saturnic.impl.feature.client;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.contract.feature.LatencyFeatureConfig;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;

@RegisterFeature
public class LatencyFeature extends Feature implements LatencyFeatureConfig {

    public final EnumSetting<Mode> mode = addSetting(new EnumSetting<>("Mode", Mode.NEW));
    public final IntSetting smoothingStrength = addSetting(new IntSetting("Smooth", 10, 1, 50));
    public final IntSetting unstableConnectionTimeout = addSetting(new IntSetting("Unstable", 3, 1, 60));
    public final IntSetting keepAliveInterval = addSetting(new IntSetting("Interval", 900, 250, 2500));

    public LatencyFeature() {
        super("Latency", "Defines how ping should be calculated.", FeatureCategory.of("Client"), "ping", "SERVICE", "managr", "png");
        setForced(true);
        setEnabled(true);

        smoothingStrength.setShowCondition(() -> mode.get() == Mode.OLD);
        unstableConnectionTimeout.setShowCondition(() -> mode.get() != Mode.OFF);
        keepAliveInterval.setShowCondition(() -> mode.get() == Mode.OLD);
    }

    @Override
    public Mode getMode() {
        return mode.get();
    }

    @Override
    public int getSmoothingStrength() {
        return smoothingStrength.get();
    }

    @Override
    public int getUnstableTimeout() {
        return unstableConnectionTimeout.get();
    }

    @Override
    public int getKeepAliveInterval() {
        return keepAliveInterval.get();
    }
}
