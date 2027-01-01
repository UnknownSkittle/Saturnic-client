package me.unknownskittle.saturnic.api.core.socialsync;

/**
 * Pluggable transport for Social Sync messages.
 *
 * Implementations handle the actual network I/O (WebSocket, HTTP relay, peer bridge, etc.)
 * and call {@link SocialSyncService#receiveMessage(String)} when a message arrives.
 * The service calls {@link #send(String)} to transmit outgoing messages.
 */
public interface SocialSyncTransport {

    /** Called by the service to send a JSON message over the network. */
    void send(String json);

    /** Called when the service is enabled/disabled. */
    void setActive(boolean active);

    /** True if the transport is currently connected. */
    boolean isConnected();
}
