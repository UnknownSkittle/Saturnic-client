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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;

@RegisterFeature
public class RoadRadarFeature extends Feature {

    public final IntSetting scanDistance = addSetting(new IntSetting("ScanDistance", 50, 10, 200));
    public final IntSetting scanHeight = addSetting(new IntSetting("ScanHeight", 64, 10, 256));
    public final BoolSetting showHoles = addSetting(new BoolSetting("ShowHoles", true));
    public final BoolSetting showObstructions = addSetting(new BoolSetting("ShowObstructions", true));
    public final BoolSetting stopBeforeImpact = addSetting(new BoolSetting("StopBeforeImpact", false));
    public final IntSetting tickDelay = addSetting(new IntSetting("TickDelay", 2, 1, 10));

    private int tickCounter = 0;
    private final List<BlockPos> detectedHoles = new ArrayList<>();
    private final List<BlockPos> detectedObstructions = new ArrayList<>();
    private boolean shouldStop = false;

    public RoadRadarFeature() {
        super("RoadRadar", "Scans loaded chunks ahead for holes and obstructions on your flight line.", FeatureCategory.of("Movement"), "roadradar");
    }

    @Override
    public void onEnable() {
        tickCounter = 0;
        detectedHoles.clear();
        detectedObstructions.clear();
        shouldStop = false;
    }

    @Override
    public void onDisable() {
        // No state to restore
    }

    @SubscribeEvent
    private void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        tickCounter++;
        if (tickCounter < tickDelay.get()) return;

        tickCounter = 0;
        scanFlightLine();
    }

    private void scanFlightLine() {
        detectedHoles.clear();
        detectedObstructions.clear();

        Player player = MC.player;
        BlockPos playerPos = player.blockPosition();
        int playerX = playerPos.getX();
        int playerY = playerPos.getY();
        int playerZ = playerPos.getZ();

        // Get player's yaw and direction
        float yaw = player.getYRot();
        double dirX = -Mth.sin((yaw * Math.PI / 180.0));
        double dirZ = Mth.cos((yaw * Math.PI / 180.0));

        // Scan ahead in a cone/line
        for (int i = 1; i <= scanDistance.get(); i++) {
            // Calculate position ahead
            int checkX = playerX + (int)(dirX * i);
            int checkZ = playerZ + (int)(dirZ * i);

            // Check multiple heights
            for (int h = -scanHeight.get(); h <= scanHeight.get(); h += 16) {
                int checkY = playerY + h;

                BlockPos checkPos = new BlockPos(checkX, checkY, checkZ);
                BlockState state = MC.level.getBlockState(checkPos);
                BlockGetter level = MC.level;

                // Check if block is air (hole) or solid (obstruction)
                if (state.isAir()) {
                    // It's a hole - check if it's directly in our path
                    double distance = Math.hypot(checkX - playerX, checkZ - playerZ);
                    if (distance <= scanDistance.get()) {
                        detectedHoles.add(checkPos);
                    }
                } else if (!state.isViewBlocking(level, checkPos)) {
                    // It's an obstruction blocking view/movement
                    detectedObstructions.add(checkPos);
                }
            }
        }

        // Check if we should stop before impact
        if (stopBeforeImpact.get() && !detectedObstructions.isEmpty()) {
            // Simple check - if there's an obstruction very close, set flag
            // This would need integration with movement modules to actually stop
        }
    }

    // Helper method to convert degrees to radians (since MthDegrees might not exist)
    private double toRadians(float degrees) {
        return degrees * Math.PI / 180.0;
    }

    public List<BlockPos> getDetectedHoles() {
        return detectedHoles;
    }

    public List<BlockPos> getDetectedObstructions() {
        return detectedObstructions;
    }
}
