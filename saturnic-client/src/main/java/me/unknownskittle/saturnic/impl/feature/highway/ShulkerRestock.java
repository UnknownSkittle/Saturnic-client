package me.unknownskittle.saturnic.impl.feature.highway;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.InteractionUtils;
import me.unknownskittle.saturnic.api.util.container.ShulkerInfo;
import me.unknownskittle.saturnic.impl.feature.highway.kit.KitDefinition;
import me.unknownskittle.saturnic.impl.feature.highway.kit.KitItem;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

/**
 * Smart shulker restocker / kit builder.
 * Conservative: never drop/move on guess; waits for server-confirmed screen/block/inventory changes.
 */
@RegisterFeature
public class ShulkerRestock extends Feature {

    public enum Mode { RESTOCK, BUILD_KIT }
    public enum TargetItem { OBSIDIAN, NETHERRACK }

    private enum State { IDLE, NEED_RESTOCK, PLACE, WAIT_OPEN, TRANSFER, CLOSE_SCREEN, BREAK, WAIT_PICKUP, DONE, ERROR }

    public final EnumSetting<Mode> mode = addSetting(new EnumSetting<>("Mode", Mode.RESTOCK));
    public final EnumSetting<TargetItem> targetItem = addSetting(new EnumSetting<>("TargetItem", TargetItem.OBSIDIAN));
    public final BoolSetting useKit = addSetting(new BoolSetting("UseKit", true));
    public final BoolSetting saveKitNow = addSetting(new BoolSetting("SaveKitNow", false));
    public final BoolSetting showMissingBeforeStart = addSetting(new BoolSetting("ShowMissing", true));
    public final IntSetting minCountBeforeRestock = addSetting(new IntSetting("MinCount", 64, 0, 2304));
    public final IntSetting actionDelayTicks = addSetting(new IntSetting("ActionDelay", 4, 1, 40));
    public final IntSetting confirmTimeoutTicks = addSetting(new IntSetting("ConfirmTimeout", 60, 10, 200));
    public final IntSetting maxRetries = addSetting(new IntSetting("MaxRetries", 2, 0, 10));
    public final DoubleSetting placeRange = addSetting(new DoubleSetting("PlaceRange", 4.5, 2.0, 6.0));

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private State state = State.IDLE;
    private BlockPos placedPos = null;
    private int timeoutTicks = 0;
    private int delayTicks = 0;
    private int retries = 0;
    private int actionsDone = 0;
    private String lastError = "";
    private KitDefinition activeKit = null;
    private boolean reportedMissing = false;

    // confirmation snapshots
    private int lastInvCount = -1;
    private boolean sawOpenScreen = false;
    private boolean breakRequested = false;
    private boolean awaitingConfirm = false;
    private int confirmObservedTotal = -1;
    private int confirmTicksLeft = 0;
    private List<KitItem> missingBeforeActionSnapshot = new ArrayList<>();

    public ShulkerRestock() {
        super("ShulkerRestock", "Smart shulker restocker / kit builder (kit-aware, confirmation-based).", FeatureCategory.of("Highway"));
        targetItem.setShowCondition(() -> !useKit.get());
        minCountBeforeRestock.setShowCondition(() -> !useKit.get());
    }

    @Override
    protected void onEnable() {
        reset();
        loadKit();
        this.addDisplayInfo("kit " + (activeKit == null ? "none" : activeKit.name));
    }

    @Override
    protected void onDisable() {
        releaseControl();
        // close screen if we opened? don't force-close blindly except releasing control; player may be in screen
        if (MC.player != null && MC.screen instanceof ShulkerBoxScreen) {
            MC.player.closeContainer();
        }
        reset();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) { releaseControl(); return; }

        if (saveKitNow.get()) {
            saveKitNow.set(false);
            saveCurrentInventoryAsKit("default");
            loadKit();
            CHAT_SERVICE.sendRaw("§a[ShulkerRestock] Saved current inventory as kit 'default'.");
        }

