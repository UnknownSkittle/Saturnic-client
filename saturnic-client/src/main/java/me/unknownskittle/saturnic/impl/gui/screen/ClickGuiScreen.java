package me.unknownskittle.saturnic.impl.gui.screen;

import me.unknownskittle.saturnic.api.core.config.ConfigMode;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.impl.feature.client.ClickGuiFeature;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import me.unknownskittle.saturnic.impl.gui.Theme;
import me.unknownskittle.saturnic.impl.gui.UiScale;
import me.unknownskittle.saturnic.impl.client.ClientBranding;
import me.unknownskittle.saturnic.impl.gui.theme.LuaThemeManager;
import me.unknownskittle.saturnic.impl.gui.theme.LuaClickGuiBridge;
import me.unknownskittle.saturnic.impl.gui.base.SaturnicScreen;
import me.unknownskittle.saturnic.impl.gui.component.ConsolePanelComponent;
import me.unknownskittle.saturnic.impl.gui.component.ScriptsPanelComponent;
import me.unknownskittle.saturnic.impl.gui.component.panel.CategoryPanel;
import me.unknownskittle.saturnic.impl.gui.component.panel.FeaturePanel;
import me.unknownskittle.saturnic.impl.gui.entry.ConfigEntry;
import me.unknownskittle.saturnic.impl.gui.entry.PluginEntry;
import me.unknownskittle.saturnic.impl.gui.entry.SocialEntry;
import me.unknownskittle.saturnic.api.core.socials.SocialsStatus;
import me.unknownskittle.saturnic.impl.gui.widget.ActionItem;
import me.unknownskittle.saturnic.impl.gui.base.BaseEntry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.api.util.ColorUtils.toRGBA;
import static me.unknownskittle.saturnic.Saturnic.*;

public class ClickGuiScreen extends SaturnicScreen {

    private final Map<FeatureCategory, Point> categoryPositions = new HashMap<>();
    private final Map<FeatureCategory, CategoryPanel> categoryPanels = new LinkedHashMap<>();
    private final Map<FeatureCategory, Boolean> categoryVisible = new HashMap<>();
    private final List<FeatureCategory> categories = new ArrayList<>();

    private boolean draggingCategory = false;
    private FeatureCategory draggedCategory = null;
    private int dragStartX, dragStartY;
    private int initialCategoryX, initialCategoryY;

    // Legacy field kept for other screens that still use the old scaling model.
    public float scale = 1f;

    // Search
    private boolean searchFocused = false;
    private String searchQuery = "";

    // Floating windows (Window Manager mode)
    private final List<FloatingWindow<?>> floatingWindows = new ArrayList<>();
    private boolean floatingWindowsInitialized = false;
    private boolean windowsOpen = false;
    private boolean scriptsOpen = false;
    private ScriptsPanelComponent scriptsPanel = null;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path WINDOWS_LAYOUT_PATH = Path.of("saturnic", "gui", "windows.json");

    private int lastDesignW = -1;
    private int lastDesignH = -1;

    public ClickGuiScreen() {
        super(Component.literal("Saturnic GUI"));
        refreshPanels();
    }

    @Override
    protected void init() {
        super.init();
        UiScale.update();
        lastDesignW = -1;
        lastDesignH = -1;
        refreshPanels();
        var customGui = LuaThemeManager.get().getCustomClickGui();
        if (customGui != null) LuaClickGuiBridge.callInit(customGui);
    }

    public void refreshPanels() {
        UiScale.update();
        Map<FeatureCategory, Point> oldPositions = new HashMap<>(categoryPositions);
        Map<FeatureCategory, Boolean> oldExpanded = new HashMap<>();
        for (Map.Entry<FeatureCategory, CategoryPanel> e : categoryPanels.entrySet()) {
            oldExpanded.put(e.getKey(), e.getValue().isExpanded());
        }

        categoryPositions.clear();
        categoryPanels.clear();
        categories.clear();

        for (FeatureCategory category : FeatureCategory.getAll()) {
            if ("hud".equalsIgnoreCase(category.getName())) continue;
            categories.add(category);
            categoryVisible.putIfAbsent(category, Boolean.TRUE);
        }

        layoutCategories(new HashMap<>());
        clampAllPositions();

        // Rebuild panels
        for (FeatureCategory category : categories) {
            CategoryPanel panel = new CategoryPanel(category.getName());
            Boolean wasExpanded = oldExpanded.get(category);
            if (wasExpanded != null) panel.setExpanded(wasExpanded);

            List<Feature> features = new ArrayList<>(FEATURE_SERVICE.getStorage().getByCategory(category));
            features.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (Feature feature : features) {
                panel.addPanel(new FeaturePanel(feature));
            }
            categoryPanels.put(category, panel);
        }

        applySearchFilter();
        lastDesignW = UiScale.designWidth();
        lastDesignH = UiScale.designHeight();
    }

    private void layoutCategories(Map<FeatureCategory, Point> oldPositions) {
        int designW = UiScale.designWidth();
        int designH = UiScale.designHeight();

        List<FeatureCategory> visibleCats = new ArrayList<>();
        for (FeatureCategory c : categories) {
            if (isCategoryVisible(c)) visibleCats.add(c);
        }
        if (visibleCats.isEmpty()) return;

        int totalW = visibleCats.size() * Theme.COLUMN_WIDTH + (visibleCats.size() - 1) * Theme.COLUMN_GAP;
        int startX = Math.max(4, (designW - totalW) / 2);
        int x = startX;
        int y = Theme.COLUMN_TOP;
        int rowMaxBottom = y;

        boolean forceAuto = shouldAutoArrange(oldPositions, designW, designH);

        for (FeatureCategory category : visibleCats) {
            Point old = oldPositions.get(category);
            Point pos;
            if (!forceAuto && old != null) {
                pos = new Point(clamp(old.x, 0, Math.max(0, designW - Theme.COLUMN_WIDTH)),
                        clamp(old.y, 0, Math.max(0, designH - Theme.HEADER_HEIGHT)));
            } else {
                if (x + Theme.COLUMN_WIDTH > designW - 4 && x > startX) {
                    x = startX;
                    y = Math.max(y + Theme.HEADER_HEIGHT + Theme.COLUMN_GAP, rowMaxBottom + Theme.COLUMN_GAP);
                }
                pos = new Point(x, y);
                x += Theme.COLUMN_WIDTH + Theme.COLUMN_GAP;
            }
            categoryPositions.put(category, pos);
            rowMaxBottom = Math.max(rowMaxBottom, pos.y + Theme.HEADER_HEIGHT);
        }

        // ensure hidden categories keep sane positions
        for (FeatureCategory category : categories) {
            if (categoryPositions.containsKey(category)) continue;
            Point old = oldPositions.get(category);
            if (old != null) {
                categoryPositions.put(category, new Point(clamp(old.x, 0, Math.max(0, designW - Theme.COLUMN_WIDTH)),
                        clamp(old.y, 0, Math.max(0, designH - Theme.HEADER_HEIGHT))));
            } else {
                categoryPositions.put(category, new Point(4, Theme.COLUMN_TOP));
            }
        }
    }

