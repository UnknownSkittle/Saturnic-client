package me.unknownskittle.saturnic.impl.gui.screen;

import me.unknownskittle.saturnic.impl.client.ClientBranding;
import me.unknownskittle.saturnic.impl.gui.Theme;
import me.unknownskittle.saturnic.impl.gui.UiScale;
import me.unknownskittle.saturnic.impl.gui.base.SaturnicScreen;
import me.unknownskittle.saturnic.impl.gui.theme.LuaThemeManager;
import me.unknownskittle.saturnic.impl.gui.theme.LuaThemePanel;
import me.unknownskittle.saturnic.impl.script.LuaScriptManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static me.unknownskittle.saturnic.Saturnic.CLICK_GUI_SCREEN;
import static me.unknownskittle.saturnic.Saturnic.SCRIPT_EDITOR_SCREEN;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;

public class SettingsScreen extends SaturnicScreen {

    private int scroll = 0;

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

        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        Color accent = Theme.accent();

        g.fill(0, 0, dw, dh, toRGBA(new Color(10, 10, 12, 235)));
        g.fill(0, 0, dw, 24, toRGBA(new Color(18, 18, 22, 255)));
        g.fill(0, 23, dw, 24, toRGBA(accent));
        ClientBranding.drawLogo(g, 6, 3, 18);
        FONT_SERVICE.drawText(g, "Settings / Themes", 30, 8, toRGBA(Theme.text()), true);
        drawBtn(g, dw - 80, 4, 68, 16, "Back", mx, my);

        int x = 16;
        int y = 36 - scroll;
        y = drawSection(g, x, y, dw - 32, "Client Settings", mx, my);
        y = drawClientSettings(g, x + 10, y, dw - 52, mx, my) + 10;

        y = drawSection(g, x, y, dw - 32, "Themes (Lua)", mx, my);
        y = drawThemes(g, x + 10, y, dw - 52, mx, my) + 10;

        // custom panels from theme lua
        for (LuaThemePanel p : LuaThemeManager.get().getCustomPanels()) {
            y = drawSection(g, x, y, dw - 32, p.name, mx, my);
            y = drawCustomPanel(g, p, x + 10, y, dw - 52, mx, my) + 10;
        }

