package me.unknownskittle.saturnic.impl.gui.theme;

import java.util.ArrayList;
import java.util.List;

public class LuaThemePanel {
    public String name = "Custom Panel";
    public final List<Line> lines = new ArrayList<>();

    public static class Line {
        public String type = "label"; // label/button
        public String text = "";
        public String action = ""; // command:<cmd> | screen:scripts | theme:default
    }
}
