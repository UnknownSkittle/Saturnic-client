package me.unknownskittle.saturnic.impl.feature.client;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.Filter;
import com.sun.net.httpserver.HttpContext;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.core.config.ConfigService;
import me.unknownskittle.saturnic.api.core.config.ConfigMode;
import me.unknownskittle.saturnic.api.SaturnicApi;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import me.unknownskittle.saturnic.impl.feature.client.ConfigMcpFeature;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import me.unknownskittle.saturnic.api.util.entity.TargetUtils;
import me.unknownskittle.saturnic.api.util.RotationUtils;
import me.unknownskittle.saturnic.api.core.rotation.model.RotationRequest;
import static me.unknownskittle.saturnic.api.util.RotationUtils.getYRotToVec;
import static me.unknownskittle.saturnic.api.util.RotationUtils.getXRotToVec;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * AutomationAI: An MCP client that connects to an external MCP server (e.g. Claude Code,
 * Ollama, etc.) to fully control the game. The AI can use the MCP protocol to move the
 * player, attack targets, interact with the world, etc.
 *
 * Connect to an external server via: claude mcp add --transport http automation http://<host>:<port>/mcp
 */
@RegisterFeature
public class AutomationAI extends Feature {

    public final IntSetting serverPort = addSetting(new IntSetting("ServerPort", 2847, 1024, 65535));
    public final BoolSetting autoConnect = addSetting(new BoolSetting("AutoConnect", true));
    public final BoolSetting allowWrite = addSetting(new BoolSetting("AllowWrite", true));

    private String serverUrl = "http://127.0.0.1:2847/mcp";
    private HttpServer server;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Executor executor = Executors.newSingleThreadExecutor();

    public AutomationAI() {
        super("AutomationAI", "AI-controlled game play via MCP server connection.", FeatureCategory.of("Client"),
                "automationai", "automataii", "ai");
    }

    @Override
    public void onEnable() {
        if (autoConnect.get()) {
            connectToServer();
        } else {
            LOGGER.info(NAME + " AutomationAI enabled - not auto-connecting. Use /mcp tools to connect remotely.");
        }
    }

    @Override
    public void onDisable() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private void connectToServer() {
        try {
            int port = (int) serverPort.get();
            String host = "127.0.0.1";

            server = HttpServer.create(new InetSocketAddress(host, (int) serverPort.get()), 0);
            server.createContext("/mcp", this::handleMcp);
            server.setExecutor(executor); // use our executor for handling
            server.start();

            LOGGER.info(NAME + " AutomationAI MCP server started at http://" + host + ":" + serverPort.get() + "/mcp");
            LOGGER.info(NAME + " Connect with: claude mcp add --transport http automation http://127.0.0.1:" + serverPort.get() + "/mcp");
        } catch (IOException e) {
            LOGGER.warn("Could not start local MCP server on " + serverPort.get() + "; AutomationAI will rely on remote MCP connection. Error: " + e.getMessage());
            // Don't toggle() - allow feature to remain enabled for remote connections
        }
    }

    private void handleMcp(HttpExchange exchange) throws IOException {
        try {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (body.isBlank()) {
                respond(exchange, 400, error(null, -32700, "Parse error: empty body"));
                return;
            }

            JsonObject request;
            try {
                request = gson.fromJson(body, JsonObject.class);
            } catch (Exception e) {
                respond(exchange, 400, error(null, -32700, "Parse error: invalid JSON"));
                return;
            }

            if (!request.has("method")) {
                respond(exchange, 400, error(null, -32600, "Missing method field"));
                return;
            }

            String methodName = request.get("method").getAsString();
            JsonElement id = request.has("id") ? request.get("id") : null;
            JsonObject params = request.has("params") && request.get("params").isJsonObject()
                    ? request.getAsJsonObject("params") : new JsonObject();

            // Notifications (no id) get no response
            if (id == null || id.isJsonNull()) {
                if ("notify".equals(methodName) || "notification".equals(methodName)) {
                    respond(exchange, 202, null);
                    return;
                }
                // list_features gets no response for notifications
                if ("list_features".equals(methodName)) {
                    respond(exchange, 202, null);
                    return;
                }
            }

            // Handle known AutomationAI tools
            JsonObject response = handleTool(methodName, params);

            int code = response == null ? 202 : 200;
            respond(exchange, code, response);
        } catch (Exception e) {
            LOGGER.error("AutomationAI MCP request failed", e);
            try {
                respond(exchange, 500, error(null, -32603, "Internal error: " + e.getMessage()));
            } catch (IOException ioe) {
                // ignore
            }
        }
    }

