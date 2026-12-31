package me.unknownskittle.saturnic.impl.feature.highway;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.EnumMap;
import java.util.Map;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

/**
 * Core Highway service.
 * - Detects highway axis/diagonal and lane.
 * - Stores the active highway profile.
 * - Arbitrates which module controls rotation, input and inventory.
 */
@RegisterFeature
public class HighwayService extends Feature {

    public enum AxisMode {
        AUTO,
        XP,      // +X
        XM,      // -X
        ZP,      // +Z
        ZM,      // -Z
        XP_ZP,   // diagonal +X +Z
        XM_ZM,   // diagonal -X -Z
        XP_ZM,   // diagonal +X -Z
        XM_ZP    // diagonal -X +Z
    }

    public enum ControlType {
        ROTATION,
        INPUT,
        INVENTORY
    }

    public static final class HighwayProfile {
        public AxisMode axis = AxisMode.AUTO;
        public int width = 7;
        public int height = 4;
        public int floorY = 119;
        public boolean floorYAuto = true;
        public boolean rails = false;
        public String floorMaterial = "obsidian";
        public String railMaterial = "netherrack";
        public String fillerMaterial = "netherrack";

        public void copyFrom(HighwayProfile other) {
            this.axis = other.axis;
            this.width = other.width;
            this.height = other.height;
            this.floorY = other.floorY;
            this.floorYAuto = other.floorYAuto;
            this.rails = other.rails;
            this.floorMaterial = other.floorMaterial;
            this.railMaterial = other.railMaterial;
            this.fillerMaterial = other.fillerMaterial;
        }
    }

    private static final class Claim {
        final String owner;
        final int priority;
        Claim(String owner, int priority) {
            this.owner = owner;
            this.priority = priority;
        }
    }

    public final EnumSetting<AxisMode> axisMode = addSetting(new EnumSetting<>("Axis", AxisMode.AUTO));
    public final IntSetting width = addSetting(new IntSetting("Width", 7, 1, 15));
    public final IntSetting height = addSetting(new IntSetting("Height", 4, 2, 8));
    public final IntSetting floorY = addSetting(new IntSetting("FloorY", 119, -64, 320));
    public final BoolSetting autoFloorY = addSetting(new BoolSetting("AutoFloorY", true));
    public final BoolSetting rails = addSetting(new BoolSetting("Rails", false));
    public final BoolSetting debug = addSetting(new BoolSetting("Debug", false));

    private final HighwayProfile profile = new HighwayProfile();
    private final Map<ControlType, Claim> claims = new EnumMap<>(ControlType.class);

    private AxisMode detectedAxis = AxisMode.XP;
    private double laneCenterX = 0.0;
    private double laneCenterZ = 0.0;
    private boolean laneKnown = false;
    private long lastDetectTick = 0;

    public HighwayService() {
        super("HighwayService", "Detects highway axis/lane, stores profile, and arbitrates control.", FeatureCategory.of("Highway"), "highway", "hwy");
    }

    @Override
    protected void onEnable() {
        claims.clear();
        laneKnown = false;
        syncProfileFromSettings();
    }

    @Override
    protected void onDisable() {
        // Releasing control on disable prevents stuck ownership after toggling.
        claims.clear();
        laneKnown = false;
    }

    @SubscribeEvent
    public void onPreTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;

        syncProfileFromSettings();
        long tick = MC.level.getGameTime();
        if (tick - lastDetectTick >= 5) {
            lastDetectTick = tick;
            detectAxisAndLane(MC.player);
        }

