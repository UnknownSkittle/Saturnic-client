package me.unknownskittle.saturnic.api;

import me.unknownskittle.saturnic.api.core.*;
import me.unknownskittle.saturnic.api.core.breakprediction.BreakPredictionService;
import me.unknownskittle.saturnic.api.core.cat.SaturnicFormatService;
import me.unknownskittle.saturnic.api.core.command.CommandService;
import me.unknownskittle.saturnic.api.core.config.ConfigService;
import me.unknownskittle.saturnic.api.core.feature.FeatureService;
import me.unknownskittle.saturnic.api.core.font.FontService;
import me.unknownskittle.saturnic.api.core.input.InputService;
import me.unknownskittle.saturnic.api.core.inventory.InventoryService;
import me.unknownskittle.saturnic.api.core.macro.MacroService;
import me.unknownskittle.saturnic.api.core.rotation.RotationService;
import me.unknownskittle.saturnic.api.core.socials.SocialsService;
import me.unknownskittle.saturnic.api.core.socialsync.FriendLocation;
import me.unknownskittle.saturnic.api.core.socialsync.RemoteHeatCell;
import me.unknownskittle.saturnic.api.core.socialsync.SocialSyncService;
import me.unknownskittle.saturnic.api.core.socialsync.SocialSyncTransport;
import me.unknownskittle.saturnic.api.util.CatStyles;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class SaturnicApi implements ClientModInitializer {

    public static String NAME = "Saturnic";
    public static final Logger LOGGER = LogManager.getLogger(NAME);
    public static final Minecraft MC = Minecraft.getInstance();
    public static final String API_VERSION;
    static {
        ModContainer mod = FabricLoader.getInstance().getModContainer("saturnic-api").orElse(null);
        if (mod != null) {
            API_VERSION = mod.getMetadata().getVersion().getFriendlyString();
        } else {
            API_VERSION = "dev-environment";
        }
    }

    public static final EventService EVENT_SERVICE = new EventService();
    public static final MacroService MACRO_SERVICE = new MacroService();
    public static final ConfigService CONFIG_SERVICE = new ConfigService();
    public static final FeatureService FEATURE_SERVICE = new FeatureService();
    public static final FontService FONT_SERVICE = new FontService();
    public static final CommandService COMMAND_SERVICE = new CommandService();
    public static final ChatService CHAT_SERVICE = new ChatService();
    public static final SocialsService SOCIALS_SERVICE = new SocialsService(CONFIG_SERVICE);
    public static SocialSyncService SOCIAL_SYNC_SERVICE = new SocialSyncService() {
        @Override public void setEnabled(boolean enabled) {}
        @Override public boolean isEnabled() { return false; }
        @Override public void setShareCoords(boolean share) {}
        @Override public boolean isShareCoords() { return false; }
        @Override public void setShareHeatmap(boolean share) {}
        @Override public boolean isShareHeatmap() { return false; }
        @Override public void setAcceptRemoteHeatmap(boolean accept) {}
        @Override public boolean isAcceptRemoteHeatmap() { return false; }
        @Override public void setStalenessTimeout(long millis) {}
        @Override public long getStalenessTimeout() { return 0; }
        @Override public boolean receiveMessage(String json) { return false; }
        @Override public void broadcastLocation() {}
        @Override public void broadcastHeatmapDelta() {}
        @Override public void sendAck(java.util.UUID friendUuid) {}
        @Override public FriendLocation getFriendLocation(String name) { return null; }
        @Override public java.util.Map<String, FriendLocation> getFriendLocations() { return java.util.Map.of(); }
        @Override public java.util.Map<String, RemoteHeatCell> getRemoteHeatCells(String dimension) { return java.util.Map.of(); }
        @Override public java.util.Map<String, java.util.Map<String, RemoteHeatCell>> getAllRemoteHeatCells() { return java.util.Map.of(); }
        @Override public void clearFriendData(String name) {}
        @Override public void expireStale(long now) {}
        @Override public void tick() {}
        @Override public SocialSyncTransport getTransport() { return null; }
        @Override public void setTransport(SocialSyncTransport transport) {}
    };
    public static final RotationService ROTATION_SERVICE = new RotationService();
    public static final InventoryService INVENTORY_SERVICE = new InventoryService();
    public static final ServerService SERVER_SERVICE = new ServerService();
    public static final InputService INPUT_SERVICE = new InputService();
    public static final PluginService PLUGIN_SERVICE = new PluginService();
    public static final BreakPredictionService BREAKPREDICT_SERVICE = new BreakPredictionService();
    public static final TotemCounterService TOTEMCOUNTER_SERVICE = new TotemCounterService();
    public static final KeyBindService KEYBIND_SERVICE = new KeyBindService();

    public static SaturnicFormatService CAT_FORMAT = new SaturnicFormatService();

    @Override
    public void onInitializeClient() {

        //  FEATURE_SERVICE.init();
        //COMMAND_SERVICE.init();
        //COMMAND_SERVICE.getSuggester().updateDispatcher();
        //FONT_SERVICE.init();
        ROTATION_SERVICE.init();
        INVENTORY_SERVICE.init();
        SERVER_SERVICE.init();
        CHAT_SERVICE.init();
        INPUT_SERVICE.init();
        KEYBIND_SERVICE.init();
        BREAKPREDICT_SERVICE.init();
        TOTEMCOUNTER_SERVICE.init();


        CAT_FORMAT.add(new CatStyles());

        SOCIALS_SERVICE.load();

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            FONT_SERVICE.init(); // font is making glyph textures, it should be after game loaded not on initialize
        });
    }
}
