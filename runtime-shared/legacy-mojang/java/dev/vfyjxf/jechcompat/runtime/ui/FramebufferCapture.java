package dev.vfyjxf.jechcompat.runtime.ui;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;

/** Captures client framebuffer PNG screenshots for step verification and failure forensics. */
public final class FramebufferCapture {

    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");

    private FramebufferCapture() {}

    public static String capturePng(Path screenshotsDir, String fileName) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getMainRenderTarget() == null) {
            return null;
        }
        try {
            Files.createDirectories(screenshotsDir);
            String clean = fileName.endsWith(".png") ? fileName : fileName + ".png";
            Path out = screenshotsDir.resolve(clean);
            try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(out);
            }
            return out.getFileName().toString();
        } catch (Throwable t) {
            LOG.warn("Failed to capture screenshot {}: {}", fileName, t.getMessage());
            return null;
        }
    }
}
