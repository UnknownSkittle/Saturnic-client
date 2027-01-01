package me.unknownskittle.saturnic.impl.socialsync;

import com.google.gson.Gson;
import me.unknownskittle.saturnic.api.core.socials.SocialsStatus;
import me.unknownskittle.saturnic.api.core.socials.SocialsService;
import me.unknownskittle.saturnic.api.core.socialsync.*;
import me.unknownskittle.saturnic.api.core.socialsync.message.CoordShareMessage;
import me.unknownskittle.saturnic.api.core.socialsync.message.HeatmapDeltaMessage;
import me.unknownskittle.saturnic.api.core.socialsync.message.SocialSyncMessage;
import me.unknownskittle.saturnic.impl.feature.visuals.PlayerIntelFeature;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static me.unknownskittle.saturnic.api.SaturnicApi.EVENT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.FEATURE_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.LOGGER;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;
import static me.unknownskittle.saturnic.api.SaturnicApi.SOCIALS_SERVICE;

/**
 * Client-side implementation of {@link SocialSyncService}.
 *
 * Thread-safe caches (ConcurrentHashMap) are safe to read from the render thread.
 * Network/transport I/O is decoupled via {@link SocialSyncTransport}.
 *
 * Authentication: only messages from names in {@link SocialsService} with status FRIEND
 * are accepted. Non-friends are silently dropped.
 */
public class SocialSyncClientService implements SocialSyncService {

    private final Gson gson = new Gson();

    private boolean enabled = false;
    private boolean shareCoords = true;
    private boolean shareHeatmap = true;
    private boolean acceptRemoteHeatmap = true;
    private long stalenessTimeout = 300_000L; // 5 minutes

    private SocialSyncTransport transport = new NoOpTransport();

    // ---- Caches (thread-safe) ----

    /** friend name (lowercase) -> location */
    private final ConcurrentHashMap<String, FriendLocation> friendLocations = new ConcurrentHashMap<>();

    /** dimension -> cellKey ("cellX,cellZ") -> RemoteHeatCell */
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, RemoteHeatCell>> remoteHeatByDimension = new ConcurrentHashMap<>();

    /** friend name (lowercase) -> dimension -> set of cell keys already sent */
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, Set<String>>> sentCellsByFriend = new ConcurrentHashMap<>();

    /** dimension -> heatmap version (increments on local change) */
    private final ConcurrentHashMap<String, Long> heatmapVersionByDimension = new ConcurrentHashMap<>();

    // ---- Rate limiting ----

    private int coordTicks = 0;
    private static final int COORD_INTERVAL_TICKS = 40; // ~2 seconds

    private int heatTicks = 0;
    private static final int HEAT_INTERVAL_TICKS = 200; // ~10 seconds

    public SocialSyncClientService() {
        // No-op transport by default; swap later via setTransport().
    }

    // ---- Lifecycle ----

    @Override
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        transport.setActive(enabled);
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    // ---- Privacy toggles ----

    @Override
    public void setShareCoords(boolean share) { this.shareCoords = share; }
    @Override
    public boolean isShareCoords() { return shareCoords; }

    @Override
    public void setShareHeatmap(boolean share) { this.shareHeatmap = share; }
    @Override
    public boolean isShareHeatmap() { return shareHeatmap; }

    @Override
    public void setAcceptRemoteHeatmap(boolean accept) { this.acceptRemoteHeatmap = accept; }
    @Override
    public boolean isAcceptRemoteHeatmap() { return acceptRemoteHeatmap; }

    @Override
    public void setStalenessTimeout(long millis) { this.stalenessTimeout = millis; }
    @Override
    public long getStalenessTimeout() { return stalenessTimeout; }

    // ---- Transport ----

    @Override
    public SocialSyncTransport getTransport() { return transport; }

    @Override
    public void setTransport(SocialSyncTransport transport) {
        this.transport = transport != null ? transport : new NoOpTransport();
        this.transport.setActive(enabled);
    }

    // ---- Incoming messages ----

