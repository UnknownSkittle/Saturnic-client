package me.unknownskittle.saturnic.impl.feature.client;

import me.unknownskittle.saturnic.api.model.feature.FeatureCategory;
import me.unknownskittle.saturnic.api.model.feature.Feature;
import me.unknownskittle.saturnic.api.annotation.RegisterFeature;
import me.unknownskittle.saturnic.api.model.setting.BoolSetting;
import me.unknownskittle.saturnic.api.model.setting.DoubleSetting;
import me.unknownskittle.saturnic.api.model.setting.IntSetting;
import org.lwjgl.glfw.GLFW;

import static me.unknownskittle.saturnic.Saturnic.*;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterFeature
public class ClickGuiFeature extends Feature {
    private static final int DEFAULT_OPEN_KEY = GLFW.GLFW_KEY_P;

    public final DoubleSetting uiScale = addSetting(new DoubleSetting("GUI Scale", 0.70, 0.35, 2.00));
    public final BoolSetting lines = addSetting(new BoolSetting("Lines", true));
    public final IntSetting guiAlpha = addSetting(new IntSetting("UIAlpha", 170, 0, 255));
    public final BoolSetting blur = addSetting(new BoolSetting("Blur", false));
    public final BoolSetting background = addSetting(new BoolSetting("Background", true));
    public final BoolSetting gradientFill = addSetting(new BoolSetting("Gradient", true));
    public final BoolSetting gear = addSetting(new BoolSetting("Gear", true));

    public ClickGuiFeature() {
        super("ClickGui", "Opens client UI.", FeatureCategory.of("Client"), "clickgui","click", "gui", "menu", "clckgui");
        this.keyBind.set(DEFAULT_OPEN_KEY);
        this.keyBind.setOnChanged(this::ensureKeyboardKeyBind);
    }

    public void ensureKeyboardKeyBind() {
        if (!isKeyboardKey(this.keyBind.get())) {
            this.keyBind.set(DEFAULT_OPEN_KEY);
        }
    }

    public static int getDefaultOpenKey() {
        return DEFAULT_OPEN_KEY;
    }

    public static boolean isKeyboardKey(int key) {
        return key >= GLFW.GLFW_KEY_SPACE && key <= GLFW.GLFW_KEY_MENU;
    }

    public float getUiScale() {
        return uiScale.get().floatValue();
    }

    @Override
    public void onEnable(){
        if (MC == null || MC.mouseHandler == null)
            return;

        NAVIGATE_PANEL.resetActive();
        // Keep legacy field for other screens that still use the old scaling model.
        CLICK_GUI_SCREEN.scale = this.uiScale.get().floatValue();
        HUD_EDITOR_SCREEN.scale = this.uiScale.get().floatValue();

        CLICK_GUI_SCREEN.refreshPanels();
        HUD_EDITOR_SCREEN.refreshPanels();

        MC.setScreen(CLICK_GUI_SCREEN);
        this.toggle();
    }
}
