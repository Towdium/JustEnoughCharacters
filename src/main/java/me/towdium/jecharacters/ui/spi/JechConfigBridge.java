package me.towdium.jecharacters.ui.spi;

import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;

import java.util.List;
import java.util.function.Consumer;

/**
 * Domain SPI bridging the cross-version OreUI configuration screens to JECH's active phonetic engine
 * (PhonIn or PinIn) and platform configuration storage (Fabric JSON / NeoForge ModConfigSpec / Forge cfg).
 */
public interface JechConfigBridge {

    /**
     * Declares engine/platform capabilities so UI adapts cleanly across MC versions and PinIn/PhonIn backends.
     */
    Capabilities capabilities();

    /**
     * Loads a mutable draft snapshot of all JECH settings, custom Shuangpin schemes, and custom dictionaries.
     */
    JechConfigSnapshot loadSnapshot();

    /**
     * Applies and persists the edited snapshot to config files and live-reloads the matching engine.
     */
    void applyAndSave(JechConfigSnapshot snapshot);

    /**
     * Returns default values snapshot for "Reset to Defaults".
     */
    JechConfigSnapshot defaultSnapshot();

    /**
     * Live-tests whether {@code candidateText} matches {@code query} under the given draft configuration.
     * Used by the live sandbox without mutating global active state until saved.
     */
    boolean testMatch(JechConfigSnapshot draft, String candidateText, String query);

    /**
     * Returns a compact phonetic encoding preview for {@code candidateText} under {@code draft}.
     */
    String encodePreview(JechConfigSnapshot draft, String candidateText);

    /**
     * Validates a single-character or phrase pinyin reading string (e.g. "mai4", "chong2").
     */
    boolean isValidReading(String reading);

    /**
     * Triggers JECH's async mod profiler and invokes {@code onComplete} with a status message (success flag + text).
     */
    void runProfilerAsync(Consumer<ProfilerResult> onComplete);

    /**
     * Returns built-in Shuangpin presets supported by this backend.
     */
    default List<ShuangpinScheme> builtinShuangpinSchemes() {
        return ShuangpinScheme.builtinSchemes();
    }

    final class Capabilities {
        private final boolean supportsCustomShuangpin;
        private final boolean supportsAbcPreset;
        private final boolean supportsCharDictionary;
        private final boolean supportsPhraseDictionary;
        private final boolean supportsExtendedFuzzy;
        private final boolean supportsPolyphoneMode;
        private final boolean supportsProfiler;
        private final String engineLabel;

        public Capabilities(
                boolean supportsCustomShuangpin,
                boolean supportsAbcPreset,
                boolean supportsCharDictionary,
                boolean supportsPhraseDictionary,
                boolean supportsExtendedFuzzy,
                boolean supportsPolyphoneMode,
                boolean supportsProfiler,
                String engineLabel
        ) {
            this.supportsCustomShuangpin = supportsCustomShuangpin;
            this.supportsAbcPreset = supportsAbcPreset;
            this.supportsCharDictionary = supportsCharDictionary;
            this.supportsPhraseDictionary = supportsPhraseDictionary;
            this.supportsExtendedFuzzy = supportsExtendedFuzzy;
            this.supportsPolyphoneMode = supportsPolyphoneMode;
            this.supportsProfiler = supportsProfiler;
            this.engineLabel = engineLabel;
        }

        public static Capabilities fullPhonin() {
            return new Capabilities(true, true, true, true, true, true, true, "PhonIn");
        }

        public boolean supportsCustomShuangpin() {
            return supportsCustomShuangpin;
        }

        public boolean supportsAbcPreset() {
            return supportsAbcPreset;
        }

        public boolean supportsCharDictionary() {
            return supportsCharDictionary;
        }

        public boolean supportsPhraseDictionary() {
            return supportsPhraseDictionary;
        }

        public boolean supportsExtendedFuzzy() {
            return supportsExtendedFuzzy;
        }

        public boolean supportsPolyphoneMode() {
            return supportsPolyphoneMode;
        }

        public boolean supportsProfiler() {
            return supportsProfiler;
        }

        public String engineLabel() {
            return engineLabel;
        }
    }

    final class ProfilerResult {
        private final boolean success;
        private final String message;
        private final String reportContent;

        public ProfilerResult(boolean success, String message) {
            this(success, message, "");
        }

        public ProfilerResult(boolean success, String message, String reportContent) {
            this.success = success;
            this.message = message;
            this.reportContent = reportContent == null ? "" : reportContent;
        }

        public boolean success() {
            return success;
        }

        public String message() {
            return message;
        }

        public String reportContent() {
            return reportContent;
        }
    }
}
