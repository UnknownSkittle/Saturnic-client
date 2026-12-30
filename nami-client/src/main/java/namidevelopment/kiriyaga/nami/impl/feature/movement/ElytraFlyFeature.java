package namidevelopment.kiriyaga.nami.impl.feature.movement;

import com.mojang.blaze3d.platform.InputConstants;
import namidevelopment.kiriyaga.api.annotation.RegisterFeature;
import namidevelopment.kiriyaga.api.annotation.SubscribeEvent;
import namidevelopment.kiriyaga.api.contract.feature.RotationsFeatureConfig;
import namidevelopment.kiriyaga.api.core.rotation.model.RotationRequest;
import namidevelopment.kiriyaga.api.event.EventPriority;
import namidevelopment.kiriyaga.api.event.impl.PreTickEvent;
import namidevelopment.kiriyaga.api.model.feature.Feature;
import namidevelopment.kiriyaga.api.model.feature.FeatureCategory;
import namidevelopment.kiriyaga.api.model.setting.BoolSetting;
import namidevelopment.kiriyaga.api.model.setting.EnumSetting;
import namidevelopment.kiriyaga.api.model.setting.IntSetting;
import namidevelopment.kiriyaga.api.util.Timer;
import namidevelopment.kiriyaga.nami.mixin.DuckKeyMapping;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

import static namidevelopment.kiriyaga.nami.Nami.*;
import static namidevelopment.kiriyaga.api.NamiApi.*;

/**
 * ElytraFlyFeature with rusherhack-inspired bounce mechanics:
 * - Meteor's bounce base, but faster and smoother
 * - Speed-adaptive dive angles for maximum speed carry-over
 * - Altitude-based pull-up triggers for natural bouncing rhythm
 * - Adaptive bounce intervals based on horizontal speed
 */
@RegisterFeature
public class ElytraFlyFeature extends Feature {

    public enum FlyMode { BOUNCE, ROTATION, GLIDE }
    public enum Compatibility { DEFAULT, GRIMAC, GRIMAC_NEW, NCP, VULKAN }

    /** How long every mode stays idle after the server teleported us back. */
    private static final long SETBACK_PAUSE_MS = 5000;
    private static final long ROCKET_COOLDOWN_MS = 3500;

    // Bounce tuning constants (rusherhack-inspired)
    private static final float MIN_DIVE_PITCH = 30f;
    private static final float MAX_DIVE_PITCH = 45f;
    private static final float PULL_UP_ALTITUDE = 15f;
    private static final int MIN_AIR_TICKS = 10;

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
    public final BoolSetting setbackStop = addSetting(new BoolSetting("SetbackStop", true));

    // ROTATION mode settings
    public final BoolSetting lockPitch = addSetting(new BoolSetting("LockPitch", true));
    public final BoolSetting hover = addSetting(new BoolSetting("Hover", true));
    public final IntSetting hoverSpeed = addSetting(new IntSetting("HoverSpeed", 10, 2, 20));

    // BOUNCE mode settings
    public final BoolSetting controlPitch = addSetting(new BoolSetting("ControlPitch", true));
    public final BoolSetting debugMode = addSetting(new BoolSetting("DebugMode", false));
    public final IntSetting pitchLock = addSetting(new IntSetting("PitchLock", 80, 70, 85));
    public final IntSetting pitchDegree = addSetting(new IntSetting("Pitch", 75, 0, 90));

    // Adaptive dive pitch control (rusherhack-inspired)
    private float currentDivePitch = 45f;

    // Gliding state tracking for landing transition
    public boolean wasGliding = false;

    // Debug tracking
    public int packetCount = 0;
    private double lastGroundY = 0;
    private long lastBounceTime = 0;

    // BOUNCE state
    private int airTicks = 0;
    private long ticksSinceStart = 1000;
    private boolean jumpManaged = false;

    // Speed tracking for bounce optimization (rusherhack-inspired)
    private double speed = 0;
    private final double[] speedSamples = new double[30];
    private int speedSampleIndex = 0;
    private boolean speedBufferFilled = false;

