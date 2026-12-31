package me.unknownskittle.saturnic.impl.feature.miscellaneous;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PostTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.mixin.DuckOptions;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import net.minecraft.world.entity.player.PlayerModelPart;

import java.util.EnumSet;
import java.util.Random;
import java.util.Set;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class SkinBlinkFeature extends Feature {

    public enum Limb {
        HEAD(PlayerModelPart.CAPE, PlayerModelPart.HAT),
        BODY(PlayerModelPart.JACKET),
        ARMS(PlayerModelPart.LEFT_SLEEVE, PlayerModelPart.RIGHT_SLEEVE),
        LEGS(PlayerModelPart.LEFT_PANTS_LEG, PlayerModelPart.RIGHT_PANTS_LEG);

        private final PlayerModelPart[] parts;

        Limb(PlayerModelPart... parts) {
            this.parts = parts;
        }

        public PlayerModelPart[] getParts() {
            return parts;
        }
    }

    public final BoolSetting head = addSetting(new BoolSetting("Head", true));
    public final BoolSetting body = addSetting(new BoolSetting("Body", false));
    public final BoolSetting arms = addSetting(new BoolSetting("Arms", false));
    public final BoolSetting legs = addSetting(new BoolSetting("Legs", false));
    public final DoubleSetting speed = addSetting(new DoubleSetting("Speed", 1.0, 0.1, 20.0));
    public final BoolSetting random = addSetting(new BoolSetting("Random", false));

    private Set<PlayerModelPart> enabledPlayerModelParts;
    private long lastBlinkTime = 0;
    private final Random randomizer = new Random();

    public SkinBlinkFeature() {
        super("SkinBlink", "Blinks player model layer parts.", FeatureCategory.of("Miscellaneous"), "skinblink");
    }

    @Override
    public void onEnable() {
        if (MC.options == null) return;

        enabledPlayerModelParts = ((DuckOptions) MC.options).getPlayerModelParts();
    }

    @Override
    public void onDisable() {
        if (MC.options == null || enabledPlayerModelParts == null) return;

        for (PlayerModelPart part : PlayerModelPart.values()) {
            boolean shouldEnable = enabledPlayerModelParts.contains(part);
            MC.options.setModelPart(part, shouldEnable);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    private void onTick(PostTickEvent event) {
        if (MC.options == null) return;

        long now = System.currentTimeMillis();
        if (now - lastBlinkTime < speed.get() * 50) return;
        lastBlinkTime = now;

        Set<PlayerModelPart> currentParts = ((DuckOptions) MC.options).getPlayerModelParts();
        Set<Limb> limbsToToggle = EnumSet.noneOf(Limb.class);

        if (head.get()) limbsToToggle.add(Limb.HEAD);
        if (body.get()) limbsToToggle.add(Limb.BODY);
        if (arms.get()) limbsToToggle.add(Limb.ARMS);
        if (legs.get()) limbsToToggle.add(Limb.LEGS);

        for (Limb limb : limbsToToggle) {
            for (PlayerModelPart part : limb.getParts()) {
                boolean isEnabled = currentParts.contains(part);
                boolean newValue = random.get() ? randomizer.nextBoolean() : !isEnabled;
                MC.options.setModelPart(part, newValue);
            }
        }
    }
}
