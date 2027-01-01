package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.contract.feature.RotationsFeatureConfig;
import me.unknownskittle.saturnic.api.core.rotation.model.RotationRequest;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.Timer;
import me.unknownskittle.saturnic.impl.gui.screen.ClickGuiScreen;
import me.unknownskittle.saturnic.impl.gui.screen.HudEditorScreen;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;

/**
 * ElytraFly with three distinct modes:
 *
 *   BOUNCE   - Vanilla elytra bounce chaining. Forces sprint + forward +
 *              jump every tick, locks pitch to the Pitch setting, and sends
 *              START_FALL_FLYING on ground contact / airborne ticks so the
 *              user can chain bounces using vanilla elytra physics. NO
 *              velocity override — vanilla handles all movement.
 *
 *   ROTATION - Pure manual 6DOF flight. Starts fall-flying if needed, then
 *              the user controls everything via WASD/Jump/Sneak through the
 *              velocity override in MixinPlayer.saturnic$elytraTravel. No key
 *              holds, no pitch autopilot, no rotation service.
 *
 *   GLIDE    - Manual 6DOF flight for rocketless travel. Same manual control
 *              as ROTATION; micro-sink applies a small downward velocity when
 *              idle to avoid hover-detection flags while stationary in air.
 */
@RegisterFeature
public class ElytraFlyFeature extends Feature {

    public enum FlyMode { BOUNCE, ROTATION, GLIDE }
    public enum Compatibility { DEFAULT, GRIMAC, GRIMAC_NEW, NCP, VULKAN }

    /** How long every mode stays idle after the server teleported us back. */
    private static final long SETBACK_PAUSE_MS = 5000;

    public final EnumSetting<FlyMode> mode = addSetting(new EnumSetting<>("Mode", FlyMode.BOUNCE));
    public final EnumSetting<Compatibility> compatibility =
            addSetting(new EnumSetting<>("Compatibility", Compatibility.DEFAULT));

    // Manual 6DOF flight settings (ROTATION and GLIDE only — BOUNCE never touches these)
    public final DoubleSetting horizontalSpeed = addSetting(new DoubleSetting("Speed", 1.0, 0.1, 5.0));
    public final DoubleSetting verticalSpeed = addSetting(new DoubleSetting("VerticalSpeed", 0.3, 0.05, 2.0));
    public final DoubleSetting microSink = addSetting(new DoubleSetting("MicroSink", 0.05, 0.0, 0.5));

    // BOUNCE settings
    public final IntSetting pitch = addSetting(new IntSetting("Pitch", 75, 0, 90));
    public final IntSetting bounceIntervalTicks = addSetting(new IntSetting("BounceInterval", 6, 1, 20));

    // SetbackStop (BOUNCE and GLIDE)
    public final BoolSetting setbackStop = addSetting(new BoolSetting("SetbackStop", true));

    // Debug logging
    public final BoolSetting debugMode = addSetting(new BoolSetting("DebugLog", false));

    // BOUNCE state
    private int airTicks = 0;
    private long ticksSinceStart = 1000;
    private boolean jumpManaged = false;

    // Gliding state tracking for landing transition (mixin reads wasGliding)
    public boolean wasGliding = false;

    // Processing flag to prevent StackOverflowError recursion in mixin
    public boolean isProcessing = false;

    // Packet count for debug logging (once per tick)
    public int packetCount = 0;

    public ElytraFlyFeature() {
        super("ElytraFly", "Elytra flight: BOUNCE (vanilla momentum bounce), ROTATION (manual 6DOF), GLIDE (manual 6DOF with micro-sink).", FeatureCategory.of("Movement"), "elytrafly");
        horizontalSpeed.setShowCondition(() -> mode.get() != FlyMode.BOUNCE);
        verticalSpeed.setShowCondition(() -> mode.get() != FlyMode.BOUNCE);
        microSink.setShowCondition(() -> mode.get() != FlyMode.BOUNCE);
        pitch.setShowCondition(() -> mode.get() == FlyMode.BOUNCE);
        bounceIntervalTicks.setShowCondition(() -> mode.get() == FlyMode.BOUNCE);
        setbackStop.setShowCondition(() -> mode.get() != FlyMode.BOUNCE);
        debugMode.setShowCondition(() -> mode.get() == FlyMode.BOUNCE);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        airTicks = 0;
        ticksSinceStart = 1000;
        jumpManaged = false;
        wasGliding = false;
        packetCount = 0;
    }

