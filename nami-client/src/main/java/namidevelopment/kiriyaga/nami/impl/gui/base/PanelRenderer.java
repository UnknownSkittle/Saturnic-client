package namidevelopment.kiriyaga.nami.impl.gui.base;


import namidevelopment.kiriyaga.nami.impl.feature.client.ClickGuiFeature;
import namidevelopment.kiriyaga.nami.impl.feature.client.ColorFeature;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;


import java.awt.*;


import static namidevelopment.kiriyaga.nami.Nami.*;
import static namidevelopment.kiriyaga.api.NamiApi.*;import static namidevelopment.kiriyaga.api.util.ColorUtils.toRGBA;


public class PanelRenderer {
    private final ColorFeature colorFeature;
    private final ClickGuiFeature clickGuiFeature;
    public PanelRenderer() {
        this.colorFeature = FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class);
        this.clickGuiFeature = FEATURE_SERVICE.getStorage().getByClass(ClickGuiFeature.class);
    }

    public void renderPanel(GuiGraphics context, int x, int y, int width, int height, int headerHeight, boolean renderHeader, boolean renderBackground) {

        Color primary = colorFeature.getStyledGlobalColor();
        Color secondary = colorFeature.getStyledSecondColor();

        if (renderBackground) {
            int bgColor = toRGBA(new Color(18, 18, 18, clickGuiFeature.guiAlpha.get()));
            context.fill(x, y, x + width, y + height, bgColor);
            // subtle inner highlight for depth
            int inner = toRGBA(new Color(255, 255, 255, 10));
            context.fill(x + 1, y + (renderHeader ? headerHeight + 1 : 1), x + width - 1, y + (renderHeader ? headerHeight + 2 : 2), inner);
        }

        int lineColor;
        int accentLine;
        if (clickGuiFeature.lines.get()) {
            lineColor = toRGBA(new Color(primary.getRed(), primary.getGreen(), primary.getBlue(), 180));
            accentLine = primary.getRGB();
        } else {
            lineColor = toRGBA(new Color(10, 10, 10, 160));
            accentLine = toRGBA(new Color(55, 55, 55, 180));
        }

        // outer border
        context.fill(x, y, x + width, y + 1, lineColor); // top
        context.fill(x, y + height - 1, x + width, y + height, lineColor); // bottom
        context.fill(x, y + 1, x + 1, y + height - 1, lineColor); // left
        context.fill(x + width - 1, y + 1, x + width, y + height - 1, lineColor); // right

        if (renderHeader && headerHeight > 0) {
            context.fill(x + 1, y + 1, x + width - 1, y + headerHeight, toRGBA(new Color(primary.getRed(), primary.getGreen(), primary.getBlue(), Math.max(140, clickGuiFeature.guiAlpha.get()))));
            // header bottom accent line
            context.fill(x + 1, y + headerHeight, x + width - 1, y + headerHeight + 1, accentLine);
            // subtle header highlight
            context.fill(x + 1, y + 1, x + width - 1, y + 2, toRGBA(new Color(255, 255, 255, 35)));
        } else {
            // top accent when no header
            context.fill(x + 1, y + 1, x + width - 1, y + 2, accentLine);
        }
    }

    public void renderHeaderText(GuiGraphics context, Font textRenderer, String text, int x, int y, int headerHeight, int padding) {
        if (text == null || textRenderer == null) return; // ???

        Color textCol =  FEATURE_SERVICE.getStorage().getByClass(ColorFeature.class).getStyledTextColor(255);

        int textY = y + (headerHeight - textRenderer.lineHeight) / 2;
        FONT_SERVICE.drawText(context, text, x + padding, textY + 1, toRGBA(textCol), true);
    }


    public void renderPanel(GuiGraphics context, int x, int y, int width, int height, int headerHeight) {
        renderPanel(context, x, y, width, height, headerHeight, true, true);
    }

    public void renderPanel(GuiGraphics context, int x, int y, int width, int height, int headerHeight, boolean renderHeader) {
        renderPanel(context, x, y, width, height, headerHeight, renderHeader, true);
    }
}
