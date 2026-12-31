package me.unknownskittle.saturnic.impl.script;

import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.PacketSendEvent;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.Setting;
import org.luaj.vm2.*;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.lib.jse.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public class LuaScript {
    public final String name;
    public final Path path;
    private String displayName;
    private String description = "";
    private ScriptFeature feature;
    private boolean runtimeEnabled;
    private Globals globals;
    private final Map<String, LuaFunction> handlers = new ConcurrentHashMap<>();
    private final List<ScriptSetting> settings = new ArrayList<>(); // metadata/debug
    private final Map<String, Setting<?>> featureSettings = new LinkedHashMap<>();
    private String lastError = "";

    public LuaScript(Path path) {
        this.path = path;
        String fn = path.getFileName().toString();
        this.name = fn.toLowerCase(Locale.ROOT).endsWith(".lua") ? fn.substring(0, fn.length() - 4) : fn;
        this.displayName = this.name;
    }

    public String getName() { return name; }
    public String getDisplayName() { return displayName == null || displayName.isBlank() ? name : displayName; }
    public String getDescription() { return description; }
    public boolean isEnabled() { return feature != null ? feature.isEnabled() : runtimeEnabled; }
    public Path getPath() { return path; }
    public String getLastError() { return lastError; }
    public List<ScriptSetting> getSettings() { return settings; }
    public ScriptFeature getFeature() { return feature; }
    public void bindFeature(ScriptFeature feature) {
        this.feature = feature;
        attachDeclaredSettingsToFeature();
    }

    public void attachDeclaredSettingsToFeature() {
        if (feature == null) return;
        for (ScriptSetting ss : settings) {
            if (featureSettings.containsKey(ss.name)) continue;
            if (ss.type == ScriptSetting.Type.BOOL) {
                BoolSetting s = feature.addSetting(new BoolSetting(ss.name, ss.boolValue));
                featureSettings.put(ss.name, s);
            } else if (ss.type == ScriptSetting.Type.NUMBER) {
                DoubleSetting s = feature.addSetting(new DoubleSetting(ss.name, ss.numberValue, ss.min, ss.max));
                featureSettings.put(ss.name, s);
            }
            // STRING/MODE not mapped to native Setting types yet
        }
    }

    /** Probe load: runs top-level chunk to collect metadata/settings, then unloads runtime. */
    public void probe() {
        runtimeEnabled = false;
        handlers.clear();
        lastError = "";
        try {
            globals = sandboxedGlobals();
            installApi();
            String source = Files.readString(path, StandardCharsets.UTF_8);
            LuaValue chunk = globals.load(source, "@" + name);
            chunk.call();
            // keep declared settings/metadata; unload runtime handlers/state
        } catch (Throwable t) {
            lastError = rootMessage(t);
        } finally {
            globals = null;
            handlers.clear();
            runtimeEnabled = false;
        }
    }

    public void enableRuntime() {
        if (runtimeEnabled) return;
        runtimeEnabled = true;
        handlers.clear();
        lastError = "";
        try {
            globals = sandboxedGlobals();
            installApi();
            String source = Files.readString(path, StandardCharsets.UTF_8);
            LuaValue chunk = globals.load(source, "@" + name);
            chunk.call();
            callHandlerSafe("onEnable");
        } catch (Throwable t) {
            lastError = rootMessage(t);
            CHAT_SERVICE.sendRaw("§c[Lua] " + name + ": " + lastError);
            runtimeEnabled = false;
            globals = null;
            handlers.clear();
            // disable feature to reflect failure
            if (feature != null && feature.isEnabled()) {
                // avoid recursion by just leaving it; manager/user sees error
            }
        }
    }

    public void disableRuntime() {
        if (!runtimeEnabled && globals == null) return;
        callHandlerSafe("onDisable");
        runtimeEnabled = false;
        handlers.clear();
        globals = null;
    }

    // Back-compat for old manager calls
    public void setEnabled(boolean enabled) {
        if (feature != null) feature.setEnabled(enabled);
    }
    public void reload() {
        if (feature != null && feature.isEnabled()) {
            disableRuntime();
            enableRuntime();
        } else {
            probe();
        }
    }
    public void unload() { disableRuntime(); }
    public void load() { enableRuntime(); }

    private Globals sandboxedGlobals() {
        Globals g = new Globals();
        g.load(new JseBaseLib());
        g.load(new PackageLib());
        g.load(new Bit32Lib());
        g.load(new TableLib());
        g.load(new StringLib());
        g.load(new CoroutineLib());
        g.load(new JseMathLib());

        g.set("dofile", LuaValue.NIL);
        g.set("loadfile", LuaValue.NIL);
        g.set("load", LuaValue.NIL);
        g.set("collectgarbage", LuaValue.NIL);
        LuaValue pkg = g.get("package");
        if (pkg != null && !pkg.isnil()) {
            pkg.set("loadlib", LuaValue.NIL);
            pkg.set("searchpath", LuaValue.NIL);
            pkg.set("cpath", LuaValue.NIL);
            pkg.set("path", LuaValue.NIL);
            pkg.set("preload", new LuaTable());
            pkg.set("loaded", new LuaTable());
        }
        g.set("os", LuaValue.NIL);
        g.set("io", LuaValue.NIL);
        g.set("luajava", LuaValue.NIL);
        g.set("debug", LuaValue.NIL);
        g.set("require", LuaValue.NIL);

        LoadState.install(g);
        LuaC.install(g);
        g.set("load", LuaValue.NIL);
        g.set("loadfile", LuaValue.NIL);
        g.set("dofile", LuaValue.NIL);
        g.set("require", LuaValue.NIL);
        return g;
    }

    private void installApi() {
        LuaTable events = new LuaTable();
        events.set("on", new TwoArgFunction() {
            @Override public LuaValue call(LuaValue name, LuaValue fn) {
                if (name.isstring() && fn.isfunction()) {
                    handlers.put(name.tojstring().toLowerCase(Locale.ROOT), (LuaFunction) fn);
                }
                return LuaValue.NIL;
            }
        });
        globals.set("events", events);

        LuaTable client = new LuaTable();
        client.set("log", new OneArgFunction() {
            @Override public LuaValue call(LuaValue msg) { CHAT_SERVICE.sendRaw("§7[Lua:" + name + "] §f" + safeString(msg)); return LuaValue.NIL; }
        });
        client.set("chat", new OneArgFunction() {
            @Override public LuaValue call(LuaValue msg) { if (MC.getConnection() != null && msg.isstring()) MC.getConnection().sendChat(msg.tojstring()); return LuaValue.NIL; }
        });
        client.set("command", new OneArgFunction() {
            @Override public LuaValue call(LuaValue msg) {
                if (msg.isstring()) {
                    String cmd = msg.tojstring();
                    try { COMMAND_SERVICE.getSuggester().getDispatcher().execute(cmd, new me.unknownskittle.saturnic.api.model.command.CommandSource()); }
                    catch (Exception e) { CHAT_SERVICE.sendRaw("§c[Lua] command error: " + e.getMessage()); }
                }
                return LuaValue.NIL;
            }
        });
        client.set("name", LuaValue.valueOf(name));
        client.set("toggleModule", new OneArgFunction() {
            @Override public LuaValue call(LuaValue n) {
                if (!n.isstring()) return LuaValue.FALSE;
                var f = FEATURE_SERVICE.getStorage().getByName(n.tojstring());
                if (f == null) return LuaValue.FALSE;
                f.toggle(); return LuaValue.TRUE;
            }
        });
        client.set("isModuleEnabled", new OneArgFunction() {
            @Override public LuaValue call(LuaValue n) {
                if (!n.isstring()) return LuaValue.FALSE;
                var f = FEATURE_SERVICE.getStorage().getByName(n.tojstring());
                return LuaValue.valueOf(f != null && f.isEnabled());
            }
        });
        globals.set("client", client);

        LuaTable modules = new LuaTable();
        modules.set("list", new ZeroArgFunction() {
            @Override public LuaValue call() {
                LuaTable t = new LuaTable();
                int i = 1;
                for (var f : FEATURE_SERVICE.getStorage().getAll()) { t.set(i++, LuaValue.valueOf(f.getName())); }
                return t;
            }
        });
        modules.set("toggle", new OneArgFunction() {
            @Override public LuaValue call(LuaValue n) {
                if (!n.isstring()) return LuaValue.FALSE;
                var f = FEATURE_SERVICE.getStorage().getByName(n.tojstring());
                if (f == null) return LuaValue.FALSE;
                f.toggle(); return LuaValue.valueOf(f.isEnabled());
            }
        });
        modules.set("setEnabled", new TwoArgFunction() {
            @Override public LuaValue call(LuaValue n, LuaValue v) {
                if (!n.isstring() || !v.isboolean()) return LuaValue.FALSE;
                var f = FEATURE_SERVICE.getStorage().getByName(n.tojstring());
                if (f == null) return LuaValue.FALSE;
                f.setEnabled(v.toboolean()); return LuaValue.TRUE;
            }
        });
        modules.set("isEnabled", new OneArgFunction() {
            @Override public LuaValue call(LuaValue n) {
                if (!n.isstring()) return LuaValue.FALSE;
                var f = FEATURE_SERVICE.getStorage().getByName(n.tojstring());
                return LuaValue.valueOf(f != null && f.isEnabled());
            }
        });
        modules.set("getSetting", new TwoArgFunction() {
            @Override public LuaValue call(LuaValue mod, LuaValue set) {
                if (!mod.isstring() || !set.isstring()) return LuaValue.NIL;
                var f = FEATURE_SERVICE.getStorage().getByName(mod.tojstring());
                if (f == null) return LuaValue.NIL;
                Setting<?> s = f.getSettingByName(set.tojstring());
                if (s == null) return LuaValue.NIL;
                if (s instanceof BoolSetting b) return LuaValue.valueOf(b.get());
                if (s instanceof IntSetting i) return LuaValue.valueOf(i.get());
                if (s instanceof DoubleSetting d) return LuaValue.valueOf(d.get());
                if (s instanceof EnumSetting<?> e) return LuaValue.valueOf(String.valueOf(e.get()));
                return LuaValue.valueOf(String.valueOf(s.get()));
            }
        });
        modules.set("setSetting", new ThreeArgFunction() {
            @Override public LuaValue call(LuaValue mod, LuaValue set, LuaValue val) {
                if (!mod.isstring() || !set.isstring()) return LuaValue.FALSE;
                var f = FEATURE_SERVICE.getStorage().getByName(mod.tojstring());
                if (f == null) return LuaValue.FALSE;
                Setting<?> s = f.getSettingByName(set.tojstring());
                if (s == null) return LuaValue.FALSE;
                try {
                    if (s instanceof BoolSetting b && val.isboolean()) { b.set(val.toboolean()); return LuaValue.TRUE; }
                    if (s instanceof IntSetting i && val.isnumber()) { i.set(val.toint()); return LuaValue.TRUE; }
                    if (s instanceof DoubleSetting d && val.isnumber()) { d.set(val.todouble()); return LuaValue.TRUE; }
                    // Enum/string custom settings not mapped yet.
                } catch (Exception ignored) {}
                return LuaValue.FALSE;
            }
        });
        globals.set("modules", modules);

        LuaTable player = new LuaTable();
        player.set("isInGame", new ZeroArgFunction() { @Override public LuaValue call() { return LuaValue.valueOf(MC.player != null && MC.level != null); } });
        player.set("getPos", new ZeroArgFunction() { @Override public LuaValue call() {
            LuaTable t = new LuaTable();
            if (MC.player == null) { t.set("x",0); t.set("y",0); t.set("z",0); return t; }
            t.set("x", LuaValue.valueOf(MC.player.getX())); t.set("y", LuaValue.valueOf(MC.player.getY())); t.set("z", LuaValue.valueOf(MC.player.getZ())); return t;
        }});
        player.set("getYaw", new ZeroArgFunction() { @Override public LuaValue call() { return LuaValue.valueOf(MC.player == null ? 0f : MC.player.getYRot()); } });
        player.set("getPitch", new ZeroArgFunction() { @Override public LuaValue call() { return LuaValue.valueOf(MC.player == null ? 0f : MC.player.getXRot()); } });
        player.set("setYaw", new OneArgFunction() { @Override public LuaValue call(LuaValue v) { if (MC.player != null && v.isnumber()) MC.player.setYRot(v.tofloat()); return LuaValue.NIL; } });
        player.set("setPitch", new OneArgFunction() { @Override public LuaValue call(LuaValue v) { if (MC.player != null && v.isnumber()) MC.player.setXRot(v.tofloat()); return LuaValue.NIL; } });
        player.set("jump", new ZeroArgFunction() { @Override public LuaValue call() { if (MC.player != null && MC.player.onGround()) MC.player.jumpFromGround(); return LuaValue.NIL; } });
        player.set("swing", new ZeroArgFunction() { @Override public LuaValue call() { if (MC.player != null) MC.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND); return LuaValue.NIL; } });
        player.set("getHealth", new ZeroArgFunction() { @Override public LuaValue call() { return LuaValue.valueOf(MC.player == null ? 0f : MC.player.getHealth()); } });
        player.set("getName", new ZeroArgFunction() { @Override public LuaValue call() { return LuaValue.valueOf(MC.player == null ? "" : MC.player.getGameProfile().name()); } });
        globals.set("player", player);

        LuaTable world = new LuaTable();
        world.set("isLoaded", new ZeroArgFunction() { @Override public LuaValue call() { return LuaValue.valueOf(MC.level != null); } });
        world.set("getDimension", new ZeroArgFunction() { @Override public LuaValue call() { return LuaValue.valueOf(MC.level == null ? "unknown" : MC.level.dimension().toString()); } });
        world.set("getBlock", new ThreeArgFunction() { @Override public LuaValue call(LuaValue x, LuaValue y, LuaValue z) {
            if (MC.level == null || !x.isnumber() || !y.isnumber() || !z.isnumber()) return LuaValue.valueOf("unknown");
            var pos = new net.minecraft.core.BlockPos(x.toint(), y.toint(), z.toint());
            return LuaValue.valueOf(String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(MC.level.getBlockState(pos).getBlock())));
        }});
        globals.set("world", world);

        LuaTable settingsTable = new LuaTable();
        settingsTable.set("bool", new TwoArgFunction() { @Override public LuaValue call(LuaValue name, LuaValue def) {
            String n = safeString(name); ScriptSetting s = findSetting(n);
            if (s == null) { s = new ScriptSetting(n, def.isboolean() && def.toboolean()); settings.add(s); ensureFeatureBoolSetting(n, s.boolValue); }
            return LuaValue.valueOf(getFeatureBool(n, s.boolValue));
        }});
        settingsTable.set("number", new VarArgFunction() { @Override public Varargs invoke(Varargs args) {
            String n = safeString(args.arg(1)); double def = args.arg(2).isnumber()?args.arg(2).todouble():0; double min = args.arg(3).isnumber()?args.arg(3).todouble():0; double max = args.arg(4).isnumber()?args.arg(4).todouble():100;
            ScriptSetting s = findSetting(n); if (s == null) { s = new ScriptSetting(n, def, min, max); settings.add(s); ensureFeatureNumberSetting(n, def, min, max); }
            return LuaValue.valueOf(getFeatureNumber(n, def));
        }});
        settingsTable.set("string", new TwoArgFunction() { @Override public LuaValue call(LuaValue name, LuaValue def) {
            String n = safeString(name); ScriptSetting s = findSetting(n); if (s == null) { s = new ScriptSetting(n, def.isstring()?def.tojstring():""); settings.add(s); }
            return LuaValue.valueOf(s.stringValue == null ? "" : s.stringValue);
        }});
        globals.set("settings", settingsTable);

        LuaTable module = new LuaTable();
        module.set("register", new OneArgFunction() { @Override public LuaValue call(LuaValue opts) {
            if (opts != null && opts.istable()) {
                LuaValue n = opts.get("name"); LuaValue d = opts.get("description");
                if (n.isstring()) displayName = n.tojstring();
                if (d.isstring()) description = d.tojstring();
            }
            return LuaValue.NIL;
        }});
        globals.set("module", module);
    }

    private void ensureFeatureBoolSetting(String name, boolean def) {
        if (feature == null || featureSettings.containsKey(name)) return;
        BoolSetting s = feature.addSetting(new BoolSetting(name, def));
        featureSettings.put(name, s);
    }
    private void ensureFeatureNumberSetting(String name, double def, double min, double max) {
        if (feature == null || featureSettings.containsKey(name)) return;
        // use DoubleSetting for simplicity
        DoubleSetting s = feature.addSetting(new DoubleSetting(name, def, min, max));
        featureSettings.put(name, s);
    }
    private boolean getFeatureBool(String name, boolean def) {
        Setting<?> s = featureSettings.get(name);
        if (s instanceof BoolSetting b) return b.get();
        ScriptSetting ss = findSetting(name); return ss != null ? ss.boolValue : def;
    }
    private double getFeatureNumber(String name, double def) {
        Setting<?> s = featureSettings.get(name);
        if (s instanceof DoubleSetting d) return d.get();
        ScriptSetting ss = findSetting(name); return ss != null ? ss.numberValue : def;
    }

    public ScriptSetting findSetting(String name) {
        for (ScriptSetting s : settings) if (s.name.equalsIgnoreCase(name)) return s;
        return null;
    }

    private LuaFunction resolveHandler(String name) {
        LuaFunction f = handlers.get(name.toLowerCase(Locale.ROOT));
        if (f != null) return f;
        if (globals == null) return null;
        LuaValue v = globals.get(name);
        if (v.isfunction()) return (LuaFunction) v;
        if (name.equals("tick")) return resolveHandler("onTick");
        if (name.equals("render2d")) return resolveHandler("onRender2D");
        if (name.equals("render3d")) return resolveHandler("onRender3D");
        if (name.equals("packet_send")) return resolveHandler("onPacketSend");
        if (name.equals("packet_receive")) return resolveHandler("onPacketReceive");
        return null;
    }

    public void callHandlerSafe(String name, LuaValue... args) {
        if (!runtimeEnabled || globals == null) return;
        LuaFunction fn = resolveHandler(name);
        if (fn == null) return;
        try {
            if (args == null || args.length == 0) fn.call();
            else if (args.length == 1) fn.call(args[0]);
            else fn.invoke(LuaValue.varargsOf(args));
        } catch (Throwable t) {
            lastError = rootMessage(t);
            CHAT_SERVICE.sendRaw("§c[Lua] " + this.name + " (" + name + "): " + lastError);
        }
    }

    public void onPacketSend(PacketSendEvent event) {
        if (!runtimeEnabled || globals == null || event == null) return;
        LuaFunction fn = resolveHandler("packet_send");
        if (fn == null) fn = resolveHandler("onPacketSend");
        if (fn == null) return;
        try { fn.call(packetTable(event.getPacket(), () -> event.cancel())); }
        catch (Throwable t) { lastError = rootMessage(t); CHAT_SERVICE.sendRaw("§c[Lua] " + name + " (packet_send): " + lastError); }
    }

    public void onPacketReceive(PacketReceiveEvent event) {
        if (!runtimeEnabled || globals == null || event == null) return;
        LuaFunction fn = resolveHandler("packet_receive");
        if (fn == null) fn = resolveHandler("onPacketReceive");
        if (fn == null) return;
        try { fn.call(packetTable(event.getPacket(), () -> event.cancel())); }
        catch (Throwable t) { lastError = rootMessage(t); CHAT_SERVICE.sendRaw("§c[Lua] " + name + " (packet_receive): " + lastError); }
    }

    private LuaTable packetTable(Object packet, Runnable cancel) {
        LuaTable t = new LuaTable();
        t.set("name", LuaValue.valueOf(packet == null ? "null" : packet.getClass().getSimpleName()));
        t.set("class", LuaValue.valueOf(packet == null ? "null" : packet.getClass().getName()));
        t.set("cancel", new ZeroArgFunction() { @Override public LuaValue call() { cancel.run(); return LuaValue.NIL; } });
        return t;
    }

    private static String safeString(LuaValue v) {
        if (v == null || v.isnil()) return "";
        if (v.isstring()) return v.tojstring();
        return v.toString();
    }

    private static String rootMessage(Throwable t) {
        Throwable r = t;
        while (r.getCause() != null && r.getCause() != r) r = r.getCause();
        String msg = r.getMessage();
        return (msg == null || msg.isBlank()) ? r.getClass().getSimpleName() : msg;
    }
}