        HighwayService hwy = HighwayService.get();
        if (hwy == null || !hwy.isEnabled()) { this.clearDisplayInfo(); this.addDisplayInfo("No HighwayService"); return; }

        if (mode.get() == Mode.BUILD_KIT) {
            tickBuildKit(hwy);
        } else {
            tickRestock(hwy);
        }
    }

    private void tickRestock(HighwayService hwy) {
        List<KitItem> needs = getNeeds();
        if (needs.isEmpty() && state == State.IDLE) {
            this.clearDisplayInfo();
            this.addDisplayInfo("OK");
            releaseControl();
            reportedMissing = false;
            return;
        }

        if (state == State.IDLE || state == State.DONE) {
            if (needs.isEmpty()) return;
            if (showMissingBeforeStart.get() && !reportedMissing) {
                reportMissing(needs, "Restock missing");
                reportedMissing = true;
            }
            if (!hwy.claimControl(HighwayService.ControlType.INVENTORY, getName(), 80)) {
                this.clearDisplayInfo(); this.addDisplayInfo("Waiting inventory"); return;
            }
            // pick best shulker
            int bestSlot = findBestShulkerSlot(needs);
            if (bestSlot == -1) {
                fail("No useful shulker found for kit/target.");
                return;
            }
            // place near
            placedPos = findPlacePos();
            if (placedPos == null) { fail("No place position."); return; }
            // switch to shulker
            if (!switchToHotbarSlot(bestSlot)) { fail("Cannot select shulker hotbar slot."); return; }
            state = State.PLACE;
            timeoutTicks = confirmTimeoutTicks.get();
            delayTicks = 0;
            sawOpenScreen = false;
            breakRequested = false;
        }

        this.clearDisplayInfo();
        this.addDisplayInfo(state.name());
        if (!lastError.isEmpty()) this.addDisplayInfo(lastError);

        if (delayTicks > 0) { delayTicks--; return; }
        if (timeoutTicks > 0) timeoutTicks--; else if (state != State.IDLE && state != State.DONE && state != State.ERROR) { retryOrFail("Timeout in " + state); return; }

        switch (state) {
            case PLACE -> {
                if (placedPos == null) { retryOrFail("No placedPos"); return; }
                if (!isReplaceable(placedPos)) { placedPos = findPlacePos(); if (placedPos == null) { retryOrFail("No place pos"); return; } }
                // place the currently held shulker (selected hotbar slot)
                ItemStack held = MC.player.getMainHandItem();
                if (held.isEmpty() || !(held.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof ShulkerBoxBlock)) {
                    retryOrFail("Not holding shulker");
                    return;
                }
                boolean ok = InteractionUtils.placeBlock(placedPos, held.getItem(), false, placeRange.get(), true, false, true, true, getName(), false);
                if (!ok) {
                    // may already be placed or failed; attempt open anyway
                }
                state = State.WAIT_OPEN;
                timeoutTicks = confirmTimeoutTicks.get();
                delayTicks = actionDelayTicks.get();
            }
            case WAIT_OPEN -> {
                // open by interacting with placed block
                if (MC.screen instanceof ShulkerBoxScreen) {
                    sawOpenScreen = true;
                    state = State.TRANSFER;
                    timeoutTicks = confirmTimeoutTicks.get();
                    delayTicks = actionDelayTicks.get();
                    return;
                }
                // try to open
                if (placedPos != null) {
                    tryOpenPlaced(placedPos);
                    delayTicks = actionDelayTicks.get();
                }
            }
            case TRANSFER -> {
                if (!(MC.screen instanceof ShulkerBoxScreen screen)) {
                    retryOrFail("Shulker screen not open");
                    return;
                }
                List<KitItem> missing = getNeeds();
                if (missing.isEmpty()) {
                    state = State.CLOSE_SCREEN;
                    delayTicks = actionDelayTicks.get();
                    timeoutTicks = confirmTimeoutTicks.get();
                    awaitingConfirm = false;
                    return;
                }
                if (awaitingConfirm) {
                    int now = totalCountForNeeds(missing);
                    if (now != confirmObservedTotal) {
                        awaitingConfirm = false; // server confirmed inventory changed
                        delayTicks = actionDelayTicks.get();
                        timeoutTicks = confirmTimeoutTicks.get();
                    } else {
                        confirmTicksLeft--;
                        if (confirmTicksLeft <= 0) {
                            awaitingConfirm = false;
                            retryOrFail("No server confirmation after item move");
                        }
                    }
                    return;
                }
                int before = totalCountForNeeds(missing);
                int moved = tryMoveOneMissingFromShulker(screen, missing);
                if (moved == 0) {
                    state = State.CLOSE_SCREEN;
                    delayTicks = actionDelayTicks.get();
                    timeoutTicks = confirmTimeoutTicks.get();
                } else {
                    actionsDone++;
                    awaitingConfirm = true;
                    confirmObservedTotal = before;
                    confirmTicksLeft = confirmTimeoutTicks.get();
                    delayTicks = 0;
                    timeoutTicks = confirmTimeoutTicks.get();
                }
            }
            case CLOSE_SCREEN -> {
                if (MC.screen instanceof ShulkerBoxScreen) {
                    MC.player.closeContainer();
                    delayTicks = actionDelayTicks.get();
                    timeoutTicks = confirmTimeoutTicks.get();
                    return;
                }
                state = State.BREAK;
                timeoutTicks = confirmTimeoutTicks.get();
                delayTicks = actionDelayTicks.get();
            }
            case BREAK -> {
                if (placedPos == null) { state = State.DONE; releaseControl(); return; }
                BlockState st = MC.level.getBlockState(placedPos);
                if (st.isAir()) {
                    state = State.WAIT_PICKUP;
                    timeoutTicks = confirmTimeoutTicks.get();
                    delayTicks = actionDelayTicks.get();
                    return;
                }
                if (!(st.getBlock() instanceof ShulkerBoxBlock)) {
                    // mismatch / wrong block
                    fail("Placed block is not shulker at " + placedPos.toShortString());
                    return;
                }
                // break (server-confirmed by block becoming air)
                MC.gameMode.startDestroyBlock(placedPos, Direction.UP);
                MC.gameMode.continueDestroyBlock(placedPos, Direction.UP);
                breakRequested = true;
                delayTicks = actionDelayTicks.get();
                timeoutTicks = confirmTimeoutTicks.get();
            }
            case WAIT_PICKUP -> {
                // confirm pickup: any shulker item exists in inventory (best-effort conservative)
                if (hasAnyShulkerInInventory() || placedPos == null) {
                    state = State.IDLE;
                    releaseControl();
                    reportedMissing = false;
                    retries = 0;
                    placedPos = null;
                    return;
                }
                // also accept if block is air for long enough? keep waiting until timeout
            }
            case ERROR -> {
                releaseControl();
            }
            default -> {}
        }
    }

    private void tickBuildKit(HighwayService hwy) {
        KitDefinition kit = activeKit;
        if (kit == null || kit.items.isEmpty()) {
            this.clearDisplayInfo();
            this.addDisplayInfo("No kit");
            return;
        }
        if (!(MC.screen instanceof ShulkerBoxScreen screen)) {
            this.clearDisplayInfo();
            this.addDisplayInfo("Open shulker to build");
            // show missing preview once
            if (showMissingBeforeStart.get() && !reportedMissing) {
                reportMissingForShulkerBuild(kit, null);
                reportedMissing = true;
            }
            return;
        }

        if (!hwy.claimControl(HighwayService.ControlType.INVENTORY, getName(), 80)) {
            this.clearDisplayInfo(); this.addDisplayInfo("Waiting inventory"); return;
        }

        if (showMissingBeforeStart.get() && !reportedMissing) {
            reportMissingForShulkerBuild(kit, screen);
            reportedMissing = true;
        }

        if (delayTicks > 0) { delayTicks--; this.clearDisplayInfo(); this.addDisplayInfo("BUILD wait"); return; }
        if (timeoutTicks > 0) timeoutTicks--; else { /* no hard timeout while player has screen open */ timeoutTicks = confirmTimeoutTicks.get(); }

        List<KitItem> missing = getMissingForShulker(kit, screen);
        this.clearDisplayInfo();
        this.addDisplayInfo("BUILD missing " + missing.size());
        if (missing.isEmpty()) {
            CHAT_SERVICE.sendRaw("§a[ShulkerRestock] Kit build complete.");
            releaseControl();
            awaitingConfirm = false;
            return;
        }

        if (awaitingConfirm) {
            int now = totalCountInContainerForNeeds(screen, missingBeforeActionSnapshot);
            // confirm by observing container count increased (moved into shulker)
            if (now != confirmObservedTotal) {
                awaitingConfirm = false;
                delayTicks = actionDelayTicks.get();
            } else {
                confirmTicksLeft--;
                if (confirmTicksLeft <= 0) {
                    awaitingConfirm = false;
                    fail("No server confirmation after kit-build move");
                }
            }
            return;
        }

        missingBeforeActionSnapshot = missing;
        int before = totalCountInContainerForNeeds(screen, missing);
        int moved = tryMoveOneItemIntoShulker(screen, missing);
        if (moved == 0) {
            reportMissingForShulkerBuild(kit, screen);
            fail("Cannot satisfy kit from inventory (missing or no safe move).");
            return;
        }
        awaitingConfirm = true;
        confirmObservedTotal = before;
        confirmTicksLeft = confirmTimeoutTicks.get();
        delayTicks = 0;
    }

    // ----------------- kit / needs -----------------

    private List<KitItem> getNeeds() {
        if (useKit.get() && activeKit != null && !activeKit.items.isEmpty()) {
            List<KitItem> missing = new ArrayList<>();
            for (KitItem ki : activeKit.items) {
                int have = countItemInInventory(ki);
                int need = Math.max(0, ki.count - have);
                if (need > 0) missing.add(new KitItem(ki.itemId, need, ki.enchantments, ki.preferredSlot));
            }
            return missing;
        }
        // legacy fallback
        Item want = targetItem.get() == TargetItem.OBSIDIAN ? Items.OBSIDIAN : Items.NETHERRACK;
        int have = countPlainItemInInventory(want);
        int need = Math.max(0, minCountBeforeRestock.get() - have);
        List<KitItem> out = new ArrayList<>();
        if (need > 0) out.add(new KitItem(BuiltInRegistries.ITEM.getKey(want).toString(), need, null, -1));
        return out;
    }

    private int countPlainItemInInventory(Item item) {
        int total = 0;
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack s = MC.player.getInventory().getItem(i);
            if (!s.isEmpty() && s.is(item)) total += s.getCount();
        }
        return total;
    }

    private int totalCountForNeeds(List<KitItem> needs) {
        int total = 0;
        for (KitItem n : needs) {
            Item item = resolveItem(n.itemId);
            if (item == null || item == Items.AIR) continue;
            total += countItemInInventory(new KitItem(n.itemId, Integer.MAX_VALUE, n.enchantments, -1));
        }
        return total;
    }

    private int countItemInInventory(KitItem ki) {
        Item item = resolveItem(ki.itemId);
        if (item == null || item == Items.AIR) return 0;
        int total = 0;
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack s = MC.player.getInventory().getItem(i);
            if (matchesKitItem(s, ki, item)) total += s.getCount();
        }
        return total;
    }

    private boolean matchesKitItem(ItemStack stack, KitItem ki, Item resolved) {
        if (stack == null || stack.isEmpty()) return false;
        if (resolved != null && !stack.is(resolved)) return false;
        // Optional enchantments: if specified, require all present at >= level
        if (ki.enchantments != null && !ki.enchantments.isEmpty()) {
            var enchants = stack.getEnchantments();
            for (Map.Entry<String, Integer> e : ki.enchantments.entrySet()) {
                if (e.getKey() == null) continue;
                int found = getEnchantLevel(stack, e.getKey());
                if (found < (e.getValue() == null ? 1 : e.getValue())) return false;
            }
            // also require that stack has enchantments component? fine
            if (enchants == null) return false;
        }
        return true;
    }

    private int getEnchantLevel(ItemStack stack, String enchantId) {
        try {
            var enchants = stack.getEnchantments();
            if (enchants == null) return 0;
            for (var entry : enchants.entrySet()) {
                var key = entry.getKey();
                if (key == null) continue;
                var k = key.unwrapKey();
                if (k.isPresent()) {
                    String id = k.get().identifier().toString();
                    if (id.equals(enchantId) || id.equals("minecraft:" + enchantId)) {
                        return entry.getIntValue();
                    }
                }
            }
        } catch (Exception ignored) {}
        return 0;
    }

    private Item resolveItem(String id) {
        if (id == null) return Items.AIR;
        Identifier rl = Identifier.tryParse(id.contains(":") ? id : "minecraft:" + id);
        if (rl == null) return Items.AIR;
        return BuiltInRegistries.ITEM.getValue(rl);
    }

    private void reportMissing(List<KitItem> missing, String prefix) {
        StringBuilder sb = new StringBuilder();
        for (KitItem m : missing) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(m.itemId).append(" x").append(m.count);
            if (sb.length() > 120) { sb.append(" ..."); break; }
        }
        CHAT_SERVICE.sendRaw("§7[ShulkerRestock] " + prefix + ": " + sb);
    }

    // ----------------- shulker selection / transfer -----------------

    private int findBestShulkerSlot(List<KitItem> needs) {
        int bestSlot = -1;
        int bestScore = 0;
        // Prefer hotbar only (safe, no guessed swaps).
        for (int i = 0; i < 9; i++) {
            ItemStack s = MC.player.getInventory().getItem(i);
            if (!(s.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof ShulkerBoxBlock)) continue;
            ShulkerInfo info = ShulkerInfo.create(s, i, false);
            if (info == null) continue;
            int score = scoreShulker(info, needs);
            if (score > bestScore) { bestScore = score; bestSlot = i; }
        }
        return bestSlot;
    }

    private int scoreShulker(ShulkerInfo info, List<KitItem> needs) {
        int score = 0;
        for (ItemStack st : info.stacks()) {
            if (st == null || st.isEmpty()) continue;
            for (KitItem need : needs) {
                Item item = resolveItem(need.itemId);
                if (item == null || item == Items.AIR) continue;
                if (matchesKitItem(st, need, item)) {
                    score += Math.min(st.getCount(), need.count);
                }
            }
        }
        return score;
    }

    private int tryMoveOneMissingFromShulker(ShulkerBoxScreen screen, List<KitItem> missing) {
        // shulker container slots are 0..26 for contents
        var handler = screen.getMenu();
        for (Slot slot : handler.slots) {
            if (slot == null) continue;
            if (slot.container == MC.player.getInventory()) continue; // only shulker container
            ItemStack st = slot.getItem();
            if (st.isEmpty()) continue;
            for (KitItem need : missing) {
                Item item = resolveItem(need.itemId);
                if (item == null) continue;
                if (matchesKitItem(st, need, item)) {
                    // quick move to player inventory
                    int before = countItemInInventory(need);
                    MC.gameMode.handleInventoryMouseClick(handler.containerId, slot.index, 0, ClickType.QUICK_MOVE, MC.player);
                    // we can't see immediate confirmed change in same tick usually; caller waits delay/next tick
                    return st.getCount();
                }
            }
        }
        return 0;
    }

    private void reportMissingForShulkerBuild(KitDefinition kit, ShulkerBoxScreen screen) {
        List<KitItem> missing = screen == null ? kit.items : getMissingForShulker(kit, screen);
        reportMissing(missing, "Kit build missing (before start/progress)");
    }

    private List<KitItem> getMissingForShulker(KitDefinition kit, ShulkerBoxScreen screen) {
        List<KitItem> missing = new ArrayList<>();
        for (KitItem ki : kit.items) {
            int have = countItemInContainer(screen, ki);
            int need = Math.max(0, ki.count - have);
            if (need > 0) missing.add(new KitItem(ki.itemId, need, ki.enchantments, ki.preferredSlot));
        }
        return missing;
    }

    private int totalCountInContainerForNeeds(ShulkerBoxScreen screen, List<KitItem> needs) {
        int total = 0;
        for (KitItem n : needs) {
            total += countItemInContainer(screen, new KitItem(n.itemId, Integer.MAX_VALUE, n.enchantments, -1));
        }
        return total;
    }

    private int countItemInContainer(ShulkerBoxScreen screen, KitItem ki) {
        Item item = resolveItem(ki.itemId);
        if (item == null || item == Items.AIR) return 0;
        int total = 0;
        for (Slot slot : screen.getMenu().slots) {
            if (slot == null) continue;
            if (slot.container == MC.player.getInventory()) continue;
            ItemStack st = slot.getItem();
            if (matchesKitItem(st, ki, item)) total += st.getCount();
        }
        return total;
    }

    private int tryMoveOneItemIntoShulker(ShulkerBoxScreen screen, List<KitItem> missing) {
        var handler = screen.getMenu();
        // move from player inventory slots into shulker
        for (Slot slot : handler.slots) {
            if (slot == null) continue;
            if (slot.container != MC.player.getInventory()) continue; // source must be player inv
            ItemStack st = slot.getItem();
            if (st.isEmpty()) continue;
            for (KitItem need : missing) {
                Item item = resolveItem(need.itemId);
                if (item == null) continue;
                if (matchesKitItem(st, need, item)) {
                    MC.gameMode.handleInventoryMouseClick(handler.containerId, slot.index, 0, ClickType.QUICK_MOVE, MC.player);
                    return st.getCount();
                }
            }
        }
        return 0;
    }

    private void tryOpenPlaced(BlockPos pos) {
        if (pos == null || MC.gameMode == null || MC.player == null) return;
        try {
            var hit = new net.minecraft.world.phys.BlockHitResult(
                    net.minecraft.world.phys.Vec3.atCenterOf(pos),
                    Direction.UP,
                    pos,
                    false
            );
            MC.gameMode.useItemOn(MC.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            MC.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        } catch (Exception ignored) {
        }
    }

    // ----------------- placement / control / state -----------------

    private boolean switchToHotbarSlot(int invSlot) {
        // Safe: only hotbar selection (no guessed inventory moves).
        if (invSlot >= 0 && invSlot <= 8) {
            INVENTORY_SERVICE.getSwapHandler().attemptSwitch(invSlot, false);
            return true;
        }
        // Main-inventory shulker: refuse to guess-move. User can place it in hotbar.
        lastError = "Shulker must be in hotbar";
        return false;
    }

    private BlockPos findPlacePos() {
        if (MC.player == null || MC.level == null) return null;
        BlockPos base = MC.player.blockPosition();
        BlockPos[] candidates = new BlockPos[] {
                base.relative(MC.player.getDirection(), 1),
                base.relative(MC.player.getDirection().getClockWise(), 1),
                base.relative(MC.player.getDirection().getCounterClockWise(), 1),
                base.above(),
                base.relative(MC.player.getDirection(), 1).above()
        };
        for (BlockPos p : candidates) {
            if (MC.player.position().distanceTo(p.getCenter()) > placeRange.get()) continue;
            if (!isReplaceable(p)) continue;
            BlockPos below = p.below();
            if (MC.level.getBlockState(below).isAir()) continue;
            return p;
        }
        return null;
    }

    private boolean isReplaceable(BlockPos pos) {
        BlockState st = MC.level.getBlockState(pos);
        return st.isAir() || st.canBeReplaced();
    }

    private boolean hasAnyShulkerInInventory() {
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack s = MC.player.getInventory().getItem(i);
            if (!s.isEmpty() && s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock) return true;
        }
        return false;
    }

    private void retryOrFail(String reason) {
        if (retries < maxRetries.get()) {
            retries++;
            lastError = reason + " (retry " + retries + "/" + maxRetries.get() + ")";
            // reset to attempt again
            state = State.IDLE;
            placedPos = null;
            sawOpenScreen = false;
            breakRequested = false;
            delayTicks = actionDelayTicks.get();
            timeoutTicks = confirmTimeoutTicks.get();
            // close screen if stuck
            if (MC.player != null && MC.screen instanceof ShulkerBoxScreen) MC.player.closeContainer();
            return;
        }
        fail(reason);
    }

    private void fail(String reason) {
        lastError = reason;
        state = State.ERROR;
        CHAT_SERVICE.sendRaw("§c[ShulkerRestock] Stopped: " + reason);
        releaseControl();
    }

    private void reset() {
        state = State.IDLE;
        placedPos = null;
        timeoutTicks = 0;
        delayTicks = 0;
        retries = 0;
        actionsDone = 0;
        lastError = "";
        reportedMissing = false;
        lastInvCount = -1;
        sawOpenScreen = false;
        breakRequested = false;
        awaitingConfirm = false;
        confirmObservedTotal = -1;
        confirmTicksLeft = 0;
        missingBeforeActionSnapshot = new ArrayList<>();
    }

    private void releaseControl() {
        HighwayService hwy = HighwayService.get();
        if (hwy != null) hwy.releaseControl(HighwayService.ControlType.INVENTORY, getName());
    }

    // ----------------- kit persistence -----------------

    private void saveCurrentInventoryAsKit(String name) {
        KitDefinition kit = new KitDefinition();
        kit.name = name;
        Map<String, KitItem> merged = new HashMap<>();
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack s = MC.player.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            if (s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock) continue;
            String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
            Map<String, Integer> ench = readEnchants(s);
            String key = id + "|" + ench.toString();
            KitItem existing = merged.get(key);
            if (existing == null) {
                KitItem ki = new KitItem(id, s.getCount(), ench, i < 9 ? i : -1);
                merged.put(key, ki);
            } else {
                existing.count += s.getCount();
                if (existing.preferredSlot == -1 && i < 9) existing.preferredSlot = i;
            }
        }
        kit.items.addAll(merged.values());
        try {
            Files.createDirectories(kitDir());
            Files.writeString(kitDir().resolve(safeName(name) + ".json"), gson.toJson(kit), StandardCharsets.UTF_8);
        } catch (Exception e) {
            CHAT_SERVICE.sendRaw("§c[ShulkerRestock] Failed to save kit: " + e.getMessage());
        }
    }

    private Map<String, Integer> readEnchants(ItemStack stack) {
        Map<String, Integer> out = new HashMap<>();
        try {
            var enchants = stack.getEnchantments();
            if (enchants == null) return out;
            for (var entry : enchants.entrySet()) {
                var k = entry.getKey();
                if (k == null) continue;
                var uk = k.unwrapKey();
                if (uk.isPresent()) out.put(uk.get().identifier().toString(), entry.getIntValue());
            }
        } catch (Exception ignored) {}
        return out;
    }

    private void loadKit() {
        try {
            Path dir = kitDir();
            if (!Files.exists(dir)) { activeKit = null; return; }
            Path def = dir.resolve("default.json");
            Path file = Files.exists(def) ? def : null;
            if (file == null) {
                try (var stream = Files.list(dir)) {
                    file = stream.filter(p -> p.getFileName().toString().endsWith(".json")).findFirst().orElse(null);
                }
            }
            if (file == null) { activeKit = null; return; }
            activeKit = gson.fromJson(Files.readString(file, StandardCharsets.UTF_8), KitDefinition.class);
        } catch (Exception e) {
            activeKit = null;
        }
    }

    private Path kitDir() {
        return CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("kits");
    }

    private static String safeName(String s) {
        return s == null ? "default" : s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
