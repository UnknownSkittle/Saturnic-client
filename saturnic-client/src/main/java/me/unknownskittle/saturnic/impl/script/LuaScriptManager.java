package me.unknownskittle.saturnic.impl.script;

import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.EventPriority;
import me.unknownskittle.saturnic.api.event.impl.PacketReceiveEvent;
import me.unknownskittle.saturnic.api.event.impl.PacketSendEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.event.impl.Render2DEvent;
import me.unknownskittle.saturnic.api.event.impl.Render3DEvent;

import java.awt.Desktop;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public final class LuaScriptManager {

    private static final LuaScriptManager INSTANCE = new LuaScriptManager();
    public static LuaScriptManager get() { return INSTANCE; }

    private final List<LuaScript> scripts = new ArrayList<>();
    private final Map<String, ScriptFeature> features = new HashMap<>();
    private boolean initialized = false;
    private boolean discovered = false;

    private LuaScriptManager() {}

    /** Discover scripts and register real Feature modules. Call before loadFeatures(). */
    public synchronized void discoverAndRegister() {
        if (discovered) return;
        discovered = true;
        ensureDir();
        scanAndRegister();
        LOGGER.info("LuaScriptManager discovered {} script modules", scripts.size());
    }

    /** Start event bridge. Call after client init. */
    public void init() {
        if (initialized) return;
        initialized = true;
        EVENT_SERVICE.register(this);
        ensureDir();
        if (!discovered) discoverAndRegister();
    }

    public Path getScriptsDir() {
        return CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("scripts");
    }

    public void ensureDir() {
        try { Files.createDirectories(getScriptsDir()); } catch (Exception ignored) {}
    }

    public synchronized List<LuaScript> getScripts() {
        return new ArrayList<>(scripts);
    }

    public synchronized void reloadScripts() {
        // Back-compat: full rescan
        scanAndRegister();
    }

    public synchronized void reloadAll() {
        scanAndRegister();
        CHAT_SERVICE.sendRaw("§a[Lua] Reloaded scripts (" + scripts.size() + " found).");
    }

    private synchronized void scanAndRegister() {
        ensureDir();

        // Disable/unregister old script features
        for (ScriptFeature f : new ArrayList<>(features.values())) {
            try {
                if (f.isEnabled()) f.setEnabled(false);
            } catch (Exception ignored) {}
            try { FEATURE_SERVICE.unregisterFeature(f); } catch (Exception ignored) {}
        }
        features.clear();
        scripts.clear();

        try (Stream<Path> stream = Files.list(getScriptsDir())) {
            stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".lua"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(p -> {
                        try {
                            LuaScript script = new LuaScript(p);
                            script.probe(); // collect metadata/settings safely
                            ScriptFeature feature = new ScriptFeature(script);
                            scripts.add(script);
                            features.put(script.getName().toLowerCase(Locale.ROOT), feature);
                            FEATURE_SERVICE.registerFeature(feature);
                        } catch (Throwable t) {
                            LOGGER.error("Failed to register lua script " + p, t);
                        }
                    });
        } catch (Exception e) {
            if (MC != null) CHAT_SERVICE.sendRaw("§c[Lua] Failed to scan scripts folder: " + e.getMessage());
        }
    }

    public synchronized void toggle(LuaScript script) {
        if (script == null) return;
        ScriptFeature f = features.get(script.getName().toLowerCase(Locale.ROOT));
        if (f != null) {
            f.toggle();
            CHAT_SERVICE.sendRaw("§7[Lua] " + script.getName() + (f.isEnabled() ? " §aenabled" : " §cdisabled"));
            if (!f.isEnabled() && script.getLastError() != null && !script.getLastError().isEmpty()) {
                CHAT_SERVICE.sendRaw("§c[Lua] Last error: " + script.getLastError());
            }
        }
    }

    public void openFolder() {
        ensureDir();
        try {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(getScriptsDir().toFile());
            else CHAT_SERVICE.sendRaw("§c[Lua] Desktop.open not supported. Folder: " + getScriptsDir().toAbsolutePath());
        } catch (Exception e) {
            CHAT_SERVICE.sendRaw("§c[Lua] Failed to open folder: " + e.getMessage());
        }
    }

    private List<LuaScript> enabledScripts() {
        List<LuaScript> copy;
        synchronized (this) { copy = new ArrayList<>(scripts); }
        copy.removeIf(s -> s == null || !s.isEnabled() || s.getFeature() == null || !s.getFeature().isEnabled());
        return copy;
    }

    @SubscribeEvent public void onTick(PreTickEvent event) {
        for (LuaScript s : enabledScripts()) { s.callHandlerSafe("onTick"); s.callHandlerSafe("tick"); s.callHandlerSafe("onUpdate"); }
    }
    @SubscribeEvent public void onRender2D(Render2DEvent event) {
        for (LuaScript s : enabledScripts()) { s.callHandlerSafe("onRender2D"); s.callHandlerSafe("render2d"); }
    }
    @SubscribeEvent public void onRender3D(Render3DEvent event) {
        for (LuaScript s : enabledScripts()) { s.callHandlerSafe("onRender3D"); s.callHandlerSafe("render3d"); }
    }
    @SubscribeEvent(priority = EventPriority.HIGH) public void onPacketSend(PacketSendEvent event) {
        for (LuaScript s : enabledScripts()) s.onPacketSend(event);
    }
    @SubscribeEvent(priority = EventPriority.HIGH) public void onPacketReceive(PacketReceiveEvent event) {
        for (LuaScript s : enabledScripts()) s.onPacketReceive(event);
    }
}
