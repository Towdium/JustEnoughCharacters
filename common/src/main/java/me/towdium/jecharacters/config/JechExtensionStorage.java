package me.towdium.jecharacters.config;

import java.nio.file.Path;

/**
 * Compatibility facade delegating to {@link JechConfigManager} and {@code jech-config-core}'s
 * hardened atomic {@code ExtensionFilesStore}.
 */
public final class JechExtensionStorage {

    private JechExtensionStorage() {
    }

    public static void setConfigDir(Path dir) {
        if (dir != null) {
            JechConfigManager.useTestDirectory(dir);
        }
    }

    public static Path configDir() {
        return JechConfigManager.configDir();
    }

    public static Path shuangpinFile() {
        return JechConfigManager.coordinator().extensionStore().shuangpinFile();
    }

    public static Path charDictFile() {
        return JechConfigManager.coordinator().extensionStore().charDictFile();
    }

    public static Path phraseDictFile() {
        return JechConfigManager.coordinator().extensionStore().phraseDictFile();
    }

    public static void loadAllIntoConfig() {
        JechConfigManager.reload();
    }

    public static void saveAllFromConfig() {
        JechConfigManager.saveFromStaticFields();
    }
}
