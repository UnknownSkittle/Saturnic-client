package me.unknownskittle.saturnic.impl.gui.screen;

import me.unknownskittle.saturnic.impl.gui.Theme;
import me.unknownskittle.saturnic.impl.gui.UiScale;
import me.unknownskittle.saturnic.impl.gui.base.SaturnicScreen;
import me.unknownskittle.saturnic.impl.script.LuaScript;
import me.unknownskittle.saturnic.impl.script.LuaScriptManager;
import me.unknownskittle.saturnic.impl.client.ClientBranding;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.Saturnic.CLICK_GUI_SCREEN;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;

public class ScriptEditorScreen extends SaturnicScreen {

    private final List<Path> files = new ArrayList<>();
    private Path selectedFile = null;
    private final List<String> lines = new ArrayList<>();
    private int cursorLine = 0;
    private int cursorCol = 0;
    private int scrollY = 0;
    private int treeScroll = 0;
    private int termScroll = 0;
    private final List<String> terminal = new ArrayList<>();
    private String termInput = "";
    private boolean termFocused = false;
    private boolean editorFocused = true;
    private String status = "";

    // layout
    private int leftW = 170;
    private int termH = 110;

    public ScriptEditorScreen() {
        super(Component.literal("Saturnic Scripts"));
        lines.add("");
        log("Script IDE ready. Commands: help, reload, save, list, clear, toggle <name>");
    }

    @Override
    protected void init() {
        super.init();
        UiScale.update();
        refreshFiles();
        if (selectedFile == null && !files.isEmpty()) openFile(files.get(0));
    }

