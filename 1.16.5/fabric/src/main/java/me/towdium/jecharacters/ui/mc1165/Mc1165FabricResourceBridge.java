package me.towdium.jecharacters.ui.mc1165;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.NativeImage;
import me.towdium.jecharacters.JechExtensionStorage;
import me.towdium.jecharacters.ui.render.RgbaImage;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.spi.UiResourceBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;

/**
 * Minecraft 1.16.5 Fabric SPI implementation of {@link UiResourceBridge}.
 */
@AutoService(UiResourceBridge.class)
public final class Mc1165FabricResourceBridge implements UiResourceBridge {

    @Override
    @Nullable
    public InputStream openSpriteStream(SpriteId spriteId) throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getResourceManager() != null) {
            ResourceLocation loc = new ResourceLocation(spriteId.namespace(), spriteId.path());
            if (mc.getResourceManager().hasResource(loc)) {
                return mc.getResourceManager().getResource(loc).getInputStream();
            }
        }
        InputStream fromCore = SpriteId.class.getResourceAsStream("/" + spriteId.classpathPath());
        if (fromCore != null) {
            return fromCore;
        }
        return Mc1165FabricResourceBridge.class.getClassLoader().getResourceAsStream(spriteId.classpathPath());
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
                        int abgr = img.getPixelRGBA(x, y);
                        argb[row + x] = (abgr & 0xFF00FF00) | ((abgr & 0x00FF0000) >>> 16) | ((abgr & 0x000000FF) << 16);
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
        if (I18n.exists(key)) {
            return I18n.get(key, args);
        }
        return fallback;
    }

    @Override
    public boolean openConfigFolder() {
        return JechExtensionStorage.openConfigFolder();
    }
}