    private boolean shouldAutoArrange(Map<FeatureCategory, Point> oldPositions, int designW, int designH) {
        if (oldPositions.isEmpty()) return true;
        // If the available design space changed, reflow to avoid off-screen columns.
        if (lastDesignW != -1 && lastDesignH != -1 && (lastDesignW != designW || lastDesignH != designH)) {
            return true;
        }
        for (FeatureCategory c : categories) {
            if (!isCategoryVisible(c)) continue;
            Point p = oldPositions.get(c);
            if (p == null) return true;
            if (p.x < 0 || p.y < 0 || p.x > Math.max(0, designW - Theme.COLUMN_WIDTH) || p.y > Math.max(0, designH - Theme.HEADER_HEIGHT)) {
                return true;
            }
        }
        // overlap detection
        List<FeatureCategory> visible = new ArrayList<>();
        for (FeatureCategory c : categories) if (isCategoryVisible(c)) visible.add(c);
        for (int i = 0; i < visible.size(); i++) {
            Point a = oldPositions.get(visible.get(i));
            if (a == null) continue;
            for (int j = i + 1; j < visible.size(); j++) {
                Point b = oldPositions.get(visible.get(j));
                if (b == null) continue;
                boolean overlapX = a.x < b.x + Theme.COLUMN_WIDTH && a.x + Theme.COLUMN_WIDTH > b.x;
                boolean overlapY = a.y < b.y + Theme.HEADER_HEIGHT && a.y + Theme.HEADER_HEIGHT > b.y;
                if (overlapX && overlapY) return true;
            }
        }
        return false;
    }

    private boolean isCategoryVisible(FeatureCategory category) {
        return categoryVisible.getOrDefault(category, Boolean.TRUE);
    }

    private void setCategoryVisible(FeatureCategory category, boolean visible) {
        categoryVisible.put(category, visible);
        Map<FeatureCategory, Point> old = new HashMap<>(categoryPositions);
        layoutCategories(old);
        clampAllPositions();
    }

    private void clampAllPositions() {
        int designW = UiScale.designWidth();
        int designH = UiScale.designHeight();
        for (Point pos : categoryPositions.values()) {
            if (pos == null) continue;
            int minX = 0;
            int maxX = Math.max(0, designW - Theme.COLUMN_WIDTH);
            int minY = 0;
            int maxY = Math.max(0, designH - Theme.HEADER_HEIGHT);
            pos.x = clamp(pos.x, minX, maxX);
            pos.y = clamp(pos.y, minY, maxY);
        }
    }

    private void ensureLayoutFits() {
        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        if (dw != lastDesignW || dh != lastDesignH) {
            Map<FeatureCategory, Point> old = new HashMap<>(categoryPositions);
            layoutCategories(old);
            lastDesignW = dw;
            lastDesignH = dh;
        }
        clampAllPositions();
    }

    public String getSearchQuery() {
        return searchQuery;
    }

    private void applySearchFilter() {
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        for (CategoryPanel panel : categoryPanels.values()) {
            panel.setFilter(q);
        }
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        UiScale.update();
        ensureLayoutFits();

        // No full-screen dimming. Optional blur only.
        ClickGuiFeature gui = FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class);
        // (background dim is intentionally not rendered)

        int smx = UiScale.mouseX(mouseX);
        int smy = UiScale.mouseY(mouseY);

        UiScale.apply(context);

        // Lua custom clickgui (full replacement)
        var customGui = LuaThemeManager.get().getCustomClickGui();
        if (customGui != null) {
            boolean ok = LuaClickGuiBridge.render(customGui, context, smx, smy);
            if (ok) {
                UiScale.restore(context);
                super.render(context, mouseX, mouseY, delta);
                return;
            }
            // if custom render fails, fall back to default
        }

        renderTopBar(context, smx, smy);
        renderDock(context, smx, smy);

        for (FeatureCategory category : categories) {
            if (!isCategoryVisible(category)) continue;
            Point pos = categoryPositions.get(category);
            CategoryPanel panel = categoryPanels.get(category);
            if (pos == null || panel == null) continue;
            panel.render(context, FONT_SERVICE.rendererProvider.getRenderer(), pos.x, pos.y, smx, smy);
        }

        if (windowsOpen) {
            for (FloatingWindow<?> fw : floatingWindows) {
                if (fw.visible) {
                    clampFloatingWindow(fw.panel());
                    fw.panel().render(context, FONT_SERVICE.rendererProvider.getRenderer(), smx, smy);
                }
            }
        }
        if (scriptsOpen && scriptsPanel != null) {
            clampScriptsPanel();
            scriptsPanel.render(context, FONT_SERVICE.rendererProvider.getRenderer(), smx, smy);
        }

