package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.AddEntityEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.*;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class EnemyNotifierFeature extends Feature {

    private static final class Marker {
        final String name;
        final Vec3 pos;
        final long timeMs;
        final UUID uuid;
        Marker(String name, Vec3 pos, long timeMs, UUID uuid) {
            this.name = name; this.pos = pos; this.timeMs = timeMs; this.uuid = uuid;
        }
    }

    public final BoolSetting notifyChat = addSetting(new BoolSetting("NotifyChat", true));
    public final BoolSetting showMarker = addSetting(new BoolSetting("ShowMarker", true));
    public final IntSetting markerSeconds = addSetting(new IntSetting("MarkerSeconds", 30, 5, 300));
    public final IntSetting cooldownSeconds = addSetting(new IntSetting("CooldownSeconds", 15, 1, 120));
    public final BoolSetting ignoreFriends = addSetting(new BoolSetting("IgnoreFriends", true));

    private final Map<UUID, Marker> markers = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastNotify = new ConcurrentHashMap<>();

    public EnemyNotifierFeature() {
        super("EnemyNotifier", "Notifies when a non-friend player enters render distance and marks their position.", FeatureCategory.of("Render"), "enemynotifier", "playeralert");
        markerSeconds.setShowCondition(showMarker::get);
    }

    @Override
    protected void onDisable() {
        markers.clear();
        lastNotify.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onEntitySpawn(AddEntityEvent event) {
        if (MC.player == null || MC.level == null) return;
        if (!(MC.level.getEntity(event.getPacket().getId()) instanceof Player player)) return;
        if (player == MC.player) return;
        String name = player.getName().getString();
        if (ignoreFriends.get() && SOCIALS_SERVICE.isFriend(name)) return;

        long now = System.currentTimeMillis();
        Long last = lastNotify.get(player.getUUID());
        if (last != null && now - last < cooldownSeconds.get() * 1000L) return;
        lastNotify.put(player.getUUID(), now);

        Vec3 pos = new Vec3(player.getX(), player.getY(), player.getZ());
        markers.put(player.getUUID(), new Marker(name, pos, now, player.getUUID()));

        if (notifyChat.get()) {
            CHAT_SERVICE.sendRaw("§c[Enemy] §f" + name + " §7entered render distance at §f" +
                    (int) pos.x + " " + (int) pos.y + " " + (int) pos.z +
                    " §7(" + (int) MC.player.distanceTo(player) + "m)");
        }
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null || !showMarker.get()) return;
        long now = System.currentTimeMillis();
        long maxAge = markerSeconds.get() * 1000L;
        Iterator<Map.Entry<UUID, Marker>> it = markers.entrySet().iterator();
        while (it.hasNext()) {
            Marker m = it.next().getValue();
            if (now - m.timeMs > maxAge) { it.remove(); continue; }
            Vec3 p = m.pos;
            AABB box = new AABB(p.x - 0.3, p.y, p.z - 0.3, p.x + 0.3, p.y + 2.0, p.z + 0.3);
            Color c = new Color(255, 60, 60, 180);
            RenderUtil.drawBoxLines(box, c, true, true, 1.5f);
            // small vertical line marker
            RenderUtil.drawBoxLines(new AABB(p.x - 0.02, p.y, p.z - 0.02, p.x + 0.02, p.y + 20, p.z + 0.02), new Color(255, 60, 60, 90), true, true, 1.0f);
        }
    }
}
