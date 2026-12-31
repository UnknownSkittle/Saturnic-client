package me.unknownskittle.saturnic.impl.feature.client;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.Timer;

@RegisterFeature
public class TrapFeature extends Feature {

    public enum Mode {TICKS, MS}

    public final EnumSetting<Mode> mode = addSetting(new EnumSetting<>("Timing", Mode.TICKS));
    public final IntSetting delayTick = addSetting(new IntSetting("DelayTick", "Delay", 0, 0, 20));
    public final DoubleSetting delayMilliseconds = addSetting(new DoubleSetting("DelayMS", "Delay", 0.00, 0.00, 3000.00));
    public final IntSetting shiftTicks = addSetting(new IntSetting("ShiftTicks", 3, 1, 30));

    public final Timer timer = new Timer();
    public int tickCD = 0;
    public boolean window = false;
    public int windowPlaced = 0;
    public TrapFeature() {
        super("Trap", "Global configurations for trap features.", FeatureCategory.of("Client"));

        setForced(true);
        setEnabled(true);

        delayMilliseconds.setShowCondition(() -> mode.get() == Mode.MS);
        delayTick.setShowCondition(() -> mode.get() == Mode.TICKS);
    }

    public void reset() {
        tickCD = 0;
        window = false;
        windowPlaced = 0;
        timer.reset();
    }
}
