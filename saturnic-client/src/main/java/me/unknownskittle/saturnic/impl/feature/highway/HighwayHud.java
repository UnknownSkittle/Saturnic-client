package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PacketSendEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class HighwayHud extends Feature {

    public final BoolSetting showSpeed = addSetting(new BoolSetting("ShowSpeed", true));
    public final BoolSetting showDistance = addSetting(new BoolSetting("ShowDistance", true));
    public final BoolSetting showETA = addSetting(new BoolSetting("ShowETA", true));
    public final BoolSetting showCoords = addSetting(new BoolSetting("ShowCoords", true));
    public final BoolSetting showBlocks = addSetting(new BoolSetting("ShowBlocks", true));
    public final BoolSetting showSupplies = addSetting(new BoolSetting("ShowSupplies", true));
    public final BoolSetting showTask = addSetting(new BoolSetting("ShowTask", true));
    public final BoolSetting saveDamageLog = addSetting(new BoolSetting("SaveDamageLog", true));
    public final DoubleSetting speedSmoothing = addSetting(new DoubleSetting("SpeedSmoothing", 0.2, 0.01, 1.0));

    private Vec3 lastPos = null;
    private double totalDistance = 0.0;
    private double smoothedSpeed = 0.0; // blocks per second
    private long lastTickTimeMs = 0;

    private int blocksMined = 0;
    private int blocksPlaced = 0;

    private float lastHealth = -1f;
    private long sessionStartMs = 0;

    public HighwayHud() {
        super("HighwayHud", "Highway stats HUD: speed/distance/ETA/coords/supplies/task + damage log.", FeatureCategory.of("Highway"), "highwayhud", "hwyhud");
        speedSmoothing.setShowCondition(showSpeed::get);
    }

    @Override
    protected void onEnable() {
        lastPos = null;
        totalDistance = 0.0;
        smoothedSpeed = 0.0;
        lastTickTimeMs = System.currentTimeMillis();
        blocksMined = 0;
        blocksPlaced = 0;
        lastHealth = -1f;
        sessionStartMs = System.currentTimeMillis();
        logLine("=== HighwayHud session start ===");
    }

    @Override
    protected void onDisable() {
        logLine("=== HighwayHud session end (dist=" + fmt(totalDistance) + "m mined=" + blocksMined + " placed=" + blocksPlaced + ") ===");
        lastPos = null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        long now = System.currentTimeMillis();
        double dt = Math.max(0.001, (now - lastTickTimeMs) / 1000.0);
        lastTickTimeMs = now;

        Vec3 pos = MC.player.position();
        if (lastPos != null) {
            double dx = pos.x - lastPos.x;
            double dz = pos.z - lastPos.z;
            double dy = pos.y - lastPos.y;
            double step = Math.sqrt(dx * dx + dz * dz + dy * dy);
            // Ignore teleport spikes
            if (step < 20.0) {
                totalDistance += step;
                double instantSpeed = step / dt;
                double a = Math.max(0.01, Math.min(1.0, speedSmoothing.get()));
                smoothedSpeed = smoothedSpeed + (instantSpeed - smoothedSpeed) * a;
            }
        }
        lastPos = pos;

        trackDamage();

        this.clearDisplayInfo();

        if (showSpeed.get()) {
            this.addDisplayInfo("Speed: " + fmt(smoothedSpeed) + " b/s");
        }

        if (showDistance.get()) {
            this.addDisplayInfo("Dist: " + fmt(totalDistance) + " m");
        }

        if (showETA.get()) {
            String eta = computeEta();
            if (eta != null) this.addDisplayInfo("ETA: " + eta);
        }

        if (showCoords.get()) {
            this.addDisplayInfo(coordsLine());
        }

        if (showBlocks.get()) {
            this.addDisplayInfo("Mined: " + blocksMined + " Placed: " + blocksPlaced);
        }

        if (showSupplies.get()) {
            this.addDisplayInfo("Obsi: " + countItem(Items.OBSIDIAN) + " Echest: " + countItem(Items.ENDER_CHEST));
            this.addDisplayInfo("XP: " + countItem(Items.EXPERIENCE_BOTTLE) + " Food: " + MC.player.getFoodData().getFoodLevel());
        }

        if (showTask.get()) {
            this.addDisplayInfo("Task: " + currentTask());
            String pause = pauseReason();
            if (pause != null && !pause.isEmpty()) this.addDisplayInfo("Paused: " + pause);
        }
    }

    @SubscribeEvent
    public void onPacketSend(PacketSendEvent event) {
        if (MC.player == null || MC.level == null) return;
        if (event.getPacket() instanceof ServerboundPlayerActionPacket action) {
            // START_DESTROY_BLOCK is a decent mined counter signal.
            try {
                if (action.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
                    blocksMined++;
                }
            } catch (Exception ignored) {
            }
        } else if (event.getPacket() instanceof ServerboundUseItemOnPacket) {
            blocksPlaced++;
        }
    }

    private void trackDamage() {
        if (MC.player == null) return;
        float hp = MC.player.getHealth() + MC.player.getAbsorptionAmount();
        if (lastHealth < 0) {
            lastHealth = hp;
            return;
        }
        if (hp < lastHealth - 0.01f) {
            float dmg = lastHealth - hp;
            String line = String.format("damage=%.2f hp=%.2f pos=%s", dmg, hp, coordsCompact());
            logLine(line);
        }
        lastHealth = hp;
    }

    private String computeEta() {
        HighwayTravel travel = FEATURE_SERVICE.getStorage().getByClass(HighwayTravel.class);
        if (travel == null || !travel.isEnabled() || !travel.useTarget.get()) return null;
        if (MC.player == null) return null;
        double dx = MC.player.getX() - travel.targetX.get();
        double dz = MC.player.getZ() - travel.targetZ.get();
        double remaining = Math.hypot(dx, dz);
        if (smoothedSpeed < 0.05) return "∞";
        long seconds = (long) (remaining / smoothedSpeed);
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) return String.format("%dh %dm %ds", h, m, s);
        if (m > 0) return String.format("%dm %ds", m, s);
        return String.format("%ds", s);
    }

    private String coordsLine() {
        if (MC.player == null) return "";
        double x = MC.player.getX();
        double y = MC.player.getY();
        double z = MC.player.getZ();
        boolean nether = MC.level != null && MC.level.dimension().toString().contains("the_nether");
        if (nether) {
            return String.format("Nether: %.0f %.0f %.0f | OW: %.0f %.0f %.0f", x, y, z, x * 8.0, y, z * 8.0);
        } else {
            return String.format("OW: %.0f %.0f %.0f | Nether: %.0f %.0f %.0f", x, y, z, x / 8.0, y, z / 8.0);
        }
    }

    private String coordsCompact() {
        if (MC.player == null) return "unknown";
        return String.format("%.1f,%.1f,%.1f", MC.player.getX(), MC.player.getY(), MC.player.getZ());
    }

    private String currentTask() {
        // Simple task inference from enabled highway modules.
        HighwaySafety safety = FEATURE_SERVICE.getStorage().getByClass(HighwaySafety.class);
        if (safety != null && safety.isEnabled()) {
            // If safety shows a pause reason in display, it's visible there; keep task simple.
        }
        if (isEnabled("HighwayRepair")) return "Repairing";
        if (isEnabled("HighwayBuilder")) return "Building";
        if (isEnabled("LiquidPlugger")) return "Plugging liquids";
        if (isEnabled("HighwayDigger")) return "Digging";
        if (isEnabled("EchestMine")) return "Mining echests";
        if (isEnabled("ShulkerRestock")) return "Restocking";
        if (isEnabled("ToolRepair")) return "Mending";
        if (isEnabled("HighwayTravel")) return "Traveling";
        return "Idle";
    }

    private String pauseReason() {
        HighwaySafety safety = FEATURE_SERVICE.getStorage().getByClass(HighwaySafety.class);
        if (safety != null && safety.isEnabled()) {
            // We can't access private reason; infer from display info is not available. Use controller check.
        }
        HighwayService hwy = HighwayService.get();
        if (hwy == null) return "";
        String inputOwner = hwy.getController(HighwayService.ControlType.INPUT);
        if (inputOwner == null || inputOwner.isEmpty()) return "";
        if (inputOwner.equals("HighwaySafety")) return "Safety";
        if (inputOwner.equals("ObstacleAssist")) return "Obstacle";
        if (inputOwner.equals("StuckRecovery")) return "Stuck/Recovery";
        if (inputOwner.equals("ElytraSwap")) return "Elytra swap";
        if (inputOwner.equals("ItemPickup")) return "Item pickup";
        return inputOwner;
    }

    private boolean isEnabled(String classSimpleName) {
        for (Feature f : FEATURE_SERVICE.getStorage().getAll()) {
            if (f != null && f.getClass().getSimpleName().equals(classSimpleName)) return f.isEnabled();
        }
        return false;
    }

    private int countItem(net.minecraft.world.item.Item item) {
        if (MC.player == null) return 0;
        int count = 0;
        for (int i = 0; i < MC.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = MC.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private void logLine(String msg) {
        if (!saveDamageLog.get() && !msg.contains("session")) return;
        try {
            Path dir = Path.of("saturnic", "highway");
            Files.createDirectories(dir);
            Path file = dir.resolve("damage-log.txt");
            String ts = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            Files.writeString(file, "[" + ts + "] " + msg + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
            // Never crash the client because logging failed.
        }
    }

    private static String fmt(double v) {
        return String.format("%.2f", v);
    }
}
