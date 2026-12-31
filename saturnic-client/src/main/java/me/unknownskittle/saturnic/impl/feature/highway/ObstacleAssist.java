package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class ObstacleAssist extends Feature {

    public enum Action {
        STOP,
        WARN
    }

    private enum Hazard {
        NONE,
        HOLE,
        WALL,
        LAVA
    }

    public final IntSetting scanDistance = addSetting(new IntSetting("ScanDistance", 6, 1, 16));
    public final IntSetting scanWidth = addSetting(new IntSetting("ScanWidth", 1, 0, 3));
    public final BoolSetting stopOnHole = addSetting(new BoolSetting("StopOnHole", true));
    public final BoolSetting stopOnWall = addSetting(new BoolSetting("StopOnWall", true));
    public final BoolSetting stopOnLava = addSetting(new BoolSetting("StopOnLava", true));
    public final EnumSetting<Action> action = addSetting(new EnumSetting<>("Action", Action.STOP));
    public final IntSetting checkInterval = addSetting(new IntSetting("CheckInterval", 2, 1, 10));

    private Hazard lastHazard = Hazard.NONE;
    private BlockPos hazardPos = null;
    private long lastCheckTick = 0;
    private boolean holdingInput = false;

    public ObstacleAssist() {
        super("ObstacleAssist", "Scans ahead for holes/walls/lava and stops or warns before impact.", FeatureCategory.of("Highway"), "obstacleassist", "hwyobstacle");
    }

    @Override
    protected void onEnable() {
        lastHazard = Hazard.NONE;
        hazardPos = null;
        lastCheckTick = 0;
        holdingInput = false;
    }

    @Override
    protected void onDisable() {
        releaseHold();
        lastHazard = Hazard.NONE;
        hazardPos = null;
    }

    @SubscribeEvent(priority = EventPriority.HIGH) // run before travel so it can claim input
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) {
            releaseHold();
            return;
        }

        HighwayService hwy = HighwayService.get();
        if (hwy == null || !hwy.isEnabled()) {
            releaseHold();
            this.clearDisplayInfo();
            return;
        }

        long tick = MC.level.getGameTime();
        if (tick - lastCheckTick < checkInterval.get()) {
            // Keep holding state between checks.
            updateDisplay();
            return;
        }
        lastCheckTick = tick;

        Hazard found = Hazard.NONE;
        BlockPos foundPos = null;

        int maxDist = scanDistance.get();
        int width = scanWidth.get();
        // Scan limited positions: (distance * (2*width+1) * 2 checks) is small.
        outer:
        for (int d = 1; d <= maxDist; d++) {
            for (int w = -width; w <= width; w++) {
                BlockPos ahead = posAhead(hwy, d, w);
                if (ahead == null) continue;

                if (stopOnLava.get() && isLavaHazard(ahead)) {
                    found = Hazard.LAVA;
                    foundPos = ahead;
                    break outer;
                }
                if (stopOnWall.get() && isWallHazard(ahead)) {
                    found = Hazard.WALL;
                    foundPos = ahead;
                    break outer;
                }
                if (stopOnHole.get() && isHoleHazard(ahead)) {
                    found = Hazard.HOLE;
                    foundPos = ahead;
                    break outer;
                }
            }
        }

        lastHazard = found;
        hazardPos = foundPos;

        if (found != Hazard.NONE && action.get() == Action.STOP) {
            // Claim input at high priority so travel modules pause.
            boolean claimed = hwy.claimControl(HighwayService.ControlType.INPUT, this.getName(), 100);
            if (claimed || hwy.isController(HighwayService.ControlType.INPUT, this.getName())) {
                holdingInput = true;
                INPUT_SERVICE.getClientHandler().overrideMovement(this.getName(), false, false, false, false);
            }
        } else {
            releaseHold();
        }

        if (found != Hazard.NONE && action.get() == Action.WARN) {
            // Warn once per detection change (simple: when found, send persistent-style via display; no chat spam)
            // Display is enough; chat would spam.
        }

        updateDisplay();
    }

    private void updateDisplay() {
        this.clearDisplayInfo();
        if (lastHazard == Hazard.NONE) {
            this.addDisplayInfo("CLEAR");
        } else {
            this.addDisplayInfo(lastHazard.name());
            if (hazardPos != null && MC.player != null) {
                int dist = (int) Math.round(Math.sqrt(MC.player.distanceToSqr(hazardPos.getX() + 0.5, MC.player.getY(), hazardPos.getZ() + 0.5)));
                this.addDisplayInfo(dist + "m");
            }
        }
    }

    private BlockPos posAhead(HighwayService hwy, int distance, int lateral) {
        if (MC.player == null) return null;
        BlockPos base = MC.player.blockPosition();
        HighwayService.AxisMode axis = hwy.getActiveAxis();

        int dx = 0;
        int dz = 0;
        int lx = 0;
        int lz = 0;
        switch (axis) {
            case XP: dx = 1; lz = 1; break; // right is +Z
            case XM: dx = -1; lz = -1; break;
            case ZP: dz = 1; lx = -1; break; // right is -X
            case ZM: dz = -1; lx = 1; break;
            case XP_ZP: dx = 1; dz = 1; lx = -1; lz = 1; break; // approx lateral
            case XM_ZM: dx = -1; dz = -1; lx = 1; lz = -1; break;
            case XP_ZM: dx = 1; dz = -1; lx = -1; lz = -1; break;
            case XM_ZP: dx = -1; dz = 1; lx = 1; lz = 1; break;
            default: dx = 0; dz = 1; break;
        }
        return base.offset(dx * distance + lx * lateral, 0, dz * distance + lz * lateral);
    }

    private boolean isWallHazard(BlockPos pos) {
        BlockState feet = MC.level.getBlockState(pos);
        BlockState head = MC.level.getBlockState(pos.above());
        return isSolidBlocking(feet) || isSolidBlocking(head);
    }

    private boolean isSolidBlocking(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (!state.getFluidState().isEmpty()) return false;
        // Treat most solid/collision blocks as walls in the travel path.
        return state.blocksMotion();
    }

    private boolean isHoleHazard(BlockPos pos) {
        // Check floor at expected highway floor level and below.
        HighwayService hwy = HighwayService.get();
        int floorY = hwy != null ? hwy.getProfile().floorY : (MC.player.blockPosition().getY() - 1);

        BlockPos floorPos = new BlockPos(pos.getX(), floorY, pos.getZ());
        BlockPos below1 = floorPos.below();
        BlockState floor = MC.level.getBlockState(floorPos);
        BlockState below = MC.level.getBlockState(below1);
        BlockState feet = MC.level.getBlockState(new BlockPos(pos.getX(), floorY + 1, pos.getZ()));

        boolean floorMissing = !floor.blocksMotion() && floor.getFluidState().isEmpty();
        boolean deepHole = floorMissing && !below.blocksMotion() && below.getFluidState().isEmpty();
        boolean lavaInHole = floorMissing && (isLava(floor) || isLava(below) || isLava(feet));
        return deepHole || lavaInHole;
    }

    private boolean isLavaHazard(BlockPos pos) {
        HighwayService hwy = HighwayService.get();
        int floorY = hwy != null ? hwy.getProfile().floorY : (MC.player.blockPosition().getY() - 1);
        for (int y = floorY - 1; y <= floorY + 2; y++) {
            BlockPos p = new BlockPos(pos.getX(), y, pos.getZ());
            BlockState s = MC.level.getBlockState(p);
            if (isLava(s)) return true;
        }
        return false;
    }

    private boolean isLava(BlockState state) {
        if (state == null) return false;
        return state.is(Blocks.LAVA) || state.getFluidState().is(Fluids.LAVA) || state.getFluidState().is(Fluids.FLOWING_LAVA);
    }

    private void releaseHold() {
        if (!holdingInput) return;
        HighwayService hwy = HighwayService.get();
        try {
            INPUT_SERVICE.getClientHandler().clearOverride(this.getName());
        } catch (Exception ignored) {
        }
        if (hwy != null) {
            hwy.releaseControl(HighwayService.ControlType.INPUT, this.getName());
        }
        holdingInput = false;
    }
}