    private JsonObject handleTool(String methodName, JsonObject params) {
        switch (methodName) {
            case "move": {
                // Parameters: {"x": number, "y": number, "z": number} or {"forward": boolean, "right": boolean, "jump": boolean, "sprint": boolean}
                if (params.has("forward") || params.has("right") || params.has("jump") || params.has("sprint")) {
                    // Flag-based movement control
                    boolean forward = params.has("forward") && params.get("forward").getAsBoolean();
                    boolean right = params.has("right") && params.get("right").getAsBoolean();
                    boolean jump = params.has("jump") && params.get("jump").getAsBoolean();
                    boolean sprint = params.has("sprint") && params.get("sprint").getAsBoolean();

                    controlMovement(forward, right, jump, sprint);
                } else {
                    // Position-based: move towards position (x, y, z)
                    double x = params.has("x") ? params.get("x").getAsDouble() : 0;
                    double z = params.has("z") ? params.get("z").getAsDouble() : 0;
                    controlMovementToPosition(x, z);
                }
                return success(null, new JsonObject());
            }

            case "attack": {
                // Attack the current target
                Entity target = TargetUtils.getTarget();
                if (target != null) {
                    // Submit rotation and attack
                    Vec3 aimPos = getAimPosition(target);
                    float yRot = (float) getYRotToVec(MC.player, aimPos);
                    float xRot = (float) getXRotToVec(MC.player, aimPos);

                    ROTATION_SERVICE.getRequestHandler().submit(new RotationRequest(
                            AutomationAI.class.getName(),
                            6,
                            yRot,
                            xRot
                    ));
                    // Actually attack
                    MC.gameMode.attack(MC.player, target);
                    if (target instanceof LivingEntity) {
                        MC.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                }
                return success(null, new JsonObject());
            }

            case "interact": {
                // Interact with block/entity (right-click)
                if (MC.player != null) {
                    MC.player.interact(null, net.minecraft.world.InteractionHand.MAIN_HAND);
                }
                return success(null, new JsonObject());
            }

            case "look": {
                // Look at position (yaw, pitch)
                float yaw = params.has("yaw") ? params.get("yaw").getAsFloat() : 0;
                float pitch = params.has("pitch") ? params.get("pitch").getAsFloat() : 0;
                if (MC.player != null) {
                    MC.player.setYRot(yaw);
                    MC.player.setXRot(pitch);
                }
                return success(null, new JsonObject());
            }

            case "get_state": {
                // Return current game state
                JsonObject state = new JsonObject();
                if (MC.player != null) {
                    state.addProperty("player_x", MC.player.getX());
                    state.addProperty("player_y", MC.player.getY());
                    state.addProperty("player_z", MC.player.getZ());
                    state.addProperty("player_yaw", MC.player.getYRot());
                    state.addProperty("player_pitch", MC.player.getXRot());
                    state.addProperty("health", MC.player.getHealth());
                    state.addProperty("is_sneaking", MC.player.isShiftKeyDown());
                    state.addProperty("is_sprinting", MC.player.isSprinting());
                }
                return success(null, state);
            }

            case "list_features": {
                // List all features and their states
                JsonArray features = new JsonArray();
                for (Feature f : FEATURE_SERVICE.getStorage().getAll()) {
                    JsonObject feat = new JsonObject();
                    feat.addProperty("name", f.getName());
                    feat.addProperty("enabled", f.isEnabled());
                    feat.addProperty("category", f.getCategory().getName());
                    features.add(feat);
                }
                JsonObject response = new JsonObject();
                response.addProperty("jsonrpc", "2.0");
                response.add("result", features);
                return response;
            }

            default:
                return null; // method not found, but don't error for unknown methods
        }
    }

    private void controlMovement(boolean forward, boolean right, boolean jump, boolean sprint) {
        // Set the movement keys based on the AI's commands
        if (MC.player != null) {
            if (forward) {
                MC.options.keyUp.setDown(true);
            } else {
                MC.options.keyUp.setDown(false);
            }

            if (right) {
                MC.options.keyRight.setDown(true);
            } else {
                MC.options.keyRight.setDown(false);
            }

            if (jump) {
                MC.options.keyJump.setDown(true);
            } else {
                MC.options.keyJump.setDown(false);
            }

            if (sprint) {
                MC.options.keySprint.setDown(true);
            } else {
                MC.options.keySprint.setDown(false);
            }
        }
    }

    private void controlMovementToPosition(double x, double z) {
        // Calculate direction to target position and set movement keys
        if (MC.player == null) return;

        double playerX = MC.player.getX();
        double playerZ = MC.player.getZ();

        // Calculate vector to target
        double dx = x - playerX;
        double dz = z - playerZ;

        // Normalize and determine direction
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > 0.1) {
            double yaw = -Math.toDegrees(Math.atan2(dx, dz));
            // Normalize yaw to -180..180
            yaw = (yaw + 540) % 360 - 180;

            // Set yaw rotation
            if (MC.player != null) {
                MC.player.setYRot((float) yaw);
            }

            // Set forward key based on direction
            if (MC.player != null) {
                MC.options.keyUp.setDown(true);
            }
        } else {
            if (MC.player != null) {
                MC.options.keyUp.setDown(false);
            }
        }
    }

    private Vec3 getAimPosition(Entity entity) {
        AABB box = entity.getBoundingBox();
        Vec3 center = getEntityCenter(entity);
        double distance = MC.player.getEyePosition().distanceTo(center);

        double heightBoost = box.getYsize() * 0.75 + distance * 0.03;
        return new Vec3(center.x, box.minY + heightBoost, center.z);
    }

    private static Vec3 getEntityCenter(Entity entity) {
        AABB box = entity.getBoundingBox();
        return new Vec3(
                (box.minX + box.maxX) / 2.0,
                (box.minY + box.maxY) / 2.0,
                (box.minZ + box.maxZ) / 2.0
        );
    }

    private void respond(HttpExchange exchange, int code, JsonObject response) throws IOException {
        String json = gson.toJson(response);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(code, json.getBytes(StandardCharsets.UTF_8).length);
        OutputStream os = exchange.getResponseBody();
        os.write(json.getBytes(StandardCharsets.UTF_8));
        os.close();
    }

    private JsonObject error(JsonElement id, int code, String message) {
        JsonObject obj = new JsonObject();
        obj.addProperty("jsonrpc", "2.0");
        if (id != null) obj.add("id", id);
        obj.addProperty("error", code);
        obj.addProperty("message", message);
        return obj;
    }

    private JsonObject success(JsonElement id, JsonObject result) {
        JsonObject obj = new JsonObject();
        obj.addProperty("jsonrpc", "2.0");
        if (id != null) obj.add("id", id);
        obj.add("result", result);
        return obj;
    }
}