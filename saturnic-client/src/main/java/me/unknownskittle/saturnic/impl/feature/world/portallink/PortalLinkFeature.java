package me.unknownskittle.saturnic.impl.feature.world.portallink;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class PortalLinkFeature extends Feature {

    public final IntSetting scanRadius = addSetting(new IntSetting("ScanRadius", 24, 8, 96));
    public final IntSetting scanIntervalTicks = addSetting(new IntSetting("ScanInterval", 40, 10, 200));
    public final BoolSetting recordSeenPortals = addSetting(new BoolSetting("RecordSeen", true));
    public final BoolSetting showPredictions = addSetting(new BoolSetting("ShowPredictions", true));
    public final BoolSetting showLinks = addSetting(new BoolSetting("ShowLinks", true));
    public final BoolSetting saveData = addSetting(new BoolSetting("SaveData", true));
    public final IntSetting maxStored = addSetting(new IntSetting("MaxStored", 500, 50, 5000));

    private final Map<String, PortalRecord> portals = new HashMap<>();
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    private String pendingSourceDim = null;
    private BlockPos pendingSourcePos = null;
    private long pendingSourceMs = 0;
    private String lastDimension = null;
    private long lastScanTick = 0;
    private long lastSaveMs = 0;

    public PortalLinkFeature() {
        super("PortalLink", "OW/Nether portal coordinate converter, link predictor/mapper, desync flagger (heuristic).", FeatureCategory.of("World"), "portallink", "netherlink");
    }

    @Override
    protected void onEnable() {
        load();
        pendingSourceDim = null;
        pendingSourcePos = null;
        pendingSourceMs = 0;
        lastDimension = MC.level != null ? currentDimensionKey() : null;
    }

    @Override
    protected void onDisable() {
        save();
        pendingSourceDim = null;
        pendingSourcePos = null;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPacket(PacketReceiveEvent event) {
        if (event == null) return;
        if (event.getPacket() instanceof ClientboundRespawnPacket) {
            // Dimension change likely portal/respawn. Capture source before client world switches fully.
            if (MC.player != null && MC.level != null) {
                pendingSourceDim = currentDimensionKey();
                pendingSourcePos = MC.player.blockPosition();
                pendingSourceMs = System.currentTimeMillis();
            }
        }
    }

    @SubscribeEvent
    public void onTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;
        String dim = currentDimensionKey();

        // Detect actual arrival after dimension change.
        if (lastDimension != null && !lastDimension.equals(dim) && pendingSourcePos != null && pendingSourceDim != null) {
            onDimensionArrival(pendingSourceDim, pendingSourcePos, dim, MC.player.blockPosition());
            pendingSourceDim = null;
            pendingSourcePos = null;
        }
        lastDimension = dim;

        long now = MC.level.getGameTime();
        if (recordSeenPortals.get() && now - lastScanTick >= scanIntervalTicks.get()) {
            lastScanTick = now;
            scanNearbyPortals();
        }

        this.clearDisplayInfo();
        this.addDisplayInfo("dim " + shortDim(dim));
        this.addDisplayInfo("portals " + portals.size());
        BlockPos p = MC.player.blockPosition();
        BlockPos conv = convert(p, dim);
        this.addDisplayInfo("conv " + conv.getX() + " " + conv.getY() + " " + conv.getZ());

        // Suggest safe build coords when nearest source in opposite dim would link to an unexpected portal.
        PortalRecord opp = nearestOppositeSource(dim, p);
        if (opp != null) {
            BlockPos target = PortalLinkResolver.scaledTarget(opp, dim);
            PortalLinkResolver.Prediction pred = PortalLinkResolver.predictLink(opp, new ArrayList<>(portals.values()), false);
            if (pred.target == null) {
                this.addDisplayInfo("suggest " + target.getX() + " " + target.getY() + " " + target.getZ() + " (UNCERTAIN)");
            } else if (pred.target.distToCenterSq(target.getX(), target.getY(), target.getZ()) > 16 * 16) {
                // Suggest building at target (or moving conflicting portal). Simple safe hint.
                this.addDisplayInfo("conflict -> build @" + target.getX() + " " + target.getY() + " " + target.getZ());
            } else if (pred.uncertain) {
                this.addDisplayInfo("link UNCERTAIN");
            }
        }

        long ms = System.currentTimeMillis();
        if (saveData.get() && ms - lastSaveMs > 30000) {
            lastSaveMs = ms;
            save();
        }
    }

    private void onDimensionArrival(String srcDim, BlockPos srcPos, String dstDim, BlockPos dstPos) {
        long now = System.currentTimeMillis();
        PortalRecord src = getOrCreate(srcDim, srcPos, now);
        src.lastUsedMs = now;
        src.lastArrivalDimension = dstDim;
        src.lastArrivalX = dstPos.getX();
        src.lastArrivalY = dstPos.getY();
        src.lastArrivalZ = dstPos.getZ();

        PortalRecord dst = getOrCreate(dstDim, dstPos, now);
        dst.lastSeenMs = now;

        // Asymmetry check: if dst was used before and returned somewhere else than src.
        if (dst.lastArrivalDimension != null && dst.lastArrivalDimension.equals(srcDim)) {
            double dx = dst.lastArrivalX - srcPos.getX();
            double dz = dst.lastArrivalZ - srcPos.getZ();
            if (Math.sqrt(dx * dx + dz * dz) > 16) {
                CHAT_SERVICE.sendRaw("§c[PortalLink] Asymmetric link detected: " + fmt(src) + " -> " + fmt(dst) + " but returns to " + dst.lastArrivalX + "," + dst.lastArrivalY + "," + dst.lastArrivalZ);
            }
        }

        CHAT_SERVICE.sendRaw("§7[PortalLink] Recorded: " + fmt(src) + " -> " + fmt(dst));
        save();
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null || MC.level == null) return;
        if (!showPredictions.get() && !showLinks.get()) return;
        String dim = currentDimensionKey();
        BlockPos player = MC.player.blockPosition();

        // Render nearby known portals in current dimension and predicted link lines.
        int drawn = 0;
        for (PortalRecord r : portals.values()) {
            if (r == null || !dim.equals(r.dimension)) continue;
            if (r.distToCenterSq(player.getX(), player.getY(), player.getZ()) > 256.0 * 256.0) continue;
            AABB box = new AABB(r.x, r.y, r.z, r.x + 1, r.y + 2, r.z + 1);
            RenderUtil.drawBoxLines(box, new Color(170, 0, 255, 160), false, true, 1.0f);

            if (showPredictions.get()) {
                PortalLinkResolver.Prediction pred = PortalLinkResolver.predictLink(r, new ArrayList<>(portals.values()), false);
                if (pred.target != null && pred.target.dimension.equals(dim)) {
                    // Same-dimension draw (rare) or not expected; skip
                }
                // Draw predicted target in destination coords converted back for visualization when viewing destination dim
            }
            drawn++;
            if (drawn > 200) break;
        }

        // Draw actual arrival links as lines when both endpoints are in current dimension (not possible cross-dim), 
        // and draw scaled target marker for selected/nearest portal.
        PortalRecord nearest = nearestPortal(dim, player);
        if (nearest != null) {
            PortalLinkResolver.Prediction pred = PortalLinkResolver.predictLink(nearest, new ArrayList<>(portals.values()), false);
            BlockPos scaled = PortalLinkResolver.scaledTarget(nearest, PortalLinkResolver.isNether(dim) ? "minecraft:overworld" : "minecraft:the_nether");
            // If player is in destination dimension, render marker at scaled target.
            // If player is in source dimension, render marker at local portal and show prediction in text.
            if (showPredictions.get()) {
                // Marker in current dimension at scaled coordinate when it matches current dimension context.
                if (PortalLinkResolver.isNether(dim)) {
                    // in nether: show overworld target converted? scaled gives overworld coords; not same dim.
                } else {
                    // in overworld: scaled gives nether coords.
                }
            }

            // Draw line to actual arrival if arrival is in same dimension (impossible) - skip.
            // Draw line to predicted portal if that predicted portal exists in this dimension.
            if (pred.target != null && pred.target.dimension.equals(dim)) {
                RenderUtil.drawLine(new Vec3(nearest.x + 0.5, nearest.y + 1, nearest.z + 0.5),
                        new Vec3(pred.target.x + 0.5, pred.target.y + 1, pred.target.z + 0.5),
                        pred.uncertain ? new Color(255, 200, 0, 200) : new Color(0, 255, 140, 200), 1.5f);
            }

            // For current-dimension nearest portal, render scaled target marker in THIS dimension only when this is the destination dimension of some other record.
            // Also render "expected" marker in current dim if nearest belongs to opposite dim: not applicable.

            if (pred.target != null && pred.target.dimension.equals(dim)) {
                // already drawn
            } else if (showPredictions.get()) {
                // If we are in destination dim, find nearest source from opposite dim and mark its scaled target here.
                PortalRecord oppositeNearest = nearestOppositeSource(dim, player);
                if (oppositeNearest != null) {
                    BlockPos target = PortalLinkResolver.scaledTarget(oppositeNearest, dim);
                    AABB marker = new AABB(target.getX(), target.getY(), target.getZ(), target.getX() + 1, target.getY() + 2, target.getZ() + 1);
                    PortalLinkResolver.Prediction p2 = PortalLinkResolver.predictLink(oppositeNearest, new ArrayList<>(portals.values()), false);
                    Color c = p2.uncertain ? new Color(255, 180, 0, 180) : new Color(0, 220, 255, 180);
                    RenderUtil.drawBoxLines(marker, c, false, true, 1.5f);
                    RenderUtil.drawLine(new Vec3(player.getX(), player.getY() + 1, player.getZ()), new Vec3(target.getX() + 0.5, target.getY() + 1, target.getZ() + 0.5), c, 1.0f);
                }
            }
        }
    }

    private PortalRecord nearestPortal(String dim, BlockPos player) {
        PortalRecord best = null;
        double bestD = Double.MAX_VALUE;
        for (PortalRecord r : portals.values()) {
            if (r == null || !dim.equals(r.dimension)) continue;
            double d = r.distToCenterSq(player.getX(), player.getY(), player.getZ());
            if (d < bestD) { bestD = d; best = r; }
        }
        return bestD <= 128 * 128 ? best : null;
    }

    private PortalRecord nearestOppositeSource(String currentDim, BlockPos player) {
        String srcDim = PortalLinkResolver.isNether(currentDim) ? "minecraft:overworld" : "minecraft:the_nether";
        PortalRecord best = null;
        double bestD = Double.MAX_VALUE;
        for (PortalRecord r : portals.values()) {
            if (r == null || !r.dimension.equals(srcDim)) continue;
            BlockPos target = PortalLinkResolver.scaledTarget(r, currentDim);
            double dx = target.getX() - player.getX();
            double dz = target.getZ() - player.getZ();
            double d = dx * dx + dz * dz;
            if (d < bestD) { bestD = d; best = r; }
        }
        return bestD <= 256.0 * 256.0 ? best : null;
    }

    private void scanNearbyPortals() {
        if (MC.player == null || MC.level == null) return;
        BlockPos center = MC.player.blockPosition();
        int r = scanRadius.get();
        int found = 0;
        int budget = 6000; // cap per scan
        for (int y = Math.max(MC.level.getMinY(), center.getY() - 32); y <= Math.min(center.getY() + 32, MC.level.getMinY() + MC.level.getHeight() - 1) && budget > 0; y++) {
            for (int x = center.getX() - r; x <= center.getX() + r && budget > 0; x++) {
                for (int z = center.getZ() - r; z <= center.getZ() + r && budget > 0; z++) {
                    budget--;
                    BlockState st = MC.level.getBlockState(new BlockPos(x, y, z));
                    if (st == null || !st.is(Blocks.NETHER_PORTAL)) continue;
                    // Normalize to block pos; avoid flooding by storing exact portal blocks is cheap but capped.
                    PortalRecord rec = getOrCreate(currentDimensionKey(), new BlockPos(x, y, z), System.currentTimeMillis());
                    rec.lastSeenMs = System.currentTimeMillis();
                    found++;
                    if (found > 200) return;
                }
            }
        }
    }

    private PortalRecord getOrCreate(String dim, BlockPos pos, long now) {
        PortalRecord r = new PortalRecord(dim, pos.getX(), pos.getY(), pos.getZ(), now);
        String key = r.key();
        PortalRecord existing = portals.get(key);
        if (existing != null) return existing;
        if (portals.size() >= maxStored.get()) {
            // drop oldest
            PortalRecord oldest = portals.values().stream().min(Comparator.comparingLong(a -> a.lastSeenMs)).orElse(null);
            if (oldest != null) portals.remove(oldest.key());
        }
        portals.put(key, r);
        return r;
    }

    public static BlockPos convert(BlockPos pos, String currentDim) {
        if (pos == null) return BlockPos.ZERO;
        if (PortalLinkResolver.isNether(currentDim)) {
            return new BlockPos(pos.getX() * 8, pos.getY(), pos.getZ() * 8);
        }
        return new BlockPos(Math.floorDiv(pos.getX(), 8), pos.getY(), Math.floorDiv(pos.getZ(), 8));
    }

    private void save() {
        if (!saveData.get()) return;
        try {
            Path dir = baseDir();
            Files.createDirectories(dir);
            Path file = dir.resolve("portals-" + safeName(currentServerKey()) + ".json");
            Files.writeString(file, gson.toJson(portals.values()), StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    private void load() {
        try {
            Path file = baseDir().resolve("portals-" + safeName(currentServerKey()) + ".json");
            if (!Files.exists(file)) return;
            PortalRecord[] arr = gson.fromJson(Files.readString(file, StandardCharsets.UTF_8), PortalRecord[].class);
            if (arr == null) return;
            for (PortalRecord r : arr) if (r != null) portals.put(r.key(), r);
        } catch (Exception ignored) {}
    }

    private Path baseDir() {
        return CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("portallink");
    }

    private String currentDimensionKey() {
        if (MC.level == null) return "unknown";
        return MC.level.dimension().toString();
    }

    private String currentServerKey() {
        ServerData server = MC.getCurrentServer();
        return server == null ? "singleplayer" : server.ip.toLowerCase(Locale.ROOT);
    }

    private static String safeName(String s) { return s.replaceAll("[^a-zA-Z0-9._-]", "_"); }

    private static String shortDim(String dim) {
        if (PortalLinkResolver.isNether(dim)) return "Nether";
        if (PortalLinkResolver.isOverworld(dim)) return "Overworld";
        return dim;
    }

    private static String fmt(PortalRecord r) {
        return shortDim(r.dimension) + " " + r.x + "," + r.y + "," + r.z;
    }
}
