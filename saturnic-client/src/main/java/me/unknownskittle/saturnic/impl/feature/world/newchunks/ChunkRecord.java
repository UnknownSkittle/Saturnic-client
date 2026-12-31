package me.unknownskittle.saturnic.impl.feature.world.newchunks;

import java.util.ArrayList;
import java.util.List;

public final class ChunkRecord {
    public enum Status { NEW, OLD, UNKNOWN }

    public final int chunkX;
    public final int chunkZ;
    public final String dimension;
    public Status status = Status.UNKNOWN;
    public float confidence = 0f;
    public long firstSeenMs;
    public long lastUpdatedMs;
    public final List<ChunkEvidence> evidence = new ArrayList<>();
    public boolean packetEvidenceSaved = false;

    public ChunkRecord(int chunkX, int chunkZ, String dimension, long now) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.dimension = dimension;
        this.firstSeenMs = now;
        this.lastUpdatedMs = now;
    }

    public void addEvidence(ChunkEvidence e) {
        if (e == null) return;
        // Replace existing evidence from same detector to avoid inflation on rescans.
        for (int i = 0; i < evidence.size(); i++) {
            ChunkEvidence ex = evidence.get(i);
            if (ex.detector.equals(e.detector)) {
                // keep stronger/higher-weight evidence
                if (e.weight >= ex.weight) evidence.set(i, e);
                return;
            }
        }
        evidence.add(e);
    }
}
