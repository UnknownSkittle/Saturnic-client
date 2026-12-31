package namidevelopment.kiriyaga.nami.impl.gui.component.panel.settings;

import namidevelopment.kiriyaga.api.model.setting.KeyBindSetting;
import namidevelopment.kiriyaga.api.util.KeyUtils;
import namidevelopment.kiriyaga.nami.impl.feature.client.ClickGuiFeature;
import namidevelopment.kiriyaga.nami.impl.gui.Theme;
import namidevelopment.kiriyaga.nami.impl.gui.base.BasePanel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.awt.*;

import static namidevelopment.kiriyaga.api.NamiApi.FONT_SERVICE;
import static namidevelopment.kiriyaga.api.util.ColorUtils.toRGBA;

public class KeyBindSettingPanel extends BasePanel {

    public static final int HEIGHT = Theme.ROW_HEIGHT;
    private static final int PADDING = Theme.ROW_PADDING_X;

    private final KeyBindSetting setting;
    private static KeyBindSetting waitingForKeyBind = null;

    public KeyBindSettingPanel(KeyBindSetting setting) {
        this.setting = setting;
        this.height = HEIGHT;
    }

    @Override
    public void render(GuiGraphics context, Font font, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY);
        drawRowBackground(context, mouseX, mouseY, false);

        String nameStr = hovered ? (setting.isHoldMode() ? "Hold" : "Toggle") : setting.getName();
        FONT_SERVICE.drawText(context, nameStr, x + PADDING, getTextY(), toRGBA(Theme.text()), true);

        String valueStr = waitingForKeyBind == setting ? "Listening..." : KeyUtils.getKeyName(setting.get());
        Color valueColor = waitingForKeyBind == setting ? Theme.accent() : Theme.textSecondary();
        int valueX = x + width - PADDING - FONT_SERVICE.getWidth(valueStr);
        FONT_SERVICE.drawText(context, valueStr, valueX, getTextY(), toRGBA(valueColor), true);
    }

    @Override
    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        if (!isHovered(mouseX, mouseY)) return false;

        if (waitingForKeyBind == setting) {
            if (isRequiredKeyboardBind() && !ClickGuiFeature.isKeyboardKey(button)) {
                waitingForKeyBind.set(ClickGuiFeature.getDefaultOpenKey());
                waitingForKeyBind = null;
                return true;
            }
            waitingForKeyBind.set(button);
            waitingForKeyBind = null;
            return true;
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            setting.setHoldMode(!setting.isHoldMode());
            return true;
        }

        if (button == 0) {
            waitingForKeyBind = (waitingForKeyBind == null) ? setting : null;
            return true;
        }

        return false;
    }

    @Override
    public void keyPressed(int keyCode) {
        if (waitingForKeyBind != null) {
            if (isRequiredKeyboardBind()) {
                if (keyCode == GLFW.GLFW_KEY_DELETE || keyCode == GLFW.GLFW_KEY_ESCAPE
                        || !ClickGuiFeature.isKeyboardKey(keyCode)) {
                    waitingForKeyBind.set(ClickGuiFeature.getDefaultOpenKey());
                } else {
                    waitingForKeyBind.set(keyCode);
                }
            } else if (keyCode == GLFW.GLFW_KEY_DELETE || keyCode == GLFW.GLFW_KEY_ESCAPE) {
                waitingForKeyBind.set(-1);
            } else {
                waitingForKeyBind.set(keyCode);
            }
            waitingForKeyBind = null;
        }
    }

    private boolean isRequiredKeyboardBind() {
        return setting.getParentFeature() instanceof ClickGuiFeature;
    }

    @Override
    protected String getName() {
        return setting.getName();
    }

    @Override
    protected boolean isEnabled() {
        return true;
    }

    @Override
    protected Color getTextColor() {
        return Theme.text();
    }
}
