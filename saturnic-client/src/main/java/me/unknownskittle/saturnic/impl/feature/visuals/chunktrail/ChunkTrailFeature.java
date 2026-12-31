package me.unknownskittle.saturnic.impl.feature.visuals.chunktrail;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.core.rotation.model.RotationRequest;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import me.unknownskittle.saturnic.impl.feature.highway.HighwayService;
import me.unknownskittle.saturnic.impl.feature.world.newchunks.ChunkRecord;
import me.unknownskittle.saturnic.impl.feature.world.newchunks.NewChunksFeature;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class ChunkTrailFeature extends Feature {

    private enum ChaseState { IDLE, FOLLOWING, STOPPED }

    public final BoolSetting useNewChunks = addSetting(new BoolSetting("UseNewChunks", true));
    public final IntSetting scanIntervalTicks = addSetting(new IntSetting("ScanInterval", 40, 10, 200));
    public final IntSetting minTrailLength = addSetting(new IntSetting("MinLength", 6, 2, 200));
    public final IntSetting maxTrails = addSetting(new IntSetting("MaxTrails", 5, 1, 20));
    public final BoolSetting saveTrails = addSetting(new BoolSetting("SaveTrails", true));

    public final BoolSetting chaser = addSetting(new BoolSetting("Chaser", false));
    public final IntSetting targetTrailIndex = addSetting(new IntSetting("TrailIndex", 0, 0, 20));
    public final DoubleSetting minConfidence = addSetting(new DoubleSetting("MinConfidence", 0.25, 0.0, 1.0));
    public final IntSetting minHealth = addSetting(new IntSetting("MinHealth", 8, 0, 36));
    public final IntSetting minElytraDurability = addSetting(new IntSetting("MinElytraDur", 20, 0, 432));
    public final IntSetting minRockets = addSetting(new IntSetting("MinRockets", 0, 0, 576));
    public final BoolSetting stopOnSetback = addSetting(new BoolSetting("StopOnSetback", true));
    public final BoolSetting stopOnManualInput = addSetting(new BoolSetting("StopOnManualInput", true));

    private final List<ChunkTrailRecord> trails = new ArrayList<>();
    private final Set<String> visited = new HashSet<>();
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private long lastScanTick = 0;
    private ChaseState chaseState = ChaseState.IDLE;
    private boolean setbackSeen = false;
    private long lastSaveMs = 0;
    private boolean ownsInput = false;
    private boolean ownsRotation = false;

    public ChunkTrailFeature() {
        super("ChunkTrail", "Finds/scored chunk trails from NewChunks data and can chase a selected trail (heuristic).", FeatureCategory.of("Render"), "chunktrail", "trailforensics", "chunktrailforensics");
        targetTrailIndex.setShowCondition(chaser::get);
        minConfidence.setShowCondition(chaser::get);
    }

    @Override
    protected void onEnable() {
        trails.clear();
        visited.clear();
        chaseState = ChaseState.IDLE;
        setbackSeen = false;
        load();
    }

    @Override
    protected void onDisable() {
        releaseControl();
        trails.clear();
        visited.clear();
        chaseState = ChaseState.IDLE;
        setbackSeen = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPacket(PacketReceiveEvent event) {
        if (stopOnSetback.get() && event != null && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
            setbackSeen = true;
        }
    }

    @SubscribeEvent
    public void onTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) {
            releaseControl();
            return;
        }

        long nowTick = MC.level.getGameTime();
        if (nowTick - lastScanTick >= scanIntervalTicks.get()) {
            lastScanTick = nowTick;
            rebuildTrails();
            if (saveTrails.get() && System.currentTimeMillis() - lastSaveMs > 30000) {
                lastSaveMs = System.currentTimeMillis();
                save();
            }
        }

        this.clearDisplayInfo();
        this.addDisplayInfo("trails " + trails.size());
        if (!trails.isEmpty()) {
            ChunkTrailRecord best = trails.get(0);
            this.addDisplayInfo("best len " + (int) best.length + " conf " + Math.round(best.confidence * 100) + "%");
        }

        if (!chaser.get()) {
            chaseState = ChaseState.IDLE;
            releaseControl();
            return;
        }

        if (shouldStopChase()) {
            chaseState = ChaseState.STOPPED;
            releaseControl();
            this.addDisplayInfo("CHASE STOP");
            return;
        }

        followTrail();
    }

    private boolean shouldStopChase() {
        if (MC.player == null) return true;
        if (stopOnSetback.get() && setbackSeen) return true;
        if (stopOnManualInput.get() && hasManualInput()) return true;
        if (MC.player.getHealth() + MC.player.getAbsorptionAmount() <= minHealth.get()) return true;

        // Low elytra
        var chest = MC.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
        if (!chest.isEmpty() && chest.is(Items.ELYTRA)) {
            int remaining = chest.getMaxDamage() - chest.getDamageValue();
            if (remaining <= minElytraDurability.get()) return true;
        }
        // Low rockets
        if (countRockets() < minRockets.get()) return true;

        ChunkTrailRecord t = selectedTrail();
        if (t == null) return true;
        if (t.confidence < minConfidence.get()) return true;
        return false;
    }

    private boolean hasManualInput() {
        // Physical key press while module is trying to steer.
        return MC.options.keyUp.isDown() || MC.options.keyDown.isDown() || MC.options.keyLeft.isDown() || MC.options.keyRight.isDown() || MC.options.keyJump.isDown();
    }

    private int countRockets() {
        int count = 0;
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            var st = MC.player.getInventory().getItem(i);
            if (!st.isEmpty() && st.is(Items.FIREWORK_ROCKET)) count += st.getCount();
        }
        return count;
    }

    private void followTrail() {
        ChunkTrailRecord trail = selectedTrail();
        if (trail == null || trail.points.isEmpty()) {
            chaseState = ChaseState.STOPPED;
            releaseControl();
            return;
        }
        chaseState = ChaseState.FOLLOWING;

        BlockPos playerPos = MC.player.blockPosition();
        long[] next = null;
        double best = Double.MAX_VALUE;
        for (long[] p : trail.points) {
            String vk = trail.dimension + "@" + p[0] + "," + p[1];
            if (visited.contains(vk)) continue;
            double d = distSqChunk(playerPos, p[0], p[1]);
            if (d < best) { best = d; next = p; }
        }
        // If all visited, reset visited (loop/fork handling baseline)
        if (next == null) {
            visited.clear();
            for (long[] p : trail.points) {
                String vk = trail.dimension + "@" + p[0] + "," + p[1];
                double d = distSqChunk(playerPos, p[0], p[1]);
                if (d < best) { best = d; next = p; }
            }
        }
        if (next == null) { releaseControl(); return; }

        // Mark near points visited
        for (long[] p : trail.points) {
            if (distSqChunk(playerPos, p[0], p[1]) < 24 * 24) {
                visited.add(trail.dimension + "@" + p[0] + "," + p[1]);
            }
        }

        double tx = (next[0] * 16) + 8.0;
        double tz = (next[1] * 16) + 8.0;
        double dx = tx - MC.player.getX();
        double dz = tz - MC.player.getZ();
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0f);

        HighwayService hwy = HighwayService.get();
        if (hwy != null) {
            ownsRotation = hwy.claimControl(HighwayService.ControlType.ROTATION, this.getName(), 70) || hwy.isController(HighwayService.ControlType.ROTATION, this.getName());
            ownsInput = hwy.claimControl(HighwayService.ControlType.INPUT, this.getName(), 70) || hwy.isController(HighwayService.ControlType.INPUT, this.getName());
        } else {
            ownsRotation = true;
            ownsInput = true;
        }

        if (ownsRotation) {
            ROTATION_SERVICE.getRequestHandler().submit(new RotationRequest(this.getName(), 6, yaw, MC.player.getXRot()));
        }
        if (ownsInput) {
            // Simple forward follow; existing travel modules can be used instead if preferred.
            INPUT_SERVICE.getClientHandler().overrideMovement(this.getName(), true, false, false, false);
        }
        this.addDisplayInfo("CHASE " + (int) Math.sqrt(best) + "m");
    }

    private double distSqChunk(BlockPos playerPos, long cx, long cz) {
        double tx = (cx * 16) + 8.0;
        double tz = (cz * 16) + 8.0;
        double dx = tx - playerPos.getX();
        double dz = tz - playerPos.getZ();
        return dx * dx + dz * dz;
    }

    private ChunkTrailRecord selectedTrail() {
        if (trails.isEmpty()) return null;
        int idx = Math.max(0, Math.min(targetTrailIndex.get(), trails.size() - 1));
        return trails.get(idx);
    }

    private void rebuildTrails() {
        NewChunksFeature nc = FEATURE_SERVICE.getStorage().getByClass(NewChunksFeature.class);
        if (nc == null || !nc.isEnabled()) {
            if (useNewChunks.get()) {
                trails.clear();
                return;
            }
        }
        if (nc == null) { trails.clear(); return; }

        String dim = nc.getCurrentDimensionKeyPublic();
        Map<String, ChunkRecord> records = nc.getRecords();
        List<ChunkRecord> candidates = new ArrayList<>();
        for (ChunkRecord r : records.values()) {
            if (r == null || !dim.equals(r.dimension)) continue;
            if (r.status == ChunkRecord.Status.NEW) candidates.add(r);
            // OLD/NEW boundary detection not available when OLD is not auto-classified; use NEW trail clustering.
        }
        if (candidates.isEmpty()) { trails.clear(); return; }

        // Group by row/column lines (simple, fast baseline)
        List<ChunkTrailRecord> found = new ArrayList<>();
        found.addAll(buildLines(candidates, dim, true));  // constant Z (east-west line)
        found.addAll(buildLines(candidates, dim, false)); // constant X (north-south line)

        // score and sort
        for (ChunkTrailRecord t : found) scoreTrail(t);
        found.sort(Comparator.comparingDouble((ChunkTrailRecord t) -> t.score).reversed());

        // de-dup similar
        List<ChunkTrailRecord> uniq = new ArrayList<>();
        for (ChunkTrailRecord t : found) {
            if (t.points.size() < minTrailLength.get()) continue;
            boolean dup = false;
            for (ChunkTrailRecord u : uniq) {
                if (sameLine(u, t)) { dup = true; break; }
            }
            if (!dup) uniq.add(t);
            if (uniq.size() >= maxTrails.get()) break;
        }

        trails.clear();
        trails.addAll(uniq);
    }

    private List<ChunkTrailRecord> buildLines(List<ChunkRecord> candidates, String dim, boolean constantZ) {
        // key -> sorted list of coords along axis
        java.util.Map<Long, List<Long>> groups = new java.util.HashMap<>();
        for (ChunkRecord r : candidates) {
            long key = constantZ ? r.chunkZ : r.chunkX;
            long val = constantZ ? r.chunkX : r.chunkZ;
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(val);
        }
        List<ChunkTrailRecord> out = new ArrayList<>();
        for (Map.Entry<Long, List<Long>> e : groups.entrySet()) {
            List<Long> vals = e.getValue();
            vals.sort(Long::compareTo);
            List<Long> run = new ArrayList<>();
            for (int i = 0; i < vals.size(); i++) {
                long v = vals.get(i);
                if (run.isEmpty() || v - run.get(run.size() - 1) <= 2) { // allow small gaps
                    run.add(v);
                } else {
                    addRun(out, dim, e.getKey(), run, constantZ);
                    run = new ArrayList<>();
                    run.add(v);
                }
            }
            addRun(out, dim, e.getKey(), run, constantZ);
        }
        return out;
    }

    private void addRun(List<ChunkTrailRecord> out, String dim, long fixed, List<Long> run, boolean constantZ) {
        if (run.size() < minTrailLength.get()) return;
        ChunkTrailRecord t = new ChunkTrailRecord();
        t.dimension = dim;
        t.createdMs = System.currentTimeMillis();
        t.id = dim + ":" + (constantZ ? "z" : "x") + fixed + ":" + run.get(0) + "-" + run.get(run.size()-1);
        for (Long v : run) {
            long cx = constantZ ? v : fixed;
            long cz = constantZ ? fixed : v;
            t.points.add(new long[]{cx, cz});
        }
        out.add(t);
    }

    private void scoreTrail(ChunkTrailRecord t) {
        t.length = t.points.size();
        t.width = 1; // line cluster baseline
        t.straightness = 1.0; // axis-aligned lines are straight
        // confidence based on length and NewChunks confidence
        NewChunksFeature nc = FEATURE_SERVICE.getStorage().getByClass(NewChunksFeature.class);
        double avgConf = 0.0;
        int n = 0;
        if (nc != null) {
            for (long[] p : t.points) {
                ChunkRecord r = nc.getRecords().get(t.dimension + "@" + p[0] + "," + p[1]);
                if (r != null) { avgConf += r.confidence; n++; }
            }
        }
        avgConf = n == 0 ? 0.2 : avgConf / n;
        double lenScore = Math.min(1.0, t.length / 40.0);
        t.confidence = Math.max(0.05, Math.min(1.0, (lenScore * 0.6) + (avgConf * 0.4)));
        t.score = t.length * (0.5 + t.confidence);
    }

    private boolean sameLine(ChunkTrailRecord a, ChunkTrailRecord b) {
        if (!a.dimension.equals(b.dimension)) return false;
        if (a.points.isEmpty() || b.points.isEmpty()) return false;
        long[] a0 = a.points.get(0), a1 = a.points.get(a.points.size()-1);
        long[] b0 = b.points.get(0), b1 = b.points.get(b.points.size()-1);
        boolean aConstZ = a0[1] == a1[1];
        boolean bConstZ = b0[1] == b1[1];
        if (aConstZ != bConstZ) return false;
        if (aConstZ) return a0[1] == b0[1] && Math.max(a0[0], b0[0]) <= Math.min(a1[0], b1[0]) + 2;
        return a0[0] == b0[0] && Math.max(a0[1], b0[1]) <= Math.min(a1[1], b1[1]) + 2;
    }

    private void save() {
        try {
            Path dir = baseDir();
            Files.createDirectories(dir);
            Path file = dir.resolve("trails-" + safeName(currentServerKey()) + ".json");
            Files.writeString(file, gson.toJson(trails), StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    private void load() {
        try {
            Path file = baseDir().resolve("trails-" + safeName(currentServerKey()) + ".json");
            if (!Files.exists(file)) return;
            ChunkTrailRecord[] arr = gson.fromJson(Files.readString(file, StandardCharsets.UTF_8), ChunkTrailRecord[].class);
            if (arr == null) return;
            trails.clear();
            for (ChunkTrailRecord t : arr) if (t != null) trails.add(t);
        } catch (Exception ignored) {}
    }

    private Path baseDir() { return CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("chunktrail"); }
    private String currentServerKey() {
        ServerData server = MC.getCurrentServer();
        return server == null ? "singleplayer" : server.ip.toLowerCase(Locale.ROOT);
    }
    private static String safeName(String s) { return s.replaceAll("[^a-zA-Z0-9._-]", "_"); }

    private void releaseControl() {
        HighwayService hwy = HighwayService.get();
        try { ROTATION_SERVICE.getRequestHandler().cancel(this.getName()); } catch (Exception ignored) {}
        try { INPUT_SERVICE.getClientHandler().clearOverride(this.getName()); } catch (Exception ignored) {}
        if (hwy != null) hwy.releaseAll(this.getName());
        ownsInput = false;
        ownsRotation = false;
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null) return;
        int i = 0;
        for (ChunkTrailRecord t : trails) {
            Color c = (i == Math.max(0, Math.min(targetTrailIndex.get(), trails.size()-1))) ? new Color(0, 255, 200, 200) : new Color(255, 160, 0, 140);
            for (long[] p : t.points) {
                int minX = (int)(p[0] << 4);
                int minZ = (int)(p[1] << 4);
                AABB box = new AABB(minX, MC.player.getY() - 1, minZ, minX + 16, MC.player.getY() - 0.8, minZ + 16);
                RenderUtil.drawBoxLines(box, c, false, true, 1.0f);
            }
            i++;
            if (i > 10) break;
        }
    }
}
