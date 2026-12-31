package me.unknownskittle.saturnic.impl.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;

import static me.unknownskittle.saturnic.api.SaturnicApi.LOGGER;

public final class ClientBranding {
    private static boolean applied = false;
    public static final Identifier LOGO = Identifier.fromNamespaceAndPath("saturnic-client", "textures/gui/logo.png");

    private ClientBranding() {}

    public static void applyWindowIcon() {
        if (applied) return;
        applied = true;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return;
            long handle = mc.getWindow().handle();

            try (InputStream in = ClientBranding.class.getResourceAsStream("/assets/saturnic/icon.png")) {
                if (in == null) {
                    LOGGER.warn("Saturnic icon not found in resources.");
                    return;
                }
                BufferedImage img = ImageIO.read(in);
                if (img == null) return;
                ByteBuffer pixels = rgba(img);
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    GLFWImage image = GLFWImage.malloc(stack);
                    image.set(img.getWidth(), img.getHeight(), pixels);
                    GLFWImage.Buffer buf = GLFWImage.malloc(1, stack);
                    buf.put(0, image);
                    GLFW.glfwSetWindowIcon(handle, buf);
                } finally {
                    MemoryUtil.memFree(pixels);
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("Failed to set Saturnic window icon", t);
        }
    }

    public static void drawLogo(GuiGraphics g, int x, int y, int size) {
        try {
            g.blit(RenderPipelines.GUI_TEXTURED, LOGO, x, y, 0.0f, 0.0f, size, size, size, size);
        } catch (Throwable ignored) {
            // Fallback: simple mark if blit signature/runtime differs.
            g.fill(x, y, x + size, y + size, 0xFFAA55FF);
        }
    }

    private static ByteBuffer rgba(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] argb = new int[w * h];
        image.getRGB(0, 0, w, h, argb, 0, w);
        ByteBuffer buf = MemoryUtil.memAlloc(w * h * 4);
        for (int p : argb) {
            buf.put((byte) ((p >> 16) & 0xFF)); // R
            buf.put((byte) ((p >> 8) & 0xFF));  // G
            buf.put((byte) (p & 0xFF));         // B
            buf.put((byte) ((p >> 24) & 0xFF)); // A
        }
        buf.flip();
        return buf;
    }
}
