package me.unknownskittle.saturnic.api.core.feature;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.util.ClasspathScanner;


import java.util.*;

public class FeatureRegistry {

        public static void registerAnnotatedFeatures(FeatureStorage storage) {
            Set<Class<? extends Feature>> classes = ClasspathScanner.findAnnotated(Feature.class, RegisterFeature.class);
            for (Class<? extends Feature> clazz : classes) {
                try {
                    Feature Feature = clazz.getDeclaredConstructor().newInstance();
                    storage.add(Feature);
                } catch (Exception e) {
                    System.err.println("Failed to instantiate Feature: " + clazz.getName());
                    e.printStackTrace();
                }
            }
        }
}
