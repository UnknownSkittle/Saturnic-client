package me.unknownskittle.saturnic.impl.feature.hud;

import me.unknownskittle.saturnic.api.model.feature.HudElementFeature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.impl.client.ClientBranding;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

@RegisterFeature
public class WatermarkFeature extends HudElementFeature {
    public final IntSetting size = addSetting(new IntSetting("Size", 28, 12, 96));

    public WatermarkFeature() {
        super("Watermark", "Displays client watermark icon.", 0, 0, 28, 28);
    }

    @Override
    public List<TextElement> getTextElements() {
        this.width = size.get();
        this.height = size.get();
        return List.of();
    }

    @Override
    public Component getDisplayText() {
        return null;
    }

    @Override
    public void renderItems(GuiGraphics context) {
        this.width = size.get();
        this.height = size.get();
        ClientBranding.drawLogo(context, getRenderX(), getRenderY(), size.get());
    }
}
