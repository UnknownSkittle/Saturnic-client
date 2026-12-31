package me.unknownskittle.saturnic.impl.feature.combat;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.util.entity.TargetUtils;
import me.unknownskittle.saturnic.impl.feature.combat.component.TrapComponent;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;
import static me.unknownskittle.saturnic.api.util.BlockUtils.isPlaceable;

@RegisterFeature
public class CrawlTrapFeature extends Feature {

    private final TrapComponent trap;

    public CrawlTrapFeature() {
        super("CrawlTrap", "Places a block above target head to hold them in crawling position.", FeatureCategory.of("Combat"), "crawltrap");
        this.trap = new TrapComponent(this);
    }

    @Override
    public void onDisable() {
        trap.onDisable();
    }

    @SubscribeEvent
    public void onTick(PreTickEvent event) {
        if (MC.player == null || MC.level == null) return;
        this.clearDisplayInfo();

        List<BlockPos> targets = getTrapTargets();
        this.addDisplayInfo(targets.size() + "");

        if (targets.isEmpty()) return;
        trap.onTick(event, this, targets);
    }

    @SubscribeEvent
    public void onRender(Render3DEvent event) {
        trap.onRender(event);
    }

    private List<BlockPos> getTrapTargets() {
        Entity target = TargetUtils.getTarget();
        if (target == null || !(target instanceof Player) || !target.isVisuallyCrawling())
            return Collections.emptyList();

        BlockPos basePos = target.blockPosition();
        BlockPos blockAboveHead = basePos.above(1);

        if (!isPlaceable(blockAboveHead))
            return Collections.singletonList(blockAboveHead);

        return Collections.emptyList();
    }
}