package me.unknownskittle.saturnic.impl.gui.entry;

import me.unknownskittle.saturnic.impl.gui.base.BaseEntry;
import me.unknownskittle.saturnic.impl.script.LuaScript;
import net.minecraft.network.chat.Component;

import static me.unknownskittle.saturnic.api.SaturnicApi.CAT_FORMAT;

public class ScriptEntry extends BaseEntry {
    private final LuaScript script;

    public ScriptEntry(LuaScript script) {
        this.script = script;
        refreshEntry();
    }

    public LuaScript getScript() { return script; }

    @Override
    public Component getDisplayText() {
        return displayText;
    }

    @Override
    public void refreshEntry() {
        String status = script.isEnabled() ? "{green}ON" : "{red}OFF";
        String err = (script.getLastError() != null && !script.getLastError().isEmpty()) ? " {gray}(!)" : "";
        this.displayText = CAT_FORMAT.format("{gray}" + script.getName() + " " + status + err);
    }
}