        UiScale.restore(context);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void renderBackground(GuiGraphics context, int i, int j, float f) {
        ClickGuiFeature gui = FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class);
        if (MC.level != null && gui != null && gui.blur.get()) {
            this.renderBlurredBackground(context);
        }
        // No dim/background fill.
    }

    private void renderTopBar(GuiGraphics context, int mouseX, int mouseY) {
        int chipH = 18;
        int iconW = 20;
        int searchW = 18;
        int pad = Theme.TOP_BAR_PAD_X;
        int gap = Theme.TOP_BAR_CHIP_GAP;

        int logoSpace = 18;
        int totalW = pad + logoSpace;
        for (FeatureCategory cat : categories) {
            totalW += FONT_SERVICE.getWidth(cat.getName()) + Theme.TOP_BAR_CHIP_PAD_X * 2 + gap;
        }
        // search icon area
        totalW += searchW + pad;

        int barH = Theme.TOP_BAR_HEIGHT;
        int x = (UiScale.designWidth() - totalW) / 2;
        if (x < 4) x = 4;
        int y = Theme.TOP_BAR_Y + 4;

        // container (modern flat, signature accent identity)
        context.fill(x, y, x + totalW, y + barH, toRGBA(Theme.topBarBg()));
        Color accent = Theme.accent();
        int border = toRGBA(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 140));
        drawBorder(context, x, y, totalW, barH, border);
        context.fill(x + 1, y + 1, x + totalW - 1, y + 2, toRGBA(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 200)));
        ClientBranding.drawLogo(context, x + 4, y + (barH - 14) / 2, 14);

        int cx = x + pad + logoSpace;
        int cy = y + (barH - chipH) / 2;
        for (FeatureCategory cat : categories) {
            String name = cat.getName();
            int tw = FONT_SERVICE.getWidth(name);
            int cw = tw + Theme.TOP_BAR_CHIP_PAD_X * 2;
            boolean active = isCategoryVisible(cat);
            boolean hovered = mouseX >= cx && mouseX <= cx + cw && mouseY >= cy && mouseY <= cy + chipH;
            Color bg = hovered ? Theme.chipBgHover(active) : Theme.chipBg(active);
            context.fill(cx, cy, cx + cw, cy + chipH, toRGBA(bg));
            Color accent2 = Theme.accent();
            if (active) {
                context.fill(cx, cy + chipH - 2, cx + cw, cy + chipH, toRGBA(accent2));
            } else if (hovered) {
                context.fill(cx, cy + chipH - 1, cx + cw, cy + chipH, toRGBA(new Color(accent2.getRed(), accent2.getGreen(), accent2.getBlue(), 120)));
            }
            drawBorder(context, cx, cy, cw, chipH, toRGBA(active ? new Color(accent2.getRed(), accent2.getGreen(), accent2.getBlue(), 120) : new Color(55, 55, 60, 100)));
            int tx = cx + (cw - tw) / 2;
            int ty = cy + (chipH - FONT_SERVICE.getHeight()) / 2;
            FONT_SERVICE.drawText(context, name, tx, ty, toRGBA(Theme.text()), true);
            cx += cw + gap;
        }

        // search icon/button
        int sx = x + totalW - pad - searchW;
        boolean searchHovered = mouseX >= sx && mouseX <= sx + searchW && mouseY >= cy && mouseY <= cy + chipH;
        Color searchAccent = Theme.accent();
        Color sBg = (searchFocused || !searchQuery.isEmpty())
                ? new Color(searchAccent.getRed(), searchAccent.getGreen(), searchAccent.getBlue(), Math.max(170, Theme.guiAlpha()))
                : (searchHovered ? Theme.hoverBg() : new Color(28, 28, 32, Math.max(140, Theme.guiAlpha())));
        context.fill(sx, cy, sx + searchW, cy + chipH, toRGBA(sBg));
        drawBorder(context, sx, cy, searchW, chipH, toRGBA((searchFocused || !searchQuery.isEmpty() || searchHovered)
                ? new Color(searchAccent.getRed(), searchAccent.getGreen(), searchAccent.getBlue(), 140)
                : new Color(55, 55, 60, 120)));
        drawSearchIcon(context, sx + 4, cy + 4, 10, toRGBA(Theme.text()));

        // search field when focused or has query
        if (searchFocused || !searchQuery.isEmpty()) {
            String label = searchQuery.isEmpty() ? "Search..." : searchQuery;
            Color labelColor = searchQuery.isEmpty() ? Theme.textSecondary() : Theme.text();
            int sw = FONT_SERVICE.getWidth(label) + 12;
            int fieldX = x + (totalW - sw) / 2;
            fieldX = Theme.clamp(fieldX, 4, Math.max(4, UiScale.designWidth() - sw - 4));
            int fieldY = y + barH + 4;
            context.fill(fieldX, fieldY, fieldX + sw, fieldY + 18, toRGBA(new Color(24, 24, 24, 220)));
            drawBorder(context, fieldX, fieldY, sw, 18, toRGBA(Theme.accent()));
            FONT_SERVICE.drawText(context, label, fieldX + 6, fieldY + (18 - FONT_SERVICE.getHeight()) / 2, toRGBA(labelColor), true);
        }
    }

    private void renderDock(GuiGraphics context, int mouseX, int mouseY) {
        int dockW = Theme.DOCK_WIDTH;
        int btnH = Theme.DOCK_BUTTON_H;
        int pad = Theme.DOCK_PAD;
        int gap = Theme.DOCK_GAP;
        int items = 5;
        int dockH = pad * 2 + items * btnH + (items - 1) * gap;
        int x = UiScale.designWidth() - dockW - Theme.DOCK_RIGHT_MARGIN;
        int y = (UiScale.designHeight() - dockH) / 2;
        if (x < 0) x = 0;
        if (y < 0) y = 0;

        Color accent = Theme.accent();
        context.fill(x, y, x + dockW, y + dockH, toRGBA(Theme.dockBg()));
        drawBorder(context, x, y, dockW, dockH, toRGBA(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 120)));
        context.fill(x + 1, y + 1, x + dockW - 1, y + 2, toRGBA(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 200)));

        String[] sub = new String[] {"ClickGui", "HUD Editor", "Windows", "Scripts", "Settings"};
        for (int i = 0; i < items; i++) {
            int bx = x + pad;
            int by = y + pad + i * (btnH + gap);
            int bw = dockW - pad * 2;
            boolean hovered = mouseX >= bx && mouseX <= bx + bw && mouseY >= by && mouseY <= by + btnH;
            boolean active = (i == 0) || (i == 2 && windowsOpen) || (i == 3 && scriptsOpen);
            Color bg;
            if (active) {
                bg = new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), Math.max(170, Theme.guiAlpha()));
            } else if (hovered) {
                bg = Theme.hoverBg();
            } else {
                bg = new Color(26, 26, 30, Math.max(150, Theme.guiAlpha()));
            }
            context.fill(bx, by, bx + bw, by + btnH, toRGBA(bg));
            // accent edge for active/hover
            if (active) {
                context.fill(bx, by, bx + 2, by + btnH, toRGBA(Theme.brighten(accent, 35)));
            } else if (hovered) {
                context.fill(bx, by, bx + 2, by + btnH, toRGBA(Theme.withAlpha(accent, 160)));
            }
            drawBorder(context, bx, by, bw, btnH, toRGBA(active ? new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 160) : new Color(55, 55, 60, 120)));

            // icon
            int iconColor = toRGBA(Theme.text());
            int iconCx = bx + bw / 2;
            int iconTop = by + 7;
            if (i == 0) drawGridIcon(context, iconCx - 7, iconTop, 14, 14, iconColor);
            if (i == 1) drawHudIcon(context, iconCx - 7, iconTop, 14, 14, iconColor);
            if (i == 2) drawWindowIcon(context, iconCx - 7, iconTop, 14, 14, iconColor);
            if (i == 3) drawScriptsIcon(context, iconCx - 7, iconTop, 14, 14, iconColor);
            if (i == 4) drawSettingsIcon(context, iconCx - 7, iconTop, 14, 14, iconColor);

            String label = sub[i];
            int lw = FONT_SERVICE.getWidth(label);
            float scaleDown = lw > bw - 4 ? (float) (bw - 4) / (float) lw : 1f;
            if (scaleDown < 1f) {
                context.pose().pushMatrix();
                context.pose().translate(iconCx, by + btnH - 10);
                context.pose().scale(scaleDown, scaleDown);
                context.pose().translate(-lw / 2f, 0);
                FONT_SERVICE.drawText(context, label, 0, 0, toRGBA(Theme.text()), true);
                context.pose().popMatrix();
            } else {
                FONT_SERVICE.drawText(context, label, iconCx - lw / 2, by + btnH - 10, toRGBA(Theme.text()), true);
            }
        }
    }

    private void drawBorder(GuiGraphics context, int x, int y, int w, int h, int color) {
        context.fill(x, y, x + w, y + 1, color);
        context.fill(x, y + h - 1, x + w, y + h, color);
        context.fill(x, y, x + 1, y + h, color);
        context.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void drawSearchIcon(GuiGraphics context, int x, int y, int size, int color) {
        // simple magnifier: square ring + handle
        int r = size - 5;
        // ring
        context.fill(x, y, x + r, y + 1, color);
        context.fill(x, y + r - 1, x + r, y + r, color);
        context.fill(x, y, x + 1, y + r, color);
        context.fill(x + r - 1, y, x + r, y + r, color);
        // handle
        for (int i = 0; i < 4; i++) {
            context.fill(x + r - 1 + i, y + r - 1 + i, x + r + i, y + r + i, color);
        }
    }

    private void drawGridIcon(GuiGraphics context, int x, int y, int w, int h, int color) {
        int gap = 2;
        int cw = (w - gap) / 2;
        int ch = (h - gap) / 2;
        context.fill(x, y, x + cw, y + ch, color);
        context.fill(x + cw + gap, y, x + w, y + ch, color);
        context.fill(x, y + ch + gap, x + cw, y + h, color);
        context.fill(x + cw + gap, y + ch + gap, x + w, y + h, color);
    }

    private void drawHudIcon(GuiGraphics context, int x, int y, int w, int h, int color) {
        // monitor/frame
        context.fill(x, y, x + w, y + 1, color);
        context.fill(x, y + h - 4, x + w, y + h - 3, color);
        context.fill(x, y, x + 1, y + h - 3, color);
        context.fill(x + w - 1, y, x + w, y + h - 3, color);
        // stand
        context.fill(x + w / 2 - 1, y + h - 3, x + w / 2 + 1, y + h - 1, color);
        context.fill(x + 3, y + h - 1, x + w - 3, y + h, color);
    }

    private void drawWindowIcon(GuiGraphics context, int x, int y, int w, int h, int color) {
        context.fill(x, y, x + w, y + 1, color);
        context.fill(x, y + h - 1, x + w, y + h, color);
        context.fill(x, y, x + 1, y + h, color);
        context.fill(x + w - 1, y, x + w, y + h, color);
        context.fill(x, y + 4, x + w, y + 5, color);
    }

    private void drawSettingsIcon(GuiGraphics context, int x, int y, int w, int h, int color) {
        // simple gear/cog
        context.fill(x + 5, y + 1, x + 9, y + h - 1, color);
        context.fill(x + 1, y + 5, x + w - 1, y + 9, color);
        context.fill(x + 3, y + 3, x + w - 3, y + h - 3, color);
        context.fill(x + 6, y + 6, x + 8, y + 8, 0xFF111111);
    }

    private void drawScriptsIcon(GuiGraphics context, int x, int y, int w, int h, int color) {
        // simple </> mark
        // <
        context.fill(x + 3, y + h / 2, x + 6, y + h / 2 + 1, color);
        context.fill(x + 2, y + h / 2 - 1, x + 3, y + h / 2, color);
        context.fill(x + 2, y + h / 2 + 1, x + 3, y + h / 2 + 2, color);
        // >
        context.fill(x + w - 6, y + h / 2, x + w - 3, y + h / 2 + 1, color);
        context.fill(x + w - 3, y + h / 2 - 1, x + w - 2, y + h / 2, color);
        context.fill(x + w - 3, y + h / 2 + 1, x + w - 2, y + h / 2 + 2, color);
        // /
        context.fill(x + w / 2 + 1, y + 2, x + w / 2 + 2, y + h - 2, color);
        context.fill(x + w / 2, y + 4, x + w / 2 + 1, y + h - 4, color);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean bl) {
        double smx = UiScale.mouseX(click.x());
        double smy = UiScale.mouseY(click.y());
        int button = click.button();

        var customGui = LuaThemeManager.get().getCustomClickGui();
        if (customGui != null) {
            boolean handled = LuaClickGuiBridge.callMouse(customGui, "mouseClicked", null, (int)smx, (int)smy, button);
            return handled || super.mouseClicked(click, bl);
        }

        // Top bar interactions
        if (handleTopBarClick(smx, smy, button)) return true;

        // Dock interactions
        if (handleDockClick(smx, smy, button)) return true;

        // Floating windows
        if (handleFloatingWindowClick(smx, smy, button)) return true;
        if (scriptsOpen && scriptsPanel != null && scriptsPanel.isInside(smx, smy)) {
            if (scriptsPanel.mouseClicked(smx, smy, button)) return true;
        }

        // Category header drag
        for (FeatureCategory category : categories) {
            if (!isCategoryVisible(category)) continue;
            Point pos = categoryPositions.get(category);
            CategoryPanel panel = categoryPanels.get(category);
            if (pos == null || panel == null) continue;

            if (panel.isHeaderHovered(smx, smy, pos.x, pos.y) && button == 0) {
                draggingCategory = true;
                draggedCategory = category;
                dragStartX = (int) smx;
                dragStartY = (int) smy;
                initialCategoryX = pos.x;
                initialCategoryY = pos.y;
                return true;
            }
        }

        if (!draggingCategory) {
            // iterate topmost last? keep order
            for (int i = categories.size() - 1; i >= 0; i--) {
                FeatureCategory category = categories.get(i);
                if (!isCategoryVisible(category)) continue;
                Point pos = categoryPositions.get(category);
                CategoryPanel panel = categoryPanels.get(category);
                if (pos == null || panel == null) continue;
                if (panel.mouseClicked(smx, smy, button, pos.x, pos.y)) {
                    return true;
                }
            }
        }

        // click outside search unfocuses
        if (searchFocused) {
            searchFocused = false;
        }
        return super.mouseClicked(click, bl);
    }

    private boolean handleTopBarClick(double mouseX, double mouseY, int button) {
        int chipH = 18;
        int searchW = 18;
        int pad = Theme.TOP_BAR_PAD_X;
        int gap = Theme.TOP_BAR_CHIP_GAP;

        int logoSpace = 18;
        int totalW = pad + logoSpace;
        for (FeatureCategory cat : categories) {
            totalW += FONT_SERVICE.getWidth(cat.getName()) + Theme.TOP_BAR_CHIP_PAD_X * 2 + gap;
        }
        totalW += searchW + pad;

        int barH = Theme.TOP_BAR_HEIGHT;
        int x = (UiScale.designWidth() - totalW) / 2;
        if (x < 4) x = 4;
        int y = Theme.TOP_BAR_Y + 4;
        int cx = x + pad + logoSpace;
        int cy = y + (barH - chipH) / 2;

        for (FeatureCategory cat : categories) {
            String name = cat.getName();
            int tw = FONT_SERVICE.getWidth(name);
            int cw = tw + Theme.TOP_BAR_CHIP_PAD_X * 2;
            boolean hovered = mouseX >= cx && mouseX <= cx + cw && mouseY >= cy && mouseY <= cy + chipH;
            if (hovered && button == 0) {
                setCategoryVisible(cat, !isCategoryVisible(cat));
                return true;
            }
            cx += cw + gap;
        }

        int sx = x + totalW - pad - searchW;
        boolean searchHovered = mouseX >= sx && mouseX <= sx + searchW && mouseY >= cy && mouseY <= cy + chipH;
        if (searchHovered && button == 0) {
            searchFocused = !searchFocused;
            if (!searchFocused && searchQuery.isEmpty()) {
                applySearchFilter();
            }
            return true;
        }

        // clicking the bar background while search active focuses it
        boolean inBar = mouseX >= x && mouseX <= x + totalW && mouseY >= y && mouseY <= y + barH;
        if (inBar && button == 0 && (!searchQuery.isEmpty() || searchFocused)) {
            searchFocused = true;
            return true;
        }

        return false;
    }

    private boolean handleDockClick(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        int dockW = Theme.DOCK_WIDTH;
        int btnH = Theme.DOCK_BUTTON_H;
        int pad = Theme.DOCK_PAD;
        int gap = Theme.DOCK_GAP;
        int items = 5;
        int dockH = pad * 2 + items * btnH + (items - 1) * gap;
        int x = UiScale.designWidth() - dockW - Theme.DOCK_RIGHT_MARGIN;
        int y = (UiScale.designHeight() - dockH) / 2;
        if (x < 0) x = 0;
        if (y < 0) y = 0;

        for (int i = 0; i < items; i++) {
            int bx = x + pad;
            int by = y + pad + i * (btnH + gap);
            int bw = dockW - pad * 2;
            boolean hovered = mouseX >= bx && mouseX <= bx + bw && mouseY >= by && mouseY <= by + btnH;
            if (hovered) {
                if (i == 0) {
                    // already in ClickGui
                    return true;
                } else if (i == 1) {
                    MC.setScreen(HUD_EDITOR_SCREEN);
                    return true;
                } else if (i == 2) {
                    ensureFloatingWindows();
                    windowsOpen = !windowsOpen;
                    return true;
                } else if (i == 3) {
                    MC.setScreen(SCRIPT_EDITOR_SCREEN);
                    return true;
                } else if (i == 4) {
                    MC.setScreen(SETTINGS_SCREEN);
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double smx = UiScale.mouseX(mouseX);
        double smy = UiScale.mouseY(mouseY);
        var customGui = LuaThemeManager.get().getCustomClickGui();
        if (customGui != null) {
            boolean handled = LuaClickGuiBridge.callMouse(customGui, "mouseScrolled", null, (int)smx, (int)smy, (int)verticalAmount);
            return handled || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }

        if (windowsOpen) {
            for (int i = floatingWindows.size() - 1; i >= 0; i--) {
                FloatingWindow<?> fw = floatingWindows.get(i);
                if (fw.visible && fw.panel().isInside(smx, smy) && fw.panel().mouseScrolled(smx, smy, verticalAmount)) {
                    return true;
                }
            }
        }
        if (scriptsOpen && scriptsPanel != null && scriptsPanel.isInside(smx, smy) && scriptsPanel.mouseScrolled(smx, smy, verticalAmount)) {
            return true;
        }

        for (FeatureCategory category : categories) {
            if (!isCategoryVisible(category)) continue;
            Point pos = categoryPositions.get(category);
            CategoryPanel panel = categoryPanels.get(category);
            if (pos == null || panel == null) continue;
            if (panel.mouseScrolled(smx, smy, verticalAmount, pos.x, pos.y)) {
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double smx = UiScale.mouseX(event.x());
        double smy = UiScale.mouseY(event.y());

        if (windowsOpen) {
            for (int i = floatingWindows.size() - 1; i >= 0; i--) {
                FloatingWindow<?> fw = floatingWindows.get(i);
                if (fw.visible && fw.panel().mouseDragged(smx, smy, event.x() - event.x(), event.y() - event.y())) {
                    return true;
                }
            }
        }
        if (scriptsOpen && scriptsPanel != null && scriptsPanel.mouseDragged(smx, smy, event.x() - event.x(), event.y() - event.y())) {
            return true;
        }

        if (draggingCategory && draggedCategory != null) {
            Point pos = categoryPositions.get(draggedCategory);
            if (pos != null) {
                int designW = UiScale.designWidth();
                int designH = UiScale.designHeight();
                pos.x = clamp(initialCategoryX + ((int) smx - dragStartX), -Theme.COLUMN_WIDTH + 20, Math.max(0, designW - 20));
                pos.y = clamp(initialCategoryY + ((int) smy - dragStartY), 0, Math.max(0, designH - Theme.HEADER_HEIGHT));
                return true;
            }
        }

        boolean handled = false;
        for (FeatureCategory category : categories) {
            if (!isCategoryVisible(category)) continue;
            Point pos = categoryPositions.get(category);
            CategoryPanel panel = categoryPanels.get(category);
            if (pos == null || panel == null) continue;
            panel.mouseDragged(smx, smy, event.button(), pos.x, pos.y);
            handled = true;
        }
        return handled || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        double smx = UiScale.mouseX(event.x());
        double smy = UiScale.mouseY(event.y());
        var customGui = LuaThemeManager.get().getCustomClickGui();
        if (customGui != null) {
            boolean handled = LuaClickGuiBridge.callMouse(customGui, "mouseReleased", null, (int)smx, (int)smy, event.button());
            return handled || super.mouseReleased(event);
        }

        draggingCategory = false;
        draggedCategory = null;

        if (windowsOpen) {
            for (FloatingWindow<?> fw : floatingWindows) {
                if (fw.visible) fw.panel().mouseReleased(smx, smy, event.button());
            }
            saveFloatingWindowsLayout();
        }
        if (scriptsOpen && scriptsPanel != null) {
            scriptsPanel.mouseReleased(smx, smy, event.button());
        }

        for (FeatureCategory category : categories) {
            if (!isCategoryVisible(category)) continue;
            Point pos = categoryPositions.get(category);
            CategoryPanel panel = categoryPanels.get(category);
            if (pos == null || panel == null) continue;
            panel.mouseReleased(smx, smy, event.button(), pos.x, pos.y);
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        int keyCode = keyInput.input();

        var customGui = LuaThemeManager.get().getCustomClickGui();
        if (customGui != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
            boolean handled = LuaClickGuiBridge.callKey(customGui, null, 0, 0, keyCode, keyInput.scancode(), keyInput.modifiers());
            return handled || super.keyPressed(keyInput);
        }

        if (searchFocused) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                searchFocused = false;
                searchQuery = "";
                applySearchFilter();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                if (!searchQuery.isEmpty()) {
                    searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                    applySearchFilter();
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER) {
                searchFocused = false;
                return true;
            }
            // don't consume normal keys like bind listening etc when typing? but search focused means we consume
        }

        if (windowsOpen) {
            for (int i = floatingWindows.size() - 1; i >= 0; i--) {
                FloatingWindow<?> fw = floatingWindows.get(i);
                if (fw.visible && fw.panel().keyPressed(keyCode, keyInput.scancode(), keyInput.modifiers())) {
                    return true;
                }
            }
        }

        for (CategoryPanel panel : categoryPanels.values()) {
            panel.keyPressed(keyCode);
        }
        return super.keyPressed(keyInput);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        var customGui = LuaThemeManager.get().getCustomClickGui();
        if (customGui != null) {
            boolean handled = LuaClickGuiBridge.callChar(customGui, null, 0, 0, input.codepointAsString());
            return handled || super.charTyped(input);
        }
        if (searchFocused) {
            String s = input.codepointAsString();
            if (s != null && !s.isEmpty()) {
                for (int i = 0; i < s.length(); i++) {
                    char c = s.charAt(i);
                    if (!Character.isISOControl(c)) {
                        searchQuery += c;
                    }
                }
                applySearchFilter();
                return true;
            }
        }

        if (windowsOpen) {
            String s = input.codepointAsString();
            if (s != null && !s.isEmpty()) {
                char c = s.charAt(0);
                for (int i = floatingWindows.size() - 1; i >= 0; i--) {
                    FloatingWindow<?> fw = floatingWindows.get(i);
                    if (fw.visible && fw.panel().charTyped(c, input.modifiers())) {
                        return true;
                    }
                }
            }
        }
        return super.charTyped(input);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private void ensureScriptsPanel() {
        if (scriptsPanel != null) return;
        int w = 360;
        int h = 260;
        int x = Math.max(20, UiScale.designWidth() - w - 100);
        int y = 120;
        scriptsPanel = new ScriptsPanelComponent("Scripts", x, y, w, h);
    }

    private void clampScriptsPanel() {
        if (scriptsPanel == null) return;
        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        scriptsPanel.setX(clamp(scriptsPanel.getX(), 0, Math.max(0, dw - scriptsPanel.getWidth())));
        scriptsPanel.setY(clamp(scriptsPanel.getY(), 0, Math.max(0, dh - 20)));
    }

    private void ensureFloatingWindows() {
        if (floatingWindowsInitialized) return;
        floatingWindowsInitialized = true;

        int x = 20;
        int y = 120;
        int w = 420;
        int h = 260;
        int gap = 16;

        // Console (command window)
        final ConsolePanelComponent<ConsoleLineEntry>[] consoleRef = new ConsolePanelComponent[1];
        ConsolePanelComponent<ConsoleLineEntry> console = new ConsolePanelComponent<>(
                "Console",
                x, y, w, h,
                entry -> {
                    String cmd = entry.getText().trim();
                    if (cmd.isEmpty()) return;
                    String prefix = COMMAND_SERVICE.getExecutor().getPrefix();
                    String command = cmd.startsWith(prefix) ? cmd.substring(prefix.length()).trim() : cmd;
                    if (command.isEmpty()) return;
                    try {
                        COMMAND_SERVICE.getSuggester().getDispatcher().execute(command, new me.unknownskittle.saturnic.api.model.command.CommandSource());
                        consoleRef[0].addEntry(new ConsoleLineEntry("> " + cmd));
                    } catch (Exception e) {
                        consoleRef[0].addEntry(new ConsoleLineEntry("[err] " + (e.getMessage() == null ? "error" : e.getMessage())));
                    }
                },
                entry -> {},
                entry -> {},
                ConsoleLineEntry::new
        );
        consoleRef[0] = console;
        console.addEntry(new ConsoleLineEntry("Type a command, e.g. toggle esp, help"));
        floatingWindows.add(new FloatingWindow<>("Console", console));

        // Configs
        final ConsolePanelComponent<ConfigEntry>[] configsRef = new ConsolePanelComponent[1];
        ConsolePanelComponent<ConfigEntry> configs = new ConsolePanelComponent<>(
                "Configs",
                x + w + gap, y, w, h,
                entry -> {
                    CONFIG_SERVICE.saveConfig(entry.getName(), ConfigMode.SETTINGS);
                    refreshConfigWindow(configsRef[0]);
                },
                entry -> {
                    CONFIG_SERVICE.deleteConfig(entry.getName());
                    refreshConfigWindow(configsRef[0]);
                },
                entry -> {},
                name -> new ConfigEntry(name, CONFIG_SERVICE.getConfigMeta(name))
        );
        configsRef[0] = configs;
        refreshConfigWindow(configs);
        floatingWindows.add(new FloatingWindow<>("Configs", configs));

        // Socials
        final ConsolePanelComponent<SocialEntry>[] socialsRef = new ConsolePanelComponent[1];
        ConsolePanelComponent<SocialEntry> socials = new ConsolePanelComponent<>(
                "Socials",
                x, y + h + gap, w, h,
                entry -> {
                    SOCIALS_SERVICE.setStatus(entry.getName(), SocialsStatus.FRIEND);
                    refreshSocialWindow(socialsRef[0]);
                },
                entry -> {
                    SOCIALS_SERVICE.remove(entry.getName());
                    refreshSocialWindow(socialsRef[0]);
                },
                entry -> {},
                name -> new SocialEntry(name, SocialsStatus.FRIEND)
        );
        socialsRef[0] = socials;
        refreshSocialWindow(socials);
        floatingWindows.add(new FloatingWindow<>("Socials", socials));

        // Plugins
        ConsolePanelComponent<PluginEntry> plugins = new ConsolePanelComponent<>(
                "Plugins",
                x + w + gap, y + h + gap, w, h,
                entry -> {},
                entry -> {},
                entry -> {},
                name -> null
        );
        refreshPluginWindow(plugins);
        floatingWindows.add(new FloatingWindow<>("Plugins", plugins));

        layoutFloatingWindows();
        loadFloatingWindowsLayout();
    }

    private void refreshConfigWindow(ConsolePanelComponent<ConfigEntry> console) {
        console.setEntries(CONFIG_SERVICE.listConfigs().stream().map(name -> new ConfigEntry(name, CONFIG_SERVICE.getConfigMeta(name))).toList());
    }

    private void refreshSocialWindow(ConsolePanelComponent<SocialEntry> console) {
        java.util.Map<String, SocialsStatus> socials = SOCIALS_SERVICE.getSocials();
        java.util.List<SocialEntry> list = socials.entrySet().stream().map(e -> new SocialEntry(e.getKey(), e.getValue())).collect(java.util.stream.Collectors.toList());
        console.setEntries(list);
    }

    private void refreshPluginWindow(ConsolePanelComponent<PluginEntry> console) {
        console.setEntries(java.util.stream.StreamSupport.stream(PLUGIN_SERVICE.getAllPlugins().spliterator(), false).map(PluginEntry::new).toList());
    }


    private void layoutFloatingWindows() {
        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        int gap = 10;
        int w = Math.max(260, Math.min(420, (dw - gap * 3) / 2));
        int h = Math.max(160, Math.min(240, (dh - 140 - gap * 2) / 2));
        int x0 = Math.max(4, (dw - (w * 2 + gap)) / 2);
        int y0 = Math.max(80, (dh - (h * 2 + gap)) / 2);
        int[][] pos = new int[][]{{x0, y0}, {x0 + w + gap, y0}, {x0, y0 + h + gap}, {x0 + w + gap, y0 + h + gap}};
        for (int i = 0; i < floatingWindows.size() && i < pos.length; i++) {
            FloatingWindow<?> fw = floatingWindows.get(i);
            fw.panel().setX(pos[i][0]);
            fw.panel().setY(pos[i][1]);
            fw.panel().setWidth(w);
            fw.panel().setHeight(h);
            clampFloatingWindow(fw.panel());
        }
    }

    private void saveFloatingWindowsLayout() {
        try {
            Files.createDirectories(WINDOWS_LAYOUT_PATH.getParent());
            java.util.Map<String, java.util.Map<String, Integer>> data = new java.util.LinkedHashMap<>();
            for (FloatingWindow<?> fw : floatingWindows) {
                java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
                m.put("x", fw.panel().getX());
                m.put("y", fw.panel().getY());
                m.put("w", fw.panel().getWidth());
                m.put("h", fw.panel().getHeight());
                data.put(fw.name, m);
            }
            Files.writeString(WINDOWS_LAYOUT_PATH, GSON.toJson(data));
        } catch (Exception ignored) {
        }
    }

    private void loadFloatingWindowsLayout() {
        try {
            if (!Files.exists(WINDOWS_LAYOUT_PATH)) return;
            String json = Files.readString(WINDOWS_LAYOUT_PATH);
            java.util.Map<String, java.util.Map<String, Double>> data = GSON.fromJson(json,
                    new TypeToken<java.util.Map<String, java.util.Map<String, Double>>>(){}.getType());
            if (data == null) return;
            for (FloatingWindow<?> fw : floatingWindows) {
                java.util.Map<String, Double> m = data.get(fw.name);
                if (m == null) continue;
                if (m.get("x") != null) fw.panel().setX(m.get("x").intValue());
                if (m.get("y") != null) fw.panel().setY(m.get("y").intValue());
                if (m.get("w") != null) fw.panel().setWidth(Math.max(180, m.get("w").intValue()));
                if (m.get("h") != null) fw.panel().setHeight(Math.max(120, m.get("h").intValue()));
                clampFloatingWindow(fw.panel());
            }
        } catch (Exception ignored) {
        }
    }

    private void clampFloatingWindow(ConsolePanelComponent<?> panel) {
        int dw = UiScale.designWidth();
        int dh = UiScale.designHeight();
        int maxX = Math.max(0, dw - Math.min(panel.getWidth(), dw));
        int maxY = Math.max(0, dh - 20);
        if (panel.getX() < 0) panel.setX(0);
        if (panel.getY() < 0) panel.setY(0);
        if (panel.getX() > maxX) panel.setX(maxX);
        if (panel.getY() > maxY) panel.setY(maxY);
        if (panel.getWidth() > dw) panel.setWidth(dw);
        if (panel.getHeight() > dh - 40) panel.setHeight(Math.max(120, dh - 40));
    }

    private boolean handleFloatingWindowClick(double mouseX, double mouseY, int button) {
        if (!windowsOpen) return false;
        for (int i = floatingWindows.size() - 1; i >= 0; i--) {
            FloatingWindow<?> fw = floatingWindows.get(i);
            if (fw.visible && fw.panel().isInside(mouseX, mouseY)) {
                // bring to front
                floatingWindows.remove(i);
                floatingWindows.add(fw);

                if (button == 1) {
                    handleFloatingWindowRightClick(fw, mouseX, mouseY);
                    return true;
                }
                return fw.panel().mouseClicked(mouseX, mouseY, button);
            }
        }
        return false;
    }

    @SuppressWarnings({"unchecked","rawtypes"})
    private void handleFloatingWindowRightClick(FloatingWindow<?> fw, double mouseX, double mouseY) {
        Object panelObj = fw.panel();
        if (!(panelObj instanceof ConsolePanelComponent<?> raw)) return;

        if ("Configs".equals(fw.name)) {
            ConsolePanelComponent<ConfigEntry> panel = (ConsolePanelComponent<ConfigEntry>) raw;
            ConfigEntry entry = panel.getEntryAt(mouseX, mouseY);
            if (entry == null) return;
            panel.getActionWidget().clearItems();
            panel.getActionWidget().addItem(new ActionItem("load all", () -> CONFIG_SERVICE.loadConfig(entry.getName(), ConfigMode.ALL)));
            panel.getActionWidget().addItem(new ActionItem("load settings", () -> CONFIG_SERVICE.loadConfig(entry.getName(), ConfigMode.SETTINGS)));
            panel.getActionWidget().addItem(new ActionItem("load keybinds", () -> CONFIG_SERVICE.loadConfig(entry.getName(), ConfigMode.KEYBIND)));
            panel.getActionWidget().addItem(new ActionItem("load color", () -> CONFIG_SERVICE.loadConfig(entry.getName(), ConfigMode.COLOR)));
            panel.getActionWidget().addItem(new ActionItem("delete", () -> { CONFIG_SERVICE.deleteConfig(entry.getName()); refreshConfigWindow(panel); }));
            panel.getActionWidget().setPosition((int) mouseX, (int) mouseY);
            panel.getActionWidget().setVisible(true);
            return;
        }

        if ("Socials".equals(fw.name)) {
            ConsolePanelComponent<SocialEntry> panel = (ConsolePanelComponent<SocialEntry>) raw;
            SocialEntry entry = panel.getEntryAt(mouseX, mouseY);
            if (entry == null) return;
            panel.getActionWidget().clearItems();
            panel.getActionWidget().addItem(new ActionItem("friend", () -> { SOCIALS_SERVICE.setStatus(entry.getName(), SocialsStatus.FRIEND); refreshSocialWindow(panel); }));
            panel.getActionWidget().addItem(new ActionItem("enemy", () -> { SOCIALS_SERVICE.setStatus(entry.getName(), SocialsStatus.ENEMY); refreshSocialWindow(panel); }));
            panel.getActionWidget().addItem(new ActionItem("delete", () -> { SOCIALS_SERVICE.remove(entry.getName()); refreshSocialWindow(panel); }));
            panel.getActionWidget().setPosition((int) mouseX, (int) mouseY);
            panel.getActionWidget().setVisible(true);
            return;
        }

        if ("Plugins".equals(fw.name)) {
            ConsolePanelComponent<PluginEntry> panel = (ConsolePanelComponent<PluginEntry>) raw;
            PluginEntry entry = panel.getEntryAt(mouseX, mouseY);
            if (entry == null) return;
            panel.getActionWidget().clearItems();
            if (entry.isEnabled()) {
                panel.getActionWidget().addItem(new ActionItem("disable", () -> { PLUGIN_SERVICE.disablePlugin(entry.getId()); CONFIG_SERVICE.savePluginsState(); refreshPluginWindow(panel); }));
            } else {
                panel.getActionWidget().addItem(new ActionItem("enable", () -> { PLUGIN_SERVICE.enablePlugin(entry.getId()); CONFIG_SERVICE.savePluginsState(); refreshPluginWindow(panel); }));
            }
            panel.getActionWidget().addItem(new ActionItem("unregister", () -> { PLUGIN_SERVICE.disablePlugin(entry.getId()); PLUGIN_SERVICE.unregisterPlugin(entry.getId()); CONFIG_SERVICE.savePluginsState(); refreshPluginWindow(panel); }));
            panel.getActionWidget().setPosition((int) mouseX, (int) mouseY);
            panel.getActionWidget().setVisible(true);
        }
    }

    private static class FloatingWindow<T extends BaseEntry> {
        private final String name;
        private final ConsolePanelComponent<T> panel;
        private boolean visible = true;

        private FloatingWindow(String name, ConsolePanelComponent<T> panel) {
            this.name = name;
            this.panel = panel;
        }

        public ConsolePanelComponent<T> panel() { return panel; }
    }

    private static class ConsoleLineEntry extends BaseEntry {
        private final String text;
        private ConsoleLineEntry(String text) { this.text = text; }
        @Override public Component getDisplayText() { return Component.literal(text); }
        @Override public void refreshEntry() { }
        public String getText() { return text; }
    }
}
