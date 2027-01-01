package me.unknownskittle.saturnic.impl.feature.client.rpc;

import me.unknownskittle.saturnic.api.SaturnicApi;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static me.unknownskittle.saturnic.api.SaturnicApi.CHAT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.LOGGER;

/**
 * Discord IPC transport using named pipes (Windows) or Unix domain sockets (Linux).
 *
 * Protocol (Discord IPC):
 *   Frame = [opcode:4 LE][length:4 LE][payload:length bytes]
 *   Opcodes: 0=HANDSHAKE, 1=FRAME, 2=CLOSE, 3=PING, 4=PONG
 *
 * After sending HANDSHAKE, we wait for a FRAME with evt="READY" before sending
 * SET_ACTIVITY. Every incoming frame is logged for diagnostics.
 */
public class DiscordIpcTransport implements DiscordRpcTransport {

    private static final int PIPE_COUNT = 10;
    private static final int FRAME_HEADER_SIZE = 8;
    private static final int OPCODE_HANDSHAKE = 0;
    private static final int OPCODE_FRAME = 1;
    private static final int OPCODE_CLOSE = 2;
    private static final int OPCODE_PING = 3;
    private static final int OPCODE_PONG = 4;
    private static final long HANDSHAKE_TIMEOUT_MS = 5000;

    private final String clientId;
    private final BlockingQueue<String> sendQueue = new LinkedBlockingQueue<>(128);
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean handshakeDone = new AtomicBoolean(false);
    private final long handshakeStartMs = System.currentTimeMillis();
    private Consumer<String> messageHandler;
    private Consumer<Boolean> connectionHandler;

    private int pipeHandle = -1;
    private Thread readThread;
    private Thread writeThread;
    private Thread reconnectThread;

    public DiscordIpcTransport(String clientId) {
        this.clientId = clientId;
    }

    @Override
    public void connect() {
        if (running.get()) return;
        running.set(true);
        handshakeDone.set(false);

        reconnectThread = new Thread(this::reconnectLoop, "saturnic-rpc-ipc-reconnect");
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
                startReadWriteThreads();
                try {
                    readThread.join();
                } catch (InterruptedException ignored) {}
                connected.set(false);
                notifyConnection(false);
                stopReadWriteThreads();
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
        List<String> candidates = pipeCandidates();
        for (String path : candidates) {
            if (!running.get()) return false;
            int fd = openPipe(path);
            if (fd >= 0) {
                pipeHandle = fd;
                CHAT_SERVICE.sendRaw("§a[DiscordRPC] IPC connected: " + path);
                LOGGER.info("[DiscordRPC] IPC connected: " + path);
                String handshake = "{\"v\":1,\"client_id\":\"" + clientId + "\"}";
                sendFrameRaw(OPCODE_HANDSHAKE, handshake.getBytes(StandardCharsets.UTF_8));
                CHAT_SERVICE.sendRaw("§7[DiscordRPC] IPC handshake sent, waiting for READY...");
                LOGGER.info("[DiscordRPC] Sent HANDSHAKE: " + handshake);
                return true;
            }
        }
        CHAT_SERVICE.sendRaw("§c[DiscordRPC] IPC: no Discord pipe found (discord-ipc-0..9)");
        LOGGER.warn("[DiscordRPC] IPC: no Discord pipe found");
        return false;
    }

