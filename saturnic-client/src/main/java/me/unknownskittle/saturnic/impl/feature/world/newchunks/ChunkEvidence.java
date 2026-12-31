package me.unknownskittle.saturnic.impl.feature.world.newchunks;

public final class ChunkEvidence {
    public final String detector;
    public final String detail;
    public final float weight;

    public ChunkEvidence(String detector, String detail, float weight) {
        this.detector = detector;
        this.detail = detail;
        this.weight = weight;
    }
}
