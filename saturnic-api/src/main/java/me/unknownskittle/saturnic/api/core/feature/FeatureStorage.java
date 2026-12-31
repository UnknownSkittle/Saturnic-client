package me.unknownskittle.saturnic.api.core.feature;

import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

import java.util.*;

public class FeatureStorage {

    private final List<Feature> Features = new ArrayList<>();
    private final Map<String, Feature> FeaturesByName = new HashMap<>();
    private final Map<Class<? extends Feature>, Feature> FeaturesByClass = new HashMap<>();

    public void add(Feature Feature) {
        Features.add(Feature);
        // NOTE: two features may share a display name (e.g. the Movement "Speed" and the
        // HUD "Speed" element). First one wins the name key so lookups stay deterministic,
        // and the identifier key keeps the other one reachable ("-feature SpeedHudElement").
        FeaturesByName.putIfAbsent(Feature.getName(), Feature);
        FeaturesByName.putIfAbsent(Feature.getName().replace(" ", ""), Feature);
        FeaturesByName.putIfAbsent(Feature.getIdentifier(), Feature);
        FeaturesByName.putIfAbsent(Feature.getIdentifier().toLowerCase(Locale.ROOT), Feature);
        FeaturesByClass.put(Feature.getClass(), Feature);
    }

    public void remove(Feature Feature) {
        Features.remove(Feature);
        if (FeaturesByName.get(Feature.getName()) == Feature) {
            FeaturesByName.remove(Feature.getName());
            FeaturesByName.remove(Feature.getName().replace(" ", ""));
        }
        if (FeaturesByName.get(Feature.getIdentifier()) == Feature) {
            FeaturesByName.remove(Feature.getIdentifier());
            FeaturesByName.remove(Feature.getIdentifier().toLowerCase(Locale.ROOT));
        }
        FeaturesByClass.remove(Feature.getClass());
        Feature.forceOff();
    }

    public List<Feature> getAll() {
        return Features;
    }

    public <T extends Feature> T getByClass(Class<T> clazz) {
        return clazz.cast(FeaturesByClass.get(clazz));
    }

    public Feature getByName(String name) {
        if (name == null) return null;
        String lower = name;
        Feature m = FeaturesByName.get(lower);
        if (m != null) return m;
        return FeaturesByName.get(lower.replace(" ", ""));
    }

    public List<Feature> getByCategory(FeatureCategory category) {
        return Features.stream()
                .filter(m -> m.getCategory().equals(category))
                .sorted(Comparator.comparing(Feature::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public int size() {
        return Features.size();
    }
}