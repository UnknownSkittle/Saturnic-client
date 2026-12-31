package me.unknownskittle.saturnic.impl.feature.world;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.world.inventory.ClickType;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class ChestStealerFeature extends Feature {
    public final IntSetting delay = addSetting(new IntSetting("Delay", 2, 0, 20));
    private int waitTicks;

    public ChestStealerFeature() {
        super("ChestStealer", "Moves container contents into your inventory.", FeatureCategory.of("World"), "stealer");
    }

    @Override
    public void onDisable() {
        waitTicks = 0;
    }

    @SubscribeEvent
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.gameMode == null || !(MC.screen instanceof ContainerScreen)) {
            waitTicks = 0;
            return;
        }

        var menu = MC.player.containerMenu;
        int containerSlots = menu.slots.size() - 36;
        if (containerSlots <= 0)
            return;
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }

        for (int slot = 0; slot < containerSlots; slot++) {
            if (!menu.getSlot(slot).hasItem())
                continue;
            MC.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, MC.player);
            waitTicks = delay.get();
            return;
        }
    }
}
