package me.unknownskittle.saturnic.impl.gui.screen;

import me.unknownskittle.saturnic.api.model.command.CommandSource;
import me.unknownskittle.saturnic.impl.feature.client.ClickGuiFeature;
import me.unknownskittle.saturnic.impl.gui.base.SaturnicScreen;
import me.unknownskittle.saturnic.impl.gui.widget.TextBoxWidget;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static me.unknownskittle.saturnic.api.SaturnicApi.CAT_FORMAT;
import static me.unknownskittle.saturnic.api.SaturnicApi.CHAT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.COMMAND_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.FONT_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.FEATURE_SERVICE;
import static me.unknownskittle.saturnic.api.SaturnicApi.MC;
import static me.unknownskittle.saturnic.Saturnic.CLICK_GUI_SCREEN;
import static me.unknownskittle.saturnic.Saturnic.NAVIGATE_PANEL;

/**
 * In-game command line: type client commands (without prefix) and see the output
 * right in the panel instead of chat. Everything the {@code -} prefix commands do
 * works here: toggling features, changing settings, saving configs, ...
 */
public class ConsoleScreen extends SaturnicScreen {

    private static final int MAX_LINES = 500;

    private TextBoxWidget input;
    private final Deque<Component> lines = new ArrayDeque<>();
    private final List<String> history = new ArrayList<>();
    private int historyIndex = -1;
    private boolean mirrorAttached = false;

    public ConsoleScreen() {
        super(Component.literal("Saturnic Console"));
    }

    @Override
    protected void init() {
        super.init();

        int width = Math.min(560, this.width - 40);
        if (input == null) {
            input = new TextBoxWidget(20, this.height - 34, width - 54, 20);
            input.setOnEnter(this::submit);
            addLine(CAT_FORMAT.format("{gray}Type a command, e.g. {global}toggle esp{gray}, "
                    + "{global}feature killaura on{gray}, {global}help{gray}."));
        } else {
            input.setPosition(20, this.height - 34);
        }

        attachMirror();
    }

    @Override
    public void tick() {
        super.tick();
        attachMirror();
    }

    /** While this screen is open, chat output is mirrored into the console. */
    private void attachMirror() {
        if (mirrorAttached) return;
        CHAT_SERVICE.mirror = message -> MC.execute(() -> addLine(message));
        mirrorAttached = true;
    }

    private void detachMirror() {
        if (!mirrorAttached) return;
        CHAT_SERVICE.mirror = null;
        mirrorAttached = false;
    }

    @Override
    public void removed() {
        detachMirror();
        super.removed();
    }

    private void submit() {
        String text = input.getText().trim();
        if (text.isEmpty()) return;

        history.add(text);
        historyIndex = history.size();
        input.clear();

        addLine(CAT_FORMAT.format("{secondary}> {global}" + text));

        // accept both raw input and input carrying the configured prefix
        String prefix = COMMAND_SERVICE.getExecutor().getPrefix();
        String command = text.startsWith(prefix) ? text.substring(prefix.length()).trim() : text;
        if (command.isEmpty()) return;

        try {
            COMMAND_SERVICE.getSuggester().getDispatcher().execute(command, new CommandSource());
        } catch (Exception e) {
            addLine(CAT_FORMAT.format("{red}" + e.getMessage()));
        }
    }

    private void addLine(Component line) {
        lines.addLast(line);
        while (lines.size() > MAX_LINES) lines.removeFirst();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean keyPressed(KeyEvent keyInput) {
        if (input != null && input.isFocused()) {
            if (keyInput.input() == org.lwjgl.glfw.GLFW.GLFW_KEY_UP) {
                if (historyIndex > 0) {
                    historyIndex--;
                    replaceInput(history.get(historyIndex));
                }
                return true;
            }
            if (keyInput.input() == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) {
                if (historyIndex < history.size() - 1) {
                    historyIndex++;
                    replaceInput(history.get(historyIndex));
                } else {
                    historyIndex = history.size();
                    replaceInput("");
                }
                return true;
            }
        }

        return input.keyPressed(keyInput.input(), keyInput.scancode(), keyInput.modifiers())
                || super.keyPressed(keyInput);
    }

    private void replaceInput(String text) {
        input.clear();
        // TextBoxWidget has no setter; feed the text through its own path
        for (char c : text.toCharArray()) input.charTyped(c, 0);
        input.setFocused(true);
    }

    @Override
    public boolean charTyped(CharacterEvent charInput) {
        String character = charInput.codepointAsString();
        if (character.isEmpty()) return super.charTyped(charInput);
        return input.charTyped(character.charAt(0), charInput.modifiers()) || super.charTyped(charInput);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean bl) {
        NAVIGATE_PANEL.mouseClicked(click.x(), click.y(), FONT_SERVICE.rendererProvider.getRenderer());

        double sx = click.x() / CLICK_GUI_SCREEN.scale;
        double sy = click.y() / CLICK_GUI_SCREEN.scale;
        if (input.mouseClicked((int) sx, (int) sy, click.button())) return true;

        return super.mouseClicked(click, bl);
    }

    // ---------------------------------------------------------------- render

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        ClickGuiFeature clickGui = FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class);
        if (clickGui != null && clickGui.background.get()) {
            renderMenuBackground(context);
        }

        NAVIGATE_PANEL.render(context, FONT_SERVICE.rendererProvider.getRenderer(), mouseX, mouseY);

        context.pose().pushMatrix();
        context.pose().scale(CLICK_GUI_SCREEN.scale, CLICK_GUI_SCREEN.scale);

        int panelX = 20;
        int panelY = 24;
        int panelWidth = Math.min(560, this.width - 40) / (int) Math.max(1f, CLICK_GUI_SCREEN.scale);
        int panelHeight = (this.height - panelY - 44) / (int) Math.max(1f, CLICK_GUI_SCREEN.scale);

        // frame
        context.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0x88000000);
        context.fill(panelX, panelY, panelX + panelWidth, panelY + 1, 0xFF000000);
        FONT_SERVICE.drawText(context, "Console", panelX + 4, panelY + 4, 0xFFFFFFFF, true);

        // scrollable output lines, newest at the bottom
        Font font = FONT_SERVICE.rendererProvider.getRenderer();
        int lineHeight = FONT_SERVICE.getHeight() + 2;
        int contentTop = panelY + FONT_SERVICE.getHeight() + 8;
        int contentBottom = panelY + panelHeight - 4;
        int visible = Math.max(1, (contentBottom - contentTop) / lineHeight);

        int skip = Math.max(0, lines.size() - visible);
        int y = contentTop;
        for (Component line : skipLines(skip)) {
            if (y + lineHeight > contentBottom) break;
            FONT_SERVICE.drawText(context, line, panelX + 4, y, 0xFFFFFFFF, true);
            y += lineHeight;
        }

        input.render(context, font, (int) (mouseX / CLICK_GUI_SCREEN.scale), (int) (mouseY / CLICK_GUI_SCREEN.scale));

        context.pose().popMatrix();
    }

    private List<Component> skipLines(int count) {
        List<Component> out = new ArrayList<>();
        int i = 0;
        for (Component line : lines) {
            if (i++ >= count) out.add(line);
        }
        return out;
    }

    @Override
    public void renderBackground(GuiGraphics context, int i, int j, float f) {
        if (MC.level != null && FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class).blur.get())
            this.renderBlurredBackground(context);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
