package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class ElytraSwap extends Feature {

    private enum State {
        READY,
        COOLDOWN,
        NO_REPLACEMENT
    }

    public final IntSetting minDurability = addSetting(new IntSetting("MinDurability", 25, 1, 432));
    public final IntSetting cooldownTicks = addSetting(new IntSetting("CooldownTicks", 20, 0, 200));
    public final BoolSetting equipIfMissing = addSetting(new BoolSetting("EquipIfMissing", false));
    public final BoolSetting pauseNoReplacement = addSetting(new BoolSetting("PauseNoReplacement", false));

    private State state = State.READY;
    private int cooldown = 0;
    private boolean warnedNoReplacement = false;

    public ElytraSwap() {
        super("ElytraSwap", "Replaces equipped elytra before it breaks.", FeatureCategory.of("Highway"), "elytraswap", "autoswapelytra");
    }

    @Override
    protected void onEnable() {
        state = State.READY;
        cooldown = 0;
        warnedNoReplacement = false;
    }

    @Override
    protected void onDisable() {
        cooldown = 0;
        state = State.READY;
        warnedNoReplacement = false;
    }

    @SubscribeEvent
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null || MC.gameMode == null) return;

        if (cooldown > 0) {
            cooldown--;
            this.clearDisplayInfo();
            this.addDisplayInfo("COOLDOWN " + cooldown);
            return;
        }

        ItemStack chest = MC.player.getItemBySlot(EquipmentSlot.CHEST);
        boolean isElytra = !chest.isEmpty() && chest.is(Items.ELYTRA);

        if (!isElytra) {
            if (equipIfMissing.get()) {
                int slot = findBestElytraSlot(false);
                if (slot != -1) {
                    attemptSwap(slot);
                    this.clearDisplayInfo();
                    this.addDisplayInfo("EQUIPPING");
                    return;
                }
            }
            this.clearDisplayInfo();
            this.addDisplayInfo(isElytra ? "OK" : "NO ELYTRA");
            return;
        }

        int remaining = chest.getMaxDamage() - chest.getDamageValue();
        this.clearDisplayInfo();
        this.addDisplayInfo("DUR " + remaining);

        if (remaining > minDurability.get()) {
            state = State.READY;
            warnedNoReplacement = false;
            return;
        }

        int replacementSlot = findBestElytraSlot(true);
        if (replacementSlot == -1) {
            state = State.NO_REPLACEMENT;
            if (!warnedNoReplacement) {
                CHAT_SERVICE.sendRaw("§c[ElytraSwap] No replacement elytra found (durability low: " + remaining + ").");
                warnedNoReplacement = true;
            }
            if (pauseNoReplacement.get()) {
                HighwayService hwy = HighwayService.get();
                if (hwy != null) {
                    // Best-effort pause signal: claim input so travel pauses (same pattern as obstacle assist).
                    if (hwy.claimControl(HighwayService.ControlType.INPUT, this.getName(), 90) || hwy.isController(HighwayService.ControlType.INPUT, this.getName())) {
                        INPUT_SERVICE.getClientHandler().overrideMovement(this.getName(), false, false, false, false);
                    }
                }
            }
            return;
        }

        // Release pause hold if we previously claimed it.
        releasePauseHold();

        attemptSwap(replacementSlot);
    }

    private void attemptSwap(int inventorySlot) {
        // Chest armor slot in player container is 6. quickMove swaps/equips in most cases.
        // If a screen is open InventoryClickHandler will reject; we just cooldown and retry later.
        boolean clicked = INVENTORY_SERVICE.getClickHandler().quickMoveSlot(inventorySlot);
        if (clicked) {
            state = State.COOLDOWN;
            cooldown = Math.max(0, cooldownTicks.get());
        } else {
            // Fallback: try pickup swap sequence (pickup replacement, place on chest, place old back).
            boolean ok = INVENTORY_SERVICE.getClickHandler().pickupSlot(inventorySlot);
            if (ok) {
                INVENTORY_SERVICE.getClickHandler().pickupSlot(6);
                INVENTORY_SERVICE.getClickHandler().pickupSlot(inventorySlot);
                state = State.COOLDOWN;
                cooldown = Math.max(0, cooldownTicks.get());
            } else {
                cooldown = 10; // small backoff to avoid spam
            }
        }
    }

    /**
     * Finds best elytra slot in player container inventory (9-44).
     * @param excludeEquippedLowDurability if true, only return elytra with durability above threshold
     */
    private int findBestElytraSlot(boolean excludeEquippedLowDurability) {
        int bestSlot = -1;
        int bestRemaining = -1;

        // Player container slots: 9..35 main inventory, 36..44 hotbar
        for (int slot = 9; slot <= 44; slot++) {
            ItemStack stack = MC.player.containerMenu.getSlot(slot).getItem();
            if (stack.isEmpty() || !stack.is(Items.ELYTRA)) continue;

            int remaining = stack.getMaxDamage() - stack.getDamageValue();
            if (excludeEquippedLowDurability && remaining <= minDurability.get()) continue;
            if (remaining > bestRemaining) {
                bestRemaining = remaining;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private void releasePauseHold() {
        HighwayService hwy = HighwayService.get();
        try {
            INPUT_SERVICE.getClientHandler().clearOverride(this.getName());
        } catch (Exception ignored) {
        }
        if (hwy != null) {
            hwy.releaseControl(HighwayService.ControlType.INPUT, this.getName());
        }
    }
}
