package me.towdium.jecharacters;

import java.util.Iterator;
import java.util.ServiceLoader;

public interface PlatformUtils {

    PlatformUtils INSTANCE = load();

    static PlatformUtils load() {
        Iterator<PlatformUtils> providers =
                ServiceLoader.load(PlatformUtils.class, PlatformUtils.class.getClassLoader()).iterator();
        if (!providers.hasNext()) {
            throw new IllegalStateException(
                    "No PlatformUtils SPI provider found (missing META-INF/services/me.towdium.jecharacters.PlatformUtils)");
        }
        return providers.next();
    }

    void sendMessage(String message);

    boolean isModLoaded(String modid);

    default int openConfigScreen() {
        return 0;
    }

    default void runOnClientThread(Runnable task) {
        task.run();
    }
}
