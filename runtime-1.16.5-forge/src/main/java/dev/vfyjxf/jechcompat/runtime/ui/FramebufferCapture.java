package dev.vfyjxf.jechcompat.runtime.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.NativeImage;
import net.minecraft.util.ScreenShotHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;

public final class FramebufferCapture {

    private static final Logger LOG = LogManager.getLogger("jech-compat");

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
            try (NativeImage image = ScreenShotHelper.takeScreenshot(
                    mc.getWindow().getWidth(),
                    mc.getWindow().getHeight(),
                    mc.getMainRenderTarget())) {
                image.writeToFile(out);
            }
            return out.getFileName().toString();
        } catch (Throwable t) {
            LOG.warn("Failed to capture screenshot {}: {}", fileName, t.getMessage());
            return null;
        }
    }
}
