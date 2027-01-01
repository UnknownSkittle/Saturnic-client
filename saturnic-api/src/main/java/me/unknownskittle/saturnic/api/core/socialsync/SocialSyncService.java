package me.unknownskittle.saturnic.api.core.socialsync;

import me.unknownskittle.saturnic.api.core.socialsync.message.SocialSyncMessage;

import java.util.Map;
import java.util.UUID;

/**
 * Backend-agnostic Social Sync API.
 *
 * Friends in Saturnic's existing {@link me.unknownskittle.saturnic.api.core.socials.SocialsService}
 * are the source of truth for authentication: only messages from friends are accepted,
 * and only friends receive broadcasts.
 *
 * The transport layer ({@link SocialSyncTransport}) is decoupled and can be swapped
 * (WebSocket, HTTP relay, peer bridge, etc.) without touching the service or render logic.
 */
public interface SocialSyncService {

    /** Master enable/disable for the entire social sync subsystem. */
    void setEnabled(boolean enabled);

    boolean isEnabled();

    /** Share my own coordinates with connected friends. */
    void setShareCoords(boolean share);

    boolean isShareCoords();

    /** Share my local intel heatmap deltas with connected friends. */
    void setShareHeatmap(boolean share);

    boolean isShareHeatmap();

    /** Accept incoming heatmap deltas from friends (merge into remote layer). */
    void setAcceptRemoteHeatmap(boolean accept);

    boolean isAcceptRemoteHeatmap();

    /** Maximum age (ms) before a friend location is considered stale. */
    void setStalenessTimeout(long millis);

    long getStalenessTimeout();

    /**
     * Submit a raw incoming message from the transport. Returns true if the message
     * was accepted (from a known friend, valid schema). Non-friends are silently dropped.
     */
    boolean receiveMessage(String json);

    /**
     * Broadcast the local player's current state to friends (called periodically by the feature).
     * Implementation is responsible for rate-limiting.
     */
    void broadcastLocation();

    /**
     * Broadcast a heatmap delta to friends (called periodically by the feature).
     * Only new/changed cells since the last sync per friend are included.
     */
    void broadcastHeatmapDelta();

    /** Send an acknowledgment back to a friend (optional, transport-dependent). */
    void sendAck(UUID friendUuid);

    // ---- Query APIs (thread-safe, safe to call from the render thread) ----

    /** Latest known location for a friend, or null if none/stale. */
    FriendLocation getFriendLocation(String name);

    /** All currently-valid (non-stale) friend locations. */
    Map<String, FriendLocation> getFriendLocations();

    /** Remote heatmap cells for a dimension, keyed by "cellX,cellZ", tagged by source friend. */
    Map<String, RemoteHeatCell> getRemoteHeatCells(String dimension);

    /** All remote heatmap cells across all dimensions. */
    Map<String, Map<String, RemoteHeatCell>> getAllRemoteHeatCells();

    /** Clear all synced data for a specific friend (coords + heatmap). */
    void clearFriendData(String name);

    /** Expire stale friend locations and old remote heat cells. */
    void expireStale(long now);

    /** Call once per tick from the feature to rate-limit broadcasts and expire stale data. */
    void tick();

    /** Underlying transport (may be swapped at runtime). */
    SocialSyncTransport getTransport();

    void setTransport(SocialSyncTransport transport);
}
