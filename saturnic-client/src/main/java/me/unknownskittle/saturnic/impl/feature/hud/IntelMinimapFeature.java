package me.unknownskittle.saturnic.impl.feature.hud;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.core.socialsync.FriendLocation;
import me.unknownskittle.saturnic.api.core.socialsync.RemoteHeatCell;
import me.unknownskittle.saturnic.api.core.socialsync.SocialSyncService;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render2DEvent;
import me.unknownskittle.saturnic.api.model.feature.HudElementFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.KeyBindSetting;
import me.unknownskittle.saturnic.impl.feature.visuals.PlayerIntelFeature;
import me.unknownskittle.saturnic.impl.gui.IntelMapRenderer;
import me.unknownskittle.saturnic.impl.gui.screen.HudEditorScreen;
import me.unknownskittle.saturnic.impl.gui.screen.LocationMapScreen;
import net.minecraft.client.gui.GuiGraphics;

import java.awt.Rectangle;
import java.util.List;
import java.util.Map;

import static me.unknownskittle.saturnic.api.SaturnicApi.FEATURE_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.KEYBIND_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;
import static me.unknownskittle.saturnic.api.SaturnicApi.SOCIAL_SYNC_SERVICE;

@RegisterFeature
public class IntelMinimapFeature extends HudElementFeature {
    public final IntSetting size = addSetting(new IntSetting("Size", 112, 64, 192));
    public final IntSetting range = addSetting(new IntSetting("Range", 128, 32, 1024));
    public final BoolSetting labels = addSetting(new BoolSetting("Labels", true));
    public final KeyBindSetting openMapKey = addSetting(new KeyBindSetting("OpenMap", KeyBindSetting.KEY_NONE));

    // Social sync display toggles
    public final BoolSetting showFriends = addSetting(new BoolSetting("Show Friends", true));
    public final BoolSetting showFriendLines = addSetting(new BoolSetting("Show Friend Lines", true));
    public final BoolSetting showSyncedHeatmap = addSetting(new BoolSetting("Show Synced Heatmap", true));

    public IntelMinimapFeature() {
        super("IntelMinimap", "Shows player intel heat, sightings, saved bases, and synced friends on the HUD.", 0, 0, 112, 112);
    }

    @Override
    public List<TextElement> getTextElements() {
        width = size.get();
        height = size.get();
        return List.of();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null || !KEYBIND_SERVICE.isPressedToggle(openMapKey)) return;
        PlayerIntelFeature intel = FEATURE_SERVICE.getStorage().getByClass(PlayerIntelFeature.class);
        if (intel != null) MC.setScreen(new LocationMapScreen(intel));
    }

    @SubscribeEvent
    public void onRender(Render2DEvent event) {
        if (MC.screen instanceof HudEditorScreen) return;
        renderMinimap(event.getDrawContext());
    }

    public void renderMinimap(GuiGraphics graphics) {
        if (MC.player == null || MC.level == null || MC.options.hideGui || MC.getDebugOverlay().showDebugScreen()) return;

        int left = getRenderX();
        int top = getRenderY();
        int mapSize = size.get();
        int playerX = MC.player.blockPosition().getX();
        int playerZ = MC.player.blockPosition().getZ();
        String playerDimension = MC.level.dimension().toString();

        PlayerIntelFeature intel = FEATURE_SERVICE.getStorage().getByClass(PlayerIntelFeature.class);
        PlayerIntelFeature.WorldIntel world = intel == null ? null : intel.getCurrentWorldIntel();

        // Friend locations and remote heatmap (thread-safe snapshots)
        SocialSyncService socialSync = SOCIAL_SYNC_SERVICE;
        Map<String, FriendLocation> friends = socialSync.isEnabled() && showFriends.get()
                ? socialSync.getFriendLocations() : Map.of();
        Map<String, RemoteHeatCell> remoteHeat = socialSync.isEnabled() && showSyncedHeatmap.get()
                ? socialSync.getRemoteHeatCells(playerDimension) : Map.of();

        graphics.fill(left - 2, top - 14, left + mapSize + 2, top + mapSize + 2, 0xB9161D20);
        graphics.drawString(MC.font, "INTEL", left + 3, top - 12, 0xFFEAF4F4, true);
        graphics.drawString(MC.font, "N", left + mapSize / 2 - 3, top + 2, 0xFFEAF4F4, true);
        IntelMapRenderer.drawMap(graphics, MC.font, world, new Rectangle(left, top, mapSize, mapSize),
                playerX, playerZ, range.get(), true, playerX, playerZ, labels.get(),
                playerDimension, friends, remoteHeat,
                showFriends.get(), showFriendLines.get(), showSyncedHeatmap.get());
    }
}
