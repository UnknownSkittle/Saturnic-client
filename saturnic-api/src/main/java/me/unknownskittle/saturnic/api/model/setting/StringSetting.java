package me.unknownskittle.saturnic.api.model.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class StringSetting extends Setting<String> {

    public StringSetting(String name, String defaultValue) {
        super(name, defaultValue);
    }

    public StringSetting(String identifier, String name, String defaultValue) {
        super(identifier, name, defaultValue);
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            this.value = json.getAsString();
        }
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }
}
