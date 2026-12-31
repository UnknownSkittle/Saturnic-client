package me.unknownskittle.saturnic.impl.script;

import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;

public class ScriptFeature extends Feature {
    private final LuaScript script;

    public ScriptFeature(LuaScript script) {
        super("script." + script.getName(),
                script.getDisplayName(),
                script.getDescription() == null || script.getDescription().isBlank() ? "Lua script module" : script.getDescription(),
                FeatureCategory.of("Scripts"),
                script.getName());
        this.script = script;
        this.script.bindFeature(this);
    }

    public LuaScript getScript() { return script; }

    @Override
    protected void onEnable() {
        script.enableRuntime();
    }

    @Override
    protected void onDisable() {
        script.disableRuntime();
    }

    public void syncMetadata() {
        // Feature fields are final (name/description/category) in this codebase; name/desc shown from script list/UI.
        // Category is fixed to Scripts.
    }
}
