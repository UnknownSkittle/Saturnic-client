package namidevelopment.kiriyaga.nami.impl.gui.screen;

import namidevelopment.kiriyaga.api.model.feature.Feature;
import namidevelopment.kiriyaga.api.model.feature.FeatureCategory;
import namidevelopment.kiriyaga.nami.impl.feature.client.ClickGuiFeature;
import namidevelopment.kiriyaga.nami.impl.gui.base.BasePanel;
import namidevelopment.kiriyaga.nami.impl.gui.base.NamiScreen;
import namidevelopment.kiriyaga.nami.impl.gui.component.panel.CategoryPanel;
import namidevelopment.kiriyaga.nami.impl.gui.component.panel.FeaturePanel;
import namidevelopment.kiriyaga.nami.impl.gui.component.panel.settings.KeyBindSettingPanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static namidevelopment.kiriyaga.api.NamiApi.*;
import static namidevelopment.kiriyaga.nami.Nami.NAVIGATE_PANEL;

public class ClickGuiScreen extends NamiScreen {

    private final Map<FeatureCategory, Point> categoryPositions = new HashMap<>();
    private final Map<FeatureCategory, CategoryPanel> categoryPanels = new HashMap<>();

    private boolean draggingCategory = false;
    private FeatureCategory draggedCategory = null;

    private int dragStartX, dragStartY;
    private int initialCategoryX, initialCategoryY;

    public float scale = 1;

    public ClickGuiScreen() {
        super(Component.literal("Saturnic GUI"));
        refreshPanels();
    }

    @Override
    protected void init() {
        super.init();
        // screen size / gui scale may have changed since the last time we were open
        refreshPanels();
    }

    /**
     * Available space in panel coordinates (the whole screen is drawn scaled by {@link #scale}).
     * Falls back to the window size while the screen has not been laid out yet.
     */
    private int getAvailableWidth() {
        int width = this.width > 0 ? this.width : guiScaledSize(true);
        return Math.max(1, (int) (width / Math.max(0.01f, scale)));
    }

    private int getAvailableHeight() {
        int height = this.height > 0 ? this.height : guiScaledSize(false);
        return Math.max(1, (int) (height / Math.max(0.01f, scale)));
    }

    /**
     * Window size, or a sane default when the screen is constructed before the
     * window exists (the ClickGui is instantiated during mod initialization).
     * {@link #init()} re-runs {@link #refreshPanels()} once the real size is known.
     */
    private static int guiScaledSize(boolean width) {
        if (MC.getWindow() == null) return 427; // classic gui-scaled 640x360 / 854x480 ballpark
        return width ? MC.getWindow().getGuiScaledWidth() : MC.getWindow().getGuiScaledHeight();
    }

    private static boolean isHeaderVisible(Point pos, int screenWidth, int screenHeight) {
        return pos.x + CategoryPanel.WIDTH > 0 && pos.x < screenWidth
                && pos.y + CategoryPanel.HEADER_HEIGHT > 0 && pos.y < screenHeight;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public void refreshPanels() {
        Map<FeatureCategory, Point> oldPositions = new HashMap<>(categoryPositions);
        categoryPositions.clear();
        categoryPanels.clear();

        List<FeatureCategory> categories = new ArrayList<>();
        for (FeatureCategory category : FeatureCategory.getAll()) {
            if ("hud".equalsIgnoreCase(category.getName())) continue;
            categories.add(category);
        }

        int screenWidth = getAvailableWidth();
        int screenHeight = getAvailableHeight();

        // lay the category columns out in rows so everything stays on screen,
        // no matter the window size, gui scale or the ClickGui scale setting
        int marginX = 20;
        int marginTop = 20;
        int columnWidth = CategoryPanel.WIDTH + 2;
        int columns = Math.max(1, (screenWidth - marginX) / columnWidth);
        int rows = Math.max(1, (categories.size() + columns - 1) / columns);
        int rowHeight = Math.max(CategoryPanel.HEADER_HEIGHT + 6, (screenHeight - marginTop) / rows);

        for (int i = 0; i < categories.size(); i++) {
            FeatureCategory category = categories.get(i);

            Point old = oldPositions.get(category);
            Point pos;
            if (old != null && isHeaderVisible(old, screenWidth, screenHeight)) {
                pos = old; // keep user dragged position while it is still reachable
            } else {
                pos = new Point(marginX + (i % columns) * columnWidth,
                        marginTop + (i / columns) * rowHeight);
            }
            categoryPositions.put(category, pos);

            CategoryPanel panel = new CategoryPanel(category.getName());

            for (Feature feature : FEATURE_SERVICE.getStorage().getByCategory(category)) {
                panel.addPanel(new FeaturePanel(feature));
            }

            categoryPanels.put(category, panel);
        }
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        if (FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class) != null && FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class).background.get()) {
            renderMenuBackground(context);
        }

