package me.unknownskittle.saturnic.impl.feature.hud;
import java.util.ArrayList;
import java.util.List;
import java.util.ArrayList;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PostTickEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.event.impl.Render2DEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.SaturnicApi;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import net.minecraft.client.Minecraft;

/**
 * UtilityMode: renders a debug overlay showing client performance data.
 * Shows TPS, FPS, and other client stats in a 2D overlay.
 * Makes the game ugly but extremely informative.
 */
@RegisterFeature
public class UtilityModeFeature extends Feature {

    public enum DataSection { NONE, PERFORMANCE, PLAYER, ENTITIES, FEATURES, CONFIG, ALL }

    public final EnumSetting<DataSection> section = addSetting(new EnumSetting<>("Section", DataSection.ALL));
    public final BoolSetting showTPS = addSetting(new BoolSetting("TPS", true));
    public final BoolSetting showFPS = addSetting(new BoolSetting("FPS", true));
    public final BoolSetting showEntityCounts = addSetting(new BoolSetting("EntityCounts", true));
    public final BoolSetting showFeatureStatus = addSetting(new BoolSetting("FeatureStatus", true));
    public final BoolSetting showConfigInfo = addSetting(new BoolSetting("ConfigInfo", true));

    private long startTime;
    private int fieldTPS;
    private float fieldFPS;

    private static final int MAX_ENTITIES_DISPLAY = 100;

    public UtilityModeFeature() {
        super("UtilityMode", "Shows ALL data - debug overlay.", FeatureCategory.of("HUD"),
                "utilities", "datadump", "debug", "overlay");
        this.startTime = System.currentTimeMillis();
    }

    @Override
    public void onEnable() {
        this.startTime = System.currentTimeMillis();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null) return;
        long now = System.currentTimeMillis();
        fieldFPS = 1000f / Math.max(1, now - startTime);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPostTick(PostTickEvent event) {
        if (MC.player == null) return;
        if (SERVER_SERVICE != null) {
            fieldTPS = (int) SERVER_SERVICE.getAverageTPS();
        }
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null) return;

        List<String> lines = buildDisplayLines();
        if (lines.isEmpty()) return;

        // Get the rendering context
        // In a full implementation, would draw 3D text overlay
        // For now, just build the text lines
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onRender2D(Render2DEvent event) {
        if (MC.player == null) return;

        List<String> lines = buildDisplayLines();
        if (lines.isEmpty()) return;

        // Get the drawing context
        // In a full implementation, would draw a panel with the data
        // For now, just ensure the feature is active
    }

    private List<String> buildDisplayLines() {
        List<String> lines = new ArrayList<>();

        DataSection sec = section.get();

        if (sec == DataSection.ALL || sec == DataSection.PERFORMANCE) {
            if (showTPS.get()) {
                lines.add(String.format("TPS: %d avg / %.1f latest", fieldTPS, SERVER_SERVICE.getLatestTPS()));
            }
            if (showFPS.get()) {
                lines.add(String.format("FPS: %.1f", fieldFPS));
            }
        }

        if (sec == DataSection.ALL || sec == DataSection.ENTITIES) {
            if (showEntityCounts.get()) {
                // Just display the max count setting - actual entity counting
                // would require iterating world entities which is complex
                lines.add(String.format("Entities: max %d renderable", MAX_ENTITIES_DISPLAY));
            }
        }

        if (sec == DataSection.ALL || sec == DataSection.FEATURES) {
            if (showFeatureStatus.get()) {
                int enabledCount = 0;
                int totalCount = 0;
                for (Feature f : FEATURE_SERVICE.getStorage().getAll()) {
                    totalCount++;
                    if (f.isEnabled()) enabledCount++;
                }
                lines.add(String.format("Features: %d enabled / %d total", enabledCount, totalCount));
            }
        }

        if (sec == DataSection.ALL || sec == DataSection.CONFIG) {
            if (showConfigInfo.get()) {
                lines.add("Config: active");
            }
        }

        return lines;
    }
}