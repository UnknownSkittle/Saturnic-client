package me.unknownskittle.saturnic.impl.feature.visuals;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.Render2DEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.ColorSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static me.unknownskittle.saturnic.api.SaturnicApi.CONFIG_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.LOGGER;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;
import static me.unknownskittle.saturnic.api.util.render.RenderUtil.project;
import static me.unknownskittle.saturnic.api.util.render.RenderUtil.projectionVisible;

/**
 * Remembers the last known position of every player and marks the spot where they
 * disconnected (tab-list removal), rendering a box + name + time until they rejoin
 * or the spot expires. Spots are persisted per server like PlayerIntel.
 */
@RegisterFeature
public class LogoutSpotFeature extends Feature {

    public final BoolSetting showBox = addSetting(new BoolSetting("Box", true));
    public final BoolSetting showName = addSetting(new BoolSetting("Name", true));
    public final BoolSetting showTime = addSetting(new BoolSetting("Time", true));
    public final IntSetting lifetime = addSetting(new IntSetting("Lifetime", 300, 10, 1800));
    public final IntSetting maxSpots = addSetting(new IntSetting("MaxSpots", 32, 1, 256));
    public final ColorSetting spotColor = addSetting(new ColorSetting("SpotColor", new Color(255, 90, 90, 255), true));

    private static final long SAVE_INTERVAL_MILLIS = 30_000L;

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Path dataFile = CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath()
            .resolve("logout-spots.json");

    /** UUID -> last known position while the player was connected. */
    private final Map<UUID, TrackedPlayer> tracked = new HashMap<>();
    private final List<LogoutSpot> spots = new ArrayList<>();

    private long lastSaveMillis;
    private boolean dirty;

    public LogoutSpotFeature() {
        super("LogoutSpots", "Marks where players disconnected.", FeatureCategory.of("Render"),
                "logoutspot", "logspots");
        loadData();
    }

    @Override
    public void onEnable() {
        tracked.clear();
        spots.clear();
    }

    @Override
    public void onDisable() {
        saveData();
        tracked.clear();
        spots.clear();
    }

    /** Remember positions of everyone currently connected. Call once per tick. */
    @SubscribeEvent
    public void onPreTick(me.unknownskittle.saturnic.api.event.impl.PreTickEvent event) {
        trackPlayers();
    }

    private void trackPlayers() {
        if (MC.level == null) return;

        for (Player player : MC.level.players()) {
            if (player == MC.player || player.isRemoved()) continue;
            TrackedPlayer entry = tracked.computeIfAbsent(player.getUUID(), id -> new TrackedPlayer());
            entry.name = player.getName().getString();
            entry.x = player.getX();
            entry.y = player.getY();
            entry.z = player.getZ();
            entry.dimension = MC.level.dimension().toString();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!isEnabled() || MC.getConnection() == null) return;
        if (!(event.getPacket() instanceof ClientboundPlayerInfoRemovePacket removePacket)) return;

        for (UUID id : removePacket.profileIds()) {
            TrackedPlayer entry = tracked.get(id);
            if (entry == null || entry.name == null) continue;

            ClientPacketListener connection = MC.getConnection();
            String name = connection.getPlayerInfo(id) != null
                    ? connection.getPlayerInfo(id).getProfile().name()
                    : entry.name;

            addSpot(name, entry.x, entry.y, entry.z, entry.dimension);
            tracked.remove(id);
        }
    }

    private void addSpot(String name, double x, double y, double z, String dimension) {
        spots.removeIf(spot -> spot.name.equalsIgnoreCase(name));

        while (spots.size() >= Math.max(1, maxSpots.get())) {
            spots.remove(0);
        }

        spots.add(new LogoutSpot(name, x, y, z, dimension, System.currentTimeMillis()));
        dirty = true;
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.level == null || !showBox.get()) return;
        long now = System.currentTimeMillis();

