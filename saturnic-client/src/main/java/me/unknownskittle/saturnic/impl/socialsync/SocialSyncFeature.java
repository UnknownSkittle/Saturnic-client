package me.unknownskittle.saturnic.impl.socialsync;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;

import static me.unknownskittle.saturnic.api.SaturnicApi.SOCIAL_SYNC_SERVICE;

/**
 * Social Sync module. Provides settings for sharing/syncing coords and intel
 * heatmap data with friends, plus map display toggles consumed by IntelMapRenderer.
 */
@RegisterFeature
public class SocialSyncFeature extends Feature {

    // Privacy / sync toggles
    public final BoolSetting enabled = addSetting(new BoolSetting("Enabled", false));
    public final BoolSetting shareCoords = addSetting(new BoolSetting("ShareCoords", true));
    public final BoolSetting shareHeatmap = addSetting(new BoolSetting("ShareHeatmap", true));
    public final BoolSetting acceptRemoteHeatmap = addSetting(new BoolSetting("AcceptRemoteHeatmap", true));
    public final IntSetting stalenessSec = addSetting(new IntSetting("StaleSec", 300, 10, 3600));

    // IntelMap display toggles
    public final BoolSetting showFriends = addSetting(new BoolSetting("ShowFriends", true));
    public final BoolSetting showFriendLines = addSetting(new BoolSetting("ShowFriendLines", true));
    public final BoolSetting showSyncedHeatmap = addSetting(new BoolSetting("ShowSyncedHeatmap", true));

    public SocialSyncFeature() {
        super("SocialSync", "Share live coordinates and intel heatmap with friends (Socials list).", FeatureCategory.of("Render"));
        shareCoords.setShowCondition(() -> enabled.get());
        shareHeatmap.setShowCondition(() -> enabled.get());
        acceptRemoteHeatmap.setShowCondition(() -> enabled.get());
        stalenessSec.setShowCondition(() -> enabled.get());
        showFriends.setShowCondition(() -> enabled.get());
        showFriendLines.setShowCondition(() -> enabled.get());
        showSyncedHeatmap.setShowCondition(() -> enabled.get());
    }

    @Override
    public void onEnable() {
        super.onEnable();
        SOCIAL_SYNC_SERVICE.setEnabled(true);
        SOCIAL_SYNC_SERVICE.setShareCoords(shareCoords.get());
        SOCIAL_SYNC_SERVICE.setShareHeatmap(shareHeatmap.get());
        SOCIAL_SYNC_SERVICE.setAcceptRemoteHeatmap(acceptRemoteHeatmap.get());
        SOCIAL_SYNC_SERVICE.setStalenessTimeout(stalenessSec.get() * 1000L);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        SOCIAL_SYNC_SERVICE.setEnabled(false);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPreTick(PreTickEvent event) {
        if (!enabled.get()) return;

        // Push setting changes to service
        SOCIAL_SYNC_SERVICE.setShareCoords(shareCoords.get());
        SOCIAL_SYNC_SERVICE.setShareHeatmap(shareHeatmap.get());
        SOCIAL_SYNC_SERVICE.setAcceptRemoteHeatmap(acceptRemoteHeatmap.get());
        SOCIAL_SYNC_SERVICE.setStalenessTimeout(stalenessSec.get() * 1000L);

        SOCIAL_SYNC_SERVICE.tick();
    }
}
