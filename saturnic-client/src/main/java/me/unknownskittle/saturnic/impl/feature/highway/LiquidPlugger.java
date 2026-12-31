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
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class LiquidPlugger extends Feature {

    private enum State {
        IDLE,
        PLUGGING
    }

    public final IntSetting forwardDistance = addSetting(new IntSetting("Forward", 4, 1, 8));
    public final IntSetting scanPerTick = addSetting(new IntSetting("ScanPerTick", 24, 4, 128));
    public final IntSetting maxPlacementsPerTick = addSetting(new IntSetting("MaxPlacements", 1, 1, 4));
    public final DoubleSetting range = addSetting(new DoubleSetting("Range", 4.5, 1.0, 6.0));
    public final BoolSetting rotate = addSetting(new BoolSetting("Rotate", true));
    public final BoolSetting strictDirection = addSetting(new BoolSetting("StrictDirection", false));
    public final BoolSetting swing = addSetting(new BoolSetting("Swing", true));
    public final BoolSetting preferNetherrack = addSetting(new BoolSetting("PreferNetherrack", true));
    public final BoolSetting plugWater = addSetting(new BoolSetting("PlugWater", true));
    public final BoolSetting plugLava = addSetting(new BoolSetting("PlugLava", true));

    private State state = State.IDLE;
    private final List<BlockPos> liquidTargets = new ArrayList<>();

    public LiquidPlugger() {
        super("LiquidPlugger", "Seals lava/water ahead in the highway profile before mining into it.", FeatureCategory.of("Highway"), "liquidplugger", "liquidfillhwy");
    }

    @Override
    protected void onEnable() {
        state = State.IDLE;
        liquidTargets.clear();
    }

    @Override
    protected void onDisable() {
        liquidTargets.clear();
        state = State.IDLE;
        // no held keys/rotations/inventory ownership
    }

    @SubscribeEvent(priority = EventPriority.HIGH) // before digger
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null || MC.gameMode == null) return;

        HighwayService hwy = HighwayService.get();
        if (hwy == null || !hwy.isEnabled()) {
            this.clearDisplayInfo();
            this.addDisplayInfo("NO SERVICE");
            state = State.IDLE;
            return;
        }

        collectTargets(hwy);
        this.clearDisplayInfo();
        this.addDisplayInfo(liquidTargets.isEmpty() ? "IDLE" : "PLUGGING");
        this.addDisplayInfo("targets " + liquidTargets.size());

        if (liquidTargets.isEmpty()) {
            state = State.IDLE;
            return;
        }

        state = State.PLUGGING;
        int slot = findBlockSlot();
        if (slot == -1) {
            this.addDisplayInfo("NO BLOCKS");
            return;
        }

        // Ensure selected block
        INVENTORY_SERVICE.getSwapHandler().attemptSwitch(slot, false);
        ItemStack held = MC.player.getInventory().getItem(slot);
        if (held.isEmpty() || !(held.getItem() instanceof BlockItem)) return;

        int placed = 0;
        for (BlockPos pos : liquidTargets) {
            if (placed >= maxPlacementsPerTick.get()) break;
            if (MC.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > range.get() * range.get()) continue;
            BlockState s = MC.level.getBlockState(pos);
            if (!isTargetLiquid(s)) continue;

            // placeBlock expects a replaceable/air position target; liquids are replaceable in many cases.
            boolean ok = InteractionUtils.placeBlock(pos, held.getItem(), false, range.get(), rotate.get(), strictDirection.get(), true, swing.get(), this.getName(), false);
            if (ok) placed++;
            if (placed >= 1) break; // one per tick to be safe
        }
    }

    private void collectTargets(HighwayService hwy) {
        liquidTargets.clear();
        HighwayService.HighwayProfile profile = hwy.getProfile();
        BlockPos base = MC.player.blockPosition();
        int fwd = forwardDistance.get();
        int width = Math.max(1, profile.width);
        int height = Math.max(2, profile.height);
        int floorY = profile.floorY;
        int half = width / 2;
        int scanned = 0;
        int maxScan = scanPerTick.get();

        for (int d = 0; d <= fwd && scanned < maxScan; d++) {
            for (int w = -half; w <= half && scanned < maxScan; w++) {
                for (int y = 0; y <= height && scanned < maxScan; y++) {
                    scanned++;
                    BlockPos p = mapOffset(hwy.getActiveAxis(), base, d, w, floorY + y);
                    if (p == null) continue;
                    BlockState state = MC.level.getBlockState(p);
                    if (isTargetLiquid(state)) {
                        liquidTargets.add(p.immutable());
                    }
                }
            }
        }

        liquidTargets.sort(Comparator.comparingDouble(p -> MC.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
    }

    private boolean isTargetLiquid(BlockState state) {
        if (state == null) return false;
        if (plugLava.get() && (state.is(Blocks.LAVA) || state.getFluidState().is(Fluids.LAVA) || state.getFluidState().is(Fluids.FLOWING_LAVA))) return true;
        if (plugWater.get() && (state.is(Blocks.WATER) || state.getFluidState().is(Fluids.WATER) || state.getFluidState().is(Fluids.FLOWING_WATER))) return true;
        return false;
    }

    private int findBlockSlot() {
        int netherrack = -1;
        int anySolid = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) continue;
            if (blockItem.getBlock() == Blocks.NETHERRACK && netherrack == -1) netherrack = i;
            // Avoid obviously bad choices
            if (blockItem.getBlock() != Blocks.SAND && blockItem.getBlock() != Blocks.GRAVEL && blockItem.getBlock() != Blocks.TORCH) {
                if (anySolid == -1) anySolid = i;
            }
        }
        if (preferNetherrack.get() && netherrack != -1) return netherrack;
        return anySolid != -1 ? anySolid : netherrack;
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
