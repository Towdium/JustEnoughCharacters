package me.towdium.jecharacters.config.spi;

import me.towdium.jecharacters.config.core.ConfigDiagnostics;
import me.towdium.jecharacters.config.core.ConfigLogger;
import me.towdium.jecharacters.config.core.JechConfigData;
import me.towdium.jecharacters.config.storage.ExtensionFilesStore;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.ServiceLoader;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.UnaryOperator;

/**
 * Bulletproof middle layer coordinating a platform {@link ConfigBackend} (Forge/NeoForge/Fabric)
 * with {@link ExtensionFilesStore}, in-memory snapshots, pre-load write buffering,
 * self-save reload suppression, legacy scalar migration, cross-field validation, and listener fan-out.
 */
public final class JechConfigCoordinator {

    public interface ChangeListener {
        void onConfigApplied(JechConfigData core, ExtensionFilesStore.LoadedExtensions extensions);
    }

    private final ConfigBackend backend;
    private final ReentrantLock lock = new ReentrantLock();
    private final CopyOnWriteArrayList<ChangeListener> listeners = new CopyOnWriteArrayList<ChangeListener>();

    private volatile boolean initialized = false;
    private volatile ExtensionFilesStore extensionStore;
    private volatile JechConfigData current = JechConfigData.defaults();
    private volatile ExtensionFilesStore.LoadedExtensions currentExtensions = ExtensionFilesStore.LoadedExtensions.empty();

    // Deferred writes made before Forge/NeoForge finishes ModConfigEvent.Loading
    private JechConfigData pendingPreLoadWrite;

    // Self-save echo suppression (prevents NightConfig/WatchService feedback loops)
    private volatile boolean selfWriteInFlight = false;
    private volatile JechConfigData lastWrittenCore;
    private volatile long lastWriteCompletedMs = 0L;

    public JechConfigCoordinator(ConfigBackend backend) {
        this.backend = backend != null ? backend : new InMemoryConfigBackend();
    }

    /**
     * Discovers a platform {@link ConfigBackend} via {@link ServiceLoader} (trying the SPI classloader
     * first, then TCCL), falling back safely to {@link InMemoryConfigBackend} in headless/test runs.
     */
    public static ConfigBackend discoverBackend() {
        ConfigBackend found = findFirstProvider(ConfigBackend.class.getClassLoader());
        if (found != null) {
            return found;
        }
        ClassLoader tccl = Thread.currentThread().getContextClassLoader();
        if (tccl != null && tccl != ConfigBackend.class.getClassLoader()) {
            found = findFirstProvider(tccl);
            if (found != null) {
                return found;
            }
        }
        return new InMemoryConfigBackend();
    }

    private static ConfigBackend findFirstProvider(ClassLoader cl) {
        if (cl == null) {
            return null;
        }
        try {
            Iterator<ConfigBackend> it = ServiceLoader.load(ConfigBackend.class, cl).iterator();
            if (it.hasNext()) {
                return it.next();
            }
        } catch (Throwable t) {
            ConfigLogger.Holder.get().warn("Failed to load ConfigBackend via ServiceLoader", t);
        }
        return null;
    }

    public ConfigBackend backend() {
        return backend;
    }

    public Path configDir() {
        return backend.configDir();
    }

    public ExtensionFilesStore extensionStore() {
        ExtensionFilesStore store = extensionStore;
        if (store == null) {
            lock.lock();
            try {
                if (extensionStore == null) {
                    extensionStore = new ExtensionFilesStore(backend.configDir());
                }
                store = extensionStore;
            } finally {
                lock.unlock();
            }
        }
        return store;
    }

    public JechConfigData current() {
        return current;
    }

    public ExtensionFilesStore.LoadedExtensions currentExtensions() {
        return currentExtensions;
    }

    public ConfigDiagnostics diagnostics() {
        return backend.diagnostics();
    }

