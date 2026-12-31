package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.core.rotation.model.RotationRequest;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import net.minecraft.util.Mth;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class HighwayTravel extends Feature {

    public enum Mode {
        WALK,
        ELYTRA_BOUNCE_ASSIST
    }

    private enum State {
        IDLE,
        TRAVELING,
        STOPPED_TARGET,
        PAUSED
    }

    public final EnumSetting<Mode> mode = addSetting(new EnumSetting<>("Mode", Mode.WALK));
    public final BoolSetting snapYaw = addSetting(new BoolSetting("SnapYaw", true));
    public final BoolSetting keepLane = addSetting(new BoolSetting("KeepLane", true));
    public final DoubleSetting laneTolerance = addSetting(new DoubleSetting("LaneTolerance", 0.35, 0.05, 2.0));
    public final BoolSetting sprint = addSetting(new BoolSetting("Sprint", true));
    public final BoolSetting useTarget = addSetting(new BoolSetting("UseTarget", false));
    public final IntSetting targetX = addSetting(new IntSetting("TargetX", 0, -30000000, 30000000));
    public final IntSetting targetZ = addSetting(new IntSetting("TargetZ", 0, -30000000, 30000000));
    public final IntSetting stopRadius = addSetting(new IntSetting("StopRadius", 3, 0, 64));
    public final BoolSetting pauseWhenInputMissing = addSetting(new BoolSetting("PauseNoControl", true));

    private State state = State.IDLE;
    private boolean ownsInput = false;
    private boolean ownsRotation = false;
    private boolean wasSprinting = false;

    public HighwayTravel() {
        super("HighwayTravel", "Travels along a highway axis/diagonal with lane keeping and optional target stop.", FeatureCategory.of("Highway"), "highwaytravel", "hwytravel");
        laneTolerance.setShowCondition(keepLane::get);
        targetX.setShowCondition(useTarget::get);
        targetZ.setShowCondition(useTarget::get);
        stopRadius.setShowCondition(useTarget::get);
    }

    @Override
    protected void onEnable() {
        state = State.IDLE;
        ownsInput = false;
        ownsRotation = false;
        wasSprinting = false;
    }

    @Override
    protected void onDisable() {
        releaseAllControl();
        state = State.IDLE;
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) {
            releaseAllControl();
            state = State.IDLE;
            return;
        }

        HighwayService hwy = HighwayService.get();
        if (hwy == null || !hwy.isEnabled()) {
            pause("HighwayService off");
            return;
        }

        if (useTarget.get() && isAtTarget()) {
            stopAtTarget();
            return;
        }

        if (!claimNeededControl(hwy)) {
            if (pauseWhenInputMissing.get()) {
                pause("Control unavailable");
                return;
            }
        }

        state = State.TRAVELING;
        this.clearDisplayInfo();
        this.addDisplayInfo(state.name());
        this.addDisplayInfo(hwy.getActiveAxis().name());

        float yaw = hwy.getTravelYaw();
        applyRotation(hwy, yaw);
        applyMovement(hwy, yaw);
    }

    private boolean isAtTarget() {
        if (MC.player == null) return false;
        double dx = MC.player.getX() - targetX.get();
        double dz = MC.player.getZ() - targetZ.get();
        return Math.hypot(dx, dz) <= Math.max(0, stopRadius.get());
    }

    private void stopAtTarget() {
        state = State.STOPPED_TARGET;
        this.clearDisplayInfo();
        this.addDisplayInfo("TARGET");
        releaseAllControl();
    }

    private void pause(String reason) {
        if (state != State.PAUSED) {
            // release so other modules can act while paused
            releaseAllControl();
        }
        state = State.PAUSED;
        this.clearDisplayInfo();
        this.addDisplayInfo("PAUSED: " + reason);
    }

    private boolean claimNeededControl(HighwayService hwy) {
        boolean ok = true;
        if (mode.get() == Mode.WALK || keepLane.get()) {
            ownsInput = hwy.claimControl(HighwayService.ControlType.INPUT, this.getName(), 10) || hwy.isController(HighwayService.ControlType.INPUT, this.getName());
            ok = ok && ownsInput;
        }
        if (snapYaw.get()) {
            ownsRotation = hwy.claimControl(HighwayService.ControlType.ROTATION, this.getName(), 10) || hwy.isController(HighwayService.ControlType.ROTATION, this.getName());
            ok = ok && ownsRotation;
        }
        return ok;
    }

    private void applyRotation(HighwayService hwy, float yaw) {
        if (!snapYaw.get()) return;
        if (!hwy.isController(HighwayService.ControlType.ROTATION, this.getName())) return;

        // Static request; re-submitted each tick to keep snapped.
        ROTATION_SERVICE.getRequestHandler().submit(new RotationRequest(this.getName(), 5, yaw, MC.player.getXRot()));
    }

    private void applyMovement(HighwayService hwy, float yaw) {
        if (!hwy.isController(HighwayService.ControlType.INPUT, this.getName())) {
            // In elytra assist mode we may not need input override; just ensure sprint key is not forced.
            applySprintOnly(false);
            return;
        }

        boolean forward = true;
        boolean back = false;
        boolean left = false;
        boolean right = false;

        if (keepLane.get() && hwy.isLaneKnown()) {
            double offset = hwy.getLaneOffset(MC.player);
            double tol = laneTolerance.get();
            // Positive offset means right of lane center (relative to travel direction).
            if (offset > tol) {
                left = true; // steer left
            } else if (offset < -tol) {
                right = true; // steer right
            }
            // Keep moving forward while correcting.
            forward = true;
        }

        if (mode.get() == Mode.ELYTRA_BOUNCE_ASSIST) {
            // Don't hold forward/jump keys; ElytraFly/bounce controls momentum/jump.
            // We only apply lane-correction strafes when needed.
            forward = false;
            if (!left && !right) {
                INPUT_SERVICE.getClientHandler().clearOverride(this.getName());
                ownsInput = false; // release so other modules (elytrafly etc.) can own
                hwy.releaseControl(HighwayService.ControlType.INPUT, this.getName());
                applySprintOnly(false);
                return;
            }
        }

        INPUT_SERVICE.getClientHandler().overrideMovement(this.getName(), forward, back, left, right);
        applySprintOnly(sprint.get() && forward);
    }

    private void applySprintOnly(boolean on) {
        if (MC.player == null) return;
        if (on) {
            wasSprinting = true;
            MC.options.keySprint.setDown(true);
            MC.player.setSprinting(true);
        } else if (wasSprinting) {
            MC.options.keySprint.setDown(false);
            wasSprinting = false;
        }
    }

    private void releaseAllControl() {
        HighwayService hwy = HighwayService.get();
        if (hwy != null) {
            hwy.releaseAll(this.getName());
        }
        // Clear rotation request if our static request was used (safe to just cancel by id).
        try {
            ROTATION_SERVICE.getRequestHandler().cancel(this.getName());
        } catch (Exception ignored) {
        }
        try {
            INPUT_SERVICE.getClientHandler().clearOverride(this.getName());
        } catch (Exception ignored) {
        }
        applySprintOnly(false);
        ownsInput = false;
        ownsRotation = false;
    }
}
