package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.phys.Vec3;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class StuckRecovery extends Feature {

    public enum RecoveryAction {
        PAUSE,
        JUMP,
        TOGGLE_FORWARD
    }

    private enum State {
        MONITORING,
        RECOVERING,
        PAUSED_FAILED
    }

    public final DoubleSetting minProgress = addSetting(new DoubleSetting("MinProgress", 0.25, 0.01, 5.0));
    public final IntSetting windowTicks = addSetting(new IntSetting("WindowTicks", 40, 10, 200));
    public final IntSetting maxRetries = addSetting(new IntSetting("MaxRetries", 3, 0, 10));
    public final EnumSetting<RecoveryAction> action = addSetting(new EnumSetting<>("Action", RecoveryAction.TOGGLE_FORWARD));
    public final IntSetting recoveryCooldown = addSetting(new IntSetting("RecoveryCooldown", 40, 5, 200));
    public final BoolSetting detectRubberband = addSetting(new BoolSetting("DetectRubberband", true));
    public final BoolSetting pauseOnFail = addSetting(new BoolSetting("PauseOnFail", true));

    private State state = State.MONITORING;
    private Vec3 lastSamplePos = null;
    private long lastSampleTick = 0;
    private int retriesUsed = 0;
    private int cooldown = 0;
    private int jumpHoldTicks = 0;
    private boolean rubberbandFlag = false;
    private long lastRubberbandTick = -9999;

    public StuckRecovery() {
        super("StuckRecovery", "Detects stuck/rubberband and performs limited recovery retries.", FeatureCategory.of("Highway"), "stuckrecovery", "antistuck");
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        releaseControlHold();
        reset();
    }

    private void reset() {
        state = State.MONITORING;
        lastSamplePos = null;
        lastSampleTick = 0;
        retriesUsed = 0;
        cooldown = 0;
        jumpHoldTicks = 0;
        rubberbandFlag = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!detectRubberband.get()) return;
        if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
            rubberbandFlag = true;
            lastRubberbandTick = MC.level != null ? MC.level.getGameTime() : 0;
        }
    }

    @SubscribeEvent
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) {
            releaseControlHold();
            return;
        }

        if (cooldown > 0) cooldown--;
        if (jumpHoldTicks > 0) {
            jumpHoldTicks--;
            if (jumpHoldTicks == 0) {
                releaseControlHold();
                if (state == State.RECOVERING) state = State.MONITORING;
            }
        }

        this.clearDisplayInfo();
        this.addDisplayInfo(state.name());
        this.addDisplayInfo("retries " + retriesUsed + "/" + maxRetries.get());

        if (state == State.PAUSED_FAILED) {
            if (pauseOnFail.get()) {
                holdPause();
            }
            return;
        }

        long tick = MC.level.getGameTime();

        // Rubberband handling
        if (rubberbandFlag) {
            rubberbandFlag = false;
            if (cooldown <= 0) {
                triggerRecovery("rubberband");
            } else {
                // already in cooldown, ignore
            }
            return;
        }

        if (lastSamplePos == null) {
            lastSamplePos = MC.player.position();
            lastSampleTick = tick;
            return;
        }

        if (tick - lastSampleTick < windowTicks.get()) {
            return;
        }

        Vec3 now = MC.player.position();
        double moved = now.distanceTo(lastSamplePos);
        lastSamplePos = now;
        lastSampleTick = tick;

        if (moved < minProgress.get()) {
            if (cooldown <= 0) {
                triggerRecovery("no-progress (" + String.format("%.2f", moved) + ")");
            }
        } else {
            // Progress is good; slowly forgive retries.
            if (retriesUsed > 0 && state == State.MONITORING) {
                retriesUsed = Math.max(0, retriesUsed - 1);
            }
            if (state == State.RECOVERING) {
                state = State.MONITORING;
                releaseControlHold();
            }
        }
    }

    private void triggerRecovery(String reason) {
        if (retriesUsed >= maxRetries.get()) {
            state = State.PAUSED_FAILED;
            CHAT_SERVICE.sendRaw("§c[StuckRecovery] Failed after " + retriesUsed + " retries (" + reason + "). Pausing.");
            if (pauseOnFail.get()) holdPause();
            return;
        }

        retriesUsed++;
        cooldown = recoveryCooldown.get();
        state = State.RECOVERING;
        CHAT_SERVICE.sendRaw("§e[StuckRecovery] Recovery " + retriesUsed + "/" + maxRetries.get() + " (" + reason + ").");

        switch (action.get()) {
            case PAUSE:
                holdPause();
                break;
            case JUMP:
                doJumpRecovery();
                break;
            case TOGGLE_FORWARD:
                doToggleForwardRecovery();
                break;
        }
    }

    private void holdPause() {
        HighwayService hwy = HighwayService.get();
        if (hwy == null) return;
        if (hwy.claimControl(HighwayService.ControlType.INPUT, this.getName(), 95) || hwy.isController(HighwayService.ControlType.INPUT, this.getName())) {
            INPUT_SERVICE.getClientHandler().overrideMovement(this.getName(), false, false, false, false);
        }
    }

    private void doJumpRecovery() {
        HighwayService hwy = HighwayService.get();
        if (hwy == null || MC.player == null) return;
        // Briefly force jump through input override; released after jumpHoldTicks.
        if (hwy.claimControl(HighwayService.ControlType.INPUT, this.getName(), 95) || hwy.isController(HighwayService.ControlType.INPUT, this.getName())) {
            INPUT_SERVICE.getClientHandler().overrideEverything(this.getName(), false, false, false, false, true, false);
            jumpHoldTicks = 2;
        }
    }

    private void doToggleForwardRecovery() {
        // Release our own hold so travel can re-assert; the cooldown prevents immediate re-trigger.
        releaseControlHold();
        // Also clear any sprint forcing from us (we don't own sprint).
        state = State.MONITORING;
    }

    private void releaseControlHold() {
        HighwayService hwy = HighwayService.get();
        try {
            INPUT_SERVICE.getClientHandler().clearOverride(this.getName());
        } catch (Exception ignored) {
        }
        if (hwy != null) {
            hwy.releaseControl(HighwayService.ControlType.INPUT, this.getName());
        }
    }
}
