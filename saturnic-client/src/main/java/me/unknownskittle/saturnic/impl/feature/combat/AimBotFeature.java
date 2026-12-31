package me.unknownskittle.saturnic.impl.feature.combat;

import me.unknownskittle.saturnic.api.core.rotation.model.RotationRequest;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.KeyBindSetting;
import me.unknownskittle.saturnic.impl.feature.client.ColorFeature;
import me.unknownskittle.saturnic.api.util.entity.TargetUtils;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.*;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.util.RotationUtils.getYRotToVec;
import static me.unknownskittle.saturnic.api.util.RotationUtils.getXRotToVec;

/**
 * AimBot with modes: Nudge (tiny adjustments), Auto (continuously aim), Hold (aim while key held).
 * Marks combat targets via the Mark feature.
 */
@RegisterFeature
public class AimBotFeature extends Feature {

    public enum Mode { NUDGE, AUTO, HOLD }

    public final EnumSetting<Mode> mode = addSetting(new EnumSetting<>("Mode", Mode.NUDGE));
    public final BoolSetting render = addSetting(new BoolSetting("Render", true));
    public final BoolSetting markTargets = addSetting(new BoolSetting("MarkTargets", true));
    public final IntSetting maxTargets = addSetting(new IntSetting("MaxTargets", 3, 1, 10));

    private Entity currentTarget = null;
    private long lastToggleTime = 0;
    private static final long TOGGLE_DELAY_MS = 200;

    public AimBotFeature() {
        super("AimBot", "Automatically aims at targets.", FeatureCategory.of("Combat"), "aimbot", "aim");
        addSetting(keyBind);
    }

    @Override
    public void onDisable() {
        currentTarget = null;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;
        this.clearDisplayInfo();

        if (!keyBind.isBound()) {
            // In HOLD mode, if no key is bound, disable the feature
            if (mode.get() == Mode.HOLD) {
                currentTarget = null;
            }
            return;
        }

        // Get targets
        java.util.List<Entity> targets = TargetUtils.getTargets(maxTargets.get());
        if (targets.isEmpty()) {
            currentTarget = null;
            return;
        }

        // Select target (first valid living entity that's not us)
        Entity target = null;
        for (Entity t : targets) {
            if (t instanceof LivingEntity living && !living.isDeadOrDying() && living != MC.player) {
                target = t;
                break;
            }
        }

        if (target == null) {
            currentTarget = null;
            return;
        }

        currentTarget = target;
        this.addDisplayInfo(target.getName().getString());

        // Mode-specific behavior
        switch (mode.get()) {
            case NUDGE:
                // Nudge: submit small rotation adjustments every tick to keep aiming
                submitNudgeRotations(target);
                break;
            case AUTO:
                // Auto: continuously submit rotation to aim at target
                submitRotations(target);
                break;
            case HOLD:
                // Hold: already handled by key check above
                submitRotations(target);
                break;
        }
    }

    private void submitRotations(Entity target) {
        Vec3 aimPos = getAimPosition(target);
        float yRot = (float) getYRotToVec(MC.player, aimPos);
        float xRot = (float) getXRotToVec(MC.player, aimPos);

        ROTATION_SERVICE.getRequestHandler().submit(new RotationRequest(
                AimBotFeature.class.getName(),
                6,
                yRot,
                xRot
        ));
    }

    private void submitNudgeRotations(Entity target) {
        // Small nudge: offset the rotation slightly to keep the aim "tracking"
        Vec3 aimPos = getAimPosition(target);
        float baseYRot = (float) getYRotToVec(MC.player, aimPos);
        float baseXRot = (float) getXRotToVec(MC.player, aimPos);

        // Apply a small nudge offset (e.g., 0.5 degrees) to keep tracking
        float nudgeYRot = baseYRot + (float) (Math.random() * 1.0 - 0.5);
        float nudgeXRot = baseXRot + (float) (Math.random() * 1.0 - 0.5);

        ROTATION_SERVICE.getRequestHandler().submit(new RotationRequest(
                AimBotFeature.class.getName(),
                6,
                nudgeYRot,
                nudgeXRot
        ));
    }

    private Vec3 getAimPosition(Entity entity) {
        AABB box = entity.getBoundingBox();
        Vec3 center = getEntityCenter(entity);
        double distance = MC.player.getEyePosition().distanceTo(center);

        double heightBoost = box.getYsize() * 0.75 + distance * 0.03;
        return new Vec3(center.x, box.minY + heightBoost, center.z);
    }

    private static Vec3 getEntityCenter(Entity entity) {
        AABB box = entity.getBoundingBox();
        return new Vec3(
                (box.minX + box.maxX) / 2.0,
                (box.minY + box.maxY) / 2.0,
                (box.minZ + box.maxZ) / 2.0
        );
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onRender3D(Render3DEvent event) {
        if (!render.get() || currentTarget == null || MC.player == null || MC.player.isDeadOrDying()) return;

        ColorFeature colorFeature = FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class);
        drawBox(currentTarget, colorFeature.getStyledGlobalColor(), event.getMatrices(), event.getTickDelta());
    }

    private void drawBox(Entity entity, Color color, PoseStack matrices, float partialTicks) {
        double interpX = entity.xOld + (entity.getX() - entity.xOld) * partialTicks;
        double interpY = entity.yOld + (entity.getY() - entity.yOld) * partialTicks;
        double interpZ = entity.zOld + (entity.getZ() - entity.zOld) * partialTicks;
        AABB box = entity.getBoundingBox().move(interpX - entity.getX(), interpY - entity.getY(), interpZ - entity.getZ());

        RenderUtil.drawBoxLines(box, color, true, true, 1.5f);
    }
}