package me.unknownskittle.saturnic.impl.feature.hud;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.feature.HudElementFeature;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.CAT_FORMAT;
import static me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class ServerInfoHudFeature extends HudElementFeature {

    public ServerInfoHudFeature() {
        super("ServerInfo", "Shows server/IP and ping.", 10, 140, 120, 20);
    }

    @Override
    public List<TextElement> getTextElements() {
        List<TextElement> out = new ArrayList<>();
        int y = 0;
        int lineH = FONT_SERVICE.getHeight() + 1;

        String server = MC.getCurrentServer() == null ? "Singleplayer" : MC.getCurrentServer().ip;
        add(out, 0, y, "{global}Server {gray}- {white}" + trim(server, 32)); y += lineH;

        int ping = 0;
        if (MC.player != null && MC.getConnection() != null) {
            PlayerInfo info = MC.getConnection().getPlayerInfo(MC.player.getUUID());
            if (info != null) ping = info.getLatency();
        }
        add(out, 0, y, "{gray}Ping: {white}" + ping + "ms"); y += lineH;

        height = Math.max(FONT_SERVICE.getHeight(), y);
        return out;
    }

    private void add(List<TextElement> out, int x, int y, String text) {
        Component c = CAT_FORMAT.format(text);
        width = Math.max(width, FONT_SERVICE.getWidth(c));
        out.add(new TextElement(c, x, y));
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max - 3) + "..." : s;
    }
}
