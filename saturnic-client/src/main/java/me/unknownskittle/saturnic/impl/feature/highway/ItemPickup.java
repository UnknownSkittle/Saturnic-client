package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.WhitelistSetting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class ItemPickup extends Feature {

    private enum State {
        IDLE,
        APPROACHING,
        DISCARDING
    }

    public final DoubleSetting pickupRange = addSetting(new DoubleSetting("PickupRange", 6.0, 1.0, 16.0));
    public final BoolSetting approachWanted = addSetting(new BoolSetting("ApproachWanted", true));
    public final DoubleSetting approachSpeedRange = addSetting(new DoubleSetting("ApproachRange", 4.0, 0.5, 8.0));
    public final BoolSetting onlyWhenSafe = addSetting(new BoolSetting("OnlyWhenSafe", true));
    public final WhitelistSetting wantedItems = addSetting(new WhitelistSetting("WantedItems", false, WhitelistSetting.Type.ITEM));
    public final BoolSetting pickupAllWhenWantedOff = addSetting(new BoolSetting("PickupAllWhenOff", true));
    public final BoolSetting discardJunk = addSetting(new BoolSetting("DiscardJunk", false));
    public final WhitelistSetting junkItems = addSetting(new WhitelistSetting("JunkItems", false, WhitelistSetting.Type.ITEM));
    public final IntSetting discardIntervalTicks = addSetting(new IntSetting("DiscardInterval", 10, 1, 100));
    public final IntSetting maxDiscardsPerTick = addSetting(new IntSetting("MaxDiscards", 1, 1, 5));

    private State state = State.IDLE;
    private int discardCooldown = 0;
    private boolean ownsInput = false;

    public ItemPickup() {
        super("ItemPickup", "Approaches wanted dropped items and discards configured junk.", FeatureCategory.of("Highway"), "itempickup", "highwaypickup");
        approachSpeedRange.setShowCondition(approachWanted::get);
        pickupAllWhenWantedOff.setShowCondition(wantedItems::get);
        discardIntervalTicks.setShowCondition(discardJunk::get);
        maxDiscardsPerTick.setShowCondition(discardJunk::get);
    }

    @Override
    protected void onEnable() {
        state = State.IDLE;
        discardCooldown = 0;
        ownsInput = false;
    }

    @Override
    protected void onDisable() {
        releaseInput();
        state = State.IDLE;
        discardCooldown = 0;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) {
            releaseInput();
            return;
        }

        if (discardCooldown > 0) discardCooldown--;

        // 1) Discard junk (inventory cleanup) - no movement control needed.
        if (discardJunk.get() && discardCooldown <= 0) {
            int discarded = discardJunkItems();
            if (discarded > 0) {
                discardCooldown = discardIntervalTicks.get();
                state = State.DISCARDING;
                this.clearDisplayInfo();
                this.addDisplayInfo("DISCARD " + discarded);
                // don't return; we can also approach after
            }
        }

        // 2) Approach wanted items
        if (approachWanted.get()) {
            ItemEntity target = findWantedItem();
            if (target != null) {
                if (onlyWhenSafe.get() && !isSafeToApproach()) {
                    releaseInput();
                    state = State.IDLE;
                    this.clearDisplayInfo();
                    this.addDisplayInfo("WAIT");
                    return;
                }
                approach(target);
                state = State.APPROACHING;
                this.clearDisplayInfo();
                this.addDisplayInfo("APPROACH");
                return;
            }
        }

        releaseInput();
        if (state != State.DISCARDING) {
            state = State.IDLE;
            this.clearDisplayInfo();
            this.addDisplayInfo("IDLE");
        }
    }

    private ItemEntity findWantedItem() {
        List<ItemEntity> items = MC.level.getEntitiesOfClass(ItemEntity.class, MC.player.getBoundingBox().inflate(pickupRange.get()), e -> e != null && e.isAlive());
        return items.stream()
                .filter(this::isWanted)
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(MC.player)))
                .orElse(null);
    }

    private boolean isWanted(ItemEntity entity) {
        ItemStack stack = entity.getItem();
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) return false;

        if (wantedItems.get()) {
            return wantedItems.contains(id.toString());
        }
        // Whitelist disabled: either pick up all or none depending on helper setting.
        return pickupAllWhenWantedOff.get();
    }

    private boolean isJunk(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) return false;
        return junkItems.get() && junkItems.contains(id.toString());
    }

    private int discardJunkItems() {
        int discarded = 0;
        // Player container slots: 9..35 main inv, 36..44 hotbar. Avoid armor/crafting.
        for (int slot = 9; slot <= 44 && discarded < maxDiscardsPerTick.get(); slot++) {
            ItemStack stack = MC.player.containerMenu.getSlot(slot).getItem();
            if (stack.isEmpty()) continue;
            if (!isJunk(stack)) continue;
            boolean ok = INVENTORY_SERVICE.getClickHandler().throwSlot(slot);
            if (ok) discarded++;
        }
        return discarded;
    }

    private void approach(ItemEntity target) {
        HighwayService hwy = HighwayService.get();
        // If highway service exists, only claim if free or ours.
        if (hwy != null && hwy.isEnabled()) {
            boolean can = hwy.claimControl(HighwayService.ControlType.INPUT, this.getName(), 20) || hwy.isController(HighwayService.ControlType.INPUT, this.getName());
            if (!can) return;
        }

        Vec3 player = MC.player.position();
        Vec3 itemPos = target.position();
        double dx = itemPos.x - player.x;
        double dz = itemPos.z - player.z;
        double dist = Math.hypot(dx, dz);
        if (dist < 0.5) {
            releaseInput();
            return;
        }

        float targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0f);
        float yawDiff = wrapDegrees(targetYaw - MC.player.getYRot());

        // Simple steering: turn by rotating player view? No, don't force rotation here.
        // Instead use forward/back/left/right relative to current yaw.
        boolean forward = Math.abs(yawDiff) < 60;
        boolean back = Math.abs(yawDiff) > 120;
        boolean left = yawDiff < -20 && yawDiff > -160;
        boolean right = yawDiff > 20 && yawDiff < 160;

        if (!forward && !back && !left && !right) forward = true;

        INPUT_SERVICE.getClientHandler().overrideMovement(this.getName(), forward, back, left, right);
        ownsInput = true;
    }

    private boolean isSafeToApproach() {
        // Don't fight obstacle/stuck safety pauses: if ObstacleAssist is active and holding, skip.
        HighwayService hwy = HighwayService.get();
        if (hwy == null) return true;
        String inputOwner = hwy.getController(HighwayService.ControlType.INPUT);
        if (inputOwner == null || inputOwner.isEmpty()) return true;
        // Allow if we already own it.
        return inputOwner.equals(this.getName());
    }

    private void releaseInput() {
        if (!ownsInput) return;
        try {
            INPUT_SERVICE.getClientHandler().clearOverride(this.getName());
        } catch (Exception ignored) {
        }
        HighwayService hwy = HighwayService.get();
        if (hwy != null) {
            hwy.releaseControl(HighwayService.ControlType.INPUT, this.getName());
        }
        ownsInput = false;
    }

    private static float wrapDegrees(float deg) {
        deg = deg % 360f;
        if (deg >= 180f) deg -= 360f;
        if (deg < -180f) deg += 360f;
        return deg;
    }
}