    private void refreshFiles() {
        files.clear();
        try {
            LuaScriptManager.get().ensureDir();
            try (Stream<Path> s = Files.list(LuaScriptManager.get().getScriptsDir())) {
                s.filter(p -> {
                    String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                    return n.endsWith(".lua") || n.endsWith(".txt") || n.endsWith(".json");
                }).sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT))).forEach(files::add);
            }
        } catch (Exception e) {
            log("[err] " + e.getMessage());
        }
    }

    private void openFile(Path p) {
        try {
            selectedFile = p;
            lines.clear();
            String content = Files.exists(p) ? Files.readString(p, StandardCharsets.UTF_8) : "";
            content = content.replace("\r\n", "\n").replace("\r", "\n");
            if (content.isEmpty()) lines.add("");
            else for (String line : content.split("\n", -1)) lines.add(line);
            cursorLine = 0; cursorCol = 0; scrollY = 0;
            editorFocused = true; termFocused = false;
            status = "Opened " + p.getFileName();
        } catch (Exception e) {
            log("[err] open: " + e.getMessage());
        }
    }

    private void saveFile() {
        if (selectedFile == null) { log("[err] no file selected"); return; }
        try {
            Files.createDirectories(selectedFile.getParent());
            Files.writeString(selectedFile, String.join("\n", lines), StandardCharsets.UTF_8);
            status = "Saved " + selectedFile.getFileName();
            log("Saved " + selectedFile.getFileName());
        } catch (Exception e) {
            log("[err] save: " + e.getMessage());
        }
    }

    private void newFile() {
        try {
            Path dir = LuaScriptManager.get().getScriptsDir();
            Files.createDirectories(dir);
            String base = "script";
            int i = 1;
            Path p;
            do { p = dir.resolve(base + i + ".lua"); i++; } while (Files.exists(p));
            Files.writeString(p, "-- " + p.getFileName() + "\n\nfunction onTick()\nend\n", StandardCharsets.UTF_8);
            refreshFiles();
            openFile(p);
            log("Created " + p.getFileName());
        } catch (Exception e) {
            log("[err] new file: " + e.getMessage());
        }
    }

    private void log(String msg) {
        terminal.add(msg);
        while (terminal.size() > 300) terminal.remove(0);
        termScroll = Integer.MAX_VALUE;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        UiScale.update();
        int smx = UiScale.mouseX(mouseX);
        int smy = UiScale.mouseY(mouseY);
        UiScale.apply(g);

        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        Color accent = Theme.accent();

        // background
        g.fill(0, 0, dw, dh, toRGBA(new Color(10, 10, 12, 235)));

        // top bar
        g.fill(0, 0, dw, 24, toRGBA(new Color(18, 18, 22, 255)));
        g.fill(0, 23, dw, 24, toRGBA(accent));
        ClientBranding.drawLogo(g, 6, 3, 18);
        FONT_SERVICE.drawText(g, "Scripts IDE", 30, 8, toRGBA(Theme.text()), true);
        String right = selectedFile == null ? "no file" : selectedFile.getFileName().toString();
        FONT_SERVICE.drawText(g, right, dw - 8 - FONT_SERVICE.getWidth(right), 8, toRGBA(Theme.textSecondary()), true);

        // layout rects
        int top = 28;
        int pad = 6;
        int treeX = pad;
        int treeY = top;
        int treeH = dh - top - pad;
        int editorX = treeX + leftW + pad;
        int editorW = dw - editorX - pad;
        int editorH = dh - top - termH - pad * 2;
        int termY = top + editorH + pad;
        int termW = editorW;

        // panels
        drawPanel(g, treeX, treeY, leftW, treeH, "Files");
        drawPanel(g, editorX, treeY, editorW, editorH, "Editor");
        drawPanel(g, editorX, termY, termW, termH, "Terminal");

        // file tree
        renderTree(g, treeX, treeY, leftW, treeH, smx, smy);

        // editor
        renderEditor(g, editorX, treeY, editorW, editorH, smx, smy);

        // terminal
        renderTerminal(g, editorX, termY, termW, termH, smx, smy);

        // top buttons (right side of top bar)
        drawTopButton(g, dw - 260, 4, 56, 16, "Save", smx, smy);
        drawTopButton(g, dw - 200, 4, 56, 16, "Reload", smx, smy);
        drawTopButton(g, dw - 140, 4, 56, 16, "New", smx, smy);
        drawTopButton(g, dw - 80, 4, 68, 16, "Open Folder", smx, smy, true);

        // status
        if (status != null && !status.isEmpty()) {
            FONT_SERVICE.drawText(g, status, editorX + 6, treeY + editorH - 12, toRGBA(Theme.textSecondary()), true);
        }

        UiScale.restore(g);
        super.render(g, mouseX, mouseY, delta);
    }

    private void drawPanel(GuiGraphics g, int x, int y, int w, int h, String title) {
        Color accent = Theme.accent();
        g.fill(x, y, x + w, y + h, toRGBA(new Color(20, 20, 24, 245)));
        g.fill(x, y, x + w, y + 18, toRGBA(new Color(30, 30, 36, 255)));
        g.fill(x, y + 18, x + w, y + 19, toRGBA(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 160)));
        drawBorder(g, x, y, w, h, toRGBA(new Color(55, 55, 62, 180)));
        FONT_SERVICE.drawText(g, title, x + 6, y + 5, toRGBA(Theme.text()), true);
    }

    private void drawBorder(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void drawTopButton(GuiGraphics g, int x, int y, int w, int h, String label, int mx, int my) { drawTopButton(g,x,y,w,h,label,mx,my,false); }
    private void drawTopButton(GuiGraphics g, int x, int y, int w, int h, String label, int mx, int my, boolean small) {
        boolean hov = mx >= x && mx <= x + w && my >= y && my <= y + h;
        Color accent = Theme.accent();
        g.fill(x, y, x + w, y + h, toRGBA(hov ? new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 170) : new Color(40, 40, 46, 220)));
        drawBorder(g, x, y, w, h, toRGBA(new Color(70, 70, 78, 180)));
        String t = label;
        int tw = FONT_SERVICE.getWidth(t);
        if (tw > w - 4) { t = "Open"; tw = FONT_SERVICE.getWidth(t); }
        FONT_SERVICE.drawText(g, t, x + (w - tw) / 2, y + (h - FONT_SERVICE.getHeight()) / 2, toRGBA(Theme.text()), true);
    }

    private boolean in(int mx,int my,int x,int y,int w,int h){ return mx>=x&&mx<=x+w&&my>=y&&my<=y+h; }

    private void renderTree(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        int cy = y + 22 - treeScroll;
        int lineH = FONT_SERVICE.getHeight() + 5;
        for (Path p : files) {
            boolean sel = selectedFile != null && selectedFile.equals(p);
            boolean hov = in(mx,my,x+2,cy,w-4,lineH-1);
            if (sel) g.fill(x+2, cy-1, x+w-2, cy+lineH-2, toRGBA(new Color(Theme.accent().getRed(), Theme.accent().getGreen(), Theme.accent().getBlue(), 90)));
            else if (hov) g.fill(x+2, cy-1, x+w-2, cy+lineH-2, 0x22FFFFFF);
            String name = p.getFileName().toString();
            LuaScript script = findScript(name);
            String prefix = script != null && script.isEnabled() ? "● " : "○ ";
            int color = script != null && script.isEnabled() ? toRGBA(new Color(120, 255, 140, 255)) : toRGBA(Theme.textSecondary());
            FONT_SERVICE.drawText(g, prefix + name, x + 6, cy, sel ? toRGBA(Theme.text()) : color, true);
            cy += lineH;
        }
    }

    private LuaScript findScript(String fileName) {
        String base = fileName.toLowerCase(Locale.ROOT).endsWith(".lua") ? fileName.substring(0, fileName.length()-4) : fileName;
        for (LuaScript s : LuaScriptManager.get().getScripts()) if (s.getName().equalsIgnoreCase(base)) return s;
        return null;
    }

    private void renderEditor(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        int contentX = x + 42;
        int contentY = y + 22;
        int contentH = h - 40;
        int lineH = FONT_SERVICE.getHeight() + 3;
        int visible = Math.max(1, contentH / lineH);
        clampCursor();
        if (cursorLine < scrollY) scrollY = cursorLine;
        if (cursorLine >= scrollY + visible) scrollY = cursorLine - visible + 1;
        scrollY = Math.max(0, Math.min(scrollY, Math.max(0, lines.size() - visible)));

        // gutter
        g.fill(x + 1, y + 19, x + 36, y + h - 1, toRGBA(new Color(16,16,18,255)));
        g.fill(x + 36, y + 19, x + 37, y + h - 1, toRGBA(new Color(55,55,62,180)));

        for (int i = 0; i < visible && scrollY + i < lines.size(); i++) {
            int li = scrollY + i;
            int yy = contentY + i * lineH;
            String ln = String.valueOf(li + 1);
            FONT_SERVICE.drawText(g, ln, x + 32 - FONT_SERVICE.getWidth(ln), yy, toRGBA(new Color(120,120,130,255)), true);
            drawHighlightedLine(g, lines.get(li), contentX, yy);
            if (editorFocused && li == cursorLine) {
                int cx = contentX + FONT_SERVICE.getWidth(safeSub(lines.get(li), 0, cursorCol));
                g.fill(cx, yy - 1, cx + 1, yy + FONT_SERVICE.getHeight() + 1, toRGBA(Theme.accent()));
            }
        }
    }

    private void drawHighlightedLine(GuiGraphics g, String line, int x, int y) {
        if (line == null) line = "";
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            // comment
            if (c == '-' && i + 1 < line.length() && line.charAt(i + 1) == '-') {
                String rest = line.substring(i);
                FONT_SERVICE.drawText(g, rest, x, y, 0xFF6A9955, true);
                return;
            }
            // string
            if (c == '"' || c == '\'') {
                int j = i + 1;
                while (j < line.length()) {
                    if (line.charAt(j) == '\\') { j += 2; continue; }
                    if (line.charAt(j) == c) { j++; break; }
                    j++;
                }
                String tok = line.substring(i, Math.min(j, line.length()));
                FONT_SERVICE.drawText(g, tok, x, y, 0xFFCE9178, true);
                x += FONT_SERVICE.getWidth(tok);
                i = Math.min(j, line.length());
                continue;
            }
            // number
            if (Character.isDigit(c)) {
                int j = i;
                while (j < line.length() && (Character.isDigit(line.charAt(j)) || line.charAt(j) == '.')) j++;
                String tok = line.substring(i, j);
                FONT_SERVICE.drawText(g, tok, x, y, 0xFFB5CEA8, true);
                x += FONT_SERVICE.getWidth(tok);
                i = j;
                continue;
            }
            // identifier / keyword
            if (Character.isLetter(c) || c == '_') {
                int j = i;
                while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '_')) j++;
                String tok = line.substring(i, j);
                int color = isKeyword(tok) ? 0xFF569CD6 : (isBuiltin(tok) ? 0xFFDCDCAA : 0xFFD4D4D4);
                FONT_SERVICE.drawText(g, tok, x, y, color, true);
                x += FONT_SERVICE.getWidth(tok);
                i = j;
                continue;
            }
            // symbols
            String tok = String.valueOf(c);
            FONT_SERVICE.drawText(g, tok, x, y, 0xFFD4D4D4, true);
            x += FONT_SERVICE.getWidth(tok);
            i++;
        }
    }

    private boolean isKeyword(String t) {
        return switch (t) {
            case "and","break","do","else","elseif","end","false","for","function","goto","if","in","local","nil","not","or","repeat","return","then","true","until","while" -> true;
            default -> false;
        };
    }
    private boolean isBuiltin(String t) {
        return switch (t) {
            case "client","player","world","events","settings","onTick","onRender2D","onRender3D","onPacketSend","onPacketReceive","onEnable","onDisable","onUpdate" -> true;
            default -> false;
        };
    }

    private void renderTerminal(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        int lineH = FONT_SERVICE.getHeight() + 2;
        int inputH = 16;
        int outY = y + 22;
        int outH = h - 24 - inputH;
        int visible = Math.max(1, outH / lineH);
        int maxScroll = Math.max(0, terminal.size() - visible);
        termScroll = Math.max(0, Math.min(termScroll, maxScroll));

        int yy = outY;
        for (int i = termScroll; i < Math.min(terminal.size(), termScroll + visible); i++) {
            String line = terminal.get(i);
            int color = line.startsWith("[err]") ? 0xFFFF7777 : (line.startsWith(">") ? 0xFF88CCFF : 0xFFCCCCCC);
            FONT_SERVICE.drawText(g, line, x + 6, yy, color, true);
            yy += lineH;
        }

        // input box
        int iy = y + h - inputH - 4;
        boolean hov = in(mx,my,x+4,iy,w-8,inputH);
        g.fill(x + 4, iy, x + w - 4, iy + inputH, toRGBA(hov || termFocused ? new Color(35,35,42,255) : new Color(28,28,32,255)));
        drawBorder(g, x + 4, iy, w - 8, inputH, toRGBA(termFocused ? Theme.accent() : new Color(70,70,78,180)));
        String prompt = "> " + termInput + (termFocused ? "_" : "");
        FONT_SERVICE.drawText(g, prompt, x + 8, iy + 4, toRGBA(Theme.text()), true);
    }

    private void clampCursor() {
        if (lines.isEmpty()) lines.add("");
        cursorLine = Math.max(0, Math.min(cursorLine, lines.size() - 1));
        cursorCol = Math.max(0, Math.min(cursorCol, lines.get(cursorLine).length()));
    }

    private String safeSub(String s, int a, int b) {
        if (s == null) return "";
        a = Math.max(0, Math.min(a, s.length()));
        b = Math.max(a, Math.min(b, s.length()));
        return s.substring(a, b);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean bl) {
        double smx = UiScale.mouseX(click.x());
        double smy = UiScale.mouseY(click.y());
        int mx = (int) smx, my = (int) smy;
        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        int top = 28; int pad = 6;
        int treeX = pad, treeY = top, treeH = dh - top - pad;
        int editorX = treeX + leftW + pad;
        int editorW = dw - editorX - pad;
        int editorH = dh - top - termH - pad * 2;
        int termY = top + editorH + pad;
        int termW = editorW;

        // top buttons
        if (in(mx,my,dw - 260, 4, 56, 16)) { saveFile(); return true; }
        if (in(mx,my,dw - 200, 4, 56, 16)) { LuaScriptManager.get().reloadAll(); refreshFiles(); log("Reloaded scripts."); return true; }
        if (in(mx,my,dw - 140, 4, 56, 16)) { newFile(); return true; }
        if (in(mx,my,dw - 80, 4, 68, 16)) { LuaScriptManager.get().openFolder(); log("Opened scripts folder."); return true; }

        // tree click
        if (in(mx,my,treeX, treeY, leftW, treeH)) {
            int cy = treeY + 22 - treeScroll;
            int lineH = FONT_SERVICE.getHeight() + 5;
            for (Path p : files) {
                if (in(mx,my,treeX+2, cy, leftW-4, lineH-1)) { openFile(p); return true; }
                cy += lineH;
            }
            editorFocused = false; termFocused = false;
            return true;
        }

        // editor click
        if (in(mx,my,editorX, treeY, editorW, editorH)) {
            editorFocused = true; termFocused = false;
            int contentX = editorX + 42;
            int contentY = treeY + 22;
            int lineH = FONT_SERVICE.getHeight() + 3;
            int relY = my - contentY;
            int line = scrollY + Math.max(0, relY / lineH);
            cursorLine = Math.max(0, Math.min(line, lines.size() - 1));
            String s = lines.get(cursorLine);
            int relX = mx - contentX;
            int col = 0;
            int best = 0;
            for (int i = 0; i <= s.length(); i++) {
                int wpx = FONT_SERVICE.getWidth(safeSub(s,0,i));
                if (wpx <= relX) best = i;
            }
            cursorCol = best;
            return true;
        }

        // terminal click
        if (in(mx,my,editorX, termY, termW, termH)) {
            termFocused = in(mx,my,editorX+4, termY + termH - 20, termW-8, 16);
            editorFocused = !termFocused;
            return true;
        }

        termFocused = false;
        return super.mouseClicked(click, bl);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double smx = UiScale.mouseX(mouseX);
        double smy = UiScale.mouseY(mouseY);
        int mx = (int) smx, my = (int) smy;
        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        int top = 28; int pad = 6;
        int treeX = pad, treeY = top, treeH = dh - top - pad;
        int editorX = treeX + leftW + pad;
        int editorW = dw - editorX - pad;
        int editorH = dh - top - termH - pad * 2;
        int termY = top + editorH + pad;
        int termW = editorW;

        if (in(mx,my,treeX,treeY,leftW,treeH)) {
            treeScroll -= (int)(verticalAmount * 10);
            treeScroll = Math.max(0, treeScroll);
            return true;
        }
        if (in(mx,my,editorX,treeY,editorW,editorH)) {
            scrollY -= (int) verticalAmount * 2;
            scrollY = Math.max(0, Math.min(scrollY, Math.max(0, lines.size()-1)));
            return true;
        }
        if (in(mx,my,editorX,termY,termW,termH)) {
            termScroll -= (int) verticalAmount * 2;
            int lineH = FONT_SERVICE.getHeight() + 2;
            int visible = Math.max(1, (termH - 24 - 16) / lineH);
            termScroll = Math.max(0, Math.min(termScroll, Math.max(0, terminal.size()-visible)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        int keyCode = keyInput.input();
        boolean ctrl = (keyInput.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;

        if (ctrl && keyCode == GLFW.GLFW_KEY_S) { saveFile(); return true; }
        if (ctrl && keyCode == GLFW.GLFW_KEY_R) { LuaScriptManager.get().reloadAll(); refreshFiles(); log("Reloaded scripts."); return true; }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            MC.setScreen(CLICK_GUI_SCREEN);
            return true;
        }

        if (termFocused) {
            if (keyCode == GLFW.GLFW_KEY_ENTER) { runTerminalCommand(termInput); termInput = ""; return true; }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) { if (!termInput.isEmpty()) termInput = termInput.substring(0, termInput.length()-1); return true; }
            if (keyCode == GLFW.GLFW_KEY_TAB) { termFocused = false; editorFocused = true; return true; }
            return super.keyPressed(keyInput);
        }

        if (editorFocused) {
            if (keyCode == GLFW.GLFW_KEY_TAB) { insertText("  "); return true; }
            if (keyCode == GLFW.GLFW_KEY_ENTER) { splitLine(); return true; }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) { backspace(); return true; }
            if (keyCode == GLFW.GLFW_KEY_DELETE) { deleteChar(); return true; }
            if (keyCode == GLFW.GLFW_KEY_LEFT) { moveLeft(); return true; }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) { moveRight(); return true; }
            if (keyCode == GLFW.GLFW_KEY_UP) { moveUp(); return true; }
            if (keyCode == GLFW.GLFW_KEY_DOWN) { moveDown(); return true; }
            if (keyCode == GLFW.GLFW_KEY_HOME) { cursorCol = 0; return true; }
            if (keyCode == GLFW.GLFW_KEY_END) { cursorCol = lines.get(cursorLine).length(); return true; }
        }

        return super.keyPressed(keyInput);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        String s = input.codepointAsString();
        if (s == null || s.isEmpty()) return super.charTyped(input);
        char c = s.charAt(0);
        if (Character.isISOControl(c)) return super.charTyped(input);

        if (termFocused) {
            termInput += s;
            return true;
        }
        if (editorFocused) {
            insertText(s);
            return true;
        }
        return super.charTyped(input);
    }

    private void insertText(String text) {
        clampCursor();
        String line = lines.get(cursorLine);
        lines.set(cursorLine, line.substring(0, cursorCol) + text + line.substring(cursorCol));
        cursorCol += text.length();
    }

    private void splitLine() {
        clampCursor();
        String line = lines.get(cursorLine);
        String left = line.substring(0, cursorCol);
        String right = line.substring(cursorCol);
        String indent = "";
        for (int i = 0; i < left.length(); i++) { if (left.charAt(i) == ' ' || left.charAt(i) == '\t') indent += left.charAt(i); else break; }
        lines.set(cursorLine, left);
        lines.add(cursorLine + 1, indent + right);
        cursorLine++;
        cursorCol = indent.length();
    }

    private void backspace() {
        clampCursor();
        String line = lines.get(cursorLine);
        if (cursorCol > 0) {
            lines.set(cursorLine, line.substring(0, cursorCol - 1) + line.substring(cursorCol));
            cursorCol--;
        } else if (cursorLine > 0) {
            String prev = lines.get(cursorLine - 1);
            cursorCol = prev.length();
            lines.set(cursorLine - 1, prev + line);
            lines.remove(cursorLine);
            cursorLine--;
        }
    }

    private void deleteChar() {
        clampCursor();
        String line = lines.get(cursorLine);
        if (cursorCol < line.length()) {
            lines.set(cursorLine, line.substring(0, cursorCol) + line.substring(cursorCol + 1));
        } else if (cursorLine < lines.size() - 1) {
            lines.set(cursorLine, line + lines.get(cursorLine + 1));
            lines.remove(cursorLine + 1);
        }
    }

    private void moveLeft() { clampCursor(); if (cursorCol > 0) cursorCol--; else if (cursorLine > 0) { cursorLine--; cursorCol = lines.get(cursorLine).length(); } }
    private void moveRight() { clampCursor(); String line = lines.get(cursorLine); if (cursorCol < line.length()) cursorCol++; else if (cursorLine < lines.size()-1) { cursorLine++; cursorCol = 0; } }
    private void moveUp() { if (cursorLine > 0) { cursorLine--; clampCursor(); } }
    private void moveDown() { if (cursorLine < lines.size()-1) { cursorLine++; clampCursor(); } }

    private void runTerminalCommand(String raw) {
        String cmd = raw == null ? "" : raw.trim();
        if (cmd.isEmpty()) return;
        log("> " + cmd);
        String[] parts = cmd.split("\\s+", 2);
        String op = parts[0].toLowerCase(Locale.ROOT);
        String arg = parts.length > 1 ? parts[1].trim() : "";
        switch (op) {
            case "help" -> {
                log("Commands: help, clear, list, reload, save, open <name>, toggle <name>, new");
            }
            case "clear" -> terminal.clear();
            case "list" -> {
                refreshFiles();
                for (Path p : files) log(" - " + p.getFileName());
            }
            case "reload" -> { LuaScriptManager.get().reloadAll(); refreshFiles(); log("Reloaded."); }
            case "save" -> saveFile();
            case "new" -> newFile();
            case "open" -> {
                if (arg.isEmpty()) { log("[err] usage: open <name>"); break; }
                Path p = LuaScriptManager.get().getScriptsDir().resolve(arg.endsWith(".lua") ? arg : arg + ".lua");
                if (!Files.exists(p)) { log("[err] not found: " + p.getFileName()); break; }
                refreshFiles(); openFile(p);
            }
            case "toggle" -> {
                if (arg.isEmpty()) { log("[err] usage: toggle <name>"); break; }
                LuaScript target = null;
                for (LuaScript s : LuaScriptManager.get().getScripts()) if (s.getName().equalsIgnoreCase(arg)) { target = s; break; }
                if (target == null) { log("[err] script not found (reload first?): " + arg); break; }
                LuaScriptManager.get().toggle(target);
            }
            default -> log("[err] unknown command. try: help");
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
