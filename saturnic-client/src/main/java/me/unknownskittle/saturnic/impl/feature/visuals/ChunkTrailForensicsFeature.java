package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.*;
import java.util.ArrayDeque;
import java.util.Deque;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class ChunkTrailForensicsFeature extends Feature {

    private static final class Sample {
        final double x;
        final double z;
        final long timeMs;
        Sample(double x, double z, long timeMs) { this.x = x; this.z = z; this.timeMs = timeMs; }
    }

    public final IntSetting windowSeconds = addSetting(new IntSetting("WindowSeconds", 30, 5, 300));
    public final IntSetting minSamples = addSetting(new IntSetting("MinSamples", 8, 3, 100));
    public final IntSetting maxSamples = addSetting(new IntSetting("MaxSamples", 200, 20, 2000));
    public final IntSetting markerSeconds = addSetting(new IntSetting("MarkerSeconds", 30, 5, 300));

    private final Deque<Sample> samples = new ArrayDeque<>();
    private double headingDeg = 0;
    private double speedBps = 0;
    private double confidence = 0;
    private Vec3 lastCenter = null;
    private long lastEstimateMs = 0;

    public ChunkTrailForensicsFeature() {
        super("ChunkTrailForensics", "Heuristic chunk-load trail analysis: estimates heading/speed from recent chunk load directionality.", FeatureCategory.of("Render"), "chunktrail", "trailforensics");
    }

    @Override
    protected void onDisable() {
        samples.clear();
        lastCenter = null;
        confidence = 0;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPacket(PacketReceiveEvent event) {
        if (event == null || MC.level == null) return;
        if (!(event.getPacket() instanceof ClientboundLevelChunkWithLightPacket pkt)) return;
        // Chunk center in block coords
        double x = (pkt.getX() << 4) + 8.0;
        double z = (pkt.getZ() << 4) + 8.0;
        long now = System.currentTimeMillis();
        samples.addLast(new Sample(x, z, now));
        while (samples.size() > maxSamples.get()) samples.removeFirst();
        prune(now);
    }

    @SubscribeEvent
    public void onTick(PreTickEvent event) {
        prune(System.currentTimeMillis());
        recompute();

        this.clearDisplayInfo();
        if (samples.size() < minSamples.get() || confidence < 0.05) {
            this.addDisplayInfo("Collecting...");
            this.addDisplayInfo("samples " + samples.size());
            return;
        }
        this.addDisplayInfo(String.format("Heading: %.0f°", headingDeg));
        this.addDisplayInfo(String.format("Speed: %.2f b/s (est)", speedBps));
        this.addDisplayInfo(String.format("Confidence: %.0f%%", confidence * 100));
        this.addDisplayInfo("samples " + samples.size());
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null || lastCenter == null) return;
        if (System.currentTimeMillis() - lastEstimateMs > markerSeconds.get() * 1000L) return;
        if (confidence < 0.05) return;

        // Draw a direction line from estimated center
        Vec3 start = lastCenter;
        double rad = Math.toRadians(headingDeg);
        double len = Math.max(16, Math.min(96, speedBps * 10));
        Vec3 end = start.add(-Math.sin(rad) * len, 0, Math.cos(rad) * len);

        // Render as small boxes along the line (RenderUtil has no line helper exposed here)
        int steps = 12;
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            double x = start.x + (end.x - start.x) * t;
            double z = start.z + (end.z - start.z) * t;
            double y = MC.player.getY();
            AABB box = new AABB(x - 0.2, y, z - 0.2, x + 0.2, y + 0.4, z + 0.2);
            RenderUtil.drawBoxLines(box, new Color(255, 170, 0, 180), true, false, 0f);
        }
        AABB centerBox = new AABB(start.x - 0.5, MC.player.getY(), start.z - 0.5, start.x + 0.5, MC.player.getY() + 1.0, start.z + 0.5);
        RenderUtil.drawBoxLines(centerBox, new Color(0, 220, 255, 200), true, true, 1.5f);
    }

    private void prune(long now) {
        long cutoff = now - windowSeconds.get() * 1000L;
        while (!samples.isEmpty() && samples.peekFirst().timeMs < cutoff) samples.removeFirst();
    }

    private void recompute() {
        if (samples.size() < minSamples.get()) {
            confidence = 0;
            return;
        }
        // Weighted centroid + weighted linear trend (recent samples weighted higher)
        long now = System.currentTimeMillis();
        double sumW = 0, sumX = 0, sumZ = 0, sumT = 0;
        for (Sample s : samples) {
            double ageSec = (now - s.timeMs) / 1000.0;
            double w = 1.0 / (1.0 + ageSec);
            sumW += w; sumX += s.x * w; sumZ += s.z * w; sumT += s.timeMs * w;
        }
        if (sumW <= 0) { confidence = 0; return; }
        double cx = sumX / sumW;
        double cz = sumZ / sumW;
        lastCenter = new Vec3(cx, 0, cz);

        // Estimate direction by comparing early vs late weighted centroids
        double earlyX=0,earlyZ=0,earlyW=0,lateX=0,lateZ=0,lateW=0;
        long mid = (long) (sumT / sumW);
        for (Sample s : samples) {
            double ageSec = (now - s.timeMs) / 1000.0;
            double w = 1.0 / (1.0 + ageSec);
            if (s.timeMs <= mid) { earlyX += s.x*w; earlyZ += s.z*w; earlyW += w; }
            else { lateX += s.x*w; lateZ += s.z*w; lateW += w; }
        }
        if (earlyW == 0 || lateW == 0) { confidence = 0; return; }
        double ex = earlyX/earlyW, ez = earlyZ/earlyW;
        double lx = lateX/lateW, lz = lateZ/lateW;
        double dx = lx - ex;
        double dz = lz - ez;
        double dist = Math.sqrt(dx*dx + dz*dz);

        if (dist < 1.0) {
            confidence = Math.min(0.2, samples.size() / 200.0);
            speedBps = 0;
            // keep previous heading
        } else {
            headingDeg = Math.toDegrees(Math.atan2(-dx, dz)); // MC yaw-like
            long minT = Long.MAX_VALUE, maxT = Long.MIN_VALUE;
            for (Sample s : samples) { if (s.timeMs < minT) minT = s.timeMs; if (s.timeMs > maxT) maxT = s.timeMs; }
            double spanSec = Math.max(1.0, (maxT - minT) / 1000.0);
            speedBps = dist / spanSec;
            confidence = Math.max(0.05, Math.min(1.0, (dist / 64.0) * Math.min(1.0, samples.size() / 40.0)));
        }
        lastEstimateMs = now;
    }
}
