package me.towdium.jecharacters.config;

public interface JechConfigAction {

    void setEnableVerbose(boolean enableVerbose);

    int setKeyboard(JechConfig.Spell keyboard);

    /**
     * Persists all core JECH fields from {@link JechConfig} back to platform storage (Fabric JSON / NeoForge ModConfigSpec).
     */
    default void saveCoreConfig() {
    }

    /**
     * Opens the in-game OreUI configuration screen on the client thread.
     */
    default void openConfigScreen() {
    }
}
