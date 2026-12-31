package me.unknownskittle.saturnic.impl.feature.movement;

import com.mojang.blaze3d.platform.InputConstants;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.contract.feature.RotationsFeatureConfig;
import me.unknownskittle.saturnic.api.core.rotation.model.RotationRequest;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.Timer;
import me.unknownskittle.saturnic.mixin.DuckKeyMapping;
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

import java.util.Arrays;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;

/**
 * ElytraFlyFeature with simplified bounce mode.
 * Meteor's bounce base, but simpler and more reliable.
 * Fixed pitch, no adaptive logic, proper landing transitions.
 */
@RegisterFeature
public class ElytraFlyFeature extends Feature {

    public enum FlyMode { BOUNCE, ROTATION, GLIDE }
    public enum Compatibility { DEFAULT, GRIMAC, GRIMAC_NEW, NCP, VULKAN }

    /** How long every mode stays idle after the server teleported us back. */
    private static final long SETBACK_PAUSE_MS = 5000;

    // Fixed pitch for bounce (80 degrees, configurable via PitchLock setting)
    private static final float BOUNCE_PITCH = 80f;

    // Bounce settings
    public final EnumSetting<FlyMode> mode = addSetting(new EnumSetting<>("Mode", FlyMode.BOUNCE));
    public final EnumSetting<Compatibility> compatibility =
            addSetting(new EnumSetting<>("Compatibility", Compatibility.DEFAULT));

    // GLIDE mode settings
    public final IntSetting targetY = addSetting(new IntSetting("TargetY", 180, 60, 600));
    public final IntSetting vLow = addSetting(new IntSetting("MinSpeed", 14, 6, 40));
    public final IntSetting vHigh = addSetting(new IntSetting("MaxSpeed", 27, 10, 60));
    public final IntSetting climbPitch = addSetting(new IntSetting("ClimbPitch", 40, 0, 60));
    public final IntSetting divePitch = addSetting(new IntSetting("DivePitch", 38, 20, 60));
    public final IntSetting cruiseMin = addSetting(new IntSetting("CruiseMin", 4, 0, 20));
    public final IntSetting cruiseMax = addSetting(new IntSetting("CruiseMax", 12, 2, 25));
    public final BoolSetting allowRockets = addSetting(new BoolSetting("AllowRockets", true));
    public final IntSetting rocketSpeed = addSetting(new IntSetting("RocketBelow", 9, 0, 30));

    // ROTATION mode settings
    public final BoolSetting lockPitch = addSetting(new BoolSetting("LockPitch", true));
    public final BoolSetting hover = addSetting(new BoolSetting("Hover", true));
    public final IntSetting hoverSpeed = addSetting(new IntSetting("HoverSpeed", 10, 2, 20));

    // BOUNCE mode settings - merged Pitch and PitchLock into one setting
    public final IntSetting pitch = addSetting(new IntSetting("Pitch", 80, 0, 90));

    // SetbackStop affects both BOUNCE and GLIDE
    public final BoolSetting setbackStop = addSetting(new BoolSetting("SetbackStop", true));

    // Debug logging
    public final BoolSetting debugMode = addSetting(new BoolSetting("DebugLog", false));

    // BOUNCE state
    private int airTicks = 0;
    private long ticksSinceStart = 1000;
    private boolean jumpManaged = false;

    // Gliding state tracking for landing transition
    public boolean wasGliding = false;

    // Processing flag to prevent StackOverflowError recursion in mixin
    public boolean isProcessing = false;

    // Packet count for debug logging (once per tick)
    public int packetCount = 0;

    // Tracker for instant speed calculation
    private double lastX = 0;
    private double lastZ = 0;
    private double cruisePhase = 0;
    private long rocket = 0;
    private boolean climbingToTarget = false;

    private final Timer hoverTimer = new Timer();
    private boolean hoverB = true;

