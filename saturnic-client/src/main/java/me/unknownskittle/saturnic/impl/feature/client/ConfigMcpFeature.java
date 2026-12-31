package me.unknownskittle.saturnic.impl.feature.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.Setting;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static me.unknownskittle.saturnic.api.SaturnicApi.CONFIG_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.FEATURE_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.LOGGER;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;
import static me.unknownskittle.saturnic.api.SaturnicApi.NAME;

/**
 * Exposes a local MCP (Model Context Protocol) server so AI tools - Claude Code,
 * Ollama clients, anything speaking MCP - can inspect and rewrite the client
 * configuration over HTTP (streamable transport, POST /mcp).
 *
 * Enable the feature to start the server, disable it to stop it.
 * Register with e.g.:  claude mcp add --transport http saturnic http://127.0.0.1:2847/mcp
 */
@RegisterFeature
public class ConfigMcpFeature extends Feature {

    public final IntSetting port = addSetting(new IntSetting("Port", 2847, 1024, 65535));
    public final BoolSetting allowWrite = addSetting(new BoolSetting("AllowWrite", true));

    private static final String MCP_PROTOCOL_VERSION = "2025-06-18";
    private static final long TICK_TIMEOUT_MILLIS = 5_000L;

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private HttpServer server;

    public ConfigMcpFeature() {
        super("ConfigMCP", "MCP server so AI tools can read/write the config.", FeatureCategory.of("Client"),
                "mcp", "configmcp");
    }