        UiScale.restore(g);
        super.render(g, mouseX, mouseY, delta);
    }

    private int drawSection(GuiGraphics g, int x, int y, int w, String title, int mx, int my) {
        g.fill(x, y, x + w, y + 20, toRGBA(new Color(28, 28, 34, 240)));
        g.fill(x, y, x + 2, y + 20, toRGBA(Theme.accent()));
        FONT_SERVICE.drawText(g, title, x + 8, y + 6, toRGBA(Theme.text()), true);
        return y + 26;
    }

    private int drawClientSettings(GuiGraphics g, int x, int y, int w, int mx, int my) {
        FONT_SERVICE.drawText(g, "Common client settings (quick links):", x, y, toRGBA(Theme.textSecondary()), true);
        y += 14;
        drawBtn(g, x, y, 120, 16, "Open ClickGUI", mx, my);
        drawBtn(g, x + 126, y, 120, 16, "Open Scripts IDE", mx, my);
        drawBtn(g, x + 252, y, 140, 16, "Open Themes Folder", mx, my);
        y += 22;
        FONT_SERVICE.drawText(g, "Tip: full module settings are in ClickGUI (Color/ClickGui/etc).", x, y, toRGBA(Theme.textSecondary()), true);
        y += 14;
        return y;
    }

    private int drawThemes(GuiGraphics g, int x, int y, int w, int mx, int my) {
        List<String> themes = LuaThemeManager.get().getThemes();
        String active = LuaThemeManager.get().getActive();
        FONT_SERVICE.drawText(g, "Select a theme. '+' creates a new Lua theme template and opens it in the IDE.", x, y, toRGBA(Theme.textSecondary()), true);
        y += 14;

        int bx = x;
        int by = y;
        int bw = 120;
        int bh = 18;
        int gap = 6;
        for (String t : themes) {
            boolean selected = t.equalsIgnoreCase(active);
            drawThemeChip(g, bx, by, bw, bh, t, selected, mx, my);
            bx += bw + gap;
            if (bx + bw > x + w) { bx = x; by += bh + gap; }
        }
        // plus button
        drawThemeChip(g, bx, by, 28, bh, "+", false, mx, my);
        by += bh + 10;
        return by;
    }

    private int drawCustomPanel(GuiGraphics g, LuaThemePanel panel, int x, int y, int w, int mx, int my) {
        for (LuaThemePanel.Line line : panel.lines) {
            if ("button".equalsIgnoreCase(line.type)) {
                drawBtn(g, x, y, Math.min(260, w), 16, line.text, mx, my);
                y += 20;
            } else {
                FONT_SERVICE.drawText(g, line.text, x, y + 2, toRGBA(Theme.text()), true);
                y += 14;
            }
        }
        if (panel.lines.isEmpty()) { FONT_SERVICE.drawText(g, "(empty panel)", x, y, toRGBA(Theme.textSecondary()), true); y += 14; }
        return y;
    }

    private void drawBtn(GuiGraphics g, int x, int y, int w, int h, String label, int mx, int my) {
        boolean hov = mx>=x&&mx<=x+w&&my>=y&&my<=y+h;
        Color accent = Theme.accent();
        g.fill(x, y, x + w, y + h, toRGBA(hov ? new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 160) : new Color(40, 40, 46, 220)));
        g.fill(x, y, x + 1, y + h, toRGBA(accent));
        FONT_SERVICE.drawText(g, label, x + 6, y + (h - FONT_SERVICE.getHeight()) / 2, toRGBA(Theme.text()), true);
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

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean bl) {
        int mx = UiScale.mouseX(click.x());
        int my = UiScale.mouseY(click.y());
        int dw = UiScale.designWidth();
        if (click.button() != 0) return super.mouseClicked(click, bl);

        if (mx >= dw - 80 && mx <= dw - 12 && my >= 4 && my <= 20) { MC.setScreen(CLICK_GUI_SCREEN); return true; }

        // quick links
        int lx = 26;
        int ly = 36 + 26 + 14 - scroll;
        if (in(mx,my,lx,ly,120,16)) { MC.setScreen(CLICK_GUI_SCREEN); return true; }
        if (in(mx,my,lx+126,ly,120,16)) { MC.setScreen(SCRIPT_EDITOR_SCREEN); return true; }
        if (in(mx,my,lx+252,ly,140,16)) { LuaThemeManager.get().ensureDir(); try { if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(LuaThemeManager.get().getThemesDir().toFile()); } catch (Exception ignored) {} return true; }

        // theme chips
        List<String> themes = LuaThemeManager.get().getThemes();
        int x = 26;
        int y = 36 + 26 + 14 + 22 + 14 + 10 + 26 + 14 - scroll;
        int bx = x; int by = y; int bw = 120; int bh = 18; int gap = 6;
        int w = dw - 52;
        for (String t : themes) {
            if (in(mx,my,bx,by,bw,bh)) {
                if (t.equalsIgnoreCase("Default")) LuaThemeManager.get().applyDefault();
                else LuaThemeManager.get().applyTheme(t);
                return true;
            }
            bx += bw + gap;
            if (bx + bw > x + w) { bx = x; by += bh + gap; }
        }
        // plus
        if (in(mx,my,bx,by,28,bh)) {
            String name = "theme-" + (System.currentTimeMillis() % 10000);
            LuaThemeManager.get().createTemplate(name);
            LuaThemeManager.get().refresh();
            // open in IDE
            Path p = LuaThemeManager.get().getThemesDir().resolve(name + ".lua");
            MC.setScreen(SCRIPT_EDITOR_SCREEN);
            // best-effort: open file in editor by setting selected through reflection? no; just inform
            CHAT_SERVICE.sendRaw("§a[Theme] Created template: " + p.getFileName() + " (open it from file tree)");
            return true;
        }

        // custom panel buttons
        int cy = by + bh + 10;
        for (LuaThemePanel p : LuaThemeManager.get().getCustomPanels()) {
            cy += 26; // section header
            for (LuaThemePanel.Line line : p.lines) {
                if ("button".equalsIgnoreCase(line.type)) {
                    if (in(mx,my,26,cy,Math.min(260, dw-52),16)) { runAction(line.action); return true; }
                    cy += 20;
                } else {
                    cy += 14;
                }
            }
            if (p.lines.isEmpty()) cy += 14;
            cy += 10;
        }

        return super.mouseClicked(click, bl);
    }

    private void runAction(String action) {
        if (action == null) return;
        if (action.startsWith("command:")) {
            String cmd = action.substring("command:".length()).trim();
            try { COMMAND_SERVICE.getSuggester().getDispatcher().execute(cmd, new me.unknownskittle.saturnic.api.model.command.CommandSource()); }
            catch (Exception e) { CHAT_SERVICE.sendRaw("§c[Theme] Action error: " + e.getMessage()); }
        } else if (action.equals("screen:scripts")) {
            MC.setScreen(SCRIPT_EDITOR_SCREEN);
        } else if (action.equals("screen:clickgui")) {
            MC.setScreen(CLICK_GUI_SCREEN);
        } else if (action.equals("theme:default")) {
            LuaThemeManager.get().applyDefault();
        }
    }

    private boolean in(int mx,int my,int x,int y,int w,int h){ return mx>=x&&mx<=x+w&&my>=y&&my<=y+h; }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll -= (int)(verticalAmount * 18);
        scroll = Math.max(0, scroll);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        if (keyInput.input() == GLFW.GLFW_KEY_ESCAPE) { MC.setScreen(CLICK_GUI_SCREEN); return true; }
        return super.keyPressed(keyInput);
    }

    @Override public boolean isPauseScreen() { return false; }
}
