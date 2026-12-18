package me.towdium.jecharacters.ui.mc1165;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ui.spi.UiFontBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

/**
 * Minecraft 1.16.5 Forge SPI implementation of {@link UiFontBridge}.
 */
@AutoService(UiFontBridge.class)
public final class Mc1165ForgeFontBridge implements UiFontBridge {

    @Override
    public int measureWidth(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        FontRenderer font = Minecraft.getInstance().font;
        return font == null ? text.length() * 6 : font.width(text);
    }

    @Override
    public int lineHeight() {
        FontRenderer font = Minecraft.getInstance().font;
        return font == null ? 9 : font.lineHeight;
    }
}
