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

@RegisterFeature
public class ElytraFlyFeature extends Feature {

    public enum FlyMode {
        BOUNCE, ROTATION, GLIDE
    }

    public enum Compatibility { DEFAULT, GRIMAC, GRIMAC_NEW, NCP, VULKAN }

    /** How long every mode stays idle after the server teleported us back. */
    private static final long SETBACK_PAUSE_MS = 5000;
    private static final long ROCKET_COOLDOWN_MS = 3500;

    public final EnumSetting<FlyMode> mode = addSetting(new EnumSetting<>("Mode", FlyMode.BOUNCE));
    public final EnumSetting<Compatibility> compatibility =
            addSetting(new EnumSetting<>("Compatibility", Compatibility.DEFAULT));

    // GLIDE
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

    // ROTATION
    public final BoolSetting lockPitch = addSetting(new BoolSetting("LockPitch", true));
    public final BoolSetting hover = addSetting(new BoolSetting("Hover", true));
    public final IntSetting hoverSpeed = addSetting(new IntSetting("HoverSpeed", 10, 2, 20)); // ticks 2-20

    // BOUNCE
    // Was named "Pitch" like pitchDegree, so both settings shared one config key and clobbered each other.
    public final BoolSetting controlPitch = addSetting(new BoolSetting("ControlPitch", true));
    public final IntSetting pitchDegree = addSetting(new IntSetting("Pitch", 75, 0, 90));

    private enum GlideState { DIVE, CRUISE, CLIMB }
    private GlideState glideState = GlideState.CRUISE;
    private double speed = 0;
    private final double[] speedSamples = new double[25];
    private int speedSampleIndex = 0;
    private boolean speedBufferFilled = false;
    private double lastX = 0;
    private double lastZ = 0;
    private double cruisePhase = 0;
    private long rocket = 0;
    private boolean climbingToTarget = false;

    // BOUNCE state
    private int airTicks = 0;
    private int ticksSinceStart = 1000;
    private boolean jumpManaged = false;

    private final Timer hoverTimer = new Timer();
    private boolean hoverB = true;

    public ElytraFlyFeature() {
        super("ElytraFly", "Improves elytra flying.", FeatureCategory.of("Movement"), "elytrafly");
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
        targetY.setShowCondition(() -> mode.get() == FlyMode.GLIDE);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        glideState = GlideState.CLIMB;
        cruisePhase = 0;
        climbingToTarget = false;
        rocket = 0;

        airTicks = 0;
        ticksSinceStart = 1000;
        jumpManaged = false;

        // The speed estimate used to start from lastX/lastZ = 0, so the first sample was the distance to the
        // world origin and poisoned the average for over a second.
        Arrays.fill(speedSamples, 0);
        speedSampleIndex = 0;
        speedBufferFilled = false;
        speed = 0;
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

        // Switching away from BOUNCE (or pausing) must not leave the jump key stuck down.
        if (mode.get() != FlyMode.BOUNCE)
            releaseJump();

        switch (mode.get()) {
            case BOUNCE -> tickBounce();
            case ROTATION -> tickRotation();
            case GLIDE -> tickGlide();
        }
    }

    // BOUNCE

