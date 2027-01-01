package me.unknownskittle.saturnic.impl.feature.client.rpc;

import me.unknownskittle.saturnic.api.SaturnicApi;

import java.net.URI;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import static me.unknownskittle.saturnic.api.SaturnicApi.CHAT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.LOGGER;

/**
 * arRPC (Vesktop) WebSocket transport fallback.
 * Connects to ws://127.0.0.1:6463/?v=1&client_id=... and sends the standard
 * Discord RPC SET_ACTIVITY payload after receiving READY.
 */
public class ArRpcWebSocketTransport implements DiscordRpcTransport, AutoCloseable {

    private static final int PORT = 6463;
    private static final String PATH = "/?v=1";
    private static final long HANDSHAKE_TIMEOUT_MS = 5000;

    private final String clientId;
    private final BlockingQueue<String> sendQueue = new LinkedBlockingQueue<>(128);
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean handshakeDone = new AtomicBoolean(false);
    private final long handshakeStartMs = System.currentTimeMillis();
    private Consumer<String> messageHandler;
    private Consumer<Boolean> connectionHandler;

    private WebSocketClient webSocket;
    private Thread writeThread;
    private Thread reconnectThread;

    public ArRpcWebSocketTransport(String clientId) {
        this.clientId = clientId;
    }

    @Override
    public void connect() {
        if (running.get()) return;
        running.set(true);
        handshakeDone.set(false);

        reconnectThread = new Thread(this::reconnectLoop, "saturnic-rpc-arrpc-reconnect");
        reconnectThread.setDaemon(true);
        reconnectThread.start();
    }

    private void reconnectLoop() {
        long backoffMs = 1000;
        while (running.get() && !connected.get()) {
            if (tryConnect()) {
                connected.set(true);
                backoffMs = 1000;
                handshakeDone.set(false);
                notifyConnection(true);
                startWriteThread();
                try {
                    Thread.sleep(Long.MAX_VALUE);
                } catch (InterruptedException ignored) {}
                connected.set(false);
                notifyConnection(false);
                stopWriteThread();
                if (!running.get()) break;
            }
            if (!running.get()) break;
            try {
                Thread.sleep(backoffMs);
            } catch (InterruptedException ignored) {
                break;
            }
            backoffMs = Math.min(backoffMs * 2, 30000);
        }
    }

    private boolean tryConnect() {
        try {
            URI uri = new URI("ws://127.0.0.1:" + PORT + PATH + "&client_id=" + clientId);
            LOGGER.info("[DiscordRPC] Attempting arRPC WebSocket connect to " + uri);
            CHAT_SERVICE.sendRaw("§7[DiscordRPC] arRPC connecting to " + uri + "...");
            final WebSocketClient[] wsRef = new WebSocketClient[1];
            CompletableFuture<Boolean> connectedFuture = new CompletableFuture<>();

            WebSocketClient ws = new WebSocketClient(uri) {
                @Override
                public void onOpen(ServerHandshake handshake) {
                    wsRef[0] = this;
                    connected.set(true);
                    connectedFuture.complete(true);
                    LOGGER.info("[DiscordRPC] arRPC WebSocket OPEN handshake=" + handshake.getHttpStatus());
                    CHAT_SERVICE.sendRaw("§a[DiscordRPC] arRPC WebSocket connected");
                    // Send Discord RPC handshake immediately
                    try {
                        String handshakeJson = "{\"v\":1,\"client_id\":\"" + clientId + "\"}";
                        if (webSocket != null && webSocket.isOpen()) {
                            webSocket.send(handshakeJson);
                            CHAT_SERVICE.sendRaw("§7[DiscordRPC] arRPC handshake sent, waiting for READY...");
                            LOGGER.info("[DiscordRPC] Sent handshake: " + handshakeJson);
                        }
                    } catch (Exception e) {
                        LOGGER.warn("[DiscordRPC] Handshake send failed: " + e.getMessage(), e);
                        CHAT_SERVICE.sendRaw("§c[DiscordRPC] arRPC handshake send failed: " + e.getMessage());
                    }
                }

                @Override
                public void onMessage(String message) {
                    LOGGER.debug("[DiscordRPC] arRPC recv: " + message);
                    try {
                        com.google.gson.JsonObject obj = com.google.gson.JsonParser.parseString(message).getAsJsonObject();
                        if (!handshakeDone.get() && obj.has("evt")) {
                            String evt = obj.get("evt").getAsString();
                            if ("READY".equals(evt)) {
                                handshakeDone.set(true);
                                CHAT_SERVICE.sendRaw("§a[DiscordRPC] arRPC READY — presence active");
                                LOGGER.info("[DiscordRPC] Handshake READY received via WebSocket");
                            } else if ("ERROR".equals(evt)) {
                                CHAT_SERVICE.sendRaw("§c[DiscordRPC] arRPC ERROR: " + message);
                                LOGGER.warn("[DiscordRPC] arRPC ERROR: " + message);
                            }
                        }
                    } catch (Exception ignored) {}
                    if (messageHandler != null) {
                        messageHandler.accept(message);
                    }
                }

                @Override
                public void onClose(int code, String reason, boolean remote) {
                    connected.set(false);
                    webSocket = null;
                    LOGGER.info("[DiscordRPC] arRPC WebSocket closed: " + code + " " + reason);
                    CHAT_SERVICE.sendRaw("§c[DiscordRPC] arRPC WebSocket closed: " + code + " " + reason);
                }

                @Override
                public void onError(Exception ex) {
                    LOGGER.warn("[DiscordRPC] arRPC WebSocket error: " + ex.getMessage(), ex);
                    CHAT_SERVICE.sendRaw("§c[DiscordRPC] arRPC error: " + ex.getMessage());
                    connected.set(false);
                }
            };

            ws.connect();
            Boolean result = connectedFuture.get(5, java.util.concurrent.TimeUnit.SECONDS);
            if (result != null && result) {
                this.webSocket = ws;
                return true;
            } else {
                LOGGER.warn("[DiscordRPC] arRPC WebSocket connect future returned: " + result);
                CHAT_SERVICE.sendRaw("§c[DiscordRPC] arRPC connect future returned: " + result);
                return false;
            }
        } catch (Exception e) {
            LOGGER.warn("[DiscordRPC] arRPC WebSocket connect failed: " + e.getMessage(), e);
            CHAT_SERVICE.sendRaw("§c[DiscordRPC] arRPC connect failed: " + e.getMessage());
            return false;
        }
    }

