package me.towdium.jecharacters.config.spi;

import me.towdium.jecharacters.config.core.ConfigDiagnostics;
import me.towdium.jecharacters.config.core.JechConfigData;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Thread-safe in-memory {@link ConfigBackend} used as a safe fallback in unit tests and headless runs.
 */
public final class InMemoryConfigBackend implements ConfigBackend {

    private final Path configDir;
    private volatile boolean ready;
    private volatile JechConfigData stored = JechConfigData.defaults();
    private volatile Runnable reloadCallback;
    private volatile long lastLoadedMs;
    private volatile long lastSavedMs;

    public InMemoryConfigBackend() {
        this(Paths.get("config"), true);
    }

    public InMemoryConfigBackend(Path configDir, boolean startReady) {
        this.configDir = configDir != null ? configDir : Paths.get("config");
        this.ready = startReady;
    }

    @Override
    public String id() {
        return "in-memory";
    }

    @Override
    public Path configDir() {
        return configDir;
    }

    @Override
    public Path primaryConfigFile() {
        return configDir.resolve("jecharacters-memory.json");
    }

    @Override
    public boolean isReady() {
        return ready;
    }

    @Override
    public void initialize(Runnable externalReloadCallback) {
        this.reloadCallback = externalReloadCallback;
        if (ready) {
            lastLoadedMs = System.currentTimeMillis();
        }
    }

    public void simulateReady(JechConfigData initialData) {
        if (initialData != null) {
            this.stored = initialData;
        }
        this.ready = true;
        this.lastLoadedMs = System.currentTimeMillis();
        Runnable cb = this.reloadCallback;
        if (cb != null) {
            cb.run();
        }
    }

    public void simulateExternalEdit(JechConfigData externalData) {
        if (externalData != null) {
            this.stored = externalData;
        }
        this.ready = true;
        this.lastLoadedMs = System.currentTimeMillis();
        Runnable cb = this.reloadCallback;
        if (cb != null) {
            cb.run();
        }
    }

    @Override
    public JechConfigData read() {
        return stored;
    }

    @Override
    public boolean write(JechConfigData data) {
        if (!ready || data == null) {
            return false;
        }
        this.stored = data;
        this.lastSavedMs = System.currentTimeMillis();
        return true;
    }

    @Override
    public void reload() {
        if (ready && reloadCallback != null) {
            lastLoadedMs = System.currentTimeMillis();
            reloadCallback.run();
        }
    }

    @Override
    public ConfigDiagnostics diagnostics() {
        return ConfigDiagnostics.builder(id())
                .configFile(primaryConfigFile())
                .loaded(ready)
                .lastLoadedEpochMs(lastLoadedMs)
                .lastSavedEpochMs(lastSavedMs)
                .build();
    }
}
