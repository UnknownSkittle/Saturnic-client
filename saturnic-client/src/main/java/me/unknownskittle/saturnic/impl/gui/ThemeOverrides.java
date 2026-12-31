package me.unknownskittle.saturnic.impl.gui;

import java.awt.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ThemeOverrides {
    private static final Map<String, Color> COLORS = new ConcurrentHashMap<>();
    private static volatile String activeTheme = "Default";

    private ThemeOverrides() {}

    public static void clear() { COLORS.clear(); activeTheme = "Default"; }
    public static void setActiveTheme(String name) { activeTheme = name == null ? "Default" : name; }
    public static String getActiveTheme() { return activeTheme; }

    public static void put(String key, Color color) {
        if (key == null || color == null) return;
        COLORS.put(key.toLowerCase(), color);
    }

    public static Color get(String key) {
        if (key == null) return null;
        return COLORS.get(key.toLowerCase());
    }
}
