package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.WhitelistSetting;
import me.unknownskittle.saturnic.api.util.ColorUtils;
import me.unknownskittle.saturnic.api.util.entity.EntityUtils;
import me.unknownskittle.saturnic.api.util.entity.HostileUtils;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import me.unknownskittle.saturnic.impl.feature.client.ColorFeature;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.awt.*;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
@RegisterFeature
public class EntitySearchFeature extends Feature {

    private final WhitelistSetting entityWhitelist = addSetting(new WhitelistSetting("Whitelist", true, WhitelistSetting.Type.ENTITY));
    public final BoolSetting renderBoxes = addSetting(new BoolSetting("Render", true));
    public EntitySearchFeature() {
        super("EntitySearch", "Searchs for specified entities.", FeatureCategory.of("Render"));
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onRender(Render3DEvent event) {
        if (MC.level == null || MC.player == null) return;

        for (Entity entity : EntityUtils.getEntities(EntityUtils.EntityTypeCategory.ALL)) {
            if (entity.isRemoved() || !entity.isAlive()) continue;

            if (!matchesEntity(entity)) continue;

            Color color = getColorForEntity(entity);

            double interpX = entity.xOld + (entity.getX() - entity.xOld) * event.getTickDelta();
            double interpY = entity.yOld + (entity.getY() - entity.yOld) * event.getTickDelta();
            double interpZ = entity.zOld + (entity.getZ() - entity.zOld) * event.getTickDelta();

            AABB box = entity.getBoundingBox().move(
                    interpX - entity.getX(),
                    interpY - entity.getY(),
                    interpZ - entity.getZ()
            );

            if (renderBoxes.get()) {
                RenderUtil.drawBoxLines(box, color, true, true, 1.5f);
            }

        }
    }

    boolean matchesEntity(Entity entity) {
        return entityWhitelist.getWhitelist().contains(EntityType.getKey(entity.getType()));
    }

    Color getColorForEntity(Entity entity) {
        if (entity instanceof Player) {
            return FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class).getStyledGlobalColor();
        }
        // O(1) predicates, see ESPFeature.getColorForEntity for why
        if (HostileUtils.isPassive(entity)) return ColorUtils.COLOR_PASSIVE;
        if (HostileUtils.isNeutral(entity)) return ColorUtils.COLOR_NEUTRAL;
        if (HostileUtils.isHostile(entity)) return ColorUtils.COLOR_HOSTILE;
        if (entity instanceof ItemEntity) return ColorUtils.COLOR_ITEM;
        return Color.WHITE;
    }
}
