package me.unknownskittle.saturnic.impl.feature.highway;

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
import me.unknownskittle.saturnic.api.util.entity.EntityUtils;
import me.unknownskittle.saturnic.api.util.entity.PlayerUtils;
import me.unknownskittle.saturnic.impl.feature.combat.AutoLogFeature;
import me.unknownskittle.saturnic.impl.feature.world.AutoEatFeature;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class HighwaySafety extends Feature {

    public enum PlayerAction {
        PAUSE,
        LOGOUT
    }

    private enum State {
        SAFE,
        PAUSED,
        LOGOUT
    }

    // Player
    public final BoolSetting playerCheck = addSetting(new BoolSetting("PlayerCheck", true));
    public final EnumSetting<PlayerAction> playerAction = addSetting(new EnumSetting<>("PlayerAction", PlayerAction.PAUSE));
    public final DoubleSetting playerRange = addSetting(new DoubleSetting("PlayerRange", 64.0, 8.0, 256.0));
    public final BoolSetting ignoreFriends = addSetting(new BoolSetting("IgnoreFriends", true));

    // Health / totems
    public final BoolSetting healthCheck = addSetting(new BoolSetting("HealthCheck", true));
    public final DoubleSetting minHealth = addSetting(new DoubleSetting("MinHealth", 8.0, 0.0, 36.0));
    public final BoolSetting logoutOnLowHealth = addSetting(new BoolSetting("LogoutLowHealth", false));
    public final BoolSetting totemCheck = addSetting(new BoolSetting("TotemCheck", false));
    public final IntSetting minTotems = addSetting(new IntSetting("MinTotems", 1, 0, 36));

    // Elytra / tools / materials / inventory
    public final BoolSetting elytraCheck = addSetting(new BoolSetting("ElytraCheck", true));
    public final IntSetting minElytraDurability = addSetting(new IntSetting("MinElytraDurability", 20, 1, 432));
    public final BoolSetting toolCheck = addSetting(new BoolSetting("ToolCheck", false));
    public final IntSetting minToolDurability = addSetting(new IntSetting("MinToolDurability", 10, 1, 2000));
    public final BoolSetting materialCheck = addSetting(new BoolSetting("MaterialCheck", false));
    public final IntSetting minObsidian = addSetting(new IntSetting("MinObsidian", 16, 0, 2304));
    public final BoolSetting inventoryFullCheck = addSetting(new BoolSetting("InventoryFullCheck", true));
    public final IntSetting minFreeSlots = addSetting(new IntSetting("MinFreeSlots", 1, 0, 36));

    // Hunger
    public final BoolSetting eatWhenHungry = addSetting(new BoolSetting("EatWhenHungry", true));
    public final IntSetting minFood = addSetting(new IntSetting("MinFood", 16, 0, 20));
    public final BoolSetting autoEnableAutoEat = addSetting(new BoolSetting("AutoEnableAutoEat", true));

    private State state = State.SAFE;
    private String lastReason = "";
    private boolean holdingInput = false;

    public HighwaySafety() {
        super("HighwaySafety", "Safety checks for highway modules: pause/logout on threats, low supplies, hunger handling.", FeatureCategory.of("Highway"), "highwaysafety", "hwysafety");
        playerRange.setShowCondition(playerCheck::get);
        playerAction.setShowCondition(playerCheck::get);
        ignoreFriends.setShowCondition(playerCheck::get);
        minHealth.setShowCondition(healthCheck::get);
        logoutOnLowHealth.setShowCondition(healthCheck::get);
        minTotems.setShowCondition(totemCheck::get);
        minElytraDurability.setShowCondition(elytraCheck::get);
        minToolDurability.setShowCondition(toolCheck::get);
        minObsidian.setShowCondition(materialCheck::get);
        minFreeSlots.setShowCondition(inventoryFullCheck::get);
        minFood.setShowCondition(eatWhenHungry::get);
        autoEnableAutoEat.setShowCondition(eatWhenHungry::get);
    }

    @Override
    protected void onEnable() {
        state = State.SAFE;
        lastReason = "";
        holdingInput = false;
    }

    @Override
    protected void onDisable() {
        releasePause();
        state = State.SAFE;
        lastReason = "";
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) {
            releasePause();
            return;
        }

        String reason = evaluateReason();
        this.clearDisplayInfo();

        if (reason == null) {
            state = State.SAFE;
            lastReason = "";
            releasePause();
            this.addDisplayInfo("SAFE");
            handleHunger(); // may enable AutoEat but not pause
            return;
        }

        lastReason = reason;
        this.addDisplayInfo(reason);

        // Logout conditions
        if (shouldLogout(reason)) {
            state = State.LOGOUT;
            doLogout("HighwaySafety: " + reason);
            return;
        }

        // Pause conditions
        state = State.PAUSED;
        holdPause();
        handleHunger();
    }

    private String evaluateReason() {
        LocalPlayer player = MC.player;

        if (playerCheck.get()) {
            Entity nearby = findNearbyPlayer();
            if (nearby != null) {
                if (playerAction.get() == PlayerAction.LOGOUT) return "PLAYER_LOGOUT";
                return "PLAYER:" + nearby.getName().getString();
            }
        }

        if (healthCheck.get() && player.getHealth() <= minHealth.get()) {
            if (logoutOnLowHealth.get()) return "LOW_HEALTH_LOGOUT";
            return "LOW_HEALTH";
        }

        if (totemCheck.get() && PlayerUtils.getTotemCount() < minTotems.get()) {
            return "LOW_TOTEMS";
        }

        if (elytraCheck.get()) {
            ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
            if (!chest.isEmpty() && chest.is(Items.ELYTRA)) {
                int remaining = chest.getMaxDamage() - chest.getDamageValue();
                if (remaining <= minElytraDurability.get()) return "LOW_ELYTRA";
            }
        }

        if (toolCheck.get()) {
            // Check main hand tool durability
            ItemStack main = player.getMainHandItem();
            if (!main.isEmpty() && main.isDamageableItem()) {
                int remaining = main.getMaxDamage() - main.getDamageValue();
                if (remaining <= minToolDurability.get()) return "LOW_TOOL";
            }
        }

        if (inventoryFullCheck.get()) {
            if (countFreeSlots() < minFreeSlots.get()) return "INV_FULL";
        }

        if (materialCheck.get()) {
            if (countObsidian() < minObsidian.get()) return "LOW_OBSIDIAN";
        }

        return null;
    }

    private boolean shouldLogout(String reason) {
        if ("PLAYER_LOGOUT".equals(reason)) return true;
        if ("LOW_HEALTH_LOGOUT".equals(reason)) return true;
        return false;
    }

    private void handleHunger() {
        if (!eatWhenHungry.get() || MC.player == null) return;
        if (MC.player.getFoodData().getFoodLevel() > minFood.get()) return;

        if (autoEnableAutoEat.get()) {
            Feature autoEat = FEATURE_SERVICE.getStorage().getByClass(AutoEatFeature.class);
            if (autoEat != null && !autoEat.isEnabled()) {
                autoEat.setEnabled(true); // reuse existing AutoEat
            }
        }
    }

    private Entity findNearbyPlayer() {
        for (Entity other : EntityUtils.getOtherPlayers()) {
            if (other == null) continue;
            if (ignoreFriends.get() && SOCIALS_SERVICE.isFriend(other.getName().getString())) continue;
            double distance = MC.player.distanceTo(other);
            if (distance <= playerRange.get()) return other;
        }
        return null;
    }

    private int countFreeSlots() {
        int free = 0;
        // main inventory 9..35 + hotbar 0..8 in player inventory
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (stack.isEmpty()) free++;
        }
        return free;
    }

    private int countObsidian() {
        int count = 0;
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.OBSIDIAN)) count += stack.getCount();
        }
        return count;
    }

    private void holdPause() {
        HighwayService hwy = HighwayService.get();
        if (hwy == null) return;
        if (hwy.claimControl(HighwayService.ControlType.INPUT, this.getName(), 200) || hwy.isController(HighwayService.ControlType.INPUT, this.getName())) {
            INPUT_SERVICE.getClientHandler().overrideMovement(this.getName(), false, false, false, false);
            holdingInput = true;
        }
    }

    private void releasePause() {
        if (!holdingInput) return;
        try {
            INPUT_SERVICE.getClientHandler().clearOverride(this.getName());
        } catch (Exception ignored) {
        }
        HighwayService hwy = HighwayService.get();
        if (hwy != null) hwy.releaseControl(HighwayService.ControlType.INPUT, this.getName());
        holdingInput = false;
    }

    private void doLogout(String reason) {
        if (MC.getConnection() == null) return;
        // Reuse existing AutoLog-like safe disconnect behavior (simple and direct).
        releasePause();
        MC.getConnection().handleDisconnect(new ClientboundDisconnectPacket(Component.literal("[HighwaySafety] " + reason)));
    }
}
