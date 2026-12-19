package me.towdium.jecharacters.config.fabric;

import me.towdium.jecharacters.config.core.ConfigDiagnostics;
import me.towdium.jecharacters.config.core.JechConfigData;
import me.towdium.jecharacters.config.spi.ConfigBackend;

import java.nio.file.Path;

/**
 * Reusable {@link ConfigBackend} base for all Fabric Minecraft versions (1.16.5 - 26.3),
 * backed by {@link ModernJsonConfigStore}.
 */
public abstract class AbstractFabricConfigBackend implements ConfigBackend {

    private volatile ModernJsonConfigStore store;
    private volatile Runnable reloadCallback;

    protected abstract Path resolveFabricConfigDir();

    protected boolean enableHotReloadWatcher() {
        return true;
    }

    @Override
    public String id() {
        return "fabric-modern-json";
    }

    @Override
    public Path configDir() {
        return resolveFabricConfigDir();
    }

    @Override
    public Path primaryConfigFile() {
        return configDir().resolve(ModernJsonConfigStore.DEFAULT_FILE_NAME);
    }

    @Override
    public boolean isReady() {
        ModernJsonConfigStore s = store;
        return s != null && s.isLoaded();
    }

    @Override
    public synchronized void initialize(Runnable externalReloadCallback) {
        this.reloadCallback = externalReloadCallback;
        if (store == null) {
            store = new ModernJsonConfigStore(primaryConfigFile(), enableHotReloadWatcher(), 250L);
        }
        store.load();
        store.startWatching(new Runnable() {
            @Override
            public void run() {
                reload();
            }
        });
    }

    @Override
    public JechConfigData read() {
        ModernJsonConfigStore s = store;
        if (s == null) {
            return JechConfigData.defaults();
        }
        if (!s.isLoaded()) {
            return s.load();
        }
        return s.current();
    }

    @Override
    public boolean write(JechConfigData data) {
        ModernJsonConfigStore s = store;
        if (s == null) {
            return false;
        }
        return s.save(data);
    }

    @Override
    public void reload() {
        ModernJsonConfigStore s = store;
        if (s == null) {
            return;
        }
        s.load();
        Runnable cb = reloadCallback;
        if (cb != null) {
            cb.run();
        }
    }

    @Override
    public ConfigDiagnostics diagnostics() {
        ModernJsonConfigStore s = store;
        if (s == null) {
            return ConfigDiagnostics.builder(id())
                    .configFile(primaryConfigFile())
                    .loaded(false)
                    .build();
        }
        return s.diagnostics();
    }

    @Override
    public synchronized void close() {
        if (store != null) {
            store.close();
        }
    }
}
