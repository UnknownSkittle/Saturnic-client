package me.unknownskittle.saturnic.impl.feature.visuals.chunktrail;

import java.util.ArrayList;
import java.util.List;

public final class ChunkTrailRecord {
    public String dimension;
    public final List<long[]> points = new ArrayList<>(); // [chunkX, chunkZ]
    public double score;
    public double length;
    public double width;
    public double straightness;
    public double confidence;
    public long createdMs;
    public String id;
}
