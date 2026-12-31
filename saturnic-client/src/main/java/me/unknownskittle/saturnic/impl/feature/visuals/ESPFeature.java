package me.unknownskittle.saturnic.impl.feature.visuals;

import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.Render2DEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.util.entity.HostileUtils;
import me.unknownskittle.saturnic.impl.feature.client.ColorFeature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.ColorSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.util.ColorUtils;
import me.unknownskittle.saturnic.api.util.entity.EntityUtils;
import me.unknownskittle.saturnic.api.util.render.RenderUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LightLayer;

import java.awt.*;
import java.util.HashSet;
import java.util.Set;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.util.render.RenderUtil.project;
import static me.unknownskittle.saturnic.api.util.render.RenderUtil.projectionVisible;

@RegisterFeature
public class ESPFeature extends Feature {

    public enum RenderMode {GLOW, BOX, BOX2D}

    public final BoolSetting showPlayers = addSetting(new BoolSetting("Players", true));
    public final BoolSetting showPeacefuls = addSetting(new BoolSetting("Peacefuls", true));
    public final BoolSetting showNeutrals = addSetting(new BoolSetting("Neutrals", false));
    public final BoolSetting showHostiles = addSetting(new BoolSetting("Hostiles", false));
    public final BoolSetting showItems = addSetting(new BoolSetting("Items", true));
    public final BoolSetting itemBoundingBox = addSetting(new BoolSetting("ItemBoundingBox", true));
    public final BoolSetting showCrystals = addSetting(new BoolSetting("Crystals", false));
    public final BoolSetting showMobSpawns = addSetting(new BoolSetting("MobSpawn", false));
    public final IntSetting mobSpawnLightThreshold = addSetting(new IntSetting("SpawnLight", 7, 0, 15));
    public final EnumSetting<RenderMode> renderMode = addSetting(new EnumSetting<>("Mode", RenderMode.BOX2D));
    public final DoubleSetting outlineDistance = addSetting(new DoubleSetting("Distance", 52, 15, 256));

    // --- BOX2D styling (all colors are editable straight from the ClickGUI) ---
    public final ColorSetting boxColor = addSetting(new ColorSetting("BoxColor", new Color(255, 255, 255, 255), true));
    public final ColorSetting boxColorBottom = addSetting(new ColorSetting("BoxColor2", new Color(0, 255, 255, 255), true));
    public final BoolSetting boxGradient = addSetting(new BoolSetting("Gradient", true));
    public final ColorSetting fillColor = addSetting(new ColorSetting("FillColor", new Color(0, 0, 0, 90), true));
    public final DoubleSetting boxGlow = addSetting(new DoubleSetting("Glow", 2.0, 0.0, 6.0));
    public final DoubleSetting boxPadding = addSetting(new DoubleSetting("Padding", 1.0, 0.0, 12.0));
    public final IntSetting borderWidth = addSetting(new IntSetting("Border", 1, 1, 4));
    public final BoolSetting friendBoxes = addSetting(new BoolSetting("FriendColor", true));

    public final BoolSetting healthBar = addSetting(new BoolSetting("HealthBar", true));
    public final IntSetting healthBarWidth = addSetting(new IntSetting("BarWidth", 3, 1, 10));
    public final ColorSetting healthHighColor = addSetting(new ColorSetting("HealthHigh", new Color(85, 255, 120, 255), true));
    public final ColorSetting healthMidColor = addSetting(new ColorSetting("HealthMid", new Color(255, 215, 70, 255), true));
    public final ColorSetting healthLowColor = addSetting(new ColorSetting("HealthLow", new Color(255, 70, 70, 255), true));
    public final ColorSetting healthTrackColor = addSetting(new ColorSetting("HealthTrack", new Color(0, 0, 0, 150), true));

