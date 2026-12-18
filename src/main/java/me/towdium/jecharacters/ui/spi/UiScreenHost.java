package me.towdium.jecharacters.ui.spi;

import me.towdium.jecharacters.ui.core.UiSound;

/**
 * Platform/version SPI for screen host utilities (clipboard, sound, closing, scale).
 */
public interface UiScreenHost {

    String getClipboard();

    void setClipboard(String text);

    void playSound(UiSound sound);

    void closeScreen();

    default float guiScale() {
        return 1.0f;
    }
}
