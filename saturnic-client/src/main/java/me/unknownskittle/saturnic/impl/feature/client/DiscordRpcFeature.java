package me.unknownskittle.saturnic.impl.feature.client;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.StringSetting;
import me.unknownskittle.saturnic.impl.feature.client.rpc.*;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static me.unknownskittle.saturnic.api.SaturnicApi.CHAT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.Saturnic.VERSION;

/**
 * Discord Rich Presence for Saturnic.
 *
 * Registers under the CLIENT tab and is enabled by default. Shares the local
 * player's status (server, dimension, playtime) as Discord Rich Presence via
 * a pluggable transport layer:
 *   1. Discord IPC named pipes / Unix domain sockets (discord-ipc-0..9)
 *   2. arRPC WebSocket fallback (Vesktop, ws://127.0.0.1:6463)
 *
 * All socket/WebSocket I/O runs on dedicated daemon threads. If Discord or
 * Vesktop is not running, the transport silently retries with backoff and
 * never blocks the game thread.
 */
@RegisterFeature
public class DiscordRpcFeature extends Feature {

    public enum TransportMode { AUTO, IPC, WEBSOCKET }

    // ---- Settings ----
    public final BoolSetting showServer = addSetting(new BoolSetting("Show Server", true));
    public final BoolSetting showDimension = addSetting(new BoolSetting("Show Dimension", true));
    public final BoolSetting showElapsed = addSetting(new BoolSetting("Show Elapsed Time", true));
    public final BoolSetting showCustomStatus = addSetting(new BoolSetting("Custom Status", false));
    public final StringSetting customStatus = addSetting(new StringSetting("Status Text", "Playing on Saturnic"));
    public final IntSetting reconnectInterval = addSetting(new IntSetting("ReconnectSec", 5, 1, 60));
    public final EnumSetting<TransportMode> transportMode = addSetting(new EnumSetting<>("Transport", TransportMode.AUTO));

