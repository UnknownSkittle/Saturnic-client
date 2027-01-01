package me.unknownskittle.saturnic.api.core.socialsync.message;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Heatmap delta message — only new/changed cells since the last sync version.
 *
 * Fields:
 *   t        - "heat"
 *   u        - sender UUID
 *   n        - sender name
 *   d        - dimension
 *   v        - sender's heatmap version for this dimension
 *   c        - array of cell objects {cx, cz, v, lv}
 *   ts       - timestamp
 */
public class HeatmapDeltaMessage extends SocialSyncMessage {

    public final String uuid;
    public final String name;
    public final String dimension;
    public final long version;
    public final List<CellEntry> cells;

    public HeatmapDeltaMessage(String uuid, String name, String dimension,
                               long version, List<CellEntry> cells, long timestamp) {
        super(MessageType.HEAT_DELTA, timestamp);
        this.uuid = uuid;
        this.name = name;
        this.dimension = dimension;
        this.version = version;
        this.cells = cells != null ? cells : new ArrayList<>();
    }

    @Override
    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("t", "heat");
        obj.addProperty("u", uuid);
        obj.addProperty("n", name);
        obj.addProperty("d", dimension);
        obj.addProperty("v", version);
        JsonArray arr = new JsonArray();
        for (CellEntry c : cells) {
            JsonObject cell = new JsonObject();
            cell.addProperty("cx", c.cellX);
            cell.addProperty("cz", c.cellZ);
            cell.addProperty("v", c.visits);
            cell.addProperty("lv", c.lastVisit);
            arr.add(cell);
        }
        obj.add("c", arr);
        obj.addProperty("ts", timestamp);
        return obj;
    }

    static HeatmapDeltaMessage fromJson(JsonObject obj, long ts) {
        String uuid = obj.has("u") ? obj.get("u").getAsString() : "";
        String name = obj.has("n") ? obj.get("n").getAsString() : "";
        String dimension = obj.has("d") ? obj.get("d").getAsString() : "";
        long version = obj.has("v") ? obj.get("v").getAsLong() : 0;
        List<CellEntry> cells = new ArrayList<>();
        if (obj.has("c") && obj.get("c").isJsonArray()) {
            for (var el : obj.get("c").getAsJsonArray()) {
                JsonObject cell = el.getAsJsonObject();
                cells.add(new CellEntry(
                    cell.has("cx") ? cell.get("cx").getAsInt() : 0,
                    cell.has("cz") ? cell.get("cz").getAsInt() : 0,
                    cell.has("v")  ? cell.get("v").getAsInt()  : 0,
                    cell.has("lv") ? cell.get("lv").getAsLong() : 0
                ));
            }
        }
        return new HeatmapDeltaMessage(uuid, name, dimension, version, cells, ts);
    }

    /** Single heat cell entry within a delta message. */
    public static final class CellEntry {
        public final int cellX;
        public final int cellZ;
        public final int visits;
        public final long lastVisit;

        public CellEntry(int cellX, int cellZ, int visits, long lastVisit) {
            this.cellX = cellX;
            this.cellZ = cellZ;
            this.visits = visits;
            this.lastVisit = lastVisit;
        }
    }
}