    @Override
    public boolean receiveMessage(String json) {
        if (!enabled || json == null || json.isBlank()) return false;

        SocialSyncMessage msg = SocialSyncMessage.fromJson(json);
        if (msg == null) return false;

        String senderName;
        String senderUuid;

        if (msg instanceof CoordShareMessage c) {
            senderName = c.name;
            senderUuid = c.uuid;
        } else if (msg instanceof HeatmapDeltaMessage h) {
            senderName = h.name;
            senderUuid = h.uuid;
        } else {
            // ACK/PING/UNKNOWN — no state change
            return false;
        }

        // Strict friend filtering: only accept from known friends
        if (senderName == null || senderName.isBlank() || !SOCIALS_SERVICE.isFriend(senderName)) {
            return false;
        }

        String nameLower = senderName.toLowerCase();

        if (msg instanceof CoordShareMessage c) {
            FriendLocation loc = new FriendLocation(
                senderUuid, senderName, c.dimension, c.x, c.y, c.z, c.yaw, c.getTimestamp());
            friendLocations.put(nameLower, loc);
            return true;
        }

        if (msg instanceof HeatmapDeltaMessage h && acceptRemoteHeatmap) {
            mergeHeatmapDelta(senderName, h);
            return true;
        }

        return false;
    }

    private void mergeHeatmapDelta(String friendName, HeatmapDeltaMessage delta) {
        String dim = delta.dimension;
        ConcurrentHashMap<String, RemoteHeatCell> dimCells =
                remoteHeatByDimension.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());

        long now = System.currentTimeMillis();
        String friendLower = friendName.toLowerCase();