    // Tracker for instant speed calculation (delta from previous position)
    private double lastX = 0;
    private double lastZ = 0;
    private double cruisePhase = 0;
    private long rocket = 0;
    private boolean climbingToTarget = false;

    private final Timer hoverTimer = new Timer();
    private boolean hoverB = true;

    public ElytraFlyFeature() {
        super("ElytraFly", "Improves elytra flying with rusherhack-inspired bounce.\nMeteor's bounce base, but faster and smoother.", FeatureCategory.of("Movement"), "elytrafly");
        controlPitch.setShowCondition(() -> mode.get() == FlyMode.BOUNCE);
        pitchDegree.setShowCondition(() -> mode.get() == FlyMode.BOUNCE && controlPitch.get());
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
        setbackStop.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        airTicks = 0;
        ticksSinceStart = 1000;
        lastBounceTime = 0;
        jumpManaged = false;
        speed = 0;
        Arrays.fill(speedSamples, 0);
        speedSampleIndex = 0;
        speedBufferFilled = false;
        currentDivePitch = 45f;
        lastGroundY = MC.player != null ? MC.player.getY() : 0;
        lastX = MC.player != null ? MC.player.getX() : 0;
        lastZ = MC.player != null ? MC.player.getZ() : 0;
        cruisePhase = 0;
        rocket = 0;
        climbingToTarget = false;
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
     * Track air state and sample speed for bounce optimization.
     * Updates vertical speed samples and calculates average speed for adaptive pitch.
     */
    private void trackAirState() {
        if (MC.player.onGround()) {
            airTicks = 0;
            speed = 0;
            speedBufferFilled = false;
            speedSampleIndex = 0;
            lastGroundY = MC.player.getY();
            currentDivePitch = 45f;
        } else if (airTicks < 1000) {
            airTicks++;

            // Sample vertical speed for bounce optimization (rusherhack-inspired)
            double deltaY = -MC.player.getDeltaMovement().y; // Negative: y positive is up
            if (speedSampleIndex < speedSamples.length) {
                speedSamples[speedSampleIndex++] = deltaY;
            } else {
                // Shift buffer and add new sample
                System.arraycopy(speedSamples, 1, speedSamples, 0, speedSamples.length - 1);
                speedSamples[speedSamples.length - 1] = deltaY;
                speedSampleIndex = speedSamples.length;
            }

            // Calculate average vertical speed
            if (speedSampleIndex >= speedSamples.length) {
                speedBufferFilled = true;
                double sum = 0;
                for (double s : speedSamples) sum += s;
                speed = sum / speedSamples.length;
            }
        }

        if (ticksSinceStart < 1000)
            ticksSinceStart++;

        // Gliding is never valid on the ground. If the local flag outlived the landing (the server never sent a
        // clear), drop it so the next tick is simulated with normal ground physics like the server does.
        if (mode.get() == FlyMode.BOUNCE && MC.player.onGround() && MC.player.isFallFlying())
            MC.player.stopFallFlying();
    }

    private boolean hasElytra() {
        return !MC.player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                && MC.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA;
    }

    private boolean inSetbackPause() {
        if (!setbackStop.get())
            return false;

        if (SERVER_SERVICE.getLastSetbackPosition() == null)
            return false;

        return !SERVER_SERVICE.hasElapsedSinceSetback(SETBACK_PAUSE_MS);
    }

    // ---- BOUNCE MODE (rusherhack-inspired: Meteor's bounce, but faster and smoother) ----

    private void tickBounce() {
        // Calculate horizontal speed for adaptive settings
        double horizSpeed = Math.sqrt(MC.player.getDeltaMovement().x * MC.player.getDeltaMovement().x
                + MC.player.getDeltaMovement().z * MC.player.getDeltaMovement().z);

        // --- Adaptive dive pitch based on horizontal speed ---
        // Faster speed = shallower dive for maximum speed carry-over (rusherhack-inspired)
        // Slower speed = steeper dive to regain altitude quickly
        if (controlPitch.get()) {
            if (speedBufferFilled) {
                // Speed factor: 0.5 (very slow) to 1.5 (very fast)
                // Formula: slower speed -> higher factor -> steeper dive
                //          faster speed -> lower factor -> shallower dive
                float speedFactor = Math.max(0.3f, Math.min(1.5f, (float) (1.0 - Math.log1p(horizSpeed) / 1.5f)));
                currentDivePitch = Math.max(60f, Math.min(85f, pitchDegree.get().floatValue() * speedFactor));
                requestRotation(MC.player.getYRot(), currentDivePitch);
            } else {
                // Until we have enough samples, use the default pitch degree setting
                requestRotation(MC.player.getYRot(), pitchDegree.get().floatValue());
            }
        }

        // Grim (ElytraB) wants jump released, then pressed again on the tick the glide starts.
        boolean releaseThisTick = pulsesJump() && airTicks == 1;
        applyJump(!releaseThisTick, !releaseThisTick);

        // --- Pull-up trigger based on altitude, not just ticks ---
        // Pull up before hitting ground when within PULL_UP_ALTITUDE blocks of ground
        // Faster speeds pull up earlier (more aggressive), slower speeds pull up later (more conservative)
        boolean shouldPullUp = shouldPullUpForBounce(horizSpeed);

        // Only ever (re)start a glide while airborne and not already gliding:
        //  - on the ground Grim cancels the packet and force-resyncs us (a setback, which then also pauses this feature)
        //  - while already gliding the server treats the packet as "stop gliding" and Grim flags it (ElytraA)
        // tryToStartFallFlying() flips the local glide flag the same way vanilla does, so the client simulates
        // elytra physics on the same tick the server does.
        if (!MC.player.onGround()
                && !MC.player.isFallFlying()
                && airTicks >= minAirTicks()
                && ticksSinceStart >= bounceInterval(horizSpeed)
                && !MC.player.getAbilities().flying
                && !MC.player.isPassenger()
                && !MC.player.onClimbable()
                && MC.player.tryToStartFallFlying()) {
            MC.player.connection.send(
                    new ServerboundPlayerCommandPacket(MC.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING)
            );
            ticksSinceStart = 0;
            lastBounceTime = System.currentTimeMillis();
            // Adjust dive pitch for next cycle based on current speed
            adjustDivePitchForSpeed(horizSpeed);
        }
    }

    /**
     * Determine if we should pull up based on altitude above ground.
     * Pull up at around PULL_UP_ALTITUDE blocks above ground.
     * Faster speeds pull up at higher altitude (more aggressive).
     * Slower speeds pull up at lower altitude (more conservative).
     */
    private boolean shouldPullUpForBounce(double horizSpeed) {
        // If just landed, don't pull up
        if (MC.player.onGround()) {
            currentDivePitch = 45f;
            return false;
        }

        // Calculate altitude above ground
        double playerY = MC.player.getY();
        double altitudeAboveGround = playerY - lastGroundY;

        // Pull up when within threshold blocks of ground
        // Faster speeds: pull up at higher altitude (more aggressive - pull up earlier)
        // Slower speeds: pull up at lower altitude (more conservative - stay lower longer)
        float pullUpThreshold = PULL_UP_ALTITUDE - (float) (horizSpeed * 0.5);
        return altitudeAboveGround < pullUpThreshold;
    }

    /**
     * Adjust the dive pitch based on current horizontal speed.
     * Faster speed = shallower dive to maintain carry-over.
     * Slower speed = steeper dive to regain altitude.
     */
    private void adjustDivePitchForSpeed(double horizSpeed) {
        // Map speed to dive pitch:
        // - Very slow (< 1): steep dive (85° max)
        // - Medium (1-5): medium dive
        // - Fast (> 5): shallow dive (60° min) for maximum carry
        if (horizSpeed < 1.0) {
            currentDivePitch = 85f;
        } else if (horizSpeed < 3.0) {
            currentDivePitch = (float) (85.0 - (horizSpeed - 1.0) * 10.0);
        } else {
            currentDivePitch = (float) (60.0 + (Math.log10(Math.max(horizSpeed, 1.0)) / Math.log10(10.0)) * 25.0);
        }
        currentDivePitch = Math.max(60f, Math.min(85f, currentDivePitch));
    }

    private int minAirTicks() {
        // Minimum air time before bounce can trigger
        // Pulsing compatibility needs extra tick for jump release
        return pulsesJump() ? 2 : 1;
    }

    /**
     * Minimum number of ticks between two glide starts. Adaptive based on horizontal speed.
     * Faster speeds = more frequent bounces (shorter interval).
     * Slower speeds = less frequent bounces (longer interval) to allow altitude recovery.
     */
    private int bounceInterval(double horizSpeed) {
        // Base interval from compatibility settings
        int baseInterval = switch (compatibility.get()) {
            case DEFAULT -> 1;
            case GRIMAC, NCP, VULKAN -> 2;
            case GRIMAC_NEW -> 3;
        };

        // Adaptive adjustment based on horizontal speed
        // Faster speeds: reduce interval significantly for more frequent bounces
        // Slower speeds: increase interval to allow altitude recovery
        if (horizSpeed > 5) {
            // Very fast: reduce interval significantly
            baseInterval = Math.max(1, baseInterval - 2);
        } else if (horizSpeed > 3) {
            // Fast: moderate reduction
            baseInterval = Math.max(1, baseInterval - 1);
        } else if (horizSpeed < 1.0) {
            // Very slow: increase interval to allow altitude recovery
            baseInterval += 2;
        }

        return baseInterval;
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
        if (controlPitch.get())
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

        speedSamples[speedSampleIndex] = instantSpeed;
        speedSampleIndex = (speedSampleIndex + 1) % speedSamples.length;

        if (speedSampleIndex == 0) speedBufferFilled = true;

        int count = speedBufferFilled ? speedSamples.length : speedSampleIndex;
        double sum = 0;
        for (int i = 0; i < count; i++) {
            sum += speedSamples[i];
        }

        speed = count > 0 ? sum / count : 0;

        lastX = MC.player.getX();
        lastZ = MC.player.getZ();
    }

    /**
     * Drives the jump key and mirrors it into the input cache. The cache matters: the rotation service's move-fix
     * override replays cache.jump() onto the key at LOWEST priority, so writing only the key would get the value
     * from the previous tick applied instead (same pattern as AutoJump).
     *
     * @param pressed       desired state
     * @param honorPhysical keep the key down if the player is physically holding it
     */
    private void applyJump(boolean pressed, boolean honorPhysical) {
        if (MC.screen != null) {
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
        if (MC.screen != null) return false;
        return isKeyPhysicallyDown(((DuckKeyMapping) MC.options.keyJump).getKey().getValue());
    }

    private boolean isKeyPhysicallyDown(int keyCode) {
        return InputConstants.isKeyDown(MC.getWindow(), keyCode);
    }

    private Vec3 getControlDirection() {
        // Reading raw key state would steer the elytra while typing in chat or any other screen.
        if (MC.screen != null) return null;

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


    /**
     * Called when player lands while gliding (isFallFlying true -> false transition).
     * Handles the bounce reset: re-jumps, pitch lock, data logging.
     */
    public void onLandingWhileGliding() {
        if (MC.player == null) return;

        // Lock pitch steeply down (setting, default 80, range 70-85)
        if (controlPitch.get()) {
            requestRotation(MC.player.getYRot(), 80f);
        }

        // Reset bounce state for new cycle
        airTicks = 0;
        ticksSinceStart = 1000;
        speed = 0;
        Arrays.fill(speedSamples, 0);
        speedSampleIndex = 0;
        speedBufferFilled = false;
        wasGliding = false;

        // Force a jump pulse to start the next bounce
        // Player should be holding jump and forward
        applyJump(true, true);
    }

    private int convertSlot(int slot) {
        return slot < 9 ? slot + 36 : slot;
    }
}