    private void startWriteThread() {
        writeThread = new Thread(this::writeLoop, "saturnic-rpc-arrpc-write");
        writeThread.setDaemon(true);
        writeThread.start();

        // Handshake timeout watcher
        Thread timeoutWatcher = new Thread(() -> {
            while (running.get() && connected.get() && !handshakeDone.get()) {
                if (System.currentTimeMillis() - handshakeStartMs > HANDSHAKE_TIMEOUT_MS) {
                    CHAT_SERVICE.sendRaw("§c[DiscordRPC] arRPC handshake timeout (no READY within 5s)");
                    LOGGER.warn("[DiscordRPC] arRPC handshake timeout");
                    connected.set(false);
                    return;
                }
                try { Thread.sleep(500); } catch (InterruptedException ignored) {}
            }
        });
        timeoutWatcher.setDaemon(true);
        timeoutWatcher.start();
    }

    private void stopWriteThread() {
        if (writeThread != null) writeThread.interrupt();
        writeThread = null;
        if (webSocket != null) {
            try {
                webSocket.close();
            } catch (Exception ignored) {}
            webSocket = null;
        }
    }

    private void writeLoop() {
        while (running.get() && connected.get()) {
            try {
                String msg = sendQueue.poll();
                if (msg == null) {
                    Thread.sleep(50);
                    continue;
                }
                if (webSocket != null && webSocket.isOpen()) {
                    webSocket.send(msg);
                    LOGGER.debug("[DiscordRPC] arRPC sent: " + msg);
                }
            } catch (InterruptedException ignored) {
                break;
            } catch (Exception e) {
                LOGGER.warn("[DiscordRPC] arRPC write error", e);
                break;
            }
        }
    }

    @Override
    public void send(String json) {
        if (!connected.get() || !handshakeDone.get()) {
            LOGGER.debug("[DiscordRPC] arRPC send dropped: connected=" + connected.get() + " handshakeDone=" + handshakeDone.get());
            return;
        }
        try {
            sendQueue.offer(json);
        } catch (Exception e) {
            LOGGER.warn("[DiscordRPC] arRPC send queue error", e);
        }
    }

    @Override
    public void disconnect() {
        running.set(false);
        connected.set(false);
        handshakeDone.set(false);
        stopWriteThread();
        notifyConnection(false);
    }

    @Override
    public boolean isConnected() {
        return connected.get() && handshakeDone.get() && webSocket != null && webSocket.isOpen();
    }

    @Override
    public void setMessageHandler(Consumer<String> handler) {
        this.messageHandler = handler;
    }

    @Override
    public void setConnectionHandler(Consumer<Boolean> handler) {
        this.connectionHandler = handler;
    }

    @Override
    public void close() {
        disconnect();
    }

    private void notifyConnection(boolean connectedState) {
        if (connectionHandler != null) {
            try {
                connectionHandler.accept(connectedState);
            } catch (Exception ignored) {}
        }
    }
}
