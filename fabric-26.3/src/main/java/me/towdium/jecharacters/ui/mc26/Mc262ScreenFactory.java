package me.towdium.jecharacters.ui.mc26;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ui.modern.JechScreenFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * MC 26.2+ {@link JechScreenFactory} using {@code Minecraft.gui.screen()} / {@code Minecraft.gui.setScreen(...)}.
 */
@AutoService(JechScreenFactory.class)
public final class Mc262ScreenFactory implements JechScreenFactory {

    @Override
    public Screen create(@Nullable Screen parent) {
        return new Mc26ConfigScreen(parent);
    }

    @Override
    @Nullable
    public Screen currentScreen() {
        return Minecraft.getInstance().gui.screen();
    }

    @Override
    public void setScreen(@Nullable Screen screen) {
        Minecraft.getInstance().gui.setScreen(screen);
    }
}