    public ESPFeature() {
        super("ESP", "Highlights certain entities.", FeatureCategory.of("Render"), "esp", "wh", "boxes");
        outlineDistance.setShowCondition(() -> renderMode.get() != RenderMode.BOX);
        itemBoundingBox.setShowCondition(() -> showItems.get() && renderMode.get() == RenderMode.GLOW);
        mobSpawnLightThreshold.setShowCondition(showMobSpawns::get);
        showCrystals.setShowCondition(() -> renderMode.get() != RenderMode.BOX);

        // BOX2D only styling options
        java.util.function.BooleanSupplier box2dOnly = () -> renderMode.get() == RenderMode.BOX2D;
        boxColor.setShowCondition(box2dOnly);
        boxColorBottom.setShowCondition(box2dOnly);
        boxGradient.setShowCondition(box2dOnly);
        fillColor.setShowCondition(box2dOnly);
        boxGlow.setShowCondition(box2dOnly);
        boxPadding.setShowCondition(box2dOnly);
        borderWidth.setShowCondition(box2dOnly);
        friendBoxes.setShowCondition(box2dOnly);
        healthBar.setShowCondition(box2dOnly);
        healthBarWidth.setShowCondition(() -> box2dOnly.getAsBoolean() && healthBar.get());
        healthHighColor.setShowCondition(() -> box2dOnly.getAsBoolean() && healthBar.get());
        healthMidColor.setShowCondition(() -> box2dOnly.getAsBoolean() && healthBar.get());
        healthLowColor.setShowCondition(() -> box2dOnly.getAsBoolean() && healthBar.get());
        healthTrackColor.setShowCondition(() -> box2dOnly.getAsBoolean() && healthBar.get());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onRender3D(Render3DEvent event) {
        if (MC == null || MC.level == null || MC.player == null) return;

        this.clearDisplayInfo();
        this.addDisplayInfo(renderMode.get().toString());

        if (showMobSpawns.get())
            renderMob(event);

        if (renderMode.get() == RenderMode.BOX2D) return;

        if (renderMode.get() == RenderMode.BOX) {
            renderBoxes(event);
            return;
        }

        if (renderMode.get() == RenderMode.GLOW) {
            if (itemBoundingBox.get()) {
                renderItemBoxes(event);
            }
        }
    }

    /**
     * Screen space boxes: a crisp (sharp-cornered, Minecraft-style) outline around the
     * projected entity bounding box, wrapped in a gradient glow, with a health bar
     * pinned to its left side.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onRender2D(Render2DEvent event) {
        if (MC == null || MC.level == null || MC.player == null) return;
        if (renderMode.get() != RenderMode.BOX2D) return;

        this.clearDisplayInfo();
        this.addDisplayInfo(renderMode.get().toString());

        GuiGraphics graphics = event.getDrawContext();
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        int[] viewport = RenderUtil.getViewport(); // one GL query for the whole frame

        for (Entity entity : getEntitiesToRender()) {
            if (entity.isRemoved() || !entity.isAlive()) continue;

            float[] bounds = projectEntity(entity, viewport);
            if (bounds == null) continue;

            int padding = (int) Math.round(boxPadding.get());
            int x1 = (int) Math.floor(bounds[0]) - padding;
            int y1 = (int) Math.floor(bounds[1]) - padding;
            int x2 = (int) Math.ceil(bounds[2]) + padding;
            int y2 = (int) Math.ceil(bounds[3]) + padding;

            // keep the integer math sane even when the box is right in the camera
            x1 = clamp(x1, -4096, screenW + 4096);
            y1 = clamp(y1, -4096, screenH + 4096);
            x2 = clamp(x2, -4096, screenW + 4096);
            y2 = clamp(y2, -4096, screenH + 4096);
            if (x2 - x1 < 1 || y2 - y1 < 1) continue;
            if (x2 < 0 || x1 > screenW || y2 < 0 || y1 > screenH) continue; // off screen

            int border = Math.max(1, borderWidth.get());

            Color box = boxColor.get();
            Color boxBottom = boxGradient.get() ? boxColorBottom.get() : box;
            if (friendBoxes.get() && entity instanceof Player player
                    && SOCIALS_SERVICE.isFriend(player.getName().getString())) {
                ColorFeature colors = FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class);
                if (colors != null) {
                    box = withAlpha(colors.getFriendColor(), box.getAlpha());
                    boxBottom = withAlpha(colors.getFriendColor(), boxBottom.getAlpha());
                }
            }
            Color fill = fillColor.get();

            drawGlow(graphics, x1, y1, x2, y2, border, box, boxBottom);
            graphics.fill(x1, y1, x2, y2, fill.getRGB());
            strokeGradient(graphics, x1, y1, x2, y2, border, box, boxBottom);

            if (healthBar.get()) {
                float ratio = getHealthRatio(entity);
                if (ratio >= 0f)
                    drawHealthBar(graphics, ratio, x1, y1, x2, y2, border, screenW);
            }
        }
    }

    // ------------------------------------------------------------------ 2d box

    private float[] projectEntity(Entity entity, int[] viewport) {
        float tickDelta = MC.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        Vec3 renderPos = EntityUtils.getRenderPos(entity, tickDelta);
        AABB box = entity.getBoundingBox().move(renderPos.subtract(entity.position()));

        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;

        for (int i = 0; i < 8; i++) {
            Vec3 corner = new Vec3(
                    (i & 1) == 0 ? box.minX : box.maxX,
                    (i & 2) == 0 ? box.minY : box.maxY,
                    (i & 4) == 0 ? box.minZ : box.maxZ);

            Vec3 projected = project(corner, viewport);
            if (!projectionVisible(projected)
                    || !Double.isFinite(projected.x) || !Double.isFinite(projected.y)) return null;

            minX = Math.min(minX, projected.x);
            minY = Math.min(minY, projected.y);
            maxX = Math.max(maxX, projected.x);
            maxY = Math.max(maxY, projected.y);
        }

        return new float[]{(float) minX, (float) minY, (float) maxX, (float) maxY};
    }

    /**
     * Glow effect: concentric outline rings expanding outwards from the border,
     * fading with distance - "an outline for the outline".
     */
    private void drawGlow(GuiGraphics graphics, int x1, int y1, int x2, int y2, int border, Color top, Color bottom) {
        int layers = (int) Math.round(boxGlow.get());
        if (layers <= 0 || (top.getAlpha() == 0 && bottom.getAlpha() == 0)) return;

        int baseAlpha = (int) (Math.max(top.getAlpha(), bottom.getAlpha()) * 0.55f);
        for (int i = layers; i >= 1; i--) {
            float falloff = 1f - (i / (float) (layers + 1));
            int alpha = (int) (baseAlpha * falloff * falloff); // quadratic falloff = softer edge
            if (alpha <= 0) continue;

            int gx1 = x1 - i, gy1 = y1 - i, gx2 = x2 + i, gy2 = y2 + i;
            // one ring per layer, thickness 1: a crisp gradient instead of a solid halo
            graphics.fill(gx1, gy1, gx2, gy1 + 1, withAlpha(top, alpha).getRGB());
            graphics.fill(gx1, gy2 - 1, gx2, gy2, withAlpha(bottom, alpha).getRGB());

            int sideA = gy1 + 1, sideB = gy2 - 1;
            for (int y = sideA; y < sideB; y++) {
                float t = (y - sideA) / (float) Math.max(1, sideB - sideA);
                Color side = withAlpha(lerpColor(top, bottom, t), alpha);
                graphics.fill(gx1, y, gx1 + 1, y + 1, side.getRGB());
                graphics.fill(gx2 - 1, y, gx2, y + 1, side.getRGB());
            }
        }
    }

    private void drawHealthBar(GuiGraphics graphics, float ratio,
                               int x1, int y1, int x2, int y2, int border, int screenW) {
        int width = Math.max(1, healthBarWidth.get());
        int gap = Math.max(1, border + 1);

        // left of the box like the reference, right of it when the left side is off screen
        int barX1 = x1 - gap - width;
        if (barX1 < 0) {
            if (x2 + gap + width > screenW) return;
            barX1 = x2 + gap;
        }
        int barX2 = barX1 + width;

        graphics.fill(barX1, y1, barX2, y2, healthTrackColor.get().getRGB());

        int fillHeight = (int) Math.round((y2 - y1) * Math.max(0f, Math.min(1f, ratio)));
        if (fillHeight > 0)
            graphics.fill(barX1, y2 - fillHeight, barX2, y2, healthColor(ratio).getRGB());
    }

    /** Smoothly blends low -> mid -> high based on the remaining health ratio. */
    private Color healthColor(float ratio) {
        Color low = healthLowColor.get();
        Color mid = healthMidColor.get();
        Color high = healthHighColor.get();
        if (ratio <= 0.5f) return lerpColor(low, mid, ratio * 2f);
        return lerpColor(mid, high, (ratio - 0.5f) * 2f);
    }

    private static Color lerpColor(Color from, Color to, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return new Color(
                (int) Math.round(from.getRed() + (to.getRed() - from.getRed()) * t),
                (int) Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * t),
                (int) Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * t),
                (int) Math.round(from.getAlpha() + (to.getAlpha() - from.getAlpha()) * t));
    }

    private static Color withAlpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(),
                Math.max(0, Math.min(255, alpha)));
    }

    /** Remaining health (0..1) or -1 when the entity has no health to show. */
    private static float getHealthRatio(Entity entity) {
        if (!(entity instanceof LivingEntity living)) return -1f;
        float max = living.getMaxHealth();
        if (max <= 0f) return -1f;
        float current = living.getHealth() + living.getAbsorptionAmount();
        return Math.max(0f, Math.min(1f, current / max));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    // ------------------------------------------------------------- primitive draws

    /** Sharp-cornered outline with a vertical gradient from {@code top} to {@code bottom}. */
    private static void strokeGradient(GuiGraphics g, int x1, int y1, int x2, int y2, int thickness, Color top, Color bottom) {
        if (x2 <= x1 || y2 <= y1) return;
        int t = Math.max(1, thickness);

        g.fill(x1, y1, x2, y1 + t, top.getRGB());
        g.fill(x1, y2 - t, x2, y2, bottom.getRGB());

        int sideA = y1 + t, sideB = y2 - t;
        for (int y = sideA; y < sideB; y++) {
            float frac = (y - sideA) / (float) Math.max(1, sideB - sideA);
            int rgb = lerpColor(top, bottom, frac).getRGB();
            g.fill(x1, y, x1 + t, y + 1, rgb);
            g.fill(x2 - t, y, x2, y + 1, rgb);
        }
    }

    // ----------------------------------------------------------------- legacy modes

    private void renderBoxes(Render3DEvent event) {
        PoseStack matrices = event.getMatrices();
        float partialTicks = event.getTickDelta();
        ColorFeature colorFeature = FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class);

        for (Entity entity : getEntitiesToRender()) {
            if (entity.isRemoved() || !entity.isAlive()) continue;

            Color color = getColorForEntity(entity, colorFeature);
            drawBox(entity, color, matrices, partialTicks);
        }
    }

    Set<Entity> getEntitiesToRender() {
        Set<Entity> entities = new HashSet<>();

        if (showPlayers.get()) entities.addAll(EntityUtils.getOtherPlayers());
        if (showPeacefuls.get()) entities.addAll(EntityUtils.getEntities(EntityUtils.EntityTypeCategory.PASSIVE));
        if (showNeutrals.get()) entities.addAll(EntityUtils.getEntities(EntityUtils.EntityTypeCategory.NEUTRAL));
        if (showHostiles.get()) entities.addAll(EntityUtils.getEntities(EntityUtils.EntityTypeCategory.HOSTILE));
        if (showItems.get()) entities.addAll(EntityUtils.getEntities(EntityUtils.EntityTypeCategory.DROPPED_ITEMS));
        if (showCrystals.get()) entities.addAll(EntityUtils.getEntities(EntityUtils.EntityTypeCategory.END_CRYSTALS));

        if (renderMode.get() == RenderMode.GLOW || renderMode.get() == RenderMode.BOX2D) {
            double maxDist = outlineDistance.get();
            entities.removeIf(entity -> MC.gameRenderer.getMainCamera().position().distanceTo(entity.position()) > maxDist);
        }

        return entities;
    }

    Color getColorForEntity(Entity entity, ColorFeature colorFeature) {
        // NOTE: use the O(1) predicates here - resolving a category through
        // EntityUtils.getEntities(...).contains(...) rescans every entity in the level
        // for each target, which froze the game when Tracers asked for colors in bulk.
        if (entity instanceof Player) {
            return colorFeature.getStyledGlobalColor();
        } else if (entity instanceof EndCrystal) {
            return colorFeature.getStyledGlobalColor();
        } else if (HostileUtils.isPassive(entity)) {
            return ColorUtils.COLOR_PASSIVE;
        } else if (HostileUtils.isNeutral(entity)) {
            return ColorUtils.COLOR_NEUTRAL;
        } else if (HostileUtils.isHostile(entity)) {
            return ColorUtils.COLOR_HOSTILE;
        } else if (entity instanceof ItemEntity) {
            return ColorUtils.COLOR_ITEM;
        }
        return Color.WHITE;
    }

    private void renderItemBoxes(Render3DEvent event) {
        PoseStack matrices = event.getMatrices();
        float partialTicks = event.getTickDelta();

        for (Entity entity : EntityUtils.getEntities(EntityUtils.EntityTypeCategory.DROPPED_ITEMS)) {
            if (!showItems.get() || entity.isRemoved() || !entity.isAlive()) continue;

            Color color = ColorUtils.COLOR_ITEM;
            drawBox(entity, color, matrices, partialTicks);
        }
    }

    private void drawBox(Entity entity, Color color, PoseStack matrices, float partialTicks) {
        double interpX = entity.xOld + (entity.getX() - entity.xOld) * partialTicks;
        double interpY = entity.yOld + (entity.getY() - entity.yOld) * partialTicks;
        double interpZ = entity.zOld + (entity.getZ() - entity.zOld) * partialTicks;

        AABB box = entity.getBoundingBox().move(
                interpX - entity.getX(),
                interpY - entity.getY(),
                interpZ - entity.getZ()
        );
        RenderUtil.drawBoxLines(box, color, true, true, 1.5f);

    }

    public static Color getESPColor(Entity entity) {
        if (entity == null || entity.isRemoved() || !entity.isAlive()) return null;
        if (MC.level == null || MC.player == null) return null;
        ESPFeature esp = FEATURE_SERVICE.getStorage().getByClass(ESPFeature.class);
        if (esp == null || !esp.isEnabled()) return null;
        ColorFeature colors = FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class);
        if (colors == null) return null;
        double maxDist = esp.outlineDistance.get();
        if (MC.gameRenderer.getMainCamera().position().distanceTo(entity.position()) > maxDist)
            return null;

        if (entity instanceof Player player) {
            if (!esp.showPlayers.get()) return null;

            return SOCIALS_SERVICE.isFriend(player.getName().getString())
                    ? colors.getFriendColor()
                    : colors.getStyledGlobalColor();
        }

        if (entity instanceof EndCrystal) {
            if (!esp.showCrystals.get()) return null;
            return colors.getStyledGlobalColor();
        }

        if (entity instanceof ItemEntity) {
            if (!esp.showItems.get()) return null;
            if (esp.itemBoundingBox.get()) return null;
            return ColorUtils.COLOR_ITEM;
        }

        if (HostileUtils.isPassive(entity)) {
            if (!esp.showPeacefuls.get()) return null;
            return ColorUtils.COLOR_PASSIVE;
        }

        if (HostileUtils.isNeutral(entity)) {
            if (!esp.showNeutrals.get()) return null;
            return ColorUtils.COLOR_NEUTRAL;
        }

        if (HostileUtils.isHostile(entity)) {
            if (!esp.showHostiles.get()) return null;
            return ColorUtils.COLOR_HOSTILE;
        }

        return null;
    }

    public static boolean canMobSpawn(BlockPos pos, int spawnLightLimit) {
        BlockState state = MC.level.getBlockState(pos);
        BlockState below = MC.level.getBlockState(pos.below());
        Block blockBelow = below.getBlock();

        boolean isSnowLayer = state.getBlock() instanceof SnowLayerBlock && state.getValue(SnowLayerBlock.LAYERS) == 1;
        if (!state.isAir() && !isSnowLayer) return false;
        if (blockBelow == Blocks.BEDROCK || blockBelow == Blocks.BARRIER || blockBelow instanceof TransparentBlock || blockBelow instanceof ScaffoldingBlock)
            return false;

        if (!(blockBelow == Blocks.SOUL_SAND || blockBelow == Blocks.MUD || (blockBelow instanceof SlabBlock && below.getValue(SlabBlock.TYPE) == SlabType.TOP) || (blockBelow instanceof StairBlock && below.getValue(StairBlock.HALF) == Half.TOP) || below.isSolidRender()))
            return false;

        int block = MC.level.getBrightness(LightLayer.BLOCK, pos);
        //int sky = MC.world.getLightLevel(LightType.SKY, pos);

        return block <= spawnLightLimit;
    }

    private void renderMob(Render3DEvent event) {
        BlockPos playerPos = MC.player.blockPosition();
        int lightLimit = mobSpawnLightThreshold.get();

        for (int x = -9; x <= 9; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -9; z <= 9; z++) {
                    BlockPos pos = playerPos.offset(x, y, z);

                    if (canMobSpawn(pos, lightLimit)) {
                        AABB box = new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0, pos.getY() + 0.1, pos.getZ() + 1.0);
                        RenderUtil.drawBoxLines(box, new Color(125, 125, 0, 255), true, true, 1.50f);
                    }

                }
            }
        }
    }
}
