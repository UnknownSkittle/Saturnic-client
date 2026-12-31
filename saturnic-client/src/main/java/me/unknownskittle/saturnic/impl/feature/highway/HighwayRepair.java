package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.InteractionUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class HighwayRepair extends Feature {

    private enum State {
        IDLE,
        REPAIRING,
        NO_MATERIALS
    }

    public final IntSetting forwardDistance = addSetting(new IntSetting("Forward", 4, 1, 8));
    public final IntSetting backDistance = addSetting(new IntSetting("Back", 2, 0, 6));
    public final IntSetting scanPerTick = addSetting(new IntSetting("ScanPerTick", 32, 4, 128));
    public final IntSetting maxPlacementsPerTick = addSetting(new IntSetting("MaxPlacements", 1, 1, 4));
    public final DoubleSetting range = addSetting(new DoubleSetting("Range", 4.5, 1.0, 6.0));
    public final BoolSetting rotate = addSetting(new BoolSetting("Rotate", true));
    public final BoolSetting strictDirection = addSetting(new BoolSetting("StrictDirection", false));
    public final BoolSetting swing = addSetting(new BoolSetting("Swing", true));
    public final BoolSetting repairFloor = addSetting(new BoolSetting("RepairFloor", true));
    public final BoolSetting repairBelowFloor = addSetting(new BoolSetting("RepairBelowFloor", true));
    public final BoolSetting preferObsidian = addSetting(new BoolSetting("PreferObsidian", true));

    private State state = State.IDLE;
    private final List<BlockPos> targets = new ArrayList<>();

    public HighwayRepair() {
        super("HighwayRepair", "Finds and repairs missing floor/hole blocks in the highway profile.", FeatureCategory.of("Highway"), "highwayrepair", "hwyrepair");
    }

    @Override
    protected void onEnable() {
        state = State.IDLE;
        targets.clear();
    }

    @Override
    protected void onDisable() {
        targets.clear();
        state = State.IDLE;
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null || MC.gameMode == null) return;

        HighwayService hwy = HighwayService.get();
        if (hwy == null || !hwy.isEnabled()) {
            this.clearDisplayInfo();
            this.addDisplayInfo("NO SERVICE");
            return;
        }

        collectTargets(hwy);
        this.clearDisplayInfo();
        this.addDisplayInfo(state.name());
        this.addDisplayInfo("targets " + targets.size());

        if (targets.isEmpty()) {
            state = State.IDLE;
            return;
        }

        int slot = findBlockSlot();
        if (slot == -1) {
            state = State.NO_MATERIALS;
            this.addDisplayInfo("NO BLOCKS");
            return;
        }

        INVENTORY_SERVICE.getSwapHandler().attemptSwitch(slot, false);
        ItemStack held = MC.player.getInventory().getItem(slot);
        if (held.isEmpty() || !(held.getItem() instanceof BlockItem)) {
            state = State.NO_MATERIALS;
            return;
        }

        state = State.REPAIRING;
        int placed = 0;
        for (BlockPos pos : targets) {
            if (placed >= maxPlacementsPerTick.get()) break;
            if (MC.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > range.get() * range.get()) continue;
            if (!needsRepair(pos)) continue;

            boolean ok = InteractionUtils.placeBlock(pos, held.getItem(), false, range.get(), rotate.get(), strictDirection.get(), true, swing.get(), this.getName(), false);
            if (ok) placed++;
            if (placed >= 1) break;
        }
    }

    private void collectTargets(HighwayService hwy) {
        targets.clear();
        HighwayService.HighwayProfile profile = hwy.getProfile();
        BlockPos base = MC.player.blockPosition();
        int fwd = forwardDistance.get();
        int back = backDistance.get();
        int width = Math.max(1, profile.width);
        int half = width / 2;
        int floorY = profile.floorY;
        int scanned = 0;
        int maxScan = scanPerTick.get();

        for (int d = -back; d <= fwd && scanned < maxScan; d++) {
            for (int w = -half; w <= half && scanned < maxScan; w++) {
                if (repairFloor.get()) {
                    scanned++;
                    BlockPos floorPos = mapOffset(hwy.getActiveAxis(), base, d, w, floorY);
                    if (floorPos != null && needsRepair(floorPos)) targets.add(floorPos.immutable());
                }
                if (repairBelowFloor.get() && scanned < maxScan) {
                    scanned++;
                    BlockPos belowPos = mapOffset(hwy.getActiveAxis(), base, d, w, floorY - 1);
                    if (belowPos != null && needsRepair(belowPos)) targets.add(belowPos.immutable());
                }
            }
        }

        targets.sort(Comparator.comparingDouble(p -> MC.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
    }

    private boolean needsRepair(BlockPos pos) {
        BlockState state = MC.level.getBlockState(pos);
        if (state == null) return false;
        if (state.isAir()) return true;
        if (!state.getFluidState().isEmpty()) return true;
        return state.canBeReplaced();
    }

    private int findBlockSlot() {
        int obsidian = -1;
        int netherrack = -1;
        int anySolid = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) continue;
            var block = blockItem.getBlock();
            if (block == Blocks.OBSIDIAN && obsidian == -1) obsidian = i;
            if (block == Blocks.NETHERRACK && netherrack == -1) netherrack = i;
            if (block != Blocks.SAND && block != Blocks.GRAVEL && block != Blocks.TORCH && anySolid == -1) anySolid = i;
        }
        if (preferObsidian.get() && obsidian != -1) return obsidian;
        if (netherrack != -1) return netherrack;
        return anySolid != -1 ? anySolid : obsidian;
    }

    private BlockPos mapOffset(HighwayService.AxisMode axis, BlockPos base, int forward, int lateral, int y) {
        int dx = 0, dz = 0, lx = 0, lz = 0;
        switch (axis) {
            case XP: dx = 1; lz = 1; break;
            case XM: dx = -1; lz = -1; break;
            case ZP: dz = 1; lx = -1; break;
            case ZM: dz = -1; lx = 1; break;
            case XP_ZP: dx = 1; dz = 1; lx = -1; lz = 1; break;
            case XM_ZM: dx = -1; dz = -1; lx = 1; lz = -1; break;
            case XP_ZM: dx = 1; dz = -1; lx = -1; lz = -1; break;
            case XM_ZP: dx = -1; dz = 1; lx = 1; lz = 1; break;
            default: return null;
        }
        return new BlockPos(base.getX() + dx * forward + lx * lateral, y, base.getZ() + dz * forward + lz * lateral);
    }
}
