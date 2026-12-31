package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.impl.feature.client.ColorFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;
import static me.unknownskittle.saturnic.api.SaturnicApi.FEATURE_SERVICE;

@RegisterFeature
public class BlockHighlightFeature extends Feature {

    public final BoolSetting fill = addSetting(new BoolSetting("Fill", true));

    public BlockHighlightFeature() {
        super("BlockHighlight", "Highlights block you look at.", FeatureCategory.of("Render"));
    }

    @SubscribeEvent
    public void onRender3dEvent(Render3DEvent event) {
        if (MC.hitResult != null && MC.hitResult instanceof BlockHitResult blockHitResult) {
            if (blockHitResult.getType() == HitResult.Type.MISS || blockHitResult.getType() == HitResult.Type.ENTITY)
                return;

            RenderUtil.drawBlockPosLines(MC.level, blockHitResult.getBlockPos(), MC.level.getBlockState(blockHitResult.getBlockPos()), FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class).getStyledGlobalColor(), fill.get(), true, 1.5f);
        }
    }
}
