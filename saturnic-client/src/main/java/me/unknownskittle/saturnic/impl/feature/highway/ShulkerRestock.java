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
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class ShulkerRestock extends Feature {

    private enum State {
        IDLE,
        PLACING,
        WAIT_OPEN,
        WITHDRAWING,
        CLOSING,
        BREAKING,
        WAIT_PICKUP,
        COOLDOWN,
        FAILED
    }

    public final IntSetting minBlocks = addSetting(new IntSetting("MinBlocks", 32, 0, 2304));
    public final IntSetting targetBlocks = addSetting(new IntSetting("TargetBlocks", 128, 1, 2304));
    public final IntSetting actionDelay = addSetting(new IntSetting("ActionDelay", 2, 0, 20));
    public final IntSetting timeoutTicks = addSetting(new IntSetting("TimeoutTicks", 100, 20, 600));
    public final DoubleSetting range = addSetting(new DoubleSetting("Range", 4.5, 1.0, 6.0));
    public final BoolSetting autoPlace = addSetting(new BoolSetting("AutoPlace", true));
    public final BoolSetting autoBreak = addSetting(new BoolSetting("AutoBreak", true));
    public final BoolSetting pickObsidian = addSetting(new BoolSetting("PickObsidian", true));
    public final BoolSetting pickNetherrack = addSetting(new BoolSetting("PickNetherrack", true));

    private State state = State.IDLE;
    private int waitTicks = 0;
    private int stateTicks = 0;
    private BlockPos placedPos = null;
    private int retries = 0;

    public ShulkerRestock() {
        super("ShulkerRestock", "Restocks building blocks from shulker boxes (place/open/withdraw/break) with timeouts.", FeatureCategory.of("Highway"), "shulkerrestock", "hwyrestock");
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        // Close screen handling is left to player/server; release any local state.
        reset();
    }

    private void reset() {
        state = State.IDLE;
        waitTicks = 0;
        stateTicks = 0;
        placedPos = null;
        retries = 0;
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
        this.addDisplayInfo("blocks " + countMaterials());

        // If a shulker screen is already open, withdraw.
        if (MC.screen instanceof ShulkerBoxScreen) {
            state = State.WITHDRAWING;
            handleWithdraw();
            return;
        }

        switch (state) {
            case IDLE:
                tickIdle();
                break;
            case PLACING:
                tickPlacing();
                break;
            case WAIT_OPEN:
                // wait for screen; timeout handles failure
                break;
            case CLOSING:
                MC.player.closeContainer();
                state = autoBreak.get() && placedPos != null ? State.BREAKING : State.COOLDOWN;
                stateTicks = 0;
                waitTicks = actionDelay.get();
                break;
            case BREAKING:
                tickBreaking();
                break;
            case WAIT_PICKUP:
                // give it a moment then cooldown
                if (stateTicks > 40) {
                    state = State.COOLDOWN;
                    stateTicks = 0;
                }
                break;
            case COOLDOWN:
                if (stateTicks++ > 20) reset();
                break;
            case FAILED:
                if (stateTicks++ > 100) reset(); // auto-recover from failed after delay
                break;
            case WITHDRAWING:
                // handled above
                break;
        }
    }

    private void tickIdle() {
        if (countMaterials() >= minBlocks.get()) return;
        if (!autoPlace.get()) return;

        int shulkerSlot = findShulkerHotbarSlot();
        if (shulkerSlot == -1) {
            this.addDisplayInfo("NO SHULKER");
            return;
        }

        BlockPos placePos = findPlacePos();
        if (placePos == null) {
            this.addDisplayInfo("NO PLACE POS");
            return;
        }

        placedPos = placePos;
        state = State.PLACING;
        stateTicks = 0;
    }

    private void tickPlacing() {
        if (waitTicks > 0) return;
        if (placedPos == null) { fail("no pos"); return; }

        int shulkerSlot = findShulkerHotbarSlot();
        if (shulkerSlot == -1) { fail("no shulker"); return; }

        INVENTORY_SERVICE.getSwapHandler().attemptSwitch(shulkerSlot, false);
        ItemStack held = MC.player.getInventory().getItem(shulkerSlot);
        if (held.isEmpty() || !(held.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof ShulkerBoxBlock)) {
            fail("not shulker");
            return;
        }

        boolean ok = InteractionUtils.placeBlock(placedPos, held.getItem(), false, range.get(), true, false, true, true, this.getName(), false);
        waitTicks = actionDelay.get();
        if (ok) {
            state = State.WAIT_OPEN;
            stateTicks = 0;
            // try to open on next ticks by right-clicking block
            tryOpenPlaced();
        } else {
            // try opening if already placed
            tryOpenPlaced();
        }
    }

    private void tryOpenPlaced() {
        if (placedPos == null || MC.gameMode == null) return;
        // Simple interaction attempt: look/use is handled by vanilla when clicking; use InteractionUtils via place/interact is limited.
        // We attempt a direct useItemOn style through gameMode.
        try {
            var hit = new net.minecraft.world.phys.BlockHitResult(
                    net.minecraft.world.phys.Vec3.atCenterOf(placedPos),
                    Direction.UP,
                    placedPos,
                    false
            );
            MC.gameMode.useItemOn(MC.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            MC.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        } catch (Exception ignored) {
        }
    }

    private void handleWithdraw() {
        if (waitTicks > 0) return;
        var menu = MC.player.containerMenu;
        int containerSlots = menu.slots.size() - 36; // shulker has 27
        if (containerSlots <= 0) return;

        if (countMaterials() >= targetBlocks.get()) {
            state = State.CLOSING;
            stateTicks = 0;
            waitTicks = actionDelay.get();
            return;
        }

        for (int slot = 0; slot < containerSlots; slot++) {
            ItemStack stack = menu.getSlot(slot).getItem();
            if (stack.isEmpty()) continue;
            if (!isWantedMaterial(stack)) continue;
            MC.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, MC.player);
            waitTicks = actionDelay.get();
            return;
        }

        // Nothing more to take
        state = State.CLOSING;
        stateTicks = 0;
        waitTicks = actionDelay.get();
    }

    private void tickBreaking() {
        if (waitTicks > 0) return;
        if (placedPos == null) { state = State.COOLDOWN; stateTicks = 0; return; }
        BlockState s = MC.level.getBlockState(placedPos);
        if (s.isAir()) {
            state = State.WAIT_PICKUP;
            stateTicks = 0;
            return;
        }
        // Select pickaxe best-effort
        selectPickaxe();
        InteractionUtils.breakBlock(placedPos, range.get(), true, true, false, false, this.getName());
        waitTicks = actionDelay.get();
    }

    private void selectPickaxe() {
        int best = -1;
        float bestSpeed = 0f;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.is(Items.NETHERITE_PICKAXE) || stack.is(Items.DIAMOND_PICKAXE) || stack.is(Items.IRON_PICKAXE)) {
                float speed = stack.getDestroySpeed(Blocks.SHULKER_BOX.defaultBlockState());
                if (speed > bestSpeed) { bestSpeed = speed; best = i; }
            }
        }
        if (best != -1) INVENTORY_SERVICE.getSwapHandler().attemptSwitch(best, false);
    }

    private boolean isWantedMaterial(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (pickObsidian.get() && stack.is(Items.OBSIDIAN)) return true;
        if (pickNetherrack.get() && stack.is(Items.NETHERRACK)) return true;
        return false;
    }

    private int countMaterials() {
        int count = 0;
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (isWantedMaterial(stack)) count += stack.getCount();
        }
        return count;
    }

    private int findShulkerHotbarSlot() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock) return i;
        }
        return -1;
    }

    private BlockPos findPlacePos() {
        BlockPos base = MC.player.blockPosition();
        // Try a few safe-ish nearby positions: above/side, not inside player.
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
        retries++;
        this.addDisplayInfo("FAIL:" + reason);
        // no infinite retries: FAILED will auto-reset after delay; tickIdle requires conditions again.
    }
}