    public void addListener(ChangeListener listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(ChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    /**
     * Initializes the underlying backend and performs initial load if the backend is already ready.
     * Idempotent.
     */
    public void initialize() {
        boolean shouldNotify = false;
        JechConfigData snapshotCore = null;
        ExtensionFilesStore.LoadedExtensions snapshotExt = null;

        lock.lock();
        try {
            if (initialized) {
                return;
            }
            initialized = true;
            extensionStore = new ExtensionFilesStore(backend.configDir());
            backend.initialize(new Runnable() {
                @Override
                public void run() {
                    onBackendExternalEvent();
                }
            });
            if (backend.isReady()) {
                loadAndReconcileLocked();
                snapshotCore = current;
                snapshotExt = currentExtensions;
                shouldNotify = true;
            } else {
                // Backend (e.g. Forge/NeoForge) will fire onBackendExternalEvent() once TOML loads.
                // Still load extension files now so custom schemes/dicts are visible early.
                currentExtensions = extensionStore.load();
                current = validateCrossField(current, currentExtensions);
                snapshotCore = current;
                snapshotExt = currentExtensions;
                shouldNotify = true;
            }
        } finally {
            lock.unlock();
        }

        if (shouldNotify) {
            notifyListeners(snapshotCore, snapshotExt);
        }
    }

    /**
     * Reloads both primary config (if backend is ready) and extension files from disk.
     */
    public void reloadFromDisk() {
        JechConfigData snapshotCore;
        ExtensionFilesStore.LoadedExtensions snapshotExt;
        lock.lock();
        try {
            if (!initialized) {
                initialize();
                return;
            }
            if (backend.isReady()) {
                loadAndReconcileLocked();
            } else {
                currentExtensions = extensionStore().load();
                current = validateCrossField(current, currentExtensions);
            }
            snapshotCore = current;
            snapshotExt = currentExtensions;
        } finally {
            lock.unlock();
        }
        notifyListeners(snapshotCore, snapshotExt);
    }

    /**
     * Atomically updates scalar config settings via a functional transform and persists them.
     */
    public JechConfigData updateCore(UnaryOperator<JechConfigData.Builder> mutator) {
        JechConfigData snapshotCore;
        ExtensionFilesStore.LoadedExtensions snapshotExt;
        lock.lock();
        try {
            JechConfigData next = mutator.apply(current.toBuilder()).build();
            next = validateCrossField(next, currentExtensions);
            persistCoreLocked(next);
            current = next;
            snapshotCore = current;
            snapshotExt = currentExtensions;
        } finally {
            lock.unlock();
        }
        notifyListeners(snapshotCore, snapshotExt);
        return snapshotCore;
    }

    /**
     * Atomically persists both scalar config and extension files (custom Shuangpin layouts &amp; dictionaries).
     */
    public JechConfigData commitAll(
            JechConfigData core,
            List<String> customSchemeJsons,
            List<String> customSchemeIds,
            String charDictTsv,
            boolean hasUserChars,
            String phraseDictTsv,
            boolean hasUserPhrases
    ) {
        JechConfigData snapshotCore;
        ExtensionFilesStore.LoadedExtensions snapshotExt;
        lock.lock();
        try {
            ExtensionFilesStore store = extensionStore();
            try {
                store.save(customSchemeJsons, charDictTsv, hasUserChars, phraseDictTsv, hasUserPhrases);
            } catch (IOException e) {
                ConfigLogger.Holder.get().error("Failed to save JECH extension files in " + store.configDir(), e);
            }

            ExtensionFilesStore.LoadedExtensions updatedExt = new ExtensionFilesStore.LoadedExtensions(
                    customSchemeJsons != null ? customSchemeJsons : java.util.Collections.<String>emptyList(),
                    customSchemeIds != null ? customSchemeIds : java.util.Collections.<String>emptyList(),
                    charDictTsv,
                    phraseDictTsv,
                    null
            );

            JechConfigData validated = validateCrossField(core != null ? core : JechConfigData.defaults(), updatedExt);
            persistCoreLocked(validated);
            currentExtensions = updatedExt;
            current = validated;
            snapshotCore = current;
            snapshotExt = currentExtensions;
        } finally {
            lock.unlock();
        }
        notifyListeners(snapshotCore, snapshotExt);
        return snapshotCore;
    }

    public void close() {
        backend.close();
    }

    private void onBackendExternalEvent() {
        JechConfigData snapshotCore = null;
        ExtensionFilesStore.LoadedExtensions snapshotExt = null;
        boolean shouldNotify = false;

        lock.lock();
        try {
            if (selfWriteInFlight) {
                return;
            }
            if (!backend.isReady()) {
                return;
            }

            // If a write was buffered before Forge/NeoForge finished initial load, flush it now.
            if (pendingPreLoadWrite != null) {
                JechConfigData toFlush = pendingPreLoadWrite;
                pendingPreLoadWrite = null;
                currentExtensions = extensionStore().load();
                JechConfigData validated = validateCrossField(toFlush, currentExtensions);
                persistCoreLocked(validated);
                current = validated;
                snapshotCore = current;
                snapshotExt = currentExtensions;
                shouldNotify = true;
            } else {
                JechConfigData diskCore = backend.read();
                long elapsedSinceSave = System.currentTimeMillis() - lastWriteCompletedMs;
                if (elapsedSinceSave < 1500L && lastWrittenCore != null && lastWrittenCore.equals(diskCore)) {
                    // Self-triggered reload echo from NightConfig or WatchService; ignore cleanly.
                    return;
                }
                loadAndReconcileLocked();
                snapshotCore = current;
                snapshotExt = currentExtensions;
                shouldNotify = true;
            }
        } finally {
            lock.unlock();
        }

        if (shouldNotify) {
            notifyListeners(snapshotCore, snapshotExt);
        }
    }

    private void loadAndReconcileLocked() {
        ExtensionFilesStore store = extensionStore();
        ExtensionFilesStore.LoadedExtensions ext = store.load();
        JechConfigData core = backend.read();
        if (core == null) {
            core = JechConfigData.defaults();
        }

        // One-time seamless migration of legacy extended scalars from jecharacters-shuangpin.json -> primary config
        if (ext.legacyScalars() != null) {
            if (core.hasDefaultExtendedSettings()) {
                JechConfigData migrated = ext.legacyScalars().mergeInto(core);
                if (!migrated.equals(core)) {
                    ConfigLogger.Holder.get().info(
                            "Migrating extended settings from jecharacters-shuangpin.json into primary backend (" + backend.id() + ")");
                    core = validateCrossField(migrated, ext);
                    persistCoreLocked(core);
                }
            }
            // Rewrite jecharacters-shuangpin.json in v2 schema (customSchemes only) so migration runs once
            try {
                store.saveShuangpinSchemes(ext.customSchemeJsons());
            } catch (IOException e) {
                ConfigLogger.Holder.get().warn("Failed to upgrade jecharacters-shuangpin.json after scalar migration", e);
            }
            ext = new ExtensionFilesStore.LoadedExtensions(
                    ext.customSchemeJsons(),
                    ext.customSchemeIds(),
                    ext.charDictTsv(),
                    ext.phraseDictTsv(),
                    null
            );
        }

        JechConfigData validated = validateCrossField(core, ext);
        currentExtensions = ext;
        current = validated;
    }

    private void persistCoreLocked(JechConfigData data) {
        if (!backend.isReady()) {
            pendingPreLoadWrite = data;
            return;
        }
        pendingPreLoadWrite = null;
        selfWriteInFlight = true;
        try {
            boolean ok = backend.write(data);
            if (ok) {
                lastWrittenCore = data;
                lastWriteCompletedMs = System.currentTimeMillis();
            }
        } finally {
            selfWriteInFlight = false;
        }
    }

    private static JechConfigData validateCrossField(
            JechConfigData core,
            ExtensionFilesStore.LoadedExtensions ext
    ) {
        if (core.useCustomShuangpin()) {
            String targetId = core.activeCustomShuangpinId();
            boolean found = false;
            if (ext != null && ext.customSchemeIds() != null) {
                for (String id : ext.customSchemeIds()) {
                    if (id.equals(targetId)) {
                        found = true;
                        break;
                    }
                }
            }
            if (!found) {
                ConfigLogger.Holder.get().warn(
                        "Custom Shuangpin layout '" + targetId + "' not found; falling back to built-in keyboard " + core.keyboard());
                return core.toBuilder().useCustomShuangpin(false).build();
            }
        }
        return core;
    }

    private void notifyListeners(JechConfigData core, ExtensionFilesStore.LoadedExtensions ext) {
        for (ChangeListener listener : listeners) {
            try {
                listener.onConfigApplied(core, ext);
            } catch (Throwable t) {
                ConfigLogger.Holder.get().error("Error in JECH config change listener", t);
            }
        }
    }
}
