package me.unknownskittle.saturnic.impl.feature.movement;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.Setting;
import me.unknownskittle.saturnic.api.util.Timer;
import me.unknownskittle.saturnic.Saturnic;
import static me.unknownskittle.saturnic.api.SaturnicApi.CONFIG_SERVICE;
import me.unknownskittle.saturnic.api.SaturnicApi;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class BlackBoxFeature extends Feature {

    public final IntSetting historySeconds = addSetting(new IntSetting("HistorySeconds", 30, 5, 120));
    public final BoolSetting autoSaveOnDeath = addSetting(new BoolSetting("AutoSaveOnDeath", true));
    public final BoolSetting showSummary = addSetting(new BoolSetting("ShowSummary", true));

    // Ring buffer for history entries
    private static final int MAX_ENTRIES = 1800; // 30 seconds at 20 tps = 600, but store more for safety
    private final HistoryEntry[] entryBuffer = new HistoryEntry[MAX_ENTRIES];
    private int entryIndex = 0;
    private int entryCount = 0;

    private long lastRecordTime = 0;
    private long setbackTick = 0;
    private float setbackSpeed = 0;
    private int setbackX = 0, setbackZ = 0;
    private int setbackHealth = 0;

    public BlackBoxFeature() {
        super("BlackBox", "Keeps last 30 seconds of movement data, saves on death/setback.", FeatureCategory.of("World"), "blackbox");
    }

    @Override
    public void onEnable() {
        Arrays.fill(entryBuffer, new HistoryEntry());
        entryIndex = 0;
        entryCount = 0;
        setbackTick = 0;
        lastRecordTime = System.currentTimeMillis();
    }

    @Override
    public void onDisable() {
        // Save final summary on disable
        if (entryCount > 0) saveSummary();
    }

    @SubscribeEvent
    private void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        // Record data every tick
        long now = System.currentTimeMillis();
        if (now - lastRecordTime >= 50) { // ~20 times per second
            recordData();
            lastRecordTime = now;
        }

        // Check for death
        if (MC.player.getHealth() <= 0) {
            if (autoSaveOnDeath.get()) {
                saveSummary();
            }
        }

        // Check for setback (player was moved back)
        checkSetback();
    }

    private void recordData() {
        HistoryEntry entry = entryBuffer[entryIndex];

        // Record tick time
        entry.tick = MC.level.getGameTime();

        // Record position and velocity
        entry.x = MC.player.getX();
        entry.y = MC.player.getY();
        entry.z = MC.player.getZ();
        entry.velocityX = (float)MC.player.getDeltaMovement().x;
        entry.velocityY = (float)MC.player.getDeltaMovement().y;
        entry.velocityZ = (float)MC.player.getDeltaMovement().z;

        // Record rotation
        entry.yaw = MC.player.getYRot();
        entry.pitch = MC.player.getXRot();

        // Record speed (horizontal)
        double horzSpeed = Math.sqrt(entry.velocityX * entry.velocityX + entry.velocityZ * entry.velocityZ);
        entry.speed = (float) horzSpeed;

        // Record health
        entry.health = (int) MC.player.getHealth();

        // Record flags
        entry.onGround = MC.player.onGround();
        entry.isSprinting = MC.player.isSprinting();

        // Advance ring buffer
        entryIndex++;
        if (entryIndex >= MAX_ENTRIES) entryIndex = 0;
        if (entryCount < MAX_ENTRIES) entryCount++;
    }

    private void checkSetback() {
        // Simple setback detection: if player moved backwards significantly
        // compared to expected movement
        if (entryCount < 2) return;

        HistoryEntry prev = entryBuffer[(entryIndex - 1 + MAX_ENTRIES) % MAX_ENTRIES];
        HistoryEntry curr = entryBuffer[entryIndex];

        // If we were moving forward and now we're at or behind previous position
        if (prev.x < curr.x) {
            // Possible setback - check if significant
            double diff = prev.x - curr.x;
            if (diff > 0.5) { // More than 0.5 blocks setback
                setbackTick = curr.tick;
                setbackSpeed = curr.speed;
                setbackX = (int) curr.x;
                setbackZ = (int) curr.z;
                setbackHealth = curr.health;
            }
        }
    }

    private void saveSummary() {
        // Calculate tracking time
        long trackingTime = 0;
        if (entryCount > 0) {
            long firstTick = entryBuffer[0].tick;
            long lastTick = entryBuffer[entryIndex].tick;
            trackingTime = lastTick - firstTick;
        }

        // Find the setback entry if any
        String summary = String.format(
                "BlackBox: %d entries recorded, %dms tracked, setback at %.1f blocks/s at (%d, %d), health %d",
                entryCount,
                trackingTime,
                setbackSpeed,
                setbackX, setbackZ,
                setbackHealth
        );

        // Write to file
        File dir = new File(CONFIG_SERVICE.getDirectoryProvider().getBaseDir(), "blackbox");
        dir.mkdirs();
        File file = new File(dir, "summary.txt");

        try {
            Files.writeString(file.toPath(), summary + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            e.printStackTrace();
        }

        if (showSummary.get()) {
            CHAT_SERVICE.sendPersistent("BlackBox", Component.literal(summary));
        }
    }

    // Helper class for history entries
    private static class HistoryEntry {
        long tick = 0;
        double x = 0, y = 0, z = 0;
        float velocityX = 0, velocityY = 0, velocityZ = 0;
        float speed = 0;
        float yaw = 0, pitch = 0;
        int health = 0;
        boolean onGround = false;
        boolean isSprinting = false;
    }
}
