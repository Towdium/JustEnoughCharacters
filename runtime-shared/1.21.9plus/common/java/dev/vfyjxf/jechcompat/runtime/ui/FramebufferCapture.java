package dev.vfyjxf.jechcompat.runtime.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;

/** Captures client framebuffer PNG screenshots for step verification and failure forensics (MC 1.21.9+). */
public final class FramebufferCapture {

    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");

    private FramebufferCapture() {}

    public static String capturePng(Path screenshotsDir, String fileName) {
        Minecraft mc = Minecraft.getInstance();
        var target = dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.mainRenderTarget(mc);
        if (target == null) {
            return null;
        }
        try {
            Files.createDirectories(screenshotsDir);
            String clean = fileName.endsWith(".png") ? fileName : fileName + ".png";
            Path out = screenshotsDir.resolve(clean);
            Screenshot.takeScreenshot(target, image -> {
                try (image) {
                    image.writeToFile(out);
                } catch (Throwable t) {
                    LOG.warn("Failed to write screenshot {}: {}", fileName, t.getMessage());
                }
            });
            return out.getFileName().toString();
        } catch (Throwable t) {
            LOG.warn("Failed to capture screenshot {}: {}", fileName, t.getMessage());
            return null;
        }
    }
}