    private void tickBounce() {
        if (controlPitch.get())
            requestRotation(MC.player.getYRot(), pitchDegree.get().floatValue());

        // Grim (ElytraB) wants jump released, then pressed again on the tick the glide starts.
        boolean releaseThisTick = pulsesJump() && airTicks == 1;
        applyJump(!releaseThisTick, !releaseThisTick);

        // Only ever (re)start a glide while airborne and not already gliding:
        //  - on the ground Grim cancels the packet and force-resyncs us (a setback, which then also pauses this feature)
        //  - while already gliding the server treats the packet as "stop gliding" and Grim flags it (ElytraA)
        // tryToStartFallFlying() flips the local glide flag the same way vanilla does, so the client simulates
        // elytra physics on the same tick the server does.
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

    private void trackAirState() {
        if (MC.player.onGround()) {
            airTicks = 0;
        } else if (airTicks < 1000) {
            airTicks++;
        }

        if (ticksSinceStart < 1000)
            ticksSinceStart++;

        // Gliding is never valid on the ground. If the local flag outlived the landing (the server never sent a
        // clear), drop it so the next tick is simulated with normal ground physics like the server does.
        if (mode.get() == FlyMode.BOUNCE && MC.player.onGround() && MC.player.isFallFlying())
            MC.player.stopFallFlying();
    }

    // ROTATION

    private void tickRotation() {
        if (!MC.player.isFallFlying()) return;
        Vec3 dir = getControlDirection();
        if (dir != null) {
            float finalYRot;
            float finalXRot;

            if (Math.abs(dir.y) > 0.5) {
                finalYRot = MC.player.getYRot();
                finalXRot = dir.y > 0 ? -90f : 90f;
            } else {
                finalYRot = (float) Math.toDegrees(Math.atan2(dir.z, dir.x)) - 90f;
                finalXRot = MC.player.getXRot();
                if (lockPitch.get()) finalXRot = -3f;
            }

            requestRotation(finalYRot, finalXRot);
        } else if (hover.get()) {
            int hoverMs = hoverSpeed.get() * 50;
            if (hoverTimer.hasElapsed(hoverMs)) {
                hoverB = !hoverB;
                hoverTimer.reset();
            }

            float targetYaw = MC.player.getYRot() + (hoverB ? 0f : 180f);
            float targetPitch = -3f;

            requestRotation(targetYaw, targetPitch);
        }
    }

    // GLIDE

    private void tickGlide() {
        if (!MC.player.isFallFlying())
            return;

        double playerY = MC.player.getY();
        double target = targetY.get();
        long currentTime = System.currentTimeMillis();

        if (!climbingToTarget && playerY < target - 80) {
            climbingToTarget = true;
        }

        GlideState effectiveState;

        if (climbingToTarget) {
            effectiveState = GlideState.CLIMB;

            // RocketBelow used to be ignored: rockets were fired every 3.5s no matter how fast we already were.
            if (allowRockets.get() && speed < rocketSpeed.get() && currentTime - rocket >= ROCKET_COOLDOWN_MS) {
                if (useItemAnywhere(Items.FIREWORK_ROCKET))
                    rocket = currentTime;
            }

            if (playerY >= target) {
                climbingToTarget = false;
            }
        } else {
            final double v = speed;
            final int vLowVal = vLow.get();
            final int vHighVal = Math.max(vHigh.get(), vLowVal + 2);

            switch (glideState) {
                case DIVE:
                    if (v >= vHighVal) glideState = GlideState.CRUISE;
                    break;
                case CLIMB:
                    if (v <= vLowVal) glideState = GlideState.DIVE;
                    break;
                case CRUISE:
                    if (v <= vLowVal - 1) glideState = GlideState.DIVE;
                    else if (v >= vHighVal + 2) glideState = GlideState.CLIMB;
                    break;
            }
            effectiveState = glideState;
        }

        float targetPitch;
        if (effectiveState == GlideState.DIVE) {
            targetPitch = clampPitch(+divePitch.get());
        } else if (effectiveState == GlideState.CLIMB) {
            targetPitch = clampPitch(-climbPitch.get());
        } else {
            targetPitch = cruisePitch();
        }

        float currentPitch = ROTATION_SERVICE.getStateHandler().getRotationXRot();
        float smoothPitch = approach(currentPitch, targetPitch, 10);

        //TODO yaw smooth n
        requestRotation(MC.player.getYRot(), smoothPitch);
    }

    // helpers

    private boolean hasElytra() {
        return MC.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA;
    }

    /**
     * True while the post-setback pause is running. ServerService#hasElapsedSinceSetback returns false when there
     * has never been a setback, which used to make "!hasElapsed" read as "paused" and block the module entirely.
     */
    private boolean inSetbackPause() {
        if (!setbackStop.get())
            return false;

        if (SERVER_SERVICE.getLastSetbackPosition() == null)
            return false;

        return !SERVER_SERVICE.hasElapsedSinceSetback(SETBACK_PAUSE_MS);
    }

    private boolean pulsesJump() {
        return compatibility.get() == Compatibility.GRIMAC || compatibility.get() == Compatibility.GRIMAC_NEW;
    }

    /** Airborne ticks required before a glide may start. Pulsing needs one extra tick for the jump release. */
    private int minAirTicks() {
        return pulsesJump() ? 2 : 1;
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

    /** Minimum number of ticks between two glide starts. */
    private int bounceInterval() {
        return switch (compatibility.get()) {
            case DEFAULT -> 1;
            case GRIMAC, NCP, VULKAN -> 2;
            case GRIMAC_NEW -> 3;
        };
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

    private int convertSlot(int slot) {
        return slot < 9 ? slot + 36 : slot;
    }
}