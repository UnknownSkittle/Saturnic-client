package me.unknownskittle.saturnic.api.core.font;

import me.unknownskittle.saturnic.api.contract.FeatureContractService;
import me.unknownskittle.saturnic.api.contract.feature.FontFeatureConfig;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public class FontMetrics {

    private final FontRendererProvider rendererProvider;

    public FontMetrics(FontRendererProvider rendererProvider) {
        this.rendererProvider = rendererProvider;
    }

    public int getHeight() {
        FontFeatureConfig fontFeature = FeatureContractService.get(FontFeatureConfig.class);
        if (!fontFeature.isEnabled())
            return rendererProvider.getRenderer().lineHeight;
        return Math.round(fontFeature.getGlyphSize() * 0.85f);
    }
}
