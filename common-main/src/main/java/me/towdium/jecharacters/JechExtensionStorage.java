package me.towdium.jecharacters;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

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

    public static boolean openConfigFolder() {
        try {
            Path dir = configDir().toAbsolutePath();
            Files.createDirectories(dir);
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder pb;
            if (os.contains("mac")) {
                pb = new ProcessBuilder("open", dir.toString());
            } else if (os.contains("win")) {
                pb = new ProcessBuilder("explorer.exe", dir.toString());
            } else {
                pb = new ProcessBuilder("xdg-open", dir.toString());
            }
            pb.start();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
