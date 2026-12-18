package me.towdium.jecharacters.ui.modern;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ui.spi.UiFontBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

/**
 * Shared Minecraft 1.21.10+ / 26.x SPI implementation of {@link UiFontBridge}.
 */
@AutoService(UiFontBridge.class)
public final class ModernFontBridge implements UiFontBridge {

    @Override
    public int measureWidth(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        Font font = Minecraft.getInstance().font;
        return font == null ? text.length() * 6 : font.width(text);
    }

    @Override
    public int lineHeight() {
        Font font = Minecraft.getInstance().font;
        return font == null ? 9 : font.lineHeight;
    }
}
