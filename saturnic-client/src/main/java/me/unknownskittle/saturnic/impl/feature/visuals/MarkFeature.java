package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.ColorSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.util.entity.TargetUtils;
import me.unknownskittle.saturnic.api.util.entity.EntityUtils;
import me.unknownskittle.saturnic.api.util.entity.HostileUtils;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.*;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.util.RotationUtils.getEntityCenter;

/**
 * Mark feature: highlights players/mobs you are in combat with.
 * Draws 3D boxes around combat targets so you can easily identify them.
 */
@RegisterFeature
public class MarkFeature extends Feature {

    public enum RenderMode { BOX, GLOW, NAME }

    public final EnumSetting<RenderMode> mode = addSetting(new EnumSetting<>("Mode", RenderMode.BOX));
    public final BoolSetting showPlayers = addSetting(new BoolSetting("Players", true));
    public final BoolSetting showHostiles = addSetting(new BoolSetting("Hostiles", true));
    public final BoolSetting showNeutrals = addSetting(new BoolSetting("Neutrals", false));
    public final BoolSetting showPassives = addSetting(new BoolSetting("Passives", false));
    public final DoubleSetting markRange = addSetting(new DoubleSetting("Range", 80.0, 10.0, 256.0));
    public final ColorSetting boxColor = addSetting(new ColorSetting("BoxColor", new Color(255, 0, 0, 255), true));
    public final DoubleSetting lineWidth = addSetting(new DoubleSetting("LineWidth", 2.0, 0.5, 10.0));

    private Entity lastRenderTarget = null;

    public MarkFeature() {
        super("Mark", "Marks players/mobs you are in combat with.", FeatureCategory.of("Render"), "mark", "targetmarker");
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.level == null || MC.player == null) return;

        this.clearDisplayInfo();
        this.addDisplayInfo(mode.get().toString());

        double maxDistSqr = markRange.get() * markRange.get();

        // Collect entities to mark based on mode
        java.util.List<Entity> entities = new java.util.ArrayList<>();

        switch (mode.get()) {
            case BOX:
                // Get targets using TargetUtils logic (hostiles, neutrals, passives)
                if (showHostiles.get()) {
                    for (Entity e : TargetUtils.getTargets(100, markRange.get())) {
                        if (!entities.contains(e)) entities.add(e);
                    }
                }
                if (showNeutrals.get()) {
                    // Neutrals: entities not hostile but not passive either
                    for (Entity e : EntityUtils.getEntities(EntityUtils.EntityTypeCategory.NEUTRAL)) {
                        if (!entities.contains(e)) entities.add(e);
                    }
                }
                if (showPassives.get()) {
                    for (Entity e : EntityUtils.getEntities(EntityUtils.EntityTypeCategory.PASSIVE)) {
                        if (!entities.contains(e)) entities.add(e);
                    }
                }
                break;
            case GLOW:
                // Similar collection but for glow mode
                if (showPlayers.get()) {
                    for (Player p : EntityUtils.getOtherPlayers()) {
                        if (!entities.contains(p)) entities.add(p);
                    }
                }
                break;
        }

        // Render marked entities
        for (Entity entity : entities) {
            if (entity.isRemoved() || !entity.isAlive()) continue;
            if (MC.player.distanceToSqr(entity.position()) > maxDistSqr) continue;
            if (!(entity instanceof LivingEntity living)) continue;

            // Skip the player themselves
            if (entity == MC.player) continue;

            // For hostiles check if they're actually hostile
            if (entity instanceof Player && !HostileUtils.isHostile(entity)) {
                if (mode.get() == RenderMode.BOX && !showPlayers.get()) continue;
            }

            // Draw box around the entity
            renderEntityBox(entity, event.getMatrices(), event.getTickDelta());
        }
    }

    private void renderEntityBox(Entity entity, PoseStack matrices, float partialTicks) {
        double interpX = entity.xOld + (entity.getX() - entity.xOld) * partialTicks;
        double interpY = entity.yOld + (entity.getY() - entity.yOld) * partialTicks;
        double interpZ = entity.zOld + (entity.getZ() - entity.zOld) * partialTicks;
        AABB box = entity.getBoundingBox().move(interpX - entity.getX(), interpY - entity.getY(), interpZ - entity.getZ());

        RenderUtil.drawBoxLines(box, boxColor.get(), true, true, lineWidth.get().floatValue());
    }
}