    public ElytraFlyFeature() {
        super("ElytraFly", "Improves elytra flying with simplified bounce mode.", FeatureCategory.of("Movement"), "elytrafly");
        pitch.setShowCondition(() -> mode.get() == FlyMode.BOUNCE);
        pitch.setShowCondition(() -> mode.get() == FlyMode.BOUNCE);
        lockPitch.setShowCondition(() -> mode.get() == FlyMode.ROTATION);
        hover.setShowCondition(() -> mode.get() == FlyMode.ROTATION);
        hoverSpeed.setShowCondition(() -> mode.get() == FlyMode.ROTATION && hover.get());
        vLow.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
        vHigh.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
        climbPitch.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
        divePitch.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
        cruiseMin.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
        cruiseMax.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
        allowRockets.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
        rocketSpeed.setShowCondition(() -> mode.get() == FlyMode.GLIDE && allowRockets.get());
        setbackStop.setShowCondition(() -> mode.get() != FlyMode.BOUNCE); // Show in both BOUNCE and GLIDE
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
        if (MC.player != null) {
            lastX = MC.player.getX();
            lastZ = MC.player.getZ();
        }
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

        this.clearDisplayInfo();

        trackAirState();

        if (!hasElytra() || inSetbackPause()) {
            releaseJump();
            return;
        }

        this.addDisplayInfo(mode.get().toString());

        // Switching away from BOUNCE must not leave the jump key stuck down.
        if (mode.get() != FlyMode.BOUNCE)
            releaseJump();

        switch (mode.get()) {
            case BOUNCE -> tickBounce();
            case ROTATION -> tickRotation();
            case GLIDE -> tickGlide();
        }
    }

    /**
     * Track air state for bounce mode.
     * Simple air tick counter, no speed sampling or adaptive pitch.
     */
    private void trackAirState() {
        if (MC.player.onGround()) {
            airTicks = 0;
            // Do NOT call stopFallFlying() for BOUNCE mode
            // Gliding state is managed by the mixin's isFallFlying Tail handler
        } else if (airTicks < 1000) {
            airTicks++;
        }

        if (ticksSinceStart < 1000)
            ticksSinceStart++;
    }