        for (HeatmapDeltaMessage.CellEntry entry : delta.cells) {
            String cellKey = entry.cellX + "," + entry.cellZ;
            RemoteHeatCell cell = new RemoteHeatCell(
                entry.cellX, entry.cellZ, entry.visits, entry.lastVisit,
                friendLower, now
            );
            dimCells.put(cellKey, cell);
        }
    }

    // ---- Outgoing broadcasts ----

    /** Call once per tick (from feature onPreTick). Rate-limits internally. */
    public void tick() {
        if (!enabled || MC.player == null || MC.level == null) return;

        coordTicks++;
        heatTicks++;

        if (shareCoords && coordTicks >= COORD_INTERVAL_TICKS) {
            coordTicks = 0;
            broadcastLocation();
        }

        if (shareHeatmap && heatTicks >= HEAT_INTERVAL_TICKS) {
            heatTicks = 0;
            broadcastHeatmapDelta();
        }

        expireStale(System.currentTimeMillis());
    }

    @Override
    public void broadcastLocation() {
        if (MC.player == null || MC.level == null) return;

        String uuid = MC.player.getUUID().toString();
        String name = MC.player.getGameProfile().name();
        String dimension = currentDimension();
        double x = MC.player.getX();
        double y = MC.player.getY();
        double z = MC.player.getZ();
        float yaw = MC.player.getYRot();
        long now = System.currentTimeMillis();

        CoordShareMessage msg = new CoordShareMessage(uuid, name, dimension, x, y, z, yaw, now);
        transport.send(msg.toJson().toString());
    }

    @Override
    public void broadcastHeatmapDelta() {
        if (MC.player == null || MC.level == null || !shareHeatmap) return;

        PlayerIntelFeature intel = FEATURE_SERVICE.getStorage().getByClass(PlayerIntelFeature.class);
        if (intel == null) return;

        PlayerIntelFeature.WorldIntel world = intel.getCurrentWorldIntel();
        if (world == null || world.heat.isEmpty()) return;

        String dim = currentDimension();
        long version = heatmapVersionByDimension.computeIfAbsent(dim, k -> 0L) + 1;
        heatmapVersionByDimension.put(dim, version);

        // Build delta per friend: only cells not yet sent to that friend
        for (Map.Entry<String, SocialsStatus> entry : SOCIALS_SERVICE.getSocials().entrySet()) {
            if (entry.getValue() != SocialsStatus.FRIEND) continue;

            String friendName = entry.getKey();
            ConcurrentHashMap<String, Set<String>> friendSent =
                    sentCellsByFriend.computeIfAbsent(friendName, k -> new ConcurrentHashMap<>());
            Set<String> sentSet = friendSent.computeIfAbsent(dim, k -> ConcurrentHashMap.newKeySet());

            List<HeatmapDeltaMessage.CellEntry> delta = new java.util.ArrayList<>();
            for (Map.Entry<String, PlayerIntelFeature.HeatCell> cellEntry : world.heat.entrySet()) {
                String cellKey = cellEntry.getKey();
                if (sentSet.contains(cellKey)) continue;

                PlayerIntelFeature.HeatCell cell = cellEntry.getValue();
                String[] parts = cellKey.split(",");
                int cx = Integer.parseInt(parts[0]);
                int cz = Integer.parseInt(parts[1]);
                delta.add(new HeatmapDeltaMessage.CellEntry(cx, cz, cell.visits, cell.lastVisit));
                sentSet.add(cellKey);
            }

            if (!delta.isEmpty()) {
                HeatmapDeltaMessage msg = new HeatmapDeltaMessage(
                    MC.player.getUUID().toString(),
                    MC.player.getGameProfile().name(),
                    dim,
                    version,
                    delta,
                    System.currentTimeMillis()
                );
                transport.send(msg.toJson().toString());
            }
        }
    }

    @Override
    public void sendAck(UUID friendUuid) {
        // Ack is transport-dependent; no-op transport ignores it.
    }

    // ---- Query APIs (thread-safe) ----

    @Override
    public FriendLocation getFriendLocation(String name) {
        if (name == null) return null;
        FriendLocation loc = friendLocations.get(name.toLowerCase());
        if (loc != null && loc.isStale(stalenessTimeout, System.currentTimeMillis())) {
            return null;
        }
        return loc;
    }

    @Override
    public Map<String, FriendLocation> getFriendLocations() {
        long now = System.currentTimeMillis();
        ConcurrentHashMap<String, FriendLocation> valid = new ConcurrentHashMap<>();
        for (Map.Entry<String, FriendLocation> e : friendLocations.entrySet()) {
            if (!e.getValue().isStale(stalenessTimeout, now)) {
                valid.put(e.getKey(), e.getValue());
            }
        }
        return valid;
    }

    @Override
    public Map<String, RemoteHeatCell> getRemoteHeatCells(String dimension) {
        ConcurrentHashMap<String, RemoteHeatCell> dim = remoteHeatByDimension.get(dimension);
        if (dim == null) return Map.of();
        return Map.copyOf(dim);
    }

    @Override
    public Map<String, Map<String, RemoteHeatCell>> getAllRemoteHeatCells() {
        ConcurrentHashMap<String, Map<String, RemoteHeatCell>> copy = new ConcurrentHashMap<>();
        for (Map.Entry<String, ConcurrentHashMap<String, RemoteHeatCell>> e : remoteHeatByDimension.entrySet()) {
            copy.put(e.getKey(), Map.copyOf(e.getValue()));
        }
        return copy;
    }

    @Override
    public void clearFriendData(String name) {
        if (name == null) return;
        String lower = name.toLowerCase();
        friendLocations.remove(lower);

        // Remove remote heat cells sourced by this friend
        remoteHeatByDimension.values().forEach(dimCells ->
                dimCells.entrySet().removeIf(e -> e.getValue().sourceFriend.equals(lower)));

        sentCellsByFriend.remove(lower);
    }

    @Override
    public void expireStale(long now) {
        // Expire stale friend locations
        friendLocations.entrySet().removeIf(e ->
                e.getValue().isStale(stalenessTimeout, now));

        // Expire remote heat cells older than staleness timeout
        remoteHeatByDimension.values().forEach(dimCells ->
                dimCells.entrySet().removeIf(e ->
                        now - e.getValue().receivedAt > stalenessTimeout));
    }

    // ---- Helpers ----

    private String currentDimension() {
        if (MC.level == null) return "unknown";
        return MC.level.dimension().toString();
    }
}
