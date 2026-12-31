package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.Saturnic;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
// removed - use MC.level instead
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

@RegisterFeature
public class PointOfNoReturnFeature extends Feature {

    public final IntSetting elytraDurability = addSetting(new IntSetting("ElytraDurability", 100, 1, 100));
    public final IntSetting rocketsInInventory = addSetting(new IntSetting("RocketsInInventory", 0, 0, 64));
    public final IntSetting rocketsPerMinute = addSetting(new IntSetting("RocketsPerMinute", 10, 1, 60));
    public final DoubleSetting flightSpeed = addSetting(new DoubleSetting("FlightSpeed", 25.0, 10.0, 100.0));
    public final BoolSetting warnWhenReturning = addSetting(new BoolSetting("WarnWhenReturning", true));
    public final IntSetting safeReturnRange = addSetting(new IntSetting("SafeReturnRange", 500, 100, 2000));

    private long lastWarningTime = 0;
    private double remainingRange = 0;
    private int rocketsCount = 0;

    public PointOfNoReturnFeature() {
        super("PointOfNoReturn", "Estimates remaining elytra range and warns when you can't get back.", FeatureCategory.of("Movement"), "pointofnoreturn");
    }

    @Override
    public void onEnable() {
        lastWarningTime = 0;
        remainingRange = 0;
        rocketsCount = 0;
    }

    @Override
    public void onDisable() {
        // No state to restore
    }

    @SubscribeEvent
    private void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        // Update rockets count using the service method
        rocketsCount = countRockets();

        // Calculate remaining range
        calculateRemainingRange();

        // Check if we should warn
        checkWarningCondition();
    }

    private int countRockets() {
        int count = 0;
        // Search entire inventory for firework rockets
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.getItem() == Items.FIREWORK_ROCKET) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private void calculateRemainingRange() {
        if (MC.player != null && MC.player.isFallFlying()) {
            // Player is flying with elytra
            int durabilityRemaining = 100;
            ItemStack elytra = MC.player.getItemBySlot(EquipmentSlot.CHEST);
            if (elytra.getItem() == Items.ELYTRA) {
                durabilityRemaining = elytra.getDamageValue();
            }
            
            // Rough calculation: each elytra use reduces durability
            // and rockets provide boost
            double durabilityFactor = (100 - durabilityRemaining) / 100.0;
            double rocketBoost = rocketsCount * 0.5; // approximate boost per rocket
            
            // Base range without rockets (rough estimate)
            double baseRange = 500.0 * durabilityFactor;
            double totalRange = baseRange + rocketBoost;
            
            remainingRange = Math.max(0, totalRange);
        } else {
            remainingRange = 0;
        }
    }

    private void checkWarningCondition() {
        if (remainingRange <= safeReturnRange.get() && remainingRange > 0) {
            long now = MC.level.getGameTime();
            if (now - lastWarningTime > 1000) { // Warn every second
                lastWarningTime = now;
                String warning = String.format(
                        "PointOfNoReturn: Range remaining %.0f blocks (%.1f%% durability). Rockets: %d",
                        remainingRange, (remainingRange / 500.0) * 100, rocketsCount
                );
                CHAT_SERVICE.sendPersistent("PointOfNoReturn", Component.literal(warning));
            }
        }
    }
}
