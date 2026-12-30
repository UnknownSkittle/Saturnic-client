package namidevelopment.kiriyaga.nami.impl.feature.client;

import namidevelopment.kiriyaga.api.annotation.RegisterFeature;
import namidevelopment.kiriyaga.api.annotation.SubscribeEvent;
import namidevelopment.kiriyaga.api.event.impl.PreTickEvent;
import namidevelopment.kiriyaga.api.model.feature.Feature;
import namidevelopment.kiriyaga.api.model.feature.FeatureCategory;
import namidevelopment.kiriyaga.api.model.setting.BoolSetting;
import namidevelopment.kiriyaga.api.model.setting.EnumSetting;
import namidevelopment.kiriyaga.api.model.setting.IntSetting;
import java.util.ArrayList;
import java.util.List;
import namidevelopment.kiriyaga.nami.Nami;
import static namidevelopment.kiriyaga.api.NamiApi.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

@RegisterFeature
public class ModuleConflictsFeature extends Feature {

    public enum DisplayMode { LIST, CHIP }

    public final EnumSetting<DisplayMode> mode = addSetting(new EnumSetting<>("Display", DisplayMode.LIST));
    public final IntSetting maxModules = addSetting(new IntSetting("MaxModules", 20, 5, 50));
    public final BoolSetting showRotation = addSetting(new BoolSetting("ShowRotation", true));
    public final BoolSetting showInput = addSetting(new BoolSetting("ShowInput", true));

    // This tick's module requests
    private final List<String> activeRotationModules = new ArrayList<>();
    private final List<String> activeInputModules = new ArrayList<>();

    public ModuleConflictsFeature() {
        super("ModuleConflicts", "HUD showing which modules requested rotation or input this tick.", FeatureCategory.of("HUD"), "moduleconflicts");
    }

    @Override
    public void onEnable() {
        activeRotationModules.clear();
        activeInputModules.clear();
    }

    @SubscribeEvent
    private void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        // Clear previous tick's requests
        activeRotationModules.clear();
        activeInputModules.clear();

        // Collect all enabled features that request rotation or input
        for (Feature feature : FEATURE_SERVICE.getStorage().getAll()) {
            if (!feature.isEnabled()) continue;

            String name = feature.getName();

            // Track rotation requests from modules that have rotation control
            if (feature instanceof namidevelopment.kiriyaga.nami.impl.feature.movement.ElytraFlyFeature) {
                activeRotationModules.add(name);
            }
            // Track input requests - most enabled features have some input
            activeInputModules.add(name);
        }

        // Sort and trim
        activeRotationModules.sort(String::compareTo);
        activeInputModules.sort(String::compareTo);

        if (activeRotationModules.size() > maxModules.get()) {
            activeRotationModules.subList(maxModules.get(), activeRotationModules.size()).clear();
        }
        if (activeInputModules.size() > maxModules.get()) {
            activeInputModules.subList(maxModules.get(), activeInputModules.size()).clear();
        }
    }
}
