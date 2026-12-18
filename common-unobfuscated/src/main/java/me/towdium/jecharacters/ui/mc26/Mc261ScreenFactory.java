package me.towdium.jecharacters.ui.mc26;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ui.modern.JechScreenFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * MC 26.1.2 {@link JechScreenFactory} using {@code Minecraft.screen} / {@code Minecraft.setScreen}.
 */
@AutoService(JechScreenFactory.class)
public final class Mc261ScreenFactory implements JechScreenFactory {

    @Override
    public Screen create(@Nullable Screen parent) {
        return new Mc26ConfigScreen(parent);
    }

    @Override
    @Nullable
    public Screen currentScreen() {
        return Minecraft.getInstance().screen;
    }

    @Override
    public void setScreen(@Nullable Screen screen) {
        Minecraft.getInstance().setScreen(screen);
    }
}
