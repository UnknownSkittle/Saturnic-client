package me.unknownskittle.saturnic.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import me.unknownskittle.saturnic.api.event.impl.LedgeClipEvent;
import me.unknownskittle.saturnic.api.event.impl.LiquidPushEvent;
import me.unknownskittle.saturnic.api.event.impl.SprintResetEvent;
import me.unknownskittle.saturnic.impl.feature.exploits.ReachFeature;
import me.unknownskittle.saturnic.impl.feature.movement.ElytraFlyFeature;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
@Mixin(Player.class)
public abstract class MixinPlayer extends LivingEntity {
    protected MixinPlayer(EntityType<? extends LivingEntity> entityType, Level world) {
        super(entityType, world);
    }

    @Inject(method = "isStayingOnGroundSurface", at = @At("HEAD"), cancellable = true)
    private void clipAtLedge(CallbackInfoReturnable<Boolean> cir) {
        LedgeClipEvent ledgeClipEvent = new LedgeClipEvent();
        EVENT_SERVICE.post(ledgeClipEvent);

        if (ledgeClipEvent.isCancelled()) {
            cir.setReturnValue(ledgeClipEvent.getClipped());
        }
    }

    @Inject(method = "attack", at = @At("HEAD"))
    private void onAttack(Entity target, CallbackInfo ci) {
        if ((Object)this != MC.player) return;

        SprintResetEvent sprintResetEvent = new SprintResetEvent();
        EVENT_SERVICE.post(sprintResetEvent);

        if (!sprintResetEvent.isCancelled()) {
            this.setDeltaMovement(this.getDeltaMovement().multiply(0.6, 1.0, 0.6));
            this.setSprinting(false);
        }
    }

    @Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void isPushedByFluids(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this != MC.player)
            return;

        LiquidPushEvent pushFluidsEvent = new LiquidPushEvent();
        EVENT_SERVICE.post(pushFluidsEvent);
        if (pushFluidsEvent.isCancelled()) {
            cir.setReturnValue(false);
            cir.cancel();
        }
    }

    @ModifyReturnValue(method = "blockInteractionRange", at = @At("RETURN"))
    private double getBlockInteractionRange(double d) {
        if (FEATURE_SERVICE == null || FEATURE_SERVICE.getStorage() == null || FEATURE_SERVICE.getStorage().getByClass(ReachFeature.class) == null || !FEATURE_SERVICE.getStorage().getByClass(ReachFeature.class).isEnabled())
            return d;

        return FEATURE_SERVICE.getStorage().getByClass(ReachFeature.class).block.get() + d;
    }

    @ModifyReturnValue(method = "entityInteractionRange", at = @At("RETURN"))
    private double getEntityInteractionRange(double d) {
        if (FEATURE_SERVICE == null || FEATURE_SERVICE.getStorage() == null || FEATURE_SERVICE.getStorage().getByClass(ReachFeature.class) == null || !FEATURE_SERVICE.getStorage().getByClass(ReachFeature.class).isEnabled())
            return d;

        return FEATURE_SERVICE.getStorage().getByClass(ReachFeature.class).entity.get() + d;
    }

    /**
     * Manual 6DOF elytra flight velocity override.
     * Replaces vanilla travel computation when ElytraFly manual mode is active,
     * applying velocity directly from raw player input instead of simulating keys.
     */
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void saturnic$elytraTravel(Vec3 movement, CallbackInfo ci) {
        if ((Object) this != MC.player) return;
        if (!MC.player.isFallFlying()) return;

        ElytraFlyFeature elytraFly = FEATURE_SERVICE.getStorage().getByClass(ElytraFlyFeature.class);
        if (elytraFly == null || !elytraFly.isEnabled()) return;

        // Only intercept manual modes. BOUNCE still launches fall-flying but
        // leaves movement to the user once airborne (no key holds, no pitch autopilot).
        if (elytraFly.mode.get() == ElytraFlyFeature.FlyMode.BOUNCE) return;

        Vec3 vel = computeManualVelocity(elytraFly);
        this.setDeltaMovement(vel);
        this.move(MoverType.SELF, vel);
        ci.cancel();
    }

    private Vec3 computeManualVelocity(ElytraFlyFeature elytraFly) {
        var cache = INPUT_SERVICE.getInputCache();
        int x = (cache.right() ? 1 : 0) - (cache.left() ? 1 : 0);
        int z = (cache.forward() ? 1 : 0) - (cache.back() ? 1 : 0);

        double hSpeed = elytraFly.horizontalSpeed.get();
        double vSpeed = elytraFly.verticalSpeed.get();
        double microSink = elytraFly.microSink.get();

        double mx = 0.0, my = 0.0, mz = 0.0;

        if (x != 0 || z != 0) {
            float yaw = MC.player.getYRot();
            double sin = Math.sin(Math.toRadians(yaw));
            double cos = Math.cos(Math.toRadians(yaw));
            // Strafe relative to camera yaw: forward = -sin, cos ; right = -cos, -sin (rotated 90°)
            double fwdX = -sin;
            double fwdZ =  cos;
            double rgtX = -cos;
            double rgtZ = -sin;
            mx = (fwdX * z + rgtX * x) * hSpeed;
            mz = (fwdZ * z + rgtZ * x) * hSpeed;
        }

        if (cache.jump()) {
            my = vSpeed;
        } else if (cache.shift()) {
            my = -vSpeed;
        } else if (microSink > 0.0) {
            my = -microSink; // hover sink to avoid anti-cheat hover flags
        }

        return new Vec3(mx, my, mz);
    }
}