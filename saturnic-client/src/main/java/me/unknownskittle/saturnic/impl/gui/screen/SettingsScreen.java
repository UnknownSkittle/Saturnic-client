package me.unknownskittle.saturnic.impl.gui.screen;

import me.unknownskittle.saturnic.impl.client.ClientBranding;
import me.unknownskittle.saturnic.impl.gui.Theme;
import me.unknownskittle.saturnic.impl.gui.UiScale;
import me.unknownskittle.saturnic.impl.gui.base.SaturnicScreen;
import me.unknownskittle.saturnic.impl.gui.theme.LuaThemeManager;
import me.unknownskittle.saturnic.impl.gui.theme.LuaThemePanel;
import me.unknownskittle.saturnic.impl.script.LuaScriptManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.awt.Desktop;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;

public class SettingsScreen extends SaturnicScreen {

    private int scroll = 0;
    private String commandInput = "";
    private boolean commandFocused = false;
    private String status = "";

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(int mx, int my) { return mx >= x && mx <= x + w && my >= y && my <= y + h; }
    }
    private final List<Hit> hits = new ArrayList<>();

    public SettingsScreen() { super(Component.literal("Saturnic Settings")); }

    @Override
    protected void init() {
        super.init();
        UiScale.update();
        LuaThemeManager.get().refresh();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        UiScale.update();
        int mx = UiScale.mouseX(mouseX);
        int my = UiScale.mouseY(mouseY);
        UiScale.apply(g);
        hits.clear();

        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        Color accent = Theme.accent();

        g.fill(0, 0, dw, dh, toRGBA(new Color(10, 10, 12, 235)));
        g.fill(0, 0, dw, 24, toRGBA(new Color(18, 18, 22, 255)));
        g.fill(0, 23, dw, 24, toRGBA(accent));
        ClientBranding.drawLogo(g, 6, 3, 18);
        FONT_SERVICE.drawText(g, "Settings / Themes", 30, 8, toRGBA(Theme.text()), true);
        btn(g, dw - 80, 4, 68, 16, "Back", mx, my, () -> MC.setScreen(CLICK_GUI_SCREEN));

        int x = 16;
        int y = 36 - scroll;
        int contentW = dw - 32;

        y = section(g, x, y, contentW, "Quick Actions");
        y = quickActions(g, x + 10, y, contentW - 20, mx, my) + 8;

        y = section(g, x, y, contentW, "Scripts & Themes");
        y = scriptsThemes(g, x + 10, y, contentW - 20, mx, my) + 8;

        y = section(g, x, y, contentW, "Config & Folders");
        y = configFolders(g, x + 10, y, contentW - 20, mx, my) + 8;

        y = section(g, x, y, contentW, "Quick Command");
        y = quickCommand(g, x + 10, y, contentW - 20, mx, my) + 8;

        y = section(g, x, y, contentW, "Diagnostics");
        y = diagnostics(g, x + 10, y, contentW - 20) + 8;

        y = section(g, x, y, contentW, "Themes (Lua)");
        y = drawThemes(g, x + 10, y, contentW - 20, mx, my) + 10;

        for (LuaThemePanel p : LuaThemeManager.get().getCustomPanels()) {
            y = section(g, x, y, contentW, p.name);
            y = drawCustomPanel(g, p, x + 10, y, contentW - 20, mx, my) + 10;
        }

        if (!status.isEmpty()) {
            FONT_SERVICE.drawText(g, status, 16, dh - 14, toRGBA(Theme.accent()), true);
        }

        UiScale.restore(g);
        super.render(g, mouseX, mouseY, delta);
    }

    private int section(GuiGraphics g, int x, int y, int w, String title) {
        g.fill(x, y, x + w, y + 20, toRGBA(new Color(28, 28, 34, 240)));
        g.fill(x, y, x + 2, y + 20, toRGBA(Theme.accent()));
        FONT_SERVICE.drawText(g, title, x + 8, y + 6, toRGBA(Theme.text()), true);
        return y + 26;
    }

    private int quickActions(GuiGraphics g, int x, int y, int w, int mx, int my) {
        int bw = 120, bh = 16, gap = 6;
        int r1 = y;
        btn(g, x, r1, bw, bh, "Open ClickGUI", mx, my, () -> MC.setScreen(CLICK_GUI_SCREEN));
        btn(g, x + (bw+gap), r1, bw, bh, "Open HUD Editor", mx, my, () -> MC.setScreen(HUD_EDITOR_SCREEN));
        btn(g, x + (bw+gap)*2, r1, bw, bh, "Open Scripts IDE", mx, my, () -> MC.setScreen(SCRIPT_EDITOR_SCREEN));
        btn(g, x + (bw+gap)*3, r1, 100, bh, "Open Configs", mx, my, () -> MC.setScreen(CONFIG_SCREEN));
        int r2 = y + 20;
        btn(g, x, r2, 100, bh, "Open Plugins", mx, my, () -> MC.setScreen(PLUGIN_SCREEN));
        btn(g, x + 106, r2, 100, bh, "Open Socials", mx, my, () -> MC.setScreen(SOCIALS_SCREEN));
        btn(g, x + 212, r2, 100, bh, "Open Console", mx, my, () -> MC.setScreen(CONSOLE_SCREEN));
        btn(g, x + 318, r2, 120, bh, "Copy Version", mx, my, () -> { try { MC.keyboardHandler.setClipboard(me.unknownskittle.saturnic.Saturnic.DISPLAY_NAME + " " + me.unknownskittle.saturnic.Saturnic.VERSION); status("Copied version."); } catch (Exception ignored) {} });
        FONT_SERVICE.drawText(g, "Tip: full module settings are in ClickGUI (Color/ClickGui/etc).", x, r2 + 22, toRGBA(Theme.textSecondary()), true);
        return r2 + 36;
    }

    private int scriptsThemes(GuiGraphics g, int x, int y, int w, int mx, int my) {
        int bx = x, by = y;
        btn(g, bx, by, 120, 16, "Reload Scripts", mx, my, () -> { LuaScriptManager.get().reloadAll(); status("Scripts reloaded."); });
        btn(g, bx + 126, by, 120, 16, "Open Scripts Folder", mx, my, () -> openPath(LuaScriptManager.get().getScriptsDir()));
        btn(g, bx + 252, by, 120, 16, "Refresh Themes", mx, my, () -> { LuaThemeManager.get().refresh(); status("Themes refreshed."); });
        btn(g, bx + 378, by, 120, 16, "Apply Default Theme", mx, my, () -> { LuaThemeManager.get().applyDefault(); status("Default theme applied."); });
        by += 20;
        btn(g, x, by, 140, 16, "Open Themes Folder", mx, my, () -> { LuaThemeManager.get().ensureDir(); openPath(LuaThemeManager.get().getThemesDir()); });
        btn(g, x + 146, by, 160, 16, "Open Saturnic Folder", mx, my, () -> openPath(CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath()));
        btn(g, x + 312, by, 160, 16, "Copy Theme Path", mx, my, () -> {
            try { MC.keyboardHandler.setClipboard(LuaThemeManager.get().getThemesDir().toString()); status("Theme path copied."); } catch (Exception ignored) {}
        });
        return by + 20;
    }

    private int configFolders(GuiGraphics g, int x, int y, int w, int mx, int my) {
        btn(g, x, y, 120, 16, "Save Config", mx, my, () -> runCommand("config save"));
        btn(g, x + 126, y, 120, 16, "Load Config", mx, my, () -> runCommand("config load"));
        btn(g, x + 252, y, 140, 16, "Open Config Folder", mx, my, () -> openPath(CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath()));
        y += 20;
        FONT_SERVICE.drawText(g, "Config dir: " + CONFIG_SERVICE.getDirectoryProvider().getBaseDir().toPath(), x, y + 2, toRGBA(Theme.textSecondary()), true);
        return y + 16;
    }

    private int quickCommand(GuiGraphics g, int x, int y, int w, int mx, int my) {
        FONT_SERVICE.drawText(g, "Run a Saturnic command (no prefix):", x, y, toRGBA(Theme.textSecondary()), true);
        y += 14;
        int boxW = Math.min(420, w - 80);
        int boxH = 18;
        boolean hov = mx>=x&&mx<=x+boxW&&my>=y&&my<=y+boxH;
        g.fill(x, y, x + boxW, y + boxH, toRGBA(commandFocused ? new Color(45,45,52,255) : new Color(32,32,38,240)));
        g.fill(x, y + boxH - 1, x + boxW, y + boxH, toRGBA(commandFocused || hov ? Theme.accent() : new Color(80,80,90,200)));
        String shown = commandInput.isEmpty() && !commandFocused ? "e.g. toggle esp" : commandInput + (commandFocused ? "_" : "");
        FONT_SERVICE.drawText(g, shown, x + 6, y + 5, toRGBA(commandInput.isEmpty() && !commandFocused ? Theme.textSecondary() : Theme.text()), false);
        // click focus area
        hits.add(new Hit(x, y, boxW, boxH, () -> commandFocused = true));
        btn(g, x + boxW + 8, y, 60, 18, "Run", mx, my, () -> {
            if (!commandInput.isBlank()) { runCommand(commandInput.trim()); commandInput = ""; }
        });
        return y + 24;
    }

    private int diagnostics(GuiGraphics g, int x, int y, int w) {
        long max = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        long total = Runtime.getRuntime().totalMemory() / (1024 * 1024);
        long free = Runtime.getRuntime().freeMemory() / (1024 * 1024);
        long used = total - free;
        int scripts = 0;
        try { scripts = LuaScriptManager.get().getScripts().size(); } catch (Exception ignored) {}
        String[] lines = new String[] {
                "Version: " + DISPLAY_NAME + " " + VERSION + "  |  Active theme: " + LuaThemeManager.get().getActive(),
                "OS: " + System.getProperty("os.name") + " (" + System.getProperty("os.arch") + ")  |  Java: " + System.getProperty("java.version"),
                "FPS: " + MC.getFps() + "  |  RAM: " + used + "MB/" + max + "MB  |  Scripts: " + scripts,
                "UI: " + (LuaThemeManager.get().hasCustomClickGui() ? "Custom Lua ClickGUI active" : "Default ClickGUI")
        };
        for (String line : lines) {
            FONT_SERVICE.drawText(g, line, x, y, toRGBA(Theme.textSecondary()), true);
            y += 12;
        }
        return y;
    }

    private int drawThemes(GuiGraphics g, int x, int y, int w, int mx, int my) {
        List<String> themes = LuaThemeManager.get().getThemes();
        String active = LuaThemeManager.get().getActive();
        FONT_SERVICE.drawText(g, "Select a theme. '+' creates a new Lua theme template and opens it in the IDE. (Lua can also replace the whole ClickGUI)", x, y, toRGBA(Theme.textSecondary()), true);
        y += 14;

        int bx = x;
        int by = y;
        int bw = 120;
        int bh = 18;
        int gap = 6;
        for (String t : themes) {
            boolean selected = t.equalsIgnoreCase(active);
            final String name = t;
            drawThemeChip(g, bx, by, bw, bh, t, selected, mx, my);
            hits.add(new Hit(bx, by, bw, bh, () -> {
                if (name.equalsIgnoreCase("Default")) LuaThemeManager.get().applyDefault();
                else LuaThemeManager.get().applyTheme(name);
                status("Theme: " + LuaThemeManager.get().getActive());
            }));
            bx += bw + gap;
            if (bx + bw > x + w) { bx = x; by += bh + gap; }
        }
        // plus button
        drawThemeChip(g, bx, by, 28, bh, "+", false, mx, my);
        hits.add(new Hit(bx, by, 28, bh, () -> {
            String name = "theme-" + (System.currentTimeMillis() % 10000);
            LuaThemeManager.get().createTemplate(name);
            LuaThemeManager.get().refresh();
            Path p = LuaThemeManager.get().getThemesDir().resolve(name + ".lua");
            status("Created theme template: " + p.getFileName());
            MC.setScreen(SCRIPT_EDITOR_SCREEN);
        }));
        by += bh + 10;
        return by;
    }

    private int drawCustomPanel(GuiGraphics g, LuaThemePanel panel, int x, int y, int w, int mx, int my) {
        for (LuaThemePanel.Line line : panel.lines) {
            if ("button".equalsIgnoreCase(line.type)) {
                btn(g, x, y, Math.min(260, w), 16, line.text, mx, my, () -> runAction(line.action));
                y += 20;
            } else {
                FONT_SERVICE.drawText(g, line.text, x, y + 2, toRGBA(Theme.text()), true);
                y += 14;
            }
        }
        if (panel.lines.isEmpty()) { FONT_SERVICE.drawText(g, "(empty panel)", x, y, toRGBA(Theme.textSecondary()), true); y += 14; }
        return y;
    }

    private void drawThemeChip(GuiGraphics g, int x, int y, int w, int h, String label, boolean selected, int mx, int my) {
        boolean hov = mx>=x&&mx<=x+w&&my>=y&&my<=y+h;
        Color accent = Theme.accent();
        Color bg = selected ? new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 170) : (hov ? new Color(55,55,62,220) : new Color(34,34,40,220));
        g.fill(x, y, x + w, y + h, toRGBA(bg));
        g.fill(x, y + h - 2, x + w, y + h, toRGBA(selected ? accent : new Color(70,70,78,180)));
        int tw = FONT_SERVICE.getWidth(label);
        FONT_SERVICE.drawText(g, label, x + (w - tw) / 2, y + (h - FONT_SERVICE.getHeight()) / 2, toRGBA(Theme.text()), true);
    }

    private void btn(GuiGraphics g, int x, int y, int w, int h, String label, int mx, int my, Runnable action) {
        boolean hov = mx>=x&&mx<=x+w&&my>=y&&my<=y+h;
        Color accent = Theme.accent();
        g.fill(x, y, x + w, y + h, toRGBA(hov ? new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 160) : new Color(40, 40, 46, 220)));
        g.fill(x, y, x + 1, y + h, toRGBA(accent));
        FONT_SERVICE.drawText(g, label, x + 6, y + (h - FONT_SERVICE.getHeight()) / 2, toRGBA(Theme.text()), true);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void status(String s) { this.status = s; }

    private void openPath(Path path) {
        try {
            FilesCreateSafe.ensure(path);
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(path.toFile());
            status("Opened: " + path.getFileName());
        } catch (Exception e) {
            status("Could not open: " + path);
        }
    }

    private void runCommand(String cmd) {
        try {
            COMMAND_SERVICE.getSuggester().getDispatcher().execute(cmd, new me.unknownskittle.saturnic.api.model.command.CommandSource());
            status("Ran: " + cmd);
        } catch (Exception e) {
            status("Command error: " + e.getMessage());
        }
    }

    private void runAction(String action) {
        if (action == null) return;
        if (action.startsWith("command:")) {
            runCommand(action.substring("command:".length()).trim());
        } else if (action.equals("screen:scripts")) {
            MC.setScreen(SCRIPT_EDITOR_SCREEN);
        } else if (action.equals("screen:clickgui")) {
            MC.setScreen(CLICK_GUI_SCREEN);
        } else if (action.equals("theme:default")) {
            LuaThemeManager.get().applyDefault();
            status("Default theme applied.");
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean bl) {
        int mx = UiScale.mouseX(click.x());
        int my = UiScale.mouseY(click.y());
        if (click.button() != 0) return super.mouseClicked(click, bl);

        commandFocused = false; // will be re-set if command box clicked
        // copy hits to avoid concurrent modification
        List<Hit> copy = new ArrayList<>(hits);
        for (Hit h : copy) {
            if (h.contains(mx, my)) {
                h.action().run();
                return true;
            }
        }
        return super.mouseClicked(click, bl);
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        if (keyInput.input() == GLFW.GLFW_KEY_ESCAPE) {
            if (commandFocused) { commandFocused = false; return true; }
            MC.setScreen(CLICK_GUI_SCREEN);
            return true;
        }
        if (commandFocused) {
            if (keyInput.input() == GLFW.GLFW_KEY_ENTER) {
                if (!commandInput.isBlank()) { runCommand(commandInput.trim()); commandInput = ""; }
                return true;
            }
            if (keyInput.input() == GLFW.GLFW_KEY_BACKSPACE) {
                if (!commandInput.isEmpty()) commandInput = commandInput.substring(0, commandInput.length() - 1);
                return true;
            }
            return true;
        }
        return super.keyPressed(keyInput);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (commandFocused) {
            commandInput += input.codepointAsString();
            return true;
        }
        return super.charTyped(input);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll -= (int)(verticalAmount * 18);
        scroll = Math.max(0, scroll);
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }

    // small helper to avoid Files.createDirectories throwing in openPath path
    static class FilesCreateSafe {
        static void ensure(Path p) { try { if (p != null) java.nio.file.Files.createDirectories(p); } catch (Exception ignored) {} }
    }
}