    private List<String> pipeCandidates() {
        List<String> list = new ArrayList<>();
        String os = System.getProperty("os.name", "").toLowerCase();

        if (os.contains("win")) {
            for (int i = 0; i < PIPE_COUNT; i++) {
                list.add("\\\\.\\pipe\\discord-ipc-" + i);
            }
        } else if (os.contains("linux") || os.contains("mac")) {
            String runtimeDir = System.getenv("XDG_RUNTIME_DIR");
            String uidNum = System.getenv("UID");
            if (uidNum == null) uidNum = "1000";

            if (runtimeDir != null && !runtimeDir.isEmpty()) {
                for (int i = 0; i < PIPE_COUNT; i++) {
                    list.add(runtimeDir + "/discord-ipc-" + i);
                    list.add(runtimeDir + "/app/com.discordapp.Discord/discord-ipc-" + i);
                    list.add(runtimeDir + "/app/com.spotify.Client/discord-ipc-" + i);
                }
            }
            for (int i = 0; i < PIPE_COUNT; i++) {
                list.add("/run/user/" + uidNum + "/discord-ipc-" + i);
                list.add("/tmp/discord-ipc-" + i);
            }
            String snapDir = System.getenv("SNAP");
            if (snapDir != null) {
                for (int i = 0; i < PIPE_COUNT; i++) {
                    list.add(System.getenv("XDG_RUNTIME_DIR") != null
                            ? System.getenv("XDG_RUNTIME_DIR") + "/snap.discord/discord-ipc-" + i
                            : "/tmp/snap.discord/discord-ipc-" + i);
                }
            }
        }
        return list;
    }

