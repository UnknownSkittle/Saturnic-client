package me.unknownskittle.saturnic.impl.feature.world.portallink;

import net.minecraft.core.BlockPos;

import java.util.Comparator;
import java.util.List;

public final class PortalLinkResolver {

    public static final class Prediction {
        public final PortalRecord target;
        public final boolean uncertain;
        public final String reason;
        public Prediction(PortalRecord target, boolean uncertain, String reason) {
            this.target = target;
            this.uncertain = uncertain;
            this.reason = reason;
        }
    }

    /**
     * Vanilla-like portal search (1.21.x): scale coords, search destination portals within
     * 128 blocks horizontal of target, full height, choose closest to target; tie-break by Y.
     * We only consider known/loaded-recorded portals, so result is marked uncertain when
     * coverage may be incomplete.
     */
    public static Prediction predictLink(PortalRecord source, List<PortalRecord> known, boolean destinationCoverageComplete) {
        if (source == null) return new Prediction(null, true, "no source");
        String destDim = isNether(source.dimension) ? "minecraft:overworld" : "minecraft:the_nether";
        BlockPos target = scaledTarget(source, destDim);

        PortalRecord best = null;
        double bestDist = Double.MAX_VALUE;
        for (PortalRecord r : known) {
            if (r == null || !destDim.equals(r.dimension)) continue;
            // Horizontal search radius 128 in destination dimension.
            double dx = r.x - target.getX();
            double dz = r.z - target.getZ();
            double horizontalSq = dx * dx + dz * dz;
            if (horizontalSq > 128.0 * 128.0) continue;

            double distSq = r.distToCenterSq(target.getX(), target.getY(), target.getZ());
            if (best == null || distSq < bestDist || (distSq == bestDist && r.y < best.y)) {
                best = r;
                bestDist = distSq;
            }
        }

        boolean uncertain = !destinationCoverageComplete;
        String reason = uncertain ? "known-portal set may be incomplete (unloaded/unseen portals)" : "based on known portals only";
        if (best == null) {
            return new Prediction(null, true, "no known destination portal in 128-block search; " + reason);
        }
        return new Prediction(best, uncertain, reason);
    }

    public static BlockPos scaledTarget(PortalRecord source, String destDim) {
        if (isNether(source.dimension) && !isNether(destDim)) {
            return new BlockPos(source.x * 8, source.y, source.z * 8);
        }
        if (!isNether(source.dimension) && isNether(destDim)) {
            return new BlockPos(Math.floorDiv(source.x, 8), source.y, Math.floorDiv(source.z, 8));
        }
        return new BlockPos(source.x, source.y, source.z);
    }

    public static boolean isNether(String dim) {
        return dim != null && dim.contains("the_nether");
    }

    public static boolean isOverworld(String dim) {
        return dim != null && dim.contains("overworld");
    }
}
