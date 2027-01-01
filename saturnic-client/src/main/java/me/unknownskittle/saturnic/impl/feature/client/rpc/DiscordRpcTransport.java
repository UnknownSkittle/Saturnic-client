package me.unknownskittle.saturnic.impl.feature.client.rpc;

import java.util.function.Consumer;

/**
 * Pluggable Discord RPC transport. Implementations handle the actual IPC /
 * WebSocket connection to Discord or Vesktop's arRPC bridge.
 */
public interface DiscordRpcTransport {

    /** Called when the transport should attempt to connect. */
    void connect();

    /** Called to send a JSON payload over the transport. Thread-safe. */
    void send(String json);

    /** Called when the feature is disabled or the client shuts down. */
    void disconnect();

    /** True if currently connected to Discord/Vesktop. */
    boolean isConnected();

    /** Set a callback for received messages (e.g. Discord replies). */
    void setMessageHandler(Consumer<String> handler);

    /** Set a callback for connection state changes. */
    void setConnectionHandler(Consumer<Boolean> handler);
}
