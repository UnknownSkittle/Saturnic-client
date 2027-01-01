package me.unknownskittle.saturnic.api.core.socialsync.message;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Base Social Sync message. All messages are JSON with a "t" (type) field.
 *
 * Common fields:
 *   t  - message type (coord|heat|ack|ping)
 *   ts - timestamp (epoch ms)
 */
public abstract class SocialSyncMessage {

    protected final MessageType type;
    protected final long timestamp;

    protected SocialSyncMessage(MessageType type, long timestamp) {
        this.type = type;
        this.timestamp = timestamp;
    }

    public MessageType getType() {
        return type;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public abstract JsonObject toJson();

    /** Parse a JSON string into a message. Returns null if invalid/unknown. */
    public static SocialSyncMessage fromJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
            String t = obj.has("t") ? obj.get("t").getAsString() : "";
            long ts = obj.has("ts") ? obj.get("ts").getAsLong() : System.currentTimeMillis();

            return switch (t) {
                case "coord" -> CoordShareMessage.fromJson(obj, ts);
                case "heat"  -> HeatmapDeltaMessage.fromJson(obj, ts);
                case "ack"   -> new AckMessage(ts);
                case "ping"  -> new PingMessage(ts);
                default      -> null;
            };
        } catch (Exception e) {
            return null;
        }
    }

    public static final class AckMessage extends SocialSyncMessage {
        public AckMessage(long timestamp) { super(MessageType.ACK, timestamp); }
        @Override public JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("t", "ack");
            obj.addProperty("ts", timestamp);
            return obj;
        }
    }

    public static final class PingMessage extends SocialSyncMessage {
        public PingMessage(long timestamp) { super(MessageType.PING, timestamp); }
        @Override public JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("t", "ping");
            obj.addProperty("ts", timestamp);
            return obj;
        }
    }
}