    private int openPipe(String path) {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            return NativePipe.openWindowsPipe(path);
        } else {
            return NativePipe.openUnixSocket(path);
        }
    }

    private void startReadWriteThreads() {
        writeThread = new Thread(this::writeLoop, "saturnic-rpc-ipc-write");
        writeThread.setDaemon(true);
        writeThread.start();

        readThread = new Thread(this::readLoop, "saturnic-rpc-ipc-read");
        readThread.setDaemon(true);
        readThread.start();

        // Handshake timeout watcher
        Thread timeoutWatcher = new Thread(() -> {
            while (running.get() && connected.get() && !handshakeDone.get()) {
                if (System.currentTimeMillis() - handshakeStartMs > HANDSHAKE_TIMEOUT_MS) {
                    CHAT_SERVICE.sendRaw("§c[DiscordRPC] IPC handshake timeout (no READY within 5s)");
                    LOGGER.warn("[DiscordRPC] IPC handshake timeout");
                    connected.set(false);
                    return;
                }
                try { Thread.sleep(500); } catch (InterruptedException ignored) {}
            }
        });
        timeoutWatcher.setDaemon(true);
        timeoutWatcher.start();
    }

    private void stopReadWriteThreads() {
        if (writeThread != null) writeThread.interrupt();
        if (readThread != null) readThread.interrupt();
        writeThread = null;
        readThread = null;
        closePipe();
        pipeHandle = -1;
    }

    private void closePipe() {
        if (pipeHandle < 0) return;
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            NativePipe.closeWindowsPipe(pipeHandle);
        } else {
            NativePipe.closeUnixSocket(pipeHandle);
        }
        pipeHandle = -1;
    }

    private void writeLoop() {
        while (running.get() && connected.get() && pipeHandle >= 0) {
            try {
                String msg = sendQueue.poll();
                if (msg == null) {
                    Thread.sleep(50);
                    continue;
                }
                sendFrameRaw(OPCODE_FRAME, msg.getBytes(StandardCharsets.UTF_8));
            } catch (InterruptedException ignored) {
                break;
            } catch (Exception e) {
                LOGGER.warn("[DiscordRPC] IPC write error", e);
                break;
            }
        }
    }

    private void readLoop() {
        byte[] header = new byte[FRAME_HEADER_SIZE];
        while (running.get() && connected.get() && pipeHandle >= 0) {
            try {
                int got = readPipeFully(header, FRAME_HEADER_SIZE);
                if (got <= 0) break;

                int opcode = header[0] & 0xFF;
                int length = ((header[4] & 0xFF) |
                        (header[5] & 0xFF) << 8 |
                        (header[6] & 0xFF) << 16 |
                        (header[7] & 0xFF) << 24);

                if (length > 0 && length < 10_000_000) {
                    byte[] body = new byte[length];
                    int bodyGot = readPipeFully(body, length);
                    if (bodyGot <= 0) break;
                    String bodyStr = new String(body, StandardCharsets.UTF_8);
                    LOGGER.debug("[DiscordRPC] IPC recv opcode=" + opcode + " len=" + length + " body=" + bodyStr);

                    if (!handshakeDone.get() && opcode == OPCODE_FRAME) {
                        try {
                            com.google.gson.JsonObject obj = com.google.gson.JsonParser.parseString(bodyStr).getAsJsonObject();
                            if (obj.has("evt") && "READY".equals(obj.get("evt").getAsString())) {
                                handshakeDone.set(true);
                                CHAT_SERVICE.sendRaw("§a[DiscordRPC] IPC READY — presence active");
                                LOGGER.info("[DiscordRPC] IPC READY received");
                            } else if (obj.has("evt") && "ERROR".equals(obj.get("evt").getAsString())) {
                                CHAT_SERVICE.sendRaw("§c[DiscordRPC] IPC ERROR: " + bodyStr);
                                LOGGER.warn("[DiscordRPC] IPC ERROR: " + bodyStr);
                            }
                        } catch (Exception ignored) {}
                    }

                    if (messageHandler != null) {
                        messageHandler.accept(bodyStr);
                    }
                }

                if (opcode == OPCODE_CLOSE) break;

            } catch (Exception e) {
                LOGGER.warn("[DiscordRPC] IPC read error", e);
                break;
            }
        }
    }

    private int readPipeFully(byte[] buf, int len) throws InterruptedException {
        int total = 0;
        while (total < len && running.get() && connected.get()) {
            int n;
            if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
                n = NativePipe.readWindowsPipe(pipeHandle, buf);
            } else {
                n = NativePipe.readUnixSocket(pipeHandle, buf);
            }
            if (n < 0) {
                if (total == 0) return -1;
                break;
            }
            if (n == 0) {
                Thread.sleep(10);
                continue;
            }
            total += n;
        }
        return total;
    }

    private void sendFrameRaw(int opcode, byte[] payload) {
        if (pipeHandle < 0) return;
        byte[] frame = new byte[FRAME_HEADER_SIZE + payload.length];
        frame[0] = (byte) (opcode & 0xFF);
        frame[1] = 0;
        frame[2] = 0;
        frame[3] = 0;
        frame[4] = (byte) (payload.length & 0xFF);
        frame[5] = (byte) ((payload.length >> 8) & 0xFF);
        frame[6] = (byte) ((payload.length >> 16) & 0xFF);
        frame[7] = (byte) ((payload.length >> 24) & 0xFF);
        System.arraycopy(payload, 0, frame, FRAME_HEADER_SIZE, payload.length);

        int n;
        if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
            n = NativePipe.writeWindowsPipe(pipeHandle, frame);
        } else {
            n = NativePipe.writeUnixSocket(pipeHandle, frame);
        }
        if (n < 0) {
            connected.set(false);
        } else {
            LOGGER.debug("[DiscordRPC] IPC sent frame opcode=" + opcode + " len=" + payload.length);
        }
    }

    @Override
    public void send(String json) {
        if (!connected.get() || !handshakeDone.get()) {
            LOGGER.debug("[DiscordRPC] IPC send dropped: connected=" + connected.get() + " handshakeDone=" + handshakeDone.get());
            return;
        }
        try {
            sendQueue.offer(json);
        } catch (Exception e) {
            LOGGER.warn("[DiscordRPC] IPC send queue error", e);
        }
    }

    @Override
    public void disconnect() {
        running.set(false);
        connected.set(false);
        handshakeDone.set(false);
        stopReadWriteThreads();
        notifyConnection(false);
    }

    @Override
    public boolean isConnected() {
        return connected.get() && handshakeDone.get();
    }

    @Override
    public void setMessageHandler(Consumer<String> handler) {
        this.messageHandler = handler;
    }

    @Override
    public void setConnectionHandler(Consumer<Boolean> handler) {
        this.connectionHandler = handler;
    }

    private void notifyConnection(boolean connectedState) {
        if (connectionHandler != null) {
            try {
                connectionHandler.accept(connectedState);
            } catch (Exception ignored) {}
        }
    }
}
