package me.unknownskittle.saturnic.impl.feature.hud;

import com.mojang.blaze3d.platform.NativeImage;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.annotation.SubscribeEvent;
import me.unknownskittle.saturnic.api.event.impl.PreTickEvent;
import me.unknownskittle.saturnic.api.model.feature.HudElementFeature;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import me.unknownskittle.saturnic.api.model.setting.KeyBindSetting;
import me.unknownskittle.saturnic.api.model.setting.EnumSetting;
import me.unknownskittle.saturnic.impl.client.ClientBranding;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class MprisHudFeature extends HudElementFeature {

    public enum VisualizerMode { Simulated, CAVA }

    public final IntSetting refreshSeconds = addSetting(new IntSetting("RefreshSec", 2, 1, 10));
    public final EnumSetting<VisualizerMode> visualizer = addSetting(new EnumSetting<>("Visualizer", VisualizerMode.Simulated));
    public final KeyBindSetting prevKey = addSetting(new KeyBindSetting("PrevKey", KeyBindSetting.KEY_NONE));
    public final KeyBindSetting playPauseKey = addSetting(new KeyBindSetting("PlayPauseKey", KeyBindSetting.KEY_NONE));
    public final KeyBindSetting nextKey = addSetting(new KeyBindSetting("NextKey", KeyBindSetting.KEY_NONE));

    private final AtomicReference<State> state = new AtomicReference<>(new State("Stopped", "", "No media", ""));
    private final ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "saturnic-mpris");
        t.setDaemon(true);
        return t;
    });
    private volatile long lastPollMs = 0;
    private volatile boolean polling = false;

    // artwork
    private String loadedArtUrl = "";
    private Identifier artTextureId = null;
    private DynamicTexture artTexture = null;
    private boolean artLoading = false;

    // visualizer
    private final float[] bars = new float[18];
    private long lastVizMs = 0;
    private volatile Process cavaProcess = null;
    private volatile Thread cavaThread = null;
    private volatile boolean cavaWanted = false;

    private record State(String status, String artist, String title, String artUrl) {}

    public MprisHudFeature() {
        super("MPRIS", "Now playing UI (Linux MPRIS/playerctl first) with controls and artwork.", 10, 80, 180, 54);
    }

    @SubscribeEvent
    public void onTick(PreTickEvent e) {
        if (KEYBIND_SERVICE.isPressedToggle(prevKey)) runPlayerctl("previous");
        if (KEYBIND_SERVICE.isPressedToggle(playPauseKey)) runPlayerctl("play-pause");
        if (KEYBIND_SERVICE.isPressedToggle(nextKey)) runPlayerctl("next");

        updateVisualizerSource();

        long now = System.currentTimeMillis();
        if (polling) return;
        if (now - lastPollMs < refreshSeconds.get() * 1000L) return;
        lastPollMs = now;
        polling = true;
        exec.submit(() -> {
            try { state.set(queryMedia()); }
            catch (Throwable t) { state.set(new State("Error", "", "Media unavailable", "")); }
            finally { polling = false; }
        });
    }

    private void updateVisualizerSource() {
        boolean wantCava = this.isEnabled() && visualizer.get() == VisualizerMode.CAVA;
        if (wantCava && !cavaWanted) startCava();
        if (!wantCava && cavaWanted) stopCava();
    }

    private synchronized void startCava() {
        if (cavaWanted) return;
        cavaWanted = true;
        try {
            Path cfg = CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("cache").resolve("saturnic-cava.conf");
            Files.createDirectories(cfg.getParent());
            String conf = """
[general]
framerate = 30
bars = 18

[input]
method = pulse

[output]
method = raw
raw_target = /dev/stdout
data_format = ascii
ascii_max_range = 100
bar_delimiter = 59
frame_delimiter = 10
""";
            Files.writeString(cfg, conf);
            ProcessBuilder pb = new ProcessBuilder("cava", "-p", cfg.toString());
            pb.redirectErrorStream(true);
            final Process p = pb.start();
            cavaProcess = p;
            cavaThread = new Thread(() -> readCava(p), "saturnic-cava");
            cavaThread.setDaemon(true);
            cavaThread.start();
        } catch (Throwable t) {
            cavaWanted = false;
            stopCava();
        }
    }

    private void readCava(Process p) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while (cavaWanted && (line = br.readLine()) != null) {
                parseCavaLine(line);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cavaWanted) {
                // process ended unexpectedly; mark not wanted so we can retry later
                cavaWanted = false;
            }
        }
    }

    private void parseCavaLine(String line) {
        if (line == null || line.isBlank()) return;
        String[] parts = line.trim().split(";");
        int n = Math.min(parts.length, bars.length);
        for (int i = 0; i < n; i++) {
            try {
                float v = Integer.parseInt(parts[i].trim()) / 100.0f;
                if (v < 0f) v = 0f; if (v > 1f) v = 1f;
                bars[i] = bars[i] + (v - bars[i]) * 0.45f;
            } catch (Exception ignored) {}
        }
    }

    private synchronized void stopCava() {
        cavaWanted = false;
        Process p = cavaProcess;
        cavaProcess = null;
        if (p != null) {
            try { p.destroy(); } catch (Throwable ignored) {}
            try { p.destroyForcibly(); } catch (Throwable ignored) {}
        }
        cavaThread = null;
    }

    private State queryMedia() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("linux")) return queryLinux();
        if (os.contains("mac")) return new State("Unsupported", "", "macOS MPRIS UI not implemented", "");
        if (os.contains("win")) return new State("Unsupported", "", "Windows media not implemented", "");
        return new State("Unsupported", "", "Unsupported OS", "");
    }

    private State queryLinux() {
        String status = safe(runCmd(1500, "playerctl", "status"));
        if (status.isBlank()) return new State("NoPlayer", "", "No player (playerctl)", "");
        String artist = safe(runCmd(1500, "playerctl", "metadata", "xesam:artist"));
        if (artist.isBlank()) artist = safe(runCmd(1500, "playerctl", "metadata", "artist"));
        String title = safe(runCmd(1500, "playerctl", "metadata", "xesam:title"));
        if (title.isBlank()) title = safe(runCmd(1500, "playerctl", "metadata", "title"));
        String artUrl = safe(runCmd(1500, "playerctl", "metadata", "mpris:artUrl"));
        if (artUrl.isBlank()) artUrl = safe(runCmd(1500, "playerctl", "metadata", "artUrl"));
        if (title.isBlank() && artist.isBlank()) title = status;
        // Some players return quoted values
        artUrl = artUrl.replace("\"", "").trim();
        return new State(status, artist, title, artUrl);
    }

    private static String safe(String s) { return s == null ? "" : s.trim(); }

    private static String runCmd(int timeoutMs, String... cmd) {
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            boolean done = p.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!done) { p.destroyForcibly(); return null; }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(line);
                }
                return sb.toString();
            }
        } catch (Throwable ignored) { return null; }
    }

    private void ensureArtwork(State s) {
        String url = s.artUrl();
        if (url == null) url = "";
        if (url.equals(loadedArtUrl) || artLoading) return;
        if (url.isBlank()) {
            loadedArtUrl = "";
            clearArt();
            return;
        }
        artLoading = true;
        final String artUrl = url;
        exec.submit(() -> {
            try {
                Path file = resolveArtToFile(artUrl);
                if (file == null || !Files.exists(file)) { artLoading = false; return; }
                MC.execute(() -> loadArtTexture(file, artUrl));
            } catch (Throwable ignored) {
                artLoading = false;
            }
        });
    }

    private Path resolveArtToFile(String artUrl) {
        try {
            if (artUrl.startsWith("file://")) {
                try { return Path.of(URI.create(artUrl)); } catch (Exception ignored) {}
                // fallback for malformed file URIs
                return Path.of(artUrl.substring("file://".length()));
            }
            if (artUrl.startsWith("http://") || artUrl.startsWith("https://")) {
                Path cache = CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath().resolve("cache");
                Files.createDirectories(cache);
                String ext = artUrl.toLowerCase().contains(".png") ? ".png" : ".img";
                String name = "mpris_art_" + Integer.toHexString(artUrl.hashCode()) + ext;
                Path out = cache.resolve(name);
                if (Files.exists(out) && Files.size(out) > 0) return out;

                // Java download first (most portable)
                try (InputStream in = URI.create(artUrl).toURL().openStream()) {
                    Files.copy(in, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    if (Files.exists(out) && Files.size(out) > 0) return out;
                } catch (Throwable ignored) {}

                // curl fallback
                try {
                    Process p = new ProcessBuilder("curl", "-LfsS", "-o", out.toString(), artUrl).redirectErrorStream(true).start();
                    boolean done = p.waitFor(4000, java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (done && p.exitValue() == 0 && Files.exists(out) && Files.size(out) > 0) return out;
                    p.destroyForcibly();
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void loadArtTexture(Path file, String artUrl) {
        try (InputStream in = Files.newInputStream(file)) {
            NativeImage img = NativeImage.read(in);
            DynamicTexture tex = new DynamicTexture(() -> "saturnic_mpris_art", img);
            Identifier id = Identifier.fromNamespaceAndPath("saturnic-client", "dynamic/mpris_art");
            MC.getTextureManager().register(id, tex);
            clearArt();
            artTexture = tex;
            artTextureId = id;
            loadedArtUrl = artUrl;
        } catch (Throwable ignored) {
        } finally {
            artLoading = false;
        }
    }

    private void clearArt() {
        if (artTexture != null) {
            try { artTexture.close(); } catch (Throwable ignored) {}
            artTexture = null;
        }
        artTextureId = null;
    }

    @Override
    public List<TextElement> getTextElements() {
        State s = state.get();
        ensureArtwork(s);

        // no text elements; we render custom UI
        this.width = 190;
        this.height = 56;
        return List.of();
    }

    @Override
    public void renderItems(GuiGraphics context) {
        State s = state.get();
        ensureArtwork(s);

        int x = getRenderX();
        int y = getRenderY();
        int w = 190;
        int h = 56;
        this.width = w;
        this.height = h;

        // panel
        context.fill(x, y, x + w, y + h, 0xCC111116);
        context.fill(x, y, x + w, y + 1, 0xFFA855F7);
        context.fill(x, y + h - 1, x + w, y + h, 0xFF2A1F33);

        // audio visualizer background
        drawVisualizer(context, x, y, w, h, isPlaying(s.status()));

        // artwork
        int artX = x + 4;
        int artY = y + 6;
        int artS = 44;
        context.fill(artX - 1, artY - 1, artX + artS + 1, artY + artS + 1, 0xFF2A1F33);
        if (artTextureId != null) {
            try {
                context.blit(RenderPipelines.GUI_TEXTURED, artTextureId, artX, artY, 0.0f, 0.0f, artS, artS, artS, artS);
            } catch (Throwable t) {
                ClientBranding.drawLogo(context, artX, artY, artS);
            }
        } else {
            ClientBranding.drawLogo(context, artX + 8, artY + 8, artS - 16);
        }

        // text
        int tx = artX + artS + 8;
        String title = trim(s.title().isBlank() ? "No media" : s.title(), 20);
        String artist = trim(s.artist().isBlank() ? s.status() : s.artist(), 22);
        FONT_SERVICE.drawText(context, title, tx, y + 8, 0xFFFFFFFF, true);
        FONT_SERVICE.drawText(context, artist, tx, y + 20, 0xFFBBBBBB, true);

        // controls
        int by = y + 36;
        drawButton(context, tx, by, 18, 12, "<<");
        drawButton(context, tx + 22, by, 18, 12, isPlaying(s.status()) ? "||" : ">");
        drawButton(context, tx + 44, by, 18, 12, ">>");
        FONT_SERVICE.drawText(context, trim(s.status(), 10), tx + 68, by + 2, 0xFFAA88CC, true);
    }

    private void drawButton(GuiGraphics g, int x, int y, int w, int h, String label) {
        g.fill(x, y, x + w, y + h, 0xFF2A2230);
        g.fill(x, y, x + w, y + 1, 0xFF7C4D9E);
        int lw = FONT_SERVICE.getWidth(label);
        FONT_SERVICE.drawText(g, label, x + (w - lw) / 2, y + 2, 0xFFFFFFFF, true);
    }

    private boolean isPlaying(String status) {
        return status != null && status.equalsIgnoreCase("Playing");
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        s = s.replace('\n', ' ').replace('\r', ' ').trim();
        return s.length() > max ? s.substring(0, max - 3) + "..." : s;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = getRenderX();
        int y = getRenderY();
        int tx = x + 4 + 44 + 8;
        int by = y + 36;
        if (button != 0) return false;
        if (in(mouseX, mouseY, tx, by, 18, 12)) { runPlayerctl("previous"); return true; }
        if (in(mouseX, mouseY, tx + 22, by, 18, 12)) { runPlayerctl("play-pause"); return true; }
        if (in(mouseX, mouseY, tx + 44, by, 18, 12)) { runPlayerctl("next"); return true; }
        return false;
    }

    private boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void drawVisualizer(GuiGraphics g, int x, int y, int w, int h, boolean playing) {
        long now = System.currentTimeMillis();
        boolean useCava = visualizer.get() == VisualizerMode.CAVA && cavaWanted;
        if (!useCava && now - lastVizMs > 60) {
            lastVizMs = now;
            for (int i = 0; i < bars.length; i++) {
                float target;
                if (playing) {
                    // smooth deterministic-ish animation (not random noise)
                    double t = now / 180.0;
                    double wave = (Math.sin(t + i * 0.55) + 1.0) * 0.25;
                    double wave2 = (Math.sin(t * 1.7 + i * 0.35) + 1.0) * 0.25;
                    double pulse = (Math.sin(t * 0.9) + 1.0) * 0.10;
                    target = (float) Math.min(1.0, 0.12 + wave + wave2 + pulse);
                } else {
                    target = 0.05f + (i % 3) * 0.01f;
                }
                bars[i] = bars[i] + (target - bars[i]) * 0.35f;
            }
        } else if (useCava && !playing) {
            // decay when paused
            for (int i = 0; i < bars.length; i++) bars[i] *= 0.92f;
        }

        int barCount = bars.length;
        int gap = 2;
        int barW = Math.max(3, (w - 8 - (gap * (barCount - 1))) / barCount);
        int total = barCount * barW + (barCount - 1) * gap;
        int startX = x + (w - total) / 2;
        int baseY = y + h - 4;
        int maxH = h - 10;
        for (int i = 0; i < barCount; i++) {
            int bh = Math.max(2, (int) (bars[i] * maxH));
            int bx = startX + i * (barW + gap);
            int top = baseY - bh;
            // gradient-ish purple bars
            g.fill(bx, top, bx + barW, baseY, 0x55A855F7);
            g.fill(bx, top, bx + barW, top + Math.max(1, bh / 3), 0x88D8B4FE);
        }
    }

    private void runPlayerctl(String action) {
        exec.submit(() -> {
            runCmd(1500, "playerctl", action);
            // refresh soon
            lastPollMs = 0;
        });
    }
}
