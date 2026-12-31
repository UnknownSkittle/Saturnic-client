package me.unknownskittle.saturnic.api.core.feature;

import me.unknownskittle.saturnic.api.model.feature.Feature;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;


public class FeatureService {

    private final FeatureStorage storage = new FeatureStorage();

    public void init() {
        FeatureRegistry.registerAnnotatedFeatures(storage);
        LOGGER.info("Registered " + storage.size() + " Features.");
    }

    public FeatureStorage getStorage() {
        return storage;
    }

    public void registerFeature(Feature Feature) {
        storage.add(Feature);
    }

    public void unregisterFeature(Feature Feature) {
        storage.remove(Feature);
    }
}
