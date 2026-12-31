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
import me.unknownskittle.saturnic.api.util.EnchantmentUtils;
import me.unknownskittle.saturnic.api.util.InteractionUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.util.entity.PlayerUtils.isBroken;

@RegisterFeature
public class HighwayDigger extends Feature {

    private enum State {
        SCANNING,
        MINING,
        PAUSED
    }

    public final IntSetting forwardDistance = addSetting(new IntSetting("Forward", 3, 1, 6));
    public final IntSetting maxActionsPerTick = addSetting(new IntSetting("MaxActions", 1, 1, 4));
    public final IntSetting scanPerTick = addSetting(new IntSetting("ScanPerTick", 24, 4, 128));
    public final DoubleSetting range = addSetting(new DoubleSetting("Range", 5.0, 1.0, 6.0));
    public final BoolSetting rotate = addSetting(new BoolSetting("Rotate", true));
    public final BoolSetting swing = addSetting(new BoolSetting("Swing", true));
    public final BoolSetting grim = addSetting(new BoolSetting("Grim", false));
    public final BoolSetting strictDirection = addSetting(new BoolSetting("StrictDirection", false));
    public final IntSetting minToolDurability = addSetting(new IntSetting("MinToolDurability", 5, 0, 100));
    public final BoolSetting autoTool = addSetting(new BoolSetting("AutoTool", true));
    public final BoolSetting pauseIfNoTool = addSetting(new BoolSetting("PauseIfNoTool", false));

    private State state = State.SCANNING;
    private final List<BlockPos> targets = new ArrayList<>();
    private int scanCursor = 0;

    public HighwayDigger() {
        super("HighwayDigger", "Clears blocks in the highway profile ahead (limited actions per tick).", FeatureCategory.of("Highway"), "highwaydigger", "hwydigger");
    }

    @Override
    protected void onEnable() {
        state = State.SCANNING;
        targets.clear();
        scanCursor = 0;
    }

    @Override
    protected void onDisable() {
        targets.clear();
        state = State.SCANNING;
        scanCursor = 0;
        // No keys/rotation owned directly; InteractionUtils/rotation requests are transient.
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;
        if (MC.player.gameMode() != GameType.SURVIVAL && MC.player.gameMode() != GameType.CREATIVE) return;

        HighwayService hwy = HighwayService.get();
        if (hwy == null || !hwy.isEnabled()) {
            this.clearDisplayInfo();
            this.addDisplayInfo("NO SERVICE");
            state = State.PAUSED;
            return;
        }

        HighwayService.HighwayProfile profile = hwy.getProfile();
        collectTargets(hwy, profile);

        this.clearDisplayInfo();
        this.addDisplayInfo(state.name());
        this.addDisplayInfo("targets " + targets.size());

        if (targets.isEmpty()) {
            state = State.SCANNING;
            return;
        }

        state = State.MINING;

        BlockPos best = targets.stream()
                .filter(p -> MC.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) <= range.get() * range.get())
                .min(Comparator.comparingDouble(p -> MC.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)))
                .orElse(null);

        if (best == null) return;

        if (autoTool.get()) {
            if (!selectBestTool(best)) {
                if (pauseIfNoTool.get()) {
                    state = State.PAUSED;
                    this.addDisplayInfo("NO TOOL");
                    return;
                }
            }
        }

        int actions = 0;
        for (BlockPos pos : targets) {
            if (actions >= maxActionsPerTick.get()) break;
            if (MC.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > range.get() * range.get()) continue;
            if (!isBreakable(pos)) continue;
            InteractionUtils.breakBlock(pos, range.get(), rotate.get(), swing.get(), grim.get(), strictDirection.get(), this.getName());
            actions++;
            // InteractionUtils/SpeedMine handles one target at a time in practice; one action is safest.
            if (actions >= 1) break;
        }
    }

    private void collectTargets(HighwayService hwy, HighwayService.HighwayProfile profile) {
        targets.clear();
        BlockPos playerPos = MC.player.blockPosition();
        int fwd = forwardDistance.get();
        int width = Math.max(1, profile.width);
        int height = Math.max(2, profile.height);
        int floorY = profile.floorY;
        int half = width / 2;

        int scanned = 0;
        int maxScan = scanPerTick.get();

        // Scan forward slices; simple deterministic order.
        for (int d = 1; d <= fwd && scanned < maxScan; d++) {
            for (int w = -half; w <= half && scanned < maxScan; w++) {
                for (int y = 1; y <= height && scanned < maxScan; y++) { // y=1 is one above floor
                    scanned++;
                    BlockPos p = mapOffset(hwy.getActiveAxis(), playerPos, d, w, floorY + y);
                    if (p == null) continue;
                    if (isBreakable(p)) {
                        targets.add(p);
                    }
                }
            }
        }
    }

    private BlockPos mapOffset(HighwayService.AxisMode axis, BlockPos base, int forward, int lateral, int y) {
        int dx = 0, dz = 0, lx = 0, lz = 0;
        switch (axis) {
            case XP: dx = 1; lz = 1; break;      // right = +Z
            case XM: dx = -1; lz = -1; break;    // right = -Z
            case ZP: dz = 1; lx = -1; break;     // right = -X
            case ZM: dz = -1; lx = 1; break;     // right = +X
            case XP_ZP: dx = 1; dz = 1; lx = -1; lz = 1; break;
            case XM_ZM: dx = -1; dz = -1; lx = 1; lz = -1; break;
            case XP_ZM: dx = 1; dz = -1; lx = -1; lz = -1; break;
            case XM_ZP: dx = -1; dz = 1; lx = 1; lz = 1; break;
            default: return null;
        }
        return new BlockPos(base.getX() + dx * forward + lx * lateral, y, base.getZ() + dz * forward + lz * lateral);
    }

    private boolean isBreakable(BlockPos pos) {
        BlockState state = MC.level.getBlockState(pos);
        if (state.isAir()) return false;
        if (state.getBlock() == Blocks.BEDROCK) return false;
        if (!state.getFluidState().isEmpty()) return false; // liquids handled by LiquidPlugger
        return state.getDestroySpeed(MC.level, pos) >= 0;
    }

    private boolean selectBestTool(BlockPos pos) {
        BlockState targetState = MC.level.getBlockState(pos);
        int bestSlot = -1;
        float bestSpeed = 1.0f;

        // Prefer silk/fortune not relevant here; just best speed with durability guard.
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = MC.player.getInventory().getItem(slot);
            if (stack.isEmpty()) continue;
            if (isBroken(stack, minToolDurability.get())) continue;

            float totalSpeed = 1.0f;
            if (stack.isCorrectToolForDrops(targetState)) {
                float efficiencyLevel = EnchantmentUtils.getEnchantmentLevel(stack, Enchantments.EFFICIENCY);
                float miningSpeed = stack.getDestroySpeed(targetState);
                totalSpeed = miningSpeed * (1 + efficiencyLevel * 0.2f);
            }
            if (totalSpeed > bestSpeed) {
                bestSpeed = totalSpeed;
                bestSlot = slot;
            }
        }

        if (bestSlot != -1) {
            INVENTORY_SERVICE.getSwapHandler().attemptSwitch(bestSlot, false);
            return true;
        }
        return false;
    }
}
