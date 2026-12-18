package me.towdium.jecharacters.ui.mc26;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.NativeImage;
import me.towdium.jecharacters.ui.modern.ModernScreenSupport;
import me.towdium.jecharacters.ui.render.RgbaImage;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.spi.UiResourceBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * Minecraft 26.x SPI implementation of {@link UiResourceBridge}.
 */
@AutoService(UiResourceBridge.class)
public final class Mc26ResourceBridge implements UiResourceBridge {

    @Override
    @Nullable
    public InputStream openSpriteStream(SpriteId spriteId) throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getResourceManager() != null) {
            Identifier id = Identifier.fromNamespaceAndPath(spriteId.namespace(), spriteId.path());
            Optional<Resource> resource = mc.getResourceManager().getResource(id);
            if (resource.isPresent()) {
                return resource.get().open();
            }
        }
        InputStream fromCore = SpriteId.class.getResourceAsStream("/" + spriteId.classpathPath());
        if (fromCore != null) {
            return fromCore;
        }
        return Mc26ResourceBridge.class.getClassLoader().getResourceAsStream(spriteId.classpathPath());
    }

    @Override
    @Nullable
    public RgbaImage loadSprite(SpriteId spriteId) {
        try (InputStream in = openSpriteStream(spriteId)) {
            if (in == null) {
                return null;
            }
            try (NativeImage img = NativeImage.read(in)) {
                int w = img.getWidth();
                int h = img.getHeight();
                int[] argb = new int[w * h];
                for (int y = 0; y < h; y++) {
                    int row = y * w;
                    for (int x = 0; x < w; x++) {
                        argb[row + x] = img.getPixel(x, y);
                    }
                }
                return new RgbaImage(w, h, argb);
            }
        } catch (IOException ignored) {
            return null;
        }
    }

    @Override
    public String translate(String key, String fallback, Object... args) {
        String translated = I18n.get(key, args);
        return key.equals(translated) ? fallback : translated;
    }

    @Override
    public boolean openConfigFolder() {
        return ModernScreenSupport.openConfigFolder();
    }
}
