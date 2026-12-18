package me.towdium.jecharacters.ui.spi;

import me.towdium.jecharacters.ui.render.RgbaImage;
import me.towdium.jecharacters.ui.render.SpriteId;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;

/**
 * Platform/version SPI for loading individual standalone PNG assets, i18n lookup, and OS config folder access.
 */
public interface UiResourceBridge {

    /**
     * Opens an individual sprite PNG stream (e.g. from ResourceManager or mod classpath).
     * Resource packs can override individual icons automatically because sprites are NOT pre-stitched.
     */
    @Nullable
    InputStream openSpriteStream(SpriteId spriteId) throws IOException;

    /**
     * Decodes a standalone PNG stream into an ARGB pixel buffer.
     * Platform SPI may override using NativeImage; default uses standard JDK ImageIO.
     */
    @Nullable
    default RgbaImage loadSprite(SpriteId spriteId) {
        try (InputStream in = openSpriteStream(spriteId)) {
            if (in == null) {
                return null;
            }
            return RgbaImage.decodePng(in);
        } catch (IOException ignored) {
            return null;
        }
    }

    /**
     * Translates a localization key with optional format arguments.
     * Returns {@code fallback} if the key is not found or matches itself.
     */
    String translate(String key, String fallback, Object... args);

    /**
     * Opens the mod configuration directory in the host OS file explorer.
     */
    boolean openConfigFolder();
}