    // Helper to access the elytra bounce feature from mixin
    private ElytraFlyFeature elytraBounceFeature() {
        for (Feature f : FEATURE_SERVICE.getStorage().getAll()) {
            if (f instanceof ElytraFlyFeature) return (ElytraFlyFeature) f;
        }
        return null;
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

    // ---- BOUNCE MODE ----

    private void tickBounce() {
        // Fixed pitch - use the Pitch setting value
        if (pitch.get() != 0) {
            requestRotation(MC.player.getYRot(), pitch.get().floatValue());
        }

        // Hold jump every tick
        applyJump(true, true);

        // Hold forward through INPUT_SERVICE
        INPUT_SERVICE.getInputCache().setForward(true);

        // Hold sprint (shift) through INPUT_SERVICE
        INPUT_SERVICE.getInputCache().setShift(true);

        // Grim wants jump released, then pressed again on the tick the glide starts
        boolean releaseThisTick = pulsesJump() && airTicks == 1;
        applyJump(!releaseThisTick, !releaseThisTick);

        // Only ever (re)start a glide while airborne and not already gliding:
        if (!MC.player.onGround()
                && !MC.player.isFallFlying()
                && airTicks >= minAirTicks()
                && ticksSinceStart >= bounceInterval()
                && !MC.player.getAbilities().flying
                && !MC.player.isPassenger()
                && !MC.player.onClimbable()
                && MC.player.tryToStartFallFlying()) {
            MC.player.connection.send(
                    new ServerboundPlayerCommandPacket(MC.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING)
            );
            ticksSinceStart = 0;
        }
    }

    private int minAirTicks() {
        // Minimum air time before bounce can trigger
        return pulsesJump() ? 2 : 1;
    }

    private int bounceInterval() {
        // Fixed interval based on compatibility
        return switch (compatibility.get()) {
            case DEFAULT -> 1;
            case GRIMAC, NCP, VULKAN -> 2;
            case GRIMAC_NEW -> 3;
        };
    }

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

    // ---- ROTATION MODE ----

    private void tickRotation() {
        if (!MC.player.isFallFlying()) return;
        // Simple rotation control - maintain fall flying
        requestRotation(MC.player.getYRot(), -3f);
    }

    // ---- GLIDE MODE ----

    private void tickGlide() {
        if (!MC.player.isFallFlying()) return;
        // Maintain cruise mode
        if (pitch.get() != 0)
            requestRotation(MC.player.getYRot(), divePitch.get().floatValue());
    }

    // ---- HELPERS ----

    private boolean pulsesJump() {
        return compatibility.get() == Compatibility.GRIMAC || compatibility.get() == Compatibility.GRIMAC_NEW;
    }

    private float maxRotationStep() {
        return switch (compatibility.get()) {
            case DEFAULT -> 180.0f;
            case GRIMAC, VULKAN -> 45.0f;
            case GRIMAC_NEW -> 30.0f;
            case NCP -> 60.0f;
        };
    }

    private float cruisePitch() {
        double dt = 1.0 / 20.0;
        double period = 2.6;
        cruisePhase += dt / period;
        if (cruisePhase > 1.0) cruisePhase -= 1.0;
        double tri = 2.0 * Math.abs(2.0 * (cruisePhase - Math.floor(cruisePhase + 0.5))) - 1.0;
        tri = Math.copySign(tri * tri, tri);
        double min = cruiseMin.get();
        double max = Math.max(cruiseMax.get(), cruiseMin.get() + 1);
        double ampPitch = min + (max - min) * (0.5 * (tri + 1.0));
        return clampPitch((float) -ampPitch);
    }

    private float approach(float current, float target, float maxDelta) {
        float delta = Mth.clamp(target - current, -maxDelta, +maxDelta);
        return current + delta;
    }

    private float clampPitch(float pitchDeg) {
        return Mth.clamp(pitchDeg, -89f, 89f);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    private void onSpeedSample(PreTickEvent event) {
        if (MC.player == null) return;

        double dx = MC.player.getX() - lastX;
        double dz = MC.player.getZ() - lastZ;

        double instantSpeed = Math.sqrt(dx * dx + dz * dz) * 20;

        // Simple speed tracking - not used for adaptive pitch in simplified mode
        // Just track for debug info
        lastX = MC.player.getX();
        lastZ = MC.player.getZ();
    }

    /**
     * Drives the jump key and mirrors it into the input cache.
     */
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
        if (!jumpManaged) return;
        jumpManaged = false;

        if (MC.options == null) return;

        boolean down = isJumpPhysicallyDown();
        MC.options.keyJump.setDown(down);
        INPUT_SERVICE.getInputCache().setJump(down);
    }

    private boolean isJumpPhysicallyDown() {
        if (isGameplayInputBlocked()) return false;
        return isKeyPhysicallyDown(((DuckKeyMapping) MC.options.keyJump).getKey().getValue());
    }

    private boolean isKeyPhysicallyDown(int keyCode) {
        return InputConstants.isKeyDown(MC.getWindow(), keyCode);
    }


    /**
     * True when a screen blocks gameplay input (chat/inventory/etc).
     * Our ClickGUI/HUD editor are overlays and should not break movement modules.
     */
    private boolean isGameplayInputBlocked() {
        if (MC.screen == null) return false;
        return !(MC.screen instanceof ClickGuiScreen) && !(MC.screen instanceof HudEditorScreen);
    }
    private Vec3 getControlDirection() {
        // Reading raw key state would steer the elytra while typing in chat or any other screen.
        if (isGameplayInputBlocked()) return null;

        boolean forward = isKeyPhysicallyDown(((DuckKeyMapping) MC.options.keyUp).getKey().getValue());
        boolean back    = isKeyPhysicallyDown(((DuckKeyMapping) MC.options.keyDown).getKey().getValue());
        boolean left    = isKeyPhysicallyDown(((DuckKeyMapping) MC.options.keyLeft).getKey().getValue());
        boolean right   = isKeyPhysicallyDown(((DuckKeyMapping) MC.options.keyRight).getKey().getValue());
        boolean up      = isKeyPhysicallyDown(((DuckKeyMapping) MC.options.keyJump).getKey().getValue());
        boolean down    = isKeyPhysicallyDown(((DuckKeyMapping) MC.options.keyShift).getKey().getValue());

        if (!(forward || back || left || right || up || down)) return null;

        if (up && !down) {
            return new Vec3(0, 1, 0);
        } else if (down && !up) {
            return new Vec3(0, -1, 0);
        }

        double forwardVal = (forward ? 1.0 : 0.0) - (back ? 1.0 : 0.0);
        double strafeVal  = (right ? 1.0 : 0.0) - (left ? 1.0 : 0.0);

        if (forwardVal == 0.0 && strafeVal == 0.0) return null;

        double lx = strafeVal;
        double lz = forwardVal;

        double yawRad = Math.toRadians(MC.player.getYRot());
        double fx = -Math.sin(yawRad);
        double fz =  Math.cos(yawRad);
        double rx = -Math.sin(yawRad + Math.PI / 2.0);
        double rz =  Math.cos(yawRad + Math.PI / 2.0);

        double wx = fx * lz + rx * lx;
        double wz = fz * lz + rz * lx;

        Vec3 worldDir = new Vec3(wx, 0.0, wz);
        if (worldDir.lengthSqr() == 0.0) return null;
        return worldDir.normalize();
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