package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import java.awt.Color;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.List;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class GhostRunFeature extends Feature {

    public enum GhostMode { NONE, TRAIL, POSITION }

    public final EnumSetting<GhostMode> mode = addSetting(new EnumSetting<>("Mode", GhostMode.TRAIL));
    public final IntSetting maxTicks = addSetting(new IntSetting("MaxTicks", 600, 10, 6000));
    public final DoubleSetting ghostAlpha = addSetting(new DoubleSetting("Alpha", 0.3, 0.1, 1.0));
    public final BoolSetting showDistance = addSetting(new BoolSetting("ShowDistance", true));
    public final BoolSetting ghostPreview = addSetting(new BoolSetting("GhostPreview", true));

    // Ring buffer for recorded states
    private static final int MAX_RECORDS = 600;
    private final RecordedState[] recordBuffer = new RecordedState[MAX_RECORDS];
    private int recordIndex = 0;
    private int recordCount = 0;
    private long startTick = 0;
    private boolean isRecording = false;
    private boolean isReplaying = false;
    private int replayStartTick = 0;
    private int replayOffset = 0;

    public GhostRunFeature() {
        super("GhostRun", "Record and replay movement runs as translucent ghosts.", FeatureCategory.of("Movement"), "ghostrun");
    }

    @Override
    public void onEnable() {
        // Initialize ring buffer
        Arrays.fill(recordBuffer, new RecordedState());
        recordIndex = 0;
        recordCount = 0;
        isRecording = true;
        isReplaying = false;
        startTick = MC.level != null ? MC.level.getGameTime() : 0;
    }

    @Override
    public void onDisable() {
        isRecording = false;
        isReplaying = false;
    }

    @SubscribeEvent
    private void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        if (mode.get() == GhostMode.NONE) {
            release();
            return;
        }

        if (isRecording) {
            recordTick();
        } else if (isReplaying) {
            replayTick();
        }
    }

    @SubscribeEvent
    private void onRender3D(Render3DEvent event) {
        if (MC.player == null || MC.level == null) return;
        if (mode.get() == GhostMode.NONE) return;

        PoseStack matrices = event.getMatrices();
        float tickDelta = event.getTickDelta();

        if (mode.get() == GhostMode.TRAIL) {
            renderTrail(matrices, tickDelta);
        } else if (mode.get() == GhostMode.POSITION) {
            renderPositionGhost(matrices, tickDelta);
        }
    }

    private void recordTick() {
        recordBuffer[recordIndex] = new RecordedState(
                MC.level.getGameTime(),
                MC.player.getX(),
                MC.player.getY(),
                MC.player.getZ(),
                MC.player.getDeltaMovement()
        );

        recordIndex++;
        if (recordIndex >= MAX_RECORDS) recordIndex = 0;
        if (recordCount < MAX_RECORDS) recordCount++;

        // Auto-switch to replay after max ticks
        if (recordCount >= maxTicks.get()) {
            isRecording = false;
            isReplaying = true;
            replayStartTick = (int)MC.level.getGameTime();
            replayOffset = 0;
        }
    }

    private void replayTick() {
        // Calculate which record index we should be at
        int elapsedTicks = (int)(MC.level.getGameTime() - replayStartTick);
        int recordIndex = (elapsedTicks / 2) % MAX_RECORDS; // assuming 20tps, roughly every 2 game ticks = 1 real tick
        // Actually, let's just use game time modulo
        int idx = (int)(MC.level.getGameTime() - replayStartTick) % MAX_RECORDS;
        if (idx < 0) idx += MAX_RECORDS;

        RecordedState state = recordBuffer[idx];
        if (state.tick == 0) return; // not recorded yet

        // Apply the recorded position and velocity
        // We'll do this in onDisable or via a separate method
        // For now, just store the target state
        this.replayOffset = idx;
    }

    private void renderTrail(PoseStack matrices, float tickDelta) {
        // Find the earliest record we should show
        int startIdx = (recordIndex - recordCount + MAX_RECORDS) % MAX_RECORDS;
        int endIdx = recordIndex;

        // Draw lines between recorded positions
        PoseStack.Pose pose = matrices.last();

        for (int i = startIdx; i < endIdx; i++) {
            int idx = i % MAX_RECORDS;
            RecordedState a = recordBuffer[idx];
            RecordedState b = recordBuffer[(idx + 1) % MAX_RECORDS];

            if (a.tick == 0 || b.tick == 0) continue;

            // Calculate interpolation factor
            float t = (float)(MC.level.getGameTime() - a.tick) / (float)maxTicks.get();
            t = Mth.clamp(t, 0, 1);

            // Interpolate between a and b
            double x = a.x + (b.x - a.x) * t;
            double y = a.y + (b.y - a.y) * t;
            double z = a.z + (b.z - a.z) * t;

            float alpha = (float)(ghostAlpha.get() * (1.0f - (i / (float)recordCount)));
            Color color = new Color(100, 150, 255, (int)(255 * alpha));

            RenderUtil.drawLine(
                    new Vec3((float)a.x, (float)a.y, (float)a.z),
                    new Vec3((float)b.x, (float)b.y, (float)b.z),
                    color,
                    1.0f
            );
        }
    }

    private void renderPositionGhost(PoseStack matrices, float tickDelta) {
        // Find the record closest to our current position but from the recording
        int bestIdx = -1;
        long bestDiff = Long.MAX_VALUE;

        for (int i = 0; i < recordCount; i++) {
            int idx = (recordIndex - i + MAX_RECORDS) % MAX_RECORDS;
            RecordedState state = recordBuffer[idx];
            if (state.tick == 0) continue;

            // Calculate how far ahead/behind we are
            double diff = MC.player.getX() - state.x + (MC.player.getZ() - state.z); long diffLong = (long)Math.abs(diff);
            if (diffLong < Math.abs(bestDiff)) {
                bestDiff = diffLong;
                bestIdx = idx;
            }
        }

        if (bestIdx < 0) return;

        RecordedState state = recordBuffer[bestIdx];

        // Draw a ghost sphere at the recorded position
        double x = state.x;
        double y = state.y;
        double z = state.z;

        // Transform to world render coordinates
        // Simple approach: just draw a marker
        int color = ARGB.color((int)(255 * ghostAlpha.get()), 100, 200, 255);

        // Draw a small box at the position
        PoseStack.Pose pose = matrices.last();
        double scale = 0.5;

        // Transform position by camera
        // For now, just use the world coords directly for rendering
        RenderUtil.drawBoxLines(
                new AABB(x - scale, y - scale, z - scale, x + scale, y + scale, z + scale),
                new java.awt.Color(color >> 16 & 255, color >> 8 & 255, color & 255),
                false, true, 1.0f
        );

        // Show distance text
        if (showDistance.get() && bestIdx >= 0) {
            double dist = Math.sqrt(Math.pow(MC.player.getX() - state.x, 2) + Math.pow(MC.player.getZ() - state.z, 2));
            String text = "Ghost: " + (bestDiff > 0 ? "ahead" : "behind") + " " + (int)Math.abs(bestDiff) + " blocks";
            // Would need font rendering, skip for now
        }
    }

    private void release() {
        isRecording = false;
        isReplaying = false;
        recordCount = 0;
        recordIndex = 0;
    }

    // Helper class for recorded state
    private static class RecordedState {
        long tick = 0;
        double x = 0;
        double y = 0;
        double z = 0;
        Vec3 velocity = Vec3.ZERO;

        RecordedState() {}

        RecordedState(long tick, double x, double y, double z, Vec3 velocity) {
            this.tick = tick;
            this.x = x;
            this.y = y;
            this.z = z;
            this.velocity = velocity != null ? velocity : Vec3.ZERO;
        }
    }
}
