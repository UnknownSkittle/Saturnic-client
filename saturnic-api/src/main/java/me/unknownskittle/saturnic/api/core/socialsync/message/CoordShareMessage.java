package me.unknownskittle.saturnic.api.core.socialsync.message;

import com.google.gson.JsonObject;

/**
 * Live coordinate share message.
 *
 * Fields:
 *   t        - "coord"
 *   u        - sender UUID
 *   n        - sender name
 *   d        - dimension (e.g. "minecraft:overworld")
 *   x, y, z  - position
 *   yaw      - yaw in degrees
 *   ts       - timestamp (epoch ms)
 */
public class CoordShareMessage extends SocialSyncMessage {

    public final String uuid;
    public final String name;
    public final String dimension;
    public final double x;
    public final double y;
    public final double z;
    public final float yaw;

    public CoordShareMessage(String uuid, String name, String dimension,
                             double x, double y, double z, float yaw, long timestamp) {
        super(MessageType.COORD, timestamp);
        this.uuid = uuid;
        this.name = name;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
    }

    @Override
    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("t", "coord");
        obj.addProperty("u", uuid);
        obj.addProperty("n", name);
        obj.addProperty("d", dimension);
        obj.addProperty("x", x);
        obj.addProperty("y", y);
        obj.addProperty("z", z);
        obj.addProperty("yaw", yaw);
        obj.addProperty("ts", timestamp);
        return obj;
    }

    static CoordShareMessage fromJson(JsonObject obj, long ts) {
        String uuid = obj.has("u") ? obj.get("u").getAsString() : "";
        String name = obj.has("n") ? obj.get("n").getAsString() : "";
        String dimension = obj.has("d") ? obj.get("d").getAsString() : "";
        double x = obj.has("x") ? obj.get("x").getAsDouble() : 0;
        double y = obj.has("y") ? obj.get("y").getAsDouble() : 0;
        double z = obj.has("z") ? obj.get("z").getAsDouble() : 0;
        float yaw = obj.has("yaw") ? obj.get("yaw").getAsFloat() : 0;
        return new CoordShareMessage(uuid, name, dimension, x, y, z, yaw, ts);
    }
}