        for (LogoutSpot spot : currentSpots(now)) {
            if (!isCurrentDimension(spot)) continue;

            double size = 0.3;
            AABB box = new AABB(
                    spot.x - size, spot.y, spot.z - size,
                    spot.x + size, spot.y + 1.8, spot.z + size);
            Color color = spotColor.get();
            RenderUtil.drawBoxLines(box, color, false, true, 1.5f);
        }
    }

    @SubscribeEvent
    public void onRender2D(Render2DEvent event) {
        if (MC.level == null || (!showName.get() && !showTime.get())) return;
        long now = System.currentTimeMillis();

        int[] viewport = RenderUtil.getViewport();
        var graphics = event.getDrawContext();

        for (LogoutSpot spot : currentSpots(now)) {
            if (!isCurrentDimension(spot)) continue;

            Vec3 projected = project(new Vec3(spot.x, spot.y + 2.1, spot.z), viewport);
            if (!projectionVisible(projected)
                    || !Double.isFinite(projected.x) || !Double.isFinite(projected.y)) continue;
            if (projected.x < 0 || projected.x > graphics.guiWidth()
                    || projected.y < 0 || projected.y > graphics.guiHeight()) continue;

            StringBuilder text = new StringBuilder();
            if (showName.get()) text.append(spot.name);
            if (showTime.get()) {
                if (text.length() > 0) text.append(" · ");
                text.append(formatAge(now - spot.time));
            }
            if (text.isEmpty()) continue;

            Component label = Component.literal(text.toString());
            int width = FONT_SERVICE.getWidth(label);
            int x = (int) projected.x - width / 2;
            int y = (int) projected.y;

            graphics.fill(x - 2, y - 2, x + width + 2, y + FONT_SERVICE.getHeight() + 2, 0x90000000);
            FONT_SERVICE.drawText(graphics, label, x, y, spotColor.get().getRGB(), true);
        }
    }

    private List<LogoutSpot> currentSpots(long now) {
        long maxAge = lifetime.get() * 1000L;
        spots.removeIf(spot -> now - spot.time > maxAge);

        if (dirty && now - lastSaveMillis >= SAVE_INTERVAL_MILLIS) saveData();
        return spots;
    }

    private static boolean isCurrentDimension(LogoutSpot spot) {
        return MC.level != null && spot.dimension != null
                && spot.dimension.equals(MC.level.dimension().toString());
    }

    private static String formatAge(long millis) {
        long seconds = millis / 1000;
        if (seconds < 60) return seconds + "s";
        long minutes = seconds / 60;
        if (minutes < 60) return minutes + "m";
        return (minutes / 60) + "h" + (minutes % 60) + "m";
    }

    public void saveData() {
        try {
            Files.createDirectories(dataFile.getParent());
            SpotData data = new SpotData();
            data.spots = new ArrayList<>(spots);
            Files.writeString(dataFile, gson.toJson(data), StandardCharsets.UTF_8);
            dirty = false;
            lastSaveMillis = System.currentTimeMillis();
        } catch (IOException e) {
            LOGGER.error("Failed to save logout spots to " + dataFile, e);
        }
    }

    private void loadData() {
        if (!Files.exists(dataFile)) return;
        try {
            SpotData data = gson.fromJson(Files.readString(dataFile, StandardCharsets.UTF_8), SpotData.class);
            if (data != null && data.spots != null) {
                spots.addAll(data.spots);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Failed to load logout spots from " + dataFile, e);
        }
    }

    private static class TrackedPlayer {
        String name;
        double x, y, z;
        String dimension;
    }

    public static class LogoutSpot {
        public String name;
        public double x, y, z;
        public String dimension;
        public long time;

        public LogoutSpot(String name, double x, double y, double z, String dimension, long time) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.dimension = dimension;
            this.time = time;
        }
    }

    private static class SpotData {
        List<LogoutSpot> spots = new ArrayList<>();
    }
}
