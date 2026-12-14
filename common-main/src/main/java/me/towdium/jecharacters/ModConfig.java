package me.towdium.jecharacters;

import java.util.Iterator;
import java.util.ServiceLoader;

public interface ModConfig {

    ModConfig INSTANCE = load();

    static ModConfig load() {
        Iterator<ModConfig> providers =
                ServiceLoader.load(ModConfig.class, ModConfig.class.getClassLoader()).iterator();
        if (!providers.hasNext()) {
            throw new IllegalStateException(
                    "No ModConfig SPI provider found (missing META-INF/services/me.towdium.jecharacters.ModConfig)");
        }
        return providers.next();
    }

    void register();

    void reload();

    void save();
}
