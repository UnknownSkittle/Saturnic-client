package me.unknownskittle.saturnic.impl.script;

public final class ScriptSetting {
    public enum Type { BOOL, NUMBER, STRING, MODE }

    public final String name;
    public final Type type;
    public boolean boolValue;
    public double numberValue;
    public double min;
    public double max;
    public String stringValue;
    public String[] modes;
    public int modeIndex;

    public ScriptSetting(String name, boolean def) {
        this.name = name; this.type = Type.BOOL; this.boolValue = def;
    }
    public ScriptSetting(String name, double def, double min, double max) {
        this.name = name; this.type = Type.NUMBER; this.numberValue = def; this.min = min; this.max = max;
    }
    public ScriptSetting(String name, String def) {
        this.name = name; this.type = Type.STRING; this.stringValue = def == null ? "" : def;
    }
    public ScriptSetting(String name, String[] modes, int defIndex) {
        this.name = name; this.type = Type.MODE; this.modes = modes == null ? new String[]{"Default"} : modes;
        this.modeIndex = Math.max(0, Math.min(defIndex, this.modes.length - 1));
    }

    public String getDisplayValue() {
        return switch (type) {
            case BOOL -> boolValue ? "true" : "false";
            case NUMBER -> String.valueOf(numberValue);
            case STRING -> stringValue;
            case MODE -> modes.length == 0 ? "" : modes[Math.max(0, Math.min(modeIndex, modes.length - 1))];
        };
    }
}