    @Override
    public void onEnable() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port.get()), 0);
            server.createContext("/mcp", this::handle);
            server.start();
            LOGGER.info(NAME + " MCP server listening on http://127.0.0.1:" + port.get() + "/mcp");
        } catch (IOException e) {
            LOGGER.error("Failed to start MCP server on port " + port.get(), e);
            server = null;
            toggle();
        }
    }

    @Override
    public void onDisable() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    // --------------------------------------------------------------- transport

    private void handle(HttpExchange exchange) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                // the streamable transport allows GET (SSE) and DELETE (session end);
                // we only answer simple request/response POSTs
                respond(exchange, 405, new JsonObject());
                return;
            }

            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (body.isBlank()) {
                respond(exchange, 400, error(null, -32700, "Parse error"));
                return;
            }

            JsonElement request = JsonParser.parseString(body);
            if (request.isJsonArray()) {
                // batch: answer every request in the batch
                JsonArray responses = new JsonArray();
                for (JsonElement element : request.getAsJsonArray()) {
                    JsonElement response = process(element.getAsJsonObject());
                    if (response != null) responses.add(response);
                }
                respond(exchange, responses.isEmpty() ? 202 : 200,
                        responses.isEmpty() ? null : responses);
                return;
            }

            JsonElement response = process(request.getAsJsonObject());
            respond(exchange, response == null ? 202 : 200, response);
        } catch (Exception e) {
            LOGGER.error("MCP request failed", e);
            respond(exchange, 500, error(null, -32603, "Internal error: " + e.getMessage()));
        }
    }

    /** Handles a single JSON-RPC message; returns null for notifications. */
    private JsonElement process(JsonObject message) throws Exception {
        String method = message.has("method") ? message.get("method").getAsString() : null;
        JsonElement id = message.has("id") ? message.get("id") : null;
        if (method == null) return null;

        JsonObject params = message.has("params") && message.get("params").isJsonObject()
                ? message.getAsJsonObject("params") : new JsonObject();

        // notifications get no response
        if (id == null || id.isJsonNull()) return null;

        switch (method) {
            case "initialize": {
                JsonObject result = new JsonObject();
                result.addProperty("protocolVersion", MCP_PROTOCOL_VERSION);
                JsonObject capabilities = new JsonObject();
                capabilities.add("tools", new JsonObject());
                result.add("capabilities", capabilities);
                JsonObject serverInfo = new JsonObject();
                serverInfo.addProperty("name", "saturnic-config");
                serverInfo.addProperty("version", "1.0.0");
                result.add("serverInfo", serverInfo);
                return success(id, result);
            }
            case "ping":
                return success(id, new JsonObject());
            case "tools/list":
                return success(id, toolsList());
            case "tools/call": {
                String tool = params.has("name") ? params.get("name").getAsString() : "";
                JsonObject args = params.has("arguments") && params.get("arguments").isJsonObject()
                        ? params.getAsJsonObject("arguments") : new JsonObject();
                return success(id, callTool(tool, args));
            }
            default:
                return error(id, -32601, "Method not found: " + method);
        }
    }

    // ------------------------------------------------------------------- tools

    private JsonObject toolsList() {
        JsonObject tools = new JsonObject();
        JsonArray list = new JsonArray();

        list.add(tool("list_features",
                "List every Saturnic feature with its enabled state, category and settings.",
                new JsonObject()));

        list.add(tool("get_feature",
                "Get one feature in detail: all settings with identifiers, types and current values.",
                stringProp("name", "Feature name, e.g. 'ESP'")));

        list.add(tool("set_enabled",
                "Enable or disable a feature (same as clicking it in the ClickGUI).",
                objectOf(stringProp("name", "Feature name"),
                        stringProp("enabled", "true or false"))));

        list.add(tool("set_setting",
                "Set one setting of a feature. Values: booleans as true/false, numbers as digits, "
                        + "enums by name, colors as #RRGGBB or #RRGGBBAA.",
                objectOf(stringProp("name", "Feature name"),
                        stringProp("setting", "Setting identifier, e.g. 'BoxColor'"),
                        stringProp("value", "New value"))));

        list.add(tool("list_configs",
                "List saved configuration profiles.",
                new JsonObject()));

        list.add(tool("save_config",
                "Save the current configuration as a named profile.",
                stringProp("name", "Profile name")));

        list.add(tool("load_config",
                "Load a named configuration profile (settings, keybinds and colors).",
                stringProp("name", "Profile name")));

        tools.add("tools", list);
        return tools;
    }

    private JsonObject callTool(String tool, JsonObject args) {
        if (!allowWrite.get() && !tool.equals("list_features") && !tool.equals("get_feature")
                && !tool.equals("list_configs")) {
            return toolResult("Write access is disabled (AllowWrite = false).", true);
        }

        try {
            switch (tool) {
                case "list_features":
                    return toolResult(gson.toJson(listFeatures()), false);

                case "get_feature": {
                    Feature feature = requireFeature(arg(args, "name"));
                    return toolResult(gson.toJson(featureJson(feature)), false);
                }

                case "set_enabled": {
                    Feature feature = requireFeature(arg(args, "name"));
                    boolean enabled = Boolean.parseBoolean(arg(args, "enabled"));
                    onClientThread(() -> feature.setEnabled(enabled));
                    return toolResult(feature.getName() + " is now " + (enabled ? "ON" : "OFF"), false);
                }

                case "set_setting": {
                    Feature feature = requireFeature(arg(args, "name"));
                    Setting<?> setting = feature.getSettingByName(arg(args, "setting"));
                    if (setting == null) {
                        return toolResult("Setting not found: " + arg(args, "setting"), true);
                    }
                    String value = arg(args, "value");
                    boolean ok = onClientThread(() -> applySetting(setting, value));
                    return ok
                            ? toolResult(feature.getName() + "." + setting.getIdentifier() + " = " + value, false)
                            : toolResult("Invalid value for " + setting.getIdentifier() + ": " + value, true);
                }

                case "list_configs":
                    return toolResult(gson.toJson(CONFIG_SERVICE.listConfigs()), false);

                case "save_config": {
                    String name = arg(args, "name");
                    onClientThread(() -> CONFIG_SERVICE.saveConfig(name,
                            me.unknownskittle.saturnic.api.core.config.ConfigMode.ALL));
                    return toolResult("Saved profile '" + name + "'", false);
                }

                case "load_config": {
                    String name = arg(args, "name");
                    onClientThread(() -> CONFIG_SERVICE.loadConfig(name,
                            me.unknownskittle.saturnic.api.core.config.ConfigMode.ALL));
                    return toolResult("Loaded profile '" + name + "'", false);
                }

                default:
                    return toolResult("Unknown tool: " + tool, true);
            }
        } catch (FeatureNotFound e) {
            return toolResult("Feature not found: " + e.name, true);
        } catch (Exception e) {
            return toolResult("Error: " + e.getMessage(), true);
        }
    }

    // ------------------------------------------------------------------ helpers

    private JsonArray listFeatures() {
        JsonArray array = new JsonArray();
        for (Feature feature : FEATURE_SERVICE.getStorage().getAll()) {
            array.add(featureJson(feature));
        }
        return array;
    }

    private JsonObject featureJson(Feature feature) {
        JsonObject json = new JsonObject();
        json.addProperty("name", feature.getName());
        json.addProperty("category", feature.getCategory().getName());
        json.addProperty("enabled", feature.isEnabled());
        json.addProperty("drawn", feature.isDrawn());

        JsonArray settings = new JsonArray();
        for (Setting<?> setting : feature.getSettings()) {
            JsonObject s = new JsonObject();
            s.addProperty("setting", setting.getIdentifier());
            s.addProperty("value", String.valueOf(setting.get()));
            settings.add(s);
        }
        json.add("settings", settings);
        return json;
    }

    private Feature requireFeature(String name) throws FeatureNotFound {
        Feature feature = FEATURE_SERVICE.getStorage().getByName(name);
        if (feature == null) {
            // be forgiving about case and aliases
            String needle = name.toLowerCase().replace(" ", "");
            feature = FEATURE_SERVICE.getStorage().getAll().stream()
                    .filter(f -> f.getName().toLowerCase().replace(" ", "").equals(needle)
                            || f.matches(needle))
                    .findFirst()
                    .orElse(null);
        }
        if (feature == null) throw new FeatureNotFound(name);
        return feature;
    }

    /**
     * Runs the mutation on the render thread (feature toggles may touch the world)
     * and waits for its result.
     */
    private boolean onClientThread(Runnable task) throws Exception {
        CompletableFuture<Void> future = new CompletableFuture<>();
        MC.execute(() -> {
            try {
                task.run();
                future.complete(null);
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            future.get(TICK_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            return true;
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception ex ? ex : e;
        } catch (TimeoutException e) {
            return false;
        }
    }

    /** Same parsing rules as the in-game {@code feature} command. */
    private static boolean applySetting(Setting<?> setting, String input) {
        input = input.trim();
        try {
            if (setting instanceof me.unknownskittle.saturnic.api.model.setting.BoolSetting boolSetting) {
                if (input.equalsIgnoreCase("toggle")) {
                    boolSetting.toggle();
                    return true;
                }
                if (input.equalsIgnoreCase("true") || input.equalsIgnoreCase("on") || input.equalsIgnoreCase("1")) {
                    boolSetting.set(true);
                    return true;
                }
                if (input.equalsIgnoreCase("false") || input.equalsIgnoreCase("off") || input.equalsIgnoreCase("0")) {
                    boolSetting.set(false);
                    return true;
                }
                return false;
            }
            if (setting instanceof me.unknownskittle.saturnic.api.model.setting.IntSetting intSetting) {
                intSetting.set(Integer.parseInt(input));
                return true;
            }
            if (setting instanceof me.unknownskittle.saturnic.api.model.setting.DoubleSetting doubleSetting) {
                doubleSetting.set(Double.parseDouble(input));
                return true;
            }
            if (setting instanceof me.unknownskittle.saturnic.api.model.setting.EnumSetting<?> enumSetting) {
                if (input.equalsIgnoreCase("cycle")) {
                    enumSetting.cycle(true);
                    return true;
                }
                if (input.equalsIgnoreCase("cycleback") || input.equalsIgnoreCase("back")) {
                    enumSetting.cycle(false);
                    return true;
                }
                return enumSetting.setByName(input);
            }
            if (setting instanceof me.unknownskittle.saturnic.api.model.setting.KeyBindSetting keyBind) {
                int code = me.unknownskittle.saturnic.api.util.KeyUtils.parseKey(input.toUpperCase());
                if (code == -1) return false;
                keyBind.set(code);
                return true;
            }
            if (setting instanceof me.unknownskittle.saturnic.api.model.setting.ColorSetting colorSetting) {
                String hex = input.startsWith("#") ? input.substring(1) : input;
                if (hex.length() != 6 && hex.length() != 8) return false;
                int r = Integer.parseInt(hex.substring(0, 2), 16);
                int g = Integer.parseInt(hex.substring(2, 4), 16);
                int b = Integer.parseInt(hex.substring(4, 6), 16);
                int a = hex.length() == 8 ? Integer.parseInt(hex.substring(6, 8), 16) : colorSetting.get().getAlpha();
                colorSetting.set(new java.awt.Color(r, g, b, a));
                return true;
            }
            if (setting instanceof me.unknownskittle.saturnic.api.model.setting.WhitelistSetting whitelist) {
                return whitelist.add(input);
            }
        } catch (Exception ignored) {
            return false;
        }
        return false;
    }

    private static String arg(JsonObject args, String key) {
        return args.has(key) ? args.get(key).getAsString() : "";
    }

    private static JsonObject stringProp(String name, String description) {
        JsonObject prop = new JsonObject();
        prop.addProperty("type", "string");
        prop.addProperty("description", description);
        JsonObject props = new JsonObject();
        props.add(name, prop);
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", props);
        schema.add("required", required(name));
        return schema;
    }

    private static JsonObject objectOf(JsonObject... schemas) {
        JsonObject props = new JsonObject();
        JsonArray required = new JsonArray();
        for (JsonObject schema : schemas) {
            for (var entry : schema.getAsJsonObject("properties").entrySet()) {
                props.add(entry.getKey(), entry.getValue());
            }
            for (JsonElement element : schema.getAsJsonArray("required")) {
                required.add(element);
            }
        }
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", props);
        schema.add("required", required);
        return schema;
    }

    private static JsonArray required(String... names) {
        JsonArray array = new JsonArray();
        for (String name : names) array.add(name);
        return array;
    }

    private static JsonObject tool(String name, String description, JsonObject schema) {
        JsonObject tool = new JsonObject();
        tool.addProperty("name", name);
        tool.addProperty("description", description);
        tool.add("inputSchema", schema);
        return tool;
    }

    private static JsonObject toolResult(String text, boolean error) {
        JsonObject result = new JsonObject();
        JsonArray content = new JsonArray();
        JsonObject part = new JsonObject();
        part.addProperty("type", "text");
        part.addProperty("text", text);
        content.add(part);
        result.add("content", content);
        result.addProperty("isError", error);
        return result;
    }

    private static JsonObject success(JsonElement id, JsonObject result) {
        JsonObject message = new JsonObject();
        message.addProperty("jsonrpc", "2.0");
        message.add("id", id);
        message.add("result", result);
        return message;
    }

    private static JsonObject error(JsonElement id, int code, String message) {
        JsonObject fault = new JsonObject();
        fault.addProperty("code", code);
        fault.addProperty("message", message);
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        if (id != null) response.add("id", id);
        response.add("error", fault);
        return response;
    }

    private static void respond(HttpExchange exchange, int status, JsonElement body) throws IOException {
        byte[] bytes = body == null ? new byte[0] : body.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("MCP-Protocol-Version", MCP_PROTOCOL_VERSION);
        if (bytes.length == 0) {
            exchange.sendResponseHeaders(status, -1);
        } else {
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
        exchange.close();
    }

    private static final class FeatureNotFound extends Exception {
        final String name;

        FeatureNotFound(String name) {
            super("Feature not found: " + name);
            this.name = name;
        }
    }
}
