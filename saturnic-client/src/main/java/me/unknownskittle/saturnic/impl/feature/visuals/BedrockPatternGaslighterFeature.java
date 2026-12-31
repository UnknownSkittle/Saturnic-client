package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.awt.*;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class BedrockPatternGaslighterFeature extends Feature {

    public final IntSetting radius = addSetting(new IntSetting("Radius", 16, 4, 48));
    public final IntSetting maxBlocksPerTick = addSetting(new IntSetting("MaxBlocks", 200, 20, 2000));

    public BedrockPatternGaslighterFeature() {
        super("BedrockPatternGaslighter", "Client-side overlay that masks bedrock pattern to reduce screenshot/stream pattern leakage.", FeatureCategory.of("Render"), "bedrockgaslighter", "bedrockmask");
    }

    @SubscribeEvent
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null || MC.level == null) return;
        BlockPos center = MC.player.blockPosition();
        int r = radius.get();
        int rendered = 0;
        int max = maxBlocksPerTick.get();

        // Render a uniform overlay over bedrock so the underlying pattern is visually obscured.
        int maxY = MC.level.getMinY() + MC.level.getHeight() - 1;
        for (int y = Math.max(MC.level.getMinY(), center.getY() - r); y <= Math.min(center.getY() + r, maxY) && rendered < max; y++) {
            for (int x = center.getX() - r; x <= center.getX() + r && rendered < max; x++) {
                for (int z = center.getZ() - r; z <= center.getZ() + r && rendered < max; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!MC.level.getBlockState(pos).is(Blocks.BEDROCK)) continue;
                    // Deterministic "fake" variation based on position to break recognizable pattern.
                    int hash = (x * 734287 ^ y * 912931 ^ z * 192731);
                    int v = 45 + Math.floorMod(hash, 35); // dark gray variation
                    Color c = new Color(v, v, v, 255);
                    AABB box = new AABB(pos);
                    RenderUtil.drawBoxLines(box, c, true, false, 0f);
                    rendered++;
                }
            }
        }
    }
}
