package me.unknownskittle.saturnic.impl.feature.client.rpc;

import com.google.gson.JsonObject;

/**
 * Discord Rich Presence data model. Populated from Minecraft runtime state
 * (server, dimension, playtime, etc.) and serialized to the SET_ACTIVITY payload.
 */
public class DiscordRpcPresence {

    public final String applicationId = "1588589757892395112";

    /** Small asset key (optional). */
    public String smallImageKey;
    public String smallImageText;

    /** What the player is doing (e.g. "Singleplayer", "Hypixel"). */
    public String state;

    /** Where (e.g. "Overworld", "Main Menu"). */
    public String details;

    /** Start timestamp (epoch ms) for the elapsed-time counter. */
    public Long startTimestamp;

    /** End timestamp (optional). */
    public Long endTimestamp;

    public DiscordRpcPresence() {}

    public JsonObject toActivityJson() {
        JsonObject activity = new JsonObject();

        if (state != null && !state.isEmpty()) activity.addProperty("state", state);
        if (details != null && !details.isEmpty()) activity.addProperty("details", details);

        // timestamps.start/end in epoch SECONDS (Discord expects seconds, not millis)
        if (startTimestamp != null || endTimestamp != null) {
            JsonObject timestamps = new JsonObject();
            if (startTimestamp != null) timestamps.addProperty("start", startTimestamp / 1000L);
            if (endTimestamp != null) timestamps.addProperty("end", endTimestamp / 1000L);
            activity.add("timestamps", timestamps);
        }

        // Instance flag: false = not a game session instance (standard for RPC)
        activity.addProperty("instance", false);

        return activity;
    }

    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("cmd", "SET_ACTIVITY");
        obj.addProperty("nonce", String.valueOf(System.currentTimeMillis()));

        JsonObject args = new JsonObject();

        // pid goes INSIDE args alongside activity (per Discord RPC spec)
        String jvmName = java.lang.management.ManagementFactory.getRuntimeMXBean().getName();
        int pid = 0;
        try {
            pid = Integer.parseInt(jvmName.split("@")[0]);
        } catch (Exception ignored) {}
        args.addProperty("pid", pid);

        args.add("activity", toActivityJson());
        obj.add("args", args);

        return obj;
    }
}
