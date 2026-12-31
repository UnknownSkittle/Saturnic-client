package me.unknownskittle.saturnic.impl.gui.theme;

import me.unknownskittle.saturnic.impl.gui.ThemeOverrides;
import org.luaj.vm2.*;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.lib.jse.*;

import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.stream.Stream;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public final class LuaThemeManager {
    private static final LuaThemeManager INSTANCE = new LuaThemeManager();
    public static LuaThemeManager get() { return INSTANCE; }

    private final List<String> themes = new ArrayList<>();
    private final List<LuaThemePanel> customPanels = new ArrayList<>();
    private String active = "Default";
    private LuaTable customClickGui = null;
    private Globals activeGlobals = null;

    private LuaThemeManager() {}

    public Path getThemesDir() {
        return CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("themes");
    }

    public void ensureDir() {
        try { Files.createDirectories(getThemesDir()); } catch (Exception ignored) {}
    }

    public synchronized void refresh() {
        ensureDir();
        themes.clear();
        themes.add("Default");
        try (Stream<Path> s = Files.list(getThemesDir())) {
            s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".lua"))
             .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
             .forEach(p -> themes.add(stripExt(p.getFileName().toString())));
        } catch (Exception ignored) {}
    }

    public synchronized List<String> getThemes() { return new ArrayList<>(themes); }
    public synchronized List<LuaThemePanel> getCustomPanels() { return new ArrayList<>(customPanels); }
    public String getActive() { return active; }
    public synchronized boolean hasCustomClickGui() { return customClickGui != null; }
    public synchronized LuaTable getCustomClickGui() { return customClickGui; }

    public synchronized void applyDefault() {
        active = "Default";
        ThemeOverrides.clear();
        customPanels.clear();
        customClickGui = null;
        activeGlobals = null;
        saveActive();
    }

    public synchronized void applyTheme(String name) {
        if (name == null || name.equalsIgnoreCase("Default")) { applyDefault(); return; }
        ensureDir();
        Path file = getThemesDir().resolve(name + ".lua");
        if (!Files.exists(file)) {
            CHAT_SERVICE.sendRaw("§c[Theme] Theme not found: " + name);
            return;
        }
        ThemeOverrides.clear();
        customPanels.clear();
        customClickGui = null;
        activeGlobals = null;
        try {
            Globals g = sandboxedGlobals();
            installApi(g);
            String src = Files.readString(file, StandardCharsets.UTF_8);
            g.load(src, "@theme-" + name).call();
            active = name;
            activeGlobals = g;
            ThemeOverrides.setActiveTheme(name);
            saveActive();
            CHAT_SERVICE.sendRaw("§a[Theme] Applied theme: " + name);
        } catch (Throwable t) {
            ThemeOverrides.clear();
            customPanels.clear();
            customClickGui = null;
            activeGlobals = null;
            active = "Default";
            CHAT_SERVICE.sendRaw("§c[Theme] Failed to load theme: " + root(t));
        }
    }

    public synchronized void loadSavedTheme() {
        ensureDir();
        refresh();
        Path f = CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("active_theme.txt");
        if (!Files.exists(f)) return;
        try {
            String name = Files.readString(f, StandardCharsets.UTF_8).trim();
            if (!name.isBlank() && !name.equalsIgnoreCase("Default")) applyTheme(name);
        } catch (Exception ignored) {}
    }

    private void saveActive() {
        try {
            Path f = CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("active_theme.txt");
            Files.writeString(f, active, StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    public void createTemplate(String name) {
        ensureDir();
        String safe = name == null ? "new-theme" : name.replaceAll("[^a-zA-Z0-9-_]", "-").toLowerCase(Locale.ROOT);
        if (safe.isBlank()) safe = "new-theme";
        Path p = getThemesDir().resolve(safe + ".lua");
        if (Files.exists(p)) return;
        String tpl = """
-- Saturnic Lua Theme
-- Set theme colors (hex "#RRGGBB" or "#AARRGGBB", or r,g,b)
theme.set("accent", "#A855F7")
theme.set("accent2", "#7C3AED")
theme.set("panel", "#0F0A14")
theme.set("topbar", "#120C18")
theme.set("dock", "#120C18")
theme.set("text", "#F3E8FF")
theme.set("text2", "#C4B5D6")

-- Optional: custom panels (shown in Settings screen)
panels.register({
  name = "My Panel",
  lines = {
    {type="label", text="Hello from Lua panel"},
    {type="button", text="Toggle ESP", action="command:toggle esp"},
    {type="button", text="Open Scripts IDE", action="screen:scripts"}
  }
})

-- Optional: COMPLETELY replace the ClickGUI
-- Uncomment to use a custom Lua-rendered ClickGUI.
--[[
ui.set_clickgui({
  init = function(ctx) end,
  render = function(ctx)
    ctx.fill(0, 0, ctx.width, ctx.height, "#CC0F0A14")
    ctx.text("My Custom ClickGUI", 20, 20, "#FFFFFF", true)
    ctx.text("Press ESC to close", 20, 36, "#C4B5D6", true)
    local y = 60
    local cats = ctx.categories()
    for i=1,#cats do
      local cat = cats[i]
      ctx.text(cat.name, 20, y, "#A855F7", true)
      y = y + 14
      local feats = cat.features
      for j=1,#feats do
        local f = feats[j]
        local color = f.enabled and "#A855F7" or "#AAAAAA"
        ctx.text((f.enabled and "[x] " or "[ ] ") .. f.name, 30, y, color, true)
        y = y + 12
        if y > ctx.height - 20 then return end
      end
      y = y + 6
    end
  end,
  mouseClicked = function(ctx, mx, my, button)
    -- simple example: toggle by clicking rows (basic hit test)
    local y = 60
    local cats = ctx.categories()
    for i=1,#cats do
      local cat = cats[i]
      y = y + 14
      local feats = cat.features
      for j=1,#feats do
        local f = feats[j]
        if mx >= 30 and mx <= 260 and my >= y and my <= y + 12 then
          ctx.toggleFeature(f.name)
          return true
        end
        y = y + 12
        if y > ctx.height - 20 then return false end
      end
      y = y + 6
    end
    return false
  end,
  keyPressed = function(ctx, key, scan, mods) return false end
})
]]
""";
        try { Files.writeString(p, tpl, StandardCharsets.UTF_8); } catch (Exception ignored) {}
    }

    private void installApi(Globals g) {
        LuaTable theme = new LuaTable();
        theme.set("set", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                String key = args.arg(1).isstring() ? args.arg(1).tojstring() : "";
                if (key.isBlank()) return LuaValue.NIL;
                Color c = parseColor(args, 2);
                if (c != null) ThemeOverrides.put(key, c);
                return LuaValue.NIL;
            }
        });
        g.set("theme", theme);

        LuaTable panels = new LuaTable();
        panels.set("register", new OneArgFunction() {
            @Override public LuaValue call(LuaValue opts) {
                if (opts == null || !opts.istable()) return LuaValue.NIL;
                LuaThemePanel p = new LuaThemePanel();
                LuaValue n = opts.get("name");
                if (n.isstring()) p.name = n.tojstring();
                LuaValue lines = opts.get("lines");
                if (lines.istable()) {
                    LuaTable lt = lines.checktable();
                    for (int i = 1; i <= lt.length(); i++) {
                        LuaValue v = lt.get(i);
                        if (!v.istable()) continue;
                        LuaThemePanel.Line line = new LuaThemePanel.Line();
                        LuaValue type = v.get("type"); if (type.isstring()) line.type = type.tojstring();
                        LuaValue text = v.get("text"); if (text.isstring()) line.text = text.tojstring();
                        LuaValue action = v.get("action"); if (action.isstring()) line.action = action.tojstring();
                        p.lines.add(line);
                    }
                }
                customPanels.add(p);
                return LuaValue.NIL;
            }
        });
        g.set("panels", panels);

        LuaTable ui = new LuaTable();
        ui.set("set_clickgui", new OneArgFunction() {
            @Override public LuaValue call(LuaValue v) {
                if (v != null && v.istable()) customClickGui = v.checktable();
                return LuaValue.NIL;
            }
        });
        ui.set("clear_clickgui", new ZeroArgFunction() {
            @Override public LuaValue call() { customClickGui = null; return LuaValue.NIL; }
        });
        ui.set("has_clickgui", new ZeroArgFunction() {
            @Override public LuaValue call() { return LuaValue.valueOf(customClickGui != null); }
        });
        g.set("ui", ui);
    }

    private Globals sandboxedGlobals() {
        Globals g = new Globals();
        g.load(new JseBaseLib());
        g.load(new PackageLib());
        g.load(new Bit32Lib());
        g.load(new TableLib());
        g.load(new StringLib());
        g.load(new JseMathLib());
        g.set("dofile", LuaValue.NIL); g.set("loadfile", LuaValue.NIL); g.set("load", LuaValue.NIL);
        g.set("require", LuaValue.NIL); g.set("os", LuaValue.NIL); g.set("io", LuaValue.NIL);
        g.set("luajava", LuaValue.NIL); g.set("debug", LuaValue.NIL);
        LuaValue pkg = g.get("package");
        if (pkg != null && !pkg.isnil()) { pkg.set("loadlib", LuaValue.NIL); pkg.set("path", LuaValue.NIL); pkg.set("cpath", LuaValue.NIL); }
        LoadState.install(g); LuaC.install(g);
        g.set("load", LuaValue.NIL); g.set("require", LuaValue.NIL);
        return g;
    }

    private static Color parseColor(Varargs args, int start) {
        LuaValue a = args.arg(start);
        if (a.isstring()) {
            String s = a.tojstring().trim();
            try {
                if (s.startsWith("#")) s = s.substring(1);
                if (s.length() == 6) {
                    int rgb = Integer.parseInt(s, 16);
                    return new Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255);
                }
                if (s.length() == 8) {
                    long v = Long.parseLong(s, 16);
                    return new Color((int)((v >> 16) & 0xFF), (int)((v >> 8) & 0xFF), (int)(v & 0xFF), (int)((v >> 24) & 0xFF));
                }
            } catch (Exception ignored) {}
            return null;
        }
        if (a.isnumber() && args.arg(start+1).isnumber() && args.arg(start+2).isnumber()) {
            int r = clamp(a.toint()); int gg = clamp(args.arg(start+1).toint()); int b = clamp(args.arg(start+2).toint());
            int al = args.arg(start+3).isnumber() ? clamp(args.arg(start+3).toint()) : 255;
            return new Color(r, gg, b, al);
        }
        return null;
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }
    private static String stripExt(String n) { return n.toLowerCase(Locale.ROOT).endsWith(".lua") ? n.substring(0,n.length()-4) : n; }
    private static String root(Throwable t) { Throwable r=t; while(r.getCause()!=null && r.getCause()!=r) r=r.getCause(); return r.getMessage()==null?r.getClass().getSimpleName():r.getMessage(); }
}
