package me.towdium.jecharacters.config.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable diagnostic snapshot of a {@link me.towdium.jecharacters.config.spi.ConfigBackend}.
 */
public final class ConfigDiagnostics {

    private final String backendId;
    private final Path configFile;
    private final int schemaVersion;
    private final boolean loaded;
    private final boolean migratedFromLegacy;
    private final boolean recoveredFromCorruption;
    private final Path lastBackupPath;
    private final List<String> warnings;
    private final long lastLoadedEpochMs;
    private final long lastSavedEpochMs;

    private ConfigDiagnostics(Builder b) {
        this.backendId = b.backendId != null ? b.backendId : "unknown";
        this.configFile = b.configFile;
        this.schemaVersion = b.schemaVersion;
        this.loaded = b.loaded;
        this.migratedFromLegacy = b.migratedFromLegacy;
        this.recoveredFromCorruption = b.recoveredFromCorruption;
        this.lastBackupPath = b.lastBackupPath;
        this.warnings = Collections.unmodifiableList(new ArrayList<String>(b.warnings));
        this.lastLoadedEpochMs = b.lastLoadedEpochMs;
        this.lastSavedEpochMs = b.lastSavedEpochMs;
    }

    public static Builder builder(String backendId) {
        return new Builder(backendId);
    }

    public String backendId() { return backendId; }
    public Path configFile() { return configFile; }
    public int schemaVersion() { return schemaVersion; }
    public boolean loaded() { return loaded; }
    public boolean migratedFromLegacy() { return migratedFromLegacy; }
    public boolean recoveredFromCorruption() { return recoveredFromCorruption; }
    public Path lastBackupPath() { return lastBackupPath; }
    public List<String> warnings() { return warnings; }
    public long lastLoadedEpochMs() { return lastLoadedEpochMs; }
    public long lastSavedEpochMs() { return lastSavedEpochMs; }

    public static final class Builder {
        private final String backendId;
        private Path configFile;
        private int schemaVersion = JechConfigSchema.CURRENT_SCHEMA_VERSION;
        private boolean loaded;
        private boolean migratedFromLegacy;
        private boolean recoveredFromCorruption;
        private Path lastBackupPath;
        private final List<String> warnings = new ArrayList<String>();
        private long lastLoadedEpochMs;
        private long lastSavedEpochMs;

        private Builder(String backendId) {
            this.backendId = backendId;
        }

        public Builder configFile(Path v) { this.configFile = v; return this; }
        public Builder schemaVersion(int v) { this.schemaVersion = v; return this; }
        public Builder loaded(boolean v) { this.loaded = v; return this; }
        public Builder migratedFromLegacy(boolean v) { this.migratedFromLegacy = v; return this; }
        public Builder recoveredFromCorruption(boolean v) { this.recoveredFromCorruption = v; return this; }
        public Builder lastBackupPath(Path v) { this.lastBackupPath = v; return this; }
        public Builder addWarning(String w) { if (w != null && !w.isEmpty()) this.warnings.add(w); return this; }
        public Builder warnings(List<String> ws) { this.warnings.clear(); if (ws != null) this.warnings.addAll(ws); return this; }
        public Builder lastLoadedEpochMs(long v) { this.lastLoadedEpochMs = v; return this; }
        public Builder lastSavedEpochMs(long v) { this.lastSavedEpochMs = v; return this; }

        public ConfigDiagnostics build() {
            return new ConfigDiagnostics(this);
        }
    }
}
