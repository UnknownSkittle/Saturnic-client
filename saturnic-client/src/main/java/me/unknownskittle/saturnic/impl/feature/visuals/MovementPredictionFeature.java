package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.ColorSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.PredictMovementUtils;
import me.unknownskittle.saturnic.api.util.entity.EntityUtils;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

/**
 * Draws three curved prediction lines per target: the path the entity is likely to
 * take (straight), plus the paths it would take while drifting left / right.
 * The bend of the side lines is controlled by the Curve setting.
 */
@RegisterFeature
public class MovementPredictionFeature extends Feature {

    public enum Targets {SELF, PLAYERS, ALL}

    public final EnumSetting<Targets> targets = addSetting(new EnumSetting<>("Targets", Targets.PLAYERS));
    public final IntSetting ticks = addSetting(new IntSetting("Length", 30, 5, 120));
    public final DoubleSetting curve = addSetting(new DoubleSetting("Curve", 12.0, 0.0, 60.0));
    public final DoubleSetting width = addSetting(new DoubleSetting("Width", 1.5, 0.5, 4.0));
    public final DoubleSetting range = addSetting(new DoubleSetting("Range", 48.0, 8.0, 256.0));
    public final BoolSetting fadeTail = addSetting(new BoolSetting("FadeTail", true));
    public final ColorSetting lineColor = addSetting(new ColorSetting("LineColor", new Color(90, 200, 255, 255), true));

    public MovementPredictionFeature() {
        super("MovementPrediction", "Shows where entities are likely to go.", FeatureCategory.of("Render"),
                "prediction", "movepred");
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.level == null || MC.player == null) return;

        double maxDistSqr = range.get() * range.get();

        for (Entity entity : collectTargets()) {
            if (entity.isRemoved() || !entity.isAlive()) continue;
            if (MC.player.distanceToSqr(entity.position()) > maxDistSqr) continue;
            if (!(entity instanceof LivingEntity living)) continue;

            renderPrediction(living, maxDistSqr);
        }
    }

    private List<Entity> collectTargets() {
        List<Entity> out = new ArrayList<>();
        Targets mode = targets.get();

        if (mode == Targets.SELF || mode == Targets.ALL) {
            if (MC.player != null) out.add(MC.player);
        }
        if (mode == Targets.PLAYERS || mode == Targets.ALL) {
            for (Player player : EntityUtils.getOtherPlayers()) out.add(player);
        }
        if (mode == Targets.ALL) {
            out.addAll(EntityUtils.getEntities(EntityUtils.EntityTypeCategory.HOSTILE));
            out.addAll(EntityUtils.getEntities(EntityUtils.EntityTypeCategory.NEUTRAL));
            out.addAll(EntityUtils.getEntities(EntityUtils.EntityTypeCategory.PASSIVE));
        }
        return out;
    }

    private void renderPrediction(LivingEntity entity, double maxDistSqr) {
        int steps = ticks.get();
        float bend = curve.get().floatValue();
        Color base = lineColor.get();

        // three scenarios: drifting left, going straight, drifting right
        for (int line = -1; line <= 1; line++) {
            if (line != 0 && bend <= 0f) continue;

            PredictMovementUtils.PredictedEntity state = PredictMovementUtils.toPredicted(entity);
            Vec3 previous = state.pos;

            for (int t = 0; t < steps; t++) {
                final float yawOffset = line * bend * t;
                final PredictMovementUtils.PredictedEntity current = state;

                state = PredictMovementUtils.predict(current, 1, ignored -> inputFor(entity, current, yawOffset));
                if (state == null) break;

                Vec3 next = state.pos;
                if (MC.player.distanceToSqr(next) > maxDistSqr) break;

                Color color = base;
                if (fadeTail.get()) {
                    float alpha = 1f - (t / (float) steps);
                    color = new Color(base.getRed(), base.getGreen(), base.getBlue(),
                            Math.max(20, (int) (base.getAlpha() * alpha)));
                }
                RenderUtil.drawLine(previous, next, color, width.get().floatValue());
                previous = next;
            }
        }
    }

    /**
     * World-space movement input that follows the entity's heading, rotated by
     * {@code yawOffset} degrees so the side lines curve away from the straight one.
     */
    private static Vec3 inputFor(Entity entity, PredictMovementUtils.PredictedEntity state, float yawOffset) {
        Vec3 velocity = state.velocity;
        double horizontalSpeed = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);

        double heading;
        if (horizontalSpeed > 0.02) {
            heading = Math.toDegrees(Math.atan2(-velocity.x, velocity.z));
        } else {
            heading = entity.getYRot();
        }
        heading += yawOffset;

        double rad = Math.toRadians(heading);
        return new Vec3(-Math.sin(rad), 0, Math.cos(rad));
    }
}