        NAVIGATE_PANEL.render(context, FONT_SERVICE.rendererProvider.getRenderer(), mouseX, mouseY);

        int scaledMouseX = (int) (mouseX / scale);
        int scaledMouseY = (int) (mouseY / scale);

        context.pose().pushMatrix();
        context.pose().scale(scale, scale);

        for (FeatureCategory category : categoryPanels.keySet()) {
            Point pos = categoryPositions.get(category);
            if (pos == null) continue;

            CategoryPanel panel = categoryPanels.get(category);
            panel.render(context, FONT_SERVICE.rendererProvider.getRenderer(), pos.x, pos.y, scaledMouseX, scaledMouseY);
        }

        context.pose().popMatrix();
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void renderBackground(GuiGraphics context, int i, int j, float f) {
        if (MC.level != null && FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class).blur.get())
            this.renderBlurredBackground(context);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean bl) {
        NAVIGATE_PANEL.mouseClicked(click.x(), click.y(), FONT_SERVICE.rendererProvider.getRenderer());

        int scaledMouseX = (int) (click.x() / scale);
        int scaledMouseY = (int) (click.y() / scale);

        for (FeatureCategory category : categoryPanels.keySet()) {
            Point pos = categoryPositions.get(category);
            if (pos == null) continue;

            CategoryPanel panel = categoryPanels.get(category);

            if (panel.isHeaderHovered(scaledMouseX, scaledMouseY, pos.x, pos.y) && click.button() == 0) {
                draggingCategory = true;
                draggedCategory = category;

                dragStartX = scaledMouseX;
                dragStartY = scaledMouseY;

                initialCategoryX = pos.x;
                initialCategoryY = pos.y;

                return true;
            }
        }

        if (!draggingCategory) {
            for (FeatureCategory category : categoryPanels.keySet()) {
                Point pos = categoryPositions.get(category);
                if (pos == null) continue;

                CategoryPanel panel = categoryPanels.get(category);

                if (panel.mouseClicked(scaledMouseX, scaledMouseY, click.button(), pos.x, pos.y)) {
                    return true;
                }
            }
        }
        return super.mouseClicked(click, bl);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int scaledMouseX = (int) (mouseX / scale);
        int scaledMouseY = (int) (mouseY / scale);
        int scaledHeight = (int) (this.height / scale);

        for (FeatureCategory category : FeatureCategory.getAll()) {
            if ("hud".equalsIgnoreCase(category.getName())) continue;

            Point pos = categoryPositions.get(category);
            if (pos == null) continue;
            CategoryPanel panel = categoryPanels.get(category);
            if (panel != null && panel.mouseScrolled(scaledMouseX, scaledMouseY, verticalAmount, pos.x, pos.y)) {
                return true;
            }
        }

        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        int scaledMouseX = (int) (event.x() / scale);
        int scaledMouseY = (int) (event.y() / scale);

        if (draggingCategory && draggedCategory != null) {
            Point pos = categoryPositions.get(draggedCategory);
            if (pos != null) {
                // keep a strip of the header reachable so a panel can never be lost off screen
                int screenWidth = getAvailableWidth();
                int screenHeight = getAvailableHeight();
                pos.x = clamp(initialCategoryX + (scaledMouseX - dragStartX),
                        -(CategoryPanel.WIDTH - 12), screenWidth - 12);
                pos.y = clamp(initialCategoryY + (scaledMouseY - dragStartY),
                        0, screenHeight - CategoryPanel.HEADER_HEIGHT);
                return true;
            }
        }

        boolean handled = false;

        for (FeatureCategory category : categoryPanels.keySet()) {
            Point pos = categoryPositions.get(category);
            if (pos == null) continue;

            CategoryPanel panel = categoryPanels.get(category);
            panel.mouseDragged(scaledMouseX, scaledMouseY, event.button(), pos.x, pos.y);
            handled = true;
        }

        return handled || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        int scaledMouseX = (int) (event.x() / scale);
        int scaledMouseY = (int) (event.y() / scale);

        draggingCategory = false;
        draggedCategory = null;

        for (FeatureCategory category : categoryPanels.keySet()) {
            Point pos = categoryPositions.get(category);
            if (pos == null) continue;

            CategoryPanel panel = categoryPanels.get(category);
            panel.mouseReleased(scaledMouseX, scaledMouseY, event.button(), pos.x, pos.y);
        }

        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        int keyCode = keyInput.input();

        for (FeatureCategory category : categoryPanels.keySet()) {
            CategoryPanel panel = categoryPanels.get(category);
            if (panel != null) {
                panel.keyPressed(keyCode);
            }
        }
        return super.keyPressed(keyInput);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
