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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class EchestMine extends Feature {

    private enum State {
        IDLE,
        PLACING,
        MINING,
        WAIT_DROPS,
        COOLDOWN,
        FAILED
    }

    public final IntSetting minObsidian = addSetting(new IntSetting("MinObsidian", 8, 0, 576));
    public final IntSetting targetObsidian = addSetting(new IntSetting("TargetObsidian", 32, 1, 576));
    public final IntSetting maxCycles = addSetting(new IntSetting("MaxCycles", 2, 1, 16));
    public final IntSetting actionDelay = addSetting(new IntSetting("ActionDelay", 4, 0, 40));
    public final IntSetting timeoutTicks = addSetting(new IntSetting("TimeoutTicks", 120, 20, 600));
    public final DoubleSetting range = addSetting(new DoubleSetting("Range", 4.5, 1.0, 6.0));
    public final BoolSetting requireNoSilk = addSetting(new BoolSetting("RequireNoSilk", true));

    private State state = State.IDLE;
    private int waitTicks = 0;
    private int stateTicks = 0;
    private int cyclesDone = 0;
    private BlockPos targetPos = null;

    public EchestMine() {
        super("EchestMine", "Places and mines ender chests to get obsidian when stock is low (limited cycles/timeouts).", FeatureCategory.of("Highway"), "echestmine", "hwyobsidian");
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    private void reset() {
        state = State.IDLE;
        waitTicks = 0;
        stateTicks = 0;
        cyclesDone = 0;
        targetPos = null;
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null || MC.gameMode == null) {
            reset();
            return;
        }

        if (waitTicks > 0) waitTicks--;
        if (state != State.IDLE && state != State.COOLDOWN && state != State.FAILED) {
            stateTicks++;
            if (stateTicks > timeoutTicks.get()) {
                fail("timeout");
                return;
            }
        }

        this.clearDisplayInfo();
        this.addDisplayInfo(state.name());
        this.addDisplayInfo("obs " + countObsidian());
        this.addDisplayInfo("cycles " + cyclesDone + "/" + maxCycles.get());

        switch (state) {
            case IDLE:
                tickIdle();
                break;
            case PLACING:
                tickPlacing();
                break;
            case MINING:
                tickMining();
                break;
            case WAIT_DROPS:
                if (stateTicks > 30) {
                    cyclesDone++;
                    if (countObsidian() >= targetObsidian.get() || cyclesDone >= maxCycles.get()) {
                        state = State.COOLDOWN;
                        stateTicks = 0;
                    } else {
                        state = State.IDLE;
                        stateTicks = 0;
                    }
                }
                break;
            case COOLDOWN:
                if (stateTicks++ > 40) reset();
                break;
            case FAILED:
                if (stateTicks++ > 100) reset();
                break;
        }
    }

    private void tickIdle() {
        if (countObsidian() >= minObsidian.get()) return;
        if (cyclesDone >= maxCycles.get()) return;

        int echestSlot = findEchestHotbarSlot();
        if (echestSlot == -1) {
            this.addDisplayInfo("NO ECHEST");
            return;
        }
        BlockPos pos = findPlacePos();
        if (pos == null) {
            this.addDisplayInfo("NO POS");
            return;
        }
        targetPos = pos;
        state = State.PLACING;
        stateTicks = 0;
    }

    private void tickPlacing() {
        if (waitTicks > 0) return;
        if (targetPos == null) { fail("no pos"); return; }

        int echestSlot = findEchestHotbarSlot();
        if (echestSlot == -1) { fail("no echest"); return; }

        INVENTORY_SERVICE.getSwapHandler().attemptSwitch(echestSlot, false);
        ItemStack held = MC.player.getInventory().getItem(echestSlot);
        if (held.isEmpty() || !(held.getItem() instanceof BlockItem bi) || bi.getBlock() != Blocks.ENDER_CHEST) {
            fail("not echest");
            return;
        }

        boolean ok = InteractionUtils.placeBlock(targetPos, held.getItem(), false, range.get(), true, false, true, true, this.getName(), false);
        waitTicks = actionDelay.get();
        if (ok || MC.level.getBlockState(targetPos).is(Blocks.ENDER_CHEST)) {
            state = State.MINING;
            stateTicks = 0;
        }
    }

    private void tickMining() {
        if (waitTicks > 0) return;
        if (targetPos == null) { fail("no pos"); return; }

        BlockState s = MC.level.getBlockState(targetPos);
        if (s.isAir()) {
            state = State.WAIT_DROPS;
            stateTicks = 0;
            return;
        }
        if (!s.is(Blocks.ENDER_CHEST)) {
            // something else there; don't mine unknown block
            fail("wrong block");
            return;
        }

        selectPickaxe();
        InteractionUtils.breakBlock(targetPos, range.get(), true, true, false, false, this.getName());
        waitTicks = actionDelay.get();
    }

    private void selectPickaxe() {
        int best = -1;
        float bestSpeed = 0f;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            if (!(stack.is(Items.NETHERITE_PICKAXE) || stack.is(Items.DIAMOND_PICKAXE) || stack.is(Items.IRON_PICKAXE))) continue;

            // For obsidian drops we do NOT want silk touch (silk gives chest back). 
            boolean hasSilk = me.unknownskittle.saturnic.api.util.EnchantmentUtils.getEnchantmentLevel(stack, net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH) > 0;
            if (requireNoSilk.get() && hasSilk) continue;

            float speed = stack.getDestroySpeed(Blocks.ENDER_CHEST.defaultBlockState());
            if (speed > bestSpeed) { bestSpeed = speed; best = i; }
        }
        // fallback to any pickaxe if no non-silk found
        if (best == -1) {
            for (int i = 0; i < 9; i++) {
                ItemStack stack = MC.player.getInventory().getItem(i);
                if (stack.isEmpty()) continue;
                if (stack.is(Items.NETHERITE_PICKAXE) || stack.is(Items.DIAMOND_PICKAXE) || stack.is(Items.IRON_PICKAXE)) {
                    best = i; break;
                }
            }
        }
        if (best != -1) INVENTORY_SERVICE.getSwapHandler().attemptSwitch(best, false);
    }

    private int countObsidian() {
        int count = 0;
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.OBSIDIAN)) count += stack.getCount();
        }
        return count;
    }

    private int findEchestHotbarSlot() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem bi && bi.getBlock() == Blocks.ENDER_CHEST) return i;
        }
        return -1;
    }

    private BlockPos findPlacePos() {
        BlockPos base = MC.player.blockPosition();
        BlockPos[] candidates = new BlockPos[] {
                base.above(2),
                base.above(2).north(),
                base.above(2).south(),
                base.above(2).east(),
                base.above(2).west(),
                base.relative(MC.player.getDirection(), 1).above()
        };
        for (BlockPos pos : candidates) {
            if (MC.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > range.get() * range.get()) continue;
            BlockState s = MC.level.getBlockState(pos);
            BlockState below = MC.level.getBlockState(pos.below());
            if ((s.isAir() || s.canBeReplaced()) && below.blocksMotion()) return pos;
        }
        return null;
    }

    private void fail(String reason) {
        state = State.FAILED;
        stateTicks = 0;
        this.addDisplayInfo("FAIL:" + reason);
    }
}
