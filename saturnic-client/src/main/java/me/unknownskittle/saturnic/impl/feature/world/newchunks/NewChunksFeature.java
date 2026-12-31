package me.unknownskittle.saturnic.impl.feature.world.newchunks;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.ChunkDataEvent;
import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.ColorSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;

import java.awt.*;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class NewChunksFeature extends Feature {

    private static final class PendingChunkPacket {
        final int x;
        final int z;
        final String dimension;
        final long timeMs;
        final String summary;
        PendingChunkPacket(int x, int z, String dimension, long timeMs, String summary) {
            this.x = x; this.z = z; this.dimension = dimension; this.timeMs = timeMs; this.summary = summary;
        }
    }

    private static final class LiquidObservation {
        final long untilMs;
        final int chunkX;
        final int chunkZ;
        final String dimension;
        LiquidObservation(long untilMs, int chunkX, int chunkZ, String dimension) {
            this.untilMs = untilMs; this.chunkX = chunkX; this.chunkZ = chunkZ; this.dimension = dimension;
        }
    }

    public final BoolSetting flowingLiquidDetector = addSetting(new BoolSetting("FlowingLiquid", true));
    public final DoubleSetting flowingLiquidWeight = addSetting(new DoubleSetting("LiquidWeight", 0.45, 0.05, 1.0));
    public final IntSetting liquidWindowSeconds = addSetting(new IntSetting("LiquidWindowSec", 12, 2, 60));

    public final BoolSetting paletteDetector = addSetting(new BoolSetting("PaletteDetector", true));
    public final DoubleSetting paletteWeight = addSetting(new DoubleSetting("PaletteWeight", 0.35, 0.05, 1.0));

    public final BoolSetting versionBlockDetector = addSetting(new BoolSetting("VersionBlocks", true));
    public final DoubleSetting versionWeight = addSetting(new DoubleSetting("VersionWeight", 0.35, 0.05, 1.0));

    public final BoolSetting showNew = addSetting(new BoolSetting("ShowNew", true));
    public final BoolSetting showOld = addSetting(new BoolSetting("ShowOld", false));
    public final BoolSetting showUnknown = addSetting(new BoolSetting("ShowUnknown", true));
    public final IntSetting renderRangeChunks = addSetting(new IntSetting("RenderRange", 12, 2, 64));
    public final BoolSetting placeAtVoid = addSetting(new BoolSetting("Void", true));
    public final BoolSetting placeAtSky = addSetting(new BoolSetting("Sky", false));
    public final IntSetting renderHeight = addSetting(new IntSetting("CustomY", 80, -64, 320));
    public final BoolSetting useCustomY = addSetting(new BoolSetting("UseCustomY", false));
    public final BoolSetting fillSquares = addSetting(new BoolSetting("Fill", false));
    public final ColorSetting newColor = addSetting(new ColorSetting("NewColor", new Color(255, 70, 70, 170), true));
    public final ColorSetting oldColor = addSetting(new ColorSetting("OldColor", new Color(70, 255, 120, 140), true));
    public final ColorSetting unknownColor = addSetting(new ColorSetting("UnknownColor", new Color(180, 180, 180, 90), true));

    public final BoolSetting savePerServerDimension = addSetting(new BoolSetting("SavePerServerDim", true));
    public final BoolSetting recordRawEvidence = addSetting(new BoolSetting("RecordRawPacket", false));
    public final IntSetting rawEvidenceCapKb = addSetting(new IntSetting("RawEvidenceCapKb", 256, 16, 4096));
    public final IntSetting ageFilterMinutes = addSetting(new IntSetting("AgeFilterMin", 0, 0, 10080));
    public final BoolSetting inspectCurrentChunk = addSetting(new BoolSetting("InspectCurrent", false));

    private final Map<String, ChunkRecord> records = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<PendingChunkPacket> pendingChunkPackets = new ConcurrentLinkedQueue<>();
    private final Deque<LiquidObservation> liquidObservations = new ArrayDeque<>();
    private final Map<String, Long> chunkLoadTimes = new ConcurrentHashMap<>();
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    private long lastSaveMs = 0;
    private long lastInspectMs = 0;
    private long rawEvidenceBytes = 0;
    private Path rawEvidencePath = null;
    private int scanCursor = 0;

    public NewChunksFeature() {
        super("NewChunks", "Classifies chunks as NEW/OLD/UNKNOWN with detector evidence (heuristic).", FeatureCategory.of("World"), "newchunks", "chunkdetector");
        liquidWindowSeconds.setShowCondition(flowingLiquidDetector::get);
        flowingLiquidWeight.setShowCondition(flowingLiquidDetector::get);
        paletteWeight.setShowCondition(paletteDetector::get);
        versionWeight.setShowCondition(versionBlockDetector::get);
        rawEvidenceCapKb.setShowCondition(recordRawEvidence::get);
    }

    @Override
    protected void onEnable() {
        pendingChunkPackets.clear();
        synchronized (liquidObservations) { liquidObservations.clear(); }
        chunkLoadTimes.clear();
        rawEvidenceBytes = 0;
        rawEvidencePath = null;
        loadIfPresent();
        this.addDisplayInfo("loaded " + records.size());
    }

    @Override
    protected void onDisable() {
        pendingChunkPackets.clear();
        synchronized (liquidObservations) { liquidObservations.clear(); }
        saveToDisk(false);
        // No keys/rotations/open actions to release.
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event == null || MC.level == null) return;
        // Netty thread: queue only, do not touch world state.
        if (event.getPacket() instanceof ClientboundLevelChunkWithLightPacket pkt) {
            String dim = currentDimensionKey();
            long now = System.currentTimeMillis();
            String summary = "chunk(" + pkt.getX() + "," + pkt.getZ() + ") sections=" + pkt.getChunkData().getHeightmaps() + "";
            pendingChunkPackets.add(new PendingChunkPacket(pkt.getX(), pkt.getZ(), dim, now, summary));
            maybeRecordRaw("RECV_CHUNK " + pkt.getX() + " " + pkt.getZ() + " dim=" + dim);
            return;
        }

        if (flowingLiquidDetector.get() && (event.getPacket() instanceof ClientboundBlockUpdatePacket || event.getPacket() instanceof ClientboundSectionBlocksUpdatePacket)) {
            long now = System.currentTimeMillis();
            if (event.getPacket() instanceof ClientboundBlockUpdatePacket bup) {
                handleLiquidUpdate(now, bup.getPos(), bup.getBlockState());
            } else if (event.getPacket() instanceof ClientboundSectionBlocksUpdatePacket sup) {
                final String dim = currentDimensionKey();
                sup.runUpdates((pos, state) -> handleLiquidUpdate(now, pos, state));
            }
        }
    }

    private void handleLiquidUpdate(long nowMs, BlockPos pos, BlockState state) {
        if (pos == null || state == null || MC.level == null) return;
        FluidState fluid = state.getFluidState();
        if (fluid == null || fluid.isEmpty()) return;
        boolean flowing = !fluid.isSource() || fluid.getAmount() > 0 && !fluid.isSource();
        // Source blocks can still be informative, but flowing is stronger evidence.
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        String dim = currentDimensionKey();
        synchronized (liquidObservations) {
            Iterator<LiquidObservation> it = liquidObservations.iterator();
            while (it.hasNext()) {
                LiquidObservation obs = it.next();
                if (obs.untilMs < nowMs) { it.remove(); continue; }
                if (obs.chunkX == cx && obs.chunkZ == cz && obs.dimension.equals(dim)) {
                    ChunkRecord rec = getOrCreate(cx, cz, dim, nowMs);
                    float w = flowingLiquidWeight.get().floatValue();
                    rec.addEvidence(new ChunkEvidence("FlowingLiquid", flowing ? "fluid update after load at " + pos.toShortString() : "fluid source update after load at " + pos.toShortString(), flowing ? w : (w * 0.6f)));
                    rec.status = ChunkRecord.Status.NEW;
                    rec.confidence = computeConfidence(rec);
                    rec.lastUpdatedMs = nowMs;
                    maybeRecordRaw("LIQUID_EVIDENCE chunk=" + cx + "," + cz + " pos=" + pos.toShortString() + " flowing=" + flowing);
                    return;
                }
            }
        }
    }

    @SubscribeEvent
    public void onChunkData(ChunkDataEvent event) {
        if (event == null || event.getChunk() == null || MC.level == null) return;
        LevelChunk chunk = event.getChunk();
        ChunkPos pos = chunk.getPos();
        String dim = currentDimensionKey();
        long now = System.currentTimeMillis();
        chunkLoadTimes.put(key(dim, pos.x, pos.z), now);

        // Queue a short liquid observation window for this chunk load.
        if (flowingLiquidDetector.get()) {
            synchronized (liquidObservations) {
                liquidObservations.addLast(new LiquidObservation(now + liquidWindowSeconds.get() * 1000L, pos.x, pos.z, dim));
                while (liquidObservations.size() > 512) liquidObservations.removeFirst();
            }
        }

        classifyChunk(chunk, dim, now);
    }

    @SubscribeEvent
    public void onPreTick(PreTickEvent event) {
        if (MC.level == null || MC.player == null) return;
        long now = System.currentTimeMillis();
        drainPendingPackets(now);
        pruneLiquidObservations(now);
        scanLoadedChunksBudgeted();

        if (inspectCurrentChunk.get() && now - lastInspectMs > 1000) {
            lastInspectMs = now;
            ChunkPos cp = MC.player.chunkPosition();
            ChunkRecord rec = records.get(key(currentDimensionKey(), cp.x, cp.z));
            if (rec != null) {
                this.clearDisplayInfo();
                this.addDisplayInfo("cur " + rec.status + " " + Math.round(rec.confidence * 100) + "%");
                this.addDisplayInfo("ev " + rec.evidence.size());
            } else {
                this.clearDisplayInfo();
                this.addDisplayInfo("cur UNKNOWN");
            }
        }

        if (savePerServerDimension.get() && now - lastSaveMs > 30000) {
            lastSaveMs = now;
            saveToDisk(false);
        }
    }

    private void drainPendingPackets(long now) {
        int budget = 32;
        PendingChunkPacket p;
        while (budget-- > 0 && (p = pendingChunkPackets.poll()) != null) {
            // Ensure record exists; actual classification happens on ChunkDataEvent with world chunk data.
            ChunkRecord rec = getOrCreate(p.x, p.z, p.dimension, p.timeMs);
            rec.lastUpdatedMs = Math.max(rec.lastUpdatedMs, p.timeMs);
            if (recordRawEvidence.get() && !rec.packetEvidenceSaved) {
                rec.addEvidence(new ChunkEvidence("Packet", "chunk packet received", 0.0f));
                rec.packetEvidenceSaved = true;
            }
        }
    }

    private void scanLoadedChunksBudgeted() {
        if (MC.level == null || MC.player == null) return;
        ChunkPos center = MC.player.chunkPosition();
        int r = Math.min(renderRangeChunks.get(), 32); // match render range (capped)
        int diameter = r * 2 + 1;
        int total = diameter * diameter;
        int budget = 24; // chunks per tick, budgeted
        String dim = currentDimensionKey();
        long now = System.currentTimeMillis();

        for (int i = 0; i < budget && total > 0; i++) {
            int idx = Math.floorMod(scanCursor++, total);
            int dx = (idx % diameter) - r;
            int dz = (idx / diameter) - r;
            int cx = center.x + dx;
            int cz = center.z + dz;
            String k = key(dim, cx, cz);
            if (records.containsKey(k)) continue; // don't rescan classified chunks
            if (!MC.level.hasChunk(cx, cz)) continue;
            LevelChunk chunk = MC.level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            classifyChunk(chunk, dim, now);
        }
    }

    private void classifyChunk(LevelChunk chunk, String dim, long nowMs) {
        ChunkRecord rec = getOrCreate(chunk.getPos().x, chunk.getPos().z, dim, nowMs);
        int modernHits = 0;
        int paletteHits = 0;
        int pre18DeepSolidHits = 0; // stone/granite/diorite/andesite/bedrock below 0
        boolean sawBelowZero = false;
        boolean sawDeepslateBelowZero = false;

        LevelChunkSection[] sections = chunk.getSections();
        int minSectionY = chunk.getMinSectionY();
        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection section = sections[si];
            if (section == null || section.hasOnlyAir()) continue;
            int sectionBottomY = (minSectionY + si) * 16;
            // Sample once per chunk (budgeted by step). This is one-time classification, not per frame.
            int step = 2;
            for (int y = 0; y < 16; y += step) {
                int worldY = sectionBottomY + y;
                for (int x = 0; x < 16; x += step) {
                    for (int z = 0; z < 16; z += step) {
                        BlockState st = section.getBlockState(x, y, z);
                        if (st == null || st.isAir()) continue;
                        Block b = st.getBlock();

                        if (versionBlockDetector.get() && isVersionSpecificModernBlock(b)) {
                            modernHits++;
                            if (worldY < 0) sawDeepslateBelowZero = true;
                        }

                        if (paletteDetector.get() && isPaletteSuspicious(st)) {
                            paletteHits++;
                        }

                        if (dim.contains("overworld") && worldY < 0) {
                            sawBelowZero = true;
                            if (isPre18DeepSolid(b)) pre18DeepSolidHits++;
                            if (b == Blocks.DEEPSLATE || b == Blocks.TUFF) sawDeepslateBelowZero = true;
                        }
                    }
                }
            }
        }

        if (versionBlockDetector.get() && modernHits > 0) {
            rec.addEvidence(new ChunkEvidence("VersionBlocks", "1.17+/1.18+ blocks found: " + modernHits, versionWeight.get().floatValue()));
        }
        if (paletteDetector.get() && paletteHits > 0) {
            rec.addEvidence(new ChunkEvidence("Palette", "suspicious states sampled: " + paletteHits, paletteWeight.get().floatValue() * 0.5f));
        }

        // OLD heuristic (overworld only): deep region has pre-1.18 stone-style solids and no deepslate/tuff.
        if (dim.contains("overworld") && sawBelowZero && !sawDeepslateBelowZero && pre18DeepSolidHits > 20 && modernHits == 0) {
            rec.addEvidence(new ChunkEvidence("Pre1_18Deep", "below-Y0 stone/bedrock solids without deepslate (heuristic old)", 0.55f));
        }

        // Decide status
        boolean hasNewEvidence = false;
        boolean hasOldEvidence = false;
        for (ChunkEvidence e : rec.evidence) {
            if (e.detector.equals("Pre1_18Deep")) hasOldEvidence = true;
            else if (e.weight > 0f) hasNewEvidence = true;
        }

        if (hasNewEvidence) {
            rec.status = ChunkRecord.Status.NEW;
            rec.confidence = computeConfidence(rec);
        } else if (hasOldEvidence) {
            rec.status = ChunkRecord.Status.OLD;
            rec.confidence = computeConfidence(rec);
        } else {
            rec.status = ChunkRecord.Status.UNKNOWN;
            rec.confidence = 0f;
        }
        rec.lastUpdatedMs = nowMs;
    }

    private boolean isPre18DeepSolid(Block b) {
        return b == Blocks.STONE || b == Blocks.BEDROCK || b == Blocks.GRANITE || b == Blocks.DIORITE
                || b == Blocks.ANDESITE || b == Blocks.GRAVEL || b == Blocks.DIRT
                || b == Blocks.WATER || b == Blocks.LAVA;
    }

    private boolean isVersionSpecificModernBlock(Block block) {
        if (block == null) return false;
        // Overworld "modern" indicators (heuristic). Can false-positive in player builds; evidence is weighted.
        return block == Blocks.DEEPSLATE
                || block == Blocks.TUFF
                || block == Blocks.COPPER_ORE
                || block == Blocks.DEEPSLATE_COPPER_ORE
                || block == Blocks.DEEPSLATE_IRON_ORE
                || block == Blocks.DEEPSLATE_GOLD_ORE
                || block == Blocks.DEEPSLATE_DIAMOND_ORE
                || block == Blocks.DEEPSLATE_LAPIS_ORE
                || block == Blocks.DEEPSLATE_REDSTONE_ORE
                || block == Blocks.AMETHYST_BLOCK
                || block == Blocks.BUDDING_AMETHYST
                || block == Blocks.SMOOTH_BASALT
                || block == Blocks.CALCITE
                || block == Blocks.MUD
                || block == Blocks.MANGROVE_LOG
                || block == Blocks.CHERRY_LOG
                || block == Blocks.BAMBOO_BLOCK;
    }

    private boolean isPaletteSuspicious(BlockState state) {
        // Conservative heuristic: blocks that are often player-placed or version-markers in natural terrain.
        Block b = state.getBlock();
        return b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST || b == Blocks.SPAWNER
                || b == Blocks.RAIL || b == Blocks.POWERED_RAIL || b == Blocks.DETECTOR_RAIL
                || b == Blocks.ANCIENT_DEBRIS; // nether-specific but meaningful
    }

    private float computeConfidence(ChunkRecord rec) {
        float sum = 0f;
        for (ChunkEvidence e : rec.evidence) sum += e.weight;
        if (sum <= 0f) return 0f;
        return Math.max(0f, Math.min(1f, sum));
    }

    private void pruneLiquidObservations(long nowMs) {
        synchronized (liquidObservations) {
            while (!liquidObservations.isEmpty() && liquidObservations.peekFirst().untilMs < nowMs) {
                liquidObservations.removeFirst();
            }
        }
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null || MC.level == null) return;
        ChunkPos player = MC.player.chunkPosition();
        int range = renderRangeChunks.get();
        long now = System.currentTimeMillis();
        long ageLimitMs = ageFilterMinutes.get() * 60_000L;
        String dim = currentDimensionKey();

        int minY = MC.level.getMinY() + 1;
        int maxY = Math.min(MC.level.getMaxY() - 1, MC.level.getMinY() + MC.level.getHeight() - 2);

        int drawn = 0;
        for (ChunkRecord rec : records.values()) {
            if (rec == null) continue;
            if (!rec.dimension.equals(dim)) continue;
            if (ageLimitMs > 0 && (now - rec.lastUpdatedMs) > ageLimitMs) continue;
            int dx = Math.abs(rec.chunkX - player.x);
            int dz = Math.abs(rec.chunkZ - player.z);
            if (dx > range || dz > range) continue;
            if (rec.status == ChunkRecord.Status.NEW && !showNew.get()) continue;
            if (rec.status == ChunkRecord.Status.OLD && !showOld.get()) continue;
            if (rec.status == ChunkRecord.Status.UNKNOWN && !showUnknown.get()) continue;

            Color c = rec.status == ChunkRecord.Status.NEW ? newColor.get() : rec.status == ChunkRecord.Status.OLD ? oldColor.get() : unknownColor.get();
            int minX = rec.chunkX << 4;
            int minZ = rec.chunkZ << 4;

            if (placeAtVoid.get()) {
                drawChunkSquare(minX, minZ, minY, c);
                drawn++;
            }
            if (placeAtSky.get()) {
                drawChunkSquare(minX, minZ, maxY, c);
                drawn++;
            }
            if (useCustomY.get()) {
                drawChunkSquare(minX, minZ, renderHeight.get(), c);
                drawn++;
            }
            if (!placeAtVoid.get() && !placeAtSky.get() && !useCustomY.get()) {
                // fallback so user still sees something
                drawChunkSquare(minX, minZ, minY, c);
                drawn++;
            }
            if (drawn > 1024) break; // avoid frame blowup
        }
    }

    private void drawChunkSquare(int minX, int minZ, int y, Color c) {
        // Flat 3D square (chunk-sized) in world space.
        AABB box = new AABB(minX, y, minZ, minX + 16, y + 0.05, minZ + 16);
        RenderUtil.drawBoxLines(box, c, fillSquares.get(), true, 1.2f);
    }

    // --- export / inspect helpers (command-friendly via chat) ---

    public void exportCsv() { export(false); }
    public void exportJson() { export(true); }

    private void export(boolean json) {
        Path dir = baseDir();
        try {
            Files.createDirectories(dir);
            String name = "newchunks-" + safeName(currentServerKey()) + "-" + safeName(currentDimensionKey()) + (json ? ".json" : ".csv");
            Path file = dir.resolve(name);
            if (json) {
                Files.writeString(file, gson.toJson(records.values()), StandardCharsets.UTF_8);
            } else {
                try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                    w.write("dim,chunkX,chunkZ,status,confidence,firstSeenMs,lastUpdatedMs,evidence\n");
                    for (ChunkRecord r : records.values()) {
                        if (!r.dimension.equals(currentDimensionKey())) continue;
                        w.write(escape(r.dimension) + "," + r.chunkX + "," + r.chunkZ + "," + r.status + "," + r.confidence + "," + r.firstSeenMs + "," + r.lastUpdatedMs + "," + escape(evidenceSummary(r)) + "\n");
                    }
                }
            }
            CHAT_SERVICE.sendRaw("§a[NewChunks] Exported: " + file.toAbsolutePath());
        } catch (Exception e) {
            CHAT_SERVICE.sendRaw("§c[NewChunks] Export failed: " + e.getMessage());
        }
    }

    private void saveToDisk(boolean force) {
        if (!savePerServerDimension.get()) return;
        Path dir = baseDir();
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve("newchunks-" + safeName(currentServerKey()) + "-" + safeName(currentDimensionKey()) + ".json");
            // Save only current dimension records to keep file scoped.
            List<ChunkRecord> list = new ArrayList<>();
            for (ChunkRecord r : records.values()) {
                if (r.dimension.equals(currentDimensionKey())) list.add(r);
            }
            Files.writeString(file, gson.toJson(list), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private void loadIfPresent() {
        if (!savePerServerDimension.get()) return;
        Path dir = baseDir();
        Path file = dir.resolve("newchunks-" + safeName(currentServerKey()) + "-" + safeName(currentDimensionKey()) + ".json");
        if (!Files.exists(file)) return;
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            ChunkRecord[] arr = gson.fromJson(json, ChunkRecord[].class);
            if (arr == null) return;
            for (ChunkRecord r : arr) {
                if (r == null) continue;
                records.put(key(r.dimension, r.chunkX, r.chunkZ), r);
            }
        } catch (Exception ignored) {
        }
    }

    private void maybeRecordRaw(String line) {
        if (!recordRawEvidence.get()) return;
        try {
            if (rawEvidencePath == null) {
                Files.createDirectories(baseDir());
                rawEvidencePath = baseDir().resolve("newchunks-raw-" + safeName(currentServerKey()) + ".log");
            }
            long cap = rawEvidenceCapKb.get() * 1024L;
            if (rawEvidenceBytes >= cap) return;
            byte[] bytes = (line + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
            if (rawEvidenceBytes + bytes.length > cap) return;
            Files.write(rawEvidencePath, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            rawEvidenceBytes += bytes.length;
        } catch (Exception ignored) {
        }
    }

    public void inspectCurrentChunkChat() {
        if (MC.player == null) return;
        ChunkPos cp = MC.player.chunkPosition();
        ChunkRecord rec = records.get(key(currentDimensionKey(), cp.x, cp.z));
        if (rec == null) {
            CHAT_SERVICE.sendRaw("§7[NewChunks] Current chunk " + cp.x + "," + cp.z + ": UNKNOWN (no evidence)");
            return;
        }
        CHAT_SERVICE.sendRaw("§7[NewChunks] Chunk " + rec.chunkX + "," + rec.chunkZ + " status=" + rec.status + " confidence=" + Math.round(rec.confidence * 100) + "%");
        for (ChunkEvidence e : rec.evidence) {
            CHAT_SERVICE.sendRaw("§8 - " + e.detector + ": " + e.detail + " (w=" + e.weight + ")");
        }
    }

    private ChunkRecord getOrCreate(int x, int z, String dim, long nowMs) {
        return records.computeIfAbsent(key(dim, x, z), k -> new ChunkRecord(x, z, dim, nowMs));
    }

    private String key(String dim, int x, int z) { return dim + "@" + x + "," + z; }

    private String currentDimensionKey() {
        if (MC.level == null) return "unknown";
        return MC.level.dimension().toString();
    }

    private String currentServerKey() {
        ServerData server = MC.getCurrentServer();
        return server == null ? "singleplayer" : server.ip.toLowerCase(Locale.ROOT);
    }

    private Path baseDir() {
        return CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("newchunks");
    }

    private static String safeName(String s) {
        return s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String escape(String s) {
        if (s == null) return "";
        return '"' + s.replace("\"", "'") + '"';
    }

    private static String evidenceSummary(ChunkRecord r) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < r.evidence.size(); i++) {
            if (i > 0) sb.append("|");
            ChunkEvidence e = r.evidence.get(i);
            sb.append(e.detector).append(":").append(e.detail);
        }
        return sb.toString();
    }

    public Map<String, ChunkRecord> getRecords() {
        return records;
    }

    public String getCurrentDimensionKeyPublic() {
        return currentDimensionKey();
    }
}
