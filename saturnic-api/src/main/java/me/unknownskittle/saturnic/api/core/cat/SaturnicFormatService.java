package me.unknownskittle.saturnic.api.core.cat;

import net.minecraft.ChatFormatting;

public class SaturnicFormatService extends SaturnicFormat {

    public SaturnicFormatService() {
        this(true);
    }

    public SaturnicFormatService(boolean vanilla) {
        super();
        if (vanilla) {
            addVanilla();
        }
    }

    private void addVanilla() {
        for (ChatFormatting value : ChatFormatting.values()) {
            if (!value.isColor() || value.getColor() == null) continue;

            add(value.getName(), value.getColor());
        }
    }
}
