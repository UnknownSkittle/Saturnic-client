package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.Render2DEvent;
import me.unknownskittle.saturnic.api.event.impl.VisGraphEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.chunk.VisGraph;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class ViewClipFeature extends Feature {

    public final DoubleSetting distance = addSetting(new DoubleSetting("Distance", 3.5, 1, 9));
    public final BoolSetting animate = addSetting(new BoolSetting("Animation", true));
    public final BoolSetting visGraph = addSetting(new BoolSetting("NoCull", true));

    private float currentDistance = 3.5f;

    public ViewClipFeature() {
        super("ViewClip", "Disables block clipping and extends camera distance.", FeatureCategory.of("Render"), "viewclip");
    }

    @SubscribeEvent
    public void onRender2D(Render2DEvent ev) {
        CameraType perspective = MC.options.getCameraType();

        if (perspective == CameraType.FIRST_PERSON) {
            currentDistance = 1f;
        } else {
            if (animate.get()) {
                currentDistance += (float) (distance.get() - currentDistance) * 0.12f;
            } else {
                currentDistance = distance.get().floatValue();
            }
        }
    }

    @SubscribeEvent
    public void onVisGraph(VisGraphEvent ev) {
        if (visGraph.get()) {
            ev.cancel();
        }
    }

    public float getAnimatedDistance() {
        return currentDistance;
    }
}