    // ---- Transport ----
    private static final String CLIENT_ID = "1588589757892395112";
    private DiscordRpcTransport transport;
    private DiscordRpcTransport fallbackTransport;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "saturnic-rpc-io");
        t.setDaemon(true);
        return t;
    });

    // ---- State ----
    private long lastBroadcastMs = 0;
    private long lastDiagMs = 0;
    private long sessionStartMs = System.currentTimeMillis();
    private static final long BROADCAST_INTERVAL_MS = 15_000;
    private boolean everSent = false;

    public DiscordRpcFeature() {
        super("DiscordRpc", "Discord Rich Presence (shows your status in Discord/Vesktop).",
                FeatureCategory.of("Client"), "discordrpc", "discord", "rpc", "richpresence");
        setEnabled(true); // enabled by default
        customStatus.setShowCondition(() -> showCustomStatus.get());
    }

    @Override
    public void onEnable() {
        sessionStartMs = System.currentTimeMillis();
        lastBroadcastMs = 0;

        boolean useIpc = transportMode.get() == TransportMode.AUTO || transportMode.get() == TransportMode.IPC;
        boolean useWs = transportMode.get() == TransportMode.AUTO || transportMode.get() == TransportMode.WEBSOCKET;

        if (useIpc) {
            transport = new DiscordIpcTransport(CLIENT_ID);
            transport.setConnectionHandler(connected -> {
                if (connected) {
                    CHAT_SERVICE.sendRaw("§a[DiscordRPC] Connected via IPC");
                    LOGGER.info("[DiscordRPC] Connected via IPC");
                } else {
                    CHAT_SERVICE.sendRaw("§c[DiscordRPC] IPC disconnected");
                }
            });
            ioExecutor.submit(transport::connect);
        }

        if (useWs) {
            fallbackTransport = new ArRpcWebSocketTransport(CLIENT_ID);
            fallbackTransport.setConnectionHandler(connected -> {
                if (connected) {
                    CHAT_SERVICE.sendRaw("§a[DiscordRPC] Connected via arRPC WebSocket (Vesktop)");
                    LOGGER.info("[DiscordRPC] Connected via arRPC WebSocket");
                } else {
                    CHAT_SERVICE.sendRaw("§c[DiscordRPC] arRPC WebSocket disconnected");
                }
            });
            ioExecutor.submit(fallbackTransport::connect);
        }

        transport = transport != null ? transport : fallbackTransport;
        if (transport != null) transport.setMessageHandler(this::handleIncoming);
        if (fallbackTransport != null && fallbackTransport != transport) fallbackTransport.setMessageHandler(this::handleIncoming);

        CHAT_SERVICE.sendRaw("§a[DiscordRPC] Enabled (transport: " + transportMode.get() + ")");
        LOGGER.info("[DiscordRPC] Feature enabled (transport: " + transportMode.get() + ")");
    }

    @Override
    public void onDisable() {
        if (transport != null) {
            transport.disconnect();
            transport = null;
        }
        if (fallbackTransport != null && fallbackTransport != transport) {
            fallbackTransport.disconnect();
            fallbackTransport = null;
        }
        ioExecutor.shutdownNow();
        CHAT_SERVICE.sendRaw("§c[DiscordRPC] Disabled");
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPreTick(PreTickEvent event) {
        if (!isEnabled()) return;

        long now = System.currentTimeMillis();

        // Rate-listed presence broadcast (~15 seconds)
        if (now - lastBroadcastMs >= BROADCAST_INTERVAL_MS) {
            lastBroadcastMs = now;
            broadcastPresence();
        }
    }

    private void broadcastPresence() {
        DiscordRpcPresence presence = buildPresence();
        if (presence == null) return;

        String json = presence.toJson().toString();

        // Prefer the connected transport
        DiscordRpcTransport active = null;
        StringBuilder diag = new StringBuilder("§c[DiscordRPC] Not connected");
        if (transport != null) {
            diag.append(" (primary=").append(transport.getClass().getSimpleName())
                .append(" conn=").append(transport.isConnected()).append(")");
        }
        if (fallbackTransport != null && fallbackTransport != transport) {
            diag.append(" (fallback=").append(fallbackTransport.getClass().getSimpleName())
                .append(" conn=").append(fallbackTransport.isConnected()).append(")");
        }

        if (transport != null && transport.isConnected()) active = transport;
        else if (fallbackTransport != null && fallbackTransport.isConnected()) active = fallbackTransport;

        if (active != null) {
            active.send(json);
            if (!everSent) {
                everSent = true;
                CHAT_SERVICE.sendRaw("§7[DiscordRPC] First presence sent: " + json);
            }
        } else {
            // Only spam the not-connected message occasionally (once per ~30s)
            long now = System.currentTimeMillis();
            if (lastDiagMs == 0 || now - lastDiagMs > 30_000) {
                lastDiagMs = now;
                CHAT_SERVICE.sendRaw(diag.toString());
            }
        }
    }

    private DiscordRpcPresence buildPresence() {
        if (MC.player == null && MC.level == null) {
            // Main menu
            DiscordRpcPresence p = new DiscordRpcPresence();
            p.state = "Main Menu";
            p.details = "Saturnic " + VERSION;
            p.startTimestamp = showElapsed.get() ? sessionStartMs : null;
            return p;
        }

        DiscordRpcPresence p = new DiscordRpcPresence();

        if (showServer.get()) {
            net.minecraft.client.multiplayer.ServerData server = MC.getCurrentServer();
            p.state = (server != null ? server.ip : "Singleplayer");
        }

        if (showDimension.get() && MC.level != null) {
            String dim = MC.level.dimension().toString();
            String displayDim = dim.replace("minecraft:", "").replace("_", " ").toLowerCase();
            displayDim = Character.toUpperCase(displayDim.charAt(0)) + displayDim.substring(1);
            p.details = displayDim;
        }

        if (showCustomStatus.get() && customStatus.get() != null && !customStatus.get().isEmpty()) {
            p.details = customStatus.get();
        }

        p.startTimestamp = showElapsed.get() ? sessionStartMs : null;
        return p;
    }

    private void handleIncoming(String json) {
        if (json == null) return;

        // Surface ERROR frames from Discord/Vesktop in chat so the user sees why
        // presence was rejected (e.g. invalid app ID, bad payload, etc.).
        try {
            com.google.gson.JsonObject obj = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            if (obj.has("evt")) {
                String evt = obj.get("evt").getAsString();
                if ("ERROR".equals(evt)) {
                    String msg = obj.has("message") ? obj.get("message").getAsString() : json;
                    CHAT_SERVICE.sendRaw("§c[DiscordRPC] ERROR: " + msg);
                    LOGGER.warn("[DiscordRPC] Received ERROR frame: " + json);
                } else if ("READY".equals(evt)) {
                    CHAT_SERVICE.sendRaw("§a[DiscordRPC] READY — presence active");
                    LOGGER.info("[DiscordRPC] READY received");
                }
            }
        } catch (Exception ignored) {}
        LOGGER.debug("[DiscordRPC] Incoming: " + json);
    }

    /** Shutdown hook: called on client stop to cleanly disconnect presence. */
    public void shutdown() {
        onDisable();
    }
}
