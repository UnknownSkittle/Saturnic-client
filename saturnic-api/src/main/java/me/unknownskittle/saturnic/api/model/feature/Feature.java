package me.unknownskittle.saturnic.api.model.feature;

import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.KeyBindSetting;
import me.unknownskittle.saturnic.api.model.setting.Setting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public abstract class Feature {

    protected final String identifier;
    protected final String name;
    protected final String description;
    protected final String[] aliases;
    protected final FeatureCategory category;

    private BoolSetting drawn;
    private boolean enabled = false;
    private boolean forced = false;
    private final List<Component> displayInfo = new ArrayList<>();

    protected final List<Setting<?>> settings = new ArrayList<>();
    protected final KeyBindSetting keyBind;
    private boolean expanded;

    public Feature(String identifier, String name, String description, FeatureCategory category, String... aliases) {
        this.name = name;
        this.description = description;
        this.aliases = aliases;
        this.category = category;
        this.identifier = identifier;
        expanded = false;

        this.keyBind = new KeyBindSetting("Bind", KeyBindSetting.KEY_NONE);
        this.drawn = new BoolSetting("Drawn", true);
        this.drawn.setShow(false);
        addSetting(keyBind);
        addSetting(drawn);
    }

    public Feature(String name, String description, FeatureCategory category, String... aliases) {
        this(name, name, description, category, aliases);
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    public void setDrawn(boolean state){
        this.drawn.set(state);
    }

    public void setEnabled(boolean state) {
        // always-on features (Color, Latency, ...) silently ignore disable requests
        if (this.forced && !state) return;
        if (this.enabled == state) return;

        this.enabled = state;

        if (enabled) {
            EVENT_SERVICE.register(this);
            onEnable();

        } else {
            EVENT_SERVICE.unregister(this);
            onDisable();

        }

        if (MC.level != null) {
            Component message = CAT_FORMAT.format("{global}"+name + "{gray} toggled" + (enabled ? " {green}on" : " {red}off") + "{gray}.");
            CHAT_SERVICE.sendPersistent(name, message);
        }
    }



    public FeatureCategory getCategory() {
        return category;
    }

    public KeyBindSetting getKeyBind() {
        return keyBind;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Marks this feature as always-on: {@link #setEnabled(false)} becomes a no-op
     * (no misleading chat message, config loads can't flip it off) while the feature
     * is still forced on at construction. {@link #forceOff()} bypasses this for
     * unregistration.
     */
    public void setForced(boolean forced) {
        this.forced = forced;
    }

    /** Disables a forced feature (used when the feature is removed entirely). */
    public void forceOff() {
        this.forced = false;
        setEnabled(false);
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
    }

    public boolean isDrawn() {
        return drawn.get();
    }

    public String getName() {
        return name;
    }

    public String getIdentifier() {
        return identifier;
    }

    public String getDescription() {
        return description;
    }

    public String[] getAliases() {
        return aliases;
    }

    public List<Setting<?>> getSettings() {
        return settings;
    }

    public <T extends Setting<?>> T addSetting(T setting) {
        setting.setParentFeature(this);
        settings.add(setting);
        return setting;
    }

    public boolean matches(String input) {
        String lower = input.toLowerCase();
        if (lower.equals(name.toLowerCase())) return true;
        for (String alias : aliases) {
            if (lower.equals(alias.toLowerCase())) return true;
        }
        return false;
    }

    public Setting<?> getSettingByName(String name) {
        if (name == null) return null;
        String lower = name.toLowerCase();
        for (Setting<?> setting : settings) {
            String sname = setting.getName();
            if (sname == null) continue;
            if (sname.toLowerCase().equals(lower)) {
                return setting;
            }
        }
        String compact = lower.replaceAll("\\s", "");
        for (Setting<?> setting : settings) {
            String sname = setting.getName();
            if (sname == null) continue;
            if (sname.toLowerCase().replaceAll("\\s", "").equals(compact)) {
                return setting;
            }
        }
        return null;
    }

    public void addDisplayInfo(Component info) {
        if (info == null) return;
        if (info.getString().isEmpty()) return;

        displayInfo.add(info);
    }

    public void addDisplayInfo(String info) {
        if (info == null || info.isEmpty()) return;
        displayInfo.add(Component.literal(info));
    }

    public void clearDisplayInfo() {
        displayInfo.clear();
    }

    public List<Component> getDisplayInfo() {
        if (displayInfo.isEmpty()) return null;
        return displayInfo;
    }

    protected void onEnable() {}

    protected void onDisable() {}
}
