package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.core.rotation.model.RotationRequest;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.EnchantmentUtils;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class ToolRepair extends Feature {

    private enum State {
        IDLE,
        THROWING,
        COOLDOWN
    }

    public final IntSetting minDurabilityPercent = addSetting(new IntSetting("MinDurability%", 30, 1, 99));
    public final IntSetting throwDelayTicks = addSetting(new IntSetting("ThrowDelay", 2, 0, 20));
    public final IntSetting bottlesPerBurst = addSetting(new IntSetting("BottlesPerBurst", 8, 1, 64));
    public final IntSetting burstCooldownTicks = addSetting(new IntSetting("BurstCooldown", 40, 0, 200));
    public final BoolSetting rotateDown = addSetting(new BoolSetting("RotateDown", true));
    public final BoolSetting onlyMending = addSetting(new BoolSetting("OnlyMending", true));
    public final BoolSetting repairArmor = addSetting(new BoolSetting("RepairArmor", true));
    public final BoolSetting repairHeld = addSetting(new BoolSetting("RepairHeld", true));

    private State state = State.IDLE;
    private int waitTicks = 0;
    private int thrownThisBurst = 0;
    private int cooldown = 0;

    public ToolRepair() {
        super("ToolRepair", "Mends damaged gear by throwing XP bottles (limited burst).", FeatureCategory.of("Highway"), "toolrepair", "xpmend");
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        releaseRotation();
        reset();
    }

    private void reset() {
        state = State.IDLE;
        waitTicks = 0;
        thrownThisBurst = 0;
        cooldown = 0;
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null || MC.gameMode == null) return;

        if (waitTicks > 0) waitTicks--;
        if (cooldown > 0) cooldown--;

        this.clearDisplayInfo();
        this.addDisplayInfo(state.name());

        boolean needsRepair = needsRepair();
        if (!needsRepair) {
            if (state != State.IDLE) releaseRotation();
            state = State.IDLE;
            thrownThisBurst = 0;
            return;
        }

        int xpSlot = findXpBottleSlot();
        if (xpSlot == -1) {
            this.addDisplayInfo("NO XP");
            releaseRotation();
            state = State.IDLE;
            return;
        }

        if (state == State.COOLDOWN) {
            if (cooldown <= 0) {
                state = State.IDLE;
                thrownThisBurst = 0;
            } else {
                return;
            }
        }

        if (thrownThisBurst >= bottlesPerBurst.get()) {
            state = State.COOLDOWN;
            cooldown = burstCooldownTicks.get();
            releaseRotation();
            return;
        }

        if (waitTicks > 0) return;

        HighwayService hwy = HighwayService.get();
        if (rotateDown.get()) {
            if (hwy == null || hwy.claimControl(HighwayService.ControlType.ROTATION, this.getName(), 50) || (hwy != null && hwy.isController(HighwayService.ControlType.ROTATION, this.getName()))) {
                ROTATION_SERVICE.getRequestHandler().submit(new RotationRequest(this.getName(), 6, MC.player.getYRot(), 90f));
            }
        }

        INVENTORY_SERVICE.getSwapHandler().attemptSwitch(xpSlot, false);
        MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND);
        MC.player.swing(InteractionHand.MAIN_HAND);
        thrownThisBurst++;
        waitTicks = throwDelayTicks.get();
        state = State.THROWING;
    }

    private boolean needsRepair() {
        if (repairArmor.get()) {
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                ItemStack stack = MC.player.getItemBySlot(slot);
                if (isDamagedAndRepairable(stack)) return true;
            }
        }
        if (repairHeld.get()) {
            ItemStack main = MC.player.getMainHandItem();
            if (isDamagedAndRepairable(main)) return true;
        }
        return false;
    }

    private boolean isDamagedAndRepairable(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem()) return false;
        if (onlyMending.get() && EnchantmentUtils.getEnchantmentLevel(stack, Enchantments.MENDING) <= 0) return false;
        int max = stack.getMaxDamage();
        int damage = stack.getDamageValue();
        int remainingPercent = (int) (((max - damage) / (double) max) * 100.0);
        return remainingPercent <= minDurabilityPercent.get();
    }

    private int findXpBottleSlot() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.EXPERIENCE_BOTTLE)) return i;
        }
        return -1;
    }

    private void releaseRotation() {
        HighwayService hwy = HighwayService.get();
        try {
            ROTATION_SERVICE.getRequestHandler().cancel(this.getName());
        } catch (Exception ignored) {
        }
        if (hwy != null) hwy.releaseControl(HighwayService.ControlType.ROTATION, this.getName());
    }
}