    @Override
    public void onDisable() {
        releaseJump();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    private void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) {
            jumpManaged = false;
            return;
        }

        // Feature disabled: clean up any input we were holding and bail.
        if (!isEnabled()) {
            releaseJump();
            return;
        }

        this.clearDisplayInfo();

        trackAirState();

        if (!hasElytra() || inSetbackPause()) {
            releaseJump();
            return;
        }

        this.addDisplayInfo(mode.get().toString());

        switch (mode.get()) {
            case BOUNCE -> tickBounce();
            case ROTATION -> tickRotation();
            case GLIDE -> tickGlide();
        }
    }

    private void trackAirState() {
        if (MC.player.onGround()) {
            airTicks = 0;
        } else if (airTicks < 1000) {
            airTicks++;
        }

        if (ticksSinceStart < 1000)
            ticksSinceStart++;
    }

    private boolean hasElytra() {
        return !MC.player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                && MC.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA;
    }

    public boolean inSetbackPause() {
        if (!setbackStop.get())
            return false;

        if (SERVER_SERVICE.getLastSetbackPosition() == null)
            return false;

        return !SERVER_SERVICE.hasElapsedSinceSetback(SETBACK_PAUSE_MS);
    }

    // ========================================================================
    // BOUNCE MODE — vanilla elytra momentum bounce (NO velocity override)
    // ========================================================================

    private void tickBounce() {
        // Force forward + sprint every tick so ground-bounce acceleration never drops.
        INPUT_SERVICE.getInputCache().setForward(true);
        INPUT_SERVICE.getInputCache().setShift(true);

        // Hold jump every tick (needed to re-launch off the ground).
        applyJump(true, true);

        // Grim compatibility: release jump on the tick we start gliding.
        boolean releaseThisTick = pulsesJump() && airTicks == 1;
        applyJump(!releaseThisTick, !releaseThisTick);

        // Lock pitch so vanilla elytra converts fall/jump impulse into forward speed.
        if (pitch.get() != 0) {
            requestRotation(MC.player.getYRot(), pitch.get().floatValue());
        }

        // On ground contact or while airborne: send START_FALL_FLYING to start
        // / chain bounces without losing horizontal velocity.
        if (!MC.player.isFallFlying()
                && !MC.player.getAbilities().flying
                && !MC.player.isPassenger()
                && !MC.player.onClimbable()
                && MC.player.tryToStartFallFlying()) {
            // If on ground, the jump key is held above so the player jumps first;
            // START_FALL_FLYING is sent on the same tick so elytra activates immediately.
            MC.player.connection.send(
                    new ServerboundPlayerCommandPacket(MC.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING)
            );
            ticksSinceStart = 0;
        }
    }

    private int minAirTicks() {
        return pulsesJump() ? 2 : 1;
    }

    private boolean pulsesJump() {
        return compatibility.get() == Compatibility.GRIMAC || compatibility.get() == Compatibility.GRIMAC_NEW;
    }

    // ========================================================================
    // ROTATION MODE — pure manual 6DOF (velocity override in MixinPlayer)
    // ========================================================================

    private void tickRotation() {
        if (!MC.player.isFallFlying()) {
            if (!MC.player.onGround()
                    && !MC.player.getAbilities().flying
                    && !MC.player.isPassenger()
                    && !MC.player.onClimbable()
                    && MC.player.tryToStartFallFlying()) {
                MC.player.connection.send(
                        new ServerboundPlayerCommandPacket(MC.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING)
                );
            }
            return;
        }
        // Movement handled by MixinPlayer.saturnic$elytraTravel (6DOF velocity override).
        // No key holds, no pitch autopilot, no rotation service.
    }

    // ========================================================================
    // GLIDE MODE — manual 6DOF (velocity override in MixinPlayer)
    // ========================================================================

    private void tickGlide() {
        if (!MC.player.isFallFlying()) {
            if (!MC.player.onGround()
                    && !MC.player.getAbilities().flying
                    && !MC.player.isPassenger()
                    && !MC.player.onClimbable()
                    && MC.player.tryToStartFallFlying()) {
                MC.player.connection.send(
                        new ServerboundPlayerCommandPacket(MC.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING)
                );
            }
            return;
        }
        // Movement handled by MixinPlayer.saturnic$elytraTravel (6DOF velocity override).
        // Micro-sink applies when idle via the velocity override.
    }

    // ========================================================================
    // HELPERS
    // ========================================================================

    private void requestRotation(float targetYaw, float targetPitch) {
        if (compatibility.get() == Compatibility.DEFAULT) {
            ROTATION_SERVICE.getRequestHandler().submit(
                    new RotationRequest(this.getName(), 1, targetYaw, targetPitch, RotationsFeatureConfig.RotationMode.MOTION)
            );
            return;
        }

        float serverYaw = ROTATION_SERVICE.getStateHandler().getServerYRot();
        float serverPitch = ROTATION_SERVICE.getStateHandler().getServerXRot();
        float maxStep = maxRotationStep();
        float yaw = serverYaw + Mth.clamp(Mth.wrapDegrees(targetYaw - serverYaw), -maxStep, maxStep);
        float newPitch = serverPitch + Mth.clamp(targetPitch - serverPitch, -maxStep, maxStep);
        ROTATION_SERVICE.getRequestHandler().submit(
                new RotationRequest(this.getName(), 1, yaw, newPitch, RotationsFeatureConfig.RotationMode.MOTION)
        );
    }

    private float maxRotationStep() {
        return switch (compatibility.get()) {
            case DEFAULT -> 180.0f;
            case GRIMAC, VULKAN -> 45.0f;
            case GRIMAC_NEW -> 30.0f;
            case NCP -> 60.0f;
        };
    }

    private void applyJump(boolean pressed, boolean honorPhysical) {
        if (isGameplayInputBlocked()) {
            releaseJump();
            return;
        }

        boolean down = pressed || (honorPhysical && isJumpPhysicallyDown());
        MC.options.keyJump.setDown(down);
        INPUT_SERVICE.getInputCache().setJump(down);
        jumpManaged = true;
    }

    private void releaseJump() {
        jumpManaged = false;

        if (MC.options == null) return;

        // Always reset to physical key state so jump never stays stuck after
        // ElytraFly is disabled, elytra is removed, or we leave BOUNCE mode.
        boolean down = isJumpPhysicallyDown();
        MC.options.keyJump.setDown(down);
        INPUT_SERVICE.getInputCache().setJump(down);
    }

    private boolean isJumpPhysicallyDown() {
        if (isGameplayInputBlocked()) return false;
        return isKeyPhysicallyDown(((me.unknownskittle.saturnic.mixin.DuckKeyMapping) MC.options.keyJump).getKey().getValue());
    }

    private boolean isKeyPhysicallyDown(int keyCode) {
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(MC.getWindow(), keyCode);
    }

    /**
     * True when a screen blocks gameplay input (chat/inventory/etc).
     * Our ClickGUI/HUD editor are overlays and should not break movement modules.
     */
    private boolean isGameplayInputBlocked() {
        if (MC.screen == null) return false;
        return !(MC.screen instanceof ClickGuiScreen) && !(MC.screen instanceof HudEditorScreen);
    }

    private boolean useItemAnywhere(Item item) {
        if (MC.player == null || MC.gameMode == null) return false;

        int hotbarSlot = getSlotInHotbar(item);

        if (hotbarSlot != -1) {
            INVENTORY_SERVICE.getSwapHandler().attemptSwitch(hotbarSlot, true);
            MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND);
            return true;
        }

        int invSlot = getSlotInInventory(item);
        if (invSlot != -1) {
            int selectedHotbarIndex = MC.player.getInventory().getSelectedSlot();
            int containerInvSlot = convertSlot(invSlot);

            INVENTORY_SERVICE.getClickHandler().swapSlot(containerInvSlot, selectedHotbarIndex);
            MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND);
            INVENTORY_SERVICE.getClickHandler().swapSlot(containerInvSlot, selectedHotbarIndex);
            return true;
        }

        return false;
    }

    private int getSlotInHotbar(Item item) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.getItem() == item) return i;
        }
        return -1;
    }

    private int getSlotInInventory(Item item) {
        for (int i = 9; i < 36; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.getItem() == item) return i;
        }
        return -1;
    }

    private int convertSlot(int slot) {
        return slot < 9 ? slot + 36 : slot;
    }
}
