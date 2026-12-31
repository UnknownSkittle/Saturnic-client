package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.StairBlock;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class FastStairsFeature extends Feature {

    public FastStairsFeature() {
        super("FastStairs", "Jumps on stairs precisely so you speed up.", FeatureCategory.of("Movement"), "fastclimb");
    }

    @SubscribeEvent
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        if (MC.player.input.getMoveVector().y <= 0.01f)
            return;

        if (!MC.player.onGround())
            return;

        BlockPos below = BlockPos.containing(MC.player.getX(), MC.player.getY() - 1.0, MC.player.getZ());

        if (MC.level.getBlockState(below).getBlock() instanceof StairBlock)
            MC.player.jumpFromGround();
    }
}