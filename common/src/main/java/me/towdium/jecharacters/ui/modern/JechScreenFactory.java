package me.towdium.jecharacters.ui.modern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

import java.util.ServiceLoader;

/**
 * Version-specific SPI factory for creating and displaying the cross-version JECH OreUI config screen.
 */
public interface JechScreenFactory {

    Screen create(@Nullable Screen parent);

    @Nullable
    Screen currentScreen();

    void setScreen(@Nullable Screen screen);

    static JechScreenFactory find() {
        return ServiceLoader.load(JechScreenFactory.class, JechScreenFactory.class.getClassLoader())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No JechScreenFactory SPI provider found"));
    }

    static Screen createScreen(@Nullable Screen parent) {
        return find().create(parent);
    }

    static void showScreen(@Nullable Screen screen) {
        find().setScreen(screen);
    }

    static int openConfigScreen() {
        JechScreenFactory factory = find();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> factory.setScreen(factory.create(factory.currentScreen())));
        return 1;
    }
}
