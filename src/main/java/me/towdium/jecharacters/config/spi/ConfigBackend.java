package me.towdium.jecharacters.config.spi;

import me.towdium.jecharacters.config.core.ConfigDiagnostics;
import me.towdium.jecharacters.config.core.JechConfigData;

import java.nio.file.Path;

/**
 * Platform-specific configuration persistence backend SPI, discovered via {@link java.util.ServiceLoader}.
 * <p>Implementations:
 * <ul>
 *   <li>NeoForge (1.21.1 - 26.3): native {@code ModConfigSpec} ({@code jecharacters-client.toml})</li>
 *   <li>Forge (1.16.5 - 1.20.1): native {@code ForgeConfigSpec} ({@code jecharacters.toml})</li>
 *   <li>Fabric (1.16.5 - 26.3): modern schema-versioned {@code ModernJsonConfigStore} ({@code jecharacters.json})</li>
 * </ul>
 */
public interface ConfigBackend {

    /** Stable identifier for diagnostics and logging (e.g. {@code "fabric-modern-json"}, {@code "neoforge-modconfigspec"}). */
    String id();

    /** Root Minecraft config directory (e.g. {@code <gameDir>/config}). */
    Path configDir();

    /** Primary scalar config file path (e.g. {@code config/jecharacters.json} or {@code config/jecharacters-client.toml}). */
    Path primaryConfigFile();

    /**
     * Returns {@code true} once the underlying native config system is initialized and safe to read/write.
     * On Forge/NeoForge this becomes {@code true} once {@code ModConfigEvent.Loading} has fired.
     */
    boolean isReady();

    /**
     * Registers the native config specification / listeners / file watchers.
     * Must be idempotent when called multiple times.
     *
     * @param externalReloadCallback callback invoked whenever the backend loads or reloads from disk
     */
    void initialize(Runnable externalReloadCallback);

    /**
     * Reads the current scalar configuration from the backend.
     * Never throws; returns validated defaults if not ready or unreadable.
     */
    JechConfigData read();

    /**
     * Persists validated scalar configuration to the backend.
     *
     * @return {@code true} if written to storage, {@code false} if deferred or failed
     */
    boolean write(JechConfigData data);

    /**
     * Requests a reload from disk if supported and ready.
     */
    void reload();

    /**
     * Returns immutable diagnostics about load/migration/recovery status.
     */
    ConfigDiagnostics diagnostics();

    /**
     * Releases any background resources (e.g. file watchers). Default no-op.
     */
    default void close() {
    }
}
