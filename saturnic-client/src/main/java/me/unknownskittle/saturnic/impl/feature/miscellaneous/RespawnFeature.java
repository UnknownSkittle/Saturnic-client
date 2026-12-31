package me.unknownskittle.saturnic.impl.feature.miscellaneous;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.OpenScreenEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
@RegisterFeature
public class RespawnFeature extends Feature {

    public final BoolSetting sendCords = addSetting(new BoolSetting("LogCords", true));
    public final BoolSetting autoRespawn = addSetting(new BoolSetting("AutoRespawn", false));

    public RespawnFeature() {
        super("Respawn", "Death screen tweaks.", FeatureCategory.of("Miscellaneous"), "autorespawn");
    }

    boolean b = false;

    @Override
    public void onEnable() {
        b = false;
    }
    @SubscribeEvent
    public void onTick(PreTickEvent ev) {
        if (MC == null || MC.player == null || !MC.player.isDeadOrDying() || b)
            return;

        b = true;
        if (sendCords.get()) {
            String coords = String.format("X: %d Y: %d Z: %d",
                    Math.round(MC.player.position().x),
                    Math.round(MC.player.position().y),
                    Math.round(MC.player.position().z));
            Component reason = CAT_FORMAT.format("Death coordinates: {global}" + coords + "{gray}.");
            CHAT_SERVICE.sendPersistent("deathcoords", reason);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onOpenScreen(OpenScreenEvent event) {
        if (!(event.getScreen() instanceof DeathScreen)) return;
        if (MC == null || MC.player == null) return;

        if (autoRespawn.get()) {

            MC.player.respawn();
            event.cancel();
        }
        b = false;
    }
}
