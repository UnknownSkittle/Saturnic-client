package me.unknownskittle.saturnic.impl.gui.theme;

import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.impl.client.ClientBranding;
import me.unknownskittle.saturnic.impl.gui.Theme;
import me.unknownskittle.saturnic.impl.gui.UiScale;
import net.minecraft.client.gui.GuiGraphics;
import org.luaj.vm2.*;
import org.luaj.vm2.lib.*;

import java.awt.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;

public final class LuaClickGuiBridge {
    private LuaClickGuiBridge() {}

    public static boolean render(LuaTable gui, GuiGraphics g, int mouseX, int mouseY) {
        LuaValue fn = gui.get("render");
        if (fn == null || fn.isnil() || !fn.isfunction()) return false;
        try {
            fn.call(buildCtx(g, mouseX, mouseY));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean callMouse(LuaTable gui, String name, GuiGraphics g, int mouseX, int mouseY, int buttonOrAmount) {
        LuaValue fn = gui.get(name);
        if (fn == null || fn.isnil() || !fn.isfunction()) return false;
        try {
            LuaValue r = fn.invoke(new LuaValue[]{buildCtx(g, mouseX, mouseY), LuaValue.valueOf(mouseX), LuaValue.valueOf(mouseY), LuaValue.valueOf(buttonOrAmount)}).arg1();
            return r.isboolean() && r.toboolean();
        } catch (Throwable t) { return false; }
    }

    public static boolean callKey(LuaTable gui, GuiGraphics g, int mouseX, int mouseY, int key, int scan, int mods) {
        LuaValue fn = gui.get("keyPressed");
        if (fn == null || fn.isnil() || !fn.isfunction()) return false;
        try {
            LuaValue r = fn.invoke(new LuaValue[]{buildCtx(g, mouseX, mouseY), LuaValue.valueOf(key), LuaValue.valueOf(scan), LuaValue.valueOf(mods)}).arg1();
            return r.isboolean() && r.toboolean();
        } catch (Throwable t) { return false; }
    }

    public static boolean callChar(LuaTable gui, GuiGraphics g, int mouseX, int mouseY, String ch) {
        LuaValue fn = gui.get("charTyped");
        if (fn == null || fn.isnil() || !fn.isfunction()) return false;
        try {
            LuaValue r = fn.call(buildCtx(g, mouseX, mouseY), LuaValue.valueOf(ch));
            return r.isboolean() && r.toboolean();
        } catch (Throwable t) { return false; }
    }

    public static void callInit(LuaTable gui) {
        LuaValue fn = gui.get("init");
        if (fn == null || fn.isnil() || !fn.isfunction()) return;
        try { fn.call(buildCtx(null, 0, 0)); } catch (Throwable ignored) {}
    }

    private static LuaTable buildCtx(GuiGraphics g, int mouseX, int mouseY) {
        LuaTable ctx = new LuaTable();
        ctx.set("mouseX", mouseX);
        ctx.set("mouseY", mouseY);
        ctx.set("width", UiScale.designWidth());
        ctx.set("height", UiScale.designHeight());
        ctx.set("theme", LuaThemeManager.get().getActive());

        ctx.set("fill", new VarArgFunction() {
            @Override public Varargs invoke(Varargs a) {
                if (g == null) return LuaValue.NIL;
                int x=a.arg(1).toint(), y=a.arg(2).toint(), w=a.arg(3).toint(), h=a.arg(4).toint();
                int col = parseColor(a,5, 0xFFFFFFFF);
                g.fill(x,y,x+w,y+h,col);
                return LuaValue.NIL;
            }
        });
        ctx.set("rect", new VarArgFunction() {
            @Override public Varargs invoke(Varargs a) {
                if (g == null) return LuaValue.NIL;
                int x=a.arg(1).toint(), y=a.arg(2).toint(), w=a.arg(3).toint(), h=a.arg(4).toint();
                int col = parseColor(a,5, 0xFFFFFFFF);
                // outline
                g.fill(x,y,x+w,y+1,col); g.fill(x,y+h-1,x+w,y+h,col); g.fill(x,y,x+1,y+h,col); g.fill(x+w-1,y,x+w,y+h,col);
                return LuaValue.NIL;
            }
        });
        ctx.set("text", new VarArgFunction() {
            @Override public Varargs invoke(Varargs a) {
                if (g == null) return LuaValue.NIL;
                String s = a.arg(1).isnil()?"":a.arg(1).tojstring();
                int x=a.arg(2).toint(), y=a.arg(3).toint();
                int col = parseColor(a,4, toRGBA(Theme.text()));
                boolean shadow = !a.arg(5).isboolean() || a.arg(5).toboolean();
                FONT_SERVICE.drawText(g, s, x, y, col, shadow);
                return LuaValue.NIL;
            }
        });
        ctx.set("textWidth", new OneArgFunction() {
            @Override public LuaValue call(LuaValue v) { return LuaValue.valueOf(FONT_SERVICE.getWidth(v.isnil()?"":v.tojstring())); }
        });
        ctx.set("logo", new VarArgFunction() {
            @Override public Varargs invoke(Varargs a) {
                if (g == null) return LuaValue.NIL;
                ClientBranding.drawLogo(g, a.arg(1).toint(), a.arg(2).toint(), a.arg(3).toint());
                return LuaValue.NIL;
            }
        });
        ctx.set("categories", new ZeroArgFunction() {
            @Override public LuaValue call() {
                LuaTable out = new LuaTable();
                int i = 1;
                for (FeatureCategory cat : FeatureCategory.getAll()) {
                    if ("hud".equalsIgnoreCase(cat.getName())) continue;
                    LuaTable c = new LuaTable();
                    c.set("name", cat.getName());
                    LuaTable feats = new LuaTable();
                    List<Feature> list = new ArrayList<>(FEATURE_SERVICE.getStorage().getByCategory(cat));
                    list.sort(Comparator.comparing(Feature::getName, String.CASE_INSENSITIVE_ORDER));
                    int j=1;
                    for (Feature f : list) {
                        LuaTable ft = new LuaTable();
                        ft.set("name", f.getName());
                        ft.set("description", f.getDescription() == null ? "" : f.getDescription());
                        ft.set("enabled", LuaValue.valueOf(f.isEnabled()));
                        feats.set(j++, ft);
                    }
                    c.set("features", feats);
                    out.set(i++, c);
                }
                return out;
            }
        });
        ctx.set("toggleFeature", new OneArgFunction() {
            @Override public LuaValue call(LuaValue name) {
                Feature f = FEATURE_SERVICE.getStorage().getByName(name.tojstring());
                if (f != null) f.toggle();
                return LuaValue.NIL;
            }
        });
        ctx.set("isFeatureEnabled", new OneArgFunction() {
            @Override public LuaValue call(LuaValue name) {
                Feature f = FEATURE_SERVICE.getStorage().getByName(name.tojstring());
                return LuaValue.valueOf(f != null && f.isEnabled());
            }
        });
        ctx.set("open", new OneArgFunction() {
            @Override public LuaValue call(LuaValue screen) {
                String s = screen.tojstring();
                MC.execute(() -> {
                    switch (s.toLowerCase()) {
                        case "scripts" -> MC.setScreen(SCRIPT_EDITOR_SCREEN);
                        case "settings" -> MC.setScreen(SETTINGS_SCREEN);
                        case "hud", "hudeditor" -> MC.setScreen(HUD_EDITOR_SCREEN);
                        default -> MC.setScreen(CLICK_GUI_SCREEN);
                    }
                });
                return LuaValue.NIL;
            }
        });
        ctx.set("command", new OneArgFunction() {
            @Override public LuaValue call(LuaValue cmd) {
                String c = cmd.tojstring();
                try { COMMAND_SERVICE.getSuggester().getDispatcher().execute(c, new me.unknownskittle.saturnic.api.model.command.CommandSource()); }
                catch (Exception ignored) {}
                return LuaValue.NIL;
            }
        });
        ctx.set("accent", colorTable(Theme.accent()));
        ctx.set("panel", colorTable(Theme.panelBg()));
        ctx.set("textColor", colorTable(Theme.text()));
        return ctx;
    }

    private static LuaTable colorTable(Color c) {
        LuaTable t = new LuaTable();
        t.set("r", c.getRed()); t.set("g", c.getGreen()); t.set("b", c.getBlue()); t.set("a", c.getAlpha());
        return t;
    }

    private static int parseColor(Varargs a, int idx, int def) {
        LuaValue v = a.arg(idx);
        if (v.isstring()) {
            String s = v.tojstring().trim();
            try {
                if (s.startsWith("#")) s = s.substring(1);
                if (s.length() == 6) {
                    int rgb = Integer.parseInt(s, 16);
                    return (0xFF<<24) | rgb;
                }
                if (s.length() == 8) {
                    long val = Long.parseLong(s, 16);
                    // AARRGGBB
                    return (int) val;
                }
            } catch (Exception ignored) {}
            return def;
        }
        if (v.isnumber()) {
            // either packed int or r,g,b,a
            if (a.arg(idx+1).isnumber() && a.arg(idx+2).isnumber()) {
                int r = clamp(v.toint()), gg = clamp(a.arg(idx+1).toint()), b = clamp(a.arg(idx+2).toint());
                int al = a.arg(idx+3).isnumber() ? clamp(a.arg(idx+3).toint()) : 255;
                return (al<<24)|(r<<16)|(gg<<8)|b;
            }
            return v.toint();
        }
        return def;
    }
    private static int clamp(int v){ return Math.max(0, Math.min(255,v)); }
}
