package me.unknownskittle.saturnic.impl.feature.movement;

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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import java.util.ArrayList;
import java.util.List;

@RegisterFeature
public class SetbackMapFeature extends Feature {

    public final IntSetting mapDistance = addSetting(new IntSetting("MapDistance", 100, 10, 300));
    public final BoolSetting recordSetbacks = addSetting(new BoolSetting("RecordSetbacks", true));
    public final BoolSetting lowerSpeedCap = addSetting(new BoolSetting("LowerSpeedCap", true));
    public final IntSetting speedCapReduction = addSetting(new IntSetting("SpeedCapReduction", 20, 5, 50));

    private final List<SetbackRecord> setbackRecords = new ArrayList<>();
    private long lastRecordTick = 0;

    public SetbackMapFeature() {
        super("SetbackMap", "Records setback locations and speeds per server.", FeatureCategory.of("World"), "setbackmap");
    }

    @Override
    public void onEnable() {
        setbackRecords.clear();
        lastRecordTick = 0;
    }

    @Override
    public void onDisable() {
        // No state to restore
    }

    @SubscribeEvent
    private void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        // Record setbacks periodically
        if (MC.level.getGameTime() - lastRecordTick > 20) { // every tick ~1/20s
            lastRecordTick = MC.level.getGameTime();
            recordSetback();
        }
    }

    private void recordSetback() {
        Player player = MC.player;
        BlockPos playerPos = player.blockPosition();
        
        // Record setback: player position and speed
        float horzSpeed = (float)(Math.abs(player.getDeltaMovement().x) + Math.abs(player.getDeltaMovement().z));
        
        setbackRecords.add(new SetbackRecord(
                MC.level.getGameTime(),
                playerPos.getX(),
                playerPos.getY(),
                playerPos.getZ(),
                horzSpeed
        ));
        
        // Trim old records
        if (setbackRecords.size() > mapDistance.get()) {
            setbackRecords.remove(0);
        }
    }

    // Report a setback from other modules or events
    public void reportSetback(int x, int z, float speed) {
        setbackRecords.add(new SetbackRecord(
                MC.level.getGameTime(),
                x, 64, z,
                speed
        ));
        
        // Trim old records
        if (setbackRecords.size() > mapDistance.get()) {
            setbackRecords.remove(0);
        }
    }

    // Get recorded setbacks (for use by other modules)
    public List<SetbackRecord> getSetbackRecords() {
        return setbackRecords;
    }

    // Helper class for setback records
    public static class SetbackRecord {
        long tick = 0;
        int x = 0, y = 0, z = 0;
        float speed = 0;

        SetbackRecord(long tick, int x, int y, int z, float speed) {
            this.tick = tick;
            this.x = x;
            this.y = y;
            this.z = z;
            this.speed = speed;
        }
    }
}
