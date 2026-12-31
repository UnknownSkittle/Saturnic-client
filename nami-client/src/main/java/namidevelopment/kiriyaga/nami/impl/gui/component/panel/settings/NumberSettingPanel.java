package namidevelopment.kiriyaga.nami.impl.gui.component.panel.settings;

import namidevelopment.kiriyaga.nami.impl.gui.Theme;
import namidevelopment.kiriyaga.nami.impl.gui.base.BasePanel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.awt.*;

import static namidevelopment.kiriyaga.api.NamiApi.FONT_SERVICE;
import static namidevelopment.kiriyaga.api.util.ColorUtils.toRGBA;

public abstract class NumberSettingPanel<T extends Number> extends BasePanel {

    public static final int HEIGHT = Theme.ROW_HEIGHT;
    protected static final int PADDING = Theme.ROW_PADDING_X;
    protected static final int SLIDER_HEIGHT = 3;

    protected boolean waiting = false;
    protected String input = "";
    protected boolean dragging = false;

    public NumberSettingPanel() {
        this.height = HEIGHT;
    }

    protected abstract String getSettingName();
    protected abstract double getValue();
    protected abstract double getMin();
    protected abstract double getMax();
    protected abstract void setValueFromDouble(double value);
    protected abstract String formatValue(double value);

    @Override
    public void render(GuiGraphics context, Font font, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY);
        drawRowBackground(context, mouseX, mouseY, false);

        int textY = y + 5;
        FONT_SERVICE.drawText(context, getSettingName(), x + PADDING, textY, toRGBA(Theme.text()), true);

        String val = waiting ? (input + "_") : formatValue(getValue());
        int valX = x + width - PADDING - FONT_SERVICE.getWidth(val);
        FONT_SERVICE.drawText(context, val, valX, textY, toRGBA(Theme.textSecondary()), true);

        renderSlider(context);
    }

    @Override
    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        if (!isHovered(mouseX, mouseY)) return false;

        if (button == 0) {
            dragging = true;
            updateValue(mouseX);
            return true;
        }

        if (button == 1) {
            waiting = true;
            input = "";
            dragging = false;
            return true;
        }

        return false;
    }

    @Override
    public void keyPressed(int keyCode) {
        if (!waiting) return;
        if (keyCode == GLFW.GLFW_KEY_ENTER) {
            applyValue();
            return;
        }

        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            waiting = false;
            input = "";
            return;
        }

        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            if (!input.isEmpty()) {
                input = input.substring(0, input.length() - 1);
            }
            return;
        }

        if (keyCode >= GLFW.GLFW_KEY_0 && keyCode <= GLFW.GLFW_KEY_9) {
            input += (char) keyCode;
            return;
        }

        if (keyCode >= GLFW.GLFW_KEY_KP_0 && keyCode <= GLFW.GLFW_KEY_KP_9) {
            input += (char) ('0' + (keyCode - GLFW.GLFW_KEY_KP_0));
            return;
        }

        if ((keyCode == GLFW.GLFW_KEY_PERIOD || keyCode == GLFW.GLFW_KEY_KP_DECIMAL) && !input.contains(".")) {
            input += ".";
            return;
        }

        if (keyCode == GLFW.GLFW_KEY_MINUS && input.isEmpty()) {
            input += "-";
            return;
        }

        waiting = false;
        input = "";
    }

    @Override
    public boolean mouseReleased(int mouseX, int mouseY, int button) {
        if (button == 0) dragging = false;
        return dragging;
    }

    @Override
    public void mouseDragged(int mouseX, int mouseY, int button) {
        if (!waiting && dragging) {
            updateValue(mouseX);
        }
    }

    @Override
    protected String getName() {
        return getSettingName();
    }

    @Override
    protected boolean isEnabled() {
        return true;
    }

    @Override
    protected Color getTextColor() {
        return Theme.text();
    }

    private void renderSlider(GuiGraphics context) {
        int sliderX = x + PADDING;
        int sliderY = y + height - SLIDER_HEIGHT - 4;
        int sliderWidth = width - PADDING * 2;
        if (sliderWidth <= 0) return;

        double range = getMax() - getMin();
        double percent = range == 0 ? 0 : (getValue() - getMin()) / range;
        percent = Math.max(0, Math.min(1, percent));

        int filled = (int) Math.round(sliderWidth * percent);

        context.fill(sliderX, sliderY, sliderX + sliderWidth, sliderY + SLIDER_HEIGHT, toRGBA(new Color(60, 60, 60, 180)));
        context.fill(sliderX, sliderY, sliderX + filled, sliderY + SLIDER_HEIGHT, toRGBA(Theme.accent()));
    }

    private void applyValue() {
        try {
            if (input.isEmpty() || input.equals("-") || input.equals(".")) {
                waiting = false;
                input = "";
                return;
            }
            double value = Double.parseDouble(input);
            value = Math.max(getMin(), Math.min(getMax(), value));
            setValueFromDouble(value);
        } catch (Exception ignored) {
        }
        waiting = false;
        input = "";
    }

    private void updateValue(double mouseX) {
        int sliderX = x + PADDING;
        int sliderWidth = width - PADDING * 2;
        if (sliderWidth <= 0) return;
        double percent = (mouseX - sliderX) / (double) sliderWidth;
        percent = Math.max(0, Math.min(1, percent));
        double value = getMin() + percent * (getMax() - getMin());
        setValueFromDouble(value);
    }
}
