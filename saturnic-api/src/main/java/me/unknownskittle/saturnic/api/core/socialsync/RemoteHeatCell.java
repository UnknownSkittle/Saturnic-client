package me.unknownskittle.saturnic.api.core.socialsync;

/** A single heatmap cell received from a synced friend, tagged by source. */
public final class RemoteHeatCell {

    public final int cellX;
    public final int cellZ;
    public final int visits;
    public final long lastVisit;
    public final String sourceFriend; // friend name that shared this cell
    public final long receivedAt;     // when we received it (for staleness)

    public RemoteHeatCell(int cellX, int cellZ, int visits, long lastVisit,
                          String sourceFriend, long receivedAt) {
        this.cellX = cellX;
        this.cellZ = cellZ;
        this.visits = visits;
        this.lastVisit = lastVisit;
        this.sourceFriend = sourceFriend;
        this.receivedAt = receivedAt;
    }

    @Override
    public String toString() {
        return "RemoteHeatCell{cell=(" + cellX + "," + cellZ + "), visits=" + visits
            + ", src='" + sourceFriend + "'}";
    }
}
