package me.towdium.jecharacters;

import java.util.Iterator;
import java.util.ServiceLoader;

public interface ModCommand {

    ModCommand INSTANCE = load();

    static ModCommand load() {
        Iterator<ModCommand> providers =
                ServiceLoader.load(ModCommand.class, ModCommand.class.getClassLoader()).iterator();
        if (!providers.hasNext()) {
            throw new IllegalStateException(
                    "No ModCommand SPI provider found (missing META-INF/services/me.towdium.jecharacters.ModCommand)");
        }
        return providers.next();
    }

    int setKeyboard(JechConfig.Spell keyboard);
}
