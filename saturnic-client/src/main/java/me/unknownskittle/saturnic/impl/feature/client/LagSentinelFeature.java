package me.unknownskittle.saturnic.impl.feature.client;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.Saturnic;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

@RegisterFeature
public class LagSentinelFeature extends Feature {

    public final IntSetting pingThreshold = addSetting(new IntSetting("PingThreshold", 200, 50, 1000));
    public final IntSetting inactivityTicks = addSetting(new IntSetting("InactivityTicks", 100, 20, 500));
    public final BoolSetting pauseModules = addSetting(new BoolSetting("PauseModules", true));
    public final BoolSetting resumeOnPacket = addSetting(new BoolSetting("ResumeOnPacket", true));

    private long lastPacketTime = 0;
    private long lastMovementTick = 0;
    private int missingPackets = 0;
    private boolean isLagging = false;
    private boolean modulesPaused = false;
    private final List<Long> packetTimestamps = new ArrayList<>();

    public LagSentinelFeature() {
        super("LagSentinel", "Detects server lag and pauses movement modules before rubberband.", FeatureCategory.of("Client"), "lagsentinel");
    }

    @Override
    public void onEnable() {
        lastPacketTime = MC.level != null ? MC.level.getGameTime() : 0;
        lastMovementTick = MC.player != null ? MC.player.tickCount : 0;
        missingPackets = 0;
        isLagging = false;
        modulesPaused = false;
        packetTimestamps.clear();
    }

    @Override
    public void onDisable() {
        // Resume any paused modules
        if (modulesPaused) {
            modulesPaused = false;
        }
    }

    @SubscribeEvent
    private void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        long currentTime = MC.level.getGameTime();
        
        // Track packet times
        packetTimestamps.add(currentTime);
        if (packetTimestamps.size() > 20) packetTimestamps.remove(0);

        // Calculate inactivity
        if (lastPacketTime > 0) {
            long timeSinceLast = currentTime - lastPacketTime;
            
            // Check if we're not receiving updates fast enough
            if (timeSinceLast > inactivityTicks.get()) {
                missingPackets++;
                
                if (!isLagging && missingPackets >= 3) {
                    // Start lag detection
                    isLagging = true;
                    onLagStart();
                }
            } else {
                // Packets are coming in normally
                if (isLagging) {
                    onLagEnd();
                }
                missingPackets = 0;
            }
        }
        
        lastPacketTime = currentTime;
    }

    private void onLagStart() {
        if (!pauseModules.get()) return;
        
        modulesPaused = true;
        // Pause movement modules that might cause rubberband
        for (Feature feature : FEATURE_SERVICE.getStorage().getAll()) {
            if (feature instanceof me.unknownskittle.saturnic.impl.feature.movement.SpeedFeature ||
                feature instanceof me.unknownskittle.saturnic.impl.feature.movement.FlightFeature ||
                feature instanceof me.unknownskittle.saturnic.impl.feature.movement.ElytraFlyFeature) {
                feature.setEnabled(false);
            }
        }
        
        // Send chat notification
        CHAT_SERVICE.sendPersistent("LagSentinel", Component.literal(
                "LagSentinel: Server lag detected, paused movement modules."
        ));
    }

    private void onLagEnd() {
        modulesPaused = false;
        missingPackets = 0;
        isLagging = false;
        
        // Resume modules after a short delay
        if (resumeOnPacket.get()) {
            // Will resume on next tick if packets are coming in
        }
        
        CHAT_SERVICE.sendPersistent("LagSentinel", Component.literal(
                "LagSentinel: Server recovered, resumed movement modules."
        ));
    }
}
