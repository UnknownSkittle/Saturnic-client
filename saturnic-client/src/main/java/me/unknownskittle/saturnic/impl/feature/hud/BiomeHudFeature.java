package me.unknownskittle.saturnic.impl.feature.hud;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.feature.HudElementFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import static me.unknownskittle.saturnic.api.SaturnicApi.CAT_FORMAT;
import static me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class BiomeHudFeature extends HudElementFeature {

    public BiomeHudFeature() {
        super("Biome", "Shows current biome.", 10, 160, 100, 9);
    }

    @Override
    public Component getDisplayText() {
        String biome = "unknown";
        if (MC.level != null && MC.player != null) {
            BlockPos pos = MC.player.blockPosition();
            var holder = MC.level.getBiome(pos);
            var key = holder.unwrapKey();
            if (key.isPresent()) {
                String raw = String.valueOf(key.get()); // ResourceKey[minecraft:worldgen/biome / minecraft:plains]
                int idx = raw.lastIndexOf('/');
                biome = idx >= 0 ? raw.substring(idx + 1).replace("]", "") : raw;
            }
        }
        Component c = CAT_FORMAT.format("{global}Biome {gray}- {white}" + biome);
        width = FONT_SERVICE.getWidth(c);
        height = FONT_SERVICE.getHeight();
        return c;
    }
}
