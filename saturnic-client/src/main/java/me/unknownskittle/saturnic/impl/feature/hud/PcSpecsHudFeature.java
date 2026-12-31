package me.unknownskittle.saturnic.impl.feature.hud;

import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.feature.HudElementFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import net.minecraft.network.chat.Component;
import org.lwjgl.opengl.GL11;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.CAT_FORMAT;
import static me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterFeature
public class PcSpecsHudFeature extends HudElementFeature {

    public final BoolSetting showGpu = addSetting(new BoolSetting("GPU", true));
    public final BoolSetting showJava = addSetting(new BoolSetting("Java", false));
    public final BoolSetting showOs = addSetting(new BoolSetting("OS", true));

    private String gpu = "unknown";

    public PcSpecsHudFeature() {
        super("PcSpecs", "Shows PC/specs flex info (OS/CPU/RAM/GPU/FPS).", 10, 100, 120, 40);
    }

    @Override
    public List<TextElement> getTextElements() {
        List<TextElement> out = new ArrayList<>();
        int y = 0;
        int lineH = FONT_SERVICE.getHeight() + 1;

        add(out, 0, y, "{global}PC Specs"); y += lineH;

        if (showOs.get()) {
            String os = System.getProperty("os.name", "unknown") + " (" + System.getProperty("os.arch", "?") + ")";
            add(out, 0, y, "{gray}OS: {white}" + trim(os, 42)); y += lineH;
        }

        String cpu = System.getProperty("os.arch", "unknown") + ", " + Runtime.getRuntime().availableProcessors() + " cores";
        add(out, 0, y, "{gray}CPU: {white}" + trim(cpu, 42)); y += lineH;

        long max = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        long total = Runtime.getRuntime().totalMemory() / (1024 * 1024);
        long free = Runtime.getRuntime().freeMemory() / (1024 * 1024);
        long used = total - free;
        add(out, 0, y, "{gray}RAM: {white}" + used + "MB/{global}" + max + "MB"); y += lineH;

        if (showGpu.get()) {
            if ("unknown".equals(gpu)) {
                try { gpu = String.valueOf(GL11.glGetString(GL11.GL_RENDERER)); }
                catch (Throwable t) { gpu = "unavailable"; }
            }
            add(out, 0, y, "{gray}GPU: {white}" + trim(gpu, 42)); y += lineH;
        }

        add(out, 0, y, "{gray}FPS: {white}" + MC.getFps()); y += lineH;

        if (showJava.get()) {
            String java = System.getProperty("java.version", "?");
            add(out, 0, y, "{gray}Java: {white}" + trim(java, 42)); y += lineH;
        }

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