        if (debug.get()) {
            this.clearDisplayInfo();
            this.addDisplayInfo(getActiveAxis().name());
            this.addDisplayInfo("lane " + (laneKnown ? formatLane() : "unknown"));
            this.addDisplayInfo("w" + profile.width + " h" + profile.height + " y" + profile.floorY);
        } else {
            this.clearDisplayInfo();
            this.addDisplayInfo(getActiveAxis().name());
        }
    }

    private void syncProfileFromSettings() {
        profile.axis = axisMode.get();
        profile.width = Math.max(1, width.get());
        profile.height = Math.max(2, height.get());
        profile.floorYAuto = autoFloorY.get();
        profile.rails = rails.get();
        if (!profile.floorYAuto) {
            profile.floorY = floorY.get();
        } else if (MC.player != null) {
            profile.floorY = detectFloorY(MC.player.blockPosition());
        }
    }

    private int detectFloorY(BlockPos playerPos) {
        if (MC.level == null) return floorY.get();
        // Search downward for the first solid "highway-like" floor near the player.
        int startY = playerPos.getY();
        int minY = Math.max(MC.level.getMinY(), startY - 8);
        for (int y = startY; y >= minY; y--) {
            BlockState state = MC.level.getBlockState(new BlockPos(playerPos.getX(), y, playerPos.getZ()));
            if (isFloorBlock(state)) {
                return y;
            }
        }
        return playerPos.getY() - 1;
    }

    private boolean isFloorBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        return state.is(Blocks.OBSIDIAN)
                || state.is(Blocks.CRYING_OBSIDIAN)
                || state.is(Blocks.NETHERRACK)
                || state.is(Blocks.BEDROCK)
                || state.is(Blocks.STONE)
                || state.is(Blocks.DEEPSLATE)
                || state.is(Blocks.END_STONE);
    }

    private void detectAxisAndLane(Player player) {
        detectedAxis = axisMode.get() == AxisMode.AUTO ? detectAxisFromYaw(player.getYRot()) : axisMode.get();
        AxisMode axis = getActiveAxis();

        double px = player.getX();
        double pz = player.getZ();

        // Lane center is snapped to block centerline on the axis perpendicular to travel.
        switch (axis) {
            case XP:
            case XM:
                laneCenterZ = Math.floor(pz) + 0.5;
                laneCenterX = px;
                laneKnown = true;
                break;
            case ZP:
            case ZM:
                laneCenterX = Math.floor(px) + 0.5;
                laneCenterZ = pz;
                laneKnown = true;
                break;
            case XP_ZP:
            case XM_ZM: {
                // Diagonal where x-z is constant along the travel line; lane center keeps x-z integer.
                double d = Math.round(px - pz);
                laneCenterX = (px + pz + d) / 2.0;
                laneCenterZ = (px + pz - d) / 2.0;
                laneKnown = true;
                break;
            }
            case XP_ZM:
            case XM_ZP: {
                // Diagonal where x+z is constant along the travel line.
                double s = Math.round(px + pz);
                laneCenterX = (s + (px - pz)) / 2.0;
                laneCenterZ = (s - (px - pz)) / 2.0;
                laneKnown = true;
                break;
            }
            default:
                laneKnown = false;
                break;
        }
    }

    private AxisMode detectAxisFromYaw(float yaw) {
        float y = Mth.wrapDegrees(yaw);
        // Minecraft yaw: 0=south(+Z), 90=west(-X), 180=north(-Z), -90=east(+X)
        float a = Math.abs(y);
        if (a >= 22.5f && a <= 67.5f) {
            return y < 0 ? AxisMode.XP_ZP : AxisMode.XM_ZP; // -45 => +X/+Z, 45 => -X/+Z
        }
        if (a >= 112.5f && a <= 157.5f) {
            return y < 0 ? AxisMode.XP_ZM : AxisMode.XM_ZM; // -135 => +X/-Z, 135 => -X/-Z
        }
        if (a < 22.5f) return AxisMode.ZP;
        if (a > 157.5f) return AxisMode.ZM;
        return y < 0 ? AxisMode.XP : AxisMode.XM;
    }

    public AxisMode getActiveAxis() {
        return axisMode.get() == AxisMode.AUTO ? detectedAxis : axisMode.get();
    }

    public HighwayProfile getProfile() {
        syncProfileFromSettings();
        return profile;
    }

    public boolean isDiagonal() {
        AxisMode a = getActiveAxis();
        return a == AxisMode.XP_ZP || a == AxisMode.XM_ZM || a == AxisMode.XP_ZM || a == AxisMode.XM_ZP;
    }

    public float getTravelYaw() {
        switch (getActiveAxis()) {
            case XP: return -90f;
            case XM: return 90f;
            case ZP: return 0f;
            case ZM: return 180f;
            case XP_ZP: return -45f;
            case XM_ZP: return 45f;
            case XP_ZM: return -135f;
            case XM_ZM: return 135f;
            default: return MC.player != null ? MC.player.getYRot() : 0f;
        }
    }

    public double getLaneCenterX() {
        return laneCenterX;
    }

    public double getLaneCenterZ() {
        return laneCenterZ;
    }

    public boolean isLaneKnown() {
        return laneKnown;
    }

    /**
     * Signed lateral offset from lane center. Positive means "right" relative to travel yaw.
     */
    public double getLaneOffset(Player player) {
        if (player == null || !laneKnown) return 0.0;
        AxisMode axis = getActiveAxis();
        switch (axis) {
            case XP: // travel -X? no, +X travel yaw -90 means facing east; right side is +Z
                return player.getZ() - laneCenterZ;
            case XM: // facing west (+90), right side is -Z
                return laneCenterZ - player.getZ();
            case ZP: // facing south (0), right side is -X
                return laneCenterX - player.getX();
            case ZM: // facing north (180), right side is +X
                return player.getX() - laneCenterX;
            case XP_ZP:
            case XM_ZM: {
                // Right-normal offset for diagonal axis where lane is constrained by x-z constant.
                // Use perpendicular distance sign.
                double d = (player.getX() - laneCenterX) - (player.getZ() - laneCenterZ);
                return d / Math.sqrt(2.0);
            }
            case XP_ZM:
            case XM_ZP: {
                double d = (player.getX() - laneCenterX) + (player.getZ() - laneCenterZ);
                return d / Math.sqrt(2.0);
            }
            default:
                return 0.0;
        }
    }

    // --- Arbitration ---

    public synchronized boolean claimControl(ControlType type, String owner, int priority) {
        if (type == null || owner == null || owner.isEmpty()) return false;
        Claim current = claims.get(type);
        if (current == null || current.owner.equals(owner) || priority >= current.priority) {
            claims.put(type, new Claim(owner, priority));
            return true;
        }
        return false;
    }

    public synchronized void releaseControl(ControlType type, String owner) {
        if (type == null || owner == null) return;
        Claim current = claims.get(type);
        if (current != null && current.owner.equals(owner)) {
            claims.remove(type);
        }
    }

    public synchronized void releaseAll(String owner) {
        if (owner == null) return;
        for (ControlType type : ControlType.values()) {
            Claim current = claims.get(type);
            if (current != null && current.owner.equals(owner)) {
                claims.remove(type);
            }
        }
    }

    public synchronized boolean isController(ControlType type, String owner) {
        Claim current = claims.get(type);
        return current != null && current.owner.equals(owner);
    }

    public synchronized String getController(ControlType type) {
        Claim current = claims.get(type);
        return current == null ? "" : current.owner;
    }

    public synchronized void clearAllClaims() {
        claims.clear();
    }

    public static HighwayService get() {
        if (FEATURE_SERVICE == null) return null;
        return FEATURE_SERVICE.getStorage().getByClass(HighwayService.class);
    }

    private String formatLane() {
        return String.format("%.1f,%.1f", laneCenterX, laneCenterZ);
    }
}
