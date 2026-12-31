package me.unknownskittle.saturnic.mixin;

import me.unknownskittle.saturnic.impl.client.ClientBranding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LoadingOverlay.class)
public abstract class MixinLoadingOverlay {

    @Inject(method = "render", at = @At("RETURN"))
    private void saturnic$render(GuiGraphics g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        try {
            int w = g.guiWidth();
            int h = g.guiHeight();

            // Signature background (overdraw default loading screen)
            int bg = 0xFF0F0A14; // deep dark purple-black
            int accent = 0xFFA855F7; // signature purple
            g.fill(0, 0, w, h, bg);
            g.fill(0, 0, w, 2, accent & 0x66FFFFFF);
            g.fill(0, h - 2, w, h, 0xFF1A1022);

            // Center logo
            int logoSize = Math.max(64, Math.min(128, Math.min(w, h) / 4));
            int logoX = (w - logoSize) / 2;
            int logoY = (h - logoSize) / 2 - 30;
            try {
                ClientBranding.drawLogo(g, logoX, logoY, logoSize);
            } catch (Throwable ignored) {}

            // Title
            String title = "Saturnic";
            int titleW = Minecraft.getInstance().font.width(title);
            g.drawString(Minecraft.getInstance().font, title, (w - titleW) / 2, logoY + logoSize + 14, 0xFFEDE7F6, false);

            // Progress
            float progress = readProgress();
            if (progress < 0f) progress = 0f;
            if (progress > 1f) progress = 1f;

            int barW = Math.max(180, Math.min(420, w / 3));
            int barH = 6;
            int barX = (w - barW) / 2;
            int barY = h - Math.max(50, h / 6);

            g.fill(barX - 1, barY - 1, barX + barW + 1, barY + barH + 1, 0xFF2A1F33);
            g.fill(barX, barY, barX + barW, barY + barH, 0xFF1A1420);
            int fill = (int) (barW * progress);
            if (fill > 0) {
                g.fill(barX, barY, barX + fill, barY + barH, accent);
                g.fill(barX, barY, barX + fill, barY + 1, 0xFFD8B4FE);
            }

            String pct = Math.round(progress * 100) + "%";
            int pctW = Minecraft.getInstance().font.width(pct);
            g.drawString(Minecraft.getInstance().font, pct, (w - pctW) / 2, barY + barH + 8, 0xFFBBA8CC, false);
        } catch (Throwable ignored) {
            // Never break loading screen.
        }
    }

    private float readProgress() {
        // Try known field names via reflection to avoid mapping fragility.
        String[] names = {"currentProgress", "progress"};
        for (String name : names) {
            try {
                java.lang.reflect.Field f = LoadingOverlay.class.getDeclaredField(name);
                f.setAccessible(true);
                return f.getFloat(this);
            } catch (Throwable ignored) {}
        }
        // Fallback: use reload progress
        try {
            java.lang.reflect.Field f = LoadingOverlay.class.getDeclaredField("reload");
            f.setAccessible(true);
            Object reload = f.get(this);
            if (reload != null) {
                java.lang.reflect.Method m = reload.getClass().getMethod("getActualProgress");
                Object v = m.invoke(reload);
                if (v instanceof Float fl) return fl;
            }
        } catch (Throwable ignored) {}
        return 0f;
    }